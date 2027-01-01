package dev.nitika.readstreak.data

import dev.nitika.readstreak.util.DateUtil
import java.time.LocalDate

object StreakRepository {

    // Call on app start and before updating streak to handle missed days / freezes.
    suspend fun reconcile(db: AppDatabase) {
        val streak = db.streakDao().get() ?: run {
            db.streakDao().upsert(StreakState())
            return
        }
        val lastActive = streak.lastActiveDate ?: return
        if (streak.current == 0) return

        val today = LocalDate.now()
        val yesterday = today.minusDays(1)
        val dayBefore = today.minusDays(2)
        val last = runCatching { LocalDate.parse(lastActive) }.getOrNull() ?: return

        if (last == today) return           // already active today
        if (last == yesterday) return       // active yesterday, safe

        if (last == dayBefore && streak.freezesRemaining > 0) {
            // Missed exactly one day - consume freeze, keep streak alive
            db.streakDao().upsert(
                streak.copy(
                    lastActiveDate = yesterday.toString(),
                    freezesRemaining = streak.freezesRemaining - 1
                )
            )
            return
        }

        // Missed 2+ days, or no freeze available - reset
        db.streakDao().upsert(streak.copy(current = 0, lastActiveDate = null))
    }

    // Call when today's goal is (newly) met.
    suspend fun onGoalMet(db: AppDatabase) {
        reconcile(db) // first, handle any missed days

        val streak = db.streakDao().get() ?: StreakState()
        val today = DateUtil.todayString()
        val yesterday = DateUtil.yesterdayString()

        if (streak.lastActiveDate == today) return // already counted

        val newCurrent = when (streak.lastActiveDate) {
            yesterday -> streak.current + 1
            else -> 1
        }
        val newLongest = maxOf(streak.longest, newCurrent)

        db.streakDao().upsert(
            streak.copy(
                current = newCurrent,
                longest = newLongest,
                lastActiveDate = today
            )
        )
    }
}