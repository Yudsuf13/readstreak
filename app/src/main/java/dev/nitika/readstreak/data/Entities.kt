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

/** Selected passage with a hidden note. Rendered as an underline, not a highlight fill. */
@Entity(tableName = "text_notes", indices = [Index(value = ["bookId", "page"])])
data class TextNote(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: Long,
    val page: Int,
    val text: String,
    val rectsJson: String,
    val note: String,
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * Free-floating text on a page. x/y/w/h are normalized to the page (0f..1f)
 * so the box stays put under zoom and pan.
 */
@Entity(tableName = "free_text_boxes", indices = [Index(value = ["bookId", "page"])])
data class FreeTextBox(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: Long,
    val page: Int,
    val x: Float,
    val y: Float,
    val w: Float,
    val h: Float,
    val text: String,
    val fontSize: Float,
    val colorHex: String,
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * One finger-drawn stroke. pointsJson is a list of normalized (x, y) points.
 * strokeWidth is in dp at 1× zoom and scales with the page.
 */
@Entity(tableName = "pen_strokes", indices = [Index(value = ["bookId", "page"])])
data class PenStroke(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: Long,
    val page: Int,
    val pointsJson: String,
    val colorHex: String,
    val strokeWidth: Float,
    val createdAt: Long = System.currentTimeMillis()
)
