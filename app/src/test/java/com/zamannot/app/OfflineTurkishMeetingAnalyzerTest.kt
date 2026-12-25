package com.zamannot.app

import com.zamannot.app.domain.ActiveMeetingContext
import com.zamannot.app.domain.AnalyzerMessage
import com.zamannot.app.domain.MeetingStatus
import com.zamannot.app.domain.OfflineTurkishMeetingAnalyzer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

class OfflineTurkishMeetingAnalyzerTest {
    private val zoneId = ZoneId.of("Europe/Istanbul")
    private val analyzer = OfflineTurkishMeetingAnalyzer(zoneId)
    // Fixed reference: Friday 2026-12-25 10:00 +03:00
    private val nowZdt = ZonedDateTime.of(2026, 12, 25, 10, 0, 0, 0, zoneId)
    private val nowMillis = nowZdt.toInstant().toEpochMilli()

    @Test
    fun `multiple candidate times in question produces DISCUSSING`() {
        val msgs = listOf(
            AnalyzerMessage(1, "Kerem", "Toplantı 15:00 mı olsun 17:00 mi?", nowMillis)
        )
        val res = analyzer.analyze("Ekip", msgs, null, nowMillis)
        assertNotNull(res)
        assertEquals(MeetingStatus.DISCUSSING, res!!.status)
        assertTrue(res.candidateTimes.contains("15:00"))
        assertTrue(res.candidateTimes.contains("17:00"))
        assertNull(res.confirmedTimeMillis)
    }

    @Test
    fun `discussion transitions to CONFIRMED with exact source message attribution`() {
        val active = ActiveMeetingContext(
            id = 10L,
            title = "Proje Toplantısı",
            status = MeetingStatus.DISCUSSING,
            candidateTimes = listOf("15:00", "17:00"),
            meetingTimeMillis = null
        )
        val msgs = listOf(
            AnalyzerMessage(1, "Kerem", "Proje toplantısı 15:00 mı olsun 17:00 mi?", nowMillis - 120_000),
            AnalyzerMessage(2, "Ayşe", "Bana 17:00 uygun.", nowMillis - 60_000),
            AnalyzerMessage(3, "Mehmet", "Tamam anlaştık 17:00 olsun", nowMillis)
        )
        val res = analyzer.analyze("Bilgisayarcılar", msgs, active, nowMillis)
        assertNotNull(res)
        assertEquals(MeetingStatus.CONFIRMED, res!!.status)
        assertEquals("Mehmet", res.sourceSender)
        assertEquals("Tamam anlaştık 17:00 olsun", res.sourceMessageText)
        val confirmedZdt = Instant.ofEpochMilli(res.confirmedTimeMillis!!).atZone(zoneId)
        assertEquals(17, confirmedZdt.hour)
        assertEquals(0, confirmedZdt.minute)
    }

    @Test
    fun `direct future announcement is immediately CONFIRMED`() {
        val msgs = listOf(
            AnalyzerMessage(1, "Zeynep", "Arkadaşlar yarın 14.30'da zoom toplantısı var", nowMillis)
        )
        val res = analyzer.analyze("Yazılım", msgs, null, nowMillis)
        assertNotNull(res)
        assertEquals(MeetingStatus.CONFIRMED, res!!.status)
        val zdt = Instant.ofEpochMilli(res.confirmedTimeMillis!!).atZone(zoneId)
        assertEquals(26, zdt.dayOfMonth)
        assertEquals(14, zdt.hour)
        assertEquals(30, zdt.minute)
    }

    @Test
    fun `past tense meeting message is rejected`() {
        val msgs = listOf(
            AnalyzerMessage(1, "Ali", "Dünkü toplantı 16:00'da çok güzel geçti, bitirdik.", nowMillis)
        )
        val res = analyzer.analyze("Ekip", msgs, null, nowMillis)
        assertNull(res)
    }

    @Test
    fun `past time today is strictly rejected`() {
        // now is 10:00 -> 08:30 today is in the past
        val msgs = listOf(
            AnalyzerMessage(1, "Ali", "Bugün 08:30'da toplantı var", nowMillis)
        )
        val res = analyzer.analyze("Ekip", msgs, null, nowMillis)
        assertNull(res)
    }

    @Test
    fun `non-meeting duration message is rejected`() {
        val msgs = listOf(
            AnalyzerMessage(1, "Can", "Toplantı 2 saat sürdü çok yorulduk 15 dakika mola", nowMillis)
        )
        val res = analyzer.analyze("Ekip", msgs, null, nowMillis)
        assertNull(res)
    }

    @Test
    fun `turkish spoken half hour and evening hint parsed correctly`() {
        val msgs = listOf(
            AnalyzerMessage(1, "Ece", "Bu akşam 8 buçukta toplantı yapıyoruz", nowMillis)
        )
        val res = analyzer.analyze("Ekip", msgs, null, nowMillis)
        assertNotNull(res)
        assertEquals(MeetingStatus.CONFIRMED, res!!.status)
        val zdt = Instant.ofEpochMilli(res.confirmedTimeMillis!!).atZone(zoneId)
        assertEquals(20, zdt.hour)
        assertEquals(30, zdt.minute)
    }

    @Test
    fun `rescheduling confirmed meeting updates time and sets flag`() {
        val oldTime = nowZdt.withHour(16).withMinute(0).toInstant().toEpochMilli()
        val active = ActiveMeetingContext(
            id = 5L,
            title = "Sunum Toplantısı",
            status = MeetingStatus.CONFIRMED,
            candidateTimes = listOf("16:00"),
            meetingTimeMillis = oldTime
        )
        val msgs = listOf(
            AnalyzerMessage(1, "Kerem", "Pardon arkadaşlar toplantıyı 19:00'a aldık", nowMillis)
        )
        val res = analyzer.analyze("Ekip", msgs, active, nowMillis)
        assertNotNull(res)
        assertEquals(MeetingStatus.CONFIRMED, res!!.status)
        assertTrue(res.isReschedule)
        val zdt = Instant.ofEpochMilli(res.confirmedTimeMillis!!).atZone(zoneId)
        assertEquals(19, zdt.hour)
        assertEquals(0, zdt.minute)
    }

    @Test
    fun `cancellation message cancels active meeting`() {
        val oldTime = nowZdt.withHour(18).withMinute(0).toInstant().toEpochMilli()
        val active = ActiveMeetingContext(
            id = 8L,
            title = "Toplantı",
            status = MeetingStatus.CONFIRMED,
            candidateTimes = listOf("18:00"),
            meetingTimeMillis = oldTime
        )
        val msgs = listOf(
            AnalyzerMessage(1, "Kerem", "Arkadaşlar toplantı iptal, bugün yapmıyoruz.", nowMillis)
        )
        val res = analyzer.analyze("Ekip", msgs, active, nowMillis)
        assertNotNull(res)
        assertEquals(MeetingStatus.CANCELLED, res!!.status)
    }

    @Test
    fun `short confirmation confirms single active discussing candidate`() {
        val active = ActiveMeetingContext(
            id = 12L,
            title = "Toplantı",
            status = MeetingStatus.DISCUSSING,
            candidateTimes = listOf("18:30"),
            meetingTimeMillis = null
        )
        val msgs = listOf(
            AnalyzerMessage(1, "Ayşe", "Toplantı 18:30 olsun mu?", nowMillis - 60_000),
            AnalyzerMessage(2, "Burak", "+1 anlaştık", nowMillis)
        )
        val res = analyzer.analyze("Ekip", msgs, active, nowMillis)
        assertNotNull(res)
        assertEquals(MeetingStatus.CONFIRMED, res!!.status)
        assertEquals("Burak", res.sourceSender)
        val zdt = Instant.ofEpochMilli(res.confirmedTimeMillis!!).atZone(zoneId)
        assertEquals(18, zdt.hour)
        assertEquals(30, zdt.minute)
    }

    @Test
    fun `weekday parsing resolves upcoming monday`() {
        // 2026-12-25 is Friday -> next Monday is 2026-12-28
        val msgs = listOf(
            AnalyzerMessage(1, "Deniz", "Pazartesi saat 14:00'te sprint toplantısı var", nowMillis)
        )
        val res = analyzer.analyze("Yazılım", msgs, null, nowMillis)
        assertNotNull(res)
        assertEquals(MeetingStatus.CONFIRMED, res!!.status)
        val zdt = Instant.ofEpochMilli(res.confirmedTimeMillis!!).atZone(zoneId)
        assertEquals(2026, zdt.year)
        assertEquals(12, zdt.monthValue)
        assertEquals(28, zdt.dayOfMonth)
        assertEquals(14, zdt.hour)
    }

    @Test
    fun `merging candidate times across multiple discussion messages`() {
        val active = ActiveMeetingContext(
            id = 20L,
            title = "Toplantı",
            status = MeetingStatus.DISCUSSING,
            candidateTimes = listOf("15:00"),
            meetingTimeMillis = null
        )
        val msgs = listOf(
            AnalyzerMessage(1, "Ayşe", "Toplantı 15:00 mı?", nowMillis - 60_000),
            AnalyzerMessage(2, "Can", "16:30 olabilir mi?", nowMillis)
        )
        val res = analyzer.analyze("Ekip", msgs, active, nowMillis)
        assertNotNull(res)
        assertEquals(MeetingStatus.DISCUSSING, res!!.status)
        assertTrue(res.candidateTimes.contains("15:00"))
        assertTrue(res.candidateTimes.contains("16:30"))
    }
}
