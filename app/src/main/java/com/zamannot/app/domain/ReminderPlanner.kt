package com.zamannot.app.domain

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/** Decides when the reminder of a plan rings. */
object ReminderPlanner {
    private const val MIN_NOTICE_MILLIS = 60_000L
    private val EVENING_BEFORE = LocalTime.of(20, 0)
    private val SAME_MORNING = LocalTime.of(9, 0)

    /**
     * Minutes before [planMillis] at which to remind, or null when no useful moment is left.
     *
     * A plan with a clock time uses [preferredLeadMinutes] and falls back to the start time itself when that
     * moment has passed. A day-only plan rings the evening before, otherwise that same morning.
     */
    fun leadMinutes(
        planMillis: Long,
        isAllDay: Boolean,
        preferredLeadMinutes: Int,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Int? {
        val moments = if (isAllDay) {
            val day = Instant.ofEpochMilli(planMillis).atZone(zoneId).toLocalDate()
            listOf(day.minusDays(1).atTime(EVENING_BEFORE), day.atTime(SAME_MORNING))
                .map { it.atZone(zoneId).toInstant().toEpochMilli() }
        } else {
            listOf(planMillis - preferredLeadMinutes * 60_000L, planMillis)
        }
        return moments.firstOrNull { it > nowMillis + MIN_NOTICE_MILLIS }
            ?.let { ((planMillis - it) / 60_000L).toInt() }
    }
}
