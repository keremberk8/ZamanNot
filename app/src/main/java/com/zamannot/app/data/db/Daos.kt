package com.zamannot.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface TrackedGroupDao {
    @Query("SELECT * FROM tracked_groups ORDER BY isTracked DESC, lastMessageTimeMillis DESC, displayName ASC")
    fun observeAll(): Flow<List<TrackedGroupEntity>>

    @Query("SELECT * FROM tracked_groups WHERE groupKey = :groupKey LIMIT 1")
    suspend fun getByKey(groupKey: String): TrackedGroupEntity?

    @Query("SELECT * FROM tracked_groups WHERE isTracked = 1")
    suspend fun getTrackedGroups(): List<TrackedGroupEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(group: TrackedGroupEntity)

    @Query("UPDATE tracked_groups SET isTracked = :tracked, enabledAtMillis = :enabledAtMillis WHERE groupKey = :groupKey")
    suspend fun setTracking(groupKey: String, tracked: Boolean, enabledAtMillis: Long)

    @Query(
        "UPDATE tracked_groups SET displayName = :displayName, packageName = :packageName, " +
            "lastMessagePreview = :preview, lastMessageTimeMillis = :timeMillis, " +
            "messageCount = messageCount + 1 WHERE groupKey = :groupKey"
    )
    suspend fun recordMessageMetadata(
        groupKey: String,
        displayName: String,
        packageName: String,
        preview: String,
        timeMillis: Long
    )

    @Query("DELETE FROM tracked_groups WHERE groupKey = :groupKey")
    suspend fun deleteByKey(groupKey: String)
}

@Dao
interface ChatMessageDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(message: ChatMessageEntity): Long

    @Query(
        "SELECT * FROM (SELECT * FROM chat_messages WHERE groupKey = :groupKey " +
            "ORDER BY timestampMillis DESC, id DESC LIMIT :limit) ORDER BY timestampMillis ASC, id ASC"
    )
    suspend fun getRecentMessages(groupKey: String, limit: Int = 20): List<ChatMessageEntity>

    @Query("DELETE FROM chat_messages WHERE timestampMillis < :cutoffMillis")
    suspend fun pruneOldMessages(cutoffMillis: Long): Int

    @Query("DELETE FROM chat_messages WHERE groupKey = :groupKey")
    suspend fun deleteForGroup(groupKey: String)
}

@Dao
interface MeetingNoteDao {
    @Query("SELECT * FROM meeting_notes ORDER BY CASE status WHEN 'CONFIRMED' THEN 0 WHEN 'DISCUSSING' THEN 1 WHEN 'CANCELLED' THEN 2 ELSE 3 END, COALESCE(meetingTimeMillis, updatedAtMillis) ASC")
    fun observeAll(): Flow<List<MeetingNoteEntity>>

    @Query("SELECT * FROM meeting_notes WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): MeetingNoteEntity?

    @Query(
        "SELECT * FROM meeting_notes WHERE groupKey = :groupKey " +
            "AND status IN ('DISCUSSING', 'CONFIRMED') ORDER BY updatedAtMillis DESC LIMIT 1"
    )
    suspend fun getLatestActiveForGroup(groupKey: String): MeetingNoteEntity?

    @Query("SELECT * FROM meeting_notes WHERE status IN ('CONFIRMED', 'DISCUSSING')")
    suspend fun getAllActive(): List<MeetingNoteEntity>

    @Query("SELECT * FROM meeting_notes WHERE status = 'CONFIRMED' AND alarmSet = 1 AND alarmTimeMillis > :nowMillis")
    suspend fun getUpcomingAlarmedMeetings(nowMillis: Long): List<MeetingNoteEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(meeting: MeetingNoteEntity): Long

    @Update
    suspend fun update(meeting: MeetingNoteEntity)

    @Query(
        "UPDATE meeting_notes SET status = 'EXPIRED', updatedAtMillis = :nowMillis " +
            "WHERE status = 'CONFIRMED' AND meetingTimeMillis IS NOT NULL AND meetingTimeMillis < :expireThresholdMillis"
    )
    suspend fun expirePastMeetings(nowMillis: Long, expireThresholdMillis: Long): Int

    @Query(
        "UPDATE meeting_notes SET alarmSet = :alarmSet, alarmTimeMillis = :alarmTimeMillis, " +
            "alarmLeadMinutes = :leadMinutes, updatedAtMillis = :updatedAtMillis WHERE id = :id"
    )
    suspend fun markAlarmSet(
        id: Long,
        alarmSet: Boolean,
        alarmTimeMillis: Long?,
        leadMinutes: Int,
        updatedAtMillis: Long
    )

    @Query("UPDATE meeting_notes SET noteText = :noteText, updatedAtMillis = :updatedAtMillis WHERE id = :id")
    suspend fun updateNoteText(id: Long, noteText: String, updatedAtMillis: Long)

    @Query("DELETE FROM meeting_notes WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM meeting_notes WHERE groupKey = :groupKey")
    suspend fun deleteForGroup(groupKey: String)
}

@Dao
interface NotionTaskDao {
    @Query("SELECT * FROM notion_tasks ORDER BY isRead ASC, discoveredAtMillis DESC, lastEditedTimeMillis DESC")
    fun observeAll(): Flow<List<NotionTaskEntity>>

    @Query("SELECT * FROM notion_tasks WHERE pageId = :pageId LIMIT 1")
    suspend fun getById(pageId: String): NotionTaskEntity?

    @Query("SELECT COUNT(*) FROM notion_tasks WHERE isRead = 0")
    fun observeUnreadCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(task: NotionTaskEntity)

    @Query("UPDATE notion_tasks SET isRead = 1 WHERE pageId = :pageId")
    suspend fun markRead(pageId: String)

    @Query("UPDATE notion_tasks SET isRead = 1")
    suspend fun markAllRead()

    @Query("UPDATE notion_tasks SET isNotified = 1 WHERE pageId = :pageId")
    suspend fun markNotified(pageId: String)

    @Query("UPDATE notion_tasks SET alarmSet = :alarmSet WHERE pageId = :pageId")
    suspend fun markAlarmSet(pageId: String, alarmSet: Boolean)

    @Query("DELETE FROM notion_tasks WHERE pageId = :pageId")
    suspend fun deleteById(pageId: String)
}
