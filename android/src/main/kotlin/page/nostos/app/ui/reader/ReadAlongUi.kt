package page.nostos.app.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import page.nostos.app.R
import page.nostos.app.readalong.READ_ALONG_RATES
import page.nostos.app.readalong.ReadAlongNotice
import page.nostos.app.readalong.ReadAlongSyncProgress
import page.nostos.app.readalong.ReadAlongUiState
import page.nostos.app.readaloud.ReadAloudUiState
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosCompactButton
import page.nostos.app.ui.components.NostosIconButton
import page.nostos.app.ui.components.NostosMenu
import page.nostos.app.ui.components.NostosMenuItem
import page.nostos.app.ui.components.NostosMenuLabel
import page.nostos.app.ui.components.NostosMenuSeparator
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.shared.protocol.BookSyncStatus
import page.nostos.shared.protocol.BookSyncStatusDto
import page.nostos.shared.readaloud.formatCompanionTime
import page.nostos.shared.repository.BookSummary
import page.nostos.shared.repository.BookType
import page.nostos.shared.repository.parseClockDurationSeconds
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Single headphones button in the PDF reader top bar: stops active listening,
 * opens the Listen chooser when multiple methods apply, or starts the single
 * available method directly.
 */
@Composable
internal fun ReaderListenButton(
    readAlongState: ReadAlongUiState,
    readAlongActions: ReadAlongActions,
    readAloudState: ReadAloudUiState,
    readAloudActions: ReadAloudActions,
    canListenAlong: Boolean,
    audiobooks: List<BookSummary>,
    onOpenListen: () -> Unit,
    onOpenFullPlayer: () -> Unit = {},
) {
    val colors = NostosTheme.colors
    val active = readAlongState.active || readAloudState.active
    if (!active && !canListenAlong && audiobooks.isEmpty() && !readAloudState.available) return
    val label =
        stringResource(
            if (active) R.string.reader_topbar_stop_listening else R.string.reader_topbar_listen,
        )
    NostosIconButton(
        painter = painterResource(R.drawable.ic_headphones),
        contentDescription = label,
        onClick = {
            when {
                readAlongState.active -> readAlongActions.onStop()
                readAloudState.active -> readAloudActions.onStop()
                canListenAlong -> onOpenListen()
                audiobooks.isNotEmpty() && readAloudState.available -> onOpenListen()
                audiobooks.isNotEmpty() -> onOpenFullPlayer()
                else -> readAloudActions.onReadAloud()
            }
        },
        tint = if (active) colors.accent else colors.text,
        modifier = Modifier.testTag("reader-listen"),
    )
}

/**
 * The playable audiobook editions of the open work, as the Listen while
 * reading sheet and the companion bar list them.
 */
fun pairedAudiobooks(
    sourceBookId: String?,
    editions: List<BookSummary>,
): List<BookSummary> =
    editions.filter { edition ->
        edition.id != sourceBookId && edition.type == BookType.Audiobook && edition.hasFile
    }

/** Callbacks of the companion audiobook bar and detached pill. */
data class ReadAlongActions(
    val onTogglePlay: () -> Unit = {},
    val onSkipBack: () -> Unit = {},
    val onSkipForward: () -> Unit = {},
    val onRate: (Double) -> Unit = {},
    val onPrepareSync: () -> Unit = {},
    val onMatchPageToAudio: () -> Unit = {},
    val onMatchAudioToPage: () -> Unit = {},
    val onSelectEdition: (String) -> Unit = {},
    val onOpenInPlayer: () -> Unit = {},
    val onReturnToAudio: () -> Unit = {},
    val onPlayFromHere: () -> Unit = {},
    val onStop: () -> Unit = {},
    val onDismissNotice: () -> Unit = {},
    val onRetryLoad: () -> Unit = {},
    val onToggleFollowText: (Boolean) -> Unit = {},
    val onReadAloud: () -> Unit = {},
    val onJumpToAheadAudio: () -> Unit = {},
)

/**
 * The companion audiobook transport inside the EPUB or PDF reader: play/pause,
 * ±15 s skip, speed, options (sync text, one-tap matching, audiobook edition
 * and the full player), close, the detached Return to audio / Play from here
 * pill, the sync status pill and notices. Shaped like [ReadAloudBar]; only one
 * of the two bars is drawn.
 */
@Composable
fun ReadAlongBar(
    state: ReadAlongUiState,
    actions: ReadAlongActions,
    modifier: Modifier = Modifier,
    editions: List<BookSummary> = emptyList(),
    canSyncText: Boolean = true,
    canMatchPlace: Boolean = true,
    canReadAloud: Boolean = true,
    resting: Boolean = false,
) {
    if (!state.active) return
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(NostosSpacing.small),
    ) {
        if (state.loadError) {
            ReadAlongErrorLine(onRetry = actions.onRetryLoad, onClose = actions.onStop)
        } else {
            state.notice?.let { notice ->
                ReadAlongNoticeLine(
                    notice = notice,
                    onDismiss = actions.onDismissNotice,
                    onJumpAhead = actions.onJumpToAheadAudio,
                )
            }
        }
        if (state.detached) {
            ReadAlongDetachedPill(
                state = state,
                onReturnToAudio = actions.onReturnToAudio,
                onPlayFromHere = actions.onPlayFromHere,
            )
        }
        if (state.matching && !resting) {
            ReadAlongStatusPill(stringResource(R.string.read_along_matching))
        }
        if (!resting) {
            ReadAlongTransport(
                state = state,
                actions = actions,
                editions = editions,
                canSyncText = canSyncText,
                canMatchPlace = canMatchPlace,
                canReadAloud = canReadAloud,
            )
        }
    }
}

@Composable
private fun ReadAlongStatusPill(text: String) {
    val colors = NostosTheme.colors
    val shape = RoundedCornerShape(percent = 50)
    Text(
        text = text,
        modifier =
            Modifier
                .shadow(ReaderSizes.readAloudNoticeShadow, shape)
                .background(colors.surface, shape)
                .border(NostosSpacing.hairline, colors.border, shape)
                .padding(
                    horizontal = ReaderSizes.readAloudNoticePaddingHorizontal,
                    vertical = ReaderSizes.readAloudNoticePaddingVertical,
                ).semantics { liveRegion = LiveRegionMode.Polite }
                .testTag("read-along-status"),
        style = NostosType.detailMuted,
        color = colors.muted,
    )
}

@Composable
private fun ReadAlongNoticeLine(
    notice: ReadAlongNotice,
    onDismiss: () -> Unit,
    onJumpAhead: () -> Unit,
) {
    val colors = NostosTheme.colors
    val danger = notice == ReadAlongNotice.SyncRefused || notice == ReadAlongNotice.SyncFailed
    val shape = RoundedCornerShape(NostosSizes.corner)
    Row(
        modifier =
            Modifier
                .widthIn(max = ReaderSizes.selectionBarMaxWidth)
                .shadow(ReaderSizes.readAloudNoticeShadow, shape)
                .background(colors.surface, shape)
                .border(NostosSpacing.hairline, if (danger) colors.error else colors.border, shape)
                .padding(
                    start = ReaderSizes.readAloudNoticePaddingHorizontal,
                    end = NostosSpacing.xSmall,
                    top = NostosSpacing.xSmall,
                    bottom = NostosSpacing.xSmall,
                ).semantics { liveRegion = if (danger) LiveRegionMode.Assertive else LiveRegionMode.Polite }
                .testTag("read-along-notice"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ReaderSizes.readAloudNoticeGap),
    ) {
        Text(
            text = noticeText(notice),
            modifier = Modifier.weight(1f, fill = false),
            style = NostosType.detailMuted,
            color = if (danger) colors.error else colors.text,
        )
        if (notice is ReadAlongNotice.AudioAhead) {
            NostosCompactButton(
                text = stringResource(R.string.read_along_jump_to_audio),
                onClick = onJumpAhead,
                style = NostosButtonStyle.Outline,
                shape = CircleShape,
                modifier = Modifier.testTag("read-along-jump-audio"),
            )
        }
        NostosIconButton(
            painter = painterResource(R.drawable.ic_close),
            contentDescription = stringResource(R.string.read_aloud_notice_dismiss),
            onClick = onDismiss,
            tint = if (danger) colors.error else colors.muted,
        )
    }
}

@Composable
private fun noticeText(notice: ReadAlongNotice): String =
    when (notice) {
        ReadAlongNotice.AudioMomentNotFound -> {
            stringResource(R.string.read_along_notice_no_moment)
        }

        ReadAlongNotice.PageTextNotFound -> {
            stringResource(R.string.read_along_notice_no_page_text)
        }

        is ReadAlongNotice.MovedAudio -> {
            stringResource(
                R.string.read_along_notice_moved,
                formatCompanionTime(notice.seconds, notice.withHours),
            )
        }

        is ReadAlongNotice.AudioAhead -> {
            stringResource(
                R.string.read_along_notice_audio_ahead,
                formatCompanionTime(notice.seconds, notice.withHours),
            )
        }

        ReadAlongNotice.PageNotFound -> {
            stringResource(R.string.read_along_notice_no_page)
        }

        ReadAlongNotice.PartialCoverage -> {
            stringResource(R.string.read_along_notice_partial)
        }

        ReadAlongNotice.TextPreparing -> {
            stringResource(R.string.read_along_notice_preparing)
        }

        ReadAlongNotice.SyncWaiting -> {
            stringResource(R.string.read_along_notice_waiting)
        }

        ReadAlongNotice.SyncFailed -> {
            stringResource(R.string.read_along_notice_sync_failed)
        }

        ReadAlongNotice.SyncRefused -> {
            stringResource(R.string.read_along_notice_sync_start_failed)
        }

        ReadAlongNotice.SyncTranscriptionUnavailable -> {
            stringResource(R.string.read_along_notice_stt_unavailable)
        }
    }

@Composable
private fun ReadAlongErrorLine(
    onRetry: () -> Unit,
    onClose: () -> Unit,
) {
    val colors = NostosTheme.colors
    val shape = RoundedCornerShape(NostosSizes.corner)
    Row(
        modifier =
            Modifier
                .widthIn(max = ReaderSizes.selectionBarMaxWidth)
                .shadow(ReaderSizes.readAloudNoticeShadow, shape)
                .background(colors.surface, shape)
                .border(NostosSpacing.hairline, colors.error, shape)
                .padding(
                    start = ReaderSizes.readAloudNoticePaddingHorizontal,
                    end = NostosSpacing.xSmall,
                    top = NostosSpacing.xSmall,
                    bottom = NostosSpacing.xSmall,
                ).semantics { liveRegion = LiveRegionMode.Assertive }
                .testTag("read-along-error"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ReaderSizes.readAloudNoticeGap),
    ) {
        Text(
            text = stringResource(R.string.read_along_error_load),
            modifier = Modifier.weight(1f, fill = false),
            style = NostosType.detailMuted,
            color = colors.error,
        )
        NostosCompactButton(
            text = stringResource(R.string.read_along_try_again),
            onClick = onRetry,
            style = NostosButtonStyle.Outline,
            modifier = Modifier.testTag("read-along-retry"),
        )
        NostosIconButton(
            painter = painterResource(R.drawable.ic_close),
            contentDescription = stringResource(R.string.read_along_close),
            onClick = onClose,
            tint = colors.error,
            modifier = Modifier.testTag("read-along-error-close"),
        )
    }
}

@Composable
private fun ReadAlongDetachedPill(
    state: ReadAlongUiState,
    onReturnToAudio: () -> Unit,
    onPlayFromHere: () -> Unit,
) {
    val colors = NostosTheme.colors
    val largeText = LocalDensity.current.fontScale >= NostosSizes.LARGE_TEXT_SCALE
    val shape = if (largeText) RoundedCornerShape(NostosSizes.sheetCorner) else RoundedCornerShape(percent = 50)
    val label = stringResource(R.string.read_along_detached_label)
    val capsule =
        Modifier
            .shadow(ReaderSizes.readAlongCapsuleShadow, shape)
            .background(colors.surface, shape)
            .border(NostosSpacing.hairline, colors.border, shape)
            .clip(shape)
            .semantics { contentDescription = label }
            .testTag("read-along-detached")
    val returnLabel = stringResource(R.string.read_along_return_to_audio)
    val playLabel = stringResource(R.string.read_along_play_from_here)
    if (largeText) {
        Column(modifier = capsule.width(IntrinsicSize.Max)) {
            ReadAlongDetachedAction(
                text = returnLabel,
                icon = painterResource(R.drawable.ic_headphones),
                primary = true,
                enabled = true,
                onClick = onReturnToAudio,
                modifier = Modifier.fillMaxWidth().testTag("read-along-return-to-audio"),
            )
            ReadAlongDetachedAction(
                text = playLabel,
                icon = painterResource(R.drawable.ic_play),
                primary = false,
                enabled = !state.matching,
                onClick = onPlayFromHere,
                modifier = Modifier.fillMaxWidth().testTag("read-along-play-from-here"),
            )
        }
    } else {
        Row(modifier = capsule, verticalAlignment = Alignment.CenterVertically) {
            ReadAlongDetachedAction(
                text = returnLabel,
                icon = painterResource(R.drawable.ic_headphones),
                primary = true,
                enabled = true,
                onClick = onReturnToAudio,
                modifier = Modifier.testTag("read-along-return-to-audio"),
            )
            ReadAlongDetachedAction(
                text = playLabel,
                icon = painterResource(R.drawable.ic_play),
                primary = false,
                enabled = !state.matching,
                onClick = onPlayFromHere,
                modifier = Modifier.testTag("read-along-play-from-here"),
            )
        }
    }
}

/**
 * One segment of the detached capsule: flat fill instead of a nested button,
 * so the two actions share one hairline surface and stay slim over page text.
 */
@Composable
private fun ReadAlongDetachedAction(
    text: String,
    icon: Painter,
    primary: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    val contentColor = if (primary) colors.text else colors.muted
    Row(
        modifier =
            modifier
                .alpha(if (enabled) 1f else 0.5f)
                .heightIn(min = ReaderSizes.readAlongCapsuleHeight)
                .background(if (primary) colors.surfaceAlt else Color.Transparent)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .padding(horizontal = ReaderSizes.readAlongCapsulePaddingHorizontal),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall, Alignment.CenterHorizontally),
    ) {
        Icon(
            painter = icon,
            contentDescription = null,
            modifier = Modifier.size(NostosSizes.iconTiny),
            tint = contentColor,
        )
        Text(
            text = text,
            style = NostosType.buttonCompact,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReadAlongTransport(
    state: ReadAlongUiState,
    actions: ReadAlongActions,
    editions: List<BookSummary>,
    canSyncText: Boolean,
    canMatchPlace: Boolean,
    canReadAloud: Boolean,
) {
    val colors = NostosTheme.colors
    val barLabel = stringResource(R.string.read_along_bar_label)
    val largeText = LocalDensity.current.fontScale >= NostosSizes.LARGE_TEXT_SCALE
    BoxWithConstraints(contentAlignment = Alignment.Center) {
        val wraps = largeText || maxWidth < ReaderSizes.readAloudBarWrapWidth
        val shape = if (wraps) RoundedCornerShape(NostosSizes.sheetCorner) else RoundedCornerShape(percent = 50)
        FlowRow(
            modifier =
                Modifier
                    .shadow(ReaderSizes.readAloudBarShadow, shape, clip = false)
                    .background(colors.surface, shape)
                    .border(NostosSpacing.hairline, colors.border, shape)
                    .padding(
                        horizontal = ReaderSizes.readAloudBarPaddingHorizontal,
                        vertical = ReaderSizes.readAloudBarPaddingVertical,
                    ).semantics { contentDescription = barLabel }
                    .testTag("read-along-bar"),
            verticalArrangement = Arrangement.Center,
        ) {
            NostosIconButton(
                painter = painterResource(R.drawable.ic_rewind_seconds),
                contentDescription = stringResource(R.string.read_along_back),
                onClick = actions.onSkipBack,
                enabled = !state.loading,
                tint = colors.text,
                modifier = Modifier.testTag("read-along-back"),
            )
            val pauseLabel = stringResource(R.string.read_along_pause_audiobook)
            val playLabel = stringResource(R.string.read_along_play_audiobook)
            val busyLabel = stringResource(R.string.read_along_busy)
            TransportToggle(
                playing = state.playing,
                buffering = state.buffering,
                pauseLabel = pauseLabel,
                playLabel = playLabel,
                busyLabel = busyLabel,
                onClick = actions.onTogglePlay,
                tag = "read-along-toggle",
            )
            NostosIconButton(
                painter = painterResource(R.drawable.ic_forward_seconds),
                contentDescription = stringResource(R.string.read_along_forward),
                onClick = actions.onSkipForward,
                enabled = !state.loading,
                tint = colors.text,
                modifier = Modifier.testTag("read-along-forward"),
            )
            TransportDivider(modifier = Modifier.align(Alignment.CenterVertically))
            ReadAlongSpeedControl(
                rate = state.rate,
                onRate = actions.onRate,
            )
            ReadAlongOptionsButton(
                state = state,
                actions = actions,
                editions = editions,
                canSyncText = canSyncText,
                canReadAloud = canReadAloud,
            )
            NostosIconButton(
                painter = painterResource(R.drawable.ic_close),
                contentDescription = stringResource(R.string.read_along_close),
                onClick = actions.onStop,
                tint = colors.muted,
                modifier = Modifier.testTag("read-along-stop"),
            )
        }
    }
}

@Composable
private fun ReadAlongSpeedControl(
    rate: Double,
    onRate: (Double) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val speedText = stringResource(R.string.player_speed_option, formatReadAloudRateNumber(rate))
    val description = stringResource(R.string.read_along_speed_label, speedText)
    Box {
        NostosCompactButton(
            text = speedText,
            onClick = { expanded = true },
            style = NostosButtonStyle.Quiet,
            contentDescription = description,
            shape = CircleShape,
            modifier = Modifier.testTag("read-along-rate"),
        )
        NostosMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            READ_ALONG_RATES.forEach { optionRate ->
                val option = stringResource(R.string.player_speed_option, formatReadAloudRateNumber(optionRate))
                NostosMenuItem(
                    text = option,
                    selected = abs(rate - optionRate) < 0.0001,
                    onClick = {
                        expanded = false
                        onRate(optionRate)
                    },
                )
            }
        }
    }
}

@Composable
private fun ReadAlongOptionsButton(
    state: ReadAlongUiState,
    actions: ReadAlongActions,
    editions: List<BookSummary>,
    canSyncText: Boolean,
    canReadAloud: Boolean,
) {
    val colors = NostosTheme.colors
    var expanded by remember { mutableStateOf(false) }
    Box {
        NostosIconButton(
            painter = painterResource(R.drawable.ic_more_vertical),
            contentDescription = stringResource(R.string.read_along_options),
            onClick = { expanded = true },
            tint = colors.text,
            modifier = Modifier.testTag("read-along-options"),
        )
        NostosMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.testTag("read-along-menu"),
        ) {
            if (canSyncText) {
                val status = state.syncStatus
                val showSyncAction =
                    state.syncWaiting ||
                        (status != null && (status.status == BookSyncStatus.FAILED || status.stale))
                if (showSyncAction) {
                    val label =
                        if (state.syncWaiting || status?.status == BookSyncStatus.FAILED) {
                            stringResource(R.string.read_along_retry_sync)
                        } else {
                            stringResource(R.string.read_along_resync_text)
                        }
                    NostosMenuItem(
                        text = label,
                        hint =
                            stringResource(
                                when {
                                    state.syncWaiting -> R.string.read_along_sync_hint_waiting
                                    status?.stale == true -> R.string.read_along_sync_hint_stale
                                    else -> R.string.read_along_notice_sync_failed
                                },
                            ),
                        painter = painterResource(R.drawable.ic_waveform),
                        enabled = syncMenuEnabled(state),
                        onClick = {
                            expanded = false
                            actions.onPrepareSync()
                        },
                        modifier = Modifier.testTag("read-along-sync-text"),
                    )
                    NostosMenuSeparator()
                }
            }
            NostosMenuItem(
                text = stringResource(R.string.read_along_follow_text),
                hint = if (canSyncText) followTextHint(state) else null,
                painter = painterResource(R.drawable.ic_crosshair),
                selected = state.followTextEnabled,
                onClick = {
                    expanded = false
                    actions.onToggleFollowText(!state.followTextEnabled)
                },
                modifier = Modifier.testTag("read-along-follow-text"),
            )
            if (editions.size > 1 || canReadAloud) {
                NostosMenuSeparator()
            }
            if (editions.size > 1) {
                NostosMenuLabel(text = stringResource(R.string.read_along_edition_heading))
                editions.forEach { edition ->
                    NostosMenuItem(
                        text = editionLabel(edition),
                        selected = state.audioBookId == edition.id,
                        onClick = {
                            expanded = false
                            actions.onSelectEdition(edition.id)
                        },
                        modifier = Modifier.testTag("read-along-edition-${edition.id}"),
                    )
                }
            }
            if (canReadAloud) {
                NostosMenuItem(
                    text = stringResource(R.string.read_along_switch_read_aloud),
                    hint = stringResource(R.string.read_along_switch_read_aloud_hint),
                    painter = painterResource(R.drawable.ic_waveform),
                    onClick = {
                        expanded = false
                        actions.onReadAloud()
                    },
                    modifier = Modifier.testTag("read-along-read-aloud"),
                )
            }
            NostosMenuSeparator()
            NostosMenuItem(
                text = stringResource(R.string.read_along_open_full),
                painter = painterResource(R.drawable.ic_arrow_square_out),
                onClick = {
                    expanded = false
                    actions.onOpenInPlayer()
                },
                modifier = Modifier.testTag("read-along-open-full"),
            )
        }
    }
}

/** "8 h 12 min" for a clock value such as `08:12:00`; any other text stays as it is. */
@Composable
internal fun audiobookLength(duration: String?): String? {
    val minutes = parseClockDurationSeconds(duration)?.let { (it / 60.0).roundToInt() } ?: return duration
    val hours = minutes / 60
    val rest = minutes % 60
    return when {
        minutes == 0 -> duration
        hours == 0 -> stringResource(R.string.audiobook_length_minutes, rest)
        rest == 0 -> stringResource(R.string.audiobook_length_hours, hours)
        else -> stringResource(R.string.audiobook_length_hours_minutes, hours, rest)
    }
}

@Composable
internal fun editionLabel(edition: BookSummary): String {
    val separator = stringResource(R.string.listen_sheet_audiobook_separator)
    val parts =
        listOf(edition.narrator, edition.edition, audiobookLength(edition.duration))
            .mapNotNull { it?.trim()?.takeIf { part -> part.isNotEmpty() } }
    return if (parts.isEmpty()) {
        stringResource(R.string.read_along_edition_label)
    } else {
        stringResource(R.string.read_along_edition_label_parts, parts.joinToString(separator))
    }
}

/** Why sentences are not marked yet, or only in part; nothing when all is well. */
@Composable
private fun followTextHint(state: ReadAlongUiState): String? {
    val status = state.syncStatus ?: return null
    val progress = state.syncProgress
    return when {
        progress is ReadAlongSyncProgress.Chunks -> {
            stringResource(R.string.read_along_sync_hint_progress, progress.completed, progress.total)
        }

        progress != null || state.syncPreparing -> {
            stringResource(R.string.read_along_sync_hint_preparing)
        }

        status.status == BookSyncStatus.NOT_STARTED && !status.sttAvailable -> {
            stringResource(R.string.read_along_sync_hint_config)
        }

        status.status == BookSyncStatus.READY && status.coverageRatio > 0.0 && status.coverageRatio < 0.7 -> {
            stringResource(R.string.read_along_sync_hint_partial, (status.coverageRatio * 100).roundToInt())
        }

        else -> {
            null
        }
    }
}

private fun syncMenuEnabled(state: ReadAlongUiState): Boolean {
    if (state.loading || state.syncPreparing || state.syncInProgress) return false
    val status: BookSyncStatusDto? = state.syncStatus
    if (status != null && !status.sttAvailable) return false
    return true
}
