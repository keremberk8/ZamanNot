package com.zamannot.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import com.zamannot.app.ZamanNotApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class AlarmActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent == null) return
        val app = context.applicationContext as? ZamanNotApplication ?: return

        when (intent.action) {
            NotificationHelper.ACTION_SET_MEETING_ALARM -> {
                val meetingId = intent.getLongExtra(AlarmScheduler.EXTRA_MEETING_ID, -1L)
                val leadMinutes = intent.getIntExtra(NotificationHelper.EXTRA_LEAD_MINUTES, 0)
                val notificationId = intent.getIntExtra(NotificationHelper.EXTRA_NOTIFICATION_ID, -1)
                if (meetingId <= 0L) return

                val pendingResult = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val meeting = app.container.database.meetingNoteDao().getById(meetingId) ?: return@launch
                        AlarmScheduler.createAndScheduleMeetingAlarm(
                            context = context,
                            alarmDao = app.container.database.alarmDao(),
                            meetingNoteDao = app.container.database.meetingNoteDao(),
                            meeting = meeting,
                            requestedLeadMinutes = leadMinutes
                        )
                        if (notificationId > 0) {
                            app.container.notificationHelper.cancel(notificationId)
                        }
                    } finally {
                        pendingResult.finish()
                    }
                }
            }

            NotificationHelper.ACTION_REMOVE_PLAN_ALARM,
            NotificationHelper.ACTION_DISMISS_PLAN,
            NotificationHelper.ACTION_CONFIRM_CANDIDATE -> {
                val planId = intent.getLongExtra(AlarmScheduler.EXTRA_MEETING_ID, -1L)
                val candidate = intent.getStringExtra(NotificationHelper.EXTRA_CANDIDATE).orEmpty()
                val notificationId = intent.getIntExtra(NotificationHelper.EXTRA_NOTIFICATION_ID, -1)
                if (planId <= 0L) return

                val pendingResult = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        // Cancel first: confirming posts a new notification under the same id
                        if (notificationId > 0) app.container.notificationHelper.cancel(notificationId)
                        when (intent.action) {
                            NotificationHelper.ACTION_CONFIRM_CANDIDATE ->
                                app.container.meetingIngestionCoordinator.confirmCandidate(planId, candidate)
                            NotificationHelper.ACTION_DISMISS_PLAN ->
                                app.container.meetingIngestionCoordinator.dismissPlan(planId)
                            else -> app.container.alarmDao
                                .getBySource(AlarmScheduler.SOURCE_MEETING, planId.toString())
                                ?.let { alarm ->
                                    AlarmScheduler.deleteAlarm(
                                        context = context,
                                        alarmDao = app.container.alarmDao,
                                        alarmId = alarm.id,
                                        meetingNoteDao = app.container.meetingNoteDao
                                    )
                                }
                        }
                    } finally {
                        pendingResult.finish()
                    }
                }
            }

            NotificationHelper.ACTION_SET_NOTION_ALARM -> {
                val pageId = intent.getStringExtra(AlarmScheduler.EXTRA_NOTION_PAGE_ID) ?: return
                val leadMinutes = intent.getIntExtra(NotificationHelper.EXTRA_LEAD_MINUTES, 15)
                val notificationId = intent.getIntExtra(NotificationHelper.EXTRA_NOTIFICATION_ID, -1)
                if (pageId.isBlank()) return

                val pendingResult = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val task = app.container.database.notionTaskDao().getById(pageId) ?: return@launch
                        AlarmScheduler.createAndScheduleNotionAlarm(
                            context = context,
                            alarmDao = app.container.database.alarmDao(),
                            notionTaskDao = app.container.database.notionTaskDao(),
                            task = task,
                            leadMinutes = leadMinutes
                        )
                        if (notificationId > 0) {
                            app.container.notificationHelper.cancel(notificationId)
                        }
                    } finally {
                        pendingResult.finish()
                    }
                }
            }

            AlarmScheduler.ACTION_FIRE_EXACT_ALARM -> {
                // Brief handoff WakeLock keeps the CPU awake across Doze/lock-screen until
                // AlarmRingingService enters foreground and acquires its own timed WakeLock.
                val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
                val handoffLock = try {
                    pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ZamanNot:AlarmFireHandoff")?.apply {
                        setReferenceCounted(false)
                        acquire(10_000L)
                    }
                } catch (_: Exception) {
                    null
                }

                try {
                    val alarmId = intent.getLongExtra(AlarmScheduler.EXTRA_ALARM_ID, -1L)
                    val title = intent.getStringExtra(AlarmScheduler.EXTRA_ALARM_TITLE)
                        ?.takeIf { it.isNotBlank() } ?: "Zaman Note Alarmı"
                    val subtitle = intent.getStringExtra(AlarmScheduler.EXTRA_ALARM_SUBTITLE).orEmpty()
                    val vibrate = intent.getBooleanExtra(AlarmScheduler.EXTRA_ALARM_VIBRATE, true)
                    val snoozeMinutes = intent.getIntExtra(AlarmScheduler.EXTRA_ALARM_SNOOZE_MINUTES, 10)
                        .coerceIn(1, 60)
                    val sourceType = intent.getStringExtra(AlarmScheduler.EXTRA_ALARM_SOURCE_TYPE)
                        ?: AlarmScheduler.SOURCE_MANUAL
                    val sourceId = intent.getStringExtra(AlarmScheduler.EXTRA_ALARM_SOURCE_ID).orEmpty()
                    val actionUrl = intent.getStringExtra(AlarmScheduler.EXTRA_ALARM_ACTION_URL).orEmpty()
                    val repeatDaysMask = intent.getIntExtra(AlarmScheduler.EXTRA_ALARM_REPEAT_MASK, 0)

                    AlarmRingingService.startRinging(
                        context = context,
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

                    if (alarmId > 0L) {
                        val pendingResult = goAsync()
                        CoroutineScope(Dispatchers.IO).launch {
                            try {
                                val dao = app.container.database.alarmDao()
                                val existing = dao.getById(alarmId)
                                val now = System.currentTimeMillis()
                                val effectiveMask = existing?.repeatDaysMask ?: repeatDaysMask
                                if (effectiveMask != 0 && existing != null) {
                                    val nextTrigger = com.zamannot.app.domain.RepeatDays.computeNextTriggerMillis(
                                        baseTriggerMillis = existing.triggerTimeMillis,
                                        repeatDaysMask = effectiveMask,
                                        nowMillis = now + 60_000L
                                    )
                                    val rescheduled = existing.copy(
                                        triggerTimeMillis = nextTrigger,
                                        isEnabled = true,
                                        updatedAtMillis = now
                                    )
                                    dao.update(rescheduled)
                                    AlarmScheduler.scheduleAlarm(context, rescheduled)
                                } else {
                                    dao.setEnabled(id = alarmId, enabled = false, updatedAtMillis = now)
                                }
                            } finally {
                                pendingResult.finish()
                            }
                        }
                    }
                } finally {
                    try {
                        if (handoffLock?.isHeld == true) handoffLock.release()
                    } catch (_: Exception) {
                        // Ignore
                    }
                }
            }
        }
    }
}
