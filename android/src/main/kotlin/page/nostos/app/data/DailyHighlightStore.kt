package page.nostos.app.data

import android.content.Context
import androidx.core.content.edit

/**
 * Remembers one highlight choice for a local calendar day, so the desk shows
 * the same quote all day. Kept only on this phone.
 */
interface DailyHighlightStore {
    fun chosenId(dayKey: String): String?

    fun remember(
        dayKey: String,
        id: String,
    )
}

/** Saves the daily highlight choice in private preferences. */
class SharedPrefsDailyHighlightStore(
    context: Context,
) : DailyHighlightStore {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun chosenId(dayKey: String): String? {
        if (prefs.getString(KEY_DAY, null) != dayKey) return null
        return prefs.getString(KEY_ID, null)?.takeIf { it.isNotBlank() }
    }

    override fun remember(
        dayKey: String,
        id: String,
    ) {
        prefs.edit {
            putString(KEY_DAY, dayKey)
            putString(KEY_ID, id)
        }
    }

    private companion object {
        const val PREFS_NAME = "nostos_preferences"
        const val KEY_DAY = "daily_highlight_day"
        const val KEY_ID = "daily_highlight_id"
    }
}
