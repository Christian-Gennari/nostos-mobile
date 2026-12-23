package page.nostos.app.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import kotlinx.coroutines.flow.catch
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosTheme

/** Width classes for phones, small tablets/foldables and large tablets. */
enum class AdaptiveWidthClass {
    Compact,
    Medium,
    Expanded,
}

const val MEDIUM_WIDTH_DP = 600
const val EXPANDED_WIDTH_DP = 840

fun adaptiveWidthClass(widthDp: Int): AdaptiveWidthClass =
    when {
        widthDp >= EXPANDED_WIDTH_DP -> AdaptiveWidthClass.Expanded
        widthDp >= MEDIUM_WIDTH_DP -> AdaptiveWidthClass.Medium
        else -> AdaptiveWidthClass.Compact
    }

/** The current window width class, updated on rotation and fold/unfold. */
@Composable
fun rememberAdaptiveWidthClass(): AdaptiveWidthClass {
    val widthPx = LocalWindowInfo.current.containerSize.width
    val widthDp = with(LocalDensity.current) { widthPx.toDp().value.toInt() }
    return adaptiveWidthClass(widthDp)
}

/** True on large tablets and unfolded book-posture foldables. */
@Composable
fun isExpandedLayout(): Boolean = rememberAdaptiveWidthClass() == AdaptiveWidthClass.Expanded

/** True when the navigation rail replaces the bottom bar. */
@Composable
fun usesNavigationRail(): Boolean = rememberAdaptiveWidthClass() != AdaptiveWidthClass.Compact

/** A centred reading measure that opens up on tablets without stretching. */
@Composable
fun adaptiveContentMaxWidth(): Dp =
    if (rememberAdaptiveWidthClass() == AdaptiveWidthClass.Compact) {
        NostosSizes.contentMaxWidth
    } else {
        NostosSizes.tabletContentMaxWidth
    }

/** Where a separating hinge or fold sits in the window. */
@Immutable
data class HingeInfo(
    val verticalSeparating: Boolean = false,
    val horizontalSeparating: Boolean = false,
    val centerFraction: Float = 0.5f,
    val gap: Dp = 0.dp,
)

val LocalHingeInfo = androidx.compose.runtime.staticCompositionLocalOf { HingeInfo() }

/**
 * Watches the real window for a separating fold. Tests, previews and plain
 * activities without a window are safe: any failure keeps the empty hinge.
 */
@Composable
fun rememberHingeInfo(): HingeInfo {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    var info by remember { mutableStateOf(HingeInfo()) }
    val flow =
        remember(activity) {
            activity?.let {
                runCatching { WindowInfoTracker.getOrCreate(it).windowLayoutInfo(it) }.getOrNull()
            }
        }
    if (activity != null && flow != null) {
        LaunchedEffect(activity, flow) {
            flow.catch { }.collect { layout ->
                info = hingeFromLayout(activity, layout.displayFeatures)
            }
        }
    }
    return info
}

private fun hingeFromLayout(
    activity: Activity,
    features: List<androidx.window.layout.DisplayFeature>,
): HingeInfo {
    val fold =
        features
            .filterIsInstance<FoldingFeature>()
            .firstOrNull { it.isSeparating }
            ?: return HingeInfo()
    val vertical = fold.orientation == FoldingFeature.Orientation.VERTICAL
    val density =
        activity.resources.displayMetrics.density
            .coerceAtLeast(1f)
    val bounds = fold.bounds
    val gap = if (vertical) bounds.width() / density else bounds.height() / density
    val decor = activity.window?.decorView
    val screenWidth =
        decor
            ?.width
            ?.takeIf { it > 0 }
            ?: activity.resources.displayMetrics.widthPixels
                .coerceAtLeast(1)
    val screenHeight =
        decor
            ?.height
            ?.takeIf { it > 0 }
            ?: activity.resources.displayMetrics.heightPixels
                .coerceAtLeast(1)
    val fraction =
        if (vertical) {
            (bounds.centerX().toFloat() / screenWidth).coerceIn(0.3f, 0.7f)
        } else {
            (bounds.centerY().toFloat() / screenHeight).coerceIn(0.3f, 0.7f)
        }
    return HingeInfo(
        verticalSeparating = vertical,
        horizontalSeparating = !vertical,
        centerFraction = fraction,
        gap = gap.coerceAtLeast(0f).dp,
    )
}

private tailrec fun Context.findActivity(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }

/**
 * Splits content into two calm panes with a hairline or a hinge gap between
 * them. The start and end slots keep independent scroll positions.
 */
@Composable
fun AdaptiveTwoPane(
    modifier: Modifier = Modifier,
    hinge: HingeInfo = rememberHingeInfo(),
    start: @Composable () -> Unit,
    end: @Composable () -> Unit,
) {
    val colors = NostosTheme.colors
    val separating = hinge.verticalSeparating || hinge.horizontalSeparating
    val startWeight =
        if (separating) {
            hinge.centerFraction.coerceIn(0.3f, 0.7f)
        } else {
            0.5f
        }
    val endWeight = 1f - startWeight
    if (hinge.horizontalSeparating) {
        Column(modifier = modifier.fillMaxSize().testTag("adaptive-two-pane")) {
            Box(
                modifier =
                    Modifier
                        .weight(startWeight)
                        .fillMaxWidth()
                        .testTag("two-pane-start"),
            ) {
                start()
            }
            if (hinge.gap > 0.dp) {
                Spacer(Modifier.height(hinge.gap).fillMaxWidth())
            } else {
                Box(
                    modifier =
                        Modifier
                            .height(1.dp)
                            .fillMaxWidth()
                            .background(colors.border),
                )
            }
            Box(
                modifier =
                    Modifier
                        .weight(endWeight)
                        .fillMaxWidth()
                        .testTag("two-pane-end"),
            ) {
                end()
            }
        }
    } else {
        Row(modifier = modifier.fillMaxSize().testTag("adaptive-two-pane")) {
            Box(
                modifier =
                    Modifier
                        .weight(startWeight)
                        .fillMaxHeight()
                        .testTag("two-pane-start"),
            ) {
                start()
            }
            if (hinge.verticalSeparating && hinge.gap > 0.dp) {
                Spacer(Modifier.width(hinge.gap).fillMaxHeight())
            } else {
                Box(
                    modifier =
                        Modifier
                            .width(1.dp)
                            .fillMaxHeight()
                            .background(colors.border),
                )
            }
            Box(
                modifier =
                    Modifier
                        .weight(endWeight)
                        .fillMaxHeight()
                        .testTag("two-pane-end"),
            ) {
                end()
            }
        }
    }
}
