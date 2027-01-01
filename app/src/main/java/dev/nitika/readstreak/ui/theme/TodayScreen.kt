package dev.nitika.readstreak.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.nitika.readstreak.data.AppDatabase
import dev.nitika.readstreak.data.StreakRepository
import dev.nitika.readstreak.util.DateUtil
import dev.nitika.readstreak.util.Prefs

@Composable
fun TodayScreen(
    onOpenLibrary: () -> Unit,
    onOpenSettings: () -> Unit,
    onContinue: (Long) -> Unit,
    onRecap: (Long) -> Unit,
    onOpenProfile: () -> Unit
) {
    val context = LocalContext.current
    val db = remember { AppDatabase.get(context) }
    val focus by db.bookDao().observeFocus().collectAsState(initial = null)
    val today = remember { DateUtil.todayString() }
    val daily by db.dailyProgressDao().observeForDate(today).collectAsState(initial = null)
    val streak by db.streakDao().observe().collectAsState(initial = null)

    val goalMinutes = remember { Prefs.getGoalMinutes(context) }
    val minutesToday = daily?.minutesRead ?: 0
    val goalMet = daily?.goalMet == true

    // Reconcile streak on first entry to handle missed days / freezes
    LaunchedEffect(Unit) {
        StreakRepository.reconcile(db)
    }

    val daysAway = remember(focus?.lastReadAt) {
        val last = focus?.lastReadAt ?: return@remember 0
        ((System.currentTimeMillis() - last) / 86_400_000L).toInt()
    }
    val showWelcome = focus != null &&
            focus!!.status != "finished" &&
            daysAway >= 2 &&
            focus!!.currentPage > 0

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(24.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "READSTREAK",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.secondary
                )
                Row {
                    TextButton(onClick = onOpenProfile) {
                        Text("PROFILE", style = MaterialTheme.typography.labelSmall)
                    }
                    TextButton(onClick = onOpenSettings) {
                        Text("SETTINGS", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }

            Spacer(Modifier.height(24.dp))

            ReadingRing(
                minutes = minutesToday,
                goal = goalMinutes,
                modifier = Modifier.size(220.dp)
            )

            Spacer(Modifier.height(16.dp))

            val streakNum = streak?.current ?: 0
            Text(
                text = when {
                    streakNum == 0 -> "START A STREAK"
                    streakNum == 1 -> "STREAK · 1 DAY"
                    else -> "STREAK · $streakNum DAYS"
                },
                style = MaterialTheme.typography.labelLarge,
                color = if (goalMet) MaterialTheme.colorScheme.tertiary
                else MaterialTheme.colorScheme.secondary
            )

            val f = focus
            if (f != null) {
                Spacer(Modifier.height(24.dp))
                Text(
                    text = f.title,
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                val pct = if (f.pageCount > 0) ((f.currentPage + 1) * 100 / f.pageCount) else 0
                Text(
                    text = "Page ${f.currentPage + 1} of ${f.pageCount} · $pct%",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary
                )
            } else {
                Spacer(Modifier.height(24.dp))
                Text(
                    text = "No focus book yet",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val f = focus
            if (f != null && showWelcome) {
                Surface(
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                        .clickable { onRecap(f.id) }
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text(
                            text = "WELCOME BACK",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.secondary
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "You've been away $daysAway days. Tap for a quick recap.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
            if (f != null) {
                Button(
                    onClick = { onContinue(f.id) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("CONTINUE READING", style = MaterialTheme.typography.labelLarge)
                }
                Spacer(Modifier.height(12.dp))
            }
            OutlinedButton(
                onClick = onOpenLibrary,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("LIBRARY", style = MaterialTheme.typography.labelLarge)
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun ReadingRing(
    minutes: Int,
    goal: Int,
    modifier: Modifier = Modifier
) {
    val fraction = (minutes.toFloat() / goal.toFloat()).coerceIn(0f, 1f)
    val done = minutes >= goal
    val bg = MaterialTheme.colorScheme.surfaceVariant
    val fg = if (done) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val strokeWidth = 12.dp.toPx()
            val radius = (size.minDimension - strokeWidth) / 2f
            val center = Offset(size.width / 2f, size.height / 2f)

            drawCircle(
                color = bg,
                radius = radius,
                center = center,
                style = Stroke(width = strokeWidth)
            )
            if (fraction > 0f) {
                drawArc(
                    color = fg,
                    startAngle = -90f,
                    sweepAngle = 360f * fraction,
                    useCenter = false,
                    topLeft = Offset(center.x - radius, center.y - radius),
                    size = Size(radius * 2f, radius * 2f),
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = minutes.toString(),
                style = MaterialTheme.typography.displayMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = "of $goal min",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.secondary
            )
        }
    }
}