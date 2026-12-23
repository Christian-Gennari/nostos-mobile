package page.nostos.app.ui.components

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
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
const val SCREEN_FADE_IN_MILLIS = 200
const val SCREEN_FADE_OUT_MILLIS = 160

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
