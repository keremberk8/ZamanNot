package com.zamannot.app.data.notion

import com.zamannot.app.data.db.NotionTaskDao
import com.zamannot.app.data.db.NotionTaskEntity
import com.zamannot.app.data.prefs.AppPreferences
import com.zamannot.app.data.prefs.AppSettings
import com.zamannot.app.domain.GeminiRestClient
import com.zamannot.app.domain.NotionCandidateTask
import com.zamannot.app.domain.NotionMatchResult
import com.zamannot.app.domain.NotionPlanning
import com.zamannot.app.domain.NotionRelevanceMatcher
import com.zamannot.app.domain.TurkishTextUtils
import com.zamannot.app.service.NotificationHelper
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class NotionSyncOutcome(
    val success: Boolean,
    val totalScanned: Int,
    val databaseCount: Int,
    val newlyNotifiedCount: Int,
    val isBaselineSync: Boolean,
    val message: String,
    val deadlineRemindersSent: Int = 0
)

class NotionSyncRepository(
    private val notionApiClient: NotionApiClient,
    private val notionTaskDao: NotionTaskDao,
    private val appPreferences: AppPreferences,
    private val geminiRestClient: GeminiRestClient,
    private val notificationHelper: NotificationHelper,
    private val isNetworkAvailable: () -> Boolean,
    private val onAfterSync: () -> Unit = {},
    private val onScheduleAlarm: suspend (NotionTaskEntity, Int) -> Unit = { _, _ -> },
    private val onCancelAlarm: suspend (String) -> Unit = {}
) {
    private val syncMutex = Mutex()

    suspend fun syncNow(): NotionSyncOutcome = syncMutex.withLock {
        val settings = appPreferences.getSettings()
        val now = System.currentTimeMillis()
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
            val reminders = checkDeadlineRemindersLocked(settings, now)
            return@withLock NotionSyncOutcome(
                success = false,
                totalScanned = 0,
                databaseCount = 0,
                newlyNotifiedCount = 0,
                isBaselineSync = false,
                message = "İnternet bağlantısı yok. Bağlanınca otomatik kontrol edilecek.",
                deadlineRemindersSent = reminders
            )
        }

        try {
            val (dbMap, candidates) = notionApiClient.fetchWorkspaceTasks(settings.notionToken)
            val isBaseline = !settings.notionBaselineInitialized
            val matchedPairs = mutableListOf<Pair<NotionCandidateTask, NotionMatchResult>>()
            val unmatchedNewForAi = mutableListOf<NotionCandidateTask>()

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
                } else if (!isBaseline && settings.isAiActive) {
                    val existing = notionTaskDao.getById(task.pageId)
                    if (existing == null && task.createdTimeMillis >= now - 48 * 3600_000L) {
                        unmatchedNewForAi.add(task)
                    }
                }
            }

            // Optional Gemini semantic matching for new unmatched tasks when AI is configured & online
            if (!isBaseline && unmatchedNewForAi.isNotEmpty() && settings.isAiActive) {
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
                    matchedPairs.add(
                        task to NotionMatchResult(
                            matchType = "AI_SEMANTIC",
                            matchReason = "AI: $aiReason",
                            isPriority = true
                        )
                    )
                }
            }

            var notifiedCount = 0
            for ((task, match) in matchedPairs) {
                val existing = notionTaskDao.getById(task.pageId)
                // Someone can hand me a task that was already announced as somebody else's
                val newlyMine = existing != null && match.matchType == "ASSIGNED" && existing.matchType != "ASSIGNED"
                val dueChanged = existing != null && existing.dueTimeMillis != task.dueTimeMillis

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
                            discoveredAtMillis = existing?.discoveredAtMillis ?: now,
                            isCompleted = existing?.isCompleted ?: false,
                            deadlineReminderSent = existing?.deadlineReminderSent ?: false
                        )
                    )
                } else if (existing == null || !existing.isNotified || newlyMine) {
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
                        discoveredAtMillis = now,
                        isCompleted = existing?.isCompleted ?: false,
                        deadlineReminderSent = existing?.deadlineReminderSent ?: false
                    )
                    notionTaskDao.upsert(entity)
                    notificationHelper.showNotionTaskNotification(
                        task = entity,
                        isPriority = match.isPriority
                    )
                    notionTaskDao.markNotified(entity.pageId)
                    notifiedCount++
                } else {
                    // Already notified: refresh metadata while preserving local completion/reminder state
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
                            lastEditedTimeMillis = task.lastEditedTimeMillis,
                            deadlineReminderSent = if (dueChanged) false else existing.deadlineReminderSent
                        )
                    )
                }
                updateAlarm(task, existing, settings, now)
            }

            // Evaluate upcoming uncompleted Notion task deadlines within user's reminder window
            val deadlineRemindersSent = checkDeadlineRemindersLocked(settings, now)

            val summaryMsg = if (isBaseline) {
                "İlk tarama tamam: ${dbMap.size} veritabanı, ${matchedPairs.size} mevcut görev sessizce kaydedildi."
            } else {
                buildString {
                    append("${candidates.size} kayıt tarandı (${dbMap.size} veritabanı) · $notifiedCount yeni bildirim")
                    if (deadlineRemindersSent > 0) {
                        append(" · $deadlineRemindersSent bitiş hatırlatması")
                    }
                    append(".")
                }
            }
            appPreferences.markNotionSyncResult(
                baselineInitialized = true,
                timestampMillis = now,
                statusMessage = summaryMsg
            )
            onAfterSync()

            NotionSyncOutcome(
                success = true,
                totalScanned = candidates.size,
                databaseCount = dbMap.size,
                newlyNotifiedCount = notifiedCount,
                isBaselineSync = isBaseline,
                message = summaryMsg,
                deadlineRemindersSent = deadlineRemindersSent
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

    /** Meetings get an alarm by themselves; it moves with the date and leaves with the task. */
    private suspend fun updateAlarm(
        task: NotionCandidateTask,
        previous: NotionTaskEntity?,
        settings: AppSettings,
        nowMillis: Long
    ) {
        val saved = notionTaskDao.getById(task.pageId) ?: return
        val action = NotionPlanning.alarmAction(
            isMeeting = NotionPlanning.isMeeting(saved.title, saved.tagsText, saved.databaseTitle),
            isClosed = saved.isCompleted || NotionPlanning.isClosed(saved.statusText),
            dueMillis = saved.dueTimeMillis,
            previousDueMillis = previous?.dueTimeMillis,
            isNew = previous == null,
            hasAlarm = saved.alarmSet,
            autoEnabled = settings.autoReminderEnabled,
            nowMillis = nowMillis
        )
        when (action) {
            NotionPlanning.AlarmAction.SET -> onScheduleAlarm(saved, settings.defaultAlarmLeadMinutes)
            NotionPlanning.AlarmAction.CANCEL -> onCancelAlarm(saved.pageId)
            NotionPlanning.AlarmAction.KEEP -> Unit
        }
    }

    suspend fun checkDeadlineReminders(nowMillis: Long = System.currentTimeMillis()): Int =
        syncMutex.withLock {
            val settings = appPreferences.getSettings()
            checkDeadlineRemindersLocked(settings, nowMillis)
        }

    private suspend fun checkDeadlineRemindersLocked(
        settings: AppSettings,
        nowMillis: Long
    ): Int {
        val reminderMinutes = settings.notionDeadlineReminderMinutes
        if (reminderMinutes <= 0) return 0

        val windowEndMillis = nowMillis + reminderMinutes * 60_000L
        val upcoming = notionTaskDao.getUpcomingDueUnreminded(
            nowMillis = nowMillis,
            windowEndMillis = windowEndMillis
        )
        var sentCount = 0
        for (task in upcoming) {
            val dueMillis = task.dueTimeMillis ?: continue
            val countdown = TurkishTextUtils.formatDeadlineCountdown(
                targetMillis = dueMillis,
                nowMillis = nowMillis,
                zoneId = java.time.ZoneId.systemDefault()
            )
            notificationHelper.showNotionDeadlineReminderNotification(
                task = task,
                countdownText = countdown.text
            )
            notionTaskDao.markDeadlineReminderSent(task.pageId)
            sentCount++
        }
        return sentCount
    }
}
