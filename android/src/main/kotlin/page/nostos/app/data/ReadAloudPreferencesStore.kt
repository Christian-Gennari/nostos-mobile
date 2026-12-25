package page.nostos.app.data

import android.content.Context
import androidx.core.content.edit
import page.nostos.app.readaloud.READ_ALOUD_RATES

/** The voice choice ('device' or a server voice id) and speed read aloud remembers on this phone. */
interface ReadAloudPreferencesStore {
    /** The stored voice choice, or null when none was chosen yet. */
    fun voice(): String?

    fun setVoice(choice: String)

    /** The stored speed, normalised to one read aloud offers. */
    fun rate(): Double

    fun setRate(rate: Double)
}

/**
 * Remembers voice and speed in private preferences, never synced to a server.
 * The speed rule follows the web: a stored speed above the fastest offered
 * (2x once was) becomes the fastest, and anything unknown becomes 1x.
 */
class SharedPrefsReadAloudPreferencesStore(
    context: Context,
) : ReadAloudPreferencesStore {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun voice(): String? = prefs.getString(KEY_VOICE, null)?.takeIf { it.isNotBlank() }

    override fun setVoice(choice: String) {
        prefs.edit { putString(KEY_VOICE, choice) }
    }

    override fun rate(): Double = normaliseRate(prefs.getString(KEY_RATE, null)?.toDoubleOrNull())

    override fun setRate(rate: Double) {
        prefs.edit { putString(KEY_RATE, rate.toString()) }
    }

    companion object {
        const val PREFS_NAME = "nostos_read_aloud"
        const val KEY_VOICE = "voice"
        const val KEY_RATE = "rate"

        /** Same rule as the web's `readStoredRate`. */
        fun normaliseRate(stored: Double?): Double {
            if (stored == null || !stored.isFinite()) return 1.0
            val fastest = READ_ALOUD_RATES.last()
            if (stored > fastest) return fastest
            return if (stored in READ_ALOUD_RATES) stored else 1.0
        }
    }
}
