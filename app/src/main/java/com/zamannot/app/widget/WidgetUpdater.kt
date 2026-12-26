package com.zamannot.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.zamannot.app.MainActivity
import com.zamannot.app.R
import com.zamannot.app.ZamanNotApplication
import com.zamannot.app.domain.TurkishTextUtils
import com.zamannot.app.service.NotificationHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.ZoneId

object WidgetUpdater {
    const val ACTION_REFRESH_WIDGET = "com.zamannot.app.ACTION_REFRESH_WIDGET"

    fun refreshAll(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        val ids = manager.getAppWidgetIds(ComponentName(context, ZamanNotWidgetProvider::class.java))
        if (ids.isEmpty()) return
        val intent = Intent(context, ZamanNotWidgetProvider::class.java).apply {
            action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
        }
        context.sendBroadcast(intent)
    }

    suspend fun buildAndApply(
        context: Context,
        manager: AppWidgetManager,
        widgetIds: IntArray
    ) = withContext(Dispatchers.IO) {
        if (widgetIds.isEmpty()) return@withContext
        val app = context.applicationContext as? ZamanNotApplication ?: return@withContext
        val now = System.currentTimeMillis()
        val zoneId = ZoneId.systemDefault()

        val nextMeeting = runCatching {
            app.container.meetingNoteDao.getUpcomingConfirmed(now - 10 * 60_000L).firstOrNull()
        }.getOrNull()

        val nextNotion = runCatching {
            app.container.notionTaskDao.getUncompletedWithDueDate()
                .firstOrNull { (it.dueTimeMillis ?: 0L) >= now - 3600_000L }
        }.getOrNull()

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            putExtra(NotificationHelper.EXTRA_OPEN_TAB, NotificationHelper.TAB_MEETINGS)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openAppPending = PendingIntent.getActivity(
            context,
            8801,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val refreshIntent = Intent(context, ZamanNotWidgetProvider::class.java).apply {
            action = ACTION_REFRESH_WIDGET
        }
        val refreshPending = PendingIntent.getBroadcast(
            context,
            8802,
            refreshIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val meetingTitle: String
        val meetingSub: String
        if (nextMeeting != null && nextMeeting.meetingTimeMillis != null) {
            val dt = TurkishTextUtils.formatPlanWhen(nextMeeting.meetingTimeMillis, nextMeeting.isAllDay, now, zoneId)
            val cd = if (nextMeeting.isAllDay) "gün boyu" else formatCompactCountdown(nextMeeting.meetingTimeMillis, now)
            meetingTitle = "${nextMeeting.title} · $dt"
            meetingSub = "${nextMeeting.groupDisplayName} · $cd"
        } else {
            meetingTitle = "Yaklaşan plan yok"
            meetingSub = "WhatsApp takibi aktif"
        }

        val notionLine = if (nextNotion != null && nextNotion.dueTimeMillis != null) {
            val cd = TurkishTextUtils.formatDeadlineCountdown(nextNotion.dueTimeMillis, now, zoneId).text
            "${nextNotion.title} ($cd)"
        } else {
            "Yaklaşan Notion bitişi yok"
        }

        for (id in widgetIds) {
            val views = RemoteViews(context.packageName, R.layout.widget_zamannot).apply {
                setTextViewText(R.id.widget_meeting_text, meetingTitle)
                setTextViewText(R.id.widget_meeting_sub, meetingSub)
                setTextViewText(R.id.widget_notion_text, notionLine)
                setOnClickPendingIntent(R.id.widget_root, openAppPending)
                setOnClickPendingIntent(R.id.widget_refresh_btn, refreshPending)
            }
            manager.updateAppWidget(id, views)
        }
    }

    private fun formatCompactCountdown(targetMillis: Long, nowMillis: Long): String {
        val diff = Duration.ofMillis(targetMillis - nowMillis)
        if (diff.isNegative) return "Şimdi"
        val totalMinutes = diff.toMinutes()
        val days = totalMinutes / (24 * 60)
        val hours = (totalMinutes % (24 * 60)) / 60
        val mins = totalMinutes % 60
        return when {
            days > 0 -> "$days gün $hours sa sonra"
            hours > 0 -> "$hours sa $mins dk sonra"
            else -> "$mins dk sonra"
        }
    }
}
