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
    fun pensMeetAaContrastInEveryThemeAndDarkPensAreMuted() {
        val darkBackground = Color(0xFF0D0E11)
        val themes =
            listOf(
                "light" to LightNostosPens,
                "paper" to PaperNostosPens,
                "dark" to DarkNostosPens,
            )
        for ((name, pens) in themes) {
            val pensInTheme = listOf("sage" to pens.sage, "amber" to pens.amber, "blue" to pens.blue, "rose" to pens.rose)
            for ((penName, pen) in pensInTheme) {
                val background = if (pen.alpha < 1f) blendOver(pen, darkBackground) else pen
                val ratio = contrast(pens.ink, background)
                assertTrue(
                    "$name $penName contrast $ratio is below 4.5:1",
                    ratio >= 4.5,
                )
            }
        }
        assertTrue("dark pens are translucent", DarkNostosPens.sage.alpha < 1f)
        assertTrue("dark text on pens is light", luminance(DarkNostosPens.ink) > 0.5)
        assertNotEquals("amber is no longer the loud brand yellow", Color(0xFFFFDA00), AmberPen)
    }

    @Test
    fun topicAccentMeetsAaContrastInEveryTheme() {
        val themes =
            listOf(
                "light" to LightNostosColors,
                "paper" to PaperNostosColors,
                "dark" to DarkNostosColors,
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
            assertTrue(
                "$name accent should read as sage green",
                colors.accent.green > colors.accent.red && colors.accent.green > colors.accent.blue,
            )
        }
    }
}
