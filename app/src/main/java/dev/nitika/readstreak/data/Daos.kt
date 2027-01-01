package dev.nitika.readstreak.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface BookDao {
    @Query("SELECT * FROM books ORDER BY importedAt DESC")
    fun observeAll(): Flow<List<Book>>

    @Query("SELECT * FROM books WHERE isFocus = 1 LIMIT 1")
    fun observeFocus(): Flow<Book?>

    @Query("SELECT * FROM books WHERE isFocus = 1 LIMIT 1")
    suspend fun getFocus(): Book?

    @Query("SELECT * FROM books WHERE id = :id")
    suspend fun getById(id: Long): Book?

    @Query("SELECT COUNT(*) FROM books WHERE isFocus = 1")
    suspend fun focusCount(): Int

    @Insert
    suspend fun insert(book: Book): Long

    @Update
    suspend fun update(book: Book)

    @Query("UPDATE books SET isFocus = 0")
    suspend fun clearFocus()

    @Query("SELECT * FROM books")
    suspend fun getAll(): List<Book>

    @Query("SELECT * FROM books WHERE status = 'finished' ORDER BY lastReadAt DESC LIMIT 5")
    suspend fun getFinishedRecent(): List<Book>

    @Query("DELETE FROM books WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface ChapterDao {
    @Query("SELECT * FROM chapters WHERE bookId = :bookId ORDER BY orderIndex")
    suspend fun getForBook(bookId: Long): List<Chapter>

    @Query("SELECT * FROM chapters WHERE id = :id")
    suspend fun getById(id: Long): Chapter?

    @Query("SELECT * FROM chapters WHERE bookId = :bookId AND startPage <= :page AND endPage >= :page ORDER BY startPage DESC LIMIT 1")
    suspend fun getChapterForPage(bookId: Long, page: Int): Chapter?

    @Insert
    suspend fun insertAll(chapters: List<Chapter>)

    @Update
    suspend fun update(chapter: Chapter)

    @Query("DELETE FROM chapters WHERE bookId = :bookId")
    suspend fun clearForBook(bookId: Long)
}

@Dao
interface ReadingSessionDao {
    @Insert
    suspend fun insert(session: ReadingSession): Long

    @Query("SELECT * FROM reading_sessions ORDER BY startedAt DESC")
    fun observeAll(): Flow<List<ReadingSession>>

    @Query("DELETE FROM reading_sessions WHERE bookId = :bookId")
    suspend fun deleteForBook(bookId: Long)
}

@Dao
interface DailyProgressDao {
    @Query("SELECT * FROM daily_progress WHERE date = :date")
    suspend fun get(date: String): DailyProgress?

    @Upsert
    suspend fun upsert(progress: DailyProgress)

    @Query("SELECT * FROM daily_progress WHERE date >= :since ORDER BY date")
    fun observeSince(since: String): Flow<List<DailyProgress>>

    @Query("SELECT * FROM daily_progress WHERE date = :date")
    fun observeForDate(date: String): Flow<DailyProgress?>

    @Query("SELECT * FROM daily_progress WHERE date >= :since ORDER BY date")
    suspend fun getSince(since: String): List<DailyProgress>

    @Query("SELECT SUM(minutesRead) FROM daily_progress")
    suspend fun getTotalMinutes(): Int?

    @Query("SELECT COUNT(*) FROM daily_progress WHERE minutesRead > 0")
    suspend fun countActiveDays(): Int?
}

@Dao
interface StreakDao {
    @Query("SELECT * FROM streak_state WHERE id = 1")
    fun observe(): Flow<StreakState?>

    @Query("SELECT * FROM streak_state WHERE id = 1")
    suspend fun get(): StreakState?

    @Upsert
    suspend fun upsert(state: StreakState)
}

@Dao
interface RecapDao {
    @Query("SELECT * FROM recaps WHERE bookId = :bookId ORDER BY generatedAt DESC LIMIT 1")
    suspend fun getLatest(bookId: Long): Recap?

    @Insert
    suspend fun insert(recap: Recap): Long

    @Query("DELETE FROM recaps WHERE bookId = :bookId")
    suspend fun clearForBook(bookId: Long)
}

@Dao
interface HighlightDao {
    @Query("SELECT * FROM highlights WHERE bookId = :bookId AND page = :page ORDER BY createdAt")
    fun observeForPage(bookId: Long, page: Int): Flow<List<Highlight>>

    // Used by the bottom sheet, so it refreshes when a row is deleted.
    @Query("SELECT * FROM highlights WHERE bookId = :bookId ORDER BY page, createdAt")
    fun observeForBook(bookId: Long): Flow<List<Highlight>>

    @Query("SELECT * FROM highlights WHERE bookId = :bookId ORDER BY page, createdAt")
    suspend fun getForBook(bookId: Long): List<Highlight>

    @Insert
    suspend fun insert(highlight: Highlight): Long

    @Update
    suspend fun update(highlight: Highlight)

    @Query("DELETE FROM highlights WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM highlights WHERE bookId = :bookId")
    suspend fun clearForBook(bookId: Long)
}

@Dao
interface TextNoteDao {
    @Query("SELECT * FROM text_notes WHERE bookId = :bookId AND page = :page ORDER BY createdAt")
    fun observeForPage(bookId: Long, page: Int): Flow<List<TextNote>>

    @Query("SELECT * FROM text_notes WHERE bookId = :bookId ORDER BY page, createdAt")
    fun observeForBook(bookId: Long): Flow<List<TextNote>>

    @Query("SELECT * FROM text_notes WHERE bookId = :bookId ORDER BY page, createdAt")
    suspend fun getForBook(bookId: Long): List<TextNote>

    @Insert
    suspend fun insert(note: TextNote): Long

    @Update
    suspend fun update(note: TextNote)

    @Query("DELETE FROM text_notes WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM text_notes WHERE bookId = :bookId")
    suspend fun clearForBook(bookId: Long)
}

@Dao
interface FreeTextBoxDao {
    @Query("SELECT * FROM free_text_boxes WHERE bookId = :bookId AND page = :page ORDER BY createdAt")
    fun observeForPage(bookId: Long, page: Int): Flow<List<FreeTextBox>>

    @Query("SELECT * FROM free_text_boxes WHERE bookId = :bookId ORDER BY page, createdAt")
    fun observeForBook(bookId: Long): Flow<List<FreeTextBox>>

    @Query("SELECT * FROM free_text_boxes WHERE bookId = :bookId ORDER BY page, createdAt")
    suspend fun getForBook(bookId: Long): List<FreeTextBox>

    @Insert
    suspend fun insert(box: FreeTextBox): Long

    @Update
    suspend fun update(box: FreeTextBox)

    @Query("DELETE FROM free_text_boxes WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM free_text_boxes WHERE bookId = :bookId")
    suspend fun clearForBook(bookId: Long)
}

@Dao
interface PenStrokeDao {
    @Query("SELECT * FROM pen_strokes WHERE bookId = :bookId AND page = :page ORDER BY createdAt")
    fun observeForPage(bookId: Long, page: Int): Flow<List<PenStroke>>

    @Query("SELECT * FROM pen_strokes WHERE bookId = :bookId ORDER BY page, createdAt")
    fun observeForBook(bookId: Long): Flow<List<PenStroke>>

    @Query("SELECT * FROM pen_strokes WHERE bookId = :bookId ORDER BY page, createdAt")
    suspend fun getForBook(bookId: Long): List<PenStroke>

    @Insert
    suspend fun insert(stroke: PenStroke): Long

    @Query("DELETE FROM pen_strokes WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM pen_strokes WHERE bookId = :bookId AND page = :page")
    suspend fun deleteForPage(bookId: Long, page: Int)

    @Query("DELETE FROM pen_strokes WHERE bookId = :bookId")
    suspend fun clearForBook(bookId: Long)
}
