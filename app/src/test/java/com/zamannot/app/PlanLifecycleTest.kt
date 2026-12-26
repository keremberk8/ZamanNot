package com.zamannot.app

import com.zamannot.app.data.db.ChatMessageDao
import com.zamannot.app.data.db.ChatMessageEntity
import com.zamannot.app.data.db.MeetingNoteDao
import com.zamannot.app.data.db.MeetingNoteEntity
import com.zamannot.app.data.db.TrackedGroupDao
import com.zamannot.app.data.db.TrackedGroupEntity
import com.zamannot.app.data.prefs.AppSettings
import com.zamannot.app.domain.HybridMeetingAnalyzer
import com.zamannot.app.domain.OfflineTurkishMeetingAnalyzer
import com.zamannot.app.domain.ReminderPlanner
import com.zamannot.app.service.MeetingIngestionCoordinator
import com.zamannot.app.service.ParsedWhatsAppMessage
import com.zamannot.app.service.PlanNotifier
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** From WhatsApp message to stored plan, reminder and notification. */
class PlanLifecycleTest {
    private val zoneId = ZoneId.of("Europe/Istanbul")

    // Friday
    private var now = millis("2026-12-25T10:00")
    private var settings = AppSettings(whatsAppGlobalEnabledAtMillis = 1L)

    private val plans = FakePlanDao()
    private val alarms = mutableMapOf<Long, Long>()
    private val notified = mutableListOf<String>()
    private val analyzer = OfflineTurkishMeetingAnalyzer(zoneId)
    private val coordinator = MeetingIngestionCoordinator(
        trackedGroupDao = FakeGroupDao(),
        chatMessageDao = FakeChatDao(),
        meetingNoteDao = plans,
        getSettings = { settings },
        ensureTrackingStart = { it },
        hybridAnalyzer = HybridMeetingAnalyzer(isNetworkAvailable = { false }, offlineAnalyzer = analyzer),
        offlineAnalyzer = analyzer,
        notifier = object : PlanNotifier {
            override fun showPlanConfirmed(plan: MeetingNoteEntity, isReschedule: Boolean) {
                notified += (if (isReschedule) "moved " else "confirmed ") + plan.title
            }
            override fun showPossiblePlan(plan: MeetingNoteEntity, candidates: List<String>) {
                notified += "possible ${plan.title} $candidates"
            }
            override fun showPlanCancelled(plan: MeetingNoteEntity) {
                notified += "cancelled ${plan.title}"
            }
        },
        onScheduleReminder = { plan, lead ->
            val at = plan.meetingTimeMillis!! - lead * 60_000L
            alarms[plan.id] = at
            plan.copy(alarmSet = true, alarmTimeMillis = at, alarmLeadMinutes = lead).also { plans.update(it) }
        },
        onCancelMeetingAlarm = { alarms.remove(it) },
        zoneId = zoneId
    )

    private fun millis(local: String) = LocalDateTime.parse(local).atZone(zoneId).toInstant().toEpochMilli()
    private fun local(millis: Long?) = millis?.let { Instant.ofEpochMilli(it).atZone(zoneId).toLocalDateTime().toString() }

    private suspend fun say(text: String, sender: String = "Ali") {
        now += 60_000L
        coordinator.ingestMessage(
            ParsedWhatsAppMessage(
                packageName = "com.whatsapp",
                groupKey = "ekip",
                groupDisplayName = "Ekip",
                senderName = sender,
                messageText = text,
                timestampMillis = now,
                dedupKey = "$now",
                isGroup = true
            ),
            nowMillis = now
        )
    }

    private fun confirmed() = plans.rows.filter { it.status == "CONFIRMED" }.sortedBy { it.meetingTimeMillis }
        .map { it.title to local(it.meetingTimeMillis) }
    private fun reminders() = alarms.values.sorted().map { local(it) }

    @Test
    fun `a confirmed plan gets its reminder without any tap`() = runTest {
        say("Yarın 15:00'te toplantı var")
        assertEquals(listOf("Toplantı" to "2026-12-26T15:00"), confirmed())
        assertEquals(listOf("2026-12-26T14:45"), reminders())
        assertEquals(listOf("confirmed Toplantı"), notified)
    }

    @Test
    fun `automatic reminders can be switched off`() = runTest {
        settings = settings.copy(autoReminderEnabled = false)
        say("Yarın 15:00'te toplantı var")
        assertEquals(1, confirmed().size)
        assertTrue(alarms.isEmpty())
    }

    @Test
    fun `a chat keeps several plans at once`() = runTest {
        say("Pazartesi 10:00'da sınav var")
        say("Çarşamba 14:00'te proje toplantısı var")
        say("Bu akşam 9'da maç var")
        say("Perşembe 14:00'te proje toplantısı var")
        assertEquals(
            listOf(
                "Maç" to "2026-12-25T21:00",
                "Vize / Sınav" to "2026-12-28T10:00",
                "Proje Toplantısı" to "2026-12-30T14:00",
                "Proje Toplantısı" to "2026-12-31T14:00"
            ),
            confirmed()
        )
        assertEquals(4, alarms.size)
    }

    @Test
    fun `moving or cancelling touches only the plan that is meant`() = runTest {
        say("Pazartesi 10:00'da sınav var")
        say("Çarşamba 14:00'te toplantı var")
        say("Sınav 11:00'e alındı")
        assertEquals(listOf("Vize / Sınav" to "2026-12-28T11:00", "Toplantı" to "2026-12-30T14:00"), confirmed())
        assertEquals(listOf("2026-12-28T10:45", "2026-12-30T13:45"), reminders())
        say("Çarşambaki toplantı iptal")
        assertEquals(listOf("Vize / Sınav" to "2026-12-28T11:00"), confirmed())
        assertEquals(listOf("2026-12-28T10:45"), reminders())
        assertEquals("cancelled Toplantı", notified.last())
    }

    @Test
    fun `cancelling a plan that does not exist changes nothing`() = runTest {
        say("Çarşamba 14:00'te toplantı var")
        say("Sınav iptal olmuş")
        say("Salı günkü toplantı iptal")
        assertEquals(1, confirmed().size)
        assertEquals(1, alarms.size)
    }

    @Test
    fun `the same postponement arriving twice moves the plan and its reminder once`() = runTest {
        say("Yarın 15:00'te toplantı var")
        say("Toplantı 1 saat ertelendi")
        say("Toplantı 1 saat ertelendi", sender = "Ali Yılmaz")
        assertEquals(listOf("Toplantı" to "2026-12-26T16:00"), confirmed())
        assertEquals(listOf("2026-12-26T15:45"), reminders())
    }

    @Test
    fun `the same short yes can settle two different proposals`() = runTest {
        say("Cuma 18:00 maç yapalım mı?")
        say("Tamam olur")
        say("Salı 10:00 sunum yapalım mı?")
        say("Tamam olur")
        assertEquals(listOf("2026-12-25T18:00", "2026-12-29T10:00"), confirmed().map { it.second })
    }

    @Test
    fun `chatter after a decision does not disturb the plan`() = runTest {
        say("Yarın 15:00'te toplantı var")
        listOf("Kim geliyor?", "Geliyor musun", "ok", "Tamamdır", "Tamam ben 5'te çıkıyorum evden", "8'de evdeyim", "Yemek yedin mi?", "Proje nasıl gidiyor?")
            .forEach { say(it) }
        assertEquals(listOf("Toplantı" to "2026-12-26T15:00"), confirmed())
        assertEquals(listOf("2026-12-26T14:45"), reminders())
        assertEquals(1, plans.rows.size)
        assertEquals(1, notified.size)
    }

    @Test
    fun `proposing another hour keeps the agreed one until it is accepted`() = runTest {
        say("Pazartesi 15:00'te toplantı var")
        say("17:00 yapalım mı?")
        assertEquals(listOf("Toplantı" to "2026-12-28T15:00"), confirmed())
        assertEquals(listOf("2026-12-28T14:45"), reminders())
        say("Tamam olur")
        assertEquals(listOf("Toplantı" to "2026-12-28T17:00"), confirmed())
        assertEquals(listOf("2026-12-28T16:45"), reminders())
        assertEquals(1, plans.rows.size)
    }

    @Test
    fun `everyday plans need no meeting word`() = runTest {
        say("Yarın 8'de bizde")
        assertEquals("possible Plan [26 Ara 08:00, 26 Ara 20:00]", notified.single())
        assertTrue(alarms.isEmpty())

        val confirmedByTap = coordinator.confirmCandidate(plans.rows.single().id, "26 Ara 20:00", now)
        assertEquals("2026-12-26T20:00", local(confirmedByTap?.meetingTimeMillis))
        assertEquals(listOf("2026-12-26T19:45"), reminders())
    }

    @Test
    fun `personal and finished statements are not plans`() = runTest {
        listOf(
            "Yarın 8'de işe gidiyorum", "Akşam 9'da uyurum", "Bugün 5'te kahve içtim", "Dün akşam 9'da maç vardı",
            "Akşam yemek yedin mi?", "Yemek 8 kişilik", "Yarın görüşürüz", "Yarın ders yok", "Selim yarın 5'te uyuyor"
        ).forEach { say(it) }
        assertEquals(emptyList<String>(), notified)
        assertTrue(plans.rows.isEmpty())
    }

    @Test
    fun `a day without an hour is kept as such until the hour is known`() = runTest {
        say("Pazartesi sınav var")
        assertTrue(plans.rows.single().isAllDay)
        assertEquals(listOf("2026-12-27T20:00"), reminders())
        say("Saat kaçta?")
        say("10'da")
        assertEquals(listOf("Vize / Sınav" to "2026-12-28T10:00"), confirmed())
        assertEquals(false, plans.rows.single().isAllDay)
        assertEquals(listOf("2026-12-28T09:45"), reminders())
    }

    @Test
    fun `deadlines are remembered`() = runTest {
        say("Ödev çarşambaya kadar")
        assertEquals("Ödev Teslimi", plans.rows.single().title)
        assertEquals(listOf("2026-12-29T20:00"), reminders())
    }

    @Test
    fun `the day named in an earlier message is not lost`() = runTest {
        say("Arkadaşlar yarın toplantı yapalım")
        say("8'de olsun")
        assertEquals(listOf("Toplantı" to "2026-12-26T20:00"), confirmed())
    }

    @Test
    fun `a repeated announcement does not bring back a removed reminder`() = runTest {
        say("Yarın 15:00'te toplantı var")
        val plan = plans.rows.single()
        alarms.clear()
        plans.update(plan.copy(alarmSet = false, alarmTimeMillis = null))
        say("Unutmayın yarın 15:00'te toplantı var")
        assertTrue(alarms.isEmpty())
        assertEquals(1, notified.size)
    }

    @Test
    fun `plan that is no plan disappears with its reminder`() = runTest {
        say("Yarın 15:00'te toplantı var")
        coordinator.dismissPlan(plans.rows.single().id)
        assertTrue(plans.rows.isEmpty() && alarms.isEmpty())
    }

    @Test
    fun `reminder moments stay useful`() {
        fun lead(plan: String, allDay: Boolean = false, at: String) =
            ReminderPlanner.leadMinutes(millis(plan), allDay, 15, millis(at), zoneId)
        assertEquals(15, lead("2026-12-25T15:00", at = "2026-12-25T10:00"))
        assertEquals(0, lead("2026-12-25T10:10", at = "2026-12-25T10:00"))
        assertNull(lead("2026-12-25T10:00", at = "2026-12-25T10:00"))
        assertEquals(14 * 60 + 59, lead("2026-12-25T23:59", allDay = true, at = "2026-12-25T08:00"))
        assertNull(lead("2026-12-25T23:59", allDay = true, at = "2026-12-25T10:00"))
    }

    private class FakePlanDao : MeetingNoteDao {
        val rows = mutableListOf<MeetingNoteEntity>()
        private var nextId = 1L
        override fun observeAll(): Flow<List<MeetingNoteEntity>> = emptyFlow()
        override suspend fun getById(id: Long) = rows.firstOrNull { it.id == id }
        override suspend fun getActiveForGroup(groupKey: String) = rows
            .filter { it.groupKey == groupKey && it.status in listOf("DISCUSSING", "CONFIRMED") }
            .sortedWith(compareByDescending<MeetingNoteEntity> { it.updatedAtMillis }.thenByDescending { it.id })
        override suspend fun getAllActive() = rows.toList()
        override suspend fun getUpcomingAlarmedMeetings(nowMillis: Long) = emptyList<MeetingNoteEntity>()
        override suspend fun getUpcomingConfirmed(nowMillis: Long) = emptyList<MeetingNoteEntity>()
        override suspend fun insert(meeting: MeetingNoteEntity): Long = nextId++.also { rows += meeting.copy(id = it) }
        override suspend fun update(meeting: MeetingNoteEntity) { rows.replaceAll { if (it.id == meeting.id) meeting else it } }
        override suspend fun expirePastMeetings(nowMillis: Long, expireThresholdMillis: Long) = 0
        override suspend fun expireStaleDiscussions(staleBeforeMillis: Long) = 0
        override suspend fun markAlarmSet(id: Long, alarmSet: Boolean, alarmTimeMillis: Long?, leadMinutes: Int, updatedAtMillis: Long) = Unit
        override suspend fun updateNoteText(id: Long, noteText: String, updatedAtMillis: Long) = Unit
        override suspend fun deleteById(id: Long) { rows.removeAll { it.id == id } }
        override suspend fun deleteForGroup(groupKey: String) = Unit
    }

    private class FakeChatDao : ChatMessageDao {
        private val rows = mutableListOf<ChatMessageEntity>()
        override suspend fun insertIgnore(message: ChatMessageEntity): Long {
            rows += message.copy(id = rows.size + 1L)
            return rows.size.toLong()
        }
        override suspend fun getRecentMessages(groupKey: String, limit: Int) = rows.takeLast(limit)
        override suspend fun pruneOldMessages(cutoffMillis: Long) = 0
        override suspend fun deleteForGroup(groupKey: String) = Unit
    }

    private class FakeGroupDao : TrackedGroupDao {
        private val rows = mutableMapOf<String, TrackedGroupEntity>()
        override fun observeAll(): Flow<List<TrackedGroupEntity>> = emptyFlow()
        override suspend fun getByKey(groupKey: String) = rows[groupKey]
        override suspend fun getTrackedGroups() = rows.values.toList()
        override suspend fun upsert(group: TrackedGroupEntity) { rows[group.groupKey] = group }
        override suspend fun setTracking(groupKey: String, tracked: Boolean, enabledAtMillis: Long) = Unit
        override suspend fun setMuted(groupKey: String, muted: Boolean) = Unit
        override suspend fun updateIsGroup(groupKey: String, isGroup: Boolean) = Unit
        override suspend fun recordMessageMetadata(groupKey: String, displayName: String, packageName: String, preview: String, timeMillis: Long) = Unit
        override suspend fun deleteByKey(groupKey: String) = Unit
    }
}
