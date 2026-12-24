package page.nostos.app.ui.theme

import androidx.compose.runtime.Composable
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
val DarkSearchMark = Color(0xFF4B3D12)

// Topic kind palette from the web app (--map-kind-1..12 and --map-kind-none).
val TopicKindLightColors: List<Color> =
    listOf(
        Color(0xFFC74A4F),
        Color(0xFFBD5A02),
        Color(0xFF9E7207),
        Color(0xFF7E8008),
        Color(0xFF3A902B),
        Color(0xFF0E8F71),
        Color(0xFF028B92),
        Color(0xFF0C85B1),
        Color(0xFF4076D8),
        Color(0xFF7D64D0),
        Color(0xFFA455B3),
        Color(0xFFBD4A86),
    )
val TopicKindDarkColors: List<Color> =
    listOf(
        Color(0xFFE17172),
        Color(0xFFDB7C3F),
        Color(0xFFC48D02),
        Color(0xFF9DA020),
        Color(0xFF64AD58),
        Color(0xFF0BB28D),
        Color(0xFF13ADB5),
        Color(0xFF09A6DC),
        Color(0xFF6597EE),
        Color(0xFF9987E7),
        Color(0xFFBF79CC),
        Color(0xFFD871A3),
    )
val TopicKindLightNone = Color(0xFF6F737C)
val TopicKindDarkNone = Color(0xFF8A8F99)

private val topicKindKeyRegex = Regex("^(?:map-)?kind-(1[0-2]|[1-9])$")

/** Zero-based palette index for `kind-1`..`kind-12`, or null for untyped. */
fun topicKindIndex(colorKey: String?): Int? {
    val match = topicKindKeyRegex.matchEntire(colorKey?.trim().orEmpty()) ?: return null
    return match.groupValues[1].toInt() - 1
}

/** Resolves a topic kind colour key against the selected theme's web palette. */
fun topicKindColor(
    colorKey: String?,
    isLight: Boolean,
): Color {
    val palette = if (isLight) TopicKindLightColors else TopicKindDarkColors
    val index = topicKindIndex(colorKey)
    if (index == null) return if (isLight) TopicKindLightNone else TopicKindDarkNone
    return palette.getOrElse(index) { if (isLight) TopicKindLightNone else TopicKindDarkNone }
}

/** Resolves a topic kind colour key against the current theme's web palette. */
@Composable
fun topicKindColor(colorKey: String?): Color {
    val colors = NostosTheme.colors
    return topicKindColor(colorKey, colors.isLight)
}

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

internal val SepiaNostosPens =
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

/** Mist's cool slate ink on the dark editorial mark. */
internal val MistNostosPens =
    DarkNostosPens.copy(ink = Color(0xFFDDE0E6))

/** Writer's Study's warm cream ink on the dark amber mark. */
internal val StudyNostosPens =
    DarkNostosPens.copy(ink = Color(0xFFF1E6D3))

internal val TrueBlackNostosPens =
    DarkNostosPens.copy(ink = Color(0xFFF2F3F5))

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
    val error: Color,
    val dockSurface: Color,
    val dockPill: Color,
    val coverScrim: Color,
    val pens: NostosPens,
    val scrim: Color = Color(0x52000000),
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
        controlBorder = Color(0xFF8A8780),
        primary = Color(0xFF121316),
        onPrimary = Color(0xFFFFFFFF),
        accent = NostosBrand,
        error = Color(0xFFB43B32),
        dockSurface = Color(0xFFFFFFFF),
        dockPill = Color(0xFFEEEEEF),
        coverScrim = Color(0x14000000),
        pens = LightNostosPens,
        scrim = Color(0x52000000),
    )

/** Sepia: warm cream parchment with brown-black ink and the brand forest accent. */
internal val SepiaNostosColors =
    NostosColors(
        isLight = true,
        background = Color(0xFFFBF5EB),
        surface = Color(0xFFFEFBF5),
        surfaceAlt = Color(0xFFF5EDE1),
        text = Color(0xFF2B2118),
        muted = Color(0xFF574A3E),
        lightText = Color(0xFF716558),
        border = Color(0xFFE6DFD3),
        controlBorder = Color(0xFF8E8172),
        primary = Color(0xFF382B21),
        onPrimary = Color(0xFFFEFBF5),
        accent = NostosBrand,
        error = Color(0xFFA5352B),
        dockSurface = Color(0xFFFEFBF5),
        dockPill = Color(0xFFEDE4D6),
        coverScrim = Color(0x14000000),
        pens = SepiaNostosPens,
        scrim = Color(0x52000000),
    )

/** Mist: the cool slate dark palette from the Studio page themes. */
internal val MistNostosColors =
    NostosColors(
        isLight = false,
        background = Color(0xFF16181C),
        surface = Color(0xFF1E2026),
        surfaceAlt = Color(0xFF24272D),
        text = Color(0xFFC8CCD4),
        muted = Color(0xFFA9ADB6),
        lightText = Color(0xFF989DA7),
        border = Color(0xFF33363D),
        controlBorder = Color(0xFF6A7284),
        primary = Color(0xFFDDE0E6),
        onPrimary = Color(0xFF16181C),
        accent = Color(0xFF8494B0),
        error = Color(0xFFE3817B),
        dockSurface = Color(0xFF272A31),
        dockPill = Color(0xFF383C45),
        coverScrim = Color(0x14FFFFFF),
        pens = MistNostosPens,
        scrim = Color(0x88000000),
    )

/** Writer's Study: warm espresso paper with cream ink and an amber accent. */
internal val StudyNostosColors =
    NostosColors(
        isLight = false,
        background = Color(0xFF141210),
        surface = Color(0xFF1A1814),
        surfaceAlt = Color(0xFF201D18),
        text = Color(0xFFE4D5BF),
        muted = Color(0xFFBCAE96),
        lightText = Color(0xFF9C917C),
        border = Color(0xFF3A342C),
        controlBorder = Color(0xFF7D6E58),
        primary = Color(0xFFF1E6D3),
        onPrimary = Color(0xFF141210),
        accent = Color(0xFFC9953E),
        error = Color(0xFFE58875),
        dockSurface = Color(0xFF24201B),
        dockPill = Color(0xFF3B342B),
        coverScrim = Color(0x14FFFFFF),
        pens = StudyNostosPens,
        scrim = Color(0x88000000),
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
        controlBorder = Color(0xFF62697A),
        primary = Color(0xFFF0F1F4),
        onPrimary = Color(0xFF0D0E11),
        accent = Color(0xFFA9CFC2),
        error = Color(0xFFEB837C),
        dockSurface = Color(0xFF22252F),
        dockPill = Color(0xFF313646),
        coverScrim = Color(0x14FFFFFF),
        pens = DarkNostosPens,
        scrim = Color(0x88000000),
    )

/** True black OLED tokens; every text and control token keeps WCAG AA contrast. */
internal val TrueBlackNostosColors =
    NostosColors(
        isLight = false,
        background = Color(0xFF000000),
        surface = Color(0xFF08080A),
        surfaceAlt = Color(0xFF121216),
        text = Color(0xFFF2F3F5),
        muted = Color(0xFFC9CCD4),
        lightText = Color(0xFFA0A5B2),
        border = Color(0xFF262A33),
        controlBorder = Color(0xFF5A6173),
        primary = Color(0xFFF2F3F5),
        onPrimary = Color(0xFF000000),
        accent = Color(0xFFA9CFC2),
        error = Color(0xFFF28B82),
        dockSurface = Color(0xFF08080A),
        dockPill = Color(0xFF22242C),
        coverScrim = Color(0x14FFFFFF),
        pens = TrueBlackNostosPens,
        scrim = Color(0x99000000),
    )
