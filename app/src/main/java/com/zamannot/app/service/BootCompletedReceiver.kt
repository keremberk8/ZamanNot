package com.zamannot.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.zamannot.app.ZamanNotApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        val app = context.applicationContext as? ZamanNotApplication ?: return
        NotionSyncWorker.schedulePeriodic(context)

        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val settings = app.container.appPreferences.getSettings()
                if (settings.foregroundMonitoringEnabled ||
                    (settings.whatsAppBridgeEnabled && settings.isBridgeConfigured)
                ) {
                    MonitoringForegroundService.start(context, settings.notionSyncIntervalMinutes)
                }

                // Re-schedule all enabled future standalone alarms persisted in Room
                val now = System.currentTimeMillis()
                val futureAlarms = app.container.database.alarmDao().getEnabledFuture(now)
                for (alarm in futureAlarms) {
                    AlarmScheduler.scheduleAlarm(context, alarm)
                }

                // Re-schedule daily morning briefing notification
                DailyBriefingScheduler.scheduleNext(
                    context = context,
                    hour = settings.dailyBriefingHour,
                    minute = settings.dailyBriefingMinute,
                    enabled = settings.dailyBriefingEnabled
                )

                // Also evaluate any already-synced Notion deadlines that entered the reminder window
                app.container.notionSyncRepository.checkDeadlineReminders(now)
            } finally {
                pending.finish()
            }
        }
    }
}
