package page.nostos.app.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import page.nostos.app.ui.reader.PassageMark
import page.nostos.app.ui.reader.PassageMarkStore

/** Remembers the open passage mark per book in private preferences. */
class SharedPrefsPassageMarkStore(
    context: Context,
) : PassageMarkStore {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    override fun read(bookId: String): PassageMark? {
        val raw = prefs.getString(bookId, null)?.takeIf { it.isNotBlank() } ?: return null
        val mark =
            runCatching { json.decodeFromString<PassageMark>(raw) }.getOrNull() ?: return null
        return mark.takeIf { it.isValid }
    }

    override fun write(
        bookId: String,
        mark: PassageMark?,
    ) {
        prefs.edit {
            if (mark != null && mark.isValid) {
                putString(bookId, json.encodeToString(mark))
            } else {
                remove(bookId)
            }
        }
    }

    private companion object {
        const val PREFS_NAME = "nostos_reader_passage_marks"
    }
}
