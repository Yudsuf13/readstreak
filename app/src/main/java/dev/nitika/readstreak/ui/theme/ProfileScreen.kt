package dev.nitika.readstreak.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.nitika.readstreak.data.AppDatabase
import dev.nitika.readstreak.data.DailyProgress
import dev.nitika.readstreak.data.Stats
import dev.nitika.readstreak.data.StatsRepository
import dev.nitika.readstreak.util.Prefs
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun ProfileScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val db = remember { AppDatabase.get(context) }
    val goal = remember { Prefs.getGoalMinutes(context) }
    var stats by remember { mutableStateOf<Stats?>(null) }

    LaunchedEffect(Unit) {
        stats = StatsRepository.getStats(db)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(16.dp)
            .verticalScroll(rememberScrollState())
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) {
                Text("←", style = MaterialTheme.typography.titleLarge)
            }
            Text("Profile", style = MaterialTheme.typography.headlineMedium)
        }

        val s = stats
        if (s == null) {
            Box(
                Modifier.fillMaxWidth().padding(48.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
            return@Column
        }

        Spacer(Modifier.height(16.dp))

        // Streak hero
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = s.currentStreak.toString(),
                style = MaterialTheme.typography.displayLarge,
                color = MaterialTheme.colorScheme.tertiary
            )
            Text(
                text = "DAY STREAK",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.secondary
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Longest · ${s.longestStreak}   ·   Freezes · ${s.freezesRemaining}/1",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.secondary
            )
        }

        Spacer(Modifier.height(28.dp))

        // Weekly chart
        Text(
            "THIS WEEK",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.secondary
        )
        Spacer(Modifier.height(12.dp))
        WeeklyChart(days = s.weekly, goal = goal)
        Spacer(Modifier.height(28.dp))

        // Stats grid
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            StatCard("BOOKS\nFINISHED", s.booksFinished.toString(), Modifier.weight(1f))
            StatCard("MINUTES\nREAD", s.totalMinutes.toString(), Modifier.weight(1f))
        }
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            StatCard("BOOKS IN\nLIBRARY", s.totalBooks.toString(), Modifier.weight(1f))
            StatCard("DAYS\nACTIVE", s.daysActive.toString(), Modifier.weight(1f))
        }

        if (s.finishedBooks.isNotEmpty()) {
            Spacer(Modifier.height(28.dp))
            Text(
                "FINISHED",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.secondary
            )
            Spacer(Modifier.height(10.dp))
            s.finishedBooks.forEach { book ->
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "✓",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.padding(end = 10.dp)
                        )
                        Text(
                            text = book.title,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 2
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(32.dp))
        Text(
            "ReadStreak · local-first · open source",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.secondary
        )
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.secondary
            )
        }
    }
}

@Composable
private fun WeeklyChart(
    days: List<DailyProgress>,
    goal: Int,
    modifier: Modifier = Modifier
) {
    val maxMinutes = maxOf(days.maxOfOrNull { it.minutesRead } ?: 0, goal, 10)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(150.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        days.forEach { day ->
            val date = runCatching { LocalDate.parse(day.date) }.getOrNull()
            val dayLabel = date?.dayOfWeek?.getDisplayName(TextStyle.NARROW, Locale.ENGLISH) ?: "?"
            val fraction = day.minutesRead.toFloat() / maxMinutes.toFloat()
            val isToday = day.date == LocalDate.now().toString()

            Column(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(fraction.coerceAtLeast(0.02f))
                            .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                            .background(
                                when {
                                    day.goalMet -> MaterialTheme.colorScheme.tertiary
                                    day.minutesRead > 0 -> MaterialTheme.colorScheme.primary
                                    else -> MaterialTheme.colorScheme.surfaceVariant
                                }
                            )
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = dayLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isToday) MaterialTheme.colorScheme.tertiary
                    else MaterialTheme.colorScheme.secondary
                )
            }
        }
    }
}