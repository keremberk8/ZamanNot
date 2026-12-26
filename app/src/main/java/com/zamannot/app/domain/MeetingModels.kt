package com.zamannot.app.domain

enum class MeetingStatus {
    DISCUSSING,
    CONFIRMED,
    CANCELLED,
    EXPIRED;

    companion object {
        fun fromStringOrNull(value: String?): MeetingStatus? {
            return entries.firstOrNull { it.name.equals(value?.trim(), ignoreCase = true) }
        }
    }
}

enum class AnalysisEngine {
    GEMINI_AI,
    OFFLINE_NLP
}

data class AnalyzerMessage(
    val id: Long,
    val sender: String,
    val text: String,
    val timestampMillis: Long
)

data class ActiveMeetingContext(
    val id: Long,
    val title: String,
    val status: MeetingStatus,
    val candidateTimes: List<String>,
    val meetingTimeMillis: Long?,
    val isAllDay: Boolean = false,
    val lastActivityMillis: Long? = null
)

data class MeetingAnalysisResult(
    val status: MeetingStatus?,
    val title: String,
    val candidateTimes: List<String>,
    val confirmedTimeMillis: Long?,
    val noteSummary: String,
    val sourceSender: String,
    val sourceMessageText: String,
    val sourceMessageTimeMillis: Long,
    val discussionTrail: List<String>,
    val engine: AnalysisEngine,
    val isReschedule: Boolean = false,
    val matchedKeyword: String? = null,
    val meetingUrl: String? = null,
    /** Only the day is known; [confirmedTimeMillis] is then the end of that day. */
    val isAllDay: Boolean = false
)
