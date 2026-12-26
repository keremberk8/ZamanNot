package com.zamannot.app

import com.zamannot.app.domain.TurkishTextUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class TurkishTextUtilsTest {
    private val zoneId = ZoneId.of("Europe/Istanbul")
    // Fixed reference: Friday 2026-12-25 10:00 +03:00
    private val nowZdt = ZonedDateTime.of(2026, 12, 25, 10, 0, 0, 0, zoneId)
    private val nowMillis = nowZdt.toInstant().toEpochMilli()

    @Test
    fun `formatDeadlineCountdown formats minutes under 1 hour as urgent`() {
        val target = nowZdt.plusMinutes(45).toInstant().toEpochMilli()
        val info = TurkishTextUtils.formatDeadlineCountdown(target, nowMillis, zoneId)
        assertEquals("45 dk içinde bitiyor", info.text)
        assertTrue(info.isUrgent)
        assertFalse(info.isOverdue)
    }

    @Test
    fun `formatDeadlineCountdown formats hours and minutes under 6 hours as urgent`() {
        val target = nowZdt.plusHours(3).plusMinutes(10).toInstant().toEpochMilli()
        val info = TurkishTextUtils.formatDeadlineCountdown(target, nowMillis, zoneId)
        assertEquals("3 saat 10 dk içinde bitiyor", info.text)
        assertTrue(info.isUrgent)
        assertFalse(info.isOverdue)

        val exactHoursTarget = nowZdt.plusHours(2).toInstant().toEpochMilli()
        val exactHoursInfo = TurkishTextUtils.formatDeadlineCountdown(exactHoursTarget, nowMillis, zoneId)
        assertEquals("2 saat içinde bitiyor", exactHoursInfo.text)
        assertTrue(exactHoursInfo.isUrgent)
        assertFalse(exactHoursInfo.isOverdue)
    }

    @Test
    fun `formatDeadlineCountdown formats later today with Turkish locative suffix`() {
        // 10:00 -> 18:00 (8 hours later, same day)
        val target = nowZdt.withHour(18).withMinute(0).toInstant().toEpochMilli()
        val info = TurkishTextUtils.formatDeadlineCountdown(target, nowMillis, zoneId)
        assertEquals("Bugün 18:00'de bitiyor", info.text)
        assertTrue(info.isUrgent)
        assertFalse(info.isOverdue)
    }

    @Test
    fun `formatDeadlineCountdown formats tomorrow with Turkish locative suffix and urgency threshold`() {
        // Tomorrow 14:00 (28 hours from 10:00 -> not urgent)
        val tomorrowAfternoon = nowZdt.plusDays(1).withHour(14).withMinute(0).toInstant().toEpochMilli()
        val infoAfternoon = TurkishTextUtils.formatDeadlineCountdown(tomorrowAfternoon, nowMillis, zoneId)
        assertEquals("Yarın 14:00'te bitiyor", infoAfternoon.text)
        assertFalse(infoAfternoon.isUrgent)
        assertFalse(infoAfternoon.isOverdue)

        // Tomorrow 09:00 (23 hours from 10:00 -> urgent <= 24h)
        val tomorrowMorning = nowZdt.plusDays(1).withHour(9).withMinute(0).toInstant().toEpochMilli()
        val infoMorning = TurkishTextUtils.formatDeadlineCountdown(tomorrowMorning, nowMillis, zoneId)
        assertEquals("Yarın 09:00'da bitiyor", infoMorning.text)
        assertTrue(infoMorning.isUrgent)
        assertFalse(infoMorning.isOverdue)
    }

    @Test
    fun `formatDeadlineCountdown formats multiple days in future with short Turkish date`() {
        val baseNow = ZonedDateTime.of(2026, 12, 26, 10, 0, 0, 0, zoneId).toInstant().toEpochMilli()
        val target = ZonedDateTime.of(2026, 12, 30, 18, 0, 0, 0, zoneId).toInstant().toEpochMilli()
        val info = TurkishTextUtils.formatDeadlineCountdown(target, baseNow, zoneId)
        assertEquals("4 gün sonra bitiyor (30 Ara)", info.text)
        assertFalse(info.isUrgent)
        assertFalse(info.isOverdue)
    }

    @Test
    fun `formatDeadlineCountdown marks past timestamps as overdue`() {
        val past = nowZdt.minusMinutes(5).toInstant().toEpochMilli()
        val info = TurkishTextUtils.formatDeadlineCountdown(past, nowMillis, zoneId)
        assertEquals("Süresi geçti", info.text)
        assertFalse(info.isUrgent)
        assertTrue(info.isOverdue)
    }

    @Test
    fun `formatTimeShort and formatDateFull produce Turkish formatted strings`() {
        val millis = ZonedDateTime.of(2026, 12, 30, 14, 30, 0, 0, zoneId).toInstant().toEpochMilli()
        assertEquals("14:30", TurkishTextUtils.formatTimeShort(millis, zoneId))
        assertEquals("30 Ara", TurkishTextUtils.formatDateShort(millis, zoneId))
        assertEquals("30 Aralık 2026, Çarşamba", TurkishTextUtils.formatDateFull(millis, zoneId))
    }

    @Test
    fun `capitalizeTitleTr handles Turkish dotted and dotless i properly`() {
        assertEquals("Halı Saha", TurkishTextUtils.capitalizeTitleTr("halı saha"))
        assertEquals("Sınav", TurkishTextUtils.capitalizeTitleTr("sınav"))
        assertEquals("İngilizce", TurkishTextUtils.capitalizeTitleTr("ingilizce"))
        assertEquals("Ödev", TurkishTextUtils.capitalizeTitleTr("ödev"))
    }

    @Test
    fun `matchesKeywordSmart handles Turkish possessive and case suffixes`() {
        assertTrue(TurkishTextUtils.matchesKeywordSmart("Halı sahayı 21:00'e aldık", "halı saha"))
        assertTrue(TurkishTextUtils.matchesKeywordSmart("Sınavımız yarın 10:00'da", "sınav"))
        assertTrue(TurkishTextUtils.matchesKeywordSmart("Stajım yarın başlıyor", "staj"))
        assertTrue(TurkishTextUtils.matchesKeywordSmart("Ödevimiz cuma bitiyor", "ödev"))
    }

    @Test
    fun `extractMeetingUrl extracts known platforms and strips trailing punctuation`() {
        assertEquals(
            "https://meet.google.com/abc-defg-hij",
            TurkishTextUtils.extractMeetingUrl("Toplantı linki: https://meet.google.com/abc-defg-hij.")
        )
        assertEquals(
            "https://us02web.zoom.us/j/987654321?pwd=abc",
            TurkishTextUtils.extractMeetingUrl("Katılın (https://us02web.zoom.us/j/987654321?pwd=abc)")
        )
        assertEquals(
            "https://teams.microsoft.com/l/meetup-join/xyz",
            TurkishTextUtils.extractMeetingUrl("Teams: https://teams.microsoft.com/l/meetup-join/xyz,")
        )
        assertEquals(
            "https://discord.gg/zamannot",
            TurkishTextUtils.extractMeetingUrl("Akşam https://discord.gg/zamannot!")
        )
        assertEquals(
            "https://example.com/room-42",
            TurkishTextUtils.extractMeetingUrl("Toplantı linki https://example.com/room-42")
        )
        org.junit.Assert.assertNull(
            TurkishTextUtils.extractMeetingUrl("Bugün hava güzel https://example.com/news")
        )
    }

    @Test
    fun `detectMeetingPlatformLabel recognizes supported conferencing platforms`() {
        assertEquals("Google Meet", TurkishTextUtils.detectMeetingPlatformLabel("https://meet.google.com/abc-defg-hij"))
        assertEquals("Zoom", TurkishTextUtils.detectMeetingPlatformLabel("https://us02web.zoom.us/j/123"))
        assertEquals("Microsoft Teams", TurkishTextUtils.detectMeetingPlatformLabel("https://teams.microsoft.com/l/123"))
        assertEquals("Discord", TurkishTextUtils.detectMeetingPlatformLabel("https://discord.gg/abc"))
        assertEquals("Jitsi Meet", TurkishTextUtils.detectMeetingPlatformLabel("https://meet.jit.si/room"))
        assertEquals("Webex", TurkishTextUtils.detectMeetingPlatformLabel("https://acme.webex.com/meet/room"))
        assertEquals("Whereby", TurkishTextUtils.detectMeetingPlatformLabel("https://whereby.com/team"))
        assertEquals("Toplantı Linki", TurkishTextUtils.detectMeetingPlatformLabel("https://example.com/meeting"))
    }

    @Test
    fun `RepeatDays formats masks and computes next matching trigger`() {
        val rd = com.zamannot.app.domain.RepeatDays
        assertEquals("Tek sefer", rd.formatMaskTr(0))
        assertEquals("Hafta içi", rd.formatMaskTr(rd.WEEKDAYS))
        assertEquals("Hafta sonu", rd.formatMaskTr(rd.WEEKEND))
        assertEquals("Her gün", rd.formatMaskTr(rd.EVERY_DAY))
        assertEquals("Her Pzt, Çar", rd.formatMaskTr(rd.MON or rd.WED))

        // nowZdt is Friday 2026-12-25 10:00 +03:00
        // Base time 14:00 -> same day (Friday 14:00)
        val sameDayBase = nowZdt.withHour(14).withMinute(0).toInstant().toEpochMilli()
        val nextSameDay = rd.computeNextTriggerMillis(sameDayBase, rd.WEEKDAYS, nowMillis, zoneId)
        val nextSameZdt = java.time.Instant.ofEpochMilli(nextSameDay).atZone(zoneId)
        assertEquals(25, nextSameZdt.dayOfMonth)
        assertEquals(14, nextSameZdt.hour)

        // Base time 09:00 (already passed on Friday) with WEEKDAYS -> rolls to Monday Dec 28 09:00
        val passedBase = nowZdt.withHour(9).withMinute(0).toInstant().toEpochMilli()
        val nextWeekday = rd.computeNextTriggerMillis(passedBase, rd.WEEKDAYS, nowMillis, zoneId)
        val nextWeekdayZdt = java.time.Instant.ofEpochMilli(nextWeekday).atZone(zoneId)
        assertEquals(28, nextWeekdayZdt.dayOfMonth)
        assertEquals(9, nextWeekdayZdt.hour)
    }
}
