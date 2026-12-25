package page.nostos.app.readaloud

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager

/**
 * Audio focus for read aloud: held while reading and released when paused or
 * stopped. Every loss (a phone call, another player starting, headphones
 * unplugged) pauses the session.
 */
class ReadAloudAudioFocus(
    context: Context,
    private val onLost: () -> Unit,
) {
    private val audioManager = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val listener =
        AudioManager.OnAudioFocusChangeListener { change ->
            when (change) {
                AudioManager.AUDIOFOCUS_LOSS,
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK,
                -> {
                    held = false
                    request = null
                    onLost()
                }
            }
        }
    private var request: AudioFocusRequest? = null
    private var held = false

    /** Requests media focus for speech; true when it was granted. */
    fun acquire(): Boolean {
        val manager = audioManager ?: return false
        if (held) return true
        val attributes =
            AudioAttributes
                .Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        val focusRequest =
            AudioFocusRequest
                .Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attributes)
                .setWillPauseWhenDucked(true)
                .setAcceptsDelayedFocusGain(false)
                .setOnAudioFocusChangeListener(listener)
                .build()
        val result = manager.requestAudioFocus(focusRequest)
        held = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        if (held) request = focusRequest
        return held
    }

    /** Releases focus when paused or stopped. */
    fun abandon() {
        if (!held) return
        held = false
        val current = request
        request = null
        if (current != null) audioManager?.abandonAudioFocusRequest(current)
    }
}
