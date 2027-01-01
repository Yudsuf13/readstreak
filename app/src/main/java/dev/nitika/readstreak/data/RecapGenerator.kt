package dev.nitika.readstreak.data

import android.content.Context
import android.net.Uri
import dev.nitika.readstreak.util.ExtractiveSummarizer

object RecapGenerator {

    sealed interface Result {
        data class Success(val recap: Recap, val chapterTitle: String?) : Result
        data class NoReadContent(val message: String) : Result
        data class Error(val message: String) : Result
    }

    suspend fun generate(context: Context, db: AppDatabase, bookId: Long): Result {
        val book = db.bookDao().getById(bookId)
            ?: return Result.Error("Book not found")
        val chapters = db.chapterDao().getForBook(bookId)
        if (chapters.isEmpty()) return Result.NoReadContent("No chapters detected.")

        val currentPage = book.currentPage
        val readChapters = chapters.filter { it.startPage <= currentPage }
        if (readChapters.isEmpty()) {
            return Result.NoReadContent("Open the book and read a bit first.")
        }

        val startPage = readChapters.first().startPage
        val uri = Uri.parse(book.uri)

        val text = PdfTextExtractor.extractRange(context, uri, startPage, currentPage)
        if (text.isBlank()) {
            return Result.NoReadContent(
                "This PDF has no extractable text — it may be a scanned image. " +
                        "You can still read it, but recaps won't be available."
            )
        }

        val sentences = ExtractiveSummarizer.summarize(text, maxSentences = 5)
        if (sentences.isEmpty()) {
            return Result.NoReadContent("Not enough text to summarize yet.")
        }

        val content = sentences.joinToString("\n") { "• $it" }
        val currentChapter = chapters.firstOrNull { currentPage in it.startPage..it.endPage }

        val recap = Recap(
            bookId = bookId,
            upToChapterId = readChapters.last().id,
            content = content,
            generatedAt = System.currentTimeMillis()
        )
        db.recapDao().insert(recap)

        return Result.Success(recap, currentChapter?.title)
    }
}