package page.nostos.app.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/** The brand green. It does not change with the theme. */
val NostosBrand = Color(0xFF293E32)

// Highlight pens from docs/design: soft paper tones in light, muted translucent
// pens under light text in dark. Text on a pen always meets 4.5:1 contrast.
val SagePen = Color(0xFFB7E4CF)
val AmberPen = Color(0xFFFFE766)
val BluePen = Color(0xFFBCD9F2)
val RosePen = Color(0xFFF7C6D9)
val PenInk = Color(0xFF121316)

/** The pens and the ink that sits on them for one theme. */
@Immutable
data class NostosPens(
    val sage: Color,
    val amber: Color,
    val blue: Color,
    val rose: Color,
    val ink: Color,
)

internal val LightNostosPens =
    NostosPens(
        sage = SagePen,
        amber = AmberPen,
        blue = BluePen,
        rose = RosePen,
        ink = PenInk,
    )

internal val PaperNostosPens =
    LightNostosPens.copy(ink = Color(0xFF2B2118))

internal val DarkNostosPens =
    NostosPens(
        sage = Color(0x59B7E4CF),
        amber = Color(0x59FFE766),
        blue = Color(0x59BCD9F2),
        rose = Color(0x59F7C6D9),
        ink = Color(0xFFF0F1F4),
    )

/** The colours of one theme, named as in docs/design.md. */
@Immutable
data class NostosColors(
    val isLight: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceAlt: Color,
    val text: Color,
    val muted: Color,
    val lightText: Color,
    val border: Color,
    val primary: Color,
    val accent: Color,
    val coverScrim: Color,
    val pens: NostosPens,
)

internal val LightNostosColors =
    NostosColors(
        isLight = true,
        background = Color(0xFFFBFBFC),
        surface = Color(0xFFFFFFFF),
        surfaceAlt = Color(0xFFF0F0F2),
        text = Color(0xFF121316),
        muted = Color(0xFF4A4D54),
        lightText = Color(0xFF6A6B6F),
        border = Color(0xFFE5E7EB),
        primary = Color(0xFF121316),
        accent = Color(0xFF266B52),
        coverScrim = Color(0x14000000),
        pens = LightNostosPens,
    )

/** Paper is for the reader only. */
internal val PaperNostosColors =
    NostosColors(
        isLight = true,
        background = Color(0xFFFBF5EB),
        surface = Color(0xFFFEFBF5),
        surfaceAlt = Color(0xFFF1E8DA),
        text = Color(0xFF2B2118),
        muted = Color(0xFF574A3E),
        lightText = Color(0xFF716558),
        border = Color(0xFFE6DFD3),
        primary = Color(0xFF2B2118),
        accent = Color(0xFF266B52),
        coverScrim = Color(0x14000000),
        pens = PaperNostosPens,
    )

internal val DarkNostosColors =
    NostosColors(
        isLight = false,
        background = Color(0xFF0D0E11),
        surface = Color(0xFF121318),
        surfaceAlt = Color(0xFF1D2027),
        text = Color(0xFFF0F1F4),
        muted = Color(0xFFC4C7D0),
        lightText = Color(0xFF8B909F),
        border = Color(0xFF2A2D37),
        primary = Color(0xFF8FBFAE),
        accent = Color(0xFF8FBFAE),
        coverScrim = Color(0x14FFFFFF),
        pens = DarkNostosPens,
    )
