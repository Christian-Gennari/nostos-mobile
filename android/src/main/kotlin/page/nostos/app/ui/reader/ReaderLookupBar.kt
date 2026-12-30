package page.nostos.app.ui.reader

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.delay
import page.nostos.app.R
import page.nostos.app.readalong.ReadAlongUiState
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosCompactButton
import page.nostos.app.ui.components.NostosDialog
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.shared.lookup.LookupEntryStatus
import page.nostos.shared.lookup.LookupState

/** Callbacks of the persistent lookup bar and its temporary states. */
data class ReaderLookupActions(
    val onGoBack: () -> Unit = {},
    val onReadFromHere: () -> Unit = {},
    val onUndo: () -> Unit = {},
    val onDismissUndo: () -> Unit = {},
    val onRequestReadAgain: () -> Unit = {},
    val onCancelReadAgain: () -> Unit = {},
    val onConfirmReadAgain: () -> Unit = {},
    val onContinueResumeOffer: () -> Unit = {},
    val onDismissResumeOffer: () -> Unit = {},
)

/**
 * Persistent lookup bar. It stays visible while reader chrome is hidden and
 * offers the two safe choices: return to the saved place, or move it. After a
 * move it offers Undo for a few seconds and then goes away by itself.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReaderLookupBar(
    lookup: LookupState,
    actions: ReaderLookupActions,
    modifier: Modifier = Modifier,
) {
    val active = lookup.active
    val moveUndo = lookup.moveUndo
    val colors = NostosTheme.colors
    val shape = RoundedCornerShape(ReaderSizes.lookupBarCorner)
    val dismissUndo by rememberUpdatedState(actions.onDismissUndo)
    val accessibility = LocalAccessibilityManager.current
    // Undo is a short offer. It also runs out behind a new lookup, so an old move never comes back.
    LaunchedEffect(moveUndo) {
        if (moveUndo == null) return@LaunchedEffect
        delay(
            accessibility?.calculateRecommendedTimeoutMillis(
                originalTimeoutMillis = ReaderSizes.LOOKUP_UNDO_MS,
                containsText = true,
                containsControls = true,
            ) ?: ReaderSizes.LOOKUP_UNDO_MS,
        )
        dismissUndo()
    }
    when {
        active != null -> {
            Surface(
                modifier =
                    modifier
                        .widthIn(max = ReaderSizes.lookupBarMaxWidth)
                        .fillMaxWidth()
                        .testTag("reader-lookup-bar"),
                shape = shape,
                color = colors.surface,
                contentColor = colors.text,
                tonalElevation = ReaderSizes.lookupBarElevation,
                shadowElevation = ReaderSizes.lookupBarShadow,
                border = BorderStroke(NostosSpacing.hairline, colors.border),
            ) {
                FlowRow(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = NostosSpacing.medium, vertical = NostosSpacing.xSmall)
                            .semantics { liveRegion = LiveRegionMode.Polite },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.Center,
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text =
                            stringResource(
                                when (active.status) {
                                    LookupEntryStatus.Finished -> R.string.reader_lookup_finished
                                    LookupEntryStatus.NotStarted -> R.string.reader_lookup_not_started
                                    LookupEntryStatus.Started -> R.string.reader_lookup_looking_up
                                },
                            ),
                        style = NostosType.detailMuted,
                        color = colors.muted,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        when (active.status) {
                            LookupEntryStatus.Finished -> {
                                NostosCompactButton(
                                    text = stringResource(R.string.reader_lookup_read_again),
                                    onClick = actions.onRequestReadAgain,
                                    style = NostosButtonStyle.Primary,
                                    modifier = Modifier.testTag("reader-lookup-read-again"),
                                )
                            }

                            LookupEntryStatus.NotStarted -> {
                                NostosCompactButton(
                                    text = stringResource(R.string.reader_lookup_read_from_here),
                                    onClick = actions.onReadFromHere,
                                    style = NostosButtonStyle.Primary,
                                    modifier = Modifier.testTag("reader-lookup-read-from-here"),
                                )
                            }

                            LookupEntryStatus.Started -> {
                                NostosCompactButton(
                                    text = stringResource(R.string.reader_lookup_go_back),
                                    onClick = actions.onGoBack,
                                    style = NostosButtonStyle.Outline,
                                    modifier = Modifier.testTag("reader-lookup-go-back"),
                                )
                                NostosCompactButton(
                                    text = stringResource(R.string.reader_lookup_read_from_here),
                                    onClick = actions.onReadFromHere,
                                    style =
                                        if (active.emphasized) {
                                            NostosButtonStyle.Primary
                                        } else {
                                            NostosButtonStyle.Outline
                                        },
                                    modifier = Modifier.testTag("reader-lookup-read-from-here"),
                                )
                            }
                        }
                    }
                }
            }
        }

        moveUndo != null -> {
            Surface(
                modifier =
                    modifier
                        .widthIn(max = ReaderSizes.lookupBarMaxWidth)
                        .fillMaxWidth()
                        .testTag("reader-lookup-moved"),
                shape = shape,
                color = colors.surface,
                contentColor = colors.text,
                tonalElevation = ReaderSizes.lookupBarElevation,
                shadowElevation = ReaderSizes.lookupBarShadow,
                border = BorderStroke(NostosSpacing.hairline, colors.border),
            ) {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = NostosSpacing.medium, vertical = NostosSpacing.xSmall)
                            .semantics { liveRegion = LiveRegionMode.Polite },
                    horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.reader_lookup_place_moved),
                        modifier = Modifier.weight(1f),
                        style = NostosType.detailMuted,
                        color = colors.text,
                    )
                    NostosCompactButton(
                        text = stringResource(R.string.reader_lookup_undo),
                        onClick = actions.onUndo,
                        style = NostosButtonStyle.Outline,
                        modifier = Modifier.testTag("reader-lookup-undo"),
                    )
                }
            }
        }

        lookup.resumeOfferVisible -> {
            Surface(
                modifier =
                    modifier
                        .widthIn(max = ReaderSizes.lookupBarMaxWidth)
                        .fillMaxWidth()
                        .testTag("reader-lookup-resume-offer"),
                shape = shape,
                color = colors.surface,
                contentColor = colors.text,
                tonalElevation = ReaderSizes.lookupBarElevation,
                shadowElevation = ReaderSizes.lookupBarShadow,
                border = BorderStroke(NostosSpacing.hairline, colors.border),
            ) {
                FlowRow(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = NostosSpacing.medium, vertical = NostosSpacing.xSmall)
                            .semantics { liveRegion = LiveRegionMode.Polite },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.Center,
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.reader_lookup_resume_offer),
                        style = NostosType.detailMuted,
                        color = colors.text,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        NostosCompactButton(
                            text = stringResource(R.string.reader_lookup_continue),
                            onClick = actions.onContinueResumeOffer,
                            style = NostosButtonStyle.Primary,
                            modifier = Modifier.testTag("reader-lookup-continue"),
                        )
                        NostosCompactButton(
                            text = stringResource(R.string.reader_lookup_dismiss),
                            onClick = actions.onDismissResumeOffer,
                            style = NostosButtonStyle.Outline,
                            modifier = Modifier.testTag("reader-lookup-dismiss"),
                        )
                    }
                }
            }
        }
    }
}

/** Explicit confirmation before "Read again" clears the finished date. */
@Composable
fun ReaderReadAgainDialog(
    visible: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (!visible) return
    NostosDialog(
        title = stringResource(R.string.reader_lookup_read_again_title),
        body = stringResource(R.string.reader_lookup_read_again_body),
        confirmText = stringResource(R.string.reader_lookup_read_again),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        dismissText = stringResource(R.string.action_cancel),
        modifier = Modifier.testTag("reader-lookup-read-again-dialog"),
    )
}

/**
 * Whether the bar has something to say now. Looking something up guards the
 * saved place, so it always shows; a finished or unread book has no place to
 * guard and only offers its action together with the reader controls.
 */
internal fun LookupState.showsBar(controlsVisible: Boolean): Boolean =
    moveUndo != null ||
        resumeOfferVisible ||
        when (active?.status) {
            LookupEntryStatus.Started -> true
            LookupEntryStatus.Finished, LookupEntryStatus.NotStarted -> controlsVisible
            null -> false
        }

/** The audio bar already shows a card of its own, so the lookup bar waits instead of stacking on it. */
internal fun ReadAlongUiState.needsRoom(): Boolean = active && (detached || loadError || notice != null)
