package page.nostos.app.ui.components

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext

/** Reads the system animator duration scale safely; 0 means motion is off. */
private fun animatorDurationScale(context: android.content.Context): Float =
    runCatching {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        )
    }.getOrDefault(1f)

/**
 * Watches the system animator scale; true means motion should be reduced.
 * Missing or unreadable settings default to false, so tests and previews keep motion.
 */
@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    var reduced by remember { mutableStateOf(animatorDurationScale(context) == 0f) }
    DisposableEffect(context) {
        val resolver = context.contentResolver
        val observer =
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    reduced = animatorDurationScale(context) == 0f
                }
            }
        val registered =
            runCatching {
                resolver.registerContentObserver(
                    Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
                    false,
                    observer,
                )
            }.isSuccess
        onDispose {
            if (registered) runCatching { resolver.unregisterContentObserver(observer) }
        }
    }
    return reduced
}

/** Motion durations for quiet screen changes; zero when motion is reduced. */
private const val SCREEN_FADE_OUT_MILLIS = 80
private const val SCREEN_FADE_IN_MILLIS = 160
private const val SCREEN_SLIDE_MILLIS = SCREEN_FADE_OUT_MILLIS + SCREEN_FADE_IN_MILLIS

/** A page travels a short part of the width, so the move reads as depth and not as a swipe. */
private const val SCREEN_SLIDE_DIVISOR = 10

/**
 * Screen transitions: forward pages come in from the end side, back returns the page to it.
 * One page fades out before the other fades in, so a held back gesture never shows two texts
 * on top of each other.
 * The predictive back gesture seeks the same pop pair, so the page is fully faded when it is
 * removed. NavHost's own default shrinks the page and then drops it in one frame.
 */
object ScreenMotion {
    fun enter(reduced: Boolean): EnterTransition =
        if (reduced) {
            EnterTransition.None
        } else {
            fadeIn(tween(SCREEN_FADE_IN_MILLIS, delayMillis = SCREEN_FADE_OUT_MILLIS)) +
                slideIn(fromEnd = true)
        }

    fun exit(reduced: Boolean): ExitTransition =
        if (reduced) ExitTransition.None else fadeOut(tween(SCREEN_FADE_OUT_MILLIS)) + slideOut(toEnd = false)

    fun popEnter(reduced: Boolean): EnterTransition =
        if (reduced) {
            EnterTransition.None
        } else {
            fadeIn(tween(SCREEN_FADE_IN_MILLIS, delayMillis = SCREEN_FADE_OUT_MILLIS)) +
                slideIn(fromEnd = false)
        }

    fun popExit(reduced: Boolean): ExitTransition =
        if (reduced) ExitTransition.None else fadeOut(tween(SCREEN_FADE_OUT_MILLIS)) + slideOut(toEnd = true)

    fun barEnter(reduced: Boolean): EnterTransition =
        if (reduced) {
            EnterTransition.None
        } else {
            fadeIn(tween(SCREEN_FADE_IN_MILLIS)) + expandVertically(tween(SCREEN_SLIDE_MILLIS), Alignment.Top)
        }

    fun barExit(reduced: Boolean): ExitTransition =
        if (reduced) {
            ExitTransition.None
        } else {
            fadeOut(tween(SCREEN_FADE_OUT_MILLIS)) + shrinkVertically(tween(SCREEN_SLIDE_MILLIS), Alignment.Top)
        }

    private fun slideIn(fromEnd: Boolean) = slideInHorizontally(tween(SCREEN_SLIDE_MILLIS)) { width -> offset(width, fromEnd) }

    private fun slideOut(toEnd: Boolean) = slideOutHorizontally(tween(SCREEN_SLIDE_MILLIS)) { width -> offset(width, toEnd) }

    private fun offset(
        width: Int,
        end: Boolean,
    ): Int = if (end) width / SCREEN_SLIDE_DIVISOR else -width / SCREEN_SLIDE_DIVISOR
}

/** True when the system asks apps to reduce or turn off motion. */
val LocalReducedMotion = staticCompositionLocalOf { false }

/** The shared transition together with the destination's visibility scope. */
@OptIn(ExperimentalSharedTransitionApi::class)
data class CoverSharedTransition(
    val scope: SharedTransitionScope,
    val visibility: AnimatedVisibilityScope,
)

@OptIn(ExperimentalSharedTransitionApi::class)
val LocalCoverSharedTransition = staticCompositionLocalOf<CoverSharedTransition?> { null }

/**
 * Links a cover on a grid or desk to the same book's cover on its page.
 * With reduced motion the modifier does nothing, so the change is a plain cut.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.sharedCover(key: String): Modifier {
    if (LocalReducedMotion.current) return this
    val transition = LocalCoverSharedTransition.current ?: return this
    return with(transition.scope) {
        this@sharedCover.sharedElement(
            sharedContentState = rememberSharedContentState(key = key),
            animatedVisibilityScope = transition.visibility,
        )
    }
}
