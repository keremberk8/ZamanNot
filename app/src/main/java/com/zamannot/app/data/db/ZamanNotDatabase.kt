package com.zamannot.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        TrackedGroupEntity::class,
        ChatMessageEntity::class,
        MeetingNoteEntity::class,
        NotionTaskEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class ZamanNotDatabase : RoomDatabase() {
    abstract fun trackedGroupDao(): TrackedGroupDao
    abstract fun chatMessageDao(): ChatMessageDao
    abstract fun meetingNoteDao(): MeetingNoteDao
    abstract fun notionTaskDao(): NotionTaskDao

    companion object {
        @Volatile
        private var INSTANCE: ZamanNotDatabase? = null

        fun getInstance(context: Context): ZamanNotDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    ZamanNotDatabase::class.java,
                    "zamannot.db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
