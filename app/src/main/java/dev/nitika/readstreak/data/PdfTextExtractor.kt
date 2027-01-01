package dev.nitika.readstreak.data

import android.content.Context
import android.net.Uri
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object PdfTextExtractor {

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
}