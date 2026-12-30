package page.nostos.app.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import page.nostos.shared.repository.AudioDefaults
import page.nostos.shared.repository.AudioPlaybackMath

/** Per-book playback speed and the device's skip button lengths. */
interface PlaybackPreferencesStore {
    /** The saved speed for [bookId], or null when the book was never played with a custom speed. */
    fun speedFor(bookId: String): Float?

    /** Saves the speed for [bookId]. */
    fun setSpeed(
        bookId: String,
        speed: Float,
    )

    /** The speed the listener last chose on this phone, for a book that has none of its own yet. */
    fun lastChosenSpeed(): Float?

    fun setLastChosenSpeed(speed: Float)

    /** Seconds skipped backward by the player's back button. */
    val skipBackwardSeconds: StateFlow<Int>

    /** Seconds skipped forward by the player's forward button. */
    val skipForwardSeconds: StateFlow<Int>

    fun setSkipBackwardSeconds(seconds: Int)

    fun setSkipForwardSeconds(seconds: Int)
}

/** Remembers playback choices in private preferences, never synced to a server. */
class SharedPrefsPlaybackPreferencesStore(
    context: Context,
) : PlaybackPreferencesStore {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val mutableSkipBack = MutableStateFlow(readSkip(KEY_SKIP_BACKWARD))
    private val mutableSkipForward = MutableStateFlow(readSkip(KEY_SKIP_FORWARD))

    override fun speedFor(bookId: String): Float? {
        if (!prefs.contains(speedKey(bookId))) return null
        val stored = prefs.getFloat(speedKey(bookId), 1.0f)
        return AudioPlaybackMath.clampSpeed(stored)
    }

    override fun setSpeed(
        bookId: String,
        speed: Float,
    ) {
        prefs.edit { putFloat(speedKey(bookId), AudioPlaybackMath.clampSpeed(speed)) }
    }

    override fun lastChosenSpeed(): Float? =
        if (prefs.contains(KEY_LAST_SPEED)) AudioPlaybackMath.clampSpeed(prefs.getFloat(KEY_LAST_SPEED, 1.0f)) else null

    override fun setLastChosenSpeed(speed: Float) {
        prefs.edit { putFloat(KEY_LAST_SPEED, AudioPlaybackMath.clampSpeed(speed)) }
    }

    override val skipBackwardSeconds: StateFlow<Int> = mutableSkipBack.asStateFlow()

    override val skipForwardSeconds: StateFlow<Int> = mutableSkipForward.asStateFlow()

    override fun setSkipBackwardSeconds(seconds: Int) {
        val value = normalizeSkip(seconds)
        prefs.edit { putInt(KEY_SKIP_BACKWARD, value) }
        mutableSkipBack.value = value
    }

    override fun setSkipForwardSeconds(seconds: Int) {
        val value = normalizeSkip(seconds)
        prefs.edit { putInt(KEY_SKIP_FORWARD, value) }
        mutableSkipForward.value = value
    }

    private fun readSkip(key: String): Int = normalizeSkip(prefs.getInt(key, DEFAULT_SKIP_SECONDS))

    private fun normalizeSkip(seconds: Int): Int = AudioDefaults.SKIP_OPTIONS_SECONDS.firstOrNull { it == seconds } ?: DEFAULT_SKIP_SECONDS

    private fun speedKey(bookId: String): String = "$KEY_SPEED_PREFIX$bookId"

    companion object {
        const val PREFS_NAME = "nostos_playback"
        const val KEY_SKIP_BACKWARD = "skip_backward_seconds"
        const val KEY_SKIP_FORWARD = "skip_forward_seconds"
        const val KEY_LAST_SPEED = "last_speed"
        const val KEY_SPEED_PREFIX = "speed_"
        const val DEFAULT_SKIP_SECONDS = 30
    }
}
