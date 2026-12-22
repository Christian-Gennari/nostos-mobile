package page.nostos.app.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import page.nostos.app.ui.theme.ThemeMode

/** The appearance choice, kept in private preferences. Not sensitive. */
class ThemeStore(
    context: Context,
) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val mutableMode = MutableStateFlow(ThemeMode.fromStorage(prefs.getString(KEY_THEME, null)))
    val themeMode: StateFlow<ThemeMode> = mutableMode.asStateFlow()

    fun setTheme(mode: ThemeMode) {
        prefs.edit { putString(KEY_THEME, mode.storageValue) }
        mutableMode.value = mode
    }

    private companion object {
        const val PREFS_NAME = "nostos_preferences"
        const val KEY_THEME = "theme"
    }
}
