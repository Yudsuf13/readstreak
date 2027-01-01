package dev.nitika.readstreak.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "books")
data class Book(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uri: String,
    val title: String,
    val author: String? = null,
    val pageCount: Int = 0,
    val currentPage: Int = 0,
    val currentChapterId: Long? = null,
    val status: String = "not_started",
    val isFocus: Boolean = false,
    val importedAt: Long = System.currentTimeMillis(),
    val lastReadAt: Long? = null,
    val totalMinutes: Int = 0
)

@Entity(tableName = "chapters")
data class Chapter(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: Long,
    val orderIndex: Int,
    val title: String,
    val startPage: Int,
    val endPage: Int,
    val status: String = "not_started",
    val summaryCached: String? = null
)

@Entity(tableName = "reading_sessions")
data class ReadingSession(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: Long,
    val startedAt: Long,
    val endedAt: Long,
    val pagesRead: Int = 0,
    val minutes: Int = 0
)

@Entity(tableName = "daily_progress")
data class DailyProgress(
    @PrimaryKey val date: String,
    val minutesRead: Int = 0,
    val pagesRead: Int = 0,
    val goalMet: Boolean = false
)

@Entity(tableName = "streak_state")
data class StreakState(
    @PrimaryKey val id: Int = 1,
    val current: Int = 0,
    val longest: Int = 0,
    val lastActiveDate: String? = null,
    val freezesRemaining: Int = 1
)

@Entity(tableName = "recaps")
data class Recap(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: Long,
    val upToChapterId: Long,
    val generatedAt: Long = System.currentTimeMillis(),
    val content: String
)

@Entity(tableName = "highlights", indices = [Index(value = ["bookId", "page"])])
data class Highlight(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: Long,
    val page: Int,
    val text: String,
    val rectsJson: String,
    val colorHex: String,
    val createdAt: Long = System.currentTimeMillis()
)
