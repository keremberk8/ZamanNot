package com.zamannot.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        TrackedGroupEntity::class,
        ChatMessageEntity::class,
        MeetingNoteEntity::class,
        NotionTaskEntity::class,
        AlarmEntity::class,
        CalendarEventEntity::class
    ],
    version = 4,
    exportSchema = false
)
abstract class ZamanNotDatabase : RoomDatabase() {
    abstract fun trackedGroupDao(): TrackedGroupDao
    abstract fun chatMessageDao(): ChatMessageDao
    abstract fun meetingNoteDao(): MeetingNoteDao
    abstract fun notionTaskDao(): NotionTaskDao
    abstract fun alarmDao(): AlarmDao
    abstract fun calendarEventDao(): CalendarEventDao

    companion object {
        @Volatile
        private var INSTANCE: ZamanNotDatabase? = null

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE meeting_notes ADD COLUMN meetingUrl TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE alarms ADD COLUMN repeatDaysMask INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE alarms ADD COLUMN actionUrl TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE calendar_events ADD COLUMN repeatDaysMask INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE meeting_notes ADD COLUMN isAllDay INTEGER NOT NULL DEFAULT 0")
            }
        }

        fun getInstance(context: Context): ZamanNotDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    ZamanNotDatabase::class.java,
                    "zamannot.db"
                )
                    .addMigrations(MIGRATION_2_3, MIGRATION_3_4)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
