package com.zamannot.app.service

import com.zamannot.app.data.db.ChatMessageDao
import com.zamannot.app.data.db.ChatMessageEntity
import com.zamannot.app.data.db.MeetingNoteDao
import com.zamannot.app.data.db.MeetingNoteEntity
import com.zamannot.app.data.db.TrackedGroupDao
import com.zamannot.app.data.db.TrackedGroupEntity
import com.zamannot.app.data.prefs.AppSettings
import com.zamannot.app.domain.ActiveMeetingContext
import com.zamannot.app.domain.AnalysisEngine
import com.zamannot.app.domain.AnalyzerMessage
import com.zamannot.app.domain.HybridMeetingAnalyzer
import com.zamannot.app.domain.MeetingAnalysisResult
import com.zamannot.app.domain.MeetingStatus
import com.zamannot.app.domain.OfflineTurkishMeetingAnalyzer
import com.zamannot.app.domain.RelativeDates
import com.zamannot.app.domain.ReminderPlanner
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
    private val getSettings: suspend () -> AppSettings,
    private val ensureTrackingStart: suspend (Long) -> Long,
    private val hybridAnalyzer: HybridMeetingAnalyzer,
    private val offlineAnalyzer: OfflineTurkishMeetingAnalyzer,
    private val notifier: PlanNotifier,
    /** Sets (or moves) the plan's reminder; returns the plan with its alarm fields filled in. */
    private val onScheduleReminder: suspend (MeetingNoteEntity, Int) -> MeetingNoteEntity,
    private val onCancelMeetingAlarm: suspend (Long) -> Unit = {},
    private val onMeetingChanged: () -> Unit = {},
    private val json: Json = Json { ignoreUnknownKeys = true },
    private val zoneId: ZoneId = ZoneId.systemDefault()
) {
    private val ingestionMutex = Mutex()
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
        val settings = getSettings()
        if (!bypassTimestampGate && group.isMuted) {
            return@withLock IngestionResult("Sohbet takibi kapalı, atlandı.")
        }

        val effectiveEnabledAtMillis = if (bypassTimestampGate) {
            nowMillis - 48L * 3600_000L
        } else if (settings.whatsAppTrackAll) {
            val globalEnabledAt = if (settings.whatsAppGlobalEnabledAtMillis > 0L) {
                settings.whatsAppGlobalEnabledAtMillis
            } else {
                ensureTrackingStart(nowMillis)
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
        // Abandoned discussions must not lend their old candidate times to a new plan
        meetingNoteDao.expireStaleDiscussions(nowMillis - STALE_DISCUSSION_MILLIS)

        // 6. Load recent conversation window & the chat's open plans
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
        val latest = AnalyzerMessage(
            id = insertId,
            sender = message.senderName,
            text = message.messageText,
            timestampMillis = message.timestampMillis
        )
        val analyzerMessages = earlierMessages + latest

        // A chat can hold several plans at once; work out which one this message is about
        val openPlans = meetingNoteDao.getActiveForGroup(message.groupKey)
        val activeContext = offlineAnalyzer.selectRelatedPlan(
            message = latest,
            plans = openPlans.mapNotNull { it.toContext() },
            nowMillis = nowMillis,
            customKeywords = settings.whatsAppKeywords
        )
        val activeEntity = activeContext?.let { ctx -> openPlans.first { it.id == ctx.id } }
        // The bridge and the notification can both deliver one message; "1 saat ertelendi" must count once.
        // Only postponements are relative: a repeated "tamam olur" may well be answering another proposal.
        val isShift = RelativeDates.postponement(TurkishTextUtils.lowercaseTr(message.messageText)) != null
        if (isShift && openPlans.any {
                it.sourceMessageText == message.messageText &&
                    kotlin.math.abs(it.sourceMessageTimeMillis - message.timestampMillis) < REDELIVERY_MILLIS
            }
        ) {
            return@withLock IngestionResult("Yinelenen mesaj atlandı.")
        }
        if (activeEntity != null && message.timestampMillis < activeEntity.sourceMessageTimeMillis) {
            return@withLock IngestionResult("Daha yeni bir karar var, eski mesaj atlandı.")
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
        ) ?: return@withLock IngestionResult("Plan tespit edilmedi.")

        // 8. Persist the change and make sure a confirmed plan really reminds the user
        val savedNote = applyAnalysisResult(
            groupKey = group.groupKey,
            groupDisplayName = group.displayName,
            activeEntity = activeEntity,
            openPlans = openPlans,
            result = analysis,
            settings = settings,
            nowMillis = nowMillis
        )

        IngestionResult(
            status = when (analysis.status) {
                MeetingStatus.DISCUSSING -> "Saatler tartışılıyor olarak işaretlendi."
                MeetingStatus.CONFIRMED -> if (analysis.isReschedule) {
                    "Plan güncellendi."
                } else {
                    "Plan kaydedildi."
                }
                MeetingStatus.CANCELLED -> "Plan iptal edildi."
                else -> "İşlendi."
            },
            meetingNote = savedNote,
            engineUsed = analysis.engine.name
        )
    }

    /** One-tap confirmation of a time that was only being discussed. Null when the time has passed or is unreadable. */
    suspend fun confirmCandidate(
        planId: Long,
        candidateLabel: String,
        nowMillis: Long = System.currentTimeMillis()
    ): MeetingNoteEntity? = ingestionMutex.withLock {
        val plan = meetingNoteDao.getById(planId) ?: return@withLock null
        val planMillis = offlineAnalyzer.parseCandidateLabelMillis(candidateLabel, nowMillis) ?: return@withLock null
        val formatted = Instant.ofEpochMilli(planMillis).atZone(zoneId).format(dateTimeFormatter)
        applyAnalysisResult(
            groupKey = plan.groupKey,
            groupDisplayName = plan.groupDisplayName,
            activeEntity = plan,
            openPlans = meetingNoteDao.getActiveForGroup(plan.groupKey),
            result = MeetingAnalysisResult(
                status = MeetingStatus.CONFIRMED,
                title = plan.title,
                candidateTimes = listOf(candidateLabel),
                confirmedTimeMillis = planMillis,
                noteSummary = "${plan.groupDisplayName} · ${plan.title} — $formatted (elle onaylandı)",
                sourceSender = plan.sourceSender,
                sourceMessageText = plan.sourceMessageText,
                sourceMessageTimeMillis = plan.sourceMessageTimeMillis,
                discussionTrail = decodeStringList(plan.discussionTrailJson),
                engine = runCatching { AnalysisEngine.valueOf(plan.engineUsed) }.getOrDefault(AnalysisEngine.OFFLINE_NLP)
            ),
            settings = getSettings(),
            nowMillis = nowMillis
        )
    }

    /** "Plan değil": forgets the plan together with its reminder. */
    suspend fun dismissPlan(planId: Long) = ingestionMutex.withLock {
        onCancelMeetingAlarm(planId)
        meetingNoteDao.deleteById(planId)
        onMeetingChanged()
    }

    private suspend fun applyAnalysisResult(
        groupKey: String,
        groupDisplayName: String,
        activeEntity: MeetingNoteEntity?,
        openPlans: List<MeetingNoteEntity>,
        result: MeetingAnalysisResult,
        settings: AppSettings,
        nowMillis: Long
    ): MeetingNoteEntity? {
        // Everything the triggering message contributes, on top of an existing plan or a blank one
        fun MeetingNoteEntity.withSource(noteText: String) = copy(
            title = result.title,
            candidateTimesJson = json.encodeToString(result.candidateTimes),
            noteText = noteText,
            sourceSender = result.sourceSender,
            sourceMessageText = result.sourceMessageText,
            sourceMessageTimeMillis = result.sourceMessageTimeMillis,
            discussionTrailJson = json.encodeToString(result.discussionTrail),
            engineUsed = result.engine.name,
            updatedAtMillis = nowMillis,
            meetingUrl = result.meetingUrl?.takeIf { it.isNotBlank() } ?: meetingUrl
        )

        suspend fun save(plan: MeetingNoteEntity): MeetingNoteEntity {
            if (plan.id != 0L) {
                meetingNoteDao.update(plan)
                return plan
            }
            return plan.copy(id = meetingNoteDao.insert(plan))
        }

        fun blankPlan() = MeetingNoteEntity(
            groupKey = groupKey,
            groupDisplayName = groupDisplayName,
            title = result.title,
            status = MeetingStatus.DISCUSSING.name,
            alarmLeadMinutes = settings.defaultAlarmLeadMinutes,
            createdAtMillis = nowMillis
        )

        return when (result.status) {
            MeetingStatus.DISCUSSING -> {
                // Questions about an agreed plan are tracked next to it, so the agreed time and its reminder survive
                val discussion = activeEntity?.takeIf { it.status == MeetingStatus.DISCUSSING.name }
                val known = discussion?.let { decodeStringList(it.candidateTimesJson) }.orEmpty()
                val saved = save((discussion ?: blankPlan()).withSource(result.noteSummary))
                if (result.candidateTimes.any { it !in known }) {
                    notifier.showPossiblePlan(saved, result.candidateTimes)
                }
                onMeetingChanged()
                saved
            }

            MeetingStatus.CONFIRMED -> {
                val planMillis = result.confirmedTimeMillis ?: return null
                // Strict future safety check
                if (planMillis <= nowMillis - 60_000L) return null

                val target = findPlanToUpdate(activeEntity, openPlans, result.title, planMillis)
                if (target != null && target.status == MeetingStatus.CONFIRMED.name &&
                    target.meetingTimeMillis == planMillis
                ) {
                    // Said again, nothing new: keep the plan (and a reminder the user removed) as it is
                    val same = target.copy(
                        updatedAtMillis = nowMillis,
                        meetingUrl = result.meetingUrl?.takeIf { it.isNotBlank() } ?: target.meetingUrl
                    )
                    meetingNoteDao.update(same)
                    if (activeEntity != null && activeEntity.id != target.id) meetingNoteDao.deleteById(activeEntity.id)
                    onMeetingChanged()
                    return same
                }

                val wasConfirmed = target?.status == MeetingStatus.CONFIRMED.name
                val hadReminder = target?.alarmSet == true
                val formattedDt = Instant.ofEpochMilli(planMillis).atZone(zoneId).format(dateTimeFormatter)
                val saved = save(
                    (target ?: blankPlan())
                        .withSource(result.noteSummary.ifBlank { "$groupDisplayName · ${result.title} — $formattedDt" })
                        .copy(
                            status = MeetingStatus.CONFIRMED.name,
                            meetingTimeMillis = planMillis,
                            isAllDay = result.isAllDay,
                            alarmSet = false,
                            alarmTimeMillis = null
                        )
                )
                // A discussion that settled an already known plan has done its job
                if (activeEntity != null && activeEntity.id != saved.id) meetingNoteDao.deleteById(activeEntity.id)

                val preferredLead = if (hadReminder && target?.isAllDay == false) {
                    target.alarmLeadMinutes
                } else {
                    settings.defaultAlarmLeadMinutes
                }
                val lead = ReminderPlanner.leadMinutes(planMillis, result.isAllDay, preferredLead, nowMillis, zoneId)
                val withReminder = if (lead != null && (settings.autoReminderEnabled || hadReminder)) {
                    onScheduleReminder(saved, lead)
                } else {
                    if (hadReminder) onCancelMeetingAlarm(saved.id)
                    saved
                }
                notifier.showPlanConfirmed(withReminder, isReschedule = wasConfirmed)
                onMeetingChanged()
                withReminder
            }

            MeetingStatus.CANCELLED -> {
                if (activeEntity == null) return null
                onCancelMeetingAlarm(activeEntity.id)
                val updated = activeEntity.withSource(result.noteSummary).copy(
                    title = activeEntity.title,
                    candidateTimesJson = activeEntity.candidateTimesJson,
                    status = MeetingStatus.CANCELLED.name,
                    alarmSet = false,
                    alarmTimeMillis = null
                )
                meetingNoteDao.update(updated)
                if (activeEntity.status == MeetingStatus.CONFIRMED.name) notifier.showPlanCancelled(updated)
                onMeetingChanged()
                updated
            }

            MeetingStatus.EXPIRED, null -> null
        }
    }

    /** The stored plan a confirmed time belongs to; null means it is a new plan. */
    private fun findPlanToUpdate(
        activeEntity: MeetingNoteEntity?,
        openPlans: List<MeetingNoteEntity>,
        title: String,
        planMillis: Long
    ): MeetingNoteEntity? {
        val confirmed = openPlans.filter { it.status == MeetingStatus.CONFIRMED.name }
        confirmed.firstOrNull { it.meetingTimeMillis == planMillis && (it.id == activeEntity?.id || it.title == title) }
            ?.let { return it }
        if (activeEntity == null || activeEntity.status == MeetingStatus.CONFIRMED.name) return activeEntity

        // A settled discussion may have been about moving a plan that was already agreed
        fun day(millis: Long) = Instant.ofEpochMilli(millis).atZone(zoneId).toLocalDate()
        val sameTitle = confirmed.filter { it.title == title }
        val proposedMove = MOVE_PROPOSAL.containsMatchIn(
            TurkishTextUtils.asciiFoldTr(activeEntity.sourceMessageText + " " + activeEntity.discussionTrailJson)
        )
        return sameTitle.firstOrNull { plan -> plan.meetingTimeMillis?.let { day(it) == day(planMillis) } == true }
            ?: sameTitle.firstOrNull().takeIf { proposedMove }
            ?: activeEntity
    }

    private fun MeetingNoteEntity.toContext(): ActiveMeetingContext? {
        val planStatus = MeetingStatus.fromStringOrNull(status) ?: return null
        return ActiveMeetingContext(
            id = id,
            title = title,
            status = planStatus,
            candidateTimes = decodeStringList(candidateTimesJson),
            meetingTimeMillis = meetingTimeMillis,
            isAllDay = isAllDay,
            lastActivityMillis = sourceMessageTimeMillis.takeIf { it > 0L }
        )
    }

    private fun decodeStringList(rawJson: String): List<String> {
        return try {
            json.decodeFromString<List<String>>(rawJson)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private companion object {
        private const val REDELIVERY_MILLIS = 10 * 60_000L
        const val STALE_DISCUSSION_MILLIS = 48 * 3600_000L
        val MOVE_PROPOSAL = Regex("""(?<![a-z])(?:alalim|kaydiralim|erteleyelim|cekelim|kaydirsak|alsak|ertelesek)(?![a-z])""")
    }
}
