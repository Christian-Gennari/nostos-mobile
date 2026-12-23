package page.nostos.app.ui.reader

import android.view.KeyEvent

/** A page turn triggered by a hardware key. */
enum class ReaderPageTurn {
    Previous,
    Next,
}

/**
 * Maps volume keys to page turns only when the person enabled the setting.
 * Volume up goes back, volume down goes forward.
 */
fun pageTurnForVolumeKey(
    keyCode: Int,
    enabled: Boolean,
): ReaderPageTurn? {
    if (!enabled) return null
    return when (keyCode) {
        KeyEvent.KEYCODE_VOLUME_UP -> ReaderPageTurn.Previous
        KeyEvent.KEYCODE_VOLUME_DOWN -> ReaderPageTurn.Next
        else -> null
    }
}
