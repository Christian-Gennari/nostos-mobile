package page.nostos.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf

/** The appearance chosen in Settings. */
enum class ThemeMode(
    val storageValue: String,
) {
    System("system"),
    Light("light"),
    Sepia("sepia"),
    Mist("mist"),
    Study("study"),
    Dark("dark"),
    TrueBlack("true_black"),
    ;

    companion object {
        fun fromStorage(value: String?): ThemeMode =
            when (value?.trim()?.lowercase()) {
                "light" -> Light
                "sepia", "paper" -> Sepia
                "mist" -> Mist
                "study" -> Study
                "dark" -> Dark
                "true_black", "trueblack" -> TrueBlack
                else -> System
            }
    }
}

private val LocalNostosColors = staticCompositionLocalOf { LightNostosColors }

/**
 * The Nostos theme.
 *
 * Dynamic colour is deliberately off: a book cover and the paper set the tone.
 */
@Composable
fun NostosTheme(
    themeMode: ThemeMode = ThemeMode.System,
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colors =
        when (themeMode) {
            ThemeMode.System -> if (darkTheme) DarkNostosColors else LightNostosColors
            ThemeMode.Light -> LightNostosColors
            ThemeMode.Sepia -> SepiaNostosColors
            ThemeMode.Mist -> MistNostosColors
            ThemeMode.Study -> StudyNostosColors
            ThemeMode.Dark -> DarkNostosColors
            ThemeMode.TrueBlack -> TrueBlackNostosColors
        }
    CompositionLocalProvider(LocalNostosColors provides colors) {
        MaterialTheme(
            colorScheme = colors.toColorScheme(),
            typography = NostosTypography,
            content = content,
        )
    }
}

/** Whether [themeMode] draws a dark surface. */
fun ThemeMode.isDark(darkTheme: Boolean): Boolean =
    when (this) {
        ThemeMode.System -> darkTheme
        ThemeMode.Light, ThemeMode.Sepia -> false
        ThemeMode.Mist, ThemeMode.Study, ThemeMode.Dark, ThemeMode.TrueBlack -> true
    }

/** Whether the current [themeMode] draws a dark surface under the system setting. */
@Composable
fun ThemeMode.isDark(): Boolean = isDark(isSystemInDarkTheme())

/** The theme tokens of the current theme. */
object NostosTheme {
    val colors: NostosColors
        @Composable
        @ReadOnlyComposable
        get() = LocalNostosColors.current
}

private fun NostosColors.toColorScheme(): ColorScheme {
    val scheme = if (isLight) lightColorScheme() else darkColorScheme()
    return scheme.copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = surfaceAlt,
        onPrimaryContainer = text,
        secondary = text,
        onSecondary = onPrimary,
        secondaryContainer = surfaceAlt,
        onSecondaryContainer = text,
        tertiary = text,
        onTertiary = surface,
        tertiaryContainer = surfaceAlt,
        onTertiaryContainer = text,
        background = background,
        onBackground = text,
        surface = surface,
        onSurface = text,
        surfaceVariant = surfaceAlt,
        onSurfaceVariant = muted,
        surfaceTint = primary,
        surfaceBright = surface,
        surfaceDim = background,
        surfaceContainer = surface,
        surfaceContainerLow = background,
        surfaceContainerHigh = surfaceAlt,
        surfaceContainerHighest = surfaceAlt,
        surfaceContainerLowest = surface,
        outline = border,
        outlineVariant = border,
        inverseSurface = text,
        inverseOnSurface = surface,
        inversePrimary = primary,
    )
}
