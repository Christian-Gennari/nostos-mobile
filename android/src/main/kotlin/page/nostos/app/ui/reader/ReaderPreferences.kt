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
import page.nostos.app.ui.theme.MistNostosColors
import page.nostos.app.ui.theme.NostosColors
import page.nostos.app.ui.theme.SepiaNostosColors
import page.nostos.app.ui.theme.StudyNostosColors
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

/** The six reading themes synced with the Nostos web and Ruelle palettes. */
enum class ReaderTheme(
    val storageValue: String,
) {
    Light("light"),
    Sepia("sepia"),
    Mist("mist"),
    Study("study"),
    Dark("dark"),
    TrueBlack("true_black"),
    ;

    /** Whether this theme draws light ink on a dark ground. */
    val isDark: Boolean
        get() = this != Light && this != Sepia

    companion object {
        /** Selected words in a book: see-through, so the ink stays readable in every theme. */
        const val SELECTION_COLOUR = "#4a7dff66"

        fun fromStorage(value: String?): ReaderTheme =
            when (value?.trim()?.lowercase()) {
                "light" -> Light
                "sepia", "paper" -> Sepia
                "mist" -> Mist
                "study" -> Study
                "dark" -> Dark
                "true_black", "trueblack" -> TrueBlack
                else -> Light
            }
    }
}

/**
 * Reading typefaces offered in the reader text sheet.
 *
 * [Libron] is the default, matching the web app and Ruelle. [Publisher] keeps
 * the EPUB's own embedded typography (`publisherStyles = true`).
 */
enum class ReaderTypeface(
    val storageValue: String,
    val readiumName: String?,
) {
    Libron("libron", "Libron"),
    Publisher("publisher", null),
    Newsreader("newsreader", "Newsreader"),
    Sans("sans", "Hanken Grotesk"),
    Mono("mono", "monospace"),
    ;

    companion object {
        fun fromStorage(value: String?): ReaderTypeface =
            when (value?.trim()?.lowercase()) {
                "libron", "literata" -> Libron
                "publisher", "system" -> Publisher
                "newsreader" -> Newsreader
                "sans", "inter" -> Sans
                "mono" -> Mono
                else -> Libron
            }
    }
}

/** The four Nostos highlight pens, with the web app's stored colour names and in its order. */
enum class HighlightPen(
    val wireName: String,
) {
    Sage("sage"),
    Amber("amber"),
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
    val typeface: ReaderTypeface = ReaderTypeface.Libron,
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
        ReaderTheme.Sepia -> SepiaNostosColors
        ReaderTheme.Mist -> MistNostosColors
        ReaderTheme.Study -> StudyNostosColors
        ReaderTheme.Dark -> DarkNostosColors
        ReaderTheme.TrueBlack -> TrueBlackNostosColors
    }

fun ReaderTheme.themeMode(): ThemeMode =
    when (this) {
        ReaderTheme.Light -> ThemeMode.Light
        ReaderTheme.Sepia -> ThemeMode.Sepia
        ReaderTheme.Mist -> ThemeMode.Mist
        ReaderTheme.Study -> ThemeMode.Study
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
    val publisherStyles = typeface == ReaderTypeface.Publisher
    val fontFamily =
        when (typeface) {
            ReaderTypeface.Publisher -> null
            ReaderTypeface.Mono -> FontFamily.MONOSPACE
            else -> FontFamily(typeface.readiumName.orEmpty())
        }
    return EpubPreferences(
        backgroundColor =
            org.readium.r2.navigator.preferences
                .Color(colors.background.toArgb()),
        columnCount = ColumnCount.AUTO,
        fontFamily = fontFamily,
        fontSize = fontSize.coerceIn(0.1, 5.0),
        imageFilter = if (theme.isDark) ImageFilter.DARKEN else null,
        lineHeight = lineHeight.coerceIn(1.0, 2.0),
        pageMargins = margins.coerceIn(0.0, 4.0),
        publisherStyles = publisherStyles,
        scroll = pageMode == ReaderPageMode.Scrolling,
        textAlign = TextAlign.START,
        textColor =
            org.readium.r2.navigator.preferences
                .Color(colors.text.toArgb()),
        theme =
            when (theme) {
                ReaderTheme.Light -> Theme.LIGHT
                ReaderTheme.Sepia -> Theme.SEPIA
                ReaderTheme.Mist, ReaderTheme.Study, ReaderTheme.Dark, ReaderTheme.TrueBlack -> Theme.DARK
            },
    )
}
