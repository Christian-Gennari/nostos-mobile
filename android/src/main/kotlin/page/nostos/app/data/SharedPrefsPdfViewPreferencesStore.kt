package page.nostos.app.data

import android.content.Context
import androidx.core.content.edit
import page.nostos.app.ui.reader.pdf.PdfScrollMode
import page.nostos.app.ui.reader.pdf.PdfViewPreferences
import page.nostos.app.ui.reader.pdf.PdfViewPreferencesStore
import page.nostos.app.ui.reader.pdf.PdfZoom

/** Keeps PDF rotation, zoom, reading mode and page colours per book in private preferences. */
class SharedPrefsPdfViewPreferencesStore(
    context: Context,
) : PdfViewPreferencesStore {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun load(bookId: String): PdfViewPreferences {
        val key = keyPrefix(bookId)
        return PdfViewPreferences(
            rotation = PdfViewPreferences.normaliseRotation(prefs.getInt(key + KEY_ROTATION, 0)),
            zoom = PdfZoom.fromStorage(prefs.getString(key + KEY_ZOOM, null)),
            scrollMode = PdfScrollMode.fromStorage(prefs.getString(key + KEY_SCROLL_MODE, null)),
            pageInverted =
                if (prefs.contains(key + KEY_PAGE_INVERTED)) {
                    prefs.getBoolean(key + KEY_PAGE_INVERTED, true)
                } else {
                    null
                },
        )
    }

    override fun save(
        bookId: String,
        preferences: PdfViewPreferences,
    ) {
        val key = keyPrefix(bookId)
        prefs.edit {
            putInt(key + KEY_ROTATION, PdfViewPreferences.normaliseRotation(preferences.rotation))
            putString(key + KEY_ZOOM, preferences.zoom.storageValue)
            putString(key + KEY_SCROLL_MODE, preferences.scrollMode.storageValue)
            preferences.pageInverted?.let { putBoolean(key + KEY_PAGE_INVERTED, it) }
                ?: remove(key + KEY_PAGE_INVERTED)
        }
    }

    private fun keyPrefix(bookId: String): String = "$bookId:"

    private companion object {
        const val PREFS_NAME = "nostos_pdf_view_preferences"
        const val KEY_ROTATION = "rotation"
        const val KEY_ZOOM = "zoom"
        const val KEY_SCROLL_MODE = "scroll_mode"
        const val KEY_PAGE_INVERTED = "page_inverted"
    }
}
