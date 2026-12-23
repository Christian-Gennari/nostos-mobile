package page.nostos.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosTheme

private const val PROGRESS_ANIMATION_MILLIS = 220

/**
 * A calm, rounded progress bar with no trailing stop dot or track gap.
 * The fill eases to each new value; reduced motion snaps straight to it.
 */
@Composable
fun NostosProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    val reducedMotion = LocalReducedMotion.current
    val target = progress.coerceIn(0f, 1f)
    val animated by
        animateFloatAsState(
            targetValue = target,
            animationSpec = tween(durationMillis = PROGRESS_ANIMATION_MILLIS),
            label = "nostosProgress",
        )
    val shown = if (reducedMotion) target else animated
    LinearProgressIndicator(
        progress = { shown },
        modifier = modifier.fillMaxWidth().height(NostosSizes.progressTrack),
        color = colors.primary,
        trackColor = colors.border,
        strokeCap = StrokeCap.Round,
        gapSize = 0.dp,
        drawStopIndicator = {},
    )
}

/** An indeterminate progress bar with the same calm track and no stop dot. */
@Composable
fun NostosProgressBar(modifier: Modifier = Modifier) {
    val colors = NostosTheme.colors
    LinearProgressIndicator(
        modifier = modifier.fillMaxWidth().height(NostosSizes.progressTrack),
        color = colors.primary,
        trackColor = colors.border,
        strokeCap = StrokeCap.Round,
        gapSize = 0.dp,
    )
}
