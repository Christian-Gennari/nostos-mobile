package page.nostos.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback

/**
 * Small tactile ticks that confirm choices and actions.
 * Every call is a safe no-op when reduced motion is on or haptics are unavailable.
 */
@Immutable
class NostosHaptics internal constructor(
    private val feedback: HapticFeedback,
    private val enabled: Boolean,
) {
    /** A light tick for selecting a chip, switch, swatch or view. */
    fun tapSelection() {
        if (!enabled) return
        runCatching { feedback.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
    }

    /** A clear tick for saving, favouriting or deleting with undo. */
    fun confirmAction() {
        if (!enabled) return
        runCatching { feedback.performHapticFeedback(HapticFeedbackType.LongPress) }
    }
}

@Composable
fun rememberNostosHaptics(): NostosHaptics {
    val feedback = LocalHapticFeedback.current
    val enabled = !LocalReducedMotion.current
    return remember(feedback, enabled) { NostosHaptics(feedback, enabled) }
}
