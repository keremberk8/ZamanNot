package com.zamannot.app.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.zamannot.app.ZamanNotApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class MonitoringForegroundService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pollingJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        val app = applicationContext as? ZamanNotApplication
        val notificationHelper = app?.container?.notificationHelper ?: NotificationHelper(this)
        val initialInterval = intent?.getIntExtra(EXTRA_INTERVAL_MINUTES, 1) ?: 1

        val notification = notificationHelper.buildMonitoringNotification(initialInterval)
        // Android 15 limits dataSync services to 6 h/day and forbids starting them at boot,
        // which would silently stop the bridge that covers muted and archived chats.
        val serviceType = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE ->
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            else -> 0
        }
        ServiceCompat.startForeground(
            this,
            NotificationHelper.MONITORING_NOTIFICATION_ID,
            notification,
            serviceType
        )

        startPollingLoop()
        return START_STICKY
    }

    private fun startPollingLoop() {
        pollingJob?.cancel()
        pollingJob = serviceScope.launch {
            val app = applicationContext as? ZamanNotApplication ?: return@launch
            var lastNotionCheckMillis = 0L
            while (isActive) {
                val settings = app.container.appPreferences.getSettings()
                val bridgeActive = settings.whatsAppBridgeEnabled && settings.isBridgeConfigured
                if (!settings.foregroundMonitoringEnabled && !bridgeActive) {
                    stopSelf()
                    break
                }
                val now = System.currentTimeMillis()
                if (bridgeActive) {
                    app.container.syncWhatsAppBridgeOnce()
                }
                val intervalMs = settings.notionSyncIntervalMinutes.coerceIn(1, 60) * 60_000L
                if (settings.foregroundMonitoringEnabled && (now - lastNotionCheckMillis >= intervalMs)) {
                    lastNotionCheckMillis = now
                    app.container.database.meetingNoteDao().expirePastMeetings(now, now - 15 * 60_000L)
                    if (settings.hasNotionToken) {
                        app.container.notionSyncRepository.syncNow()
                    }
                    app.container.notionSyncRepository.checkDeadlineReminders(now)
                }
                delay(if (bridgeActive) 20_000L else intervalMs)
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        pollingJob?.cancel()
        serviceScope.cancel()
    }

    companion object {
        const val ACTION_START = "com.zamannot.app.action.START_MONITORING"
        const val ACTION_STOP = "com.zamannot.app.action.STOP_MONITORING"
        const val EXTRA_INTERVAL_MINUTES = "extra_interval_minutes"

        fun start(context: Context, intervalMinutes: Int) {
            val intent = Intent(context, MonitoringForegroundService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_INTERVAL_MINUTES, intervalMinutes)
            }
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (_: Exception) {
                // Ignore if OS blocks background start
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, MonitoringForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            context.stopService(intent)
        }
    }
}
