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

class MeetingIngestionCoordinator(
    private val trackedGroupDao: TrackedGroupDao,
    private val chatMessageDao: ChatMessageDao,
    private val meetingNoteDao: MeetingNoteDao,
    private val appPreferences: AppPreferences,
    private val hybridAnalyzer: HybridMeetingAnalyzer,
    private val notificationHelper: NotificationHelper,
    private val json: Json = Json { ignoreUnknownKeys = true },
    private val zoneId: ZoneId = ZoneId.of("Europe/Istanbul")
) {
    private val ingestionMutex = Mutex()
    private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm", TurkishTextUtils.TR_LOCALE)
    private val dateTimeFormatter = DateTimeFormatter.ofPattern("d MMM HH:mm", TurkishTextUtils.TR_LOCALE)

    suspend fun ingestMessage(
        message: ParsedWhatsAppMessage,
        isSimulated: Boolean = false,
        nowMillis: Long = System.currentTimeMillis()
    ): IngestionResult = ingestionMutex.withLock {
        // 1. Auto-discover group (off by default unless user enabled it)
        var group = trackedGroupDao.getByKey(message.groupKey)
        if (group == null) {
            group = TrackedGroupEntity(
                groupKey = message.groupKey,
                displayName = message.groupDisplayName,
                packageName = message.packageName,
                isTracked = isSimulated,
                enabledAtMillis = if (isSimulated) nowMillis - 5_000L else 0L,
                lastMessagePreview = "${message.senderName}: ${message.messageText.take(80)}",
                lastMessageTimeMillis = message.timestampMillis,
                messageCount = 1
            )
            trackedGroupDao.upsert(group)
        } else {
            trackedGroupDao.recordMessageMetadata(
                groupKey = group.groupKey,
                displayName = message.groupDisplayName,
                packageName = message.packageName,
                preview = "${message.senderName}: ${message.messageText.take(80)}",
                timeMillis = message.timestampMillis
            )
        }

        // 2. Skip analysis for untracked groups
        if (!group.isTracked) {
            return@withLock IngestionResult("Grup takip listesinde değil (keşfedildi).")
        }

        // 3. Skip old messages before tracking was enabled on this group
        if (!isSimulated && !WhatsAppNotificationParser.isAllowedTimestamp(message.timestampMillis, group.enabledAtMillis)) {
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
                receivedAtMillis = nowMillis,
                isSimulated = isSimulated
            )
        )
        if (insertId == -1L && !isSimulated) {
            return@withLock IngestionResult("Yinelenen mesaj atlandı.")
        }

        // 5. Maintenance: prune chat messages older than 12 hours & expire past meetings
        chatMessageDao.pruneOldMessages(nowMillis - 12 * 3600_000L)
        meetingNoteDao.expirePastMeetings(nowMillis = nowMillis, expireThresholdMillis = nowMillis - 15 * 60_000L)

        // 6. Load recent conversation window & active meeting context
        val recentEntities = chatMessageDao.getRecentMessages(message.groupKey, limit = 18)
        val analyzerMessages = recentEntities.map {
            AnalyzerMessage(
                id = it.id,
                sender = it.senderName,
                text = it.messageText,
                timestampMillis = it.timestampMillis
            )
        }
        val activeEntity = meetingNoteDao.getLatestActiveForGroup(message.groupKey)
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

        // 7. Run hybrid online Gemini AI / offline Turkish NLP analyzer
        val settings = appPreferences.getSettings()
        val analysis = hybridAnalyzer.analyze(
            aiEnabled = settings.aiEnabled,
            geminiApiKey = settings.geminiApiKey,
            geminiModel = settings.geminiModel,
            groupDisplayName = message.groupDisplayName,
            messages = analyzerMessages,
            activeMeeting = activeContext,
            nowMillis = nowMillis
        ) ?: return@withLock IngestionResult("Toplantı saati tespit edilmedi (normal sohbet veya geçmiş mesaj).")

        // 8. Persist state transition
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
                        updatedAtMillis = nowMillis
                    )
                    meetingNoteDao.update(updated)
                    updated
                } else {
                    // Don't downgrade an already confirmed meeting back to discussing unless rescheduled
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
                        updatedAtMillis = nowMillis
                    )
                    val id = meetingNoteDao.insert(newEntity)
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
                        updatedAtMillis = nowMillis
                    )
                    meetingNoteDao.update(persisted)
                    shouldNotify = true
                } else if (activeEntity != null && activeEntity.status == MeetingStatus.CONFIRMED.name &&
                    (result.isReschedule || activeEntity.meetingTimeMillis != confirmedMillis)
                ) {
                    val timeChanged = activeEntity.meetingTimeMillis != confirmedMillis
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
                        updatedAtMillis = nowMillis
                    )
                    meetingNoteDao.update(persisted)
                    shouldNotify = timeChanged
                } else if (activeEntity != null && activeEntity.status == MeetingStatus.CONFIRMED.name &&
                    activeEntity.meetingTimeMillis == confirmedMillis
                ) {
                    persisted = activeEntity.copy(
                        updatedAtMillis = nowMillis,
                        discussionTrailJson = trailJson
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
                        updatedAtMillis = nowMillis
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
                persisted
            }

            MeetingStatus.CANCELLED -> {
                if (activeEntity == null) return null
                val wasAlarmSet = activeEntity.alarmSet
                val updated = activeEntity.copy(
                    status = MeetingStatus.CANCELLED.name,
                    noteText = result.noteSummary,
                    sourceSender = result.sourceSender,
                    sourceMessageText = result.sourceMessageText,
                    sourceMessageTimeMillis = result.sourceMessageTimeMillis,
                    discussionTrailJson = trailJson,
                    alarmSet = false,
                    updatedAtMillis = nowMillis
                )
                meetingNoteDao.update(updated)
                if (wasAlarmSet) {
                    notificationHelper.showMeetingCancelledNotice(updated)
                }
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
