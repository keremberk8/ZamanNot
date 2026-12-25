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
        const val CHANNEL_EXACT_ALARM = "channel_exact_alarm"
        const val CHANNEL_MONITORING = "channel_monitoring_service"

        const val EXTRA_OPEN_TAB = "extra_open_tab"
        const val TAB_MEETINGS = 0
        const val TAB_NOTION = 1

        const val ACTION_SET_MEETING_ALARM = "com.zamannot.app.ACTION_SET_MEETING_ALARM"
        const val EXTRA_LEAD_MINUTES = "extra_lead_minutes"
        const val EXTRA_NOTIFICATION_ID = "extra_notification_id"
        const val MONITORING_NOTIFICATION_ID = 9001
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

        val monitoringChannel = NotificationChannel(
            CHANNEL_MONITORING,
            context.getString(R.string.channel_monitoring_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = context.getString(R.string.channel_monitoring_desc)
            setShowBadge(false)
        }

        manager.createNotificationChannels(
            listOf(meetingChannel, notionChannel, exactAlarmChannel, monitoringChannel)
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

        val notification = NotificationCompat.Builder(context, CHANNEL_MEETING_CONFIRMED)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText("$body\n\nAlarm kurmak ister misin?"))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setContentIntent(openPending)
            .setAutoCancel(true)
            .addAction(0, "Alarm Kur", alarmNowPending)
            .addAction(0, "15 dk Önce Kur", alarm15Pending)
            .build()

        notifySafe(notificationId, notification)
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

    fun showNotionTaskNotification(task: NotionTaskEntity) {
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

        val builder = NotificationCompat.Builder(context, CHANNEL_NOTION_TASKS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Yeni Notion Görevi (${task.databaseTitle})")
            .setContentText("${task.title} · ${task.matchReason}")
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText("${task.title}\n${task.matchReason}" +
                        if (task.descriptionSnippet.isNotBlank()) "\n${task.descriptionSnippet}" else "")
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setContentIntent(openAppPending)
            .setAutoCancel(true)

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

    fun showExactAlarmFiringNotification(title: String, body: String) {
        val notificationId = 7000 + (title.hashCode() and 0x0FFF)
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

        val notification = NotificationCompat.Builder(context, CHANNEL_EXACT_ALARM)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("⏰ $title")
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setContentIntent(openPending)
            .setAutoCancel(true)
            .setFullScreenIntent(openPending, true)
            .build()

        notifySafe(notificationId, notification)
    }

    fun buildMonitoringNotification(intervalMinutes: Int): Notification {
        val openIntent = Intent(context, MainActivity::class.java).apply {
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
