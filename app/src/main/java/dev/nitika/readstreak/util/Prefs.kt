package dev.nitika.readstreak.util

import android.content.Context

object Prefs {
    private const val FILE = "readstreak_prefs"
    private const val KEY_GOAL_MINUTES = "goal_minutes"
    private const val KEY_REMINDER_ENABLED = "reminder_enabled"
    private const val KEY_REMINDER_HOUR = "reminder_hour"
    private const val KEY_REMINDER_MINUTE = "reminder_minute"
    private const val KEY_QUIET_START = "quiet_start"
    private const val KEY_QUIET_END = "quiet_end"

    private fun sp(context: Context) =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun getGoalMinutes(context: Context): Int = sp(context).getInt(KEY_GOAL_MINUTES, 10)
    fun setGoalMinutes(context: Context, v: Int) =
        sp(context).edit().putInt(KEY_GOAL_MINUTES, v.coerceIn(1, 120)).apply()

    fun isReminderEnabled(context: Context): Boolean =
        sp(context).getBoolean(KEY_REMINDER_ENABLED, true)
    fun setReminderEnabled(context: Context, v: Boolean) =
        sp(context).edit().putBoolean(KEY_REMINDER_ENABLED, v).apply()

    fun getReminderHour(context: Context): Int = sp(context).getInt(KEY_REMINDER_HOUR, 20)
    fun setReminderHour(context: Context, v: Int) =
        sp(context).edit().putInt(KEY_REMINDER_HOUR, v.coerceIn(0, 23)).apply()

    fun getReminderMinute(context: Context): Int = sp(context).getInt(KEY_REMINDER_MINUTE, 0)
    fun setReminderMinute(context: Context, v: Int) =
        sp(context).edit().putInt(KEY_REMINDER_MINUTE, v.coerceIn(0, 59)).apply()

    fun getQuietStart(context: Context): Int = sp(context).getInt(KEY_QUIET_START, 22)
    fun setQuietStart(context: Context, v: Int) =
        sp(context).edit().putInt(KEY_QUIET_START, v.coerceIn(0, 23)).apply()

    fun getQuietEnd(context: Context): Int = sp(context).getInt(KEY_QUIET_END, 8)
    fun setQuietEnd(context: Context, v: Int) =
        sp(context).edit().putInt(KEY_QUIET_END, v.coerceIn(0, 23)).apply()
}