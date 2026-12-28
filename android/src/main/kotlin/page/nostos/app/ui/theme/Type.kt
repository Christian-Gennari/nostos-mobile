package page.nostos.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import page.nostos.app.R

/** Hanken Grotesk for the interface. */
internal val HankenGroteskFontFamily =
    FontFamily(
        Font(R.font.hanken_grotesk_regular, FontWeight.Normal),
        Font(R.font.hanken_grotesk_medium, FontWeight.Medium),
        Font(R.font.hanken_grotesk_semibold, FontWeight.SemiBold),
    )

/** Newsreader for reading and titles. */
internal val NewsreaderFontFamily =
    FontFamily(
        Font(R.font.newsreader_regular, FontWeight.Normal),
        Font(R.font.newsreader_medium, FontWeight.Medium),
        Font(R.font.newsreader_semibold, FontWeight.SemiBold),
    )

/** Libron, the default reading face shared with the web app and Ruelle. */
internal val LibronFontFamily =
    FontFamily(
        Font(R.font.libron_regular, FontWeight.Normal, FontStyle.Normal),
        Font(R.font.libron_italic, FontWeight.Normal, FontStyle.Italic),
        Font(R.font.libron_bold, FontWeight.Bold, FontStyle.Normal),
        Font(R.font.libron_bold_italic, FontWeight.Bold, FontStyle.Italic),
    )

// Sizes come from the token table in docs/design.md and docs/web-parity.md.
private val ScreenTitle =
    TextStyle(
        fontFamily = NewsreaderFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.01).em,
    )

private val BookTitle =
    TextStyle(
        fontFamily = NewsreaderFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 28.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.01).em,
    )

private val SectionTitle =
    TextStyle(
        fontFamily = NewsreaderFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 23.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.01).em,
    )

private val Quote =
    TextStyle(
        fontFamily = NewsreaderFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 19.sp,
        lineHeight = 28.5.sp,
    )

private val Body =
    TextStyle(
        fontFamily = HankenGroteskFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 20.sp,
    )

private val Button =
    TextStyle(
        fontFamily = HankenGroteskFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        lineHeight = 20.sp,
    )

private val RowTitle =
    TextStyle(
        fontFamily = HankenGroteskFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
    )

private val Detail =
    TextStyle(
        fontFamily = HankenGroteskFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    )

private val NavLabel =
    TextStyle(
        fontFamily = HankenGroteskFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
    )

/** Additional type tokens from docs/design.md that Material's scale lacks. */
object NostosType {
    /** Typographic book cover placeholder title. */
    val coverTitle: TextStyle =
        TextStyle(
            fontFamily = NewsreaderFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 14.sp,
            lineHeight = 17.sp,
        )
    val coverAuthor: TextStyle =
        TextStyle(
            fontFamily = HankenGroteskFontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 11.sp,
            lineHeight = 14.sp,
        )
    val coverMonogram: TextStyle =
        TextStyle(
            fontFamily = NewsreaderFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 18.sp,
            lineHeight = 20.sp,
        )
    val sectionLabel: TextStyle =
        TextStyle(
            fontFamily = HankenGroteskFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.sp,
            lineHeight = 20.sp,
        )
    val gridTitle: TextStyle =
        TextStyle(
            fontFamily = HankenGroteskFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp,
            lineHeight = 18.sp,
        )
    val chipLabel: TextStyle =
        TextStyle(
            fontFamily = HankenGroteskFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 13.sp,
            lineHeight = 18.sp,
        )
    val navLabelSelected: TextStyle =
        TextStyle(
            fontFamily = HankenGroteskFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.sp,
            lineHeight = 14.sp,
        )
    val detailMuted: TextStyle =
        TextStyle(
            fontFamily = HankenGroteskFontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 13.sp,
            lineHeight = 18.sp,
        )
    val buttonCompact: TextStyle =
        TextStyle(
            fontFamily = HankenGroteskFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 14.sp,
            lineHeight = 18.sp,
        )
    val segmentLabel: TextStyle =
        TextStyle(
            fontFamily = HankenGroteskFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 13.sp,
            lineHeight = 18.sp,
        )
    val fieldLabel: TextStyle =
        TextStyle(
            fontFamily = HankenGroteskFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 14.sp,
            lineHeight = 18.sp,
        )
    val fieldError: TextStyle =
        TextStyle(
            fontFamily = HankenGroteskFontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 12.sp,
            lineHeight = 16.sp,
        )
    val menuItem: TextStyle =
        TextStyle(
            fontFamily = HankenGroteskFontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 14.sp,
            lineHeight = 18.sp,
        )
    val menuLabel: TextStyle =
        TextStyle(
            fontFamily = HankenGroteskFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.sp,
            lineHeight = 14.sp,
            letterSpacing = 0.06.em,
        )
    val emptyMessage: TextStyle =
        TextStyle(
            fontFamily = HankenGroteskFontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 16.sp,
            lineHeight = 24.sp,
        )
    val emptyDetail: TextStyle =
        TextStyle(
            fontFamily = HankenGroteskFontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 14.sp,
            lineHeight = 21.sp,
        )
    val dialogTitle: TextStyle =
        TextStyle(
            fontFamily = NewsreaderFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 18.sp,
            lineHeight = 24.sp,
        )
    val dialogBody: TextStyle =
        TextStyle(
            fontFamily = HankenGroteskFontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 14.sp,
            lineHeight = 21.sp,
        )

    /** Newsreader prose for book descriptions, matching the web app's synopsis typography. */
    val readingBody: TextStyle =
        TextStyle(
            fontFamily = NewsreaderFontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 16.sp,
            lineHeight = 26.sp,
        )

    /** Newsreader title for one editorial row or card. */
    val cardTitle: TextStyle =
        TextStyle(
            fontFamily = NewsreaderFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 18.sp,
            lineHeight = 23.sp,
            letterSpacing = (-0.005).em,
        )

    /** Detail copy with tabular numerals for clocks, chapter timestamps and page counts. */
    val tabularDetail: TextStyle =
        detailMuted.copy(
            fontFeatureSettings = "tnum",
        )

    /** Compact numeric interval inside the rewind and forward skip arrows. */
    val playerSkipBadge: TextStyle =
        TextStyle(
            fontFamily = HankenGroteskFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 8.sp,
            lineHeight = 9.sp,
            letterSpacing = (-0.02).em,
            fontFeatureSettings = "tnum",
        )
}

internal val NostosTypography =
    Typography(
        displayLarge = ScreenTitle,
        displayMedium = BookTitle,
        displaySmall = SectionTitle,
        headlineLarge = ScreenTitle,
        headlineMedium = BookTitle,
        headlineSmall = SectionTitle,
        titleLarge = Quote,
        titleMedium = RowTitle,
        titleSmall = RowTitle,
        bodyLarge = Body,
        bodyMedium = Detail,
        bodySmall = Detail,
        labelLarge = Button,
        labelMedium = NavLabel,
        labelSmall = Detail,
    )
