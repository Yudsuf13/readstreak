package dev.nitika.readstreak.ui

import android.app.TimePickerDialog
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.nitika.readstreak.notifications.ReminderScheduler
import dev.nitika.readstreak.util.Prefs

@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current

    var goal by remember { mutableIntStateOf(Prefs.getGoalMinutes(context)) }
    var reminderEnabled by remember { mutableStateOf(Prefs.isReminderEnabled(context)) }
    var reminderHour by remember { mutableIntStateOf(Prefs.getReminderHour(context)) }
    var reminderMinute by remember { mutableIntStateOf(Prefs.getReminderMinute(context)) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) {
                Text("←", style = MaterialTheme.typography.titleLarge)
            }
            Text("Settings", style = MaterialTheme.typography.headlineMedium)
        }

        Spacer(Modifier.height(24.dp))

        Text("DAILY GOAL", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(5, 10, 15, 20, 30).forEach { option ->
                val selected = goal == option
                val onClick = {
                    goal = option
                    Prefs.setGoalMinutes(context, option)
                }
                if (selected) {
                    Button(onClick = onClick) {
                        Text("${option}m", style = MaterialTheme.typography.labelMedium)
                    }
                } else {
                    OutlinedButton(onClick = onClick) {
                        Text("${option}m", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            "Start small. 10 minutes is a habit, not a workout.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(Modifier.height(24.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("DAILY REMINDER", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
                Spacer(Modifier.height(2.dp))
                Text(
                    "One gentle nudge per day.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = reminderEnabled,
                onCheckedChange = {
                    reminderEnabled = it
                    Prefs.setReminderEnabled(context, it)
                    ReminderScheduler.schedule(context)
                }
            )
        }

        Spacer(Modifier.height(12.dp))

        val label = "%02d:%02d".format(reminderHour, reminderMinute)
        OutlinedButton(
            enabled = reminderEnabled,
            onClick = {
                TimePickerDialog(
                    context,
                    { _, h, m ->
                        reminderHour = h
                        reminderMinute = m
                        Prefs.setReminderHour(context, h)
                        Prefs.setReminderMinute(context, m)
                        ReminderScheduler.schedule(context)
                    },
                    reminderHour,
                    reminderMinute,
                    true
                ).show()
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("REMINDER TIME · $label", style = MaterialTheme.typography.labelMedium)
        }

        Spacer(Modifier.height(8.dp))

        Text(
            "Quiet hours: 22:00 – 08:00. No reminders in this window.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(Modifier.weight(1f))

        Text(
            "ReadStreak · local-first · open source",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.secondary
        )
    }
}