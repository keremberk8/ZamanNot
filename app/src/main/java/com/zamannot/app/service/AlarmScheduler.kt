package com.zamannot.app.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.AlarmClock
import com.zamannot.app.MainActivity
import com.zamannot.app.data.db.MeetingNoteEntity
import com.zamannot.app.data.db.NotionTaskEntity
import com.zamannot.app.domain.TurkishTextUtils
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class AlarmScheduleResult(
    val success: Boolean,
    val alarmTimeMillis: Long,
    val methodDescription: String
)

object AlarmScheduler {
    const val ACTION_FIRE_EXACT_ALARM = "com.zamannot.app.ACTION_FIRE_EXACT_ALARM"
    const val EXTRA_MEETING_ID = "extra_meeting_id"
    const val EXTRA_ALARM_TITLE = "extra_alarm_title"
    const val EXTRA_ALARM_BODY = "extra_alarm_body"
    const val EXTRA_NOTION_PAGE_ID = "extra_notion_page_id"

    private val zoneId = ZoneId.of("Europe/Istanbul")
    private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm", TurkishTextUtils.TR_LOCALE)
    private val dateTimeFormatter = DateTimeFormatter.ofPattern("d MMM HH:mm", TurkishTextUtils.TR_LOCALE)

    fun scheduleOneTapMeetingAlarm(
        context: Context,
        meeting: MeetingNoteEntity,
        leadMinutes: Int
    ): AlarmScheduleResult {
        val meetingMillis = meeting.meetingTimeMillis
            ?: return AlarmScheduleResult(false, 0L, "Toplantı saati henüz belli değil.")
        val now = System.currentTimeMillis()
        if (meetingMillis <= now) {
            return AlarmScheduleResult(false, 0L, "Geçmiş toplantıya alarm kurulamaz.")
        }

        val rawTrigger = meetingMillis - leadMinutes * 60_000L
        val triggerMillis = if (rawTrigger < now + 60_000L) {
            (now + 60_000L).coerceAtMost(meetingMillis)
        } else {
            rawTrigger
        }

        val label = "${meeting.title} (${meeting.groupDisplayName})"
        val detail = if (leadMinutes > 0) {
            "$leadMinutes dk sonra toplantı · Kaynak: ${meeting.sourceSender}"
        } else {
            "Toplantı saati · Kaynak: ${meeting.sourceSender}"
        }

        return scheduleAlarmInternal(
            context = context,
            triggerMillis = triggerMillis,
            label = label,
            detail = detail,
            requestCode = (meeting.id.toInt() and 0x0FFFFFFF) + 10_000,
            meetingId = meeting.id,
            notionPageId = null
        )
    }

    fun scheduleOneTapNotionAlarm(
        context: Context,
        task: NotionTaskEntity,
        leadMinutes: Int = 15
    ): AlarmScheduleResult {
        val dueMillis = task.dueTimeMillis
            ?: return AlarmScheduleResult(false, 0L, "Bu görevin tarih/saati belirtilmemiş.")
        val now = System.currentTimeMillis()
        if (dueMillis <= now) {
            return AlarmScheduleResult(false, 0L, "Geçmiş tarihli göreve alarm kurulamaz.")
        }
        val rawTrigger = dueMillis - leadMinutes * 60_000L
        val triggerMillis = if (rawTrigger < now + 60_000L) (now + 60_000L).coerceAtMost(dueMillis) else rawTrigger
        val label = "Notion: ${task.title}"
        val detail = "${task.databaseTitle} · ${task.matchReason}"

        return scheduleAlarmInternal(
            context = context,
            triggerMillis = triggerMillis,
            label = label,
            detail = detail,
            requestCode = (task.pageId.hashCode() and 0x0FFFFFFF) + 200_000,
            meetingId = -1L,
            notionPageId = task.pageId
        )
    }

    private fun scheduleAlarmInternal(
        context: Context,
        triggerMillis: Long,
        label: String,
        detail: String,
        requestCode: Int,
        meetingId: Long,
        notionPageId: String?
    ): AlarmScheduleResult {
        val now = System.currentTimeMillis()
        val zdt = Instant.ofEpochMilli(triggerMillis).atZone(zoneId)
        val formattedTime = zdt.format(timeFormatter)
        val formattedDt = zdt.format(dateTimeFormatter)
        val within24Hours = (triggerMillis - now) <= 24 * 3600_000L

        if (within24Hours) {
            // 1. Real Android Clock app alarm via AlarmClock.ACTION_SET_ALARM
            val setAlarmIntent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                putExtra(AlarmClock.EXTRA_HOUR, zdt.hour)
                putExtra(AlarmClock.EXTRA_MINUTES, zdt.minute)
                putExtra(AlarmClock.EXTRA_MESSAGE, label)
                putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(setAlarmIntent)
                return AlarmScheduleResult(
                    success = true,
                    alarmTimeMillis = triggerMillis,
                    methodDescription = "Saat uygulamasına $formattedTime alarmı kuruldu."
                )
            } catch (_: ActivityNotFoundException) {
                // Fall through to AlarmManager
            } catch (_: SecurityException) {
                // Retry opening Clock UI without EXTRA_SKIP_UI
                try {
                    val uiIntent = Intent(setAlarmIntent).apply {
                        putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                    }
                    context.startActivity(uiIntent)
                    return AlarmScheduleResult(
                        success = true,
                        alarmTimeMillis = triggerMillis,
                        methodDescription = "Saat uygulamasında $formattedTime alarm ekranı açıldı."
                    )
                } catch (_: Exception) {
                    // Fall through to AlarmManager
                }
            } catch (_: Exception) {
                // Fall through to AlarmManager
            }
        }

        // 2. Future date (>24h) or fallback: exact AlarmManager.setAlarmClock
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val fireIntent = Intent(context, AlarmActionReceiver::class.java).apply {
            action = ACTION_FIRE_EXACT_ALARM
            putExtra(EXTRA_MEETING_ID, meetingId)
            putExtra(EXTRA_ALARM_TITLE, label)
            putExtra(EXTRA_ALARM_BODY, detail)
            if (notionPageId != null) putExtra(EXTRA_NOTION_PAGE_ID, notionPageId)
        }
        val firePendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            fireIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val showIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val showPendingIntent = PendingIntent.getActivity(
            context,
            requestCode,
            showIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return try {
            val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                alarmManager.canScheduleExactAlarms()
            } else {
                true
            }
            if (canExact) {
                val info = AlarmManager.AlarmClockInfo(triggerMillis, showPendingIntent)
                alarmManager.setAlarmClock(info, firePendingIntent)
                AlarmScheduleResult(
                    success = true,
                    alarmTimeMillis = triggerMillis,
                    methodDescription = "$formattedDt için tam zamanlı alarm kuruldu."
                )
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, firePendingIntent)
                AlarmScheduleResult(
                    success = true,
                    alarmTimeMillis = triggerMillis,
                    methodDescription = "$formattedDt için hatırlatıcı alarm kuruldu (kesin alarm iznini açarsan saniyesiyle çalar)."
                )
            }
        } catch (e: Exception) {
            AlarmScheduleResult(
                success = false,
                alarmTimeMillis = 0L,
                methodDescription = "Alarm kurulamadı: ${e.message ?: "İzin gerekli"}"
            )
        }
    }

    fun canScheduleExactAlarms(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            am.canScheduleExactAlarms()
        } else {
            true
        }
    }
}
