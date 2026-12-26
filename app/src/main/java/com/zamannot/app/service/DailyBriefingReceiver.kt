package com.zamannot.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.zamannot.app.ZamanNotApplication
import com.zamannot.app.domain.RepeatDays
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class DailyBriefingReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != DailyBriefingScheduler.ACTION_FIRE_DAILY_BRIEFING) return
        val app = context.applicationContext as? ZamanNotApplication ?: return
        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val settings = app.container.appPreferences.getSettings()
                if (!settings.dailyBriefingEnabled) return@launch

                val zoneId = ZoneId.systemDefault()
                val now = System.currentTimeMillis()
                val today = LocalDate.now(zoneId)

                val meetingsToday = app.container.meetingNoteDao.getUpcomingConfirmed(now - 15 * 60_000L)
                    .filter { m ->
                        val t = m.meetingTimeMillis ?: return@filter false
                        Instant.ofEpochMilli(t).atZone(zoneId).toLocalDate() == today
                    }

                val notionDueToday = app.container.notionTaskDao.getUncompletedWithDueDate()
                    .filter { t ->
                        val due = t.dueTimeMillis ?: return@filter false
                        Instant.ofEpochMilli(due).atZone(zoneId).toLocalDate() == today
                    }

                val eventsToday = app.container.calendarEventDao.getAllSync()
                    .filter { e ->
                        val eventDate = Instant.ofEpochMilli(e.startTimeMillis).atZone(zoneId).toLocalDate()
                        eventDate == today || RepeatDays.matchesDate(e.repeatDaysMask, today)
                    }

                if (meetingsToday.isNotEmpty() || notionDueToday.isNotEmpty() || eventsToday.isNotEmpty()) {
                    app.container.notificationHelper.showDailyBriefingNotification(
                        meetingsToday = meetingsToday,
                        notionDueToday = notionDueToday,
                        eventsToday = eventsToday
                    )
                }

                // Always reschedule for tomorrow
                DailyBriefingScheduler.scheduleNext(
                    context = context,
                    hour = settings.dailyBriefingHour,
                    minute = settings.dailyBriefingMinute,
                    enabled = true
                )
            } finally {
                pendingResult.finish()
            }
        }
    }
}
