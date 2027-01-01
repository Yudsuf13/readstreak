package dev.nitika.readstreak.data

import java.time.LocalDate

data class Stats(
    val totalBooks: Int,
    val booksFinished: Int,
    val totalMinutes: Int,
    val currentStreak: Int,
    val longestStreak: Int,
    val freezesRemaining: Int,
    val weekly: List<DailyProgress>,
    val daysActive: Int,
    val finishedBooks: List<Book>
)

object StatsRepository {

    suspend fun getStats(db: AppDatabase): Stats {
        val today = LocalDate.now()
        val weekStart = today.minusDays(6).toString()

        val books = db.bookDao().getAll()
        val streak = db.streakDao().get() ?: StreakState()

        val byDate = db.dailyProgressDao().getSince(weekStart).associateBy { it.date }
        val series = (0..6).map { offset ->
            val date = today.minusDays((6 - offset).toLong()).toString()
            byDate[date] ?: DailyProgress(date = date)
        }

        return Stats(
            totalBooks = books.size,
            booksFinished = books.count { it.status == "finished" },
            totalMinutes = db.dailyProgressDao().getTotalMinutes() ?: 0,
            currentStreak = streak.current,
            longestStreak = streak.longest,
            freezesRemaining = streak.freezesRemaining,
            weekly = series,
            daysActive = db.dailyProgressDao().countActiveDays() ?: 0,
            finishedBooks = db.bookDao().getFinishedRecent()
        )
    }
}