package dev.nitika.readstreak.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class DictionaryEntry(
    val word: String,
    val pos: String?,
    val definitions: List<String>
)

/**
 * Read-only offline dictionary. Expects `assets/dictionary.db` with:
 *   CREATE TABLE words (word TEXT PRIMARY KEY, pos TEXT, definition TEXT);
 * Multiple rows per word are accepted (up to two definitions are returned).
 * If the asset is missing or the schema doesn't match, lookup returns null
 * and [isAvailable] is false — the reader shows a fallback message.
 */
object DictionaryRepository {

    private val lock = Any()
    private var database: SQLiteDatabase? = null
    private var unavailable: Boolean = false

    /** First token, lowercased, with surrounding punctuation removed. */
    fun normalizeWord(raw: String): String {
        val token = raw.trim().split(Regex("\\s+")).firstOrNull().orEmpty()
        return token
            .trim { !it.isLetterOrDigit() && it != '\'' && it != '-' }
            .lowercase()
    }

    suspend fun isAvailable(context: Context): Boolean = withContext(Dispatchers.IO) {
        open(context.applicationContext) != null
    }

    suspend fun lookup(context: Context, word: String): DictionaryEntry? =
        withContext(Dispatchers.IO) {
            val key = normalizeWord(word)
            if (key.isEmpty()) return@withContext null
            val db = open(context.applicationContext) ?: return@withContext null
            try {
                db.rawQuery(
                    "SELECT word, pos, definition FROM words " +
                            "WHERE word = ? COLLATE NOCASE LIMIT 2",
                    arrayOf(key)
                ).use { cursor ->
                    val definitions = ArrayList<String>(2)
                    var pos: String? = null
                    while (cursor.moveToNext() && definitions.size < 2) {
                        if (pos == null && !cursor.isNull(1)) {
                            pos = cursor.getString(1)?.trim()?.takeIf { it.isNotEmpty() }
                        }
                        if (!cursor.isNull(2)) {
                            val definition = cursor.getString(2)?.trim().orEmpty()
                            if (definition.isNotEmpty()) definitions.add(definition)
                        }
                    }
                    if (definitions.isEmpty()) null
                    else DictionaryEntry(word = key, pos = pos, definitions = definitions)
                }
            } catch (t: Throwable) {
                val message = t.message.orEmpty()
                if (message.contains("no such table", ignoreCase = true) ||
                    message.contains("no such column", ignoreCase = true)
                ) {
                    synchronized(lock) { unavailable = true }
                }
                null
            }
        }

    private fun open(context: Context): SQLiteDatabase? {
        synchronized(lock) {
            if (unavailable) return null
            database?.takeIf { it.isOpen }?.let { return it }
            val dest = File(context.noBackupFilesDir, "dictionary.db")
            if (!dest.exists() || dest.length() == 0L) {
                if (!copyAsset(context, dest)) {
                    unavailable = true
                    return null
                }
            }
            return try {
                SQLiteDatabase.openDatabase(
                    dest.absolutePath,
                    null,
                    SQLiteDatabase.OPEN_READONLY
                ).also { database = it }
            } catch (t: Throwable) {
                unavailable = true
                null
            }
        }
    }

    private fun copyAsset(context: Context, dest: File): Boolean {
        return try {
            context.assets.open("dictionary.db").use { input ->
                dest.parentFile?.mkdirs()
                val tmp = File(dest.parentFile, "dictionary.db.tmp")
                tmp.outputStream().use { output -> input.copyTo(output) }
                if (tmp.length() == 0L) {
                    tmp.delete()
                    false
                } else {
                    if (dest.exists()) dest.delete()
                    if (!tmp.renameTo(dest)) {
                        tmp.copyTo(dest, overwrite = true)
                        tmp.delete()
                    }
                    dest.length() > 0L
                }
            }
        } catch (t: Throwable) {
            false
        }
    }
}
