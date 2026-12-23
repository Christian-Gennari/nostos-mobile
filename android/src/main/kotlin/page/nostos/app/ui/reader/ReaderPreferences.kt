package page.nostos.app.ui.reader

import androidx.compose.ui.graphics.toArgb
import org.readium.r2.navigator.epub.EpubPreferences
import org.readium.r2.navigator.preferences.ColumnCount
import org.readium.r2.navigator.preferences.FontFamily
import org.readium.r2.navigator.preferences.ImageFilter
import org.readium.r2.navigator.preferences.TextAlign
import org.readium.r2.navigator.preferences.Theme
import org.readium.r2.shared.ExperimentalReadiumApi
import page.nostos.app.ui.theme.DarkNostosColors
import page.nostos.app.ui.theme.LightNostosColors
import page.nostos.app.ui.theme.NostosColors
import page.nostos.app.ui.theme.PaperNostosColors
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.app.ui.theme.TrueBlackNostosColors

/** The reader's page flow. */
enum class ReaderPageMode(
    val storageValue: String,
) {
    Paginated("paginated"),
    Scrolling("scrolling"),
    ;

    companion object {
        fun fromStorage(value: String?): ReaderPageMode = entries.firstOrNull { it.storageValue == value } ?: Paginated
    }
}

/** The three reading themes drawn from the Nostos tokens. */
enum class ReaderTheme(
    val storageValue: String,
) {
    Light("light"),
    Paper("paper"),
    Dark("dark"),
    TrueBlack("true_black"),
    ;

    companion object {
        fun fromStorage(value: String?): ReaderTheme = entries.firstOrNull { it.storageValue == value } ?: Light
    }
}

/** Reading typefaces offered in the reader text sheet. */
enum class ReaderTypeface(
    val storageValue: String,
    val readiumName: String,
) {
    Literata("literata", "Literata"),
    Newsreader("newsreader", "Newsreader"),
    Inter("inter", "Inter"),
    System("system", "sans-serif"),
    ;

    companion object {
        fun fromStorage(value: String?): ReaderTypeface = entries.firstOrNull { it.storageValue == value } ?: Newsreader
    }
}

/** The four Nostos highlight pens, using the web app's stored colour names. */
enum class HighlightPen(
    val wireName: String,
) {
    Amber("amber"),
    Sage("sage"),
    Sky("sky"),
    Rose("rose"),
    ;

    companion object {
        fun fromWire(value: String?): HighlightPen =
            when (value?.trim()?.lowercase()) {
                "amber", "yellow" -> Amber
                "sky", "blue" -> Sky
                "rose", "pink", "red" -> Rose
                else -> Sage
            }
    }
}

/** Everything the reader remembers on this phone between visits. */
data class ReaderPreferences(
    val pageMode: ReaderPageMode = ReaderPageMode.Paginated,
    val theme: ReaderTheme = ReaderTheme.Light,
    val typeface: ReaderTypeface = ReaderTypeface.Newsreader,
    val fontSize: Double = 1.0,
    val lineHeight: Double = 1.5,
    val margins: Double = 1.0,
    val volumeKeysTurnPages: Boolean = false,
) {
    fun withFontSizeStep(steps: Int): ReaderPreferences =
        copy(fontSize = (fontSize + steps * FONT_STEP).coerceIn(MIN_FONT_SIZE, MAX_FONT_SIZE))

    fun withLineHeightStep(steps: Int): ReaderPreferences =
        copy(lineHeight = (lineHeight + steps * LINE_HEIGHT_STEP).coerceIn(MIN_LINE_HEIGHT, MAX_LINE_HEIGHT))

    fun withMarginsStep(steps: Int): ReaderPreferences = copy(margins = (margins + steps * MARGIN_STEP).coerceIn(MIN_MARGINS, MAX_MARGINS))

    companion object {
        const val FONT_STEP = 0.1
        const val MIN_FONT_SIZE = 0.7
        const val MAX_FONT_SIZE = 2.0
        const val LINE_HEIGHT_STEP = 0.1
        const val MIN_LINE_HEIGHT = 1.0
        const val MAX_LINE_HEIGHT = 2.0
        const val MARGIN_STEP = 0.25
        const val MIN_MARGINS = 0.25
        const val MAX_MARGINS = 2.5
    }
}

/** The Nostos token set for a reading theme. */
fun ReaderTheme.nostosColors(): NostosColors =
    when (this) {
        ReaderTheme.Light -> LightNostosColors
        ReaderTheme.Paper -> PaperNostosColors
        ReaderTheme.Dark -> DarkNostosColors
        ReaderTheme.TrueBlack -> TrueBlackNostosColors
    }

fun ReaderTheme.themeMode(): ThemeMode =
    when (this) {
        ReaderTheme.Light -> ThemeMode.Light
        ReaderTheme.Paper -> ThemeMode.Paper
        ReaderTheme.Dark -> ThemeMode.Dark
        ReaderTheme.TrueBlack -> ThemeMode.TrueBlack
    }

fun HighlightPen.composeColor(): androidx.compose.ui.graphics.Color =
    when (this) {
        HighlightPen.Amber -> page.nostos.app.ui.theme.AmberPen
        HighlightPen.Sage -> page.nostos.app.ui.theme.SagePen
        HighlightPen.Sky -> page.nostos.app.ui.theme.BluePen
        HighlightPen.Rose -> page.nostos.app.ui.theme.RosePen
    }

/** Maps the phone's reader choices to Readium's live preferences. */
@OptIn(ExperimentalReadiumApi::class)
fun ReaderPreferences.toEpubPreferences(): EpubPreferences {
    val colors = theme.nostosColors()
    return EpubPreferences(
        backgroundColor =
            org.readium.r2.navigator.preferences
                .Color(colors.background.toArgb()),
        columnCount = ColumnCount.AUTO,
        fontFamily = FontFamily(typeface.readiumName),
        fontSize = fontSize.coerceIn(0.1, 5.0),
        imageFilter = if (theme == ReaderTheme.Dark || theme == ReaderTheme.TrueBlack) ImageFilter.DARKEN else null,
        lineHeight = lineHeight.coerceIn(1.0, 2.0),
        pageMargins = margins.coerceIn(0.0, 4.0),
        publisherStyles = false,
        scroll = pageMode == ReaderPageMode.Scrolling,
        textAlign = TextAlign.START,
        textColor =
            org.readium.r2.navigator.preferences
                .Color(colors.text.toArgb()),
        theme =
            when (theme) {
                ReaderTheme.Light -> Theme.LIGHT
                ReaderTheme.Paper -> Theme.SEPIA
                ReaderTheme.Dark, ReaderTheme.TrueBlack -> Theme.DARK
            },
    )
}
