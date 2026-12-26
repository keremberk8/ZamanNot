package com.zamannot.app.service

import com.zamannot.app.data.db.ChatMessageDao
import com.zamannot.app.data.db.ChatMessageEntity
import com.zamannot.app.data.db.MeetingNoteDao
import com.zamannot.app.data.db.MeetingNoteEntity
import com.zamannot.app.data.db.TrackedGroupDao
import com.zamannot.app.data.db.TrackedGroupEntity
import com.zamannot.app.data.prefs.AppPreferences
import com.zamannot.app.domain.ActiveMeetingContext
import com.zamannot.app.domain.AnalyzerMessage
import com.zamannot.app.domain.HybridMeetingAnalyzer
import com.zamannot.app.domain.MeetingAnalysisResult
import com.zamannot.app.domain.MeetingStatus
import com.zamannot.app.domain.TurkishTextUtils
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class IngestionResult(
    val status: String,
    val meetingNote: MeetingNoteEntity? = null,
    val engineUsed: String? = null
)

data class ImportBatchResult(
    val totalMessages: Int,
    val confirmedCount: Int,
    val discussingCount: Int
)

class MeetingIngestionCoordinator(
    private val trackedGroupDao: TrackedGroupDao,
    private val chatMessageDao: ChatMessageDao,
    private val meetingNoteDao: MeetingNoteDao,
    private val appPreferences: AppPreferences,
    private val hybridAnalyzer: HybridMeetingAnalyzer,
    private val notificationHelper: NotificationHelper,
    private val onCancelMeetingAlarm: suspend (Long) -> Unit = {},
    private val onMeetingChanged: () -> Unit = {},
    private val json: Json = Json { ignoreUnknownKeys = true },
    private val zoneId: ZoneId = ZoneId.systemDefault()
) {
    private val ingestionMutex = Mutex()
    private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm", TurkishTextUtils.TR_LOCALE)
    private val dateTimeFormatter = DateTimeFormatter.ofPattern("d MMM HH:mm", TurkishTextUtils.TR_LOCALE)

    suspend fun ingestImportedMessages(
        messages: List<ParsedWhatsAppMessage>,
        nowMillis: Long = System.currentTimeMillis()
    ): ImportBatchResult {
        var confirmed = 0
        var discussing = 0
        for (msg in messages) {
            val res = ingestMessage(message = msg, nowMillis = nowMillis, bypassTimestampGate = true)
            when (res.meetingNote?.status) {
                MeetingStatus.CONFIRMED.name -> confirmed++
                MeetingStatus.DISCUSSING.name -> discussing++
            }
        }
        return ImportBatchResult(messages.size, confirmed, discussing)
    }

    suspend fun ingestMessage(
        message: ParsedWhatsAppMessage,
        nowMillis: Long = System.currentTimeMillis(),
        bypassTimestampGate: Boolean = false
    ): IngestionResult = ingestionMutex.withLock {
        val preview = if (message.isGroup && message.senderName.isNotBlank()) {
            "${message.senderName}: ${message.messageText.take(80)}"
        } else {
            message.messageText.take(80)
        }

        // 1. Auto-discover WhatsApp group or individual contact and keep metadata fresh
        var group = trackedGroupDao.getByKey(message.groupKey)
        if (group == null) {
            group = TrackedGroupEntity(
                groupKey = message.groupKey,
                displayName = message.groupDisplayName,
                packageName = message.packageName,
                isTracked = false,
                enabledAtMillis = 0L,
                lastMessagePreview = preview,
                lastMessageTimeMillis = message.timestampMillis,
                messageCount = 1,
                isGroup = message.isGroup,
                isMuted = false
            )
            trackedGroupDao.upsert(group)
        } else {
            trackedGroupDao.recordMessageMetadata(
                groupKey = group.groupKey,
                displayName = message.groupDisplayName,
                packageName = message.packageName,
                preview = preview,
                timeMillis = message.timestampMillis
            )
            if (group.isGroup != message.isGroup) {
                trackedGroupDao.updateIsGroup(group.groupKey, message.isGroup)
                group = group.copy(isGroup = message.isGroup)
            }
            group = group.copy(
                displayName = message.groupDisplayName,
                packageName = message.packageName,
                lastMessagePreview = preview,
                lastMessageTimeMillis = message.timestampMillis
            )
        }

        // 2. Evaluate tracking mode: Global (all except muted) vs Selected (tracked && !muted)
        val settings = appPreferences.getSettings()
        if (!bypassTimestampGate && group.isMuted) {
            return@withLock IngestionResult("Sohbet takibi kapalı, atlandı.")
        }

        val effectiveEnabledAtMillis = if (bypassTimestampGate) {
            nowMillis - 48L * 3600_000L
        } else if (settings.whatsAppTrackAll) {
            val globalEnabledAt = if (settings.whatsAppGlobalEnabledAtMillis > 0L) {
                settings.whatsAppGlobalEnabledAtMillis
            } else {
                appPreferences.ensureGlobalEnabledTimestamp(nowMillis)
            }
            maxOf(group.enabledAtMillis, globalEnabledAt)
        } else {
            if (!group.isTracked) {
                return@withLock IngestionResult("Sohbet takip listesinde değil (keşfedildi).")
            }
            group.enabledAtMillis
        }

        // 3. Strictly skip stale messages sent before tracking/install began
        if (!bypassTimestampGate && !WhatsAppNotificationParser.isAllowedTimestamp(message.timestampMillis, effectiveEnabledAtMillis)) {
            return@withLock IngestionResult("Eski mesaj atlandı.")
        }

        // 4. Deduplicate and store message
        val insertId = chatMessageDao.insertIgnore(
            ChatMessageEntity(
                dedupKey = message.dedupKey,
                groupKey = message.groupKey,
                groupDisplayName = message.groupDisplayName,
                senderName = message.senderName,
                messageText = message.messageText,
                timestampMillis = message.timestampMillis,
                receivedAtMillis = nowMillis
            )
        )
        if (insertId == -1L) {
            return@withLock IngestionResult("Yinelenen mesaj atlandı.")
        }

        // 5. Maintenance: expire past meetings & prune old chat messages. The window must exceed the 48 h
        // import range, otherwise an imported message is deleted again before it is analysed.
        chatMessageDao.pruneOldMessages(nowMillis - 72 * 3600_000L)
        meetingNoteDao.expirePastMeetings(
            nowMillis = nowMillis,
            expireThresholdMillis = nowMillis - 15 * 60_000L
        )

        // 6. Load recent conversation window & active meeting context
        // The analyzer treats the last entry as the message to interpret, so late arrivals (bridge backlog,
        // imports) must not be shadowed by newer messages that are already stored.
        val earlierMessages = chatMessageDao.getRecentMessages(message.groupKey, limit = 60)
            .filter { it.id != insertId && it.timestampMillis <= message.timestampMillis }
            .takeLast(17)
            .map {
                AnalyzerMessage(
                    id = it.id,
                    sender = it.senderName,
                    text = it.messageText,
                    timestampMillis = it.timestampMillis
                )
            }
        val analyzerMessages = earlierMessages + AnalyzerMessage(
            id = insertId,
            sender = message.senderName,
            text = message.messageText,
            timestampMillis = message.timestampMillis
        )
        // Abandoned discussions must not lend their old candidate times to a new plan
        val activeEntity = meetingNoteDao.getLatestActiveForGroup(message.groupKey)?.takeUnless {
            it.status == MeetingStatus.DISCUSSING.name && nowMillis - it.updatedAtMillis > 48 * 3600_000L
        }
        if (activeEntity != null && message.timestampMillis < activeEntity.sourceMessageTimeMillis) {
            return@withLock IngestionResult("Daha yeni bir karar var, eski mesaj atlandı.")
        }
        val activeContext = activeEntity?.let {
            val status = MeetingStatus.fromStringOrNull(it.status) ?: return@let null
            ActiveMeetingContext(
                id = it.id,
                title = it.title,
                status = status,
                candidateTimes = decodeStringList(it.candidateTimesJson),
                meetingTimeMillis = it.meetingTimeMillis
            )
        }

        // 7. Run offline-first Turkish NLP (with optional online Gemini AI when configured)
        val analysis = hybridAnalyzer.analyze(
            aiEnabled = settings.isAiActive,
            geminiApiKey = settings.geminiApiKey,
            geminiModel = settings.geminiModel,
            groupDisplayName = message.groupDisplayName,
            messages = analyzerMessages,
            activeMeeting = activeContext,
            nowMillis = nowMillis,
            customKeywords = settings.whatsAppKeywords
        ) ?: return@withLock IngestionResult("Toplantı saati tespit edilmedi.")

        // 8. Persist state transition (never sets alarms automatically — prompts user instead)
        val savedNote = applyAnalysisResult(
            group = group,
            activeEntity = activeEntity,
            result = analysis,
            defaultAlarmLeadMinutes = settings.defaultAlarmLeadMinutes,
            nowMillis = nowMillis
        )

        IngestionResult(
            status = when (analysis.status) {
                MeetingStatus.DISCUSSING -> "Saatler tartışılıyor olarak işaretlendi."
                MeetingStatus.CONFIRMED -> if (analysis.isReschedule) {
                    "Toplantı saati güncellendi ve not alındı!"
                } else {
                    "Toplantı saati kesinleşti ve not alındı!"
                }
                MeetingStatus.CANCELLED -> "Toplantı iptal edildi."
                else -> "İşlendi."
            },
            meetingNote = savedNote,
            engineUsed = analysis.engine.name
        )
    }

    private suspend fun applyAnalysisResult(
        group: TrackedGroupEntity,
        activeEntity: MeetingNoteEntity?,
        result: MeetingAnalysisResult,
        defaultAlarmLeadMinutes: Int,
        nowMillis: Long
    ): MeetingNoteEntity? {
        val status = result.status ?: return null
        val candidatesJson = json.encodeToString(result.candidateTimes)
        val trailJson = json.encodeToString(result.discussionTrail)
        val effectiveMeetingUrl = result.meetingUrl?.takeIf { it.isNotBlank() }
            ?: activeEntity?.meetingUrl.orEmpty()

        return when (status) {
            MeetingStatus.DISCUSSING -> {
                if (activeEntity != null && activeEntity.status == MeetingStatus.DISCUSSING.name) {
                    val updated = activeEntity.copy(
                        title = result.title,
                        candidateTimesJson = candidatesJson,
                        noteText = result.noteSummary,
                        sourceSender = result.sourceSender,
                        sourceMessageText = result.sourceMessageText,
                        sourceMessageTimeMillis = result.sourceMessageTimeMillis,
                        discussionTrailJson = trailJson,
                        engineUsed = result.engine.name,
                        updatedAtMillis = nowMillis,
                        meetingUrl = effectiveMeetingUrl
                    )
                    meetingNoteDao.update(updated)
                    onMeetingChanged()
                    updated
                } else {
                    val newEntity = MeetingNoteEntity(
                        groupKey = group.groupKey,
                        groupDisplayName = group.displayName,
                        title = result.title,
                        status = MeetingStatus.DISCUSSING.name,
                        candidateTimesJson = candidatesJson,
                        meetingTimeMillis = null,
                        noteText = result.noteSummary,
                        sourceSender = result.sourceSender,
                        sourceMessageText = result.sourceMessageText,
                        sourceMessageTimeMillis = result.sourceMessageTimeMillis,
                        discussionTrailJson = trailJson,
                        engineUsed = result.engine.name,
                        alarmLeadMinutes = defaultAlarmLeadMinutes,
                        createdAtMillis = nowMillis,
                        updatedAtMillis = nowMillis,
                        meetingUrl = effectiveMeetingUrl
                    )
                    val id = meetingNoteDao.insert(newEntity)
                    onMeetingChanged()
                    newEntity.copy(id = id)
                }
            }

            MeetingStatus.CONFIRMED -> {
                val confirmedMillis = result.confirmedTimeMillis ?: return null
                // Strict future safety check
                if (confirmedMillis <= nowMillis - 60_000L) return null

                val formattedDt = Instant.ofEpochMilli(confirmedMillis).atZone(zoneId).format(dateTimeFormatter)
                val formattedTime = Instant.ofEpochMilli(confirmedMillis).atZone(zoneId).format(timeFormatter)
                val noteBody = result.noteSummary.ifBlank {
                    "${group.displayName} · ${result.title} — $formattedDt"
                }

                val shouldNotify: Boolean
                val persisted: MeetingNoteEntity
                if (activeEntity != null && activeEntity.status == MeetingStatus.DISCUSSING.name) {
                    persisted = activeEntity.copy(
                        title = result.title,
                        status = MeetingStatus.CONFIRMED.name,
                        candidateTimesJson = candidatesJson,
                        meetingTimeMillis = confirmedMillis,
                        noteText = noteBody,
                        sourceSender = result.sourceSender,
                        sourceMessageText = result.sourceMessageText,
                        sourceMessageTimeMillis = result.sourceMessageTimeMillis,
                        discussionTrailJson = trailJson,
                        engineUsed = result.engine.name,
                        alarmSet = false,
                        alarmTimeMillis = null,
                        updatedAtMillis = nowMillis,
                        meetingUrl = effectiveMeetingUrl
                    )
                    meetingNoteDao.update(persisted)
                    shouldNotify = true
                } else if (activeEntity != null && activeEntity.status == MeetingStatus.CONFIRMED.name &&
                    (result.isReschedule || activeEntity.meetingTimeMillis != confirmedMillis)
                ) {
                    val timeChanged = activeEntity.meetingTimeMillis != confirmedMillis
                    if (timeChanged && activeEntity.alarmSet) {
                        onCancelMeetingAlarm(activeEntity.id)
                    }
                    persisted = activeEntity.copy(
                        title = result.title,
                        candidateTimesJson = candidatesJson,
                        meetingTimeMillis = confirmedMillis,
                        noteText = noteBody,
                        sourceSender = result.sourceSender,
                        sourceMessageText = result.sourceMessageText,
                        sourceMessageTimeMillis = result.sourceMessageTimeMillis,
                        discussionTrailJson = trailJson,
                        engineUsed = result.engine.name,
                        alarmSet = if (timeChanged) false else activeEntity.alarmSet,
                        alarmTimeMillis = if (timeChanged) null else activeEntity.alarmTimeMillis,
                        updatedAtMillis = nowMillis,
                        meetingUrl = effectiveMeetingUrl
                    )
                    meetingNoteDao.update(persisted)
                    shouldNotify = timeChanged
                } else if (activeEntity != null && activeEntity.status == MeetingStatus.CONFIRMED.name &&
                    activeEntity.meetingTimeMillis == confirmedMillis
                ) {
                    persisted = activeEntity.copy(
                        updatedAtMillis = nowMillis,
                        discussionTrailJson = trailJson,
                        meetingUrl = effectiveMeetingUrl
                    )
                    meetingNoteDao.update(persisted)
                    shouldNotify = false
                } else {
                    val entity = MeetingNoteEntity(
                        groupKey = group.groupKey,
                        groupDisplayName = group.displayName,
                        title = result.title,
                        status = MeetingStatus.CONFIRMED.name,
                        candidateTimesJson = candidatesJson,
                        meetingTimeMillis = confirmedMillis,
                        noteText = noteBody,
                        sourceSender = result.sourceSender,
                        sourceMessageText = result.sourceMessageText,
                        sourceMessageTimeMillis = result.sourceMessageTimeMillis,
                        discussionTrailJson = trailJson,
                        engineUsed = result.engine.name,
                        alarmSet = false,
                        alarmLeadMinutes = defaultAlarmLeadMinutes,
                        createdAtMillis = nowMillis,
                        updatedAtMillis = nowMillis,
                        meetingUrl = effectiveMeetingUrl
                    )
                    val id = meetingNoteDao.insert(entity)
                    persisted = entity.copy(id = id)
                    shouldNotify = true
                }

                if (shouldNotify) {
                    notificationHelper.showMeetingConfirmedPrompt(
                        meeting = persisted,
                        formattedTime = formattedTime,
                        isReschedule = result.isReschedule
                    )
                }
                onMeetingChanged()
                persisted
            }

            MeetingStatus.CANCELLED -> {
                if (activeEntity == null) return null
                val wasAlarmSet = activeEntity.alarmSet
                if (wasAlarmSet) {
                    onCancelMeetingAlarm(activeEntity.id)
                }
                val updated = activeEntity.copy(
                    status = MeetingStatus.CANCELLED.name,
                    noteText = result.noteSummary,
                    sourceSender = result.sourceSender,
                    sourceMessageText = result.sourceMessageText,
                    sourceMessageTimeMillis = result.sourceMessageTimeMillis,
                    discussionTrailJson = trailJson,
                    alarmSet = false,
                    alarmTimeMillis = null,
                    updatedAtMillis = nowMillis
                )
                meetingNoteDao.update(updated)
                if (wasAlarmSet) {
                    notificationHelper.showMeetingCancelledNotice(updated)
                }
                onMeetingChanged()
                updated
            }

            MeetingStatus.EXPIRED -> null
        }
    }

    private fun decodeStringList(rawJson: String): List<String> {
        return try {
            json.decodeFromString<List<String>>(rawJson)
        } catch (_: Exception) {
            emptyList()
        }
    }
}
