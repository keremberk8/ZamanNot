package com.zamannot.app

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.zamannot.app.data.db.ZamanNotDatabase
import com.zamannot.app.data.notion.NotionApiClient
import com.zamannot.app.data.notion.NotionSyncRepository
import com.zamannot.app.data.prefs.AppPreferences
import com.zamannot.app.domain.GeminiMeetingAnalyzer
import com.zamannot.app.domain.GeminiRestClient
import com.zamannot.app.domain.HybridMeetingAnalyzer
import com.zamannot.app.domain.OfflineTurkishMeetingAnalyzer
import com.zamannot.app.service.MeetingIngestionCoordinator
import com.zamannot.app.service.NotificationHelper

class AppContainer(private val context: Context) {
    val database: ZamanNotDatabase = ZamanNotDatabase.getInstance(context)
    val appPreferences: AppPreferences = AppPreferences(context)
    val notificationHelper: NotificationHelper = NotificationHelper(context)
    val geminiRestClient: GeminiRestClient = GeminiRestClient()
    val notionApiClient: NotionApiClient = NotionApiClient()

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
        trackedGroupDao = database.trackedGroupDao(),
        chatMessageDao = database.chatMessageDao(),
        meetingNoteDao = database.meetingNoteDao(),
        appPreferences = appPreferences,
        hybridAnalyzer = hybridMeetingAnalyzer,
        notificationHelper = notificationHelper
    )

    val notionSyncRepository = NotionSyncRepository(
        notionApiClient = notionApiClient,
        notionTaskDao = database.notionTaskDao(),
        appPreferences = appPreferences,
        geminiRestClient = geminiRestClient,
        notificationHelper = notificationHelper,
        isNetworkAvailable = isNetworkAvailable
    )
}
