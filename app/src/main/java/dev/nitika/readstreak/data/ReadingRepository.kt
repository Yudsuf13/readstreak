package dev.nitika.readstreak.data

import android.content.Context
import dev.nitika.readstreak.util.DateUtil
import dev.nitika.readstreak.util.Prefs

object ReadingRepository {

    suspend fun updateProgress(db: AppDatabase, bookId: Long, page: Int) {
        val book = db.bookDao().getById(bookId) ?: return
        val pageCount = book.pageCount
        val safePage = if (pageCount > 0) page.coerceIn(0, pageCount - 1) else 0
        val chapter = db.chapterDao().getChapterForPage(bookId, safePage)
        val finished = pageCount > 0 && safePage >= pageCount - 1

        db.bookDao().update(
            book.copy(
                currentPage = safePage,
                currentChapterId = chapter?.id,
                lastReadAt = System.currentTimeMillis(),
                status = if (finished) "finished" else "reading"
            )
        )

        val chapters = db.chapterDao().getForBook(bookId)
        chapters.forEach { ch ->
            val newStatus = when {
                safePage > ch.endPage -> "done"
                safePage in ch.startPage..ch.endPage -> "in_progress"
                else -> "not_started"
            }
            if (ch.status != newStatus) db.chapterDao().update(ch.copy(status = newStatus))
        }
    }

    // Called when a reading session ends (reader closed / app backgrounded).
    suspend fun recordSession(
        context: Context,
        db: AppDatabase,
        bookId: Long,
        minutes: Int
    ) {
        if (minutes <= 0) return

        val now = System.currentTimeMillis()
        db.readingSessionDao().insert(
            ReadingSession(
                bookId = bookId,
                startedAt = now - minutes * 60_000L,
                endedAt = now,
                minutes = minutes
            )
        )

        val today = DateUtil.todayString()
        val existing = db.dailyProgressDao().get(today)
        val prevMinutes = existing?.minutesRead ?: 0
        val newMinutes = prevMinutes + minutes
        val goal = Prefs.getGoalMinutes(context)
        val newGoalMet = newMinutes >= goal

        db.dailyProgressDao().upsert(
            DailyProgress(
                date = today,
                minutesRead = newMinutes,
                pagesRead = existing?.pagesRead ?: 0,
                goalMet = newGoalMet
            )
        )

        if (newGoalMet && existing?.goalMet != true) {
            StreakRepository.onGoalMet(db)
        }

        val book = db.bookDao().getById(bookId)
        if (book != null) {
            db.bookDao().update(
                book.copy(
                    totalMinutes = book.totalMinutes + minutes,
                    lastReadAt = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun deleteBook(db: AppDatabase, bookId: Long) {
        db.chapterDao().clearForBook(bookId)
        db.recapDao().clearForBook(bookId)
        db.readingSessionDao().deleteForBook(bookId)
        db.highlightDao().clearForBook(bookId)
        db.textNoteDao().clearForBook(bookId)
        db.freeTextBoxDao().clearForBook(bookId)
        db.penStrokeDao().clearForBook(bookId)
        PdfTextExtractor.clearCache(bookId)
        db.bookDao().deleteById(bookId)
    }
}
