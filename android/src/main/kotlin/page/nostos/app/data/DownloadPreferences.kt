package page.nostos.app.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The phone's download preferences, never synced to a server. */
interface DownloadPreferences {
    /** True when downloads wait for an unmetered (Wi-Fi) connection; defaults to true. */
    val wifiOnly: StateFlow<Boolean>

    fun setWifiOnly(enabled: Boolean)
}

/** Remembers Wi-Fi-only downloads in private preferences. */
class SharedPrefsDownloadPreferences(
    context: Context,
) : DownloadPreferences {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val mutableWifiOnly = MutableStateFlow(prefs.getBoolean(KEY_WIFI_ONLY, true))

    override val wifiOnly: StateFlow<Boolean> = mutableWifiOnly.asStateFlow()

    override fun setWifiOnly(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_WIFI_ONLY, enabled) }
        mutableWifiOnly.value = enabled
    }

    companion object {
        const val PREFS_NAME = "nostos_preferences"
        const val KEY_WIFI_ONLY = "downloads_wifi_only"
    }
}
