package com.zamannot.app.data.db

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
    val messageCount: Int = 0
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
    val updatedAtMillis: Long = 0L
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
    val discoveredAtMillis: Long = 0L
)
