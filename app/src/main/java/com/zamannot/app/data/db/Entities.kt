package com.zamannot.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "tracked_groups")
data class TrackedGroupEntity(
    @PrimaryKey val groupKey: String,
    val displayName: String,
    val packageName: String = "com.whatsapp",
    val isTracked: Boolean = false,
    val enabledAtMillis: Long = 0L,
    val lastMessagePreview: String = "",
    val lastMessageTimeMillis: Long = 0L,
    val messageCount: Int = 0,
    val isGroup: Boolean = true,
    val isMuted: Boolean = false
)

@Entity(
    tableName = "chat_messages",
    indices = [
        Index(value = ["dedupKey"], unique = true),
        Index(value = ["groupKey"])
    ]
)
data class ChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val dedupKey: String,
    val groupKey: String,
    val groupDisplayName: String,
    val senderName: String,
    val messageText: String,
    val timestampMillis: Long,
    val receivedAtMillis: Long,
    val isSimulated: Boolean = false
)

@Entity(
    tableName = "meeting_notes",
    indices = [Index(value = ["groupKey"])]
)
data class MeetingNoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val groupKey: String,
    val groupDisplayName: String,
    val title: String,
    val status: String,
    val candidateTimesJson: String = "[]",
    val meetingTimeMillis: Long? = null,
    val noteText: String = "",
    val sourceSender: String = "",
    val sourceMessageText: String = "",
    val sourceMessageTimeMillis: Long = 0L,
    val discussionTrailJson: String = "[]",
    val engineUsed: String = "OFFLINE_NLP",
    val alarmSet: Boolean = false,
    val alarmTimeMillis: Long? = null,
    val alarmLeadMinutes: Int = 15,
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L,
    val meetingUrl: String = "",
    /** Only the day is known; meetingTimeMillis is then 23:59 of that day. */
    @ColumnInfo(defaultValue = "0") val isAllDay: Boolean = false
)

@Entity(tableName = "notion_tasks")
data class NotionTaskEntity(
    @PrimaryKey val pageId: String,
    val databaseId: String,
    val databaseTitle: String,
    val title: String,
    val statusText: String = "",
    val assigneesText: String = "",
    val tagsText: String = "",
    val descriptionSnippet: String = "",
    val dueDateIso: String? = null,
    val dueTimeMillis: Long? = null,
    val notionUrl: String = "",
    val matchReason: String = "",
    val matchType: String = "KEYWORD",
    val isRead: Boolean = false,
    val isNotified: Boolean = false,
    val alarmSet: Boolean = false,
    val createdTimeMillis: Long = 0L,
    val lastEditedTimeMillis: Long = 0L,
    val discoveredAtMillis: Long = 0L,
    val isCompleted: Boolean = false,
    val deadlineReminderSent: Boolean = false
)

@Entity(
    tableName = "alarms",
    indices = [
        Index(value = ["triggerTimeMillis"]),
        Index(value = ["sourceType", "sourceId"])
    ]
)
data class AlarmEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val subtitle: String = "",
    val triggerTimeMillis: Long,
    val sourceType: String = "MANUAL",
    val sourceId: String = "",
    val isEnabled: Boolean = true,
    val vibrate: Boolean = true,
    val snoozeMinutes: Int = 10,
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L,
    val repeatDaysMask: Int = 0,
    val actionUrl: String = ""
)

@Entity(
    tableName = "calendar_events",
    indices = [Index(value = ["startTimeMillis"])]
)
data class CalendarEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val notes: String = "",
    val startTimeMillis: Long,
    val endTimeMillis: Long? = null,
    val category: String = "PERSONAL",
    val alarmId: Long? = null,
    val createdAtMillis: Long = 0L,
    val repeatDaysMask: Int = 0
)
