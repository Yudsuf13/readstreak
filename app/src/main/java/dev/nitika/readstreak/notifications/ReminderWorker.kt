package dev.nitika.readstreak.notifications

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dev.nitika.readstreak.data.AppDatabase
import dev.nitika.readstreak.util.DateUtil
import dev.nitika.readstreak.util.Prefs
import java.util.Calendar

class ReminderWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val ctx = applicationContext

        // Quiet hours check
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val quietStart = Prefs.getQuietStart(ctx)
        val quietEnd = Prefs.getQuietEnd(ctx)
        val inQuiet = if (quietStart <= quietEnd) {
            hour in quietStart until quietEnd
        } else {
            hour >= quietStart || hour < quietEnd
        }
        if (inQuiet) return Result.success()

        // If goal already met today, skip
        val db = AppDatabase.get(ctx)
        val today = DateUtil.todayString()
        val daily = db.dailyProgressDao().get(today)
        if (daily?.goalMet == true) return Result.success()

        val focus = db.bookDao().getFocus()
        val goal = Prefs.getGoalMinutes(ctx)
        val minutesLeft = ((daily?.minutesRead ?: 0).let { goal - it }).coerceAtLeast(0)

        NotificationHelper.showReminder(ctx, focus?.title, minutesLeft)
        return Result.success()
    }
}