package dev.nitika.readstreak.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import dev.nitika.readstreak.ReadStreakApp
import dev.nitika.readstreak.data.AppDatabase
import dev.nitika.readstreak.data.Book
import dev.nitika.readstreak.data.Chapter
import dev.nitika.readstreak.data.ReadingRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private class PdfHolder(context: Context, uri: Uri) {
    private val pfd: ParcelFileDescriptor =
        context.contentResolver.openFileDescriptor(uri, "r")
            ?: throw IllegalStateException("Cannot open PDF")

    private val renderer = PdfRenderer(pfd)

    @Synchronized
    fun render(index: Int, maxW: Int, maxH: Int): Bitmap {
        val page = renderer.openPage(index)
        try {
            val pw = page.width.toFloat().coerceAtLeast(1f)
            val ph = page.height.toFloat().coerceAtLeast(1f)
            var w = maxW.coerceAtLeast(1)
            var h = (w * ph / pw).toInt().coerceAtLeast(1)
            if (h > maxH) {
                h = maxH.coerceAtLeast(1)
                w = (h * pw / ph).toInt().coerceAtLeast(1)
            }
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            bmp.eraseColor(android.graphics.Color.WHITE)
            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            return bmp
        } finally {
            page.close()
        }
    }

    @Synchronized
    fun close() {
        runCatching { renderer.close() }
        runCatching { pfd.close() }
    }
}

@Composable
fun ReaderScreen(
    bookId: Long,
    initialPage: Int? = null,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val db = remember { AppDatabase.get(context) }

    var book by remember { mutableStateOf<Book?>(null) }
    var chapters by remember { mutableStateOf<List<Chapter>>(emptyList()) }

    LaunchedEffect(bookId) {
        book = db.bookDao().getById(bookId)
        chapters = db.chapterDao().getForBook(bookId)
    }

    val b = book
    if (b == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Loading…")
        }
        return
    }

    ReaderContent(
        book = b,
        chapters = chapters,
        db = db,
        initialPage = initialPage,
        onBack = onBack
    )
}
@Composable
private fun ReaderContent(
    book: Book,
    chapters: List<Chapter>,
    db: AppDatabase,
    initialPage: Int? = null,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val uri = remember(book.uri) { Uri.parse(book.uri) }
    val pageCount = book.pageCount.coerceAtLeast(1)

    var page by remember {
        mutableIntStateOf((initialPage ?: book.currentPage).coerceIn(0, pageCount - 1))
    }

    // ---- Session timer ----
    var sessionStart by remember(book.id) { mutableLongStateOf(System.currentTimeMillis()) }
    var active by remember(book.id) { mutableStateOf(true) }
    var sessionSeconds by remember(book.id) { mutableIntStateOf(0) }

    LaunchedEffect(active) {
        while (active) {
            sessionSeconds = ((System.currentTimeMillis() - sessionStart) / 1000L).toInt()
            delay(1000)
        }
    }

    DisposableEffect(book.id) {
        fun flush() {
            if (!active) return
            active = false
            val minutes = ((System.currentTimeMillis() - sessionStart) / 60_000L).toInt()
            if (minutes > 0) {
                val app = context.applicationContext
                if (app is ReadStreakApp) {
                    app.applicationScope.launch {
                        ReadingRepository.recordSession(app, db, book.id, minutes)
                    }
                }
            }
        }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    sessionStart = System.currentTimeMillis()
                    active = true
                }
                Lifecycle.Event.ON_STOP -> flush()
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            flush()
        }
    }
    // ---- end timer ----

    val holder = remember(uri) { runCatching { PdfHolder(context, uri) }.getOrNull() }
    DisposableEffect(holder) {
        onDispose { holder?.close() }
    }

    LaunchedEffect(page) {
        ReadingRepository.updateProgress(db, book.id, page)
    }

    val chapter = chapters.firstOrNull { page in it.startPage..it.endPage }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onBack) {
                Text("←", style = MaterialTheme.typography.titleLarge)
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = (chapter?.title ?: "—") + " · page ${page + 1} / $pageCount",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            // Live session timer
            val mm = sessionSeconds / 60
            val ss = (sessionSeconds % 60).toString().padStart(2, '0')
            Text(
                text = "$mm:$ss",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.padding(end = 8.dp)
            )
        }

        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 8.dp)
        ) {
            val density = LocalDensity.current
            val maxW = with(density) { maxWidth.toPx().toInt() }
            val maxH = with(density) { maxHeight.toPx().toInt() }

            var bitmap by remember { mutableStateOf<Bitmap?>(null) }
            LaunchedEffect(page, holder, maxW, maxH) {
                bitmap = null
                if (holder != null && maxW > 0 && maxH > 0) {
                    bitmap = withContext(Dispatchers.IO) {
                        runCatching { holder.render(page, maxW, maxH) }.getOrNull()
                    }
                }
            }

            val bmp = bitmap
            when {
                holder == null -> Text(
                    text = "Could not open PDF",
                    modifier = Modifier.align(Alignment.Center),
                    color = MaterialTheme.colorScheme.error
                )
                bmp == null -> CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center)
                )
                else -> Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Page ${page + 1}",
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(page, maxW) {
                            detectTapGestures { offset ->
                                when {
                                    offset.x < maxW * 0.3f && page > 0 -> page--
                                    offset.x > maxW * 0.7f && page < pageCount - 1 -> page++
                                }
                            }
                        },
                    contentScale = ContentScale.Fit
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            LinearProgressIndicator(
                progress = { (page + 1).toFloat() / pageCount.toFloat() },
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = { if (page > 0) page-- },
                    enabled = page > 0
                ) {
                    Text("PREV", style = MaterialTheme.typography.labelMedium)
                }
                Text(
                    text = "${page + 1} / $pageCount",
                    style = MaterialTheme.typography.labelMedium
                )
                TextButton(
                    onClick = { if (page < pageCount - 1) page++ },
                    enabled = page < pageCount - 1
                ) {
                    Text("NEXT", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}