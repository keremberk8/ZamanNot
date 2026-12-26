package com.zamannot.app

import com.zamannot.app.domain.ActiveMeetingContext
import com.zamannot.app.domain.AnalyzerMessage
import com.zamannot.app.domain.MeetingAnalysisResult
import com.zamannot.app.domain.MeetingStatus
import com.zamannot.app.domain.OfflineTurkishMeetingAnalyzer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** Regression tests for meetings that were saved with a wrong day or hour. */
class MeetingTimeAccuracyTest {
    private val zoneId = ZoneId.of("Europe/Istanbul")
    private val analyzer = OfflineTurkishMeetingAnalyzer(zoneId)

    // Friday
    private val now = millis("2026-12-25T10:00")

    private fun millis(local: String) = LocalDateTime.parse(local).atZone(zoneId).toInstant().toEpochMilli()

    private fun analyze(
        text: String,
        sentAt: Long = now,
        nowMillis: Long = now,
        active: ActiveMeetingContext? = null
    ): MeetingAnalysisResult? =
        analyzer.analyze("Ekip", listOf(AnalyzerMessage(1, "Ali", text, sentAt)), active, nowMillis)

    private fun assertConfirmed(expected: String, text: String, sentAt: Long = now, nowMillis: Long = now, active: ActiveMeetingContext? = null) {
        val res = analyze(text, sentAt, nowMillis, active)
        assertEquals(text, MeetingStatus.CONFIRMED, res?.status)
        val actual = Instant.ofEpochMilli(res!!.confirmedTimeMillis!!).atZone(zoneId).toLocalDateTime().toString()
        assertEquals(text, expected, actual)
    }

    private fun confirmedAt(local: String) = ActiveMeetingContext(
        id = 1L,
        title = "Toplantı",
        status = MeetingStatus.CONFIRMED,
        candidateTimes = listOf(local.substringAfter('T')),
        meetingTimeMillis = millis(local)
    )

    @Test
    fun `clock minutes are not eaten as duration noise`() {
        assertConfirmed("2026-12-25T15:00", "Toplantı 15:00 aynı yerde")
        assertConfirmed("2026-12-29T15:00", "Toplantı 15:00 haftaya salı")
        assertConfirmed("2026-12-25T17:00", "Toplantı saat 17 güncellendi")
    }

    @Test
    fun `relative days are counted from when the message was sent`() {
        val sent = millis("2026-12-24T20:00")
        assertConfirmed("2026-12-25T15:00", "Yarın 15:00'te toplantı var", sentAt = sent)
        // Already over by the time it is imported
        assertNull(analyze("Bugün 21:00'de toplantı var", sentAt = sent))
    }

    @Test
    fun `day expressions resolve to the right date`() {
        assertConfirmed("2026-12-26T15:00", "Toplantı ertesi gün 15:00'te")
        assertConfirmed("2026-12-27T15:00", "Öbür gün 15:00'te toplantı var")
        assertConfirmed("2026-12-28T15:00", "Toplantı pazartesiye 15:00'e alındı")
        assertConfirmed("2026-12-25T20:00", "Cuma 20:00'de toplantı var")
        assertConfirmed("2027-01-01T09:00", "Cuma 09:00'da toplantı var")
        assertConfirmed("2027-01-01T14:00", "Haftaya cuma 14:00'te toplantı var")
        assertConfirmed("2027-01-01T14:00", "Haftaya bugün 14:00'te toplantı var")
        assertConfirmed("2026-12-28T14:00", "Toplantı 28 Aralıkta 14:00'te")
        assertConfirmed("2026-12-28T14:00", "Toplantı 28.12 saat 14:00")
        assertConfirmed("2026-12-28T14:00", "Toplantı 28.12.26 14:00")
        assertConfirmed("2026-12-28T14:00", "Ayın 28'inde 14:00'te toplantı var")
        assertConfirmed("2026-12-28T14:00", "Toplantı yarın değil pazartesi 14:00'te")
        assertConfirmed("2026-12-25T14:00", "Ayarını yaptım, toplantı 14:00'te")
    }

    @Test
    fun `colloquial and written hours resolve to the right half of the day`() {
        assertConfirmed("2026-12-26T17:30", "Yarın 5:30'da toplantı var")
        assertConfirmed("2026-12-26T05:30", "Yarın 05:30'da toplantı var")
        assertConfirmed("2026-12-26T08:30", "Yarın saat 08:30'da toplantı var")
        assertConfirmed("2026-12-26T09:00", "Yarın 09:00 toplantı var, akşam yemek yeriz")
        assertNull(analyze("Bugün saat 08:30'da toplantı var"))
        assertConfirmed("2026-12-25T14:30", "Toplantı saat 14.30'da")
        assertConfirmed("2026-12-25T17:00", "Geçen seferki gibi toplantı 5'te")
        val nineTen = millis("2026-12-25T09:10")
        assertConfirmed("2026-12-25T09:30", "Toplantı 9 buçukta", sentAt = nineTen, nowMillis = nineTen)
    }

    @Test
    fun `spoken hours and quarter phrases are understood`() {
        assertConfirmed("2026-12-25T20:00", "Akşam sekizde toplantı var")
        assertConfirmed("2026-12-26T19:30", "Yarın akşam yedi buçukta toplantı var")
        assertConfirmed("2026-12-25T15:00", "Toplantı saat on beşte")
        assertConfirmed("2026-12-25T16:45", "Toplantı 5'e çeyrek kala")
        assertConfirmed("2026-12-25T20:10", "Akşam toplantı 8'i 10 geçe")
        assertNull(analyze("Toplantı notları onda kalmış, birde ona sorun"))
        assertNull(analyze("Akşam bir toplantı var").takeIf { it?.confirmedTimeMillis != null })
    }

    @Test
    fun `hours after midnight belong to the following calendar day`() {
        assertConfirmed("2026-12-26T01:00", "Bu gece 1'de toplantı var")
        assertConfirmed("2026-12-26T00:00", "Bu gece 12'de yayın var")
        val lateNight = millis("2026-12-26T00:30")
        assertConfirmed("2026-12-26T02:00", "Bu gece 2'de yayın var", sentAt = lateNight, nowMillis = lateNight)
    }

    @Test
    fun `links and rejected times do not turn an announcement into a discussion`() {
        assertConfirmed("2026-12-26T15:00", "Yarın 15:00 toplantı https://us02web.zoom.us/j/123?pwd=a10.30")
        assertConfirmed("2026-12-25T17:00", "Toplantı 3'te değil 5'te")
        assertEquals(MeetingStatus.DISCUSSING, analyze("Toplantı 15:00'te değil mi?")?.status)
    }

    @Test
    fun `rescheduling keeps whatever part was not mentioned`() {
        val monday = confirmedAt("2026-12-28T18:00")
        assertConfirmed("2026-12-28T19:00", "Toplantıyı 19:00'a aldık", active = monday)
        assertConfirmed("2026-12-29T18:00", "Toplantı salıya alındı", active = monday)
        assertConfirmed("2026-12-30T18:00", "Toplantı ertelendi, çarşambaya kaydırdık", active = monday)
        assertEquals(MeetingStatus.CANCELLED, analyze("Yarınki toplantı iptal", active = monday)?.status)
    }

    @Test
    fun `candidate labels keep their day`() {
        assertEquals(millis("2026-12-29T15:00"), analyzer.parseCandidateLabelMillis("29 Ara 15:00", now))
        assertEquals(millis("2027-01-05T09:00"), analyzer.parseCandidateLabelMillis("5 Oca 09:00", now))
        assertEquals(millis("2026-12-25T21:00"), analyzer.parseCandidateLabelMillis("21:00", now))
    }
}
