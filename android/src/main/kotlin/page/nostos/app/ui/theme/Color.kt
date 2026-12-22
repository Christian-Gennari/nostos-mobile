package page.nostos.app.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/** The brand green. It does not change with the theme. */
val NostosBrand = Color(0xFF293E32)

// Highlight pens from docs/design.md. Text on a pen is always dark.
val SagePen = Color(0xFFB7E4CF)
val AmberPen = Color(0xFFFFDA00)
val BluePen = Color(0xFFBCD9F2)
val RosePen = Color(0xFFF7C6D9)
val PenInk = Color(0xFF121316)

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
)

internal val LightNostosColors =
    NostosColors(
        isLight = true,
        background = Color(0xFFFBFBFC),
        surface = Color(0xFFFFFFFF),
        surfaceAlt = Color(0xFFF3F3F4),
        text = Color(0xFF121316),
        muted = Color(0xFF4A4D54),
        lightText = Color(0xFF6A6B6F),
        border = Color(0xFFE5E7EB),
        primary = Color(0xFF121316),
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
    )

internal val DarkNostosColors =
    NostosColors(
        isLight = false,
        background = Color(0xFF0D0E11),
        surface = Color(0xFF121318),
        surfaceAlt = Color(0xFF181A20),
        text = Color(0xFFF0F1F4),
        muted = Color(0xFFC4C7D0),
        lightText = Color(0xFF8B909F),
        border = Color(0xFF2A2D37),
        primary = Color(0xFF8FBFAE),
    )
