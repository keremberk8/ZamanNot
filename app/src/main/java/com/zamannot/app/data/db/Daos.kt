package com.zamannot.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface TrackedGroupDao {
    @Query("SELECT * FROM tracked_groups ORDER BY isMuted ASC, isTracked DESC, lastMessageTimeMillis DESC, displayName ASC")
    fun observeAll(): Flow<List<TrackedGroupEntity>>

    @Query("SELECT * FROM tracked_groups WHERE groupKey = :groupKey LIMIT 1")
    suspend fun getByKey(groupKey: String): TrackedGroupEntity?

    @Query("SELECT * FROM tracked_groups WHERE isTracked = 1")
    suspend fun getTrackedGroups(): List<TrackedGroupEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(group: TrackedGroupEntity)

    @Query("UPDATE tracked_groups SET isTracked = :tracked, enabledAtMillis = :enabledAtMillis WHERE groupKey = :groupKey")
    suspend fun setTracking(groupKey: String, tracked: Boolean, enabledAtMillis: Long)

    @Query("UPDATE tracked_groups SET isMuted = :muted WHERE groupKey = :groupKey")
    suspend fun setMuted(groupKey: String, muted: Boolean)

    @Query("UPDATE tracked_groups SET isGroup = :isGroup WHERE groupKey = :groupKey")
    suspend fun updateIsGroup(groupKey: String, isGroup: Boolean)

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
            "AND status IN ('DISCUSSING', 'CONFIRMED') ORDER BY updatedAtMillis DESC, id DESC"
    )
    suspend fun getActiveForGroup(groupKey: String): List<MeetingNoteEntity>

    @Query("SELECT * FROM meeting_notes WHERE status IN ('CONFIRMED', 'DISCUSSING')")
    suspend fun getAllActive(): List<MeetingNoteEntity>

    @Query("SELECT * FROM meeting_notes WHERE status = 'CONFIRMED' AND alarmSet = 1 AND alarmTimeMillis > :nowMillis")
    suspend fun getUpcomingAlarmedMeetings(nowMillis: Long): List<MeetingNoteEntity>

    @Query("SELECT * FROM meeting_notes WHERE status = 'CONFIRMED' AND meetingTimeMillis IS NOT NULL AND meetingTimeMillis >= :nowMillis ORDER BY meetingTimeMillis ASC")
    suspend fun getUpcomingConfirmed(nowMillis: Long): List<MeetingNoteEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(meeting: MeetingNoteEntity): Long

    @Update
    suspend fun update(meeting: MeetingNoteEntity)

    @Query(
        "UPDATE meeting_notes SET status = 'EXPIRED', updatedAtMillis = :nowMillis " +
            "WHERE status = 'CONFIRMED' AND meetingTimeMillis IS NOT NULL AND meetingTimeMillis < :expireThresholdMillis"
    )
    suspend fun expirePastMeetings(nowMillis: Long, expireThresholdMillis: Long): Int

    @Query("UPDATE meeting_notes SET status = 'EXPIRED' WHERE status = 'DISCUSSING' AND updatedAtMillis < :staleBeforeMillis")
    suspend fun expireStaleDiscussions(staleBeforeMillis: Long): Int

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
    @Query("SELECT * FROM notion_tasks ORDER BY isCompleted ASC, isRead ASC, discoveredAtMillis DESC, lastEditedTimeMillis DESC")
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

    @Query("UPDATE notion_tasks SET isCompleted = :completed WHERE pageId = :pageId")
    suspend fun setCompleted(pageId: String, completed: Boolean)

    @Query("UPDATE notion_tasks SET deadlineReminderSent = 1 WHERE pageId = :pageId")
    suspend fun markDeadlineReminderSent(pageId: String)

    @Query(
        "SELECT * FROM notion_tasks " +
            "WHERE isCompleted = 0 AND deadlineReminderSent = 0 " +
            "AND dueTimeMillis IS NOT NULL AND dueTimeMillis > :nowMillis AND dueTimeMillis <= :windowEndMillis " +
            "ORDER BY dueTimeMillis ASC"
    )
    suspend fun getUpcomingDueUnreminded(nowMillis: Long, windowEndMillis: Long): List<NotionTaskEntity>

    @Query("SELECT * FROM notion_tasks WHERE isCompleted = 0 AND dueTimeMillis IS NOT NULL ORDER BY dueTimeMillis ASC")
    suspend fun getUncompletedWithDueDate(): List<NotionTaskEntity>

    @Query("DELETE FROM notion_tasks WHERE pageId = :pageId")
    suspend fun deleteById(pageId: String)
}

@Dao
interface AlarmDao {
    @Query("SELECT * FROM alarms ORDER BY isEnabled DESC, triggerTimeMillis ASC")
    fun observeAll(): Flow<List<AlarmEntity>>

    @Query("SELECT * FROM alarms WHERE isEnabled = 1 AND triggerTimeMillis > :nowMillis ORDER BY triggerTimeMillis ASC")
    fun observeEnabledUpcoming(nowMillis: Long): Flow<List<AlarmEntity>>

    @Query("SELECT * FROM alarms WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): AlarmEntity?

    @Query("SELECT * FROM alarms WHERE isEnabled = 1 AND triggerTimeMillis > :nowMillis ORDER BY triggerTimeMillis ASC")
    suspend fun getEnabledFuture(nowMillis: Long): List<AlarmEntity>

    @Query("SELECT * FROM alarms WHERE sourceType = :sourceType AND sourceId = :sourceId ORDER BY id DESC LIMIT 1")
    suspend fun getBySource(sourceType: String, sourceId: String): AlarmEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(alarm: AlarmEntity): Long

    @Update
    suspend fun update(alarm: AlarmEntity)

    @Query("UPDATE alarms SET isEnabled = :enabled, updatedAtMillis = :updatedAtMillis WHERE id = :id")
    suspend fun setEnabled(id: Long, enabled: Boolean, updatedAtMillis: Long)

    @Query("DELETE FROM alarms WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM alarms WHERE sourceType = :sourceType AND sourceId = :sourceId")
    suspend fun deleteBySource(sourceType: String, sourceId: String)
}

@Dao
interface CalendarEventDao {
    @Query("SELECT * FROM calendar_events ORDER BY startTimeMillis ASC")
    fun observeAll(): Flow<List<CalendarEventEntity>>

    @Query("SELECT * FROM calendar_events ORDER BY startTimeMillis ASC")
    suspend fun getAllSync(): List<CalendarEventEntity>

    @Query("SELECT * FROM calendar_events WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): CalendarEventEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(event: CalendarEventEntity): Long

    @Update
    suspend fun update(event: CalendarEventEntity)

    @Query("DELETE FROM calendar_events WHERE id = :id")
    suspend fun deleteById(id: Long)
}
