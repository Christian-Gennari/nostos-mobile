@file:OptIn(ExperimentalReadiumApi::class)

package page.nostos.app.data

import android.app.Application
import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.readium.r2.navigator.preferences.ImageFilter
import org.readium.r2.navigator.preferences.Theme
import org.readium.r2.shared.ExperimentalReadiumApi
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import page.nostos.app.ui.reader.HighlightPen
import page.nostos.app.ui.reader.ReaderPageMode
import page.nostos.app.ui.reader.ReaderPreferences
import page.nostos.app.ui.reader.ReaderTheme
import page.nostos.app.ui.reader.ReaderTypeface
import page.nostos.app.ui.reader.composeColor
import page.nostos.app.ui.reader.toEpubPreferences
import page.nostos.app.ui.theme.AmberPen
import page.nostos.app.ui.theme.BluePen
import page.nostos.app.ui.theme.DarkNostosColors
import page.nostos.app.ui.theme.LightNostosColors
import page.nostos.app.ui.theme.PaperNostosColors
import page.nostos.app.ui.theme.RosePen
import page.nostos.app.ui.theme.SagePen

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ReaderPreferencesStoreTest {
    private lateinit var app: Application

    @Before
    fun setUp() {
        app = RuntimeEnvironment.getApplication()
        app
            .getSharedPreferences("nostos_reader_preferences", Application.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @Test
    fun defaultsAndPersistenceRoundTripEveryChoice() {
        val store = SharedPrefsReaderPreferencesStore(app)
        assertEquals(ReaderPreferences(), store.load())
        val chosen =
            ReaderPreferences(
                pageMode = ReaderPageMode.Scrolling,
                theme = ReaderTheme.Paper,
                typeface = ReaderTypeface.Inter,
                fontSize = 1.3,
                lineHeight = 1.7,
                margins = 1.5,
                volumeKeysTurnPages = true,
            )
        store.save(chosen)
        val reopened = SharedPrefsReaderPreferencesStore(app).load()
        assertEquals(chosen, reopened)

        store.save(ReaderPreferences())
        assertEquals(ReaderPreferences(), SharedPrefsReaderPreferencesStore(app).load())
    }

    @Test
    fun mapsThemesPageFlowTypographyAndSpacingToReadiumPreferences() {
        val light = ReaderPreferences().toEpubPreferences()
        assertEquals(Theme.LIGHT, light.theme)
        assertEquals(LightNostosColors.background.toArgb(), light.backgroundColor?.int)
        assertEquals(LightNostosColors.text.toArgb(), light.textColor?.int)
        assertFalse(light.scroll ?: true)
        assertEquals("Newsreader", light.fontFamily?.name)
        assertEquals(1.0, light.fontSize ?: 0.0, 0.0001)
        assertEquals(1.5, light.lineHeight ?: 0.0, 0.0001)
        assertEquals(1.0, light.pageMargins ?: 0.0, 0.0001)
        assertFalse(light.publisherStyles ?: true)
        assertNull(light.imageFilter)

        val paper =
            ReaderPreferences(
                theme = ReaderTheme.Paper,
                pageMode = ReaderPageMode.Scrolling,
                typeface = ReaderTypeface.Literata,
                fontSize = 1.4,
                lineHeight = 1.8,
                margins = 1.25,
            ).toEpubPreferences()
        assertEquals(Theme.SEPIA, paper.theme)
        assertEquals(PaperNostosColors.background.toArgb(), paper.backgroundColor?.int)
        assertEquals(PaperNostosColors.text.toArgb(), paper.textColor?.int)
        assertEquals(true, paper.scroll)
        assertEquals("Literata", paper.fontFamily?.name)
        assertEquals(1.4, paper.fontSize ?: 0.0, 0.0001)
        assertEquals(1.8, paper.lineHeight ?: 0.0, 0.0001)
        assertEquals(1.25, paper.pageMargins ?: 0.0, 0.0001)

        val dark =
            ReaderPreferences(
                theme = ReaderTheme.Dark,
                typeface = ReaderTypeface.System,
            ).toEpubPreferences()
        assertEquals(Theme.DARK, dark.theme)
        assertEquals(DarkNostosColors.background.toArgb(), dark.backgroundColor?.int)
        assertEquals(DarkNostosColors.text.toArgb(), dark.textColor?.int)
        assertEquals(ImageFilter.DARKEN, dark.imageFilter)
        assertEquals("sans-serif", dark.fontFamily?.name)

        assertEquals("Inter", ReaderTypeface.Inter.readiumName)
        assertEquals("Newsreader", ReaderTypeface.Newsreader.readiumName)
    }

    @Test
    fun clampsTypographyStepsToSupportedReadiumRanges() {
        var preferences = ReaderPreferences()
        repeat(40) { preferences = preferences.withFontSizeStep(1) }
        assertEquals(ReaderPreferences.MAX_FONT_SIZE, preferences.fontSize, 0.0001)
        repeat(80) { preferences = preferences.withFontSizeStep(-1) }
        assertEquals(ReaderPreferences.MIN_FONT_SIZE, preferences.fontSize, 0.0001)

        repeat(20) { preferences = preferences.withLineHeightStep(1) }
        assertEquals(ReaderPreferences.MAX_LINE_HEIGHT, preferences.lineHeight, 0.0001)
        repeat(40) { preferences = preferences.withLineHeightStep(-1) }
        assertEquals(ReaderPreferences.MIN_LINE_HEIGHT, preferences.lineHeight, 0.0001)

        repeat(20) { preferences = preferences.withMarginsStep(1) }
        assertEquals(ReaderPreferences.MAX_MARGINS, preferences.margins, 0.0001)
        repeat(40) { preferences = preferences.withMarginsStep(-1) }
        assertEquals(ReaderPreferences.MIN_MARGINS, preferences.margins, 0.0001)

        val mapped =
            ReaderPreferences(fontSize = 99.0, lineHeight = 99.0, margins = 99.0)
                .toEpubPreferences()
        assertEquals(5.0, mapped.fontSize ?: 0.0, 0.0001)
        assertEquals(2.0, mapped.lineHeight ?: 0.0, 0.0001)
        assertEquals(4.0, mapped.pageMargins ?: 0.0, 0.0001)
    }

    @Test
    fun pensUseTheWebNamesAndThemeTokens() {
        assertEquals(AmberPen, HighlightPen.Amber.composeColor())
        assertEquals(SagePen, HighlightPen.Sage.composeColor())
        assertEquals(BluePen, HighlightPen.Sky.composeColor())
        assertEquals(RosePen, HighlightPen.Rose.composeColor())
        assertEquals(listOf("amber", "sage", "sky", "rose"), HighlightPen.entries.map { it.wireName })
        assertEquals(HighlightPen.Amber, HighlightPen.fromWire("yellow"))
        assertEquals(HighlightPen.Sage, HighlightPen.fromWire("green"))
        assertEquals(HighlightPen.Sky, HighlightPen.fromWire("blue"))
        assertEquals(HighlightPen.Rose, HighlightPen.fromWire("pink"))
        assertEquals(HighlightPen.Sage, HighlightPen.fromWire(null))
        for (pen in HighlightPen.entries) {
            assertTrue(pen.composeColor().alpha > 0.9f)
        }
        assertEquals(ReaderTheme.Light, ReaderTheme.fromStorage("light"))
        assertEquals(ReaderTheme.Paper, ReaderTheme.fromStorage("paper"))
        assertEquals(ReaderTheme.Dark, ReaderTheme.fromStorage("dark"))
        assertEquals(ReaderTheme.Light, ReaderTheme.fromStorage("unknown"))
        assertEquals(ReaderPageMode.Scrolling, ReaderPageMode.fromStorage("scrolling"))
        assertEquals(ReaderTypeface.Inter, ReaderTypeface.fromStorage("inter"))
        assertEquals(ReaderTypeface.Newsreader, ReaderTypeface.fromStorage("missing"))
    }
}
