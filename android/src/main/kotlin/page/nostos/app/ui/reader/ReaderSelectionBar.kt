package page.nostos.app.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import page.nostos.app.R
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosIconButton
import page.nostos.app.ui.components.NostosTextAction
import page.nostos.app.ui.reader.epub.EpubReaderUiState
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import kotlin.math.roundToInt

/**
 * Floating selection bar drawn above or below the selected words, never on
 * top of them. All four Nostos pens, Copy, Add note, Highlight and Save
 * passage are reachable with 48 dp targets.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SelectionBarOverlay(
    state: EpubReaderUiState,
    actions: EpubReaderActions,
    modifier: Modifier = Modifier,
) {
    val selection = state.selection ?: return
    val colors = NostosTheme.colors
    val shape = RoundedCornerShape(ReaderSizes.selectionBarCorner)
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val marginPx = with(density) { NostosSpacing.small.toPx() }
        val topInsetPx = WindowInsets.statusBars.getTop(density).toFloat()
        val bottomInsetPx = WindowInsets.navigationBars.getBottom(density).toFloat()
        val maxWidthPx = with(density) { ReaderSizes.selectionBarMaxWidth.toPx() }
        val barWidthPx = minOf(constraints.maxWidth.toFloat() - 2f * marginPx, maxWidthPx).coerceAtLeast(0f)
        val barMaxWidthDp =
            minOf(maxWidth - NostosSpacing.small * 2, ReaderSizes.selectionBarMaxWidth)
                .coerceAtLeast(NostosSpacing.small)
        var barSize by remember(selection.cfi) { mutableStateOf(IntSize.Zero) }
        val bounds =
            selection.rect ?: PixelBounds(
                left = 0f,
                top = constraints.maxHeight * 0.5f,
                right = constraints.maxWidth.toFloat(),
                bottom = constraints.maxHeight * 0.5f,
            )
        val placement =
            remember(bounds, constraints, barSize, density, topInsetPx, bottomInsetPx) {
                val width = if (barSize.width > 0) barSize.width.toFloat() else barWidthPx
                val height =
                    if (barSize.height > 0) {
                        barSize.height.toFloat()
                    } else {
                        with(density) { ReaderSizes.selectionBarEstimatedHeight.toPx() }
                    }
                SelectionBarPlacement.compute(
                    selection = bounds,
                    viewportWidth = constraints.maxWidth.toFloat(),
                    viewportHeight = constraints.maxHeight.toFloat(),
                    barWidth = width,
                    barHeight = height,
                    margin = marginPx,
                    topInset = topInsetPx,
                    bottomInset = bottomInsetPx,
                )
            }
        Column(
            modifier =
                Modifier
                    .align(Alignment.TopStart)
                    .offset { IntOffset(placement.x.roundToInt(), placement.y.roundToInt()) }
                    .widthIn(max = barMaxWidthDp)
                    .onSizeChanged { barSize = it }
                    .shadow(ReaderSizes.selectionBarShadow, shape)
                    .background(colors.surface, shape)
                    .border(NostosSpacing.hairline, colors.border, shape)
                    .padding(ReaderSizes.selectionBarPadding),
            verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
        ) {
            if (state.repin != null) {
                val repin = state.repin
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
                    verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    NostosTextAction(
                        text = stringResource(R.string.action_cancel),
                        onClick = actions.onDismissSelection,
                        enabled = !repin.saving,
                    )
                    NostosButton(
                        text =
                            stringResource(
                                if (repin.saving) R.string.pdf_saving else R.string.reader_repin_here,
                            ),
                        onClick = actions.onSaveRepin,
                        enabled = !repin.saving,
                    )
                }
                if (repin.failed) {
                    Text(
                        text = stringResource(R.string.reader_repin_failed),
                        style = NostosType.detailMuted,
                        color = colors.error,
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PenSelectorRow(
                        selected = state.selectionPen,
                        onSelect = actions.onPenSelect,
                        modifier = Modifier.weight(1f),
                    )
                    NostosIconButton(
                        painter = painterResource(R.drawable.ic_copy),
                        contentDescription = stringResource(R.string.notes_copy),
                        onClick = actions.onCopySelection,
                        tint = colors.muted,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    NostosButton(
                        text = stringResource(R.string.reader_action_add_note),
                        onClick = actions.onAddNote,
                        enabled = !state.savingSelection,
                        style = NostosButtonStyle.Outline,
                        modifier = Modifier.weight(1f),
                    )
                    NostosButton(
                        text = stringResource(R.string.reader_action_highlight),
                        onClick = actions.onSaveHighlight,
                        enabled = !state.savingSelection,
                        modifier = Modifier.weight(1f),
                    )
                }
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    NostosTextAction(
                        text = stringResource(R.string.reader_action_save_passage),
                        onClick = actions.onSavePassage,
                        enabled = !state.savingSelection,
                    )
                    NostosTextAction(
                        text =
                            stringResource(
                                if (state.passageMark != null) {
                                    R.string.reader_action_complete_passage
                                } else {
                                    R.string.reader_action_mark_passage
                                },
                            ),
                        onClick = actions.onMarkPassage,
                        enabled = !state.savingSelection,
                    )
                    NostosTextAction(
                        text = stringResource(R.string.reader_action_ask),
                        onClick = actions.onAskNostos,
                        enabled = !state.savingSelection,
                    )
                }
            }
        }
    }
}
