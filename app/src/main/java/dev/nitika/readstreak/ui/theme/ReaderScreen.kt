package dev.nitika.readstreak.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import dev.nitika.readstreak.ReadStreakApp
import dev.nitika.readstreak.data.AppDatabase
import dev.nitika.readstreak.data.Book
import dev.nitika.readstreak.data.Chapter
import dev.nitika.readstreak.data.Highlight
import dev.nitika.readstreak.data.PdfTextExtractor
import dev.nitika.readstreak.data.ReadingRepository
import dev.nitika.readstreak.data.WordBox
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.roundToInt

private val HIGHLIGHT_COLORS = listOf("#FFF59D", "#A5D6A7", "#90CAF9", "#F48FB1", "#FFCC80")
private const val MIN_ZOOM = 1f
private const val MAX_ZOOM = 4f
private const val DOUBLE_TAP_ZOOM = 2f

/** Word indexes in reading order. anchor is where the drag started; focus follows the finger. */
private data class Selection(val anchor: Int, val focus: Int) {
    val first get() = minOf(anchor, focus)
    val last get() = maxOf(anchor, focus)
}

private enum class Start { TAP, DRAG, MULTI }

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

    // ---- Text selection & highlights ----
    val scope = rememberCoroutineScope()
    var words by remember(page) { mutableStateOf<List<WordBox>?>(null) }
    var selection by remember(page) { mutableStateOf<Selection?>(null) }
    var editing by remember(page) { mutableStateOf<Highlight?>(null) }
    var showSheet by remember { mutableStateOf(false) }

    LaunchedEffect(page, uri) {
        words = PdfTextExtractor.extractWords(context, uri, book.id, page)
    }

    val pageFlow = remember(book.id, page) { db.highlightDao().observeForPage(book.id, page) }
    val observed by pageFlow.collectAsState(initial = emptyList())
    val pageHighlights = observed.filter { it.page == page }

    fun goToPage(target: Int) {
        page = target.coerceIn(0, pageCount - 1)
    }

    BackHandler(enabled = selection != null || editing != null) {
        selection = null
        editing = null
    }

    if (showSheet) {
        HighlightsSheet(
            bookId = book.id,
            db = db,
            onDismiss = { showSheet = false },
            onOpen = { target ->
                showSheet = false
                goToPage(target)
            }
        )
    }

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
            TextButton(onClick = { showSheet = true }) {
                Text("Highlights", style = MaterialTheme.typography.labelMedium)
            }
        }

        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 8.dp)
        ) {
            val density = LocalDensity.current
            val maxW = with(density) { maxWidth.toPx() }
            val maxH = with(density) { maxHeight.toPx() }

            // Keyed on page so a stale bitmap never sits under the new page's highlights.
            var bitmap by remember(page, holder) { mutableStateOf<Bitmap?>(null) }
            LaunchedEffect(page, holder, maxW, maxH) {
                if (holder != null && maxW > 0 && maxH > 0) {
                    // Render at up to 2x the screen width so zoomed text stays readable.
                    val renderW = (maxW * 2f).toInt().coerceAtMost(2200)
                    bitmap = withContext(Dispatchers.IO) {
                        runCatching { holder.render(page, renderW, 3400) }.getOrNull()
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
                else -> PageView(
                    bitmap = bmp,
                    page = page,
                    viewW = maxW,
                    viewH = maxH,
                    words = words,
                    highlights = pageHighlights,
                    selection = selection,
                    onSelectionChange = {
                        editing = null
                        selection = it
                    },
                    onHighlightTap = { editing = it },
                    onClear = {
                        selection = null
                        editing = null
                    },
                    onSwipe = { goToPage(page + it) },
                    onNoText = {
                        val msg = if (words == null) "Still reading this page's text…"
                        else "No selectable text on this page"
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    }
                )
            }

            val selected = selection
            val edited = editing
            if (selected != null || edited != null) {
                // Move the bar to the top when the selection is low on the page.
                val lowOnPage = selected != null &&
                        words?.getOrNull(selected.last)?.let { it.y > 0.7f } == true
                HighlightActionBar(
                    modifier = Modifier
                        .align(if (lowOnPage) Alignment.TopCenter else Alignment.BottomCenter)
                        .padding(8.dp),
                    onColor = { hex ->
                        val list = words
                        if (edited != null) {
                            scope.launch { db.highlightDao().update(edited.copy(colorHex = hex)) }
                        } else if (selected != null && list != null) {
                            val picked = list.subList(selected.first, selected.last + 1)
                            val highlight = Highlight(
                                bookId = book.id,
                                page = page,
                                text = picked.joinToString(" ") { it.text },
                                rectsJson = rectsToJson(lineRects(picked)),
                                colorHex = hex
                            )
                            scope.launch { db.highlightDao().insert(highlight) }
                        }
                        selection = null
                        editing = null
                    },
                    onDelete = edited?.let { h ->
                        {
                            scope.launch { db.highlightDao().deleteById(h.id) }
                            editing = null
                        }
                    },
                    onCancel = {
                        selection = null
                        editing = null
                    }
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
                    onClick = { goToPage(page - 1) },
                    enabled = page > 0
                ) {
                    Text("PREV", style = MaterialTheme.typography.labelMedium)
                }
                Text(
                    text = "${page + 1} / $pageCount",
                    style = MaterialTheme.typography.labelMedium
                )
                TextButton(
                    onClick = { goToPage(page + 1) },
                    enabled = page < pageCount - 1
                ) {
                    Text("NEXT", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

/**
 * Draws the page and its overlays, and owns every touch gesture on it.
 * Screen position = offset + pagePosition * scale, where the page at 1x is exactly viewport width.
 */
@Composable
private fun PageView(
    bitmap: Bitmap,
    page: Int,
    viewW: Float,
    viewH: Float,
    words: List<WordBox>?,
    highlights: List<Highlight>,
    selection: Selection?,
    onSelectionChange: (Selection) -> Unit,
    onHighlightTap: (Highlight) -> Unit,
    onClear: () -> Unit,
    onSwipe: (Int) -> Unit,
    onNoText: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    val baseW = viewW
    val baseH = viewW * bitmap.height / bitmap.width

    var scale by remember(page) { mutableFloatStateOf(1f) }
    var offset by remember(page) { mutableStateOf(Offset.Zero) }

    // The gesture coroutine outlives recompositions, so it must read the latest values.
    val currentWords by rememberUpdatedState(words)
    val currentHighlights by rememberUpdatedState(highlights)
    val currentSelection by rememberUpdatedState(selection)
    val selectionChange by rememberUpdatedState(onSelectionChange)
    val highlightTap by rememberUpdatedState(onHighlightTap)
    val clear by rememberUpdatedState(onClear)
    val swipe by rememberUpdatedState(onSwipe)
    val noText by rememberUpdatedState(onNoText)

    // Keeps a small page centred and a large page covering the viewport.
    fun clamp(o: Offset, s: Float): Offset {
        fun axis(value: Float, content: Float, view: Float) =
            if (content <= view) (view - content) / 2f else value.coerceIn(view - content, 0f)
        return Offset(axis(o.x, baseW * s, viewW), axis(o.y, baseH * s, viewH))
    }

    fun zoomAround(focal: Offset, newScale: Float, pan: Offset = Offset.Zero) {
        val onPage = (focal - clamp(offset, scale)) / scale
        val s = newScale.coerceIn(MIN_ZOOM, MAX_ZOOM)
        offset = clamp(focal + pan - onPage * s, s)
        scale = s
    }

    /** Screen point to normalized (0..1) page point. */
    fun toPage(p: Offset): Offset {
        val q = (p - clamp(offset, scale)) / scale
        return Offset(q.x / baseW, q.y / baseH)
    }

    fun nearestWord(p: Offset): Int? {
        val list = currentWords ?: return null
        val n = toPage(p)
        return list.indices.minByOrNull { i ->
            val w = list[i]
            val dx = maxOf(w.x - n.x, 0f, n.x - (w.x + w.width)) * baseW
            val dy = maxOf(w.y - n.y, 0f, n.y - (w.y + w.height)) * baseH
            dx * dx + dy * dy
        }
    }

    fun handleTap(p: Offset) {
        val n = toPage(p)
        val sel = currentSelection
        if (sel != null) {
            val inside = lineRects(currentWords.orEmpty().subList(sel.first, sel.last + 1))
                .any { it.contains(n) }
            if (!inside) clear()
            return
        }
        val hit = currentHighlights.lastOrNull { h ->
            rectsFromJson(h.rectsJson).any { it.contains(n) }
        }
        if (hit != null) highlightTap(hit) else clear()
    }

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .pointerInput(page, viewW, viewH, baseH) {
                var lastTapTime = 0L
                var lastTapPosition = Offset.Zero
                val swipeDistance = 64.dp.toPx()

                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var position = down.position

                    // Decide what this gesture is. A null result means long-press.
                    val start = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                        var result: Start? = null
                        while (result == null) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (change != null) position = change.position
                            result = when {
                                event.changes.count { it.pressed } > 1 -> Start.MULTI
                                change == null || !change.pressed -> Start.TAP
                                (position - down.position).getDistance() >
                                        viewConfiguration.touchSlop -> Start.DRAG
                                else -> null
                            }
                        }
                        result
                    }

                    if (start == Start.TAP) {
                        val isDoubleTap =
                            down.uptimeMillis - lastTapTime <
                                    viewConfiguration.doubleTapTimeoutMillis &&
                                    (down.position - lastTapPosition).getDistance() < 48.dp.toPx()
                        if (isDoubleTap) {
                            lastTapTime = 0L
                            clear()
                            zoomAround(position, if (scale > 1.01f) 1f else DOUBLE_TAP_ZOOM)
                        } else {
                            lastTapTime = currentEvent.changes.first().uptimeMillis
                            lastTapPosition = position
                            handleTap(position)
                        }
                        return@awaitEachGesture
                    }
                    lastTapTime = 0L

                    // Long-press starts a selection. Dragging with one already active extends it.
                    var anchor: Int? = null
                    if (start == null) {
                        val index = nearestWord(position)
                        if (index != null) {
                            anchor = index
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            selectionChange(Selection(index, index))
                        } else {
                            noText()
                        }
                    } else if (start == Start.DRAG) {
                        currentSelection?.let { sel ->
                            val index = nearestWord(down.position) ?: return@let
                            // Keep the far end fixed and move the near one.
                            anchor = if (abs(index - sel.first) < abs(index - sel.last)) {
                                sel.last
                            } else {
                                sel.first
                            }
                        }
                    }

                    var transforming = start == Start.MULTI
                    // At 1x a mostly horizontal drag turns the page instead of panning.
                    val startDelta = position - down.position
                    val swiping = start == Start.DRAG && anchor == null &&
                            scale <= 1.01f && abs(startDelta.x) > abs(startDelta.y)
                    var last = position

                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) break
                        if (pressed.size > 1) transforming = true

                        if (transforming) {
                            val centroid = event.calculateCentroid(useCurrent = false)
                            if (centroid.isSpecified) {
                                zoomAround(
                                    centroid,
                                    scale * event.calculateZoom(),
                                    event.calculatePan()
                                )
                            }
                        } else {
                            val now = pressed.first().position
                            val from = anchor
                            if (from != null) {
                                nearestWord(now)?.let { selectionChange(Selection(from, it)) }
                            } else if (!swiping && currentSelection == null) {
                                offset = clamp(clamp(offset, scale) + (now - last), scale)
                            }
                            last = now
                        }
                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                    }

                    if (swiping && !transforming) {
                        val dx = last.x - down.position.x
                        if (abs(dx) > swipeDistance) swipe(if (dx < 0) 1 else -1)
                    }
                }
            }
    ) {
        val origin = clamp(offset, scale)
        // Page and overlays share one transform, so they stay aligned at any zoom.
        withTransform({
            translate(origin.x, origin.y)
            scale(scale, scale, pivot = Offset.Zero)
        }) {
            drawImage(image, dstSize = IntSize(baseW.roundToInt(), baseH.roundToInt()))

            fun box(r: Rect, color: Color) = drawRoundRect(
                color = color,
                topLeft = Offset(r.left * baseW, r.top * baseH),
                size = Size(r.width * baseW, r.height * baseH),
                cornerRadius = CornerRadius(3.dp.toPx() / scale)
            )

            highlights.forEach { h ->
                val color = hexColor(h.colorHex).copy(alpha = 0.45f)
                rectsFromJson(h.rectsJson).forEach { box(it, color) }
            }
            if (selection != null && words != null && selection.last < words.size) {
                lineRects(words.subList(selection.first, selection.last + 1))
                    .forEach { box(it, Color(0x553B82F6)) }
            }
        }
    }
}

@Composable
private fun HighlightActionBar(
    modifier: Modifier,
    onColor: (String) -> Unit,
    onDelete: (() -> Unit)?,
    onCancel: () -> Unit
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(28.dp),
        tonalElevation = 6.dp,
        shadowElevation = 6.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            HIGHLIGHT_COLORS.forEach { hex ->
                Box(
                    Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(hexColor(hex))
                        .clickable { onColor(hex) }
                )
            }
            if (onDelete != null) {
                TextButton(onClick = onDelete) { Text("Delete") }
            }
            TextButton(onClick = onCancel) { Text("Cancel") }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HighlightsSheet(
    bookId: Long,
    db: AppDatabase,
    onDismiss: () -> Unit,
    onOpen: (Int) -> Unit
) {
    val scope = rememberCoroutineScope()
    val flow = remember(bookId) { db.highlightDao().observeForBook(bookId) }
    val all by flow.collectAsState(initial = null)
    var filter by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        val list = all ?: return@ModalBottomSheet
        val colors = list.map { it.colorHex }.distinct()
        val active = filter?.takeIf { it in colors }
        val shown = if (active == null) list else list.filter { it.colorHex == active }

        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            Text("Highlights (${list.size})", style = MaterialTheme.typography.titleLarge)

            if (list.isEmpty()) {
                Text(
                    text = "No highlights yet. Long-press and drag on text to highlight.",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(vertical = 32.dp)
                )
                return@Column
            }

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = active == null,
                    onClick = { filter = null },
                    label = { Text("All") }
                )
                colors.forEach { hex ->
                    FilterChip(
                        selected = active == hex,
                        onClick = { filter = hex },
                        label = {
                            Box(
                                Modifier
                                    .size(16.dp)
                                    .clip(CircleShape)
                                    .background(hexColor(hex))
                            )
                        }
                    )
                }
            }

            LazyColumn(Modifier.weight(1f, fill = false)) {
                items(shown, key = { it.id }) { h ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpen(h.page) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier
                                .size(width = 6.dp, height = 40.dp)
                                .background(hexColor(h.colorHex))
                        )
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(h.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(
                                text = "p. ${h.page + 1}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                        TextButton(
                            onClick = { scope.launch { db.highlightDao().deleteById(h.id) } }
                        ) { Text("Delete") }
                    }
                }
            }
        }
    }
}

private fun hexColor(hex: String): Color =
    runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(Color.Yellow)

/** Merges the selected words into one normalized rect per line. */
private fun lineRects(words: List<WordBox>): List<Rect> =
    words.groupBy { it.line }.values.map { line ->
        Rect(
            left = line.minOf { it.x },
            top = line.minOf { it.y },
            right = line.maxOf { it.x + it.width },
            bottom = line.maxOf { it.y + it.height }
        )
    }

private fun rectsToJson(rects: List<Rect>): String {
    val array = JSONArray()
    rects.forEach {
        array.put(
            JSONObject()
                .put("x", it.left.toDouble())
                .put("y", it.top.toDouble())
                .put("w", it.width.toDouble())
                .put("h", it.height.toDouble())
        )
    }
    return array.toString()
}

private fun rectsFromJson(json: String): List<Rect> = runCatching {
    val array = JSONArray(json)
    List(array.length()) { i ->
        val o = array.getJSONObject(i)
        val x = o.getDouble("x").toFloat()
        val y = o.getDouble("y").toFloat()
        Rect(x, y, x + o.getDouble("w").toFloat(), y + o.getDouble("h").toFloat())
    }
}.getOrDefault(emptyList())
