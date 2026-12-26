package com.zamannot.app.service

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.zamannot.app.MainActivity
import com.zamannot.app.data.db.AlarmDao
import com.zamannot.app.data.db.AlarmEntity
import com.zamannot.app.data.db.MeetingNoteDao
import com.zamannot.app.data.db.MeetingNoteEntity
import com.zamannot.app.data.db.NotionTaskDao
import com.zamannot.app.data.db.NotionTaskEntity
import com.zamannot.app.domain.NotionPlanning
import com.zamannot.app.domain.ReminderPlanner
import com.zamannot.app.domain.TurkishTextUtils
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class AlarmScheduleResult(
    val success: Boolean,
    val alarmTimeMillis: Long,
    val methodDescription: String,
    val alarmId: Long = -1L
)

object AlarmScheduler {
    const val ACTION_FIRE_EXACT_ALARM = "com.zamannot.app.ACTION_FIRE_EXACT_ALARM"

    const val EXTRA_ALARM_ID = "extra_alarm_id"
    const val EXTRA_ALARM_TITLE = "extra_alarm_title"
    const val EXTRA_ALARM_SUBTITLE = "extra_alarm_subtitle"
    const val EXTRA_ALARM_VIBRATE = "extra_alarm_vibrate"
    const val EXTRA_ALARM_SNOOZE_MINUTES = "extra_alarm_snooze_minutes"
    const val EXTRA_ALARM_SOURCE_TYPE = "extra_alarm_source_type"
    const val EXTRA_ALARM_SOURCE_ID = "extra_alarm_source_id"
    const val EXTRA_ALARM_ACTION_URL = "extra_alarm_action_url"
    const val EXTRA_ALARM_REPEAT_MASK = "extra_alarm_repeat_mask"

    const val EXTRA_MEETING_ID = "extra_meeting_id"
    const val EXTRA_NOTION_PAGE_ID = "extra_notion_page_id"

    const val SOURCE_MEETING = "MEETING"
    const val SOURCE_NOTION = "NOTION"
    const val SOURCE_MANUAL = "MANUAL"

    private val trLocale = Locale.forLanguageTag("tr-TR")
    private val zoneId: ZoneId get() = ZoneId.systemDefault()
    private val dateTimeFormatter = DateTimeFormatter.ofPattern("d MMM HH:mm", trLocale)

    private fun requestCodeForAlarm(alarmId: Long): Int {
        return ((alarmId.toInt() and 0x0FFFFFFF) + 50_000)
    }

    fun scheduleAlarm(context: Context, alarm: AlarmEntity): AlarmScheduleResult {
        val now = System.currentTimeMillis()
        if (alarm.triggerTimeMillis <= now) {
            return AlarmScheduleResult(
                success = false,
                alarmTimeMillis = 0L,
                methodDescription = "Geçmiş zamana alarm kurulamaz.",
                alarmId = alarm.id
            )
        }

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val requestCode = requestCodeForAlarm(alarm.id)
        val formattedDt = Instant.ofEpochMilli(alarm.triggerTimeMillis)
            .atZone(zoneId)
            .format(dateTimeFormatter)

        val fireIntent = Intent(context, AlarmActionReceiver::class.java).apply {
            action = ACTION_FIRE_EXACT_ALARM
            putExtra(EXTRA_ALARM_ID, alarm.id)
            putExtra(EXTRA_ALARM_TITLE, alarm.title)
            putExtra(EXTRA_ALARM_SUBTITLE, alarm.subtitle)
            putExtra(EXTRA_ALARM_VIBRATE, alarm.vibrate)
            putExtra(EXTRA_ALARM_SNOOZE_MINUTES, alarm.snoozeMinutes)
            putExtra(EXTRA_ALARM_SOURCE_TYPE, alarm.sourceType)
            putExtra(EXTRA_ALARM_SOURCE_ID, alarm.sourceId)
            putExtra(EXTRA_ALARM_ACTION_URL, alarm.actionUrl)
            putExtra(EXTRA_ALARM_REPEAT_MASK, alarm.repeatDaysMask)
        }
        val firePendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            fireIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val showIntent = Intent(context, MainActivity::class.java).apply {
            putExtra(NotificationHelper.EXTRA_OPEN_TAB, NotificationHelper.TAB_MEETINGS)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val showPendingIntent = PendingIntent.getActivity(
            context,
            requestCode,
            showIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return try {
            if (canScheduleExactAlarms(context)) {
                val info = AlarmManager.AlarmClockInfo(alarm.triggerTimeMillis, showPendingIntent)
                alarmManager.setAlarmClock(info, firePendingIntent)
                AlarmScheduleResult(
                    success = true,
                    alarmTimeMillis = alarm.triggerTimeMillis,
                    methodDescription = "$formattedDt için Zaman Note alarmı kuruldu.",
                    alarmId = alarm.id
                )
            } else {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    alarm.triggerTimeMillis,
                    firePendingIntent
                )
                AlarmScheduleResult(
                    success = true,
                    alarmTimeMillis = alarm.triggerTimeMillis,
                    methodDescription = "$formattedDt için alarm kuruldu (saniyesiyle çalması için Kesin Alarm iznini aç).",
                    alarmId = alarm.id
                )
            }
        } catch (e: Exception) {
            AlarmScheduleResult(
                success = false,
                alarmTimeMillis = 0L,
                methodDescription = "Alarm kurulamadı: ${e.message ?: "İzin gerekli"}",
                alarmId = alarm.id
            )
        }
    }

    fun cancelAlarm(context: Context, alarmId: Long) {
        if (alarmId <= 0L) return
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, AlarmActionReceiver::class.java).apply {
            action = ACTION_FIRE_EXACT_ALARM
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCodeForAlarm(alarmId),
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pendingIntent != null) {
            alarmManager.cancel(pendingIntent)
            pendingIntent.cancel()
        }
    }

    suspend fun createAndScheduleMeetingAlarm(
        context: Context,
        alarmDao: AlarmDao,
        meetingNoteDao: MeetingNoteDao,
        meeting: MeetingNoteEntity,
        requestedLeadMinutes: Int,
        vibrate: Boolean = true,
        snoozeMinutes: Int = 10
    ): AlarmScheduleResult {
        val meetingMillis = meeting.meetingTimeMillis
            ?: return AlarmScheduleResult(false, 0L, "Toplantı saati henüz belli değil.")
        val now = System.currentTimeMillis()
        if (meetingMillis <= now) {
            return AlarmScheduleResult(false, 0L, "Geçmiş toplantıya alarm kurulamaz.")
        }

        // A day-only plan ends at 23:59, so a lead time counted from there would ring at midnight
        val leadMinutes = if (meeting.isAllDay) {
            ReminderPlanner.leadMinutes(meetingMillis, true, requestedLeadMinutes, now, zoneId)
                ?: return AlarmScheduleResult(false, 0L, "Bu günün hatırlatma saati geçti; saat belli olunca alarm kurabilirsin.")
        } else {
            requestedLeadMinutes
        }
        val rawTrigger = meetingMillis - leadMinutes * 60_000L
        val triggerMillis = if (rawTrigger < now + 15_000L) {
            (now + 15_000L).coerceAtMost(meetingMillis)
        } else {
            rawTrigger
        }

        val sourceId = meeting.id.toString()
        alarmDao.getBySource(SOURCE_MEETING, sourceId)?.let { existing ->
            cancelAlarm(context, existing.id)
            alarmDao.deleteById(existing.id)
        }

        // The alarm may be clamped closer to the meeting than the requested lead time
        val actualLead = (meetingMillis - triggerMillis + 30_000L) / 60_000L
        val leadPrefix = when {
            meeting.isAllDay -> TurkishTextUtils.formatPlanWhen(meetingMillis, true, triggerMillis, zoneId) + " · "
            actualLead > 0 -> "$actualLead dk sonra · "
            else -> ""
        }
        val quoteSnippet = meeting.sourceMessageText.trim().take(90)
        val subtitle = buildString {
            append(leadPrefix)
            append(meeting.groupDisplayName)
            if (meeting.sourceSender.isNotBlank()) {
                append(" · ")
                append(meeting.sourceSender)
            }
            if (quoteSnippet.isNotBlank()) {
                append("\n\"")
                append(quoteSnippet)
                append("\"")
            }
        }

        val entity = AlarmEntity(
            title = meeting.title,
            subtitle = subtitle,
            triggerTimeMillis = triggerMillis,
            sourceType = SOURCE_MEETING,
            sourceId = sourceId,
            isEnabled = true,
            vibrate = vibrate,
            snoozeMinutes = snoozeMinutes,
            createdAtMillis = now,
            updatedAtMillis = now,
            actionUrl = meeting.meetingUrl
        )
        val insertedId = alarmDao.insert(entity)
        val saved = entity.copy(id = insertedId)
        val result = scheduleAlarm(context, saved)

        if (result.success) {
            meetingNoteDao.markAlarmSet(
                id = meeting.id,
                alarmSet = true,
                alarmTimeMillis = triggerMillis,
                leadMinutes = leadMinutes,
                updatedAtMillis = now
            )
            com.zamannot.app.widget.WidgetUpdater.refreshAll(context)
        } else {
            alarmDao.deleteById(insertedId)
        }
        return result
    }

    suspend fun createAndScheduleNotionAlarm(
        context: Context,
        alarmDao: AlarmDao,
        notionTaskDao: NotionTaskDao,
        task: NotionTaskEntity,
        leadMinutes: Int = 15,
        vibrate: Boolean = true,
        snoozeMinutes: Int = 10
    ): AlarmScheduleResult {
        val dueMillis = task.dueTimeMillis
            ?: return AlarmScheduleResult(false, 0L, "Bu görevin tarih/saati belirtilmemiş.")
        val now = System.currentTimeMillis()
        if (dueMillis <= now) {
            return AlarmScheduleResult(false, 0L, "Geçmiş tarihli göreve alarm kurulamaz.")
        }

        val effectiveLead = NotionPlanning.leadMinutes(task.dueDateIso, dueMillis, leadMinutes, now, zoneId)
            ?: return AlarmScheduleResult(false, 0L, "Bu günün hatırlatma saati geçti.")
        val rawTrigger = dueMillis - effectiveLead * 60_000L
        val triggerMillis = if (rawTrigger < now + 15_000L) {
            (now + 15_000L).coerceAtMost(dueMillis)
        } else {
            rawTrigger
        }

        alarmDao.getBySource(SOURCE_NOTION, task.pageId)?.let { existing ->
            cancelAlarm(context, existing.id)
            alarmDao.deleteById(existing.id)
        }

        val dayOnly = task.dueDateIso?.contains("T") == false
        val leadLabel = when {
            dayOnly -> TurkishTextUtils.formatPlanWhen(dueMillis, true, triggerMillis, zoneId) + " · "
            effectiveLead > 0 -> "$effectiveLead dk önce · "
            else -> ""
        }
        val subtitle = buildString {
            append(leadLabel)
            append(task.databaseTitle)
            if (task.matchReason.isNotBlank()) {
                append(" · ")
                append(task.matchReason)
            }
        }

        val entity = AlarmEntity(
            title = task.title,
            subtitle = subtitle,
            triggerTimeMillis = triggerMillis,
            sourceType = SOURCE_NOTION,
            sourceId = task.pageId,
            isEnabled = true,
            vibrate = vibrate,
            snoozeMinutes = snoozeMinutes,
            createdAtMillis = now,
            updatedAtMillis = now,
            actionUrl = task.notionUrl
        )
        val insertedId = alarmDao.insert(entity)
        val saved = entity.copy(id = insertedId)
        val result = scheduleAlarm(context, saved)

        if (result.success) {
            notionTaskDao.markAlarmSet(task.pageId, true)
            com.zamannot.app.widget.WidgetUpdater.refreshAll(context)
        } else {
            alarmDao.deleteById(insertedId)
        }
        return result
    }

    suspend fun createAndScheduleManualAlarm(
        context: Context,
        alarmDao: AlarmDao,
        title: String,
        subtitle: String = "",
        triggerMillis: Long,
        vibrate: Boolean = true,
        snoozeMinutes: Int = 10,
        sourceType: String = SOURCE_MANUAL,
        sourceId: String = "",
        repeatDaysMask: Int = 0,
        actionUrl: String = ""
    ): AlarmScheduleResult {
        val now = System.currentTimeMillis()
        val effectiveTrigger = if (repeatDaysMask != 0) {
            com.zamannot.app.domain.RepeatDays.computeNextTriggerMillis(
                baseTriggerMillis = triggerMillis,
                repeatDaysMask = repeatDaysMask,
                nowMillis = now,
                zoneId = zoneId
            )
        } else {
            triggerMillis
        }
        if (effectiveTrigger <= now) {
            return AlarmScheduleResult(false, 0L, "Geçmiş zamana alarm kurulamaz.")
        }

        val cleanTitle = title.trim().ifBlank { "Zaman Note Alarmı" }
        val entity = AlarmEntity(
            title = cleanTitle,
            subtitle = subtitle.trim(),
            triggerTimeMillis = effectiveTrigger,
            sourceType = sourceType,
            sourceId = sourceId,
            isEnabled = true,
            vibrate = vibrate,
            snoozeMinutes = snoozeMinutes.coerceIn(1, 60),
            createdAtMillis = now,
            updatedAtMillis = now,
            repeatDaysMask = repeatDaysMask,
            actionUrl = actionUrl
        )
        val insertedId = alarmDao.insert(entity)
        val saved = entity.copy(id = insertedId)
        val result = scheduleAlarm(context, saved)
        if (!result.success) {
            alarmDao.deleteById(insertedId)
        } else {
            com.zamannot.app.widget.WidgetUpdater.refreshAll(context)
        }
        return result
    }

    suspend fun scheduleSnoozeAlarm(
        context: Context,
        alarmDao: AlarmDao,
        title: String,
        subtitle: String = "",
        vibrate: Boolean = true,
        snoozeMinutes: Int = 10,
        sourceType: String = SOURCE_MANUAL,
        sourceId: String = "",
        actionUrl: String = ""
    ): AlarmScheduleResult {
        val clampedSnooze = snoozeMinutes.coerceIn(1, 60)
        val triggerMillis = System.currentTimeMillis() + clampedSnooze * 60_000L
        val snoozedTitle = if (title.startsWith("(Ertelendi)")) title else "(Ertelendi) $title"
        return createAndScheduleManualAlarm(
            context = context,
            alarmDao = alarmDao,
            title = snoozedTitle,
            subtitle = subtitle,
            triggerMillis = triggerMillis,
            vibrate = vibrate,
            snoozeMinutes = clampedSnooze,
            sourceType = sourceType,
            sourceId = sourceId,
            repeatDaysMask = 0,
            actionUrl = actionUrl
        )
    }

    suspend fun toggleAlarm(
        context: Context,
        alarmDao: AlarmDao,
        alarmId: Long,
        enabled: Boolean
    ): AlarmScheduleResult {
        val existing = alarmDao.getById(alarmId)
            ?: return AlarmScheduleResult(false, 0L, "Alarm bulunamadı.", alarmId)
        val now = System.currentTimeMillis()

        if (!enabled) {
            cancelAlarm(context, alarmId)
            alarmDao.setEnabled(alarmId, false, now)
            return AlarmScheduleResult(true, existing.triggerTimeMillis, "Alarm kapatıldı.", alarmId)
        }

        val nextTrigger = if (existing.triggerTimeMillis <= now || existing.repeatDaysMask != 0) {
            com.zamannot.app.domain.RepeatDays.computeNextTriggerMillis(
                baseTriggerMillis = existing.triggerTimeMillis,
                repeatDaysMask = existing.repeatDaysMask,
                nowMillis = now,
                zoneId = zoneId
            )
        } else {
            existing.triggerTimeMillis
        }

        val updated = existing.copy(
            triggerTimeMillis = nextTrigger,
            isEnabled = true,
            updatedAtMillis = now
        )
        alarmDao.update(updated)
        return scheduleAlarm(context, updated)
    }

    suspend fun deleteAlarm(
        context: Context,
        alarmDao: AlarmDao,
        alarmId: Long,
        meetingNoteDao: MeetingNoteDao? = null,
        notionTaskDao: NotionTaskDao? = null
    ) {
        val existing = alarmDao.getById(alarmId)
        cancelAlarm(context, alarmId)
        alarmDao.deleteById(alarmId)
        if (existing != null) {
            val now = System.currentTimeMillis()
            when (existing.sourceType) {
                SOURCE_MEETING -> {
                    val meetingId = existing.sourceId.toLongOrNull()
                    if (meetingId != null && meetingNoteDao != null) {
                        meetingNoteDao.markAlarmSet(
                            id = meetingId,
                            alarmSet = false,
                            alarmTimeMillis = null,
                            leadMinutes = meetingNoteDao.getById(meetingId)?.takeIf { !it.isAllDay }?.alarmLeadMinutes ?: 15,
                            updatedAtMillis = now
                        )
                    }
                }
                SOURCE_NOTION -> {
                    if (existing.sourceId.isNotBlank() && notionTaskDao != null) {
                        notionTaskDao.markAlarmSet(existing.sourceId, false)
                    }
                }
            }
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

    fun canUseFullScreenIntent(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.canUseFullScreenIntent() ?: true
        } else {
            true
        }
    }
}
