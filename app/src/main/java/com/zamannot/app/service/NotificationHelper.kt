package com.zamannot.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import com.zamannot.app.MainActivity
import com.zamannot.app.R
import com.zamannot.app.data.db.MeetingNoteEntity
import com.zamannot.app.data.db.NotionTaskEntity

class NotificationHelper(private val context: Context) {
    private val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    companion object {
        const val CHANNEL_MEETING_CONFIRMED = "channel_meeting_confirmed"
        const val CHANNEL_NOTION_TASKS = "channel_notion_tasks"
        const val CHANNEL_NOTION_DEADLINE = "channel_notion_deadline"
        const val CHANNEL_EXACT_ALARM = "channel_exact_alarm"
        const val CHANNEL_ALARM_RINGING = "channel_alarm_ringing"
        const val CHANNEL_MONITORING = "channel_monitoring_service"
        const val CHANNEL_DAILY_BRIEFING = "channel_daily_briefing"

        const val EXTRA_OPEN_TAB = "extra_open_tab"
        const val TAB_MEETINGS = 0
        const val TAB_CALENDAR = 1
        const val TAB_NOTION = 2
        const val TAB_SETTINGS = 3

        const val ACTION_SET_MEETING_ALARM = "com.zamannot.app.ACTION_SET_MEETING_ALARM"
        const val ACTION_SET_NOTION_ALARM = "com.zamannot.app.ACTION_SET_NOTION_ALARM"
        const val EXTRA_LEAD_MINUTES = "extra_lead_minutes"
        const val EXTRA_NOTIFICATION_ID = "extra_notification_id"

        const val MONITORING_NOTIFICATION_ID = 9001
        const val ALARM_RINGING_NOTIFICATION_ID = 9501
    }

    init {
        createChannels()
    }

    private fun createChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return

        val meetingChannel = NotificationChannel(
            CHANNEL_MEETING_CONFIRMED,
            context.getString(R.string.channel_meeting_confirmed_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.channel_meeting_confirmed_desc)
            enableVibration(true)
        }

        val notionChannel = NotificationChannel(
            CHANNEL_NOTION_TASKS,
            context.getString(R.string.channel_notion_tasks_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.channel_notion_tasks_desc)
            enableVibration(true)
        }

        val notionDeadlineChannel = NotificationChannel(
            CHANNEL_NOTION_DEADLINE,
            context.getString(R.string.channel_notion_deadline_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.channel_notion_deadline_desc)
            enableVibration(true)
        }

        val alarmSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val alarmAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val exactAlarmChannel = NotificationChannel(
            CHANNEL_EXACT_ALARM,
            context.getString(R.string.channel_exact_alarm_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.channel_exact_alarm_desc)
            enableVibration(true)
            setSound(alarmSound, alarmAttrs)
        }

        // AlarmRingingService plays looping USAGE_ALARM audio + vibration directly,
        // so this channel stays silent while still delivering full-screen high-importance alerts.
        val alarmRingingChannel = NotificationChannel(
            CHANNEL_ALARM_RINGING,
            context.getString(R.string.channel_alarm_ringing_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.channel_alarm_ringing_desc)
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setBypassDnd(true)
        }

        val monitoringChannel = NotificationChannel(
            CHANNEL_MONITORING,
            context.getString(R.string.channel_monitoring_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = context.getString(R.string.channel_monitoring_desc)
            setShowBadge(false)
        }

        val dailyBriefingChannel = NotificationChannel(
            CHANNEL_DAILY_BRIEFING,
            context.getString(R.string.channel_daily_briefing_name),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = context.getString(R.string.channel_daily_briefing_desc)
            enableVibration(false)
        }

        manager.createNotificationChannels(
            listOf(
                meetingChannel,
                notionChannel,
                notionDeadlineChannel,
                exactAlarmChannel,
                alarmRingingChannel,
                monitoringChannel,
                dailyBriefingChannel
            )
        )
    }

    fun showMeetingConfirmedPrompt(
        meeting: MeetingNoteEntity,
        formattedTime: String,
        isReschedule: Boolean
    ) {
        val notificationId = 2000 + (meeting.id.toInt() and 0x0FFF)
        val title = if (isReschedule) {
            "Toplantı Saati Güncellendi: $formattedTime"
        } else {
            "Toplantı Saati Kesinleşti: $formattedTime"
        }
        val body = "${meeting.groupDisplayName} · ${meeting.sourceSender}: \"${meeting.sourceMessageText}\""

        val openIntent = Intent(context, MainActivity::class.java).apply {
            putExtra(EXTRA_OPEN_TAB, TAB_MEETINGS)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            context,
            notificationId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val alarmNowIntent = Intent(context, AlarmActionReceiver::class.java).apply {
            action = ACTION_SET_MEETING_ALARM
            putExtra(AlarmScheduler.EXTRA_MEETING_ID, meeting.id)
            putExtra(EXTRA_LEAD_MINUTES, 0)
            putExtra(EXTRA_NOTIFICATION_ID, notificationId)
        }
        val alarmNowPending = PendingIntent.getBroadcast(
            context,
            notificationId * 10 + 1,
            alarmNowIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val alarm15Intent = Intent(context, AlarmActionReceiver::class.java).apply {
            action = ACTION_SET_MEETING_ALARM
            putExtra(AlarmScheduler.EXTRA_MEETING_ID, meeting.id)
            putExtra(EXTRA_LEAD_MINUTES, 15)
            putExtra(EXTRA_NOTIFICATION_ID, notificationId)
        }
        val alarm15Pending = PendingIntent.getBroadcast(
            context,
            notificationId * 10 + 2,
            alarm15Intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_MEETING_CONFIRMED)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText("$body\n\nZamanNot alarmı kurmak ister misin?"))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setContentIntent(openPending)
            .setAutoCancel(true)
            .addAction(0, "Alarm Kur", alarmNowPending)
            .addAction(0, "15 dk Önce", alarm15Pending)

        if (meeting.meetingUrl.isNotBlank()) {
            val joinIntent = Intent(Intent.ACTION_VIEW, Uri.parse(meeting.meetingUrl))
            val joinPending = PendingIntent.getActivity(
                context,
                notificationId * 10 + 3,
                joinIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, "Katıl", joinPending)
        }

        notifySafe(notificationId, builder.build())
    }

    fun showMeetingCancelledNotice(meeting: MeetingNoteEntity) {
        val notificationId = 2500 + (meeting.id.toInt() and 0x0FFF)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            putExtra(EXTRA_OPEN_TAB, TAB_MEETINGS)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            context,
            notificationId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_MEETING_CONFIRMED)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Toplantı İptal Edildi: ${meeting.title}")
            .setContentText("${meeting.groupDisplayName} · ${meeting.sourceSender}: \"${meeting.sourceMessageText}\"")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openPending)
            .setAutoCancel(true)
            .build()
        notifySafe(notificationId, notification)
    }

    fun showNotionTaskNotification(
        task: NotionTaskEntity,
        isPriority: Boolean = task.matchType != "ALL"
    ) {
        val notificationId = 5000 + (task.pageId.hashCode() and 0x0FFF)
        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            putExtra(EXTRA_OPEN_TAB, TAB_NOTION)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openAppPending = PendingIntent.getActivity(
            context,
            notificationId,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val heading = if (isPriority) {
            "Öncelikli Notion Görevi (${task.databaseTitle})"
        } else {
            "Yeni Notion Görevi (${task.databaseTitle})"
        }
        val reasonLine = task.matchReason.ifBlank {
            if (isPriority) "Öncelikli eşleşme" else "Genel Notion bildirimi"
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_NOTION_TASKS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(heading)
            .setContentText("${task.title} · $reasonLine")
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    buildString {
                        append(task.title)
                        append("\n")
                        append(reasonLine)
                        if (task.descriptionSnippet.isNotBlank()) {
                            append("\n")
                            append(task.descriptionSnippet)
                        }
                    }
                )
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setContentIntent(openAppPending)
            .setAutoCancel(true)

        val dueMillis = task.dueTimeMillis
        if (dueMillis != null && dueMillis > System.currentTimeMillis()) {
            val alarmIntent = Intent(context, AlarmActionReceiver::class.java).apply {
                action = ACTION_SET_NOTION_ALARM
                putExtra(AlarmScheduler.EXTRA_NOTION_PAGE_ID, task.pageId)
                putExtra(EXTRA_LEAD_MINUTES, 15)
                putExtra(EXTRA_NOTIFICATION_ID, notificationId)
            }
            val alarmPending = PendingIntent.getBroadcast(
                context,
                notificationId * 10 + 2,
                alarmIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, "15 dk Önce Alarm", alarmPending)
        }

        if (task.notionUrl.isNotBlank()) {
            val viewIntent = Intent(Intent.ACTION_VIEW, Uri.parse(task.notionUrl))
            val viewPending = PendingIntent.getActivity(
                context,
                notificationId * 10 + 1,
                viewIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, "Notion'da Aç", viewPending)
        }

        notifySafe(notificationId, builder.build())
    }

    fun showNotionDeadlineReminderNotification(
        task: NotionTaskEntity,
        countdownText: String
    ) {
        val notificationId = 6000 + (task.pageId.hashCode() and 0x0FFF)
        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            putExtra(EXTRA_OPEN_TAB, TAB_NOTION)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openAppPending = PendingIntent.getActivity(
            context,
            notificationId,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val summary = "$countdownText: ${task.title}"
        val detail = buildString {
            append(countdownText)
            append("\n")
            append(task.title)
            if (task.databaseTitle.isNotBlank()) {
                append(" (")
                append(task.databaseTitle)
                append(")")
            }
            if (task.matchReason.isNotBlank()) {
                append("\n")
                append(task.matchReason)
            }
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_NOTION_DEADLINE)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Yaklaşan Notion Bitişi")
            .setContentText(summary)
            .setStyle(NotificationCompat.BigTextStyle().bigText(detail))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(openAppPending)
            .setAutoCancel(true)

        val dueMillis = task.dueTimeMillis
        if (dueMillis != null && dueMillis > System.currentTimeMillis()) {
            val alarmIntent = Intent(context, AlarmActionReceiver::class.java).apply {
                action = ACTION_SET_NOTION_ALARM
                putExtra(AlarmScheduler.EXTRA_NOTION_PAGE_ID, task.pageId)
                putExtra(EXTRA_LEAD_MINUTES, 15)
                putExtra(EXTRA_NOTIFICATION_ID, notificationId)
            }
            val alarmPending = PendingIntent.getBroadcast(
                context,
                notificationId * 10 + 1,
                alarmIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, "Alarm Kur", alarmPending)
        }

        if (task.notionUrl.isNotBlank()) {
            val viewIntent = Intent(Intent.ACTION_VIEW, Uri.parse(task.notionUrl))
            val viewPending = PendingIntent.getActivity(
                context,
                notificationId * 10 + 2,
                viewIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, "Notion'da Aç", viewPending)
        }

        notifySafe(notificationId, builder.build())
    }

    fun buildRingingAlarmNotification(
        alarmId: Long,
        title: String,
        subtitle: String,
        vibrate: Boolean,
        snoozeMinutes: Int,
        sourceType: String = AlarmScheduler.SOURCE_MANUAL,
        sourceId: String = "",
        actionUrl: String = ""
    ): Notification {
        val fullScreenIntent = AlarmRingingActivity.createIntent(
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
        val fullScreenPending = PendingIntent.getActivity(
            context,
            ALARM_RINGING_NOTIFICATION_ID,
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val dismissIntent = AlarmRingingService.createDismissIntent(context, alarmId)
        val dismissPending = PendingIntent.getService(
            context,
            ALARM_RINGING_NOTIFICATION_ID + 1,
            dismissIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val snoozeIntent = AlarmRingingService.createSnoozeIntent(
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
        val snoozePending = PendingIntent.getService(
            context,
            ALARM_RINGING_NOTIFICATION_ID + 2,
            snoozeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(context, CHANNEL_ALARM_RINGING)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(subtitle.ifBlank { "ZamanNot alarmı çalıyor" })
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setSilent(true)
            .setContentIntent(fullScreenPending)
            .setFullScreenIntent(fullScreenPending, true)
            .addAction(0, "Alarmı Kapat", dismissPending)
            .addAction(0, "$snoozeMinutes dk Ertele", snoozePending)
            .build()
    }

    fun showDailyBriefingNotification(
        meetingsToday: List<MeetingNoteEntity>,
        notionDueToday: List<NotionTaskEntity>,
        eventsToday: List<com.zamannot.app.data.db.CalendarEventEntity>
    ) {
        val notificationId = 8850
        val openIntent = Intent(context, MainActivity::class.java).apply {
            putExtra(EXTRA_OPEN_TAB, TAB_MEETINGS)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            context,
            notificationId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val zoneId = java.time.ZoneId.systemDefault()
        val lines = mutableListOf<String>()
        if (meetingsToday.isNotEmpty()) {
            lines.add("• Toplantılar (${meetingsToday.size}):")
            meetingsToday.take(4).forEach { m ->
                val t = m.meetingTimeMillis?.let { com.zamannot.app.domain.TurkishTextUtils.formatTimeShort(it, zoneId) } ?: "--:--"
                lines.add("  $t ${m.title} (${m.groupDisplayName})")
            }
        }
        if (notionDueToday.isNotEmpty()) {
            lines.add("• Bugün biten Notion görevleri (${notionDueToday.size}):")
            notionDueToday.take(4).forEach { n ->
                val t = n.dueTimeMillis?.let { com.zamannot.app.domain.TurkishTextUtils.formatTimeShort(it, zoneId) } ?: "--:--"
                lines.add("  $t ${n.title}")
            }
        }
        if (eventsToday.isNotEmpty()) {
            lines.add("• Kişisel etkinlikler (${eventsToday.size}):")
            eventsToday.take(3).forEach { e ->
                val t = com.zamannot.app.domain.TurkishTextUtils.formatTimeShort(e.startTimeMillis, zoneId)
                lines.add("  $t ${e.title}")
            }
        }

        val summary = buildString {
            val parts = mutableListOf<String>()
            if (meetingsToday.isNotEmpty()) parts.add("${meetingsToday.size} toplantı")
            if (notionDueToday.isNotEmpty()) parts.add("${notionDueToday.size} Notion bitişi")
            if (eventsToday.isNotEmpty()) parts.add("${eventsToday.size} etkinlik")
            append("Bugün: ")
            append(parts.joinToString(" · "))
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_DAILY_BRIEFING)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Günaydın — ZamanNot Sabah Özeti")
            .setContentText(summary)
            .setStyle(NotificationCompat.BigTextStyle().bigText(lines.joinToString("\n")))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(openPending)
            .setAutoCancel(true)
            .build()

        notifySafe(notificationId, notification)
    }

    fun buildMonitoringNotification(intervalMinutes: Int): Notification {
        val openIntent = Intent(context, MainActivity::class.java).apply {
            putExtra(EXTRA_OPEN_TAB, TAB_MEETINGS)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            context,
            MONITORING_NOTIFICATION_ID,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(context, CHANNEL_MONITORING)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("ZamanNot aktif")
            .setContentText("WhatsApp toplantıları ve Notion görevleri ($intervalMinutes dk aralıkla) izleniyor.")
            .setOngoing(true)
            .setContentIntent(openPending)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    fun cancel(notificationId: Int) {
        manager.cancel(notificationId)
    }

    private fun notifySafe(id: Int, notification: Notification) {
        try {
            manager.notify(id, notification)
        } catch (_: SecurityException) {
            // POST_NOTIFICATIONS not yet granted on Android 13+
        }
    }
}
