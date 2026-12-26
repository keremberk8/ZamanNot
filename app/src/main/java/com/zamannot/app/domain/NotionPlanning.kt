package com.zamannot.app.domain

import java.time.ZoneId

/** Decides where a Notion task is listed and what happens to its alarm. */
object NotionPlanning {
    private val meetingWords = listOf("toplantı", "toplanti", "görüşme", "meeting", "sunum", "randevu", "mülakat", "buluşma")
    private val closedStatuses = listOf(
        "done", "complete", "completed", "tamamlandı", "tamamlandi", "bitti",
        "iptal", "iptal edildi", "canceled", "cancelled"
    )

    enum class AlarmAction { SET, CANCEL, KEEP }

    /** Tasks given to me or naming me; everything else is "where I am". */
    fun isMine(matchType: String, assigneesText: String, userName: String): Boolean =
        matchType == "ASSIGNED" || matchType == "MENTIONED" ||
            (userName.isNotBlank() && assigneesText.contains(userName.trim(), ignoreCase = true))

    fun isMeeting(title: String, tags: String, databaseTitle: String): Boolean {
        val text = "$title $tags $databaseTitle"
        return meetingWords.any { TurkishTextUtils.matchesKeywordSmart(text, it) }
    }

    fun isClosed(statusText: String): Boolean =
        statusText.trim().lowercase(TurkishTextUtils.TR_LOCALE) in closedStatuses ||
            statusText.trim().lowercase() in closedStatuses

    /**
     * [isNew] is true the first time a task is seen. An alarm the user removed stays removed
     * until the date changes in Notion.
     */
    fun alarmAction(
        isMeeting: Boolean,
        isClosed: Boolean,
        dueMillis: Long?,
        previousDueMillis: Long?,
        isNew: Boolean,
        hasAlarm: Boolean,
        autoEnabled: Boolean,
        nowMillis: Long
    ): AlarmAction {
        val dueChanged = !isNew && dueMillis != previousDueMillis
        if (isClosed || dueMillis == null) return if (hasAlarm) AlarmAction.CANCEL else AlarmAction.KEEP
        if (dueMillis <= nowMillis) return if (hasAlarm && dueChanged) AlarmAction.CANCEL else AlarmAction.KEEP
        // An alarm already set, by hand or automatically, follows the new date
        if (hasAlarm && dueChanged) return AlarmAction.SET
        if (!hasAlarm && isMeeting && autoEnabled && (isNew || dueChanged)) return AlarmAction.SET
        return AlarmAction.KEEP
    }

    /** Minutes before [dueMillis] to ring; a date without an hour rings the evening before. */
    fun leadMinutes(
        dueDateIso: String?,
        dueMillis: Long,
        preferredLeadMinutes: Int,
        nowMillis: Long,
        zoneId: ZoneId
    ): Int? {
        val dayOnly = dueDateIso != null && !dueDateIso.contains("T")
        return if (dayOnly) {
            ReminderPlanner.leadMinutes(dueMillis, true, preferredLeadMinutes, nowMillis, zoneId)
        } else {
            preferredLeadMinutes
        }
    }
}
