package dev.nitika.readstreak.data

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

object PdfImporter {

    private data class DraftChapter(val title: String, val startPage: Int)
    private data class ResolvedChapter(val title: String, val startPage: Int, val endPage: Int)

    suspend fun import(context: Context, uri: Uri, db: AppDatabase): Long =
        withContext(Dispatchers.IO) {
            val resolver = context.contentResolver
            val displayName = queryDisplayName(resolver, uri) ?: "Untitled.pdf"
            val input = resolver.openInputStream(uri) ?: throw IOException("Could not open file")
            val doc = input.use { PDDocument.load(it) }
            try {
                val pageCount = doc.numberOfPages
                if (pageCount <= 0) throw IOException("Empty PDF")

                val metaTitle = doc.documentInformation?.title?.trim().orEmpty()
                val title = metaTitle.ifEmpty {
                    displayName.removeSuffix(".pdf").ifEmpty { "Untitled" }
                }

                val chapters = extractChapters(doc, pageCount)
                val hasFocus = db.bookDao().focusCount() > 0

                val bookId = db.bookDao().insert(
                    Book(
                        uri = uri.toString(),
                        title = title,
                        pageCount = pageCount,
                        status = "reading",
                        isFocus = !hasFocus,
                        lastReadAt = System.currentTimeMillis()
                    )
                )

                db.chapterDao().insertAll(
                    chapters.mapIndexed { i, c ->
                        Chapter(
                            bookId = bookId,
                            orderIndex = i,
                            title = c.title,
                            startPage = c.startPage,
                            endPage = c.endPage
                        )
                    }
                )

                bookId
            } finally {
                doc.close()
            }
        }

    private fun extractChapters(doc: PDDocument, pageCount: Int): List<ResolvedChapter> {
        val raw = mutableListOf<DraftChapter>()
        val outline = runCatching { doc.documentCatalog?.documentOutline }.getOrNull()
        var item: PDOutlineItem? = outline?.firstChild

        while (item != null) {
            val current = item
            val title = current.title?.trim().orEmpty().ifEmpty { "Chapter ${raw.size + 1}" }
            val page = runCatching { current.findDestinationPage(doc) }.getOrNull()
            if (page != null) {
                val idx = runCatching { doc.pages.indexOf(page) }.getOrDefault(-1)
                if (idx in 0 until pageCount) raw.add(DraftChapter(title, idx))
            }
            item = current.nextSibling
        }

        return sanitize(raw, pageCount)
    }

    private fun sanitize(raw: List<DraftChapter>, pageCount: Int): List<ResolvedChapter> {
        val cleaned = raw
            .filter { it.startPage in 0 until pageCount }
            .sortedBy { it.startPage }
            .distinctBy { it.startPage }
            .toMutableList()

        if (cleaned.isEmpty()) {
            return listOf(ResolvedChapter("Chapter 1", 0, pageCount - 1))
        }

        if (cleaned.first().startPage > 0) {
            cleaned.add(0, DraftChapter("Front matter", 0))
        }

        val result = mutableListOf<ResolvedChapter>()
        for (i in cleaned.indices) {
            val start = cleaned[i].startPage
            val end = if (i < cleaned.size - 1) cleaned[i + 1].startPage - 1 else pageCount - 1
            if (end >= start) result.add(ResolvedChapter(cleaned[i].title, start, end))
        }

        return result.ifEmpty { listOf(ResolvedChapter("Chapter 1", 0, pageCount - 1)) }
    }

    private fun queryDisplayName(resolver: ContentResolver, uri: Uri): String? =
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()
}