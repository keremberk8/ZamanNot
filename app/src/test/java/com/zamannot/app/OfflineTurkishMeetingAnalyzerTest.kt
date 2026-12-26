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

    @Test
    fun `built-in hali saha transitions from discussion to confirmation with Hali Saha title`() {
        // Built-in keyword works even with empty customKeywords
        val msg1 = AnalyzerMessage(1, "Burak", "Bu akşam halı saha 20:00 mı 21:00 mi?", nowMillis - 120_000)
        val discussing = analyzer.analyze("Arkadaşlar", listOf(msg1), null, nowMillis, emptySet())
        assertNotNull(discussing)
        assertEquals(MeetingStatus.DISCUSSING, discussing!!.status)
        assertEquals("Halı Saha", discussing.title)
        assertTrue(discussing.candidateTimes.contains("20:00"))
        assertTrue(discussing.candidateTimes.contains("21:00"))
        assertNull(discussing.confirmedTimeMillis)

        // Confirmation with "Tamam 21.00" -> CONFIRMED with exact sender & message
        val active = ActiveMeetingContext(
            id = 30L,
            title = discussing.title,
            status = MeetingStatus.DISCUSSING,
            candidateTimes = discussing.candidateTimes,
            meetingTimeMillis = null
        )
        val msg2 = AnalyzerMessage(2, "Mert", "Tamam 21.00", nowMillis)
        val confirmed = analyzer.analyze("Arkadaşlar", listOf(msg1, msg2), active, nowMillis, emptySet())
        assertNotNull(confirmed)
        assertEquals(MeetingStatus.CONFIRMED, confirmed!!.status)
        assertEquals("Halı Saha", confirmed.title)
        assertEquals("Mert", confirmed.sourceSender)
        assertEquals("Tamam 21.00", confirmed.sourceMessageText)
        val zdt = Instant.ofEpochMilli(confirmed.confirmedTimeMillis!!).atZone(zoneId)
        assertEquals(21, zdt.hour)
        assertEquals(0, zdt.minute)
    }

    @Test
    fun `non-built-in custom keyword is gated cleanly and uses Turkish capitalized title`() {
        val ignored = analyzer.analyze(
            "Spor",
            listOf(AnalyzerMessage(1, "Burak", "Bu akşam basketbol 20:00 mı 21:00 mi?", nowMillis)),
            null,
            nowMillis,
            customKeywords = emptySet()
        )
        assertNull(ignored)

        val detected = analyzer.analyze(
            "Spor",
            listOf(AnalyzerMessage(1, "Burak", "Bu akşam basketbol 20:00'de kesin", nowMillis)),
            null,
            nowMillis,
            customKeywords = setOf("basketbol")
        )
        assertNotNull(detected)
        assertEquals(MeetingStatus.CONFIRMED, detected!!.status)
        assertEquals("Basketbol", detected.title)
        assertEquals("basketbol", detected.matchedKeyword)
    }

    @Test
    fun `built-in sinav announcement is confirmed with Vize Sinav title`() {
        val msgs = listOf(
            AnalyzerMessage(1, "Hoca", "Arkadaşlar yarın 10:00'da sınav var", nowMillis)
        )
        val res = analyzer.analyze("Bölüm", msgs, null, nowMillis, emptySet())
        assertNotNull(res)
        assertEquals(MeetingStatus.CONFIRMED, res!!.status)
        assertEquals("Vize / Sınav", res.title)
        val zdt = Instant.ofEpochMilli(res.confirmedTimeMillis!!).atZone(zoneId)
        assertEquals(26, zdt.dayOfMonth)
        assertEquals(10, zdt.hour)
        assertEquals(0, zdt.minute)
    }

    @Test
    fun `mulakat and odev with Turkish suffixes are detected accurately`() {
        val interviewRes = analyzer.analyze(
            "İK",
            listOf(AnalyzerMessage(1, "Selin", "Staj mülakatı yarın 14:00'te", nowMillis)),
            null,
            nowMillis,
            emptySet()
        )
        assertNotNull(interviewRes)
        assertEquals(MeetingStatus.CONFIRMED, interviewRes!!.status)
        assertEquals("Mülakat", interviewRes.title)
        val interviewZdt = Instant.ofEpochMilli(interviewRes.confirmedTimeMillis!!).atZone(zoneId)
        assertEquals(26, interviewZdt.dayOfMonth)
        assertEquals(14, interviewZdt.hour)
        assertEquals(0, interviewZdt.minute)

        val homeworkRes = analyzer.analyze(
            "Ders Grubu",
            listOf(AnalyzerMessage(1, "Ece", "Ödevimiz bugün 22:30'da teslim", nowMillis)),
            null,
            nowMillis,
            emptySet()
        )
        assertNotNull(homeworkRes)
        assertEquals(MeetingStatus.CONFIRMED, homeworkRes!!.status)
        assertEquals("Ödev Teslimi", homeworkRes.title)
    }

    @Test
    fun `turkish noon afternoon and homework deadline edge cases parse cleanly`() {
        val noonRes = analyzer.analyze(
            "Ekip",
            listOf(AnalyzerMessage(1, "Deniz", "Öğlen 12'de toplantı var", nowMillis)),
            null,
            nowMillis
        )
        assertNotNull(noonRes)
        assertEquals(MeetingStatus.CONFIRMED, noonRes!!.status)
        assertEquals("Toplantı", noonRes.title)
        val noonZdt = Instant.ofEpochMilli(noonRes.confirmedTimeMillis!!).atZone(zoneId)
        assertEquals(25, noonZdt.dayOfMonth)
        assertEquals(12, noonZdt.hour)
        assertEquals(0, noonZdt.minute)

        val afternoonRes = analyzer.analyze(
            "Ders",
            listOf(AnalyzerMessage(1, "Ali", "Öğleden sonra 3'te vize çalışması", nowMillis)),
            null,
            nowMillis
        )
        assertNotNull(afternoonRes)
        assertEquals(MeetingStatus.CONFIRMED, afternoonRes!!.status)
        assertEquals("Vize / Sınav", afternoonRes.title)
        val afternoonZdt = Instant.ofEpochMilli(afternoonRes.confirmedTimeMillis!!).atZone(zoneId)
        assertEquals(25, afternoonZdt.dayOfMonth)
        assertEquals(15, afternoonZdt.hour)
        assertEquals(0, afternoonZdt.minute)

        val deadlineRes = analyzer.analyze(
            "Bölüm",
            listOf(AnalyzerMessage(1, "Hoca", "Ödev teslimi yarın 23:59'da", nowMillis)),
            null,
            nowMillis
        )
        assertNotNull(deadlineRes)
        assertEquals(MeetingStatus.CONFIRMED, deadlineRes!!.status)
        assertEquals("Ödev Teslimi", deadlineRes.title)
        val deadlineZdt = Instant.ofEpochMilli(deadlineRes.confirmedTimeMillis!!).atZone(zoneId)
        assertEquals(26, deadlineZdt.dayOfMonth)
        assertEquals(23, deadlineZdt.hour)
        assertEquals(59, deadlineZdt.minute)

        // Ensure English words "finally" and "recall" don't false-trigger built-in "final"/"call"
        assertNull(
            analyzer.analyze(
                "Ekip",
                listOf(AnalyzerMessage(1, "Can", "Finally 15:00'te bakarım", nowMillis)),
                null,
                nowMillis
            )
        )
        assertNull(
            analyzer.analyze(
                "Ekip",
                listOf(AnalyzerMessage(1, "Can", "Recall 15:00'te oldu", nowMillis)),
                null,
                nowMillis
            )
        )
        // Turkish suffix on "final" MUST still match
        val finalTr = analyzer.analyze(
            "Bölüm",
            listOf(AnalyzerMessage(1, "Ece", "Finalimiz yarın 14:00'te", nowMillis)),
            null,
            nowMillis
        )
        assertNotNull(finalTr)
        assertEquals("Vize / Sınav", finalTr!!.title)
    }

    @Test
    fun `turkish time ranges produce DISCUSSING with multiple candidates`() {
        val r1 = analyzer.analyze(
            "Ekip",
            listOf(AnalyzerMessage(1, "Ali", "Toplantı 15-17 arası mı?", nowMillis)),
            null,
            nowMillis
        )
        assertNotNull(r1)
        assertEquals(MeetingStatus.DISCUSSING, r1!!.status)
        assertTrue(r1.candidateTimes.contains("15:00"))
        assertTrue(r1.candidateTimes.contains("17:00"))
        assertNull(r1.confirmedTimeMillis)

        val r2 = analyzer.analyze(
            "Ekip",
            listOf(AnalyzerMessage(1, "Ali", "Toplantı 3 veya 5", nowMillis)),
            null,
            nowMillis
        )
        assertNotNull(r2)
        assertEquals(MeetingStatus.DISCUSSING, r2!!.status)
        assertTrue(r2.candidateTimes.contains("15:00"))
        assertTrue(r2.candidateTimes.contains("17:00"))

        val r3 = analyzer.analyze(
            "Ekip",
            listOf(AnalyzerMessage(1, "Ali", "Toplantı 15:00 - 16:00", nowMillis)),
            null,
            nowMillis
        )
        assertNotNull(r3)
        assertEquals(MeetingStatus.DISCUSSING, r3!!.status)
        assertTrue(r3.candidateTimes.contains("15:00"))
        assertTrue(r3.candidateTimes.contains("16:00"))

        val r4 = analyzer.analyze(
            "Ekip",
            listOf(AnalyzerMessage(1, "Ali", "Toplantı akşam 7-8 gibi", nowMillis)),
            null,
            nowMillis
        )
        assertNotNull(r4)
        assertEquals(MeetingStatus.DISCUSSING, r4!!.status)
        assertTrue(r4.candidateTimes.contains("19:00"))
        assertTrue(r4.candidateTimes.contains("20:00"))
    }

    @Test
    fun `open Turkish discussion questions produce DISCUSSING without alarm`() {
        val prompts = listOf(
            "Yarın saat kaçta",
            "Toplantı var mı",
            "Toplantı olacak mı",
            "Ne zaman buluşuyoruz"
        )
        for (prompt in prompts) {
            val res = analyzer.analyze(
                "Ekip",
                listOf(AnalyzerMessage(1, "Can", prompt, nowMillis)),
                null,
                nowMillis
            )
            assertNotNull("Expected DISCUSSING for: $prompt", res)
            assertEquals("Expected DISCUSSING for: $prompt", MeetingStatus.DISCUSSING, res!!.status)
            assertNull("Must not confirm time for: $prompt", res.confirmedTimeMillis)
        }

        // Asking current clock time should NOT trigger meeting detection
        val clockQuestion = analyzer.analyze(
            "Ekip",
            listOf(AnalyzerMessage(1, "Can", "Şu an saat kaç?", nowMillis)),
            null,
            nowMillis
        )
        assertNull(clockQuestion)
    }

    @Test
    fun `turkish confirmation phrasings produce CONFIRMED with exact sender and text`() {
        val c1 = analyzer.analyze(
            "Ekip",
            listOf(
                AnalyzerMessage(1, "Ali", "Toplantı kaçta?", nowMillis - 60_000),
                AnalyzerMessage(2, "Veli", "21:00'de kesin", nowMillis)
            ),
            null,
            nowMillis
        )
        assertNotNull(c1)
        assertEquals(MeetingStatus.CONFIRMED, c1!!.status)
        assertEquals("Veli", c1.sourceSender)
        assertEquals("21:00'de kesin", c1.sourceMessageText)
        assertEquals(21, Instant.ofEpochMilli(c1.confirmedTimeMillis!!).atZone(zoneId).hour)

        val c2 = analyzer.analyze(
            "Ahmet Yılmaz",
            listOf(AnalyzerMessage(1, "Ahmet Yılmaz", "Yarın 10'da görüşürüz", nowMillis)),
            null,
            nowMillis
        )
        assertNotNull(c2)
        assertEquals(MeetingStatus.CONFIRMED, c2!!.status)
        assertEquals("Ahmet Yılmaz", c2.sourceSender)
        assertEquals("Yarın 10'da görüşürüz", c2.sourceMessageText)
        val c2Zdt = Instant.ofEpochMilli(c2.confirmedTimeMillis!!).atZone(zoneId)
        assertEquals(26, c2Zdt.dayOfMonth)
        assertEquals(10, c2Zdt.hour)

        val c3 = analyzer.analyze(
            "Ekip",
            listOf(
                AnalyzerMessage(1, "Ali", "Toplantı olacak mı?", nowMillis - 60_000),
                AnalyzerMessage(2, "Zeynep", "Saat 19:30'da başlıyor", nowMillis)
            ),
            null,
            nowMillis
        )
        assertNotNull(c3)
        assertEquals(MeetingStatus.CONFIRMED, c3!!.status)
        assertEquals("Zeynep", c3.sourceSender)
        assertEquals("Saat 19:30'da başlıyor", c3.sourceMessageText)
        val c3Zdt = Instant.ofEpochMilli(c3.confirmedTimeMillis!!).atZone(zoneId)
        assertEquals(19, c3Zdt.hour)
        assertEquals(30, c3Zdt.minute)
    }

    @Test
    fun `confirming candidate from tomorrow inherits tomorrow date cleanly`() {
        val customKeywords = setOf("halı saha")
        val msg1 = AnalyzerMessage(1, "Burak", "Yarın halı saha 20:00 mı 21:00 mi?", nowMillis - 60_000)
        val discussing = analyzer.analyze("Arkadaşlar", listOf(msg1), null, nowMillis, customKeywords)
        assertNotNull(discussing)
        assertEquals(MeetingStatus.DISCUSSING, discussing!!.status)

        val active = ActiveMeetingContext(
            id = 40L,
            title = discussing.title,
            status = MeetingStatus.DISCUSSING,
            candidateTimes = discussing.candidateTimes,
            meetingTimeMillis = null
        )
        val msg2 = AnalyzerMessage(2, "Mert", "Tamam 21.00", nowMillis)
        val confirmed = analyzer.analyze("Arkadaşlar", listOf(msg1, msg2), active, nowMillis, customKeywords)
        assertNotNull(confirmed)
        assertEquals(MeetingStatus.CONFIRMED, confirmed!!.status)
        val zdt = Instant.ofEpochMilli(confirmed.confirmedTimeMillis!!).atZone(zoneId)
        assertEquals(26, zdt.dayOfMonth)
        assertEquals(21, zdt.hour)
        assertEquals(0, zdt.minute)
    }

    @Test
    fun `past tense with custom keywords and quantity ranges are rejected`() {
        val customKeywords = setOf("halı saha", "sınav")
        assertNull(
            analyzer.analyze(
                "Arkadaşlar",
                listOf(AnalyzerMessage(1, "Ali", "Dünkü halı saha çok iyiydi, bitti", nowMillis)),
                null,
                nowMillis,
                customKeywords
            )
        )
        assertNull(
            analyzer.analyze(
                "Bölüm",
                listOf(AnalyzerMessage(1, "Ali", "Sınavı yaptık bitti", nowMillis)),
                null,
                nowMillis,
                customKeywords
            )
        )
        assertNull(
            analyzer.analyze(
                "Ekip",
                listOf(AnalyzerMessage(1, "Ali", "Toplantıya 3-5 kişi gelecek", nowMillis)),
                null,
                nowMillis
            )
        )
    }

    @Test
    fun `meetingUrl is extracted from same or earlier message in conversation window`() {
        val sameMsg = analyzer.analyze(
            "Proje Ekibi",
            listOf(
                AnalyzerMessage(
                    1,
                    "Ayşe",
                    "Yarın 15:00'te toplantı kesin. Link: https://meet.google.com/abc-defg-hij.",
                    nowMillis
                )
            ),
            null,
            nowMillis
        )
        assertNotNull(sameMsg)
        assertEquals(MeetingStatus.CONFIRMED, sameMsg!!.status)
        assertEquals("https://meet.google.com/abc-defg-hij", sameMsg.meetingUrl)

        val earlierMsg = analyzer.analyze(
            "Proje Ekibi",
            listOf(
                AnalyzerMessage(1, "Ayşe", "Toplantı Zoom linki: https://zoom.us/j/555666777", nowMillis - 120_000),
                AnalyzerMessage(2, "Mehmet", "Toplantı yarın 16:00'da kesin", nowMillis)
            ),
            null,
            nowMillis
        )
        assertNotNull(earlierMsg)
        assertEquals(MeetingStatus.CONFIRMED, earlierMsg!!.status)
        assertEquals("https://zoom.us/j/555666777", earlierMsg.meetingUrl)
    }
}
