package com.zamannot.app

import com.zamannot.app.domain.NotionPlanning
import com.zamannot.app.domain.NotionPlanning.AlarmAction.CANCEL
import com.zamannot.app.domain.NotionPlanning.AlarmAction.KEEP
import com.zamannot.app.domain.NotionPlanning.AlarmAction.SET
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class NotionPlanningTest {
    private val zone = ZoneId.of("Europe/Istanbul")
    private fun millis(local: String) = LocalDateTime.parse(local).atZone(zone).toInstant().toEpochMilli()

    private fun action(
        meeting: Boolean = true, closed: Boolean = false, due: Long? = 2_000, previous: Long? = null,
        isNew: Boolean = true, hasAlarm: Boolean = false, auto: Boolean = true
    ) = NotionPlanning.alarmAction(meeting, closed, due, previous, isNew, hasAlarm, auto, nowMillis = 1_000)

    @Test
    fun `meetings get an alarm, ordinary tasks do not`() {
        assertEquals(SET, action())
        assertEquals(KEEP, action(meeting = false))
        assertEquals(KEEP, action(auto = false))
        assertEquals(KEEP, action(due = null))
        assertEquals(KEEP, action(due = 500))
    }

    @Test
    fun `the alarm follows the date and leaves with the task`() {
        assertEquals(SET, action(meeting = false, isNew = false, previous = 1_500, hasAlarm = true))
        assertEquals(CANCEL, action(closed = true, isNew = false, previous = 2_000, hasAlarm = true))
        assertEquals(CANCEL, action(due = null, isNew = false, previous = 2_000, hasAlarm = true))
        // removed by the user: stays removed until the date moves
        assertEquals(KEEP, action(isNew = false, previous = 2_000))
        assertEquals(SET, action(isNew = false, previous = 1_500))
    }

    @Test
    fun `meeting, ownership and closed status are recognised`() {
        assertTrue(NotionPlanning.isMeeting("Haftalık toplantı", "", "Görevler"))
        assertTrue(NotionPlanning.isMeeting("Sprint planı", "", "Toplantılar"))
        assertFalse(NotionPlanning.isMeeting("Logo çizimi", "Tasarım", "Görevler"))
        assertTrue(NotionPlanning.isMine("ASSIGNED", "", ""))
        assertTrue(NotionPlanning.isMine("KEYWORD", "Ayşe Y., Ali Kaya", "Ali Kaya"))
        assertFalse(NotionPlanning.isMine("ALL", "Ayşe Y.", "Ali Kaya"))
        assertTrue(NotionPlanning.isClosed("Done"))
        assertTrue(NotionPlanning.isClosed("İptal"))
        assertFalse(NotionPlanning.isClosed("Devam ediyor"))
    }

    @Test
    fun `a date without an hour rings the evening before, not at midnight`() {
        val due = millis("2026-12-30T23:59")
        val lead = NotionPlanning.leadMinutes("2026-12-30", due, 15, millis("2026-12-26T10:00"), zone)!!
        assertEquals(millis("2026-12-29T20:00"), due - lead * 60_000L)
        assertEquals(15, NotionPlanning.leadMinutes("2026-12-30T14:00:00+03:00", due, 15, 0, zone))
        assertNull(NotionPlanning.leadMinutes("2026-12-30", due, 15, millis("2026-12-30T12:00"), zone))
    }
}
