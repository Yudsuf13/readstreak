package dev.nitika.readstreak.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        Book::class,
        Chapter::class,
        ReadingSession::class,
        DailyProgress::class,
        StreakState::class,
        Recap::class
    ],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun bookDao(): BookDao
    abstract fun chapterDao(): ChapterDao
    abstract fun readingSessionDao(): ReadingSessionDao
    abstract fun dailyProgressDao(): DailyProgressDao
    abstract fun streakDao(): StreakDao
    abstract fun recapDao(): RecapDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun get(context: Context): AppDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "readstreak.db"
                ).build().also { INSTANCE = it }
            }
    }
}