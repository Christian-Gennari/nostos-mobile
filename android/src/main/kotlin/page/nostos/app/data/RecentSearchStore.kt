package page.nostos.app.data

import android.content.Context
import androidx.core.content.edit
import org.json.JSONArray

/** Recent search words, kept only on this phone. */
interface RecentSearchStore {
    fun load(): List<String>

    fun add(query: String): List<String>

    fun clear()
}

/** Stores recent searches newest first in private preferences. */
class SharedPrefsRecentSearchStore(
    context: Context,
) : RecentSearchStore {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun load(): List<String> = decode(prefs.getString(KEY_SEARCHES, null))

    override fun add(query: String): List<String> {
        val updated = addRecent(load(), query)
        write(updated)
        return updated
    }

    override fun clear() {
        prefs.edit { remove(KEY_SEARCHES) }
    }

    private fun write(values: List<String>) {
        prefs.edit { putString(KEY_SEARCHES, JSONArray(values).toString()) }
    }

    private companion object {
        const val PREFS_NAME = "nostos_preferences"
        const val KEY_SEARCHES = "recent_searches"
        const val LIMIT = 8

        fun decode(raw: String?): List<String> {
            if (raw.isNullOrBlank()) return emptyList()
            return runCatching {
                val array = JSONArray(raw)
                (0 until array.length())
                    .mapNotNull { index -> array.optString(index).takeIf { it.isNotBlank() } }
            }.getOrDefault(emptyList())
        }

        fun addRecent(
            current: List<String>,
            query: String,
        ): List<String> {
            val text = query.trim()
            if (text.isEmpty()) return current
            return (listOf(text) + current.filterNot { it.equals(text, ignoreCase = true) }).take(LIMIT)
        }
    }
}

/** Adds [query] to a recent list, newest first, without duplicates. */
fun addRecentSearch(
    current: List<String>,
    query: String,
    limit: Int = 8,
): List<String> {
    val text = query.trim()
    if (text.isEmpty()) return current
    return (listOf(text) + current.filterNot { it.equals(text, ignoreCase = true) }).take(limit)
}
