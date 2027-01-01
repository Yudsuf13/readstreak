package dev.nitika.readstreak.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.nitika.readstreak.data.*

@Composable
fun RecapScreen(
    bookId: Long,
    onBack: () -> Unit,
    onContinue: (bookId: Long, initialPage: Int?) -> Unit
) {
    val context = LocalContext.current
    val db = remember { AppDatabase.get(context) }

    var book by remember { mutableStateOf<Book?>(null) }
    var chapters by remember { mutableStateOf<List<Chapter>>(emptyList()) }
    var recap by remember { mutableStateOf<Recap?>(null) }
    var chapterTitle by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var message by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(bookId) {
        book = db.bookDao().getById(bookId)
        chapters = db.chapterDao().getForBook(bookId)
        loading = true
        message = null
        when (val result = RecapGenerator.generate(context, db, bookId)) {
            is RecapGenerator.Result.Success -> {
                recap = result.recap
                chapterTitle = result.chapterTitle
            }
            is RecapGenerator.Result.NoReadContent -> {
                message = result.message
            }
            is RecapGenerator.Result.Error -> {
                message = result.message
            }
        }
        loading = false
    }

    val b = book
    val currentChapter = chapters.firstOrNull {
        b != null && b.currentPage in it.startPage..it.endPage
    }
    val nextChapter = chapters.firstOrNull {
        currentChapter != null && it.orderIndex == currentChapter.orderIndex + 1
    }
    val atChapterEnd = b != null && currentChapter != null &&
            b.currentPage >= currentChapter.endPage

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) {
                Text("←", style = MaterialTheme.typography.titleLarge)
            }
            Text(
                "Welcome back",
                style = MaterialTheme.typography.headlineMedium
            )
        }

        if (b != null) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = buildString {
                    append("Last time you were at ")
                    if (currentChapter != null) append("\"${currentChapter.title}\"")
                    else append("the beginning")
                    append(", page ${b.currentPage + 1}")
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.secondary
            )
        }

        Spacer(Modifier.height(20.dp))

        when {
            loading -> Column(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                CircularProgressIndicator()
                Spacer(Modifier.height(12.dp))
                Text(
                    "Summarizing what you've read…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            message != null -> Column(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = message!!,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }

            recap != null -> Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    "WHAT YOU'VE READ SO FAR",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.secondary
                )
                Spacer(Modifier.height(12.dp))
                val bullets = recap!!.content.split("\n").filter { it.isNotBlank() }
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    bullets.forEach { bullet ->
                        Text(
                            text = bullet,
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                }
            }

            else -> Box(Modifier.weight(1f))
        }

        if (b != null && recap != null && b.status != "finished") {
            Spacer(Modifier.height(16.dp))
            val label = if (atChapterEnd && nextChapter != null) {
                "CONTINUE TO ${nextChapter.title.uppercase()}"
            } else {
                "CONTINUE READING"
            }
            Button(
                onClick = {
                    val targetPage = if (atChapterEnd && nextChapter != null) {
                        nextChapter.startPage
                    } else null
                    onContinue(b.id, targetPage)
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(label, style = MaterialTheme.typography.labelLarge)
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = onBack,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("BACK", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}