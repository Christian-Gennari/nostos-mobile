package page.nostos.app.ui.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import page.nostos.app.R
import page.nostos.app.ui.components.LocalReducedMotion
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosChoiceRow
import page.nostos.app.ui.components.NostosIconAction
import page.nostos.app.ui.components.NostosSheet
import page.nostos.app.ui.components.NostosTextAction
import page.nostos.app.ui.components.rememberNostosHaptics
import page.nostos.app.ui.reader.epub.EpubReaderUiState
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import kotlin.math.roundToInt

/** What the selection popup shows and does, shared by the EPUB and PDF readers. */
class SelectionPopupState(
    /** The selection's box for a popup area of the given size, in pixels. */
    val bounds: (IntSize) -> PixelBounds?,
    /** True while the words still change under a finger, so the popup keeps out of the way. */
    val moving: Boolean,
    val saving: Boolean,
    val failed: Boolean,
    val passageStarted: Boolean,
    val repin: RepinUiState?,
    val onHighlight: (HighlightPen) -> Unit,
    val onAddNote: () -> Unit,
    val onCopy: () -> Unit,
    val onAsk: () -> Unit,
    /** Saves the selected words as a passage, or null where a highlight already is one. */
    val onSavePassage: (() -> Unit)?,
    val onMarkPassage: () -> Unit,
    val onDismiss: () -> Unit,
    val onSaveRepin: () -> Unit,
    /** Told when a sheet of the popup opens over the page, and when it closes. */
    val onSheetOpen: (Boolean) -> Unit = {},
)

@Composable
fun SelectionBarOverlay(
    state: EpubReaderUiState,
    actions: EpubReaderActions,
    modifier: Modifier = Modifier,
) {
    val selection = state.selection ?: return
    val density = LocalDensity.current
    ReaderSelectionPopup(
        state =
            SelectionPopupState(
                bounds = { selection.rect },
                moving = state.selectionMoving,
                saving = state.savingSelection,
                failed = state.selectionSaveFailed,
                passageStarted = state.passageMark != null,
                repin = state.repin,
                onHighlight = actions.onSaveHighlight,
                onAddNote = actions.onAddNote,
                onCopy = actions.onCopySelection,
                onAsk = actions.onAskNostos,
                onSavePassage = actions.onSavePassage,
                onMarkPassage = actions.onMarkPassage,
                onDismiss = actions.onDismissSelection,
                onSaveRepin = actions.onSaveRepin,
                onSheetOpen = actions.onChoosingPassage,
            ),
        modifier = modifier,
        topInset = WindowInsets.statusBars.getTop(density),
        bottomInset = WindowInsets.navigationBars.getBottom(density),
    )
}

/**
 * The popup beside selected words: a pen highlights at once, and one line of
 * actions does the rest. It sits above the words, or below them and clear of
 * the selection handles, and is placed from its measured size so it never jumps.
 */
@Composable
fun ReaderSelectionPopup(
    state: SelectionPopupState,
    modifier: Modifier = Modifier,
    topInset: Int = 0,
    bottomInset: Int = 0,
) {
    val reducedMotion = LocalReducedMotion.current
    var choosingPassage by remember { mutableStateOf(false) }
    val largeText = LocalDensity.current.fontScale >= NostosSizes.LARGE_TEXT_SCALE
    val popupWidth = if (largeText) ReaderSizes.selectionBarMaxWidth else ReaderSizes.selectionPopupWidth
    Layout(
        modifier = modifier.fillMaxSize(),
        content = {
            AnimatedVisibility(
                visible = !state.moving,
                enter = if (reducedMotion) EnterTransition.None else fadeIn(tween(ReaderSizes.SELECTION_POPUP_FADE_MS)),
                exit = if (reducedMotion) ExitTransition.None else fadeOut(tween(ReaderSizes.SELECTION_POPUP_FADE_MS)),
            ) {
                SelectionPopupCard(
                    state = state,
                    largeText = largeText,
                    onChoosePassage = { choosingPassage = true },
                )
            }
        },
    ) { measurables, constraints ->
        val margin = NostosSpacing.small.roundToPx()
        val width = minOf(constraints.maxWidth - 2 * margin, popupWidth.roundToPx()).coerceAtLeast(0)
        val popups = measurables.map { it.measure(Constraints(maxWidth = width)) }
        layout(constraints.maxWidth, constraints.maxHeight) {
            val area = IntSize(constraints.maxWidth, constraints.maxHeight)
            val middle = area.height / 2f
            val selection = state.bounds(area) ?: PixelBounds(0f, middle, area.width.toFloat(), middle)
            popups.forEach { popup ->
                val place =
                    SelectionBarPlacement.compute(
                        selection = selection,
                        viewportWidth = area.width.toFloat(),
                        viewportHeight = area.height.toFloat(),
                        barWidth = popup.width.toFloat(),
                        barHeight = popup.height.toFloat(),
                        margin = margin.toFloat(),
                        topInset = topInset.toFloat(),
                        bottomInset = bottomInset.toFloat(),
                        handleGap = ReaderSizes.selectionHandleGap.toPx(),
                    )
                popup.place(place.x.roundToInt(), place.y.roundToInt())
            }
        }
    }
    if (choosingPassage) {
        DisposableEffect(Unit) {
            state.onSheetOpen(true)
            onDispose { state.onSheetOpen(false) }
        }
        PassageChoiceSheet(
            onSave = {
                choosingPassage = false
                state.onSavePassage?.invoke()
            },
            onStart = {
                choosingPassage = false
                state.onMarkPassage()
            },
            onDismiss = { choosingPassage = false },
        )
    }
}

@Composable
private fun SelectionPopupCard(
    state: SelectionPopupState,
    largeText: Boolean,
    onChoosePassage: () -> Unit,
) {
    val colors = NostosTheme.colors
    val shape = RoundedCornerShape(ReaderSizes.selectionBarCorner)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .shadow(ReaderSizes.selectionBarShadow, shape)
                .background(colors.surface, shape)
                .border(NostosSpacing.hairline, colors.border, shape)
                .padding(ReaderSizes.selectionBarPadding),
    ) {
        val repin = state.repin
        if (repin != null) {
            RepinActions(
                repin = repin,
                enabled = !state.saving && !repin.saving,
                onCancel = state.onDismiss,
                onSave = state.onSaveRepin,
            )
        } else {
            HighlightPens(enabled = !state.saving, onHighlight = state.onHighlight)
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = NostosSpacing.xSmall)
                        .heightIn(min = NostosSpacing.hairline)
                        .background(colors.border),
            )
            SelectionActions(state = state, largeText = largeText, onChoosePassage = onChoosePassage)
            if (state.failed) {
                Text(
                    text = stringResource(R.string.reader_selection_save_failed),
                    modifier = Modifier.padding(NostosSpacing.small),
                    style = NostosType.detailMuted,
                    color = colors.error,
                )
            }
        }
    }
}

/** The four pens. One tap highlights the selected words in that colour. */
@Composable
private fun HighlightPens(
    enabled: Boolean,
    onHighlight: (HighlightPen) -> Unit,
) {
    val colors = NostosTheme.colors
    val haptics = rememberNostosHaptics()
    Row(modifier = Modifier.fillMaxWidth().alpha(if (enabled) 1f else ReaderSizes.DISABLED_ALPHA)) {
        HighlightPen.entries.forEach { pen ->
            val description = stringResource(R.string.reader_pen_description, stringResource(pen.labelRes()))
            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .heightIn(min = NostosSizes.touchTarget)
                        .clip(RoundedCornerShape(NostosSizes.corner))
                        .clickable(enabled = enabled, role = Role.Button) {
                            haptics.confirmAction()
                            onHighlight(pen)
                        }.semantics { contentDescription = description },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier =
                        Modifier
                            .size(ReaderSizes.penDot)
                            .background(pen.composeColor(), CircleShape)
                            .border(NostosSpacing.hairline, colors.border, CircleShape),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SelectionActions(
    state: SelectionPopupState,
    largeText: Boolean,
    onChoosePassage: () -> Unit,
) {
    val enabled = !state.saving
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
        maxItemsInEachRow = if (largeText) ACTIONS_PER_LINE_LARGE_TEXT else Int.MAX_VALUE,
    ) {
        val cell = Modifier.weight(1f)
        NostosIconAction(
            label = stringResource(R.string.reader_action_note_short),
            description = stringResource(R.string.reader_action_add_note),
            painter = painterResource(R.drawable.ic_notes),
            onClick = state.onAddNote,
            modifier = cell,
            enabled = enabled,
        )
        NostosIconAction(
            label = stringResource(R.string.notes_copy),
            painter = painterResource(R.drawable.ic_copy),
            onClick = state.onCopy,
            modifier = cell,
            enabled = enabled,
        )
        if (state.passageStarted) {
            NostosIconAction(
                label = stringResource(R.string.reader_action_end_short),
                description = stringResource(R.string.reader_action_complete_passage),
                painter = painterResource(R.drawable.ic_check),
                onClick = state.onMarkPassage,
                modifier = cell,
                enabled = enabled,
            )
        } else {
            NostosIconAction(
                label = stringResource(R.string.reader_action_passage_short),
                description =
                    stringResource(
                        if (state.onSavePassage != null) {
                            R.string.reader_action_save_passage
                        } else {
                            R.string.reader_action_mark_passage
                        },
                    ),
                painter = painterResource(R.drawable.ic_passage),
                onClick = if (state.onSavePassage != null) onChoosePassage else state.onMarkPassage,
                modifier = cell,
                enabled = enabled,
            )
        }
        NostosIconAction(
            label = stringResource(R.string.reader_action_ask),
            painter = painterResource(R.drawable.ic_sparkle),
            onClick = state.onAsk,
            modifier = cell,
            enabled = enabled,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RepinActions(
    repin: RepinUiState,
    enabled: Boolean,
    onCancel: () -> Unit,
    onSave: () -> Unit,
) {
    if (repin.failed) {
        Text(
            text = stringResource(R.string.reader_repin_failed),
            modifier = Modifier.padding(NostosSpacing.small),
            style = NostosType.detailMuted,
            color = NostosTheme.colors.error,
        )
    }
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        NostosTextAction(
            text = stringResource(R.string.action_cancel),
            onClick = onCancel,
            enabled = enabled,
        )
        NostosButton(
            text = stringResource(if (repin.saving) R.string.pdf_saving else R.string.reader_repin_here),
            onClick = onSave,
            enabled = enabled,
        )
    }
}

/** The two ways to keep a passage: these words, or a longer stretch marked at both ends. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PassageChoiceSheet(
    onSave: () -> Unit,
    onStart: () -> Unit,
    onDismiss: () -> Unit,
) {
    NostosSheet(onDismissRequest = onDismiss) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = NostosSpacing.screen)
                    .padding(bottom = NostosSpacing.xScreen),
            verticalArrangement = Arrangement.spacedBy(NostosSpacing.small),
        ) {
            ReaderSheetHeader(
                title = stringResource(R.string.reader_action_save_passage),
                onClose = onDismiss,
            )
            val chevron: @Composable () -> Unit = {
                Icon(
                    painter = painterResource(R.drawable.ic_caret_right),
                    contentDescription = null,
                    modifier = Modifier.size(NostosSizes.choiceIconSize),
                    tint = NostosTheme.colors.muted,
                )
            }
            NostosChoiceRow(
                title = stringResource(R.string.reader_passage_choice_words_title),
                subtitle = stringResource(R.string.reader_passage_choice_words_body),
                leadingIcon = painterResource(R.drawable.ic_passage),
                trailing = chevron,
                onClick = onSave,
            )
            NostosChoiceRow(
                title = stringResource(R.string.reader_passage_choice_longer_title),
                subtitle = stringResource(R.string.reader_passage_choice_longer_body),
                leadingIcon = painterResource(R.drawable.ic_arrow_right),
                trailing = chevron,
                onClick = onStart,
            )
        }
    }
}

private const val ACTIONS_PER_LINE_LARGE_TEXT = 2
