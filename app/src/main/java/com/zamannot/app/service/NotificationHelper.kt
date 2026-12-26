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
import com.zamannot.app.domain.TurkishTextUtils

class NotificationHelper(private val context: Context) : PlanNotifier {
    private val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    companion object {
        const val CHANNEL_MEETING_CONFIRMED = "channel_meeting_confirmed"
        const val CHANNEL_POSSIBLE_PLAN = "channel_possible_plan"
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
        const val ACTION_REMOVE_PLAN_ALARM = "com.zamannot.app.ACTION_REMOVE_PLAN_ALARM"
        const val ACTION_DISMISS_PLAN = "com.zamannot.app.ACTION_DISMISS_PLAN"
        const val ACTION_CONFIRM_CANDIDATE = "com.zamannot.app.ACTION_CONFIRM_CANDIDATE"
        const val EXTRA_CANDIDATE = "extra_candidate"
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

        val possiblePlanChannel = NotificationChannel(
            CHANNEL_POSSIBLE_PLAN,
            context.getString(R.string.channel_possible_plan_name),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = context.getString(R.string.channel_possible_plan_desc)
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
                possiblePlanChannel,
                notionChannel,
                notionDeadlineChannel,
                exactAlarmChannel,
                alarmRingingChannel,
                monitoringChannel,
                dailyBriefingChannel
            )
        )
    }

    // Every state of a plan shares one notification, so a change replaces the outdated text
    private fun planNotificationId(plan: MeetingNoteEntity): Int = 2000 + (plan.id.toInt() and 0x07FF)

    private fun planAction(
        plan: MeetingNoteEntity,
        slot: Int,
        action: String,
        configure: Intent.() -> Unit = {}
    ): PendingIntent {
        val notificationId = planNotificationId(plan)
        val intent = Intent(context, AlarmActionReceiver::class.java).apply {
            this.action = action
            putExtra(AlarmScheduler.EXTRA_MEETING_ID, plan.id)
            putExtra(EXTRA_NOTIFICATION_ID, notificationId)
            configure()
        }
        return PendingIntent.getBroadcast(
            context,
            notificationId * 10 + slot,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun planBuilder(plan: MeetingNoteEntity, channel: String): NotificationCompat.Builder {
        val openIntent = Intent(context, MainActivity::class.java).apply {
            putExtra(EXTRA_OPEN_TAB, TAB_MEETINGS)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            context,
            planNotificationId(plan),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setContentIntent(openPending)
            .setAutoCancel(true)
    }

    private fun quoteOf(plan: MeetingNoteEntity): String =
        "${plan.groupDisplayName} · ${plan.sourceSender}: \"${plan.sourceMessageText}\""

    override fun showPlanConfirmed(plan: MeetingNoteEntity, isReschedule: Boolean) {
        val planMillis = plan.meetingTimeMillis ?: return
        val now = System.currentTimeMillis()
        val zoneId = java.time.ZoneId.systemDefault()
        val whenText = TurkishTextUtils.formatPlanWhen(planMillis, plan.isAllDay, now, zoneId)
        val alarmMillis = plan.alarmTimeMillis?.takeIf { plan.alarmSet }
        val alarmLine = if (alarmMillis != null) {
            "Alarm kuruldu: ${TurkishTextUtils.formatPlanWhen(alarmMillis, false, now, zoneId)}"
        } else {
            "Alarm kurulu değil"
        }

        val builder = planBuilder(plan, CHANNEL_MEETING_CONFIRMED)
            .setContentTitle((if (isReschedule) "Değişti: " else "") + "${plan.title} · $whenText")
            .setContentText(alarmLine)
            .setStyle(NotificationCompat.BigTextStyle().bigText("$alarmLine\n${quoteOf(plan)}"))
            .setPriority(NotificationCompat.PRIORITY_HIGH)

        if (alarmMillis != null) {
            builder.addAction(0, "Alarmı Kaldır", planAction(plan, 1, ACTION_REMOVE_PLAN_ALARM))
        } else {
            builder.addAction(0, "Alarm Kur", planAction(plan, 2, ACTION_SET_MEETING_ALARM) {
                putExtra(EXTRA_LEAD_MINUTES, plan.alarmLeadMinutes)
            })
        }
        builder.addAction(0, "Plan Değil", planAction(plan, 4, ACTION_DISMISS_PLAN))

        if (plan.meetingUrl.isNotBlank()) {
            val joinPending = PendingIntent.getActivity(
                context,
                planNotificationId(plan) * 10 + 3,
                Intent(Intent.ACTION_VIEW, Uri.parse(plan.meetingUrl)),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, "Katıl", joinPending)
        }
        notifySafe(planNotificationId(plan), builder.build())
    }

    override fun showPossiblePlan(plan: MeetingNoteEntity, candidates: List<String>) {
        val builder = planBuilder(plan, CHANNEL_POSSIBLE_PLAN)
            .setContentTitle("Kesin mi? ${plan.title} · ${candidates.joinToString(" / ")}")
            .setContentText(quoteOf(plan))
            .setStyle(NotificationCompat.BigTextStyle().bigText(quoteOf(plan)))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
        candidates.takeLast(2).forEachIndexed { index, label ->
            builder.addAction(0, "$label kesin", planAction(plan, 5 + index, ACTION_CONFIRM_CANDIDATE) {
                putExtra(EXTRA_CANDIDATE, label)
            })
        }
        builder.addAction(0, "Plan Değil", planAction(plan, 4, ACTION_DISMISS_PLAN))
        notifySafe(planNotificationId(plan), builder.build())
    }

    override fun showPlanCancelled(plan: MeetingNoteEntity) {
        val notification = planBuilder(plan, CHANNEL_MEETING_CONFIRMED)
            .setContentTitle("İptal edildi: ${plan.title}")
            .setContentText("Bu plan için alarm çalmayacak.")
            .setStyle(NotificationCompat.BigTextStyle().bigText("Bu plan için alarm çalmayacak.\n${quoteOf(plan)}"))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        notifySafe(planNotificationId(plan), notification)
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
            .setContentText(subtitle.ifBlank { "Zaman Note alarmı çalıyor" })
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
            lines.add("• Planlar (${meetingsToday.size}):")
            meetingsToday.take(4).forEach { m ->
                val t = m.meetingTimeMillis?.takeIf { !m.isAllDay }?.let { TurkishTextUtils.formatTimeShort(it, zoneId) } ?: "Bugün"
                lines.add("  $t ${m.title} (${m.groupDisplayName})")
            }
        }
        if (notionDueToday.isNotEmpty()) {
            lines.add("• Bugün biten Notion görevleri (${notionDueToday.size}):")
            notionDueToday.take(4).forEach { n ->
                val t = n.dueTimeMillis?.let { TurkishTextUtils.formatTimeShort(it, zoneId) } ?: "--:--"
                lines.add("  $t ${n.title}")
            }
        }
        if (eventsToday.isNotEmpty()) {
            lines.add("• Kişisel etkinlikler (${eventsToday.size}):")
            eventsToday.take(3).forEach { e ->
                val t = TurkishTextUtils.formatTimeShort(e.startTimeMillis, zoneId)
                lines.add("  $t ${e.title}")
            }
        }

        val summary = buildString {
            val parts = mutableListOf<String>()
            if (meetingsToday.isNotEmpty()) parts.add("${meetingsToday.size} plan")
            if (notionDueToday.isNotEmpty()) parts.add("${notionDueToday.size} Notion bitişi")
            if (eventsToday.isNotEmpty()) parts.add("${eventsToday.size} etkinlik")
            append("Bugün: ")
            append(parts.joinToString(" · "))
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_DAILY_BRIEFING)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Günaydın — Zaman Note Sabah Özeti")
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
            .setContentTitle("Zaman Note aktif")
            .setContentText("WhatsApp planları ve Notion görevleri ($intervalMinutes dk aralıkla) izleniyor.")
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
