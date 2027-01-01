package page.nostos.app.ui.reader

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import kotlinx.coroutines.delay
import page.nostos.app.R
import page.nostos.app.readaloud.READ_ALOUD_RATES
import page.nostos.app.readaloud.ReadAloudNotice
import page.nostos.app.readaloud.ReadAloudSession
import page.nostos.app.readaloud.ReadAloudUiState
import page.nostos.app.readaloud.ReadAloudVoiceInfo
import page.nostos.app.readaloud.ReadAloudVoiceNote
import page.nostos.app.ui.components.LocalReducedMotion
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosChoiceRow
import page.nostos.app.ui.components.NostosCompactButton
import page.nostos.app.ui.components.NostosIconButton
import page.nostos.app.ui.components.NostosMenu
import page.nostos.app.ui.components.NostosMenuItem
import page.nostos.app.ui.components.NostosMenuLabel
import page.nostos.app.ui.components.NostosMenuNote
import page.nostos.app.ui.components.NostosMenuSeparator
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.shared.repository.BookSummary
import java.util.Locale
import kotlin.math.abs

/** Callbacks of the read-aloud bar and the Listen while reading sheet. */
data class ReadAloudActions(
    val onToggle: () -> Unit = {},
    val onPause: () -> Unit = {},
    val onResume: () -> Unit = {},
    val onPrevious: () -> Unit = {},
    val onNext: () -> Unit = {},
    val onRate: (Double) -> Unit = {},
    val onStop: () -> Unit = {},
    val onVoice: (String) -> Unit = {},
    val onDismissNotice: () -> Unit = {},
    val onReadAloud: () -> Unit = {},
)

/** The resource explaining why read aloud stopped or changed voice. */
@StringRes
fun readAloudNoticeRes(notice: ReadAloudNotice): Int =
    when (notice) {
        ReadAloudNotice.NothingToRead -> {
            R.string.read_aloud_notice_nothing
        }

        ReadAloudNotice.Unavailable -> {
            R.string.read_aloud_notice_unavailable
        }

        is ReadAloudNotice.UsingDeviceVoice -> {
            when (notice.code) {
                "ai_usage_limit_reached" -> R.string.read_aloud_notice_fallback_allowance
                "ai_access_denied", "read_aloud_access_denied" -> R.string.read_aloud_notice_fallback_plan
                "read_aloud_unsupported_language" -> R.string.read_aloud_notice_fallback_language
                else -> R.string.read_aloud_notice_fallback_unavailable
            }
        }
    }

/** The resource explaining why no natural voice is offered, or why none is chosen. */
@StringRes
fun readAloudVoiceNoteRes(note: ReadAloudVoiceNote): Int =
    when (note) {
        ReadAloudVoiceNote.PlanExcludesNaturalVoices -> R.string.read_aloud_note_plan
        ReadAloudVoiceNote.NoNaturalVoiceForLanguage -> R.string.read_aloud_note_language
        ReadAloudVoiceNote.NaturalVoiceUnavailable -> R.string.read_aloud_note_unavailable
        ReadAloudVoiceNote.NoSpeechServer -> R.string.read_aloud_note_no_server
        ReadAloudVoiceNote.ChooseNaturalVoiceLanguage -> R.string.read_aloud_note_choose_language
    }

/** The speed as the web writes it: `1×`, `1.25×`, `0.75×`. */
fun formatReadAloudRateNumber(rate: Double): String {
    val rounded = Math.round(rate * 100.0) / 100.0
    if (rounded == Math.rint(rounded)) return rounded.toInt().toString()
    return rounded.toString().trimEnd('0').trimEnd('.')
}

/**
 * The transport for read aloud: a floating pill above the reader's footer, the
 * voice and speed choices beside the transport, and the notice line above it.
 * Shown only while a book is being read; [resting] puts the pill away with the
 * reader's chrome while a notice still shows.
 */
@Composable
fun ReadAloudBar(
    state: ReadAloudUiState,
    actions: ReadAloudActions,
    modifier: Modifier = Modifier,
    resting: Boolean = false,
    audiobooks: List<BookSummary> = emptyList(),
    onSelectAudiobook: (String) -> Unit = {},
) {
    val notice = state.notice
    if ((!state.active || resting) && notice == null) return
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(NostosSpacing.small),
    ) {
        if (notice != null) {
            ReadAloudNoticeLine(notice = notice, onDismiss = actions.onDismissNotice)
        }
        if (state.active && !resting) {
            ReadAloudTransport(
                state = state,
                actions = actions,
                audiobooks = audiobooks,
                onSelectAudiobook = onSelectAudiobook,
            )
        }
    }
}

@Composable
private fun ReadAloudNoticeLine(
    notice: ReadAloudNotice,
    onDismiss: () -> Unit,
) {
    val colors = NostosTheme.colors
    val shape = RoundedCornerShape(NostosSizes.corner)
    Row(
        modifier =
            Modifier
                .widthIn(max = ReaderSizes.selectionBarMaxWidth)
                .shadow(ReaderSizes.readAloudNoticeShadow, shape)
                .background(colors.surface, shape)
                .border(NostosSpacing.hairline, colors.border, shape)
                .padding(
                    start = ReaderSizes.readAloudNoticePaddingHorizontal,
                    end = NostosSpacing.xSmall,
                    top = NostosSpacing.xSmall,
                    bottom = NostosSpacing.xSmall,
                ).semantics { liveRegion = LiveRegionMode.Polite }
                .testTag("read-aloud-notice"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ReaderSizes.readAloudNoticeGap),
    ) {
        Text(
            text = stringResource(readAloudNoticeRes(notice)),
            modifier = Modifier.weight(1f, fill = false),
            style = NostosType.detailMuted,
            color = colors.text,
        )
        NostosIconButton(
            painter = painterResource(R.drawable.ic_close),
            contentDescription = stringResource(R.string.read_aloud_notice_dismiss),
            onClick = onDismiss,
            tint = colors.muted,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReadAloudTransport(
    state: ReadAloudUiState,
    actions: ReadAloudActions,
    audiobooks: List<BookSummary>,
    onSelectAudiobook: (String) -> Unit,
) {
    val colors = NostosTheme.colors
    val barLabel = stringResource(R.string.read_aloud_bar_label)
    val largeText = LocalDensity.current.fontScale >= NostosSizes.LARGE_TEXT_SCALE
    BoxWithConstraints(contentAlignment = Alignment.Center) {
        val compact = maxWidth < ReaderSizes.readAloudCompactWidth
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
                    .testTag("read-aloud-bar"),
            verticalArrangement = Arrangement.Center,
        ) {
            VoiceControl(state = state, actions = actions, compact = compact)
            TransportDivider(modifier = Modifier.align(Alignment.CenterVertically))
            TransportControls(state = state, actions = actions)
            TransportDivider(modifier = Modifier.align(Alignment.CenterVertically))
            SpeedControl(state = state, actions = actions)
            if (audiobooks.isNotEmpty()) {
                ReadAloudAudiobookControl(
                    audiobooks = audiobooks,
                    onSelectAudiobook = onSelectAudiobook,
                )
            }
            NostosIconButton(
                painter = painterResource(R.drawable.ic_close),
                contentDescription = stringResource(R.string.read_aloud_stop),
                onClick = actions.onStop,
                tint = colors.muted,
            )
        }
    }
}

@Composable
private fun ReadAloudAudiobookControl(
    audiobooks: List<BookSummary>,
    onSelectAudiobook: (String) -> Unit,
) {
    val colors = NostosTheme.colors
    var expanded by remember { mutableStateOf(false) }
    Box {
        NostosIconButton(
            painter = painterResource(R.drawable.ic_headphones),
            contentDescription = stringResource(R.string.read_aloud_switch_audiobook),
            onClick = {
                if (audiobooks.size == 1) {
                    onSelectAudiobook(audiobooks.first().id)
                } else {
                    expanded = true
                }
            },
            tint = colors.text,
            modifier = Modifier.testTag("read-aloud-switch-audiobook"),
        )
        if (audiobooks.size > 1) {
            NostosMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                modifier = Modifier.testTag("read-aloud-audiobook-menu"),
            ) {
                NostosMenuLabel(text = stringResource(R.string.read_along_edition_heading))
                audiobooks.forEach { edition ->
                    NostosMenuItem(
                        text = editionLabel(edition),
                        onClick = {
                            expanded = false
                            onSelectAudiobook(edition.id)
                        },
                        modifier = Modifier.testTag("read-aloud-edition-${edition.id}"),
                    )
                }
            }
        }
    }
}

@Composable
internal fun TransportDivider(modifier: Modifier = Modifier) {
    val colors = NostosTheme.colors
    Box(
        modifier =
            modifier
                .padding(horizontal = ReaderSizes.readAloudDividerGap)
                .width(ReaderSizes.readAloudDividerWidth)
                .height(ReaderSizes.readAloudDividerHeight)
                .background(colors.border),
    )
}

@Composable
private fun VoiceControl(
    state: ReadAloudUiState,
    actions: ReadAloudActions,
    compact: Boolean,
) {
    var expanded by remember { mutableStateOf(false) }
    val colors = NostosTheme.colors
    val deviceLabel = stringResource(R.string.read_aloud_voice_device_label)
    val activeVoice = state.voices.firstOrNull { it.id == state.selectedVoice }
    val voiceLabel =
        if (state.activeVoiceId == ReadAloudUiState.DEVICE_VOICE || state.activeVoiceId == null) {
            deviceLabel
        } else {
            activeVoice?.name ?: deviceLabel
        }
    val buttonDescription = stringResource(R.string.read_aloud_voice_button, voiceLabel)
    Box {
        if (compact) {
            NostosIconButton(
                painter = painterResource(R.drawable.ic_user_sound),
                contentDescription = buttonDescription,
                onClick = { expanded = true },
                tint = colors.muted,
                modifier = Modifier.testTag("read-aloud-voice"),
            )
        } else {
            NostosCompactButton(
                text = voiceLabel,
                onClick = { expanded = true },
                style = NostosButtonStyle.Quiet,
                leadingIcon = painterResource(R.drawable.ic_user_sound),
                trailingIcon = painterResource(R.drawable.ic_caret_up),
                contentDescription = buttonDescription,
                shape = CircleShape,
                modifier =
                    Modifier
                        .widthIn(max = ReaderSizes.readAloudVoiceMaxWidth)
                        .testTag("read-aloud-voice"),
            )
        }
        NostosMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.testTag("read-aloud-voice-menu"),
        ) {
            if (state.voices.isNotEmpty()) {
                NostosMenuLabel(text = stringResource(R.string.read_aloud_natural_voices))
                state.voices.forEach { voice ->
                    NostosMenuItem(
                        text = voiceMenuLabel(voice, state.voices),
                        selected = state.selectedVoice == voice.id,
                        onClick = {
                            expanded = false
                            actions.onVoice(voice.id)
                        },
                    )
                }
                if (state.managed) {
                    NostosMenuNote(text = stringResource(R.string.read_aloud_allowance_note))
                }
                NostosMenuSeparator()
            }
            NostosMenuItem(
                text = stringResource(R.string.read_aloud_device_voice),
                hint = stringResource(R.string.read_aloud_device_voice_hint),
                selected = state.selectedVoice == ReadAloudUiState.DEVICE_VOICE,
                onClick = {
                    expanded = false
                    actions.onVoice(ReadAloudUiState.DEVICE_VOICE)
                },
            )
            state.voiceNote?.let { note ->
                NostosMenuSeparator()
                NostosMenuNote(text = stringResource(readAloudVoiceNoteRes(note)))
            }
        }
    }
}

@Composable
private fun voiceMenuLabel(
    voice: ReadAloudVoiceInfo,
    all: List<ReadAloudVoiceInfo>,
): String {
    val british = stringResource(R.string.read_aloud_accent_british)
    val american = stringResource(R.string.read_aloud_accent_american)
    val brazilian = stringResource(R.string.read_aloud_accent_brazilian)
    val accentLabel: (String) -> String? = { tag ->
        when (tag) {
            "en-GB" -> british
            "en-US" -> american
            "pt-BR" -> brazilian
            else -> null
        }
    }
    val locale = LocalConfiguration.current.locales[0]
    val languageName: (String) -> String = { tag ->
        val localeTag = Locale.forLanguageTag(tag)
        val display =
            localeTag
                .getDisplayLanguage(locale)
                .replaceFirstChar { char -> if (char.isLowerCase()) char.titlecase(locale) else char.toString() }
                .ifBlank { tag }
        val accent = accentLabel(tag)
        if (accent != null) "$accent $display" else display
    }
    return ReadAloudSession.readAloudVoiceLabel(voice, all, accentLabel, languageName)
}

@Composable
private fun TransportControls(
    state: ReadAloudUiState,
    actions: ReadAloudActions,
) {
    val colors = NostosTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        NostosIconButton(
            painter = painterResource(R.drawable.ic_skip_back),
            contentDescription = stringResource(R.string.read_aloud_previous),
            onClick = actions.onPrevious,
            tint = colors.text,
        )
        ToggleButton(state = state, actions = actions)
        NostosIconButton(
            painter = painterResource(R.drawable.ic_skip_forward),
            contentDescription = stringResource(R.string.read_aloud_next),
            onClick = actions.onNext,
            tint = colors.text,
        )
    }
}

@Composable
private fun ToggleButton(
    state: ReadAloudUiState,
    actions: ReadAloudActions,
) {
    val pauseLabel = stringResource(R.string.read_aloud_pause)
    val resumeLabel = stringResource(R.string.read_aloud_resume)
    val busyLabel = stringResource(R.string.read_aloud_busy)
    TransportToggle(
        playing = state.playing,
        buffering = state.buffering,
        pauseLabel = pauseLabel,
        playLabel = resumeLabel,
        busyLabel = busyLabel,
        onClick = { if (state.playing) actions.onPause() else actions.onResume() },
        tag = "read-aloud-toggle",
    )
}

/** The round play/pause control both reader transports share. */
@Composable
internal fun TransportToggle(
    playing: Boolean,
    buffering: Boolean,
    pauseLabel: String,
    playLabel: String,
    busyLabel: String,
    onClick: () -> Unit,
    tag: String,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    val reducedMotion = LocalReducedMotion.current
    var waiting by remember { mutableStateOf(false) }
    LaunchedEffect(buffering) {
        waiting = false
        if (buffering) {
            delay(ReaderSizes.READ_ALOUD_RING_DELAY_MS)
            waiting = true
        }
    }
    val label = if (playing) pauseLabel else playLabel
    Box(modifier = modifier.size(NostosSizes.touchTarget), contentAlignment = Alignment.Center) {
        if (waiting) {
            if (reducedMotion) {
                Box(
                    modifier =
                        Modifier
                            .size(ReaderSizes.readAloudToggleRingSize)
                            .border(
                                ReaderSizes.readAloudRingWidth,
                                colors.muted.copy(alpha = 0.6f),
                                CircleShape,
                            ),
                )
            } else {
                CircularProgressIndicator(
                    modifier = Modifier.size(ReaderSizes.readAloudToggleRingSize),
                    color = colors.muted,
                    strokeWidth = ReaderSizes.readAloudRingWidth,
                )
            }
        }
        Box(
            modifier =
                Modifier
                    .size(ReaderSizes.readAloudToggleSize)
                    .clip(CircleShape)
                    .background(colors.primary)
                    .clickable(
                        role = Role.Button,
                        onClickLabel = label,
                        onClick = onClick,
                    ).semantics {
                        contentDescription = label
                        if (waiting) stateDescription = busyLabel
                    }.testTag(tag),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play),
                contentDescription = null,
                modifier = Modifier.size(ReaderSizes.readAloudToggleIcon),
                tint = colors.onPrimary,
            )
        }
    }
}

@Composable
private fun SpeedControl(
    state: ReadAloudUiState,
    actions: ReadAloudActions,
) {
    var expanded by remember { mutableStateOf(false) }
    val speedText = stringResource(R.string.player_speed_option, formatReadAloudRateNumber(state.rate))
    val description = stringResource(R.string.read_aloud_speed_label, speedText)
    Box {
        NostosCompactButton(
            text = speedText,
            onClick = { expanded = true },
            style = NostosButtonStyle.Quiet,
            contentDescription = description,
            shape = CircleShape,
            modifier = Modifier.testTag("read-aloud-rate"),
        )
        NostosMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            READ_ALOUD_RATES.forEach { rate ->
                val option = stringResource(R.string.player_speed_option, formatReadAloudRateNumber(rate))
                NostosMenuItem(
                    text = option,
                    selected = abs(state.rate - rate) < 0.0001,
                    onClick = {
                        expanded = false
                        actions.onRate(rate)
                    },
                )
            }
        }
    }
}

/**
 * "Listen": the ways this ebook can be heard, one choice row each. Paired
 * audiobooks (read-along and the full audiobook player) come first, then the
 * read-aloud voice.
 */
@Composable
fun ListenWhileReadingSheet(
    bookTitle: String?,
    readAloudOffered: Boolean,
    onReadAloud: () -> Unit,
    onDismiss: () -> Unit,
    audiobooks: List<BookSummary> = emptyList(),
    readAlongEnabled: Boolean = false,
    syncsText: Boolean = readAlongEnabled,
    onAudiobook: (String) -> Unit = {},
    onOpenFullPlayer: ((String) -> Unit)? = null,
    fullPlayerStatus: String? = null,
) {
    val colors = NostosTheme.colors
    val paired = if (readAlongEnabled) audiobooks else emptyList()
    val trail: @Composable () -> Unit = {
        Icon(
            painter = painterResource(R.drawable.ic_caret_right),
            contentDescription = null,
            modifier = Modifier.size(NostosSizes.choiceTrailSize),
            tint = colors.muted,
        )
    }
    ReaderBottomSheet(onDismiss = onDismiss, scrollable = true) {
        ReaderSheetHeader(
            title = stringResource(R.string.listen_sheet_title),
            onClose = onDismiss,
            closeDescription = stringResource(R.string.listen_sheet_close),
        )
        if (!bookTitle.isNullOrBlank()) {
            Text(
                text = bookTitle,
                modifier = Modifier.padding(bottom = NostosSpacing.medium),
                style = NostosType.detailMuted,
                color = colors.muted,
            )
        }
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(NostosSpacing.small),
        ) {
            paired.forEach { edition ->
                val details =
                    audiobookDetails(
                        edition = edition,
                        separator = stringResource(R.string.listen_sheet_audiobook_separator),
                    )
                NostosChoiceRow(
                    title = stringResource(R.string.listen_sheet_paired_audiobook_title),
                    subtitle = details.takeIf { it.isNotEmpty() },
                    meta =
                        stringResource(
                            if (syncsText) {
                                R.string.listen_sheet_paired_audiobook_marks
                            } else {
                                R.string.listen_sheet_paired_audiobook_page
                            },
                        ),
                    leadingIcon = painterResource(R.drawable.ic_headphones),
                    trailing = trail,
                    onClick = { onAudiobook(edition.id) },
                    modifier = Modifier.testTag("listen-dialog-audiobook"),
                    enabled = fullPlayerStatus == null,
                )
            }
            if (audiobooks.isNotEmpty() && onOpenFullPlayer != null) {
                NostosChoiceRow(
                    title = stringResource(R.string.listen_sheet_full_player_title),
                    subtitle = fullPlayerStatus ?: stringResource(R.string.listen_sheet_full_player_sub),
                    leadingIcon = painterResource(R.drawable.ic_arrow_square_out),
                    trailing = trail,
                    onClick = { onOpenFullPlayer(audiobooks.first().id) },
                    modifier = Modifier.testTag("listen-dialog-full-player"),
                    enabled = fullPlayerStatus == null,
                    busy = fullPlayerStatus != null,
                )
            }
            if (readAloudOffered) {
                NostosChoiceRow(
                    title = stringResource(R.string.listen_sheet_read_aloud_title),
                    subtitle = stringResource(R.string.listen_sheet_read_aloud_meta),
                    leadingIcon = painterResource(R.drawable.ic_waveform),
                    trailing = trail,
                    onClick = onReadAloud,
                    modifier = Modifier.testTag("listen-dialog-read-aloud"),
                    enabled = fullPlayerStatus == null,
                )
            }
        }
    }
}

@Composable
private fun audiobookDetails(
    edition: BookSummary,
    separator: String,
): String =
    listOf(audiobookLength(edition.duration), edition.narrator, edition.edition)
        .mapNotNull { it?.trim()?.takeIf { part -> part.isNotEmpty() } }
        .joinToString(separator)
