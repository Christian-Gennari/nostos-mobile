package page.nostos.app.data

import android.content.Context
import androidx.core.content.edit
import page.nostos.app.ui.reader.ReaderPageMode
import page.nostos.app.ui.reader.ReaderPreferences
import page.nostos.app.ui.reader.ReaderTheme
import page.nostos.app.ui.reader.ReaderTypeface

/** Local storage for [ReaderPreferences]; never synced to a server. */
interface ReaderPreferencesStore {
    fun load(): ReaderPreferences

    fun save(preferences: ReaderPreferences)
}

/** Remembers typography, theme, page flow and volume-key turns in private preferences. */
class SharedPrefsReaderPreferencesStore(
    context: Context,
) : ReaderPreferencesStore {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun load(): ReaderPreferences =
        ReaderPreferences(
            pageMode = ReaderPageMode.fromStorage(prefs.getString(KEY_PAGE_MODE, null)),
            theme = ReaderTheme.fromStorage(prefs.getString(KEY_THEME, null)),
            typeface = ReaderTypeface.fromStorage(prefs.getString(KEY_TYPEFACE, null)),
            fontSize = prefs.getString(KEY_FONT_SIZE, null)?.toDoubleOrNull() ?: ReaderPreferences().fontSize,
            lineHeight = prefs.getString(KEY_LINE_HEIGHT, null)?.toDoubleOrNull() ?: ReaderPreferences().lineHeight,
            margins = prefs.getString(KEY_MARGINS, null)?.toDoubleOrNull() ?: ReaderPreferences().margins,
            volumeKeysTurnPages = prefs.getBoolean(KEY_VOLUME_KEYS, false),
        )

    override fun save(preferences: ReaderPreferences) {
        prefs.edit {
            putString(KEY_PAGE_MODE, preferences.pageMode.storageValue)
            putString(KEY_THEME, preferences.theme.storageValue)
            putString(KEY_TYPEFACE, preferences.typeface.storageValue)
            putString(KEY_FONT_SIZE, preferences.fontSize.toString())
            putString(KEY_LINE_HEIGHT, preferences.lineHeight.toString())
            putString(KEY_MARGINS, preferences.margins.toString())
            putBoolean(KEY_VOLUME_KEYS, preferences.volumeKeysTurnPages)
        }
    }

    private companion object {
        const val PREFS_NAME = "nostos_reader_preferences"
        const val KEY_PAGE_MODE = "reader_page_mode"
        const val KEY_THEME = "reader_theme"
        const val KEY_TYPEFACE = "reader_typeface"
        const val KEY_FONT_SIZE = "reader_font_size"
        const val KEY_LINE_HEIGHT = "reader_line_height"
        const val KEY_MARGINS = "reader_margins"
        const val KEY_VOLUME_KEYS = "reader_volume_keys"
    }
}
