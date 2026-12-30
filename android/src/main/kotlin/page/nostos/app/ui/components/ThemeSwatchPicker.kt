package page.nostos.app.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import page.nostos.app.R
import page.nostos.app.ui.reader.ReaderTheme
import page.nostos.app.ui.reader.nostosColors
import page.nostos.app.ui.theme.DarkNostosColors
import page.nostos.app.ui.theme.LightNostosColors
import page.nostos.app.ui.theme.MistNostosColors
import page.nostos.app.ui.theme.NewsreaderFontFamily
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.app.ui.theme.SepiaNostosColors
import page.nostos.app.ui.theme.StudyNostosColors
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.app.ui.theme.TrueBlackNostosColors

private val SwatchSlotWidth = NostosSizes.touchTarget
private val SwatchRingSize = 42.dp
private val SwatchCircleSize = 34.dp
private val SwatchGlyphSizeDp = 14.dp

/**
 * Circular `Aa` theme swatch picker matching the Nostos web app's theme picker:
 * a single calm horizontal row of paper/ink swatches with double-ring selection
 * and a single descriptive caption underneath.
 */
@Composable
fun AppThemeSwatchPicker(
    selected: ThemeMode,
    onSelect: (ThemeMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier =
                Modifier
                    .bleedHorizontally(NostosSizes.swatchRowBleed)
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .testTag("theme-swatch-row"),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ThemeMode.entries.forEach { mode ->
                val label = stringResource(themeModeLabel(mode))
                val isSelected = selected == mode
                if (mode == ThemeMode.System) {
                    SystemThemeSwatch(
                        label = label,
                        selected = isSelected,
                        onClick = { onSelect(mode) },
                        modifier = Modifier.testTag("theme-swatch-${mode.storageValue}"),
                    )
                } else {
                    val palette = mode.previewColors()
                    ThemeCircleSwatch(
                        label = label,
                        paper = palette.background,
                        ink = palette.text,
                        border = palette.border,
                        selected = isSelected,
                        onClick = { onSelect(mode) },
                        modifier = Modifier.testTag("theme-swatch-${mode.storageValue}"),
                    )
                }
            }
        }
        Spacer(Modifier.height(NostosSpacing.xSmall))
        Text(
            text =
                stringResource(
                    R.string.book_meta_join,
                    stringResource(themeModeLabel(selected)),
                    stringResource(themeModeCaption(selected)),
                ),
            style = NostosType.detailMuted,
            color = colors.muted,
        )
    }
}

/** Draws [amount] wider than the parent on both sides, into the screen margin. */
private fun Modifier.bleedHorizontally(amount: Dp): Modifier =
    layout { measurable, constraints ->
        val extra = amount.roundToPx() * 2
        val placeable =
            measurable.measure(
                constraints.copy(
                    minWidth = constraints.minWidth + extra,
                    maxWidth = constraints.maxWidth + extra,
                ),
            )
        layout(placeable.width - extra, placeable.height) { placeable.place(-extra / 2, 0) }
    }

/**
 * Circular `Aa` reading-theme swatch picker for the EPUB reader's View Settings sheet.
 */
@Composable
fun ReaderThemeSwatchPicker(
    selected: ReaderTheme,
    onSelect: (ReaderTheme) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .testTag("reader-theme-swatch-row"),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ReaderTheme.entries.forEach { theme ->
                val palette = theme.nostosColors()
                ThemeCircleSwatch(
                    label = stringResource(readerThemeSwatchLabel(theme)),
                    paper = palette.background,
                    ink = palette.text,
                    border = palette.border,
                    selected = selected == theme,
                    onClick = { onSelect(theme) },
                    modifier = Modifier.testTag("reader-theme-swatch-${theme.storageValue}"),
                )
            }
        }
        Spacer(Modifier.height(NostosSpacing.xSmall))
        Text(
            text =
                stringResource(
                    R.string.book_meta_join,
                    stringResource(readerThemeSwatchLabel(selected)),
                    stringResource(readerThemeSwatchCaption(selected)),
                ),
            style = NostosType.detailMuted,
            color = colors.muted,
            modifier = Modifier.padding(start = NostosSpacing.xSmall),
        )
    }
}

@Composable
private fun ThemeCircleSwatch(
    label: String,
    paper: Color,
    ink: Color,
    border: Color,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    val state = stringResource(if (selected) R.string.settings_selected else R.string.state_not_selected)
    val glyphSize = with(LocalDensity.current) { SwatchGlyphSizeDp.toSp() }
    Box(
        modifier =
            modifier
                .size(width = SwatchSlotWidth, height = NostosSizes.touchTarget)
                .clip(CircleShape)
                .selectable(
                    selected = selected,
                    role = Role.RadioButton,
                    onClick = onClick,
                ).semantics {
                    contentDescription = label
                    stateDescription = state
                },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier =
                Modifier
                    .size(SwatchRingSize)
                    .then(
                        if (selected) {
                            Modifier.border(2.dp, colors.accent, CircleShape)
                        } else {
                            Modifier
                        },
                    ),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier =
                    Modifier
                        .size(SwatchCircleSize)
                        .clip(CircleShape)
                        .background(paper)
                        .border(NostosSpacing.hairline, border, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Aa",
                    color = ink,
                    fontFamily = NewsreaderFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = glyphSize,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun SystemThemeSwatch(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    val state = stringResource(if (selected) R.string.settings_selected else R.string.state_not_selected)
    val glyphSize = with(LocalDensity.current) { SwatchGlyphSizeDp.toSp() }
    val dayPaper = LightNostosColors.background
    val dayInk = LightNostosColors.text
    val nightPaper = DarkNostosColors.background
    val nightInk = DarkNostosColors.text
    Box(
        modifier =
            modifier
                .size(width = SwatchSlotWidth, height = NostosSizes.touchTarget)
                .clip(CircleShape)
                .selectable(
                    selected = selected,
                    role = Role.RadioButton,
                    onClick = onClick,
                ).semantics {
                    contentDescription = label
                    stateDescription = state
                },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier =
                Modifier
                    .size(SwatchRingSize)
                    .then(
                        if (selected) {
                            Modifier.border(2.dp, colors.accent, CircleShape)
                        } else {
                            Modifier
                        },
                    ),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier =
                    Modifier
                        .size(SwatchCircleSize)
                        .clip(CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val half = size.width / 2f
                    drawRect(color = dayPaper, topLeft = Offset.Zero, size = Size(half, size.height))
                    drawRect(color = nightPaper, topLeft = Offset(half, 0f), size = Size(size.width - half, size.height))
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = "A",
                        color = dayInk,
                        fontFamily = NewsreaderFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = glyphSize,
                        maxLines = 1,
                    )
                    Text(
                        text = "a",
                        color = nightInk,
                        fontFamily = NewsreaderFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = glyphSize,
                        maxLines = 1,
                    )
                }
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .border(
                                NostosSpacing.hairline,
                                colors.controlBorder.copy(alpha = 0.65f),
                                CircleShape,
                            ),
                )
            }
        }
    }
}

private fun ThemeMode.previewColors() =
    when (this) {
        ThemeMode.System -> LightNostosColors
        ThemeMode.Light -> LightNostosColors
        ThemeMode.Sepia -> SepiaNostosColors
        ThemeMode.Mist -> MistNostosColors
        ThemeMode.Study -> StudyNostosColors
        ThemeMode.Dark -> DarkNostosColors
        ThemeMode.TrueBlack -> TrueBlackNostosColors
    }

@StringRes
private fun themeModeLabel(mode: ThemeMode): Int =
    when (mode) {
        ThemeMode.System -> R.string.settings_theme_system
        ThemeMode.Light -> R.string.settings_theme_light
        ThemeMode.Sepia -> R.string.settings_theme_sepia
        ThemeMode.Mist -> R.string.settings_theme_mist
        ThemeMode.Study -> R.string.settings_theme_study
        ThemeMode.Dark -> R.string.settings_theme_dark
        ThemeMode.TrueBlack -> R.string.settings_theme_true_black
    }

@StringRes
private fun themeModeCaption(mode: ThemeMode): Int =
    when (mode) {
        ThemeMode.System -> R.string.settings_theme_system_caption
        ThemeMode.Light -> R.string.settings_theme_caption_light
        ThemeMode.Sepia -> R.string.settings_theme_caption_sepia
        ThemeMode.Mist -> R.string.settings_theme_caption_mist
        ThemeMode.Study -> R.string.settings_theme_caption_study
        ThemeMode.Dark -> R.string.settings_theme_caption_dark
        ThemeMode.TrueBlack -> R.string.settings_theme_caption_true_black
    }

@StringRes
private fun readerThemeSwatchLabel(theme: ReaderTheme): Int =
    when (theme) {
        ReaderTheme.Light -> R.string.reader_theme_light
        ReaderTheme.Sepia -> R.string.reader_theme_sepia
        ReaderTheme.Mist -> R.string.reader_theme_mist
        ReaderTheme.Study -> R.string.reader_theme_study
        ReaderTheme.Dark -> R.string.reader_theme_dark
        ReaderTheme.TrueBlack -> R.string.reader_theme_true_black
    }

@StringRes
private fun readerThemeSwatchCaption(theme: ReaderTheme): Int =
    when (theme) {
        ReaderTheme.Light -> R.string.settings_theme_caption_light
        ReaderTheme.Sepia -> R.string.settings_theme_caption_sepia
        ReaderTheme.Mist -> R.string.settings_theme_caption_mist
        ReaderTheme.Study -> R.string.settings_theme_caption_study
        ReaderTheme.Dark -> R.string.settings_theme_caption_dark
        ReaderTheme.TrueBlack -> R.string.settings_theme_caption_true_black
    }
