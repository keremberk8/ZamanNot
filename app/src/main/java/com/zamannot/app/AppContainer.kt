package com.zamannot.app

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.zamannot.app.data.db.AlarmDao
import com.zamannot.app.data.db.CalendarEventDao
import com.zamannot.app.data.db.ChatMessageDao
import com.zamannot.app.data.db.MeetingNoteDao
import com.zamannot.app.data.db.NotionTaskDao
import com.zamannot.app.data.db.TrackedGroupDao
import com.zamannot.app.data.db.ZamanNotDatabase
import com.zamannot.app.data.notion.NotionApiClient
import com.zamannot.app.data.notion.NotionSyncRepository
import com.zamannot.app.data.prefs.AppPreferences
import com.zamannot.app.domain.GeminiMeetingAnalyzer
import com.zamannot.app.domain.GeminiRestClient
import com.zamannot.app.domain.HybridMeetingAnalyzer
import com.zamannot.app.domain.OfflineTurkishMeetingAnalyzer
import com.zamannot.app.service.AlarmScheduler
import com.zamannot.app.service.MeetingIngestionCoordinator
import com.zamannot.app.service.NotificationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(private val context: Context) {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val database: ZamanNotDatabase = ZamanNotDatabase.getInstance(context)
    val trackedGroupDao: TrackedGroupDao = database.trackedGroupDao()
    val chatMessageDao: ChatMessageDao = database.chatMessageDao()
    val meetingNoteDao: MeetingNoteDao = database.meetingNoteDao()
    val notionTaskDao: NotionTaskDao = database.notionTaskDao()
    val alarmDao: AlarmDao = database.alarmDao()
    val calendarEventDao: CalendarEventDao = database.calendarEventDao()

    val appPreferences: AppPreferences = AppPreferences(context)
    val notificationHelper: NotificationHelper = NotificationHelper(context)
    val geminiRestClient: GeminiRestClient = GeminiRestClient()
    val notionApiClient: NotionApiClient = NotionApiClient()
    val whatsAppBridgeClient = com.zamannot.app.service.WhatsAppBridgeClient()

    val isNetworkAvailable: () -> Boolean = {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val network = cm?.activeNetwork
        val caps = if (network != null) cm.getNetworkCapabilities(network) else null
        caps != null && (
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            )
    }

    val offlineAnalyzer = OfflineTurkishMeetingAnalyzer()
    val geminiMeetingAnalyzer = GeminiMeetingAnalyzer(client = geminiRestClient)
    val hybridMeetingAnalyzer = HybridMeetingAnalyzer(
        isNetworkAvailable = isNetworkAvailable,
        aiAnalyzer = geminiMeetingAnalyzer,
        offlineAnalyzer = offlineAnalyzer
    )

    val meetingIngestionCoordinator = MeetingIngestionCoordinator(
        trackedGroupDao = trackedGroupDao,
        chatMessageDao = chatMessageDao,
        meetingNoteDao = meetingNoteDao,
        getSettings = { appPreferences.getSettings() },
        ensureTrackingStart = { appPreferences.ensureGlobalEnabledTimestamp(it) },
        hybridAnalyzer = hybridMeetingAnalyzer,
        offlineAnalyzer = offlineAnalyzer,
        notifier = notificationHelper,
        onScheduleReminder = { plan, leadMinutes ->
            AlarmScheduler.createAndScheduleMeetingAlarm(
                context = context,
                alarmDao = alarmDao,
                meetingNoteDao = meetingNoteDao,
                meeting = plan,
                requestedLeadMinutes = leadMinutes
            )
            meetingNoteDao.getById(plan.id) ?: plan
        },
        onCancelMeetingAlarm = { meetingId ->
            val existingAlarm = alarmDao.getBySource(AlarmScheduler.SOURCE_MEETING, meetingId.toString())
            if (existingAlarm != null) {
                AlarmScheduler.cancelAlarm(context, existingAlarm.id)
                alarmDao.deleteById(existingAlarm.id)
            }
        },
        onMeetingChanged = {
            com.zamannot.app.widget.WidgetUpdater.refreshAll(context)
        }
    )

    val notionSyncRepository = NotionSyncRepository(
        notionApiClient = notionApiClient,
        notionTaskDao = notionTaskDao,
        appPreferences = appPreferences,
        geminiRestClient = geminiRestClient,
        notificationHelper = notificationHelper,
        isNetworkAvailable = isNetworkAvailable,
        onAfterSync = {
            com.zamannot.app.widget.WidgetUpdater.refreshAll(context)
        },
        onScheduleAlarm = { task, leadMinutes ->
            AlarmScheduler.createAndScheduleNotionAlarm(
                context = context,
                alarmDao = alarmDao,
                notionTaskDao = notionTaskDao,
                task = task,
                leadMinutes = leadMinutes
            )
        },
        onCancelAlarm = { pageId ->
            alarmDao.getBySource(AlarmScheduler.SOURCE_NOTION, pageId)?.let { existing ->
                AlarmScheduler.cancelAlarm(context, existing.id)
                alarmDao.deleteById(existing.id)
            }
            notionTaskDao.markAlarmSet(pageId, false)
        }
    )

    suspend fun syncWhatsAppBridgeOnce(): String {
        val settings = appPreferences.getSettings()
        if (!settings.whatsAppBridgeEnabled || !settings.isBridgeConfigured) {
            return "Köprü pasif."
        }
        val poll = whatsAppBridgeClient.pollMessages(
            rawBaseUrl = settings.whatsAppBridgeUrl,
            token = settings.whatsAppBridgeToken,
            sinceSeq = settings.whatsAppBridgeLastSeq
        )
        return poll.fold(
            onSuccess = { result ->
                var processed = 0
                for (msg in result.messages) {
                    meetingIngestionCoordinator.ingestMessage(msg)
                    processed++
                }
                val statusMsg = if (result.connected) {
                    "Köprü aktif · $processed yeni mesaj işlendi"
                } else {
                    "Köprü açık ama WhatsApp bağlı değil"
                }
                appPreferences.setWhatsAppBridgeSyncState(result.latestSeq, statusMsg)
                statusMsg
            },
            onFailure = { err ->
                val statusMsg = "Köprü hatası: ${err.message ?: "ulaşılamadı"}"
                appPreferences.setWhatsAppBridgeSyncState(settings.whatsAppBridgeLastSeq, statusMsg)
                statusMsg
            }
        )
    }

    init {
        appScope.launch {
            val settings = appPreferences.getSettings()
            if (settings.whatsAppTrackAll && settings.whatsAppGlobalEnabledAtMillis <= 0L) {
                appPreferences.ensureGlobalEnabledTimestamp()
            }
        }
    }
}
