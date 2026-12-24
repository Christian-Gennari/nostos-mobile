package page.nostos.app.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

class PenContrastTest {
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
            red = color.red * alpha + background.red * (1 - alpha),
            green = color.green * alpha + background.green * (1 - alpha),
            blue = color.blue * alpha + background.blue * (1 - alpha),
            alpha = 1f,
        )
    }

    @Test
    fun searchMarkAndCtaMeetAaContrastInEveryThemeAndRailPensMatchWebApp() {
        val themes =
            listOf(
                "light" to LightNostosColors,
                "sepia" to SepiaNostosColors,
                "mist" to MistNostosColors,
                "study" to StudyNostosColors,
                "dark" to DarkNostosColors,
                "true black" to TrueBlackNostosColors,
            )
        for ((name, colors) in themes) {
            val mark = colors.pens.searchMark
            val markBg = if (mark.alpha < 1f) blendOver(mark, colors.background) else mark
            val markRatio = contrast(colors.pens.ink, markBg)
            assertTrue(
                "$name search mark contrast $markRatio is below 4.5:1",
                markRatio >= 4.5,
            )
            val ctaRatio = contrast(colors.onPrimary, colors.primary)
            assertTrue(
                "$name CTA button contrast $ctaRatio is below 4.5:1",
                ctaRatio >= 4.5,
            )
        }
        assertTrue("dark search mark is opaque", DarkNostosPens.searchMark.alpha == 1f)
        assertTrue(
            "dark search mark is warm editorial amber",
            DarkNostosPens.searchMark.red > DarkNostosPens.searchMark.blue &&
                DarkNostosPens.searchMark.green > DarkNostosPens.searchMark.blue,
        )
        assertTrue("true black search mark matches dark", TrueBlackNostosPens.searchMark == DarkNostosPens.searchMark)
        assertTrue("dark text on search mark is light", luminance(DarkNostosPens.ink) > 0.5)
        assertTrue("dark primary CTA uses inverted light silver surface", luminance(DarkNostosColors.primary) > 0.7)
        assertTrue("dark primary CTA ink is obsidian dark", luminance(DarkNostosColors.onPrimary) < 0.05)
        assertTrue(
            "rail pens keep the web app hex values in dark mode",
            DarkNostosPens.sage == SagePen &&
                DarkNostosPens.amber == AmberPen &&
                DarkNostosPens.blue == BluePen &&
                DarkNostosPens.rose == RosePen,
        )
    }

    @Test
    fun topicAccentMeetsAaContrastInEveryTheme() {
        val themes =
            listOf(
                "light" to LightNostosColors,
                "sepia" to SepiaNostosColors,
                "mist" to MistNostosColors,
                "study" to StudyNostosColors,
                "dark" to DarkNostosColors,
                "true black" to TrueBlackNostosColors,
            )
        for ((name, colors) in themes) {
            val onBackground = contrast(colors.accent, colors.background)
            val onSurface = contrast(colors.accent, colors.surface)
            assertTrue(
                "$name accent on background contrast $onBackground is below 4.5:1",
                onBackground >= 4.5,
            )
            assertTrue(
                "$name accent on surface contrast $onSurface is below 4.5:1",
                onSurface >= 4.5,
            )
            assertNotEquals("$name accent should stay distinct from neutral text", colors.text, colors.accent)
        }
        for ((name, colors) in listOf("light" to LightNostosColors, "sepia" to SepiaNostosColors, "dark" to DarkNostosColors)) {
            assertTrue(
                "$name accent should read as sage green",
                colors.accent.green > colors.accent.red && colors.accent.green > colors.accent.blue,
            )
        }
    }
}
