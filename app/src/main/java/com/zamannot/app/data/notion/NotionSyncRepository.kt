package com.zamannot.app.data.notion

import com.zamannot.app.data.db.NotionTaskDao
import com.zamannot.app.data.db.NotionTaskEntity
import com.zamannot.app.data.prefs.AppPreferences
import com.zamannot.app.domain.GeminiRestClient
import com.zamannot.app.domain.NotionMatchResult
import com.zamannot.app.domain.NotionRelevanceMatcher
import com.zamannot.app.service.NotificationHelper
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class NotionSyncOutcome(
    val success: Boolean,
    val totalScanned: Int,
    val databaseCount: Int,
    val newlyNotifiedCount: Int,
    val isBaselineSync: Boolean,
    val message: String
)

class NotionSyncRepository(
    private val notionApiClient: NotionApiClient,
    private val notionTaskDao: NotionTaskDao,
    private val appPreferences: AppPreferences,
    private val geminiRestClient: GeminiRestClient,
    private val notificationHelper: NotificationHelper,
    private val isNetworkAvailable: () -> Boolean
) {
    private val syncMutex = Mutex()

    suspend fun syncNow(): NotionSyncOutcome = syncMutex.withLock {
        val settings = appPreferences.getSettings()
        if (!settings.hasNotionToken) {
            return@withLock NotionSyncOutcome(
                success = false,
                totalScanned = 0,
                databaseCount = 0,
                newlyNotifiedCount = 0,
                isBaselineSync = false,
                message = "Notion entegrasyon anahtarı (token) girilmemiş."
            )
        }
        if (!isNetworkAvailable()) {
            return@withLock NotionSyncOutcome(
                success = false,
                totalScanned = 0,
                databaseCount = 0,
                newlyNotifiedCount = 0,
                isBaselineSync = false,
                message = "İnternet bağlantısı yok. Bağlanınca otomatik kontrol edilecek."
            )
        }

        val now = System.currentTimeMillis()
        try {
            val (dbMap, candidates) = notionApiClient.fetchWorkspaceTasks(settings.notionToken)
            val isBaseline = !settings.notionBaselineInitialized
            val matchedPairs = mutableListOf<Pair<com.zamannot.app.domain.NotionCandidateTask, NotionMatchResult>>()
            val unmatchedNewForAi = mutableListOf<com.zamannot.app.domain.NotionCandidateTask>()

            for (task in candidates) {
                val match = NotionRelevanceMatcher.match(
                    task = task,
                    userId = settings.notionUserId,
                    userName = settings.notionUserName,
                    userEmail = settings.notionUserEmail,
                    interestKeywords = settings.notionInterestKeywords,
                    notifyAll = settings.notionNotifyAll
                )
                if (match != null) {
                    matchedPairs.add(task to match)
                } else if (!isBaseline && settings.aiEnabled && settings.hasGeminiKey) {
                    val existing = notionTaskDao.getById(task.pageId)
                    if (existing == null && task.createdTimeMillis >= now - 48 * 3600_000L) {
                        unmatchedNewForAi.add(task)
                    }
                }
            }

            // Optional Gemini semantic matching for new unmatched tasks when online
            if (!isBaseline && unmatchedNewForAi.isNotEmpty() && settings.aiEnabled && settings.hasGeminiKey) {
                val semanticHits = geminiRestClient.evaluateNotionTasksSemantic(
                    apiKey = settings.geminiApiKey,
                    model = settings.geminiModel,
                    userName = settings.notionUserName,
                    keywords = settings.notionInterestKeywords,
                    candidates = unmatchedNewForAi.map {
                        it.pageId to "${it.databaseTitle} | ${it.title} | ${it.tags.joinToString(",")} | ${it.descriptionSnippet}"
                    }
                )
                for (task in unmatchedNewForAi) {
                    val aiReason = semanticHits[task.pageId] ?: continue
                    matchedPairs.add(task to NotionMatchResult("AI_SEMANTIC", "AI: $aiReason"))
                }
            }

            var notifiedCount = 0
            for ((task, match) in matchedPairs) {
                val existing = notionTaskDao.getById(task.pageId)
                if (isBaseline) {
                    // Silent baseline: save existing matching tasks without flooding notifications
                    notionTaskDao.upsert(
                        NotionTaskEntity(
                            pageId = task.pageId,
                            databaseId = task.databaseId,
                            databaseTitle = task.databaseTitle,
                            title = task.title,
                            statusText = task.statusText,
                            assigneesText = task.assigneeNames.joinToString(", "),
                            tagsText = task.tags.joinToString(", "),
                            descriptionSnippet = task.descriptionSnippet,
                            dueDateIso = task.dueDateIso,
                            dueTimeMillis = task.dueTimeMillis,
                            notionUrl = task.notionUrl,
                            matchReason = match.matchReason,
                            matchType = match.matchType,
                            isRead = true,
                            isNotified = true,
                            alarmSet = existing?.alarmSet ?: false,
                            createdTimeMillis = task.createdTimeMillis,
                            lastEditedTimeMillis = task.lastEditedTimeMillis,
                            discoveredAtMillis = existing?.discoveredAtMillis ?: now
                        )
                    )
                } else if (existing == null || !existing.isNotified) {
                    val entity = NotionTaskEntity(
                        pageId = task.pageId,
                        databaseId = task.databaseId,
                        databaseTitle = task.databaseTitle,
                        title = task.title,
                        statusText = task.statusText,
                        assigneesText = task.assigneeNames.joinToString(", "),
                        tagsText = task.tags.joinToString(", "),
                        descriptionSnippet = task.descriptionSnippet,
                        dueDateIso = task.dueDateIso,
                        dueTimeMillis = task.dueTimeMillis,
                        notionUrl = task.notionUrl,
                        matchReason = match.matchReason,
                        matchType = match.matchType,
                        isRead = false,
                        isNotified = false,
                        alarmSet = existing?.alarmSet ?: false,
                        createdTimeMillis = task.createdTimeMillis,
                        lastEditedTimeMillis = task.lastEditedTimeMillis,
                        discoveredAtMillis = now
                    )
                    notionTaskDao.upsert(entity)
                    notificationHelper.showNotionTaskNotification(entity)
                    notionTaskDao.markNotified(entity.pageId)
                    notifiedCount++
                } else {
                    // Already notified: keep fields fresh silently
                    notionTaskDao.upsert(
                        existing.copy(
                            databaseTitle = task.databaseTitle,
                            title = task.title,
                            statusText = task.statusText,
                            assigneesText = task.assigneeNames.joinToString(", "),
                            tagsText = task.tags.joinToString(", "),
                            descriptionSnippet = task.descriptionSnippet,
                            dueDateIso = task.dueDateIso,
                            dueTimeMillis = task.dueTimeMillis,
                            notionUrl = task.notionUrl,
                            matchReason = match.matchReason,
                            matchType = match.matchType,
                            lastEditedTimeMillis = task.lastEditedTimeMillis
                        )
                    )
                }
            }

            val summaryMsg = if (isBaseline) {
                "İlk tarama tamam: ${dbMap.size} veritabanı, ${matchedPairs.size} mevcut görev sessizce kaydedildi."
            } else {
                "${candidates.size} kayıt tarandı (${dbMap.size} veritabanı) · $notifiedCount yeni bildirim."
            }
            appPreferences.markNotionSyncResult(
                baselineInitialized = true,
                timestampMillis = now,
                statusMessage = summaryMsg
            )

            NotionSyncOutcome(
                success = true,
                totalScanned = candidates.size,
                databaseCount = dbMap.size,
                newlyNotifiedCount = notifiedCount,
                isBaselineSync = isBaseline,
                message = summaryMsg
            )
        } catch (e: Exception) {
            val err = "Notion senkron hatası: ${e.message ?: "Bilinmeyen hata"}"
            appPreferences.markNotionSyncResult(
                baselineInitialized = settings.notionBaselineInitialized,
                timestampMillis = now,
                statusMessage = err
            )
            NotionSyncOutcome(
                success = false,
                totalScanned = 0,
                databaseCount = 0,
                newlyNotifiedCount = 0,
                isBaselineSync = false,
                message = err
            )
        }
    }
}
