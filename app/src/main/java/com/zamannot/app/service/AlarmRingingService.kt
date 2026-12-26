package com.zamannot.app.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.zamannot.app.ZamanNotApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch

class AlarmRingingService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())

    private var mediaPlayer: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var audioFocusRequest: AudioFocusRequest? = null

    private var currentAlarmId: Long = -1L
    private var currentTitle: String = "Zaman Note Alarmı"
    private var currentSubtitle: String = ""
    private var currentVibrate: Boolean = true
    private var currentSnoozeMinutes: Int = 10
    private var currentSourceType: String = "MANUAL"
    private var currentSourceId: String = ""
    private var currentActionUrl: String = ""
    private var currentRepeatDaysMask: Int = 0

    private val autoStopRunnable = Runnable {
        stopRingingAndSelf()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_DISMISS -> {
                val alarmId = intent.getLongExtra(EXTRA_ALARM_ID, -1L)
                    .takeIf { it > 0L } ?: currentAlarmId
                stopRingingResourcesAndNotification()

                val app = applicationContext as? ZamanNotApplication
                if (app != null && alarmId > 0L) {
                    serviceScope.launch {
                        try {
                            val dao = app.container.database.alarmDao()
                            val existing = dao.getById(alarmId)
                            if (existing != null && existing.repeatDaysMask == 0) {
                                dao.setEnabled(
                                    id = alarmId,
                                    enabled = false,
                                    updatedAtMillis = System.currentTimeMillis()
                                )
                            }
                        } finally {
                            stopSelf(startId)
                        }
                    }
                } else {
                    stopSelf(startId)
                }
                return START_NOT_STICKY
            }

            ACTION_SNOOZE -> {
                val alarmId = intent.getLongExtra(EXTRA_ALARM_ID, -1L)
                    .takeIf { it > 0L } ?: currentAlarmId
                val title = intent.getStringExtra(EXTRA_TITLE)?.takeIf { it.isNotBlank() } ?: currentTitle
                val subtitle = intent.getStringExtra(EXTRA_SUBTITLE) ?: currentSubtitle
                val vibrate = intent.getBooleanExtra(EXTRA_VIBRATE, currentVibrate)
                val snoozeMinutes = intent.getIntExtra(EXTRA_SNOOZE_MINUTES, currentSnoozeMinutes)
                    .coerceIn(1, 60)
                val sourceType = intent.getStringExtra(EXTRA_SOURCE_TYPE) ?: currentSourceType
                val sourceId = intent.getStringExtra(EXTRA_SOURCE_ID) ?: currentSourceId
                val actionUrl = intent.getStringExtra(EXTRA_ACTION_URL) ?: currentActionUrl

                stopRingingResourcesAndNotification()

                val app = applicationContext as? ZamanNotApplication
                if (app != null) {
                    serviceScope.launch {
                        try {
                            val dao = app.container.database.alarmDao()
                            if (alarmId > 0L) {
                                val existing = dao.getById(alarmId)
                                if (existing != null && existing.repeatDaysMask == 0) {
                                    dao.setEnabled(
                                        id = alarmId,
                                        enabled = false,
                                        updatedAtMillis = System.currentTimeMillis()
                                    )
                                }
                            }
                            AlarmScheduler.scheduleSnoozeAlarm(
                                context = applicationContext,
                                alarmDao = dao,
                                title = title,
                                subtitle = subtitle,
                                vibrate = vibrate,
                                snoozeMinutes = snoozeMinutes,
                                sourceType = sourceType,
                                sourceId = sourceId,
                                actionUrl = actionUrl
                            )
                        } finally {
                            stopSelf(startId)
                        }
                    }
                } else {
                    stopSelf(startId)
                }
                return START_NOT_STICKY
            }

            else -> {
                val alarmId = intent?.getLongExtra(EXTRA_ALARM_ID, -1L) ?: -1L
                val title = intent?.getStringExtra(EXTRA_TITLE)?.takeIf { it.isNotBlank() }
                    ?: "Zaman Note Alarmı"
                val subtitle = intent?.getStringExtra(EXTRA_SUBTITLE).orEmpty()
                val vibrate = intent?.getBooleanExtra(EXTRA_VIBRATE, true) ?: true
                val snoozeMinutes = (intent?.getIntExtra(EXTRA_SNOOZE_MINUTES, 10) ?: 10)
                    .coerceIn(1, 60)
                val sourceType = intent?.getStringExtra(EXTRA_SOURCE_TYPE) ?: "MANUAL"
                val sourceId = intent?.getStringExtra(EXTRA_SOURCE_ID).orEmpty()
                val actionUrl = intent?.getStringExtra(EXTRA_ACTION_URL).orEmpty()
                val repeatDaysMask = intent?.getIntExtra(EXTRA_REPEAT_MASK, 0) ?: 0

                startRingingInternal(
                    alarmId = alarmId,
                    title = title,
                    subtitle = subtitle,
                    vibrate = vibrate,
                    snoozeMinutes = snoozeMinutes,
                    sourceType = sourceType,
                    sourceId = sourceId,
                    actionUrl = actionUrl,
                    repeatDaysMask = repeatDaysMask
                )
                return START_NOT_STICKY
            }
        }
    }

    private fun startRingingInternal(
        alarmId: Long,
        title: String,
        subtitle: String,
        vibrate: Boolean,
        snoozeMinutes: Int,
        sourceType: String,
        sourceId: String,
        actionUrl: String = "",
        repeatDaysMask: Int = 0
    ) {
        currentAlarmId = alarmId
        currentTitle = title
        currentSubtitle = subtitle
        currentVibrate = vibrate
        currentSnoozeMinutes = snoozeMinutes
        currentSourceType = sourceType
        currentSourceId = sourceId
        currentActionUrl = actionUrl
        currentRepeatDaysMask = repeatDaysMask

        val app = applicationContext as? ZamanNotApplication
        val notificationHelper = app?.container?.notificationHelper ?: NotificationHelper(this)
        val notification = notificationHelper.buildRingingAlarmNotification(
            alarmId = alarmId,
            title = title,
            subtitle = subtitle,
            vibrate = vibrate,
            snoozeMinutes = snoozeMinutes,
            sourceType = sourceType,
            sourceId = sourceId,
            actionUrl = actionUrl
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this,
                NotificationHelper.ALARM_RINGING_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
        } else {
            startForeground(NotificationHelper.ALARM_RINGING_NOTIFICATION_ID, notification)
        }

        acquireWakeLock()
        scheduleAutoStop()
        startAlarmSound()
        if (vibrate) {
            startVibration()
        } else {
            stopVibration()
        }

        val activityIntent = AlarmRingingActivity.createIntent(
            context = this,
            alarmId = alarmId,
            title = title,
            subtitle = subtitle,
            vibrate = vibrate,
            snoozeMinutes = snoozeMinutes,
            sourceType = sourceType,
            sourceId = sourceId,
            actionUrl = actionUrl
        )
        try {
            startActivity(activityIntent)
        } catch (_: Exception) {
            // High-priority fullScreenIntent notification handles lock-screen / background cases
        }
    }

    private fun acquireWakeLock() {
        releaseWakeLock()
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            wakeLock = pm.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "ZamanNot:AlarmRingingWakeLock"
            ).apply {
                setReferenceCounted(false)
                acquire(MAX_RING_DURATION_MS)
            }
        } catch (_: Exception) {
            // Ignore wake lock failures on restricted OEM ROMs
        }
    }

    private fun releaseWakeLock() {
        try {
            wakeLock?.let {
                if (it.isHeld) it.release()
            }
        } catch (_: Exception) {
            // Ignore
        } finally {
            wakeLock = null
        }
    }

    private fun scheduleAutoStop() {
        mainHandler.removeCallbacks(autoStopRunnable)
        mainHandler.postDelayed(autoStopRunnable, MAX_RING_DURATION_MS)
    }

    private fun startAlarmSound() {
        stopAlarmSound()

        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (audioManager != null) {
            val focusReq = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(attrs)
                .setWillPauseWhenDucked(false)
                .build()
            audioFocusRequest = focusReq
            try {
                audioManager.requestAudioFocus(focusReq)
            } catch (_: Exception) {
                // Continue playing alarm even if focus request throws
            }
        }

        val candidateUris = listOfNotNull(
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        ).distinct()

        for (uri in candidateUris) {
            if (tryStartMediaPlayer(uri, attrs)) {
                return
            }
        }
    }

    private fun tryStartMediaPlayer(uri: Uri, attrs: AudioAttributes): Boolean {
        val player = MediaPlayer()
        return try {
            player.setAudioAttributes(attrs)
            player.setDataSource(this, uri)
            player.isLooping = true
            player.prepare()
            player.start()
            mediaPlayer = player
            true
        } catch (_: Exception) {
            try {
                player.release()
            } catch (_: Exception) {
                // Ignore
            }
            false
        }
    }

    private fun stopAlarmSound() {
        try {
            mediaPlayer?.let { player ->
                if (player.isPlaying) {
                    player.stop()
                }
                player.release()
            }
        } catch (_: Exception) {
            // Ignore
        } finally {
            mediaPlayer = null
        }

        audioFocusRequest?.let { req ->
            try {
                val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                am?.abandonAudioFocusRequest(req)
            } catch (_: Exception) {
                // Ignore
            } finally {
                audioFocusRequest = null
            }
        }
    }

    private fun startVibration() {
        stopVibration()
        try {
            val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            } ?: return

            if (!vib.hasVibrator()) return
            vibrator = vib

            val pattern = longArrayOf(0L, 600L, 400L, 600L, 800L)
            val effect = VibrationEffect.createWaveform(pattern, 0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val vibAttrs = VibrationAttributes.Builder()
                    .setUsage(VibrationAttributes.USAGE_ALARM)
                    .build()
                vib.vibrate(effect, vibAttrs)
            } else {
                val audioAttrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                @Suppress("DEPRECATION")
                vib.vibrate(effect, audioAttrs)
            }
        } catch (_: Exception) {
            // Ignore vibration failures
        }
    }

    private fun stopVibration() {
        try {
            vibrator?.cancel()
        } catch (_: Exception) {
            // Ignore
        } finally {
            vibrator = null
        }
    }

    private fun stopRingingResourcesAndNotification() {
        mainHandler.removeCallbacks(autoStopRunnable)
        stopAlarmSound()
        stopVibration()
        releaseWakeLock()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        val app = applicationContext as? ZamanNotApplication
        val notificationHelper = app?.container?.notificationHelper ?: NotificationHelper(this)
        notificationHelper.cancel(NotificationHelper.ALARM_RINGING_NOTIFICATION_ID)
        _alarmStoppedEvents.tryEmit(currentAlarmId)
    }

    private fun stopRingingAndSelf() {
        stopRingingResourcesAndNotification()
        stopSelf()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(autoStopRunnable)
        stopAlarmSound()
        stopVibration()
        releaseWakeLock()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START_RINGING = "com.zamannot.app.action.START_ALARM_RINGING"
        const val ACTION_DISMISS = "com.zamannot.app.action.DISMISS_ALARM"
        const val ACTION_SNOOZE = "com.zamannot.app.action.SNOOZE_ALARM"

        const val EXTRA_ALARM_ID = "extra_alarm_id"
        const val EXTRA_TITLE = "extra_alarm_title"
        const val EXTRA_SUBTITLE = "extra_alarm_subtitle"
        const val EXTRA_VIBRATE = "extra_alarm_vibrate"
        const val EXTRA_SNOOZE_MINUTES = "extra_alarm_snooze_minutes"
        const val EXTRA_SOURCE_TYPE = "extra_alarm_source_type"
        const val EXTRA_SOURCE_ID = "extra_alarm_source_id"
        const val EXTRA_ACTION_URL = "extra_alarm_action_url"
        const val EXTRA_REPEAT_MASK = "extra_alarm_repeat_mask"

        const val MAX_RING_DURATION_MS = 5 * 60_000L

        private val _alarmStoppedEvents = MutableSharedFlow<Long>(extraBufferCapacity = 4)
        val alarmStoppedEvents: SharedFlow<Long> = _alarmStoppedEvents.asSharedFlow()

        fun startRinging(
            context: Context,
            alarmId: Long,
            title: String,
            subtitle: String,
            vibrate: Boolean,
            snoozeMinutes: Int,
            sourceType: String = "MANUAL",
            sourceId: String = "",
            actionUrl: String = "",
            repeatDaysMask: Int = 0
        ) {
            val intent = Intent(context, AlarmRingingService::class.java).apply {
                action = ACTION_START_RINGING
                putExtra(EXTRA_ALARM_ID, alarmId)
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_SUBTITLE, subtitle)
                putExtra(EXTRA_VIBRATE, vibrate)
                putExtra(EXTRA_SNOOZE_MINUTES, snoozeMinutes)
                putExtra(EXTRA_SOURCE_TYPE, sourceType)
                putExtra(EXTRA_SOURCE_ID, sourceId)
                putExtra(EXTRA_ACTION_URL, actionUrl)
                putExtra(EXTRA_REPEAT_MASK, repeatDaysMask)
            }
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (_: Exception) {
                try {
                    context.startService(intent)
                } catch (_: Exception) {
                    // Ignore if OS rejects start
                }
            }
        }

        fun createDismissIntent(context: Context, alarmId: Long = -1L): Intent {
            return Intent(context, AlarmRingingService::class.java).apply {
                action = ACTION_DISMISS
                putExtra(EXTRA_ALARM_ID, alarmId)
            }
        }

        fun createSnoozeIntent(
            context: Context,
            alarmId: Long,
            title: String,
            subtitle: String,
            vibrate: Boolean,
            snoozeMinutes: Int,
            sourceType: String = "MANUAL",
            sourceId: String = "",
            actionUrl: String = ""
        ): Intent {
            return Intent(context, AlarmRingingService::class.java).apply {
                action = ACTION_SNOOZE
                putExtra(EXTRA_ALARM_ID, alarmId)
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_SUBTITLE, subtitle)
                putExtra(EXTRA_VIBRATE, vibrate)
                putExtra(EXTRA_SNOOZE_MINUTES, snoozeMinutes)
                putExtra(EXTRA_SOURCE_TYPE, sourceType)
                putExtra(EXTRA_SOURCE_ID, sourceId)
                putExtra(EXTRA_ACTION_URL, actionUrl)
            }
        }

        fun dismiss(context: Context, alarmId: Long = -1L) {
            try {
                context.startService(createDismissIntent(context, alarmId))
            } catch (_: Exception) {
                context.stopService(Intent(context, AlarmRingingService::class.java))
            }
        }

        fun snooze(
            context: Context,
            alarmId: Long,
            title: String,
            subtitle: String,
            vibrate: Boolean,
            snoozeMinutes: Int,
            sourceType: String = "MANUAL",
            sourceId: String = "",
            actionUrl: String = ""
        ) {
            try {
                context.startService(
                    createSnoozeIntent(
                        context = context,
                        alarmId = alarmId,
                        title = title,
                        subtitle = subtitle,
                        vibrate = vibrate,
                        snoozeMinutes = snoozeMinutes,
                        sourceType = sourceType,
                        sourceId = sourceId,
                        actionUrl = actionUrl
                    )
                )
            } catch (_: Exception) {
                // Ignore if service already stopped
            }
        }
    }
}
