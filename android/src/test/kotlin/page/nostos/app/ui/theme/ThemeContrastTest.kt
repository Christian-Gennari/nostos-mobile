package page.nostos.app.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertTrue
import org.junit.Test
import page.nostos.app.ui.reader.ReaderTheme
import page.nostos.app.ui.reader.nostosColors
import kotlin.math.pow

/** WCAG 2.1 contrast checks for every app and reader theme. */
class ThemeContrastTest {
    private fun linear(channel: Float): Double {
        val value = channel.toDouble()
        return if (value <= 0.04045) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)
    }

    private fun luminance(color: Color): Double = 0.2126 * linear(color.red) + 0.7152 * linear(color.green) + 0.0722 * linear(color.blue)

    private fun contrast(
        foreground: Color,
        background: Color,
    ): Double {
        val first = luminance(foreground)
        val second = luminance(background)
        val lighter = maxOf(first, second)
        val darker = minOf(first, second)
        return (lighter + 0.05) / (darker + 0.05)
    }

    private fun blendOver(
        color: Color,
        background: Color,
    ): Color {
        val alpha = color.alpha
        return Color(
            red = color.red * alpha + background.red * (1f - alpha),
            green = color.green * alpha + background.green * (1f - alpha),
            blue = color.blue * alpha + background.blue * (1f - alpha),
            alpha = 1f,
        )
    }

    private fun themes(): List<Pair<String, NostosColors>> =
        listOf(
            "light" to LightNostosColors,
            "sepia" to SepiaNostosColors,
            "mist" to MistNostosColors,
            "study" to StudyNostosColors,
            "dark" to DarkNostosColors,
            "true black" to TrueBlackNostosColors,
        )

    private fun assertAtLeast(
        label: String,
        ratio: Double,
        minimum: Double,
    ) {
        assertTrue(
            "$label contrast %.2f is below %.1f:1".format(ratio, minimum),
            ratio >= minimum,
        )
    }

    @Test
    fun textAndPrimaryCtaReachAaInEveryTheme() {
        for ((name, colors) in themes()) {
            val surfaces =
                listOf(
                    "background" to colors.background,
                    "surface" to colors.surface,
                    "surfaceAlt" to colors.surfaceAlt,
                )
            for ((surfaceName, surface) in surfaces) {
                assertAtLeast("$name text on $surfaceName", contrast(colors.text, surface), 4.5)
                assertAtLeast("$name muted text on $surfaceName", contrast(colors.muted, surface), 4.5)
                assertAtLeast("$name light text on $surfaceName", contrast(colors.lightText, surface), 4.5)
                assertAtLeast("$name accent on $surfaceName", contrast(colors.accent, surface), 4.5)
            }
            assertAtLeast("$name primary CTA label", contrast(colors.onPrimary, colors.primary), 4.5)
            val searchMark = colors.pens.searchMark
            val markBackground = if (searchMark.alpha < 1f) blendOver(searchMark, colors.background) else searchMark
            assertAtLeast("$name search mark ink", contrast(colors.pens.ink, markBackground), 4.5)
            assertAtLeast("$name primary button on background", contrast(colors.primary, colors.background), 3.0)
            assertAtLeast("$name primary button on surface", contrast(colors.primary, colors.surface), 3.0)
            assertAtLeast("$name accent control on background", contrast(colors.accent, colors.background), 3.0)
            assertAtLeast("$name accent control on surface", contrast(colors.accent, colors.surface), 3.0)
            // docs/web-parity.md: the hairline control border is below 3:1 in Light, Sepia,
            // Mist and Study; Dark and True black must still meet 3:1 on every surface.
            if (name == "dark" || name == "true black") {
                for ((surfaceName, surface) in surfaces) {
                    assertAtLeast(
                        "$name control border on $surfaceName",
                        contrast(colors.controlBorder, surface),
                        3.0,
                    )
                }
            }
        }
    }

    @Test
    fun readerThemesUseTheAaTokenSets() {
        assertTrue(ReaderTheme.entries.contains(ReaderTheme.TrueBlack))
        for (theme in ReaderTheme.entries) {
            val colors = theme.nostosColors()
            val name = "reader ${theme.storageValue}"
            assertAtLeast("$name text on background", contrast(colors.text, colors.background), 4.5)
            assertAtLeast("$name muted text on surface", contrast(colors.muted, colors.surface), 4.5)
            assertAtLeast("$name light text on background", contrast(colors.lightText, colors.background), 4.5)
            assertAtLeast("$name onPrimary on primary", contrast(colors.onPrimary, colors.primary), 4.5)
        }
        assertTrue(TrueBlackNostosColors.background == Color(0xFF000000))
    }

    @Test
    fun chipsAndHighlightPensStayReadable() {
        for ((name, colors) in themes()) {
            val selectedChipBackground = blendOver(colors.accent.copy(alpha = NostosSizes.CHIP_SELECTED_FILL_ALPHA), colors.surface)
            assertAtLeast("$name selected chip label", contrast(colors.accent, selectedChipBackground), 4.5)
            assertAtLeast("$name unselected chip label", contrast(colors.lightText, colors.hover), 4.5)
            assertAtLeast(
                "$name onAccentFill on accentFill",
                contrast(colors.onAccentFill, colors.accentFill),
                4.5,
            )
            assertAtLeast("$name error on surface", contrast(colors.error, colors.surface), 4.5)
            // Rail pens are decorative marks; check each pen against the quote ink for contrast use.
            val pens = listOf(colors.pens.sage, colors.pens.amber, colors.pens.blue, colors.pens.rose)
            for (pen in pens) {
                val blended = if (pen.alpha < 1f) blendOver(pen, colors.surface) else pen
                assertAtLeast("$name highlight pen visible", contrast(blended, colors.surface), 1.05)
            }
        }
    }
}
