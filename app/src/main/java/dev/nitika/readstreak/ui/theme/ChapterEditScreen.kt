package dev.nitika.readstreak.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.nitika.readstreak.data.AppDatabase
import dev.nitika.readstreak.data.Book
import dev.nitika.readstreak.data.Chapter
import dev.nitika.readstreak.data.ReadingRepository
import kotlinx.coroutines.launch

private data class ChapterDraftUi(
    val key: Long,
    val title: String,
    val startText: String
) {
    val startPage: Int? get() = startText.toIntOrNull()
}

@Composable
fun ChapterEditScreen(
    bookId: Long,
    onBack: () -> Unit,
    onDone: () -> Unit
) {
    val context = LocalContext.current
    val db = remember { AppDatabase.get(context) }
    val scope = rememberCoroutineScope()

    var book by remember { mutableStateOf<Book?>(null) }
    val drafts = remember { mutableStateListOf<ChapterDraftUi>() }
    var loaded by remember { mutableStateOf(false) }

    LaunchedEffect(bookId) {
        val b = db.bookDao().getById(bookId)
        book = b
        val chapters = db.chapterDao().getForBook(bookId)
        drafts.clear()
        chapters.forEach { c ->
            drafts.add(
                ChapterDraftUi(
                    key = c.id,
                    title = c.title,
                    startText = c.startPage.toString()
                )
            )
        }
        loaded = true
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) {
                Text("←", style = MaterialTheme.typography.titleLarge)
            }
            Column(Modifier.weight(1f)) {
                Text("Chapters", style = MaterialTheme.typography.headlineMedium)
                book?.let {
                    Text(
                        text = it.title,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Button(
                enabled = loaded && book != null,
                onClick = {
                    val b = book ?: return@Button
                    scope.launch {
                        val cleaned = drafts.mapNotNull { d ->
                            val start = d.startPage ?: return@mapNotNull null
                            val title = d.title.trim().ifEmpty { "Chapter" }
                            if (start in 0 until b.pageCount) title to start else null
                        }
                            .sortedBy { it.second }
                            .distinctBy { it.second }
                            .toMutableList()

                        if (cleaned.isEmpty()) cleaned.add("Chapter 1" to 0)
                        if (cleaned.first().second > 0) cleaned.add(0, "Front matter" to 0)

                        val newChapters = mutableListOf<Chapter>()
                        cleaned.forEachIndexed { i, (title, start) ->
                            val end = if (i < cleaned.size - 1) cleaned[i + 1].second - 1 else b.pageCount - 1
                            if (end >= start) {
                                newChapters.add(
                                    Chapter(
                                        bookId = bookId,
                                        orderIndex = i,
                                        title = title,
                                        startPage = start,
                                        endPage = end
                                    )
                                )
                            }
                        }

                        db.chapterDao().clearForBook(bookId)
                        db.chapterDao().insertAll(newChapters)
                        ReadingRepository.updateProgress(db, bookId, b.currentPage)
                        onDone()
                    }
                }
            ) {
                Text("SAVE", style = MaterialTheme.typography.labelMedium)
            }
        }

        Spacer(Modifier.height(12.dp))
        Text(
            text = "Detected chapters. Adjust titles or starting pages, remove wrong ones, then SAVE.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(8.dp))

        when {
            !loaded -> Text("Loading…")
            drafts.isEmpty() -> Text("No chapters. SAVE to reset to a single chapter.")
            else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(drafts, key = { _, d -> d.key }) { index, draft ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = draft.title,
                            onValueChange = { drafts[index] = draft.copy(title = it) },
                            label = { Text("Title", style = MaterialTheme.typography.labelSmall) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        OutlinedTextField(
                            value = draft.startText,
                            onValueChange = { v ->
                                val digits = v.filter { it.isDigit() }.take(5)
                                drafts[index] = draft.copy(startText = digits)
                            },
                            label = { Text("Start", style = MaterialTheme.typography.labelSmall) },
                            singleLine = true,
                            modifier = Modifier.width(84.dp)
                        )
                        TextButton(onClick = { drafts.removeAt(index) }) {
                            Text("×", style = MaterialTheme.typography.titleLarge)
                        }
                    }
                }
            }
        }
    }
}