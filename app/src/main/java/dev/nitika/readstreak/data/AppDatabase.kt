package dev.nitika.readstreak.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        Book::class,
        Chapter::class,
        ReadingSession::class,
        DailyProgress::class,
        StreakState::class,
        Recap::class,
        Highlight::class,
        TextNote::class,
        FreeTextBox::class,
        PenStroke::class
    ],
    version = 3,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun bookDao(): BookDao
    abstract fun chapterDao(): ChapterDao
    abstract fun readingSessionDao(): ReadingSessionDao
    abstract fun dailyProgressDao(): DailyProgressDao
    abstract fun streakDao(): StreakDao
    abstract fun recapDao(): RecapDao
    abstract fun highlightDao(): HighlightDao
    abstract fun textNoteDao(): TextNoteDao
    abstract fun freeTextBoxDao(): FreeTextBoxDao
    abstract fun penStrokeDao(): PenStrokeDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `highlights` (" +
                            "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                            "`bookId` INTEGER NOT NULL, " +
                            "`page` INTEGER NOT NULL, " +
                            "`text` TEXT NOT NULL, " +
                            "`rectsJson` TEXT NOT NULL, " +
                            "`colorHex` TEXT NOT NULL, " +
                            "`createdAt` INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_highlights_bookId_page` " +
                            "ON `highlights` (`bookId`, `page`)"
                )
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `text_notes` (" +
                            "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                            "`bookId` INTEGER NOT NULL, " +
                            "`page` INTEGER NOT NULL, " +
                            "`text` TEXT NOT NULL, " +
                            "`rectsJson` TEXT NOT NULL, " +
                            "`note` TEXT NOT NULL, " +
                            "`createdAt` INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_text_notes_bookId_page` " +
                            "ON `text_notes` (`bookId`, `page`)"
                )

                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `free_text_boxes` (" +
                            "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                            "`bookId` INTEGER NOT NULL, " +
                            "`page` INTEGER NOT NULL, " +
                            "`x` REAL NOT NULL, " +
                            "`y` REAL NOT NULL, " +
                            "`w` REAL NOT NULL, " +
                            "`h` REAL NOT NULL, " +
                            "`text` TEXT NOT NULL, " +
                            "`fontSize` REAL NOT NULL, " +
                            "`colorHex` TEXT NOT NULL, " +
                            "`createdAt` INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_free_text_boxes_bookId_page` " +
                            "ON `free_text_boxes` (`bookId`, `page`)"
                )

                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `pen_strokes` (" +
                            "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                            "`bookId` INTEGER NOT NULL, " +
                            "`page` INTEGER NOT NULL, " +
                            "`pointsJson` TEXT NOT NULL, " +
                            "`colorHex` TEXT NOT NULL, " +
                            "`strokeWidth` REAL NOT NULL, " +
                            "`createdAt` INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_pen_strokes_bookId_page` " +
                            "ON `pen_strokes` (`bookId`, `page`)"
                )
            }
        }

        fun get(context: Context): AppDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "readstreak.db"
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3).build().also { INSTANCE = it }
            }
    }
}
