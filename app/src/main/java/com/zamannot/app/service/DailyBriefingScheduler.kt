package com.zamannot.app.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

object DailyBriefingScheduler {
    const val ACTION_FIRE_DAILY_BRIEFING = "com.zamannot.app.ACTION_FIRE_DAILY_BRIEFING"
    private const val REQUEST_CODE = 88400

    fun scheduleNext(context: Context, hour: Int, minute: Int, enabled: Boolean) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, DailyBriefingReceiver::class.java).apply {
            action = ACTION_FIRE_DAILY_BRIEFING
        }
        val existing = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (!enabled) {
            if (existing != null) {
                alarmManager.cancel(existing)
                existing.cancel()
            }
            return
        }

        val pending = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val zoneId = ZoneId.systemDefault()
        val nowZdt = ZonedDateTime.now(zoneId)
        val targetTime = LocalTime.of(hour.coerceIn(0, 23), minute.coerceIn(0, 59))
        var nextZdt = nowZdt.toLocalDate().atTime(targetTime).atZone(zoneId)
        if (!nextZdt.isAfter(nowZdt.plusSeconds(30))) {
            nextZdt = nextZdt.plusDays(1)
        }
        val triggerMillis = nextZdt.toInstant().toEpochMilli()

        // An inexact alarm can slip by an hour, and reopening the app meanwhile moved it to the next day
        runCatching {
            if (AlarmScheduler.canScheduleExactAlarms(context)) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pending)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pending)
            }
        }
    }
}
