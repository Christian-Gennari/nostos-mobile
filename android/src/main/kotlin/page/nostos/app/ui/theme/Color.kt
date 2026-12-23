package page.nostos.app.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/** The brand green. It does not change with the theme. */
val NostosBrand = Color(0xFF293E32)

// Highlight pen colours from the Nostos web app (--highlight-*).
// Used directly on the square left quote rail in every theme.
val SagePen = Color(0xFFB7E4CF)
val AmberPen = Color(0xFFFFDA00)
val BluePen = Color(0xFFBCD9F2)
val RosePen = Color(0xFFF7C6D9)
val PenInk = Color(0xFF121316)

// Soft inline search-match mark that keeps >= 4.5:1 text contrast in every theme.
val LightSearchMark = Color(0xFFFFE766)
val DarkSearchMark = Color(0x59FFE766)

/** The highlight rail pens and inline search-match mark for one theme. */
@Immutable
data class NostosPens(
    val sage: Color,
    val amber: Color,
    val blue: Color,
    val rose: Color,
    val ink: Color,
    val searchMark: Color = amber,
)

internal val LightNostosPens =
    NostosPens(
        sage = SagePen,
        amber = AmberPen,
        blue = BluePen,
        rose = RosePen,
        ink = PenInk,
        searchMark = LightSearchMark,
    )

internal val PaperNostosPens =
    LightNostosPens.copy(ink = Color(0xFF2B2118))

internal val DarkNostosPens =
    NostosPens(
        sage = SagePen,
        amber = AmberPen,
        blue = BluePen,
        rose = RosePen,
        ink = Color(0xFFF0F1F4),
        searchMark = DarkSearchMark,
    )

/** The colours of one theme, synced with the Nostos web app tokens. */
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
    val controlBorder: Color,
    val primary: Color,
    val onPrimary: Color,
    val accent: Color,
    val dockSurface: Color,
    val dockPill: Color,
    val coverScrim: Color,
    val pens: NostosPens,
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
        controlBorder = Color(0xFFD1D5DB),
        primary = Color(0xFF121316),
        onPrimary = Color(0xFFFFFFFF),
        accent = NostosBrand,
        dockSurface = Color(0xFFFFFFFF),
        dockPill = Color(0xFFEEEEEF),
        coverScrim = Color(0x14000000),
        pens = LightNostosPens,
    )

internal val PaperNostosColors =
    NostosColors(
        isLight = true,
        background = Color(0xFFFBF5EB),
        surface = Color(0xFFFEFBF5),
        surfaceAlt = Color(0xFFF5EDE1),
        text = Color(0xFF2B2118),
        muted = Color(0xFF574A3E),
        lightText = Color(0xFF716558),
        border = Color(0xFFE6DFD3),
        controlBorder = Color(0xFFD6CCBC),
        primary = Color(0xFF382B21),
        onPrimary = Color(0xFFFEFBF5),
        accent = NostosBrand,
        dockSurface = Color(0xFFFEFBF5),
        dockPill = Color(0xFFEFE7D9),
        coverScrim = Color(0x14000000),
        pens = PaperNostosPens,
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
        controlBorder = Color(0xFF3D4252),
        primary = Color(0xFFF0F1F4),
        onPrimary = Color(0xFF0D0E11),
        accent = Color(0xFFA9CFC2),
        dockSurface = Color(0xFF22252F),
        dockPill = Color(0xFF313646),
        coverScrim = Color(0x14FFFFFF),
        pens = DarkNostosPens,
    )
