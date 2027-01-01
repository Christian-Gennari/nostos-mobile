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
import page.nostos.app.ui.reader.pdf.PdfPen
import page.nostos.app.ui.reader.themeMode
import page.nostos.app.ui.reader.toEpubPreferences
import page.nostos.app.ui.theme.AmberPen
import page.nostos.app.ui.theme.BluePen
import page.nostos.app.ui.theme.DarkNostosColors
import page.nostos.app.ui.theme.LightNostosColors
import page.nostos.app.ui.theme.MistNostosColors
import page.nostos.app.ui.theme.RosePen
import page.nostos.app.ui.theme.SagePen
import page.nostos.app.ui.theme.SepiaNostosColors
import page.nostos.app.ui.theme.StudyNostosColors
import page.nostos.app.ui.theme.ThemeMode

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
        assertEquals(ReaderTypeface.Libron, ReaderPreferences().typeface)
        val chosen =
            ReaderPreferences(
                pageMode = ReaderPageMode.Scrolling,
                theme = ReaderTheme.Sepia,
                typeface = ReaderTypeface.Sans,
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
        assertEquals("Libron", light.fontFamily?.name)
        assertEquals(1.0, light.fontSize ?: 0.0, 0.0001)
        assertEquals(1.5, light.lineHeight ?: 0.0, 0.0001)
        assertEquals(1.0, light.pageMargins ?: 0.0, 0.0001)
        assertFalse(light.publisherStyles ?: true)
        assertNull(light.imageFilter)

        val sepia =
            ReaderPreferences(
                theme = ReaderTheme.Sepia,
                pageMode = ReaderPageMode.Scrolling,
                typeface = ReaderTypeface.Newsreader,
                fontSize = 1.4,
                lineHeight = 1.8,
                margins = 1.25,
            ).toEpubPreferences()
        assertEquals(Theme.SEPIA, sepia.theme)
        assertEquals(SepiaNostosColors.background.toArgb(), sepia.backgroundColor?.int)
        assertEquals(SepiaNostosColors.text.toArgb(), sepia.textColor?.int)
        assertEquals(true, sepia.scroll)
        assertEquals("Newsreader", sepia.fontFamily?.name)
        assertEquals(1.4, sepia.fontSize ?: 0.0, 0.0001)
        assertEquals(1.8, sepia.lineHeight ?: 0.0, 0.0001)
        assertEquals(1.25, sepia.pageMargins ?: 0.0, 0.0001)
        assertFalse(sepia.publisherStyles ?: true)
        assertNull(sepia.imageFilter)

        val publisher =
            ReaderPreferences(
                theme = ReaderTheme.Dark,
                typeface = ReaderTypeface.Publisher,
            ).toEpubPreferences()
        assertEquals(Theme.DARK, publisher.theme)
        assertEquals(DarkNostosColors.background.toArgb(), publisher.backgroundColor?.int)
        assertEquals(DarkNostosColors.text.toArgb(), publisher.textColor?.int)
        assertEquals(ImageFilter.DARKEN, publisher.imageFilter)
        assertNull(publisher.fontFamily)
        assertEquals(true, publisher.publisherStyles)

        val mist =
            ReaderPreferences(theme = ReaderTheme.Mist).toEpubPreferences()
        assertEquals(Theme.DARK, mist.theme)
        assertEquals(MistNostosColors.background.toArgb(), mist.backgroundColor?.int)
        assertEquals(MistNostosColors.text.toArgb(), mist.textColor?.int)
        assertEquals(ImageFilter.DARKEN, mist.imageFilter)

        val study =
            ReaderPreferences(theme = ReaderTheme.Study, typeface = ReaderTypeface.Mono).toEpubPreferences()
        assertEquals(Theme.DARK, study.theme)
        assertEquals(StudyNostosColors.background.toArgb(), study.backgroundColor?.int)
        assertEquals("monospace", study.fontFamily?.name)
        assertFalse(study.publisherStyles ?: true)

        val sans =
            ReaderPreferences(typeface = ReaderTypeface.Sans).toEpubPreferences()
        assertEquals("Hanken Grotesk", sans.fontFamily?.name)

        assertEquals("Libron", ReaderTypeface.Libron.readiumName)
        assertEquals(null, ReaderTypeface.Publisher.readiumName)
        assertEquals("Newsreader", ReaderTypeface.Newsreader.readiumName)
        assertEquals("Hanken Grotesk", ReaderTypeface.Sans.readiumName)
        assertEquals("monospace", ReaderTypeface.Mono.readiumName)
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
        assertEquals(listOf("sage", "amber", "sky", "rose"), HighlightPen.entries.map { it.wireName })
        assertEquals(listOf("sage", "amber", "blue", "rose"), PdfPen.entries.map { it.id })
        assertEquals(HighlightPen.Amber, HighlightPen.fromWire("yellow"))
        assertEquals(HighlightPen.Sage, HighlightPen.fromWire("green"))
        assertEquals(HighlightPen.Sky, HighlightPen.fromWire("blue"))
        assertEquals(HighlightPen.Rose, HighlightPen.fromWire("pink"))
        assertEquals(HighlightPen.Sage, HighlightPen.fromWire(null))
        for (pen in HighlightPen.entries) {
            assertTrue(pen.composeColor().alpha > 0.9f)
        }
    }

    @Test
    fun readerThemesMigrateLegacyStorageAndMapToThemeModes() {
        assertEquals(ReaderTheme.Light, ReaderTheme.fromStorage("light"))
        assertEquals(ReaderTheme.Sepia, ReaderTheme.fromStorage("paper"))
        assertEquals(ReaderTheme.Sepia, ReaderTheme.fromStorage("sepia"))
        assertEquals(ReaderTheme.Mist, ReaderTheme.fromStorage("mist"))
        assertEquals(ReaderTheme.Study, ReaderTheme.fromStorage("study"))
        assertEquals(ReaderTheme.Dark, ReaderTheme.fromStorage("dark"))
        assertEquals(ReaderTheme.TrueBlack, ReaderTheme.fromStorage("true_black"))
        assertEquals(ReaderTheme.Light, ReaderTheme.fromStorage("unknown"))
        assertEquals(ReaderPageMode.Scrolling, ReaderPageMode.fromStorage("scrolling"))

        assertFalse(ReaderTheme.Light.isDark)
        assertFalse(ReaderTheme.Sepia.isDark)
        assertTrue(ReaderTheme.Mist.isDark)
        assertTrue(ReaderTheme.Study.isDark)
        assertTrue(ReaderTheme.Dark.isDark)
        assertTrue(ReaderTheme.TrueBlack.isDark)

        assertEquals(ThemeMode.Light, ReaderTheme.Light.themeMode())
        assertEquals(ThemeMode.Sepia, ReaderTheme.Sepia.themeMode())
        assertEquals(ThemeMode.Mist, ReaderTheme.Mist.themeMode())
        assertEquals(ThemeMode.Study, ReaderTheme.Study.themeMode())
        assertEquals(ThemeMode.Dark, ReaderTheme.Dark.themeMode())
        assertEquals(ThemeMode.TrueBlack, ReaderTheme.TrueBlack.themeMode())
    }

    @Test
    fun typefacesMigrateLegacyStorageToLibronPublisherSansAndMono() {
        assertEquals(ReaderTypeface.Libron, ReaderTypeface.fromStorage(null))
        assertEquals(ReaderTypeface.Libron, ReaderTypeface.fromStorage("libron"))
        assertEquals(ReaderTypeface.Libron, ReaderTypeface.fromStorage("literata"))
        assertEquals(ReaderTypeface.Publisher, ReaderTypeface.fromStorage("publisher"))
        assertEquals(ReaderTypeface.Publisher, ReaderTypeface.fromStorage("system"))
        assertEquals(ReaderTypeface.Newsreader, ReaderTypeface.fromStorage("newsreader"))
        assertEquals(ReaderTypeface.Sans, ReaderTypeface.fromStorage("sans"))
        assertEquals(ReaderTypeface.Sans, ReaderTypeface.fromStorage("inter"))
        assertEquals(ReaderTypeface.Mono, ReaderTypeface.fromStorage("mono"))
        assertEquals(ReaderTypeface.Libron, ReaderTypeface.fromStorage("missing"))
        assertEquals(listOf("libron", "publisher", "newsreader", "sans", "mono"), ReaderTypeface.entries.map { it.storageValue })
    }
}
