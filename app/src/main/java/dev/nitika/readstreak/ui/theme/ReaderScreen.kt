@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package dev.nitika.readstreak.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import dev.nitika.readstreak.ReadStreakApp
import dev.nitika.readstreak.data.AppDatabase
import dev.nitika.readstreak.data.Book
import dev.nitika.readstreak.data.Chapter
import dev.nitika.readstreak.data.DictionaryRepository
import dev.nitika.readstreak.data.FreeTextBox
import dev.nitika.readstreak.data.Highlight
import dev.nitika.readstreak.data.PdfTextExtractor
import dev.nitika.readstreak.data.PenStroke
import dev.nitika.readstreak.data.ReadingRepository
import dev.nitika.readstreak.data.TextNote
import dev.nitika.readstreak.data.WordBox
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

private val HIGHLIGHT_COLORS = listOf("#FFF59D", "#A5D6A7", "#90CAF9", "#F48FB1", "#FFCC80")
private val PEN_COLORS = listOf("#212121", "#E53935", "#1E88E5", "#43A047")
private val TEXT_COLORS = listOf("#212121", "#C62828", "#1565C0", "#2E7D32", "#6A1B9A")
private val TEXT_SIZES = listOf(14f, 18f, 24f, 32f, 42f)
private val NOTE_UNDERLINE = Color(0xFF3949AB)
private const val MIN_ZOOM = 1f
private const val MAX_ZOOM = 4f
private const val DOUBLE_TAP_ZOOM = 2f
private const val PEN_THIN_DP = 2.4f
private const val PEN_THICK_DP = 6.5f

/** Word indexes in reading order. anchor is where the drag started; focus follows the finger. */
private data class Selection(val anchor: Int, val focus: Int) {
    val first get() = minOf(anchor, focus)
    val last get() = maxOf(anchor, focus)
}

private enum class Start { TAP, DRAG, MULTI }

private data class NoteDraft(
    val existingId: Long?,
    val page: Int,
    val createdAt: Long,
    val selectedText: String,
    val rectsJson: String,
    val body: String
)

private data class DictUi(
    val word: String,
    val loading: Boolean,
    val unavailable: Boolean,
    val entry: dev.nitika.readstreak.data.DictionaryEntry?
)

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
    val keyboard = LocalSoftwareKeyboardController.current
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

    // ---- Text selection & annotations ----
    val scope = rememberCoroutineScope()
    var words by remember(page) { mutableStateOf<List<WordBox>?>(null) }
    var selection by remember(page) { mutableStateOf<Selection?>(null) }
    var editing by remember(page) { mutableStateOf<Highlight?>(null) }
    var showSheet by remember { mutableStateOf(false) }
    var penMode by remember { mutableStateOf(false) }
    var penColor by remember { mutableStateOf(PEN_COLORS.first()) }
    var penWidthDp by remember { mutableFloatStateOf(PEN_THIN_DP) }
    var showClearInk by remember { mutableStateOf(false) }
    var selectedBoxId by remember { mutableStateOf<Long?>(null) }
    var textEditingId by remember { mutableStateOf<Long?>(null) }
    var boxEdits by remember { mutableStateOf<Map<Long, FreeTextBox>>(emptyMap()) }
    var noteDraft by remember { mutableStateOf<NoteDraft?>(null) }
    var dictUi by remember { mutableStateOf<DictUi?>(null) }
    var addToken by remember { mutableIntStateOf(0) }
    var handledAdd by remember { mutableIntStateOf(0) }

    LaunchedEffect(page) {
        selectedBoxId = null
        textEditingId = null
        boxEdits = emptyMap()
        dictUi = null
        noteDraft = null
        keyboard?.hide()
    }

    LaunchedEffect(page, uri) {
        words = PdfTextExtractor.extractWords(context, uri, book.id, page)
    }

    val pageFlow = remember(book.id, page) { db.highlightDao().observeForPage(book.id, page) }
    val observed by pageFlow.collectAsState(initial = emptyList())
    val pageHighlights = observed.filter { it.page == page }

    val notesFlow = remember(book.id, page) { db.textNoteDao().observeForPage(book.id, page) }
    val pageNotes by notesFlow.collectAsState(initial = emptyList())

    val boxesFlow = remember(book.id, page) { db.freeTextBoxDao().observeForPage(book.id, page) }
    val pageBoxes by boxesFlow.collectAsState(initial = emptyList())
    val shownBoxes = pageBoxes.map { boxEdits[it.id] ?: it }

    val strokesFlow = remember(book.id, page) { db.penStrokeDao().observeForPage(book.id, page) }
    val pageStrokes by strokesFlow.collectAsState(initial = emptyList())

    fun editBox(box: FreeTextBox, persist: Boolean) {
        boxEdits = boxEdits + (box.id to box)
        if (persist) {
            scope.launch { db.freeTextBoxDao().update(box) }
        }
    }

    fun deleteBox(id: Long) {
        boxEdits = boxEdits - id
        if (selectedBoxId == id) selectedBoxId = null
        if (textEditingId == id) {
            textEditingId = null
            keyboard?.hide()
        }
        scope.launch { db.freeTextBoxDao().deleteById(id) }
    }

    fun goToPage(target: Int) {
        page = target.coerceIn(0, pageCount - 1)
    }

    fun clearChrome() {
        selection = null
        editing = null
        selectedBoxId = null
        textEditingId = null
        dictUi = null
        keyboard?.hide()
    }

    BackHandler(
        enabled = selection != null || editing != null || selectedBoxId != null ||
                dictUi != null || penMode
    ) {
        when {
            dictUi != null -> dictUi = null
            selection != null || editing != null -> {
                selection = null
                editing = null
            }
            textEditingId != null -> {
                textEditingId = null
                keyboard?.hide()
            }
            selectedBoxId != null -> selectedBoxId = null
            penMode -> penMode = false
        }
    }

    if (showSheet) {
        AnnotationsSheet(
            bookId = book.id,
            db = db,
            onDismiss = { showSheet = false },
            onOpen = { target ->
                showSheet = false
                goToPage(target)
            }
        )
    }

    noteDraft?.let { draft ->
        NoteDialog(
            draft = draft,
            onDismiss = { noteDraft = null },
            onDelete = {
                val id = draft.existingId
                noteDraft = null
                if (id != null) scope.launch { db.textNoteDao().deleteById(id) }
            },
            onSave = { body ->
                noteDraft = null
                scope.launch {
                    if (draft.existingId == null) {
                        db.textNoteDao().insert(
                            TextNote(
                                bookId = book.id,
                                page = draft.page,
                                text = draft.selectedText,
                                rectsJson = draft.rectsJson,
                                note = body
                            )
                        )
                    } else {
                        db.textNoteDao().update(
                            TextNote(
                                id = draft.existingId,
                                bookId = book.id,
                                page = draft.page,
                                text = draft.selectedText,
                                rectsJson = draft.rectsJson,
                                note = body,
                                createdAt = draft.createdAt
                            )
                        )
                    }
                }
            }
        )
    }

    if (showClearInk) {
        AlertDialog(
            onDismissRequest = { showClearInk = false },
            title = { Text("Clear drawings?") },
            text = { Text("Remove all pen strokes on this page?") },
            confirmButton = {
                TextButton(onClick = {
                    showClearInk = false
                    scope.launch { db.penStrokeDao().deleteForPage(book.id, page) }
                }) { Text("Clear") }
            },
            dismissButton = {
                TextButton(onClick = { showClearInk = false }) { Text("Cancel") }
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
            val mm = sessionSeconds / 60
            val ss = (sessionSeconds % 60).toString().padStart(2, '0')
            Text(
                text = "$mm:$ss",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.padding(end = 8.dp)
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (penMode) {
                FilledTonalButton(onClick = { penMode = false }) { Text("Pen on") }
            } else {
                TextButton(onClick = {
                    penMode = true
                    selection = null
                    editing = null
                    selectedBoxId = null
                    textEditingId = null
                    dictUi = null
                    keyboard?.hide()
                }) { Text("Pen") }
            }
            TextButton(onClick = {
                penMode = false
                selection = null
                editing = null
                dictUi = null
                addToken++
            }) { Text("Text") }
            TextButton(onClick = { showSheet = true }) { Text("Annotations") }
        }

        if (penMode) {
            PenBar(
                color = penColor,
                widthDp = penWidthDp,
                canUndo = pageStrokes.isNotEmpty(),
                onColor = { penColor = it },
                onWidth = { penWidthDp = it },
                onUndo = {
                    val last = pageStrokes.maxWithOrNull(compareBy({ it.createdAt }, { it.id }))
                    if (last != null) scope.launch { db.penStrokeDao().deleteById(last.id) }
                },
                onClear = { showClearInk = true }
            )
        }

        val selectedBox = shownBoxes.firstOrNull { it.id == selectedBoxId }
        if (selectedBox != null && !penMode) {
            BoxStyleBar(
                box = selectedBox,
                editingText = textEditingId == selectedBox.id,
                onEditToggle = {
                    if (textEditingId == selectedBox.id) {
                        textEditingId = null
                        keyboard?.hide()
                    } else {
                        textEditingId = selectedBox.id
                    }
                },
                onChange = { editBox(it, true) },
                onDelete = { deleteBox(selectedBox.id) }
            )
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

            var bitmap by remember(page, holder) { mutableStateOf<Bitmap?>(null) }
            LaunchedEffect(page, holder, maxW, maxH) {
                if (holder != null && maxW > 0 && maxH > 0) {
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
                    notes = pageNotes,
                    boxes = shownBoxes,
                    strokes = pageStrokes,
                    selection = selection,
                    selectedBoxId = selectedBoxId,
                    editingBoxId = textEditingId,
                    penMode = penMode,
                    penColor = penColor,
                    penWidthDp = penWidthDp,
                    addToken = addToken,
                    handledAdd = handledAdd,
                    onSelectionChange = {
                        editing = null
                        selectedBoxId = null
                        textEditingId = null
                        selection = it
                    },
                    onHighlightTap = {
                        selection = null
                        selectedBoxId = null
                        textEditingId = null
                        editing = it
                    },
                    onNoteTap = { note ->
                        clearChrome()
                        noteDraft = NoteDraft(
                            existingId = note.id,
                            page = note.page,
                            createdAt = note.createdAt,
                            selectedText = note.text,
                            rectsJson = note.rectsJson,
                            body = note.note
                        )
                    },
                    onBoxTap = { box ->
                        selection = null
                        editing = null
                        dictUi = null
                        if (selectedBoxId == box.id) {
                            textEditingId = box.id
                        } else {
                            selectedBoxId = box.id
                            textEditingId = null
                        }
                    },
                    onBoxSelect = { id ->
                        selection = null
                        editing = null
                        dictUi = null
                        if (selectedBoxId != id) textEditingId = null
                        selectedBoxId = id
                    },
                    onBoxChange = { box, persist -> editBox(box, persist) },
                    onAddBox = { x, y, w, h ->
                        if (handledAdd != addToken) {
                            handledAdd = addToken
                            scope.launch {
                                val id = db.freeTextBoxDao().insert(
                                    FreeTextBox(
                                        bookId = book.id,
                                        page = page,
                                        x = x,
                                        y = y,
                                        w = w,
                                        h = h,
                                        text = "",
                                        fontSize = 18f,
                                        colorHex = "#212121"
                                    )
                                )
                                selectedBoxId = id
                                textEditingId = id
                            }
                        }
                    },
                    onStrokeFinished = { points ->
                        scope.launch {
                            db.penStrokeDao().insert(
                                PenStroke(
                                    bookId = book.id,
                                    page = page,
                                    pointsJson = pointsToJson(points),
                                    colorHex = penColor,
                                    strokeWidth = penWidthDp
                                )
                            )
                        }
                    },
                    onClear = { clearChrome() },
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
                        } else if (selected != null && list != null && selected.last < list.size) {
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
                        dictUi = null
                    },
                    onDefine = if (selected != null) {
                        {
                            val list = words
                            val sel = selection
                            if (list == null || sel == null || sel.last >= list.size) {
                                val msg = if (list == null) "Still reading this page's text…"
                                else "Select a word to define"
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            } else {
                                val raw = list.subList(sel.first, sel.last + 1)
                                    .joinToString(" ") { it.text }
                                val key = DictionaryRepository.normalizeWord(raw)
                                if (key.isEmpty()) {
                                    Toast.makeText(
                                        context,
                                        "Select a word to define",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                } else {
                                    dictUi = DictUi(
                                        word = key,
                                        loading = true,
                                        unavailable = false,
                                        entry = null
                                    )
                                    scope.launch {
                                        val entry = DictionaryRepository.lookup(context, key)
                                        val available = DictionaryRepository.isAvailable(context)
                                        dictUi = DictUi(
                                            word = key,
                                            loading = false,
                                            unavailable = !available && entry == null,
                                            entry = entry
                                        )
                                    }
                                }
                            }
                        }
                    } else null,
                    onNote = if (selected != null) {
                        {
                            val list = words
                            val sel = selection
                            if (list != null && sel != null && sel.last < list.size) {
                                val picked = list.subList(sel.first, sel.last + 1)
                                noteDraft = NoteDraft(
                                    existingId = null,
                                    page = page,
                                    createdAt = System.currentTimeMillis(),
                                    selectedText = picked.joinToString(" ") { it.text },
                                    rectsJson = rectsToJson(lineRects(picked)),
                                    body = ""
                                )
                                selection = null
                                editing = null
                            }
                        }
                    } else null,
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

            dictUi?.let { state ->
                DictionaryCard(
                    state = state,
                    onClose = { dictUi = null },
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 16.dp)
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
 *
 * With the pen off, Phase A gestures are unchanged: pinch zoom, double-tap zoom,
 * one-finger pan when zoomed, horizontal swipe at 1x, long-press word selection.
 * Text boxes and note underlines take the hit when they are on top of the page.
 * With the pen on, one finger draws and two fingers still zoom and pan.
 */
@Composable
private fun PageView(
    bitmap: Bitmap,
    page: Int,
    viewW: Float,
    viewH: Float,
    words: List<WordBox>?,
    highlights: List<Highlight>,
    notes: List<TextNote>,
    boxes: List<FreeTextBox>,
    strokes: List<PenStroke>,
    selection: Selection?,
    selectedBoxId: Long?,
    editingBoxId: Long?,
    penMode: Boolean,
    penColor: String,
    penWidthDp: Float,
    addToken: Int,
    handledAdd: Int,
    onSelectionChange: (Selection) -> Unit,
    onHighlightTap: (Highlight) -> Unit,
    onNoteTap: (TextNote) -> Unit,
    onBoxTap: (FreeTextBox) -> Unit,
    onBoxSelect: (Long) -> Unit,
    onBoxChange: (FreeTextBox, Boolean) -> Unit,
    onAddBox: (Float, Float, Float, Float) -> Unit,
    onStrokeFinished: (List<Offset>) -> Unit,
    onClear: () -> Unit,
    onSwipe: (Int) -> Unit,
    onNoText: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val accent = MaterialTheme.colorScheme.primary
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    val baseW = viewW
    val baseH = viewW * bitmap.height / bitmap.width

    var scale by remember(page) { mutableFloatStateOf(1f) }
    var offset by remember(page) { mutableStateOf(Offset.Zero) }
    var livePoints by remember(page) { mutableStateOf<List<Offset>?>(null) }

    val currentWords by rememberUpdatedState(words)
    val currentHighlights by rememberUpdatedState(highlights)
    val currentNotes by rememberUpdatedState(notes)
    val currentBoxes by rememberUpdatedState(boxes)
    val currentSelection by rememberUpdatedState(selection)
    val selectedIdRef by rememberUpdatedState(selectedBoxId)
    val editingIdRef by rememberUpdatedState(editingBoxId)
    val penRef by rememberUpdatedState(penMode)
    val selectionChange by rememberUpdatedState(onSelectionChange)
    val highlightTap by rememberUpdatedState(onHighlightTap)
    val noteTap by rememberUpdatedState(onNoteTap)
    val boxTap by rememberUpdatedState(onBoxTap)
    val boxSelect by rememberUpdatedState(onBoxSelect)
    val boxChange by rememberUpdatedState(onBoxChange)
    val addBox by rememberUpdatedState(onAddBox)
    val commitStroke by rememberUpdatedState(onStrokeFinished)
    val clear by rememberUpdatedState(onClear)
    val swipe by rememberUpdatedState(onSwipe)
    val noText by rememberUpdatedState(onNoText)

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

    fun boxScreenRect(box: FreeTextBox): Rect {
        val origin = clamp(offset, scale)
        val left = origin.x + box.x * baseW * scale
        val top = origin.y + box.y * baseH * scale
        return Rect(left, top, left + box.w * baseW * scale, top + box.h * baseH * scale)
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

    fun noteAt(screen: Offset): TextNote? {
        val n = toPage(screen)
        return currentNotes.lastOrNull { note ->
            rectsFromJson(note.rectsJson).any { it.containsLoose(n) }
        }
    }

    fun hitBox(screen: Offset): FreeTextBox? {
        if (noteAt(screen) != null) return null
        return currentBoxes.asReversed().firstOrNull { boxScreenRect(it).contains(screen) }
    }

    fun hitResize(screen: Offset, slop: Float): FreeTextBox? {
        val id = selectedIdRef ?: return null
        if (id == editingIdRef) return null
        val box = currentBoxes.firstOrNull { it.id == id } ?: return null
        val rect = boxScreenRect(box)
        val handle = Offset(rect.right, rect.bottom)
        return if ((screen - handle).getDistance() <= slop) box else null
    }

    fun handleTap(p: Offset) {
        val n = toPage(p)
        val sel = currentSelection
        if (sel != null) {
            val inside = currentWords?.let { list ->
                sel.last < list.size &&
                        lineRects(list.subList(sel.first, sel.last + 1)).any { it.contains(n) }
            } == true
            if (!inside) clear()
            return
        }
        val note = noteAt(p)
        if (note != null) {
            noteTap(note)
            return
        }
        val hit = currentHighlights.lastOrNull { h ->
            rectsFromJson(h.rectsJson).any { it.contains(n) }
        }
        if (hit != null) highlightTap(hit) else clear()
    }

    // Drop a text box at the viewport centre only when Text is tapped.
    // handledAdd lives in the parent so a page change (this view leaves
    // composition while the bitmap reloads) does not drop a second box.
    val handledRef by rememberUpdatedState(handledAdd)
    LaunchedEffect(addToken, viewW, viewH) {
        if (addToken != 0 && addToken != handledRef && viewW >= 1f && viewH >= 1f) {
            val center = toPage(Offset(viewW / 2f, viewH / 2f))
            val w = 0.56f
            val h = 0.14f
            val x = (center.x - w / 2f).coerceIn(0f, (1f - w).coerceAtLeast(0f))
            val y = (center.y - h / 2f).coerceIn(0f, (1f - h).coerceAtLeast(0f))
            addBox(x, y, w, h)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(page, viewW, viewH, baseH, penMode) {
                    var lastTapTime = 0L
                    var lastTapPosition = Offset.Zero
                    val swipeDistance = 64.dp.toPx()
                    val handleSlop = 28.dp.toPx()

                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var position = down.position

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

                        if (penRef) {
                            if (start == Start.TAP) return@awaitEachGesture
                            val points = mutableListOf<Offset>()
                            var transforming = start == Start.MULTI
                            fun push(p: Offset) {
                                val n = toPage(p)
                                if (n.x < -0.05f || n.y < -0.05f || n.x > 1.05f || n.y > 1.05f) return
                                val pt = Offset(n.x.coerceIn(0f, 1f), n.y.coerceIn(0f, 1f))
                                val prev = points.lastOrNull()
                                if (prev == null || (prev - pt).getDistance() >= 0.0015f) {
                                    points.add(pt)
                                }
                            }
                            if (!transforming) {
                                push(down.position)
                                if (position != down.position) push(position)
                                livePoints = points.toList()
                            }
                            while (true) {
                                val event = awaitPointerEvent()
                                val pressed = event.changes.filter { it.pressed }
                                if (pressed.isEmpty()) break
                                if (pressed.size > 1) {
                                    transforming = true
                                    points.clear()
                                    livePoints = null
                                }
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
                                    push(pressed.first().position)
                                    livePoints = points.toList()
                                }
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            }
                            val finished = if (!transforming) points.toList() else emptyList()
                            livePoints = null
                            if (finished.isNotEmpty()) commitStroke(finished)
                            return@awaitEachGesture
                        }

                        val resizeTarget =
                            if (start != Start.MULTI) hitResize(down.position, handleSlop) else null
                        val boxTarget =
                            if (resizeTarget == null && start != Start.MULTI) hitBox(down.position) else null

                        if (start == Start.TAP) {
                            if (resizeTarget != null) {
                                lastTapTime = 0L
                                return@awaitEachGesture
                            }
                            if (boxTarget != null) {
                                lastTapTime = 0L
                                boxTap(boxTarget)
                                return@awaitEachGesture
                            }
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

                        if (resizeTarget != null || boxTarget != null) {
                            val resizing = resizeTarget != null
                            var acc = resizeTarget ?: boxTarget!!
                            var lastPoint = down.position
                            var didDrag = false
                            var transformed = false
                            val slop = viewConfiguration.touchSlop
                            var total = 0f

                            fun nudgeBox(delta: Offset) {
                                val s = scale.coerceAtLeast(0.01f)
                                if (resizing) {
                                    val maxW = (1f - acc.x).coerceAtLeast(0.04f)
                                    val maxH = (1f - acc.y).coerceAtLeast(0.04f)
                                    val minW = min(0.10f, maxW)
                                    val minH = min(0.05f, maxH)
                                    acc = acc.copy(
                                        w = (acc.w + delta.x / (baseW * s)).coerceIn(minW, maxW),
                                        h = (acc.h + delta.y / (baseH * s)).coerceIn(minH, maxH)
                                    )
                                } else {
                                    val maxX = (1f - acc.w).coerceAtLeast(0f)
                                    val maxY = (1f - acc.h).coerceAtLeast(0f)
                                    acc = acc.copy(
                                        x = (acc.x + delta.x / (baseW * s)).coerceIn(0f, maxX),
                                        y = (acc.y + delta.y / (baseH * s)).coerceIn(0f, maxY)
                                    )
                                }
                                boxChange(acc, false)
                            }

                            if (start == Start.DRAG) {
                                nudgeBox(position - down.position)
                                lastPoint = position
                                didDrag = true
                                boxSelect(acc.id)
                            }

                            while (true) {
                                val event = awaitPointerEvent()
                                val pressed = event.changes.filter { it.pressed }
                                if (pressed.isEmpty()) break
                                if (pressed.size > 1) {
                                    transformed = true
                                    val centroid = event.calculateCentroid(useCurrent = false)
                                    if (centroid.isSpecified) {
                                        zoomAround(
                                            centroid,
                                            scale * event.calculateZoom(),
                                            event.calculatePan()
                                        )
                                    }
                                } else if (!transformed) {
                                    val now = pressed.first().position
                                    val delta = now - lastPoint
                                    lastPoint = now
                                    total += delta.getDistance()
                                    if (didDrag || total >= slop) {
                                        if (!didDrag) {
                                            didDrag = true
                                            boxSelect(acc.id)
                                        }
                                        nudgeBox(delta)
                                    }
                                }
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            }
                            if (didDrag) boxChange(acc, true)
                            else if (!resizing && boxTarget != null && !transformed) boxTap(boxTarget)
                            return@awaitEachGesture
                        }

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
                                anchor = if (abs(index - sel.first) < abs(index - sel.last)) {
                                    sel.last
                                } else {
                                    sel.first
                                }
                            }
                        }

                        var transforming = start == Start.MULTI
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
            withTransform({
                translate(origin.x, origin.y)
                scale(scale, scale, pivot = Offset.Zero)
            }) {
                drawImage(image, dstSize = IntSize(baseW.roundToInt(), baseH.roundToInt()))

                strokes.forEach { stroke ->
                    drawInk(
                        pointsFromJson(stroke.pointsJson),
                        hexColor(stroke.colorHex),
                        stroke.strokeWidth,
                        baseW,
                        baseH
                    )
                }
                livePoints?.let {
                    drawInk(it, hexColor(penColor), penWidthDp, baseW, baseH)
                }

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

                boxes.forEach { free ->
                    if (penMode || free.id != editingBoxId) drawBoxText(free, baseW, baseH)
                }

                notes.forEach { note ->
                    rectsFromJson(note.rectsJson).forEach { r ->
                        val y = r.bottom * baseH + 1.dp.toPx()
                        drawLine(
                            color = NOTE_UNDERLINE,
                            start = Offset(r.left * baseW, y),
                            end = Offset(r.right * baseW, y),
                            strokeWidth = 1.5.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }
                }

                if (selection != null && words != null && selection.last < words.size) {
                    lineRects(words.subList(selection.first, selection.last + 1))
                        .forEach { box(it, Color(0x553B82F6)) }
                }
            }

            if (!penMode) {
                val selected = boxes.firstOrNull { it.id == selectedBoxId }
                if (selected != null) {
                    val r = boxScreenRect(selected)
                    drawRect(
                        color = accent,
                        topLeft = Offset(r.left, r.top),
                        size = Size(r.width, r.height),
                        style = Stroke(width = 1.5.dp.toPx())
                    )
                    if (selected.id != editingBoxId) {
                        val c = Offset(r.right, r.bottom)
                        drawCircle(color = Color.White, radius = 9.dp.toPx(), center = c)
                        drawCircle(color = accent, radius = 6.5.dp.toPx(), center = c)
                    }
                }
            }
        }

        val editing = if (!penMode) boxes.firstOrNull { it.id == editingBoxId } else null
        if (editing != null) {
            val origin = clamp(offset, scale)
            val left = origin.x + editing.x * baseW * scale
            val top = origin.y + editing.y * baseH * scale
            val bw = (editing.w * baseW * scale).coerceAtLeast(1f)
            val bh = (editing.h * baseH * scale).coerceAtLeast(1f)
            TextBoxEditor(
                box = editing,
                scale = scale,
                modifier = Modifier
                    .offset { IntOffset(left.roundToInt(), top.roundToInt()) }
                    .size(
                        with(density) { bw.toDp() },
                        with(density) { bh.toDp() }
                    ),
                onText = { text ->
                    val current = boxes.firstOrNull { it.id == editing.id } ?: editing
                    onBoxChange(current.copy(text = text), true)
                }
            )
        }
    }
}

@Composable
private fun TextBoxEditor(
    box: FreeTextBox,
    scale: Float,
    modifier: Modifier,
    onText: (String) -> Unit
) {
    val focusRequester = remember { FocusRequester() }
    val color = hexColor(box.colorHex)
    val font = (box.fontSize * scale.coerceAtLeast(0.5f)).sp
    LaunchedEffect(box.id) {
        delay(60)
        runCatching { focusRequester.requestFocus() }
    }
    BasicTextField(
        value = box.text,
        onValueChange = onText,
        modifier = modifier
            .clipToBounds()
            .focusRequester(focusRequester)
            .padding(4.dp),
        textStyle = TextStyle(color = color, fontSize = font),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        cursorBrush = SolidColor(color),
        decorationBox = { inner ->
            Box {
                if (box.text.isEmpty()) {
                    Text(
                        text = "Type text here",
                        color = Color(0xFF9E9E9E),
                        fontSize = font
                    )
                }
                inner()
            }
        }
    )
}

@Composable
private fun BoxStyleBar(
    box: FreeTextBox,
    editingText: Boolean,
    onEditToggle: () -> Unit,
    onChange: (FreeTextBox) -> Unit,
    onDelete: () -> Unit
) {
    val sizeIdx = TEXT_SIZES.indices.minByOrNull { abs(TEXT_SIZES[it] - box.fontSize) } ?: 1
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        TextButton(onClick = onEditToggle) { Text(if (editingText) "Done" else "Edit") }
        TextButton(
            onClick = { onChange(box.copy(fontSize = TEXT_SIZES[sizeIdx - 1])) },
            enabled = sizeIdx > 0
        ) { Text("A−") }
        Text(
            text = box.fontSize.roundToInt().toString(),
            style = MaterialTheme.typography.labelLarge
        )
        TextButton(
            onClick = { onChange(box.copy(fontSize = TEXT_SIZES[sizeIdx + 1])) },
            enabled = sizeIdx < TEXT_SIZES.lastIndex
        ) { Text("A+") }
        TEXT_COLORS.forEach { hex ->
            val selected = box.colorHex.equals(hex, ignoreCase = true)
            Box(
                Modifier
                    .size(32.dp)
                    .then(
                        if (selected) Modifier.border(
                            2.dp,
                            MaterialTheme.colorScheme.onSurface,
                            CircleShape
                        ) else Modifier
                    )
                    .padding(4.dp)
                    .clip(CircleShape)
                    .background(hexColor(hex))
                    .clickable { onChange(box.copy(colorHex = hex)) }
            )
        }
        TextButton(onClick = onDelete) {
            Text("Delete", color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun PenBar(
    color: String,
    widthDp: Float,
    canUndo: Boolean,
    onColor: (String) -> Unit,
    onWidth: (Float) -> Unit,
    onUndo: () -> Unit,
    onClear: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        PEN_COLORS.forEach { hex ->
            val selected = color.equals(hex, ignoreCase = true)
            Box(
                Modifier
                    .size(32.dp)
                    .then(
                        if (selected) Modifier.border(
                            2.dp,
                            MaterialTheme.colorScheme.onSurface,
                            CircleShape
                        ) else Modifier
                    )
                    .padding(4.dp)
                    .clip(CircleShape)
                    .background(hexColor(hex))
                    .clickable { onColor(hex) }
            )
        }
        TextButton(onClick = { onWidth(PEN_THIN_DP) }) {
            Text(
                "Thin",
                color = if (widthDp == PEN_THIN_DP) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurface
            )
        }
        TextButton(onClick = { onWidth(PEN_THICK_DP) }) {
            Text(
                "Thick",
                color = if (widthDp == PEN_THICK_DP) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurface
            )
        }
        TextButton(onClick = onUndo, enabled = canUndo) { Text("Undo") }
        TextButton(onClick = onClear) { Text("Clear") }
    }
}

@Composable
private fun HighlightActionBar(
    modifier: Modifier,
    onColor: (String) -> Unit,
    onDefine: (() -> Unit)?,
    onNote: (() -> Unit)?,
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
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 4.dp),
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
            if (onDefine != null) {
                TextButton(onClick = onDefine) { Text("DEFINE") }
            }
            if (onNote != null) {
                TextButton(onClick = onNote) { Text("NOTE") }
            }
            if (onDelete != null) {
                TextButton(onClick = onDelete) { Text("Delete") }
            }
            TextButton(onClick = onCancel) { Text("Cancel") }
        }
    }
}

@Composable
private fun DictionaryCard(
    state: DictUi,
    onClose: () -> Unit,
    modifier: Modifier
) {
    Surface(
        modifier = modifier
            .widthIn(max = 420.dp)
            .clickable(onClick = {}),
        shape = RoundedCornerShape(16.dp),
        tonalElevation = 6.dp,
        shadowElevation = 8.dp
    ) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = state.word,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onClose) { Text("Close") }
            }
            val entry = state.entry
            when {
                state.loading -> CircularProgressIndicator(
                    modifier = Modifier
                        .padding(vertical = 12.dp)
                        .size(24.dp)
                )
                state.unavailable -> Text(
                    text = "Offline dictionary isn't available.",
                    style = MaterialTheme.typography.bodyMedium
                )
                entry == null || entry.definitions.isEmpty() -> Text(
                    text = "No definition found for '${state.word}'.",
                    style = MaterialTheme.typography.bodyMedium
                )
                else -> {
                    if (entry != null) {
                        entry.pos?.let { pos ->
                            Text(
                                text = pos,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                        entry.definitions.forEach { def ->
                            val shown = if (def.length <= 280) def else def.take(277).trimEnd() + "…"
                            Text(
                                text = "• $shown",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(top = 6.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NoteDialog(
    draft: NoteDraft,
    onSave: (String) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    var body by remember(draft.existingId, draft.rectsJson, draft.createdAt) {
        mutableStateOf(draft.body)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (draft.existingId == null) "Add note" else "Note") },
        text = {
            Column {
                if (draft.selectedText.isNotBlank()) {
                    Text(
                        text = "“${draft.selectedText}”",
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    Spacer(Modifier.height(8.dp))
                }
                OutlinedTextField(
                    value = body,
                    onValueChange = { body = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp),
                    minLines = 3,
                    label = { Text("Note") },
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences
                    )
                )
            }
        },
        confirmButton = {
            Row {
                if (draft.existingId != null) {
                    TextButton(onClick = onDelete) {
                        Text("Delete", color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(
                    onClick = { onSave(body.trim()) },
                    enabled = body.isNotBlank()
                ) { Text("Save") }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun AnnotationsSheet(
    bookId: Long,
    db: AppDatabase,
    onDismiss: () -> Unit,
    onOpen: (Int) -> Unit
) {
    val scope = rememberCoroutineScope()
    val highlightsFlow = remember(bookId) { db.highlightDao().observeForBook(bookId) }
    val notesFlow = remember(bookId) { db.textNoteDao().observeForBook(bookId) }
    val boxesFlow = remember(bookId) { db.freeTextBoxDao().observeForBook(bookId) }
    val strokesFlow = remember(bookId) { db.penStrokeDao().observeForBook(bookId) }
    val highlights by highlightsFlow.collectAsState(initial = null)
    val notes by notesFlow.collectAsState(initial = null)
    val boxes by boxesFlow.collectAsState(initial = null)
    val strokes by strokesFlow.collectAsState(initial = null)
    var tab by remember { mutableIntStateOf(0) }
    var filter by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            Text("Annotations", style = MaterialTheme.typography.titleLarge)
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val tabs = listOf(
                    "Highlights" to highlights?.size,
                    "Notes" to notes?.size,
                    "Boxes" to boxes?.size,
                    "Drawings" to strokes?.size
                )
                tabs.forEachIndexed { index, (label, count) ->
                    FilterChip(
                        selected = tab == index,
                        onClick = { tab = index },
                        label = {
                            Text(if (count == null) label else "$label ($count)")
                        }
                    )
                }
            }

            when (tab) {
                0 -> {
                    val list = highlights
                    if (list == null) {
                        CircularProgressIndicator(Modifier.padding(24.dp))
                        return@Column
                    }
                    val colors = list.map { it.colorHex }.distinct()
                    val active = filter?.takeIf { it in colors }
                    val shown = if (active == null) list else list.filter { it.colorHex == active }
                    if (list.isNotEmpty()) {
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
                    }
                    if (list.isEmpty()) {
                        Text(
                            text = "No highlights yet. Long-press and drag on text to highlight.",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(vertical = 32.dp)
                        )
                    } else {
                        LazyColumn(Modifier.heightIn(max = 420.dp)) {
                            items(shown, key = { it.id }) { h ->
                                AnnotationRow(
                                    color = hexColor(h.colorHex),
                                    title = h.text,
                                    subtitle = "p. ${h.page + 1}",
                                    onOpen = { onOpen(h.page) },
                                    onDelete = { scope.launch { db.highlightDao().deleteById(h.id) } }
                                )
                            }
                        }
                    }
                }
                1 -> {
                    val list = notes
                    if (list == null) {
                        CircularProgressIndicator(Modifier.padding(24.dp))
                        return@Column
                    }
                    if (list.isEmpty()) {
                        Text(
                            text = "No notes yet. Select text and tap Note.",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(vertical = 32.dp)
                        )
                    } else {
                        LazyColumn(Modifier.heightIn(max = 420.dp)) {
                            items(list, key = { it.id }) { note ->
                                AnnotationRow(
                                    color = NOTE_UNDERLINE,
                                    title = note.note,
                                    subtitle = "“${note.text}” · p. ${note.page + 1}",
                                    onOpen = { onOpen(note.page) },
                                    onDelete = { scope.launch { db.textNoteDao().deleteById(note.id) } }
                                )
                            }
                        }
                    }
                }
                2 -> {
                    val list = boxes
                    if (list == null) {
                        CircularProgressIndicator(Modifier.padding(24.dp))
                        return@Column
                    }
                    if (list.isEmpty()) {
                        Text(
                            text = "No text boxes yet. Tap Text in the toolbar.",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(vertical = 32.dp)
                        )
                    } else {
                        LazyColumn(Modifier.heightIn(max = 420.dp)) {
                            items(list, key = { it.id }) { box ->
                                AnnotationRow(
                                    color = hexColor(box.colorHex),
                                    title = box.text.ifBlank { "(empty text box)" },
                                    subtitle = "p. ${box.page + 1}",
                                    onOpen = { onOpen(box.page) },
                                    onDelete = { scope.launch { db.freeTextBoxDao().deleteById(box.id) } }
                                )
                            }
                        }
                    }
                }
                else -> {
                    val list = strokes
                    if (list == null) {
                        CircularProgressIndicator(Modifier.padding(24.dp))
                        return@Column
                    }
                    if (list.isEmpty()) {
                        Text(
                            text = "No drawings yet. Turn on Pen and draw.",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(vertical = 32.dp)
                        )
                    } else {
                        LazyColumn(Modifier.heightIn(max = 420.dp)) {
                            items(list, key = { it.id }) { stroke ->
                                val count = pointsFromJson(stroke.pointsJson).size
                                AnnotationRow(
                                    color = hexColor(stroke.colorHex),
                                    title = "Pen stroke",
                                    subtitle = "$count pts · p. ${stroke.page + 1}",
                                    onOpen = { onOpen(stroke.page) },
                                    onDelete = { scope.launch { db.penStrokeDao().deleteById(stroke.id) } }
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun AnnotationRow(
    color: Color,
    title: String,
    subtitle: String,
    onOpen: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(width = 6.dp, height = 40.dp)
                .background(color)
        )
        Column(
            Modifier
                .weight(1f)
                .padding(horizontal = 12.dp)
        ) {
            Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                text = subtitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.secondary
            )
        }
        TextButton(onClick = onDelete) { Text("Delete") }
    }
}

private fun DrawScope.drawInk(
    points: List<Offset>,
    color: Color,
    widthDp: Float,
    baseW: Float,
    baseH: Float
) {
    if (points.isEmpty()) return
    val width = widthDp.dp.toPx().coerceAtLeast(1f)
    if (points.size == 1) {
        drawCircle(
            color = color,
            radius = width / 2f,
            center = Offset(points[0].x * baseW, points[0].y * baseH)
        )
        return
    }
    val path = Path().apply {
        points.forEachIndexed { i, p ->
            val x = p.x * baseW
            val y = p.y * baseH
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
    }
    drawPath(
        path = path,
        color = color,
        style = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
}

@Suppress("DEPRECATION")
private fun DrawScope.drawBoxText(box: FreeTextBox, baseW: Float, baseH: Float) {
    val native = drawContext.canvas.nativeCanvas
    val paint = TextPaint().apply {
        isAntiAlias = true
        textSize = box.fontSize.sp.toPx()
        color = if (box.text.isBlank()) {
            android.graphics.Color.parseColor("#9E9E9E")
        } else {
            runCatching { android.graphics.Color.parseColor(box.colorHex) }
                .getOrDefault(android.graphics.Color.DKGRAY)
        }
    }
    val content = if (box.text.isBlank()) "Type text here" else box.text
    val widthPx = (box.w * baseW).roundToInt().coerceAtLeast(1)
    val layout = StaticLayout(
        content,
        paint,
        widthPx,
        Layout.Alignment.ALIGN_NORMAL,
        1.15f,
        0f,
        false
    )
    native.save()
    native.translate(box.x * baseW, box.y * baseH)
    native.clipRect(0f, 0f, box.w * baseW, box.h * baseH)
    layout.draw(native)
    native.restore()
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

private fun pointsToJson(points: List<Offset>): String {
    val array = JSONArray()
    points.forEach {
        array.put(
            JSONObject()
                .put("x", it.x.toDouble())
                .put("y", it.y.toDouble())
        )
    }
    return array.toString()
}

private fun pointsFromJson(json: String): List<Offset> = runCatching {
    val array = JSONArray(json)
    List(array.length()) { i ->
        val o = array.getJSONObject(i)
        Offset(o.getDouble("x").toFloat(), o.getDouble("y").toFloat())
    }
}.getOrDefault(emptyList())

private fun Rect.containsLoose(p: Offset): Boolean {
    val sx = 0.01f
    val sy = 0.02f
    return p.x in (left - sx)..(right + sx) && p.y in (top - sy)..(bottom + sy)
}
