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

/** "2 ay sonra", "3 güne", "ay sonunda"... said on Saturday 26 December 2026. */
class RelativeTimeTest {
    private val zone = ZoneId.of("Europe/Istanbul")
    private val analyzer = OfflineTurkishMeetingAnalyzer(zone)

    private fun millis(local: String) = LocalDateTime.parse(local).atZone(zone).toInstant().toEpochMilli()

    private fun analyze(
        text: String,
        now: String = "2026-12-26T10:00",
        active: ActiveMeetingContext? = null
    ): MeetingAnalysisResult? =
        analyzer.analyze("Ekip", listOf(AnalyzerMessage(1, "Ali", text, millis(now))), active, millis(now))

    /** "yyyy-MM-ddTHH:mm", a bare date for a day-only plan, or "-" when no confirmed plan came out. */
    private fun planOf(text: String, now: String = "2026-12-26T10:00"): String {
        val result = analyze(text, now) ?: return "-"
        if (result.status != MeetingStatus.CONFIRMED) return "-"
        val at = Instant.ofEpochMilli(result.confirmedTimeMillis!!).atZone(zone).toLocalDateTime()
        return if (result.isAllDay) at.toLocalDate().toString() else at.toString()
    }

    private fun check(vararg cases: Pair<String, String>, now: String = "2026-12-26T10:00") {
        val expected = cases.joinToString("\n") { "${it.first} => ${it.second}" }
        val actual = cases.joinToString("\n") { "${it.first} => ${planOf(it.first, now)}" }
        assertEquals(expected, actual)
    }

    @Test
    fun `months ahead with a day of month, the reported message`() {
        check(
            "2 ay sonra 22 de toplantı var" to "2027-02-22",
            "2 ay sonra 22'de toplantı var" to "2027-02-22",
            "2 ay sonra 22'sinde toplantı var" to "2027-02-22",
            "2 ay sonra ayın 22 sinde toplantı var" to "2027-02-22",
            "iki ay sonra 22 de toplantı var" to "2027-02-22",
            "2 ay sonra toplantı var 22 sinde" to "2027-02-22",
            "toplantımız var 2 ay sonra 22 sinde" to "2027-02-22"
        )
        check("2 ay sonra 22 de toplantı var" to "2027-02-22", now = "2026-12-26T23:30")
    }

    @Test
    fun `a spoken clock time stays a clock time`() {
        check(
            "2 ay sonra saat 22 de toplantı var" to "2027-02-26T22:00",
            "2 ay sonra 22 sinde saat 14 te toplantı" to "2027-02-22T14:00",
            "2 ay sonra akşam 8 de toplantı var" to "2027-02-26T20:00"
        )
    }

    @Test
    fun `days, weeks and months from now`() {
        check(
            "2 ay sonra toplantı var" to "2027-02-26",
            "3 gün sonra saat 15 te toplantı" to "2026-12-29T15:00",
            "3 gün sonra toplantı var" to "2026-12-29",
            "3 güne sınav var" to "2026-12-29",
            "bir hafta sonra toplantı var" to "2027-01-02",
            "2 hafta sonra salı toplantı var" to "2027-01-05",
            "bundan 10 gün sonra toplantı var" to "2027-01-05",
            "yarından 2 gün sonra toplantı var" to "2026-12-29"
        )
    }

    @Test
    fun `named parts of the calendar`() {
        check(
            "gelecek ay 5'inde toplantı var" to "2027-01-05",
            "22 sinde toplantı var" to "2027-01-22",
            "30 unda toplantı var" to "2026-12-30",
            "ay sonunda teslim var" to "2026-12-31",
            "haftaya hafta sonu buluşuyoruz" to "2027-01-02",
            "martın 15 inde toplantı var" to "2027-03-15"
        )
    }

    @Test
    fun `hours and minutes from now`() {
        check(
            "1 saat sonra toplantı" to "2026-12-26T11:00",
            "yarım saat sonra toplantı" to "2026-12-26T10:30",
            "10 dakikaya toplantı var" to "2026-12-26T10:10",
            "bir buçuk saat sonra toplantı" to "2026-12-26T11:30",
            // relative to another moment, not to now
            "yarın saat 3 te toplantı, 1 saat sonra yemek" to "2026-12-27T15:00",
            "toplantıdan 2 saat sonra buluşalım" to "-",
            "10 dk sonra ders bitiyor" to "-"
        )
    }

    @Test
    fun `no day can be named, so nothing is scheduled for today`() {
        check(
            "gelecek ay toplantı var" to "-",
            "gelecek ay saat 3 te toplantı" to "-",
            "martta saat 3 te toplantı" to "-",
            "ileride saat 5 te toplantı var" to "-",
            "birkaç gün sonra saat 3 te toplantı" to "-",
            "2 gün önce saat 3 te toplantı vardı" to "-"
        )
    }

    @Test
    fun `room numbers are not hours`() {
        check(
            "yarın toplantı var oda 5'te" to "2026-12-27",
            "yarın saat 3 te oda 5 te toplantı" to "2026-12-27T15:00"
        )
    }

    @Test
    fun `future verb forms and more event words count`() {
        check(
            "yarın saat 3 te toplanacağız" to "2026-12-27T15:00",
            "yarın 14 te buluşacağız" to "2026-12-27T14:00",
            "cuma 14 te brifing var" to "2027-01-01T14:00"
        )
    }

    @Test
    fun `month before day, and next year said before a date`() {
        check("ocak 5 saat 11 de toplantı" to "2027-01-05T11:00", "mart 3 te toplantı var" to "2027-03-03")
        check("seneye 15 martta toplantı var" to "2028-03-15", now = "2027-02-01T10:00")
    }

    @Test
    fun `time remaining counts from now`() {
        check(
            "sınava 3 gün kaldı" to "2026-12-29",
            "toplantıya 2 gün kaldı" to "2026-12-28",
            "toplantıya 10 dakika kaldı" to "2026-12-26T10:10",
            "dersin bitmesine 10 dk kaldı" to "-"
        )
    }

    @Test
    fun `postponing by an amount moves the agreed time`() {
        val agreed = ActiveMeetingContext(
            id = 1, title = "Toplantı", status = MeetingStatus.CONFIRMED, candidateTimes = listOf("15:00"),
            meetingTimeMillis = millis("2026-12-28T15:00")
        )
        val cases = listOf(
            "toplantı 1 saat ertelendi" to "2026-12-28T16:00",
            "toplantıyı yarım saat erteledik" to "2026-12-28T15:30",
            "toplantı 15 dk öne alındı" to "2026-12-28T14:45",
            "toplantı 2 gün ertelendi" to "2026-12-30T15:00",
            "toplantı 1 hafta sonraya ertelendi" to "2027-01-04T15:00"
        )
        val actual = cases.map { (text, _) ->
            val at = analyze(text, active = agreed)?.takeIf { it.status == MeetingStatus.CONFIRMED }?.confirmedTimeMillis
            text to (at?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDateTime().toString() } ?: "-")
        }
        assertEquals(cases, actual)
    }

    @Test
    fun `vague words elsewhere in the message do not hide a concrete time`() {
        check(
            "toplantı saat 3 te, birkaç saat sürer" to "2026-12-26T15:00",
            "1 gün önce haber verin, toplantı saat 3 te" to "2026-12-26T15:00",
            "toplantıdan 1 gün önce hazırlanın, toplantı saat 3 te" to "2026-12-26T15:00",
            "birkaç gün içinde saat 3 te toplantı" to "-"
        )
    }

    @Test
    fun `a day of month is not confused with a clock time or a name`() {
        check(
            "2 ay sonra 22 saat 14 te toplantı" to "2027-02-22T14:00",
            "15 ine kadar ödev teslimi var" to "2027-01-15",
            "2 ay sonra 10 kişilik toplantı var" to "2027-02-26",
            "Eylül 5 te gelecek, toplantı var" to "2026-12-26T17:00",
            "ekim 5 saat 11 de toplantı" to "2027-10-05T11:00"
        )
    }

    @Test
    fun `with two days in one message the one next to the meeting wins`() {
        check(
            "2 gün sonra sınav var yarın saat 3 te toplanalım" to "2026-12-27T15:00",
            "yarın 3 te toplantı, 1 hafta sonra da sınav var" to "2026-12-27T15:00",
            "3 gün sonra tatil var toplantı yarın" to "2026-12-27",
            "bugün söyleyeyim 2 ay sonra 22 de toplantı var" to "2027-02-22",
            "bugünden 3 gün sonra toplantı var" to "2026-12-29"
        )
    }

    @Test
    fun `a clock time said later lands on the far away day`() {
        val planned = ActiveMeetingContext(
            id = 1, title = "Toplantı", status = MeetingStatus.CONFIRMED, candidateTimes = emptyList(),
            meetingTimeMillis = millis("2027-02-22T23:59"), isAllDay = true
        )
        val result = analyze("toplantı saat 3 te", active = planned)!!
        assertEquals(millis("2027-02-22T15:00"), result.confirmedTimeMillis)
        assertNull(analyze("2 ay sonra görüşürüz"))
    }
}
