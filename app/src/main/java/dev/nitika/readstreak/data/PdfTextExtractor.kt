package dev.nitika.readstreak.data

import android.content.Context
import android.net.Uri
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.hypot

/** A word's box, normalized to 0..1 of the displayed page, top-left origin. */
data class WordBox(
    val text: String,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val line: Int
)

object PdfTextExtractor {

    private val wordCache = ConcurrentHashMap<Pair<Long, Int>, List<WordBox>>()

    /**
     * Extracts text from pages [startPage endPage] (inclusive, 0-indexed).
     * Returns empty string if the PDF has no text layer (scanned images).
     */
    suspend fun extractRange(
        context: Context,
        uri: Uri,
        startPage: Int,
        endPage: Int
    ): String = withContext(Dispatchers.IO) {
        runCatching {
            val input = context.contentResolver.openInputStream(uri)
                ?: return@runCatching ""
            input.use { stream ->
                val doc = PDDocument.load(stream)
                try {
                    val total = doc.numberOfPages
                    if (total <= 0) return@runCatching ""
                    val s = (startPage + 1).coerceIn(1, total)
                    val e = (endPage + 1).coerceIn(1, total)
                    if (s > e) return@runCatching ""
                    val stripper = PDFTextStripper()
                    stripper.setStartPage(s)
                    stripper.setEndPage(e)
                    stripper.getText(doc) ?: ""
                } finally {
                    doc.close()
                }
            }
        }.getOrDefault("")
    }

    /** Words of one page (0-indexed) in reading order. Empty for scanned pages. */
    suspend fun extractWords(
        context: Context,
        uri: Uri,
        bookId: Long,
        page: Int
    ): List<WordBox> = withContext(Dispatchers.IO) {
        val key = bookId to page
        wordCache[key] ?: runCatching {
            PDFBoxResourceLoader.init(context.applicationContext)
            val input = context.contentResolver.openInputStream(uri)
                ?: error("Cannot open PDF")
            input.use { stream ->
                // Temp files instead of heap, so large books don't run out of memory.
                PDDocument.load(stream, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                    val stripper = WordStripper(doc, page)
                    stripper.getText(doc)
                    stripper.words.toList()
                }
            }
        }.onSuccess { wordCache[key] = it }.getOrDefault(emptyList())
    }

    fun clearCache(bookId: Long) {
        wordCache.keys.removeAll { it.first == bookId }
    }

    private class WordStripper(doc: PDDocument, pageIndex: Int) : PDFTextStripper() {
        val words = mutableListOf<WordBox>()

        private val pdPage = doc.getPage(pageIndex)
        private val cropW = pdPage.cropBox.width
        private val cropH = pdPage.cropBox.height
        private val rotation = ((pdPage.rotation % 360) + 360) % 360
        private var line = 0

        init {
            startPage = pageIndex + 1
            endPage = pageIndex + 1
        }

        // PDFBox calls this with glyphs it has already grouped from processTextPosition.
        override fun writeString(text: String, textPositions: MutableList<TextPosition>) {
            val current = mutableListOf<TextPosition>()
            textPositions.forEach {
                if (it.unicode.isNullOrBlank()) {
                    addWord(current)
                    current.clear()
                } else {
                    current.add(it)
                }
            }
            addWord(current)
        }

        private fun addWord(glyphs: List<TextPosition>) {
            if (glyphs.isEmpty()) return
            var left = Float.MAX_VALUE
            var top = Float.MAX_VALUE
            var right = -Float.MAX_VALUE
            var bottom = -Float.MAX_VALUE

            glyphs.forEach { g ->
                // The matrix is relative to the crop box, bottom-left origin, unrotated.
                val m = g.textMatrix
                val baseLength = hypot(m.scaleX, m.shearY)
                val size = hypot(m.shearX, m.scaleY)
                if (baseLength == 0f || size == 0f) return@forEach
                val ux = m.scaleX / baseLength
                val uy = m.shearY / baseLength
                val vx = m.shearX / size
                val vy = m.scaleY / size
                for (along in floatArrayOf(0f, g.widthDirAdj)) {
                    // From just below the baseline (descenders) to the ascender height.
                    for (up in floatArrayOf(-0.22f * size, 0.78f * size)) {
                        val px = m.translateX + ux * along + vx * up
                        val py = m.translateY + uy * along + vy * up
                        // Flip to top-left origin, then apply the page's clockwise rotation.
                        val nx = px / cropW
                        val ny = 1f - py / cropH
                        val (dx, dy) = when (rotation) {
                            90 -> (1f - ny) to nx
                            180 -> (1f - nx) to (1f - ny)
                            270 -> ny to (1f - nx)
                            else -> nx to ny
                        }
                        left = minOf(left, dx)
                        top = minOf(top, dy)
                        right = maxOf(right, dx)
                        bottom = maxOf(bottom, dy)
                    }
                }
            }

            left = left.coerceIn(0f, 1f)
            top = top.coerceIn(0f, 1f)
            right = right.coerceIn(0f, 1f)
            bottom = bottom.coerceIn(0f, 1f)
            if (right <= left || bottom <= top) return

            words.lastOrNull()?.let { prev ->
                val gap = abs((top + bottom) / 2f - (prev.y + prev.height / 2f))
                if (gap > (bottom - top) * 0.6f) line++
            }
            words.add(
                WordBox(
                    text = glyphs.joinToString("") { it.unicode },
                    x = left,
                    y = top,
                    width = right - left,
                    height = bottom - top,
                    line = line
                )
            )
        }
    }
}
