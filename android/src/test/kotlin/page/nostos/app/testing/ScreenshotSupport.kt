package page.nostos.app.testing

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import page.nostos.app.ui.components.LocalCoverImageProvider
import page.nostos.app.ui.components.LocalReducedMotion
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.ThemeMode

/** Wraps a screen for a screenshot with the test cover art and a chosen theme/scale. */
@Composable
fun TestScreenshotSurface(
    themeMode: ThemeMode = ThemeMode.Light,
    fontScale: Float = 1f,
    reducedMotion: Boolean = false,
    content: @Composable () -> Unit,
) {
    val baseDensity = LocalDensity.current
    val coverProvider = remember { TestCoverImageProvider() }
    CompositionLocalProvider(
        LocalDensity provides Density(baseDensity.density, fontScale = fontScale),
        LocalCoverImageProvider provides coverProvider,
        LocalReducedMotion provides reducedMotion,
    ) {
        NostosTheme(themeMode = themeMode) {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(NostosTheme.colors.background),
            ) {
                content()
            }
        }
    }
}
