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
                if (settings.foregroundMonitoringEnabled) {
                    MonitoringForegroundService.start(context, settings.notionSyncIntervalMinutes)
                }
                // Re-schedule future exact alarms that were persisted in Room
                val now = System.currentTimeMillis()
                val alarmed = app.container.database.meetingNoteDao().getUpcomingAlarmedMeetings(now)
                for (meeting in alarmed) {
                    val trigger = meeting.alarmTimeMillis ?: continue
                    if (trigger - now > 24 * 3600_000L) {
                        AlarmScheduler.scheduleOneTapMeetingAlarm(context, meeting, meeting.alarmLeadMinutes)
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }
}
