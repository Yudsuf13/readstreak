package dev.nitika.readstreak.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.nitika.readstreak.data.AppDatabase
import dev.nitika.readstreak.data.Book
import dev.nitika.readstreak.data.PdfImporter
import dev.nitika.readstreak.data.ReadingRepository
import kotlinx.coroutines.launch

@Composable
fun LibraryScreen(
    onBack: () -> Unit,
    onOpenBook: (Long) -> Unit,
    onEditChapters: (Long) -> Unit,
    onImported: (Long) -> Unit,
    onRecap: (Long) -> Unit
) {
    val context = LocalContext.current
    val db = remember { AppDatabase.get(context) }
    val books by db.bookDao().observeAll().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()

    var importing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var bookToDelete by remember { mutableStateOf<Book?>(null) }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            importing = true
            error = null
            scope.launch {
                try {
                    val bookId = PdfImporter.import(context, uri, db)
                    importing = false
                    onImported(bookId)
                } catch (t: Throwable) {
                    importing = false
                    error = t.message ?: "Import failed"
                }
            }
        }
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
            Text(
                text = "Library",
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = { picker.launch(arrayOf("application/pdf")) },
                enabled = !importing
            ) {
                Text(
                    text = if (importing) "PARSING…" else "IMPORT PDF",
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }

        error?.let {
            Spacer(Modifier.height(8.dp))
            Text(
                text = it,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium
            )
        }

        Spacer(Modifier.height(12.dp))

        if (books.isEmpty()) {
            Text(
                text = "No books yet. Tap IMPORT PDF to add one.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(books, key = { it.id }) { book ->
                    BookRow(
                        book = book,
                        onOpen = { onOpenBook(book.id) },
                        onEdit = { onEditChapters(book.id) },
                        onFocus = {
                            scope.launch {
                                db.bookDao().clearFocus()
                                db.bookDao().update(book.copy(isFocus = true))
                            }
                        },
                        onRecap = { onRecap(book.id) },
                        onLongClick = { bookToDelete = book }
                    )
                }
            }
        }

        bookToDelete?.let { b ->
            AlertDialog(
                onDismissRequest = { bookToDelete = null },
                title = { Text("Delete book?") },
                text = {
                    Text("\"${b.title}\" will be removed from your library. Your reading minutes and streak are kept.")
                },
                confirmButton = {
                    TextButton(onClick = {
                        scope.launch {
                            ReadingRepository.deleteBook(db, b.id)
                            bookToDelete = null
                        }
                    }) {
                        Text("DELETE", color = MaterialTheme.colorScheme.error)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { bookToDelete = null }) {
                        Text("CANCEL")
                    }
                }
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BookRow(
    book: Book,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onFocus: () -> Unit,
    onRecap: () -> Unit,
    onLongClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onOpen,
                onLongClick = onLongClick
            )
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = book.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    val pct = if (book.pageCount > 0) ((book.currentPage + 1) * 100 / book.pageCount) else 0
                    Text(
                        text = "p. ${book.currentPage + 1} / ${book.pageCount} · $pct%",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
                TextButton(onClick = onFocus) {
                    Text(
                        text = if (book.isFocus) "★" else "☆",
                        style = MaterialTheme.typography.titleLarge,
                        color = if (book.isFocus) MaterialTheme.colorScheme.tertiary
                        else MaterialTheme.colorScheme.secondary
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                if (book.currentPage > 0) {
                    TextButton(onClick = onRecap) {
                        Text("RECAP", style = MaterialTheme.typography.labelSmall)
                    }
                }
                TextButton(onClick = onEdit) {
                    Text("CHAPTERS", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}