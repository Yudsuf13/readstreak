package dev.nitika.readstreak.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import dev.nitika.readstreak.MainActivity

object NotificationHelper {
    const val CHANNEL_ID = "readstreak_reminder"
    private const val NOTIFICATION_ID = 1001

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Daily reading reminder",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "A gentle nudge to read your focus book"
            }
            context.getSystemService(NotificationManager::class.java)
                ?.createNotificationChannel(channel)
        }
    }

    fun showReminder(context: Context, bookTitle: String?, minutesLeft: Int) {
        ensureChannel(context)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            context, 0, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val title = if (bookTitle != null) "Time to read" else "ReadStreak"
        val body = if (bookTitle != null) {
            if (minutesLeft > 0) "$minutesLeft min left on \"$bookTitle\" — keep your streak alive."
            else "Pick up \"$bookTitle\" for 10 minutes."
        } else {
            "Open ReadStreak and continue your book."
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()

        try {
            context.getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // Permission not granted - silently skip
        }
    }
}