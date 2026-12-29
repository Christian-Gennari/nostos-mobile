package page.nostos.app.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import page.nostos.app.R
import page.nostos.app.ui.components.BackButton
import page.nostos.app.ui.components.BookCover
import page.nostos.app.ui.components.HelpNotice
import page.nostos.app.ui.components.LineDivider
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosChip
import page.nostos.app.ui.components.NostosChoiceRow
import page.nostos.app.ui.components.NostosDialog
import page.nostos.app.ui.components.NostosIconButton
import page.nostos.app.ui.components.NostosMenu
import page.nostos.app.ui.components.NostosMenuItem
import page.nostos.app.ui.components.NostosMenuLabel
import page.nostos.app.ui.components.NostosMultilineField
import page.nostos.app.ui.components.NostosSheet
import page.nostos.app.ui.components.NostosTextAction
import page.nostos.app.ui.components.NostosTextField
import page.nostos.app.ui.components.NostosTopBarIconButton
import page.nostos.app.ui.components.ScreenTitle
import page.nostos.app.ui.components.SectionHeading
import page.nostos.app.ui.components.TopicLabel
import page.nostos.app.ui.components.TopicLinkedText
import page.nostos.app.ui.components.adaptiveContentMaxWidth
import page.nostos.app.ui.components.coverDescription
import page.nostos.app.ui.components.rememberNostosHaptics
import page.nostos.app.ui.reader.ReaderLookupActions
import page.nostos.app.ui.reader.ReaderLookupBar
import page.nostos.app.ui.reader.ReaderReadAgainDialog
import page.nostos.app.ui.reader.ReaderSheetHeader
import page.nostos.app.ui.reader.SwitchEditionDialog
import page.nostos.app.ui.reader.SwitchEditionOutcome
import page.nostos.app.ui.reader.switchEditionTargets
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.app.ui.util.mentionedTopicKeys
import page.nostos.app.ui.util.topicNameKey
import page.nostos.shared.repository.Annotation
import page.nostos.shared.repository.AudioChapter
import page.nostos.shared.repository.AudioDefaults
import page.nostos.shared.repository.AudioPlaybackMath
import page.nostos.shared.repository.BookSummary
import page.nostos.shared.repository.BookType
import page.nostos.shared.repository.Topic
import page.nostos.shared.repository.formatAudioSeconds
import page.nostos.shared.repository.parseAudioSeconds
import page.nostos.shared.repository.parseClockDurationSeconds
import java.text.DecimalFormatSymbols

/** Formats a playback speed with the reader's decimal separator, for example `1,25` in Swedish. */
@Composable
private fun localizedSpeed(speed: Float): String {
    val locale = LocalConfiguration.current.locales[0]
    val separator = DecimalFormatSymbols.getInstance(locale).decimalSeparator
    return AudioPlaybackMath.formatSpeed(speed).replace('.', separator)
}

private val SPEED_OPTIONS: List<Float> =
    listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 2.25f, 2.5f, 2.75f, 3.0f)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioPlayerScreen(
    state: AudioPlayerUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onTogglePlay: () -> Unit,
    onSeek: (Double) -> Unit,
    onSkipBackward: () -> Unit,
    onSkipForward: () -> Unit,
    onPreviousChapter: () -> Unit,
    onNextChapter: () -> Unit,
    onChapterSelect: (Int) -> Unit,
    onSpeedSelect: (Float) -> Unit,
    onSkipBackwardSecondsSelect: (Int) -> Unit,
    onSkipForwardSecondsSelect: (Int) -> Unit,
    onSleepTimerSelect: (Int?) -> Unit,
    onSleepAtChapterEnd: () -> Unit,
    onPlayClip: (Annotation) -> Unit,
    onEditClip: (Annotation, Double, Double, String, List<String>) -> Unit,
    onContinueReading: (String) -> Unit,
    modifier: Modifier = Modifier,
    onClearClipError: () -> Unit = {},
    onDeleteClip: (Annotation) -> Unit = {},
    onOpenNote: () -> Unit = {},
    onNoteContentChange: (String) -> Unit = {},
    onToggleNoteTopic: (String) -> Unit = {},
    onSaveNote: () -> Unit = {},
    onDismissNote: () -> Unit = {},
    onStartTimeEdit: () -> Unit = {},
    onTimeEditChange: (String) -> Unit = {},
    onConfirmTimeEdit: () -> Unit = {},
    onCancelTimeEdit: () -> Unit = {},
    onRepin: (Annotation) -> Unit = {},
    onChooseEdition: suspend (String) -> SwitchEditionOutcome = { SwitchEditionOutcome.Failed },
    onOpenEditionWhereLeft: (String) -> Unit = {},
    onOpenPairedEbook: () -> Unit = {},
    lookupActions: ReaderLookupActions = ReaderLookupActions(),
) {
    val colors = NostosTheme.colors
    val player = state.player
    var showSpeedSheet by rememberSaveable { mutableStateOf(false) }
    var showSleepSheet by rememberSaveable { mutableStateOf(false) }
    var showClipsSheet by rememberSaveable { mutableStateOf(false) }
    var showReadBookSheet by rememberSaveable { mutableStateOf(false) }
    var showSwitchOtherEdition by rememberSaveable { mutableStateOf(false) }
    var showSwitchEbookEdition by rememberSaveable { mutableStateOf(false) }
    var playerMenuOpen by remember { mutableStateOf(false) }
    val pairedEbooks =
        remember(player.bookId, state.editions, state.ebookEdition) {
            val fromEditions =
                state.editions.filter {
                    it.id != player.bookId && it.type == BookType.Ebook && it.hasFile
                }
            if (fromEditions.isNotEmpty()) {
                fromEditions
            } else {
                listOfNotNull(state.ebookEdition)
            }
        }
    val pairedEbook = pairedEbooks.firstOrNull()
    val otherNonEbookEditions =
        remember(player.bookId, state.editions) {
            state.editions.filter {
                it.id != player.bookId && it.hasFile && it.type != BookType.Ebook
            }
        }
    val hasOtherNonEbookEditions =
        remember(player.bookId, otherNonEbookEditions) {
            switchEditionTargets(player.bookId, otherNonEbookEditions).isNotEmpty()
        }
    Box(
        modifier = modifier.fillMaxSize().background(colors.background),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier =
                Modifier
                    .widthIn(max = adaptiveContentMaxWidth())
                    .fillMaxWidth()
                    .fillMaxSize(),
        ) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = NostosSizes.topBarHeight)
                        .padding(horizontal = NostosSpacing.screen),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BackButton(onClick = onBack)
                Spacer(Modifier.weight(1f))
                val sleepBadge =
                    when {
                        player.loaded && player.sleepTimerMinutes != null -> {
                            stringResource(
                                R.string.player_sleep_remaining,
                                AudioPlaybackMath.formatTime((player.sleepRemainingMillis ?: 0L) / 1000.0),
                            )
                        }

                        player.loaded && player.sleepAtChapterEnd -> {
                            stringResource(R.string.player_sleep_at_chapter_end)
                        }

                        else -> {
                            null
                        }
                    }
                if (sleepBadge != null) {
                    Box(
                        modifier =
                            Modifier
                                .heightIn(min = NostosSizes.touchTarget)
                                .clip(RoundedCornerShape(NostosSizes.iconButtonCorner))
                                .clickable(
                                    role = Role.Button,
                                    onClickLabel = stringResource(R.string.player_sleep_timer_title),
                                    onClick = { showSleepSheet = true },
                                ).padding(horizontal = NostosSpacing.small),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = sleepBadge,
                            style = NostosType.tabularDetail,
                            color = colors.accent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (pairedEbook != null || player.loaded || hasOtherNonEbookEditions) {
                    Row(
                        modifier = Modifier.offset(x = NostosSizes.topBarIconInset),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (pairedEbook != null) {
                            NostosIconButton(
                                painter = painterResource(R.drawable.ic_book),
                                contentDescription = stringResource(R.string.player_open_paired_ebook),
                                onClick = { showReadBookSheet = true },
                                tint = colors.text,
                                modifier = Modifier.testTag("player-read-book"),
                            )
                        }
                        if (player.loaded) {
                            NostosIconButton(
                                painter = painterResource(R.drawable.ic_notebook),
                                contentDescription = stringResource(R.string.player_clips_title),
                                onClick = {
                                    onClearClipError()
                                    showClipsSheet = true
                                },
                                tint = colors.text,
                                showBadge = state.annotations.isNotEmpty(),
                            )
                        }
                        if (hasOtherNonEbookEditions) {
                            Box {
                                NostosIconButton(
                                    painter = painterResource(R.drawable.ic_more_vertical),
                                    contentDescription = stringResource(R.string.player_more_actions),
                                    onClick = { playerMenuOpen = true },
                                    tint = colors.text,
                                )
                                NostosMenu(
                                    expanded = playerMenuOpen,
                                    onDismissRequest = { playerMenuOpen = false },
                                ) {
                                    NostosMenuLabel(text = stringResource(R.string.reader_more_switch_section))
                                    NostosMenuItem(
                                        text = stringResource(R.string.switch_edition_title),
                                        hint = stringResource(R.string.reader_more_switch_audio_hint),
                                        painter = painterResource(R.drawable.ic_arrow_square_out),
                                        onClick = {
                                            playerMenuOpen = false
                                            showSwitchOtherEdition = true
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (player.lookup.isActive ||
                player.lookup.moveUndo != null ||
                player.lookup.resumeOfferVisible
            ) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(
                                start = NostosSpacing.screen,
                                end = NostosSpacing.screen,
                                top = NostosSpacing.xSmall,
                                bottom = NostosSpacing.small,
                            ),
                    contentAlignment = Alignment.Center,
                ) {
                    ReaderLookupBar(
                        lookup = player.lookup,
                        actions = lookupActions,
                    )
                }
            }
            when {
                player.error -> {
                    Column(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = NostosSpacing.screen)
                                .padding(top = NostosSpacing.large),
                    ) {
                        ScreenTitle(text = stringResource(R.string.player_title))
                        HelpNotice(
                            title = stringResource(R.string.player_error),
                            modifier = Modifier.padding(top = NostosSpacing.medium),
                            danger = true,
                        ) {
                            NostosButton(
                                text = stringResource(R.string.action_try_again),
                                onClick = onRetry,
                                style = NostosButtonStyle.Outline,
                            )
                        }
                    }
                }

                !player.loaded -> {
                    Column(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = NostosSpacing.screen)
                                .padding(top = NostosSpacing.large),
                    ) {
                        ScreenTitle(text = stringResource(R.string.player_title))
                        if (player.loading) {
                            Text(
                                text = stringResource(R.string.player_loading),
                                modifier = Modifier.padding(top = NostosSpacing.large),
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.muted,
                            )
                        }
                    }
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding =
                            PaddingValues(
                                start = NostosSpacing.screen,
                                end = NostosSpacing.screen,
                                top = NostosSpacing.xSmall,
                                bottom = NostosSpacing.xScreen,
                            ),
                    ) {
                        item(key = "player-cover") {
                            PlayerBookHeader(player = player)
                        }
                        item(key = "player-progress") {
                            PlayerProgress(
                                player = player,
                                timeEdit = state.timeEdit,
                                onSeek = onSeek,
                                onStartTimeEdit = onStartTimeEdit,
                                onTimeEditChange = onTimeEditChange,
                                onConfirmTimeEdit = onConfirmTimeEdit,
                                onCancelTimeEdit = onCancelTimeEdit,
                            )
                        }
                        item(key = "player-controls") {
                            PlayerControls(
                                player = player,
                                onTogglePlay = onTogglePlay,
                                onSkipBackward = onSkipBackward,
                                onSkipForward = onSkipForward,
                                onPreviousChapter = onPreviousChapter,
                                onNextChapter = onNextChapter,
                            )
                        }
                        item(key = "player-actions") {
                            PlayerActions(
                                player = player,
                                onOpenSpeed = { showSpeedSheet = true },
                                onOpenSleep = { showSleepSheet = true },
                                onOpenNote = onOpenNote,
                            )
                        }
                        if (player.chapters.isNotEmpty()) {
                            item(key = "player-chapters-divider") {
                                LineDivider(modifier = Modifier.padding(top = NostosSpacing.large))
                            }
                            item(key = "player-chapters-heading") {
                                SectionHeading(text = stringResource(R.string.player_chapters))
                            }
                            itemsIndexed(
                                items = player.chapters,
                                key = { index, chapter -> "chapter-$index-${chapter.startSeconds}" },
                            ) { index, chapter ->
                                ChapterRow(
                                    chapter = chapter,
                                    selected = index == player.currentChapterIndex,
                                    onClick = { onChapterSelect(index) },
                                )
                                LineDivider()
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSpeedSheet) {
        SpeedSheet(
            player = player,
            onDismiss = { showSpeedSheet = false },
            onSpeedSelect = onSpeedSelect,
            onSkipBackwardSelect = onSkipBackwardSecondsSelect,
            onSkipForwardSelect = onSkipForwardSecondsSelect,
        )
    }
    if (showSleepSheet) {
        SleepSheet(
            player = player,
            onDismiss = { showSleepSheet = false },
            onMinutesSelect = { minutes ->
                onSleepTimerSelect(minutes)
                showSleepSheet = false
            },
            onEndOfChapter = {
                onSleepAtChapterEnd()
                showSleepSheet = false
            },
        )
    }
    if (showClipsSheet) {
        ClipsSheet(
            state = state,
            onDismiss = {
                onClearClipError()
                showClipsSheet = false
            },
            onPlayClip = onPlayClip,
            onEditClip = onEditClip,
            onDeleteClip = onDeleteClip,
            onRepin = onRepin,
            onClearError = onClearClipError,
        )
    }
    state.noteDraft?.let { draft ->
        AudioNoteSheet(
            draft = draft,
            topics = state.topics,
            onContentChange = onNoteContentChange,
            onToggleTopic = onToggleNoteTopic,
            onSave = onSaveNote,
            onDismiss = onDismissNote,
        )
    }
    if (showReadBookSheet && pairedEbook != null) {
        AudioReadBookSheet(
            bookTitle = player.title.takeIf { it.isNotBlank() },
            onDismiss = { showReadBookSheet = false },
            onReadAlong = {
                showReadBookSheet = false
                onOpenPairedEbook()
            },
            onSwitchToEbook = {
                showReadBookSheet = false
                if (pairedEbooks.size > 1) {
                    showSwitchEbookEdition = true
                } else {
                    onContinueReading(pairedEbook.id)
                }
            },
        )
    }
    if (showSwitchOtherEdition || showSwitchEbookEdition) {
        val candidates = if (showSwitchEbookEdition) pairedEbooks else otherNonEbookEditions
        SwitchEditionDialog(
            bookTitle = player.title.takeIf { it.isNotBlank() },
            editions = candidates,
            sourceBookId = player.bookId,
            onChoose = onChooseEdition,
            onOpenWhereLeft = onOpenEditionWhereLeft,
            onDismiss = {
                showSwitchOtherEdition = false
                showSwitchEbookEdition = false
            },
        )
    }
    ReaderReadAgainDialog(
        visible = player.lookup.readAgainConfirmPending,
        onConfirm = lookupActions.onConfirmReadAgain,
        onDismiss = lookupActions.onCancelReadAgain,
    )
}

@Composable
private fun PlayerBookHeader(player: PlayerUiState) {
    val colors = NostosTheme.colors
    Column(modifier = Modifier.fillMaxWidth()) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val largeText = LocalDensity.current.fontScale >= NostosSizes.LARGE_TEXT_SCALE
            val stacked = maxWidth < NostosSizes.heroMinRowWidth || largeText
            val bookId = player.bookId.orEmpty()
            val cover: @Composable () -> Unit = {
                BookCover(
                    bookId = bookId,
                    coverVersion = player.coverVersion,
                    title = player.title,
                    author = player.author,
                    modifier = Modifier.width(NostosSizes.playerCoverWidth),
                    contentDescription = coverDescription(player.title, player.author),
                )
            }
            val info: @Composable () -> Unit = {
                Column {
                    Text(
                        text = player.title,
                        modifier = Modifier.semantics { heading() },
                        style = MaterialTheme.typography.headlineMedium,
                        color = colors.text,
                    )
                    if (!player.author.isNullOrBlank()) {
                        Text(
                            text = player.author.orEmpty(),
                            modifier = Modifier.padding(top = NostosSpacing.xSmall),
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.muted,
                        )
                    }
                    val chapter = player.chapters.getOrNull(player.currentChapterIndex)
                    if (chapter != null && chapter.title.isNotBlank()) {
                        Text(
                            text = chapter.title,
                            modifier = Modifier.padding(top = NostosSpacing.small),
                            style = NostosType.detailMuted,
                            color = colors.lightText,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            if (stacked) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    cover()
                    Spacer(Modifier.height(NostosSpacing.large))
                    info()
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    cover()
                    Spacer(Modifier.width(NostosSpacing.large))
                    Box(modifier = Modifier.weight(1f)) { info() }
                }
            }
        }
        Spacer(Modifier.height(NostosSpacing.medium))
    }
}

@Composable
private fun PlayerProgress(
    player: PlayerUiState,
    timeEdit: AudioTimeEdit?,
    onSeek: (Double) -> Unit,
    onStartTimeEdit: () -> Unit,
    onTimeEditChange: (String) -> Unit,
    onConfirmTimeEdit: () -> Unit,
    onCancelTimeEdit: () -> Unit,
) {
    val colors = NostosTheme.colors
    val duration = player.durationSeconds.coerceAtLeast(0.0)
    val max = if (duration > 0.0) duration.toFloat() else 1f
    var dragValue by remember(player.bookId, max) { mutableStateOf<Float?>(null) }
    val position = (dragValue ?: player.positionSeconds.toFloat()).coerceIn(0f, max)
    val progressDescription = stringResource(R.string.player_progress_description)
    val fillColor = if (duration > 0.0) colors.accentFill else colors.lightText
    Column(modifier = Modifier.fillMaxWidth()) {
        key(player.bookId, max) {
            val sliderState = rememberSliderState(position, 0, 0f..max)
            LaunchedEffect(sliderState, position, duration) {
                if (!sliderState.isDragging) {
                    sliderState.value = position
                }
            }
            Slider(
                state = sliderState,
                onValueChange = { value -> dragValue = value },
                enabled = duration > 0.0,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = NostosSizes.playerSliderHeight)
                        .semantics { contentDescription = progressDescription },
                onValueChangeFinished = {
                    onSeek(sliderState.value.toDouble())
                    dragValue = null
                },
                thumb = {
                    Box(
                        modifier = Modifier.size(NostosSizes.playerSliderHeight),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier =
                                Modifier
                                    .size(NostosSizes.playerSliderThumbSize)
                                    .background(colors.onAccentFill, CircleShape)
                                    .border(NostosSpacing.hairline, fillColor, CircleShape),
                        )
                    }
                },
                track = { state ->
                    val range = state.trackRange.endInclusive - state.trackRange.start
                    val fraction =
                        if (range > 0f) {
                            ((state.value - state.trackRange.start) / range).coerceIn(0f, 1f)
                        } else {
                            0f
                        }
                    Box(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .height(NostosSizes.playerSliderHeight),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .height(NostosSizes.playerSliderTrackHeight)
                                    .clip(RoundedCornerShape(percent = 50))
                                    .background(colors.border),
                        ) {
                            Box(
                                modifier =
                                    Modifier
                                        .fillMaxWidth(fraction)
                                        .fillMaxHeight()
                                        .background(fillColor),
                            )
                        }
                    }
                },
            )
        }
        if (timeEdit != null) {
            val errorText =
                if (timeEdit.error) {
                    stringResource(R.string.player_time_edit_error)
                } else {
                    null
                }
            Column(
                modifier = Modifier.fillMaxWidth().padding(bottom = NostosSpacing.small),
                verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
            ) {
                NostosTextField(
                    value = timeEdit.text,
                    onValueChange = onTimeEditChange,
                    label = stringResource(R.string.player_time_edit_label),
                    isError = timeEdit.error,
                    supportingText = errorText,
                    keyboardOptions =
                        KeyboardOptions(
                            keyboardType = KeyboardType.Text,
                            imeAction = ImeAction.Done,
                        ),
                    keyboardActions = KeyboardActions(onDone = { onConfirmTimeEdit() }),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    NostosTextAction(
                        text = stringResource(R.string.action_cancel),
                        onClick = onCancelTimeEdit,
                    )
                    NostosTextAction(
                        text = stringResource(R.string.player_time_go),
                        onClick = onConfirmTimeEdit,
                    )
                }
            }
        } else {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .offset(y = -NostosSpacing.medium),
                verticalAlignment = Alignment.Top,
            ) {
                val timeLabel = AudioPlaybackMath.formatTime(position.toDouble())
                val jumpDescription =
                    stringResource(R.string.player_time_jump, timeLabel)
                Box(
                    modifier =
                        Modifier
                            .heightIn(min = NostosSizes.touchTarget)
                            .widthIn(min = NostosSizes.touchTarget)
                            .clip(RoundedCornerShape(NostosSizes.iconButtonCorner))
                            .clickable(
                                enabled = duration > 0.0,
                                role = Role.Button,
                                onClickLabel = jumpDescription,
                                onClick = onStartTimeEdit,
                            ).semantics {
                                role = Role.Button
                                contentDescription = jumpDescription
                            }.padding(end = NostosSpacing.small),
                    contentAlignment = Alignment.TopStart,
                ) {
                    Text(
                        text = timeLabel,
                        style = NostosType.tabularDetail,
                        color = colors.muted,
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(
                    text = AudioPlaybackMath.formatTime(duration),
                    style = NostosType.tabularDetail,
                    color = colors.lightText,
                )
            }
        }
    }
}

@Composable
private fun PlayerControls(
    player: PlayerUiState,
    onTogglePlay: () -> Unit,
    onSkipBackward: () -> Unit,
    onSkipForward: () -> Unit,
    onPreviousChapter: () -> Unit,
    onNextChapter: () -> Unit,
) {
    val colors = NostosTheme.colors
    val haptics = rememberNostosHaptics()
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(bottom = NostosSpacing.large),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (player.chapters.isNotEmpty()) {
            NostosIconButton(
                painter = painterResource(R.drawable.ic_skip_back_chapter),
                contentDescription = stringResource(R.string.player_previous_chapter),
                onClick = onPreviousChapter,
                tint = colors.muted,
            )
            Spacer(Modifier.width(NostosSpacing.small))
        }
        SkipCircleButton(
            painterRes = R.drawable.ic_rewind_seconds,
            seconds = player.skipBackwardSeconds,
            contentDescription =
                pluralStringResource(
                    R.plurals.player_skip_backward,
                    player.skipBackwardSeconds,
                    player.skipBackwardSeconds,
                ),
            onClick = onSkipBackward,
            background = colors.surfaceAlt,
            tint = colors.text,
            size = NostosSizes.playerControlButton,
        )
        Spacer(Modifier.width(NostosSpacing.medium))
        PlaybackCircleButton(
            painterRes = if (player.isPlaying) R.drawable.ic_pause else R.drawable.ic_play,
            contentDescription = stringResource(if (player.isPlaying) R.string.player_pause else R.string.player_play),
            stateDescription = stringResource(if (player.isPlaying) R.string.player_state_playing else R.string.player_state_paused),
            onClick = {
                haptics.tapSelection()
                onTogglePlay()
            },
            background = colors.primary,
            tint = colors.onPrimary,
            size = NostosSizes.playerPlayButton,
        )
        Spacer(Modifier.width(NostosSpacing.medium))
        SkipCircleButton(
            painterRes = R.drawable.ic_forward_seconds,
            seconds = player.skipForwardSeconds,
            contentDescription =
                pluralStringResource(
                    R.plurals.player_skip_forward,
                    player.skipForwardSeconds,
                    player.skipForwardSeconds,
                ),
            onClick = onSkipForward,
            background = colors.surfaceAlt,
            tint = colors.text,
            size = NostosSizes.playerControlButton,
        )
        if (player.chapters.isNotEmpty()) {
            Spacer(Modifier.width(NostosSpacing.small))
            NostosIconButton(
                painter = painterResource(R.drawable.ic_skip_forward_chapter),
                contentDescription = stringResource(R.string.player_next_chapter),
                onClick = onNextChapter,
                tint = colors.muted,
            )
        }
    }
}

@Composable
private fun SkipCircleButton(
    painterRes: Int,
    seconds: Int,
    contentDescription: String,
    onClick: () -> Unit,
    background: androidx.compose.ui.graphics.Color,
    tint: androidx.compose.ui.graphics.Color,
    size: androidx.compose.ui.unit.Dp,
) {
    Box(
        modifier =
            Modifier
                .size(size)
                .clip(CircleShape)
                .background(background)
                .clickable(
                    onClickLabel = contentDescription,
                    role = Role.Button,
                    onClick = onClick,
                ).semantics {
                    role = Role.Button
                    this.contentDescription = contentDescription
                },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(painterRes),
            contentDescription = null,
            modifier = Modifier.size(NostosSizes.playerSkipIconSize),
            tint = tint,
        )
        Text(
            text = seconds.toString(),
            modifier = Modifier.offset(y = NostosSizes.playerSkipBadgeOffset),
            style = NostosType.playerSkipBadge,
            color = tint,
            maxLines = 1,
        )
    }
}

@Composable
private fun PlaybackCircleButton(
    painterRes: Int,
    contentDescription: String,
    onClick: () -> Unit,
    background: androidx.compose.ui.graphics.Color,
    tint: androidx.compose.ui.graphics.Color,
    size: androidx.compose.ui.unit.Dp,
    stateDescription: String? = null,
) {
    Box(
        modifier =
            Modifier
                .size(size)
                .clip(CircleShape)
                .background(background)
                .clickable(
                    onClickLabel = contentDescription,
                    role = Role.Button,
                    onClick = onClick,
                ).semantics {
                    role = Role.Button
                    this.contentDescription = contentDescription
                    if (stateDescription != null) this.stateDescription = stateDescription
                },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(painterRes),
            contentDescription = null,
            modifier = Modifier.size(NostosSizes.iconMedium),
            tint = tint,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlayerActions(
    player: PlayerUiState,
    onOpenSpeed: () -> Unit,
    onOpenSleep: () -> Unit,
    onOpenNote: () -> Unit,
) {
    val speedLabel =
        stringResource(
            R.string.player_speed_option,
            localizedSpeed(player.playbackRate),
        )
    val sleepActive = player.sleepTimerMinutes != null || player.sleepAtChapterEnd
    val sleepLabel =
        when {
            player.sleepTimerMinutes != null -> {
                AudioPlaybackMath.formatTime((player.sleepRemainingMillis ?: 0L) / 1000.0)
            }

            player.sleepAtChapterEnd -> {
                stringResource(R.string.player_sleep_end_chapter)
            }

            else -> {
                stringResource(R.string.player_action_sleep)
            }
        }
    val noteDescription =
        stringResource(
            R.string.player_add_note_at,
            AudioPlaybackMath.formatTime(player.positionSeconds),
        )
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
    ) {
        PlayerUtilityPill(
            iconRes = R.drawable.ic_gauge,
            label = speedLabel,
            contentDescription = stringResource(R.string.player_speed_title),
            active = player.playbackRate != 1.0f,
            onClick = onOpenSpeed,
        )
        PlayerUtilityPill(
            iconRes = R.drawable.ic_timer,
            label = sleepLabel,
            contentDescription = stringResource(R.string.player_sleep_timer_title),
            active = sleepActive,
            onClick = onOpenSleep,
        )
        PlayerUtilityPill(
            iconRes = R.drawable.ic_clip,
            label = stringResource(R.string.player_action_add_note),
            contentDescription = noteDescription,
            active = false,
            onClick = onOpenNote,
        )
    }
}

@Composable
private fun PlayerUtilityPill(
    iconRes: Int,
    label: String,
    contentDescription: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    val shape = RoundedCornerShape(percent = 50)
    val background =
        if (active) {
            colors.accent.copy(alpha = NostosSizes.CHIP_SELECTED_FILL_ALPHA)
        } else {
            colors.surfaceAlt
        }
    val border =
        if (active) {
            colors.accent.copy(alpha = NostosSizes.CHIP_SELECTED_BORDER_ALPHA)
        } else {
            colors.border
        }
    val contentColor = if (active) colors.accent else colors.text
    Box(
        modifier =
            modifier
                .heightIn(min = NostosSizes.touchTarget)
                .widthIn(min = NostosSizes.touchTarget)
                .clip(shape)
                .clickable(
                    onClickLabel = contentDescription,
                    role = Role.Button,
                    onClick = onClick,
                ).semantics {
                    role = Role.Button
                    this.contentDescription = contentDescription
                },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier =
                Modifier
                    .heightIn(min = NostosSizes.playerPillHeight)
                    .clip(shape)
                    .background(background)
                    .border(NostosSpacing.hairline, border, shape)
                    .padding(horizontal = NostosSizes.playerPillPaddingHorizontal),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                modifier = Modifier.size(NostosSizes.iconSmall),
                tint = if (active) colors.accent else colors.muted,
            )
            Text(
                text = label,
                style = NostosType.chipLabel,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ChapterRow(
    chapter: AudioChapter,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = NostosTheme.colors
    val title = chapter.title.ifBlank { stringResource(R.string.player_chapter_untitled) }
    val label = AudioPlaybackMath.formatTime(chapter.startSeconds)
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = NostosSizes.touchTarget)
                .clip(RoundedCornerShape(NostosSizes.iconButtonCorner))
                .clickable(
                    onClickLabel = title,
                    role = Role.Button,
                    onClick = onClick,
                ).semantics(mergeDescendants = true) { role = Role.Button }
                .padding(vertical = NostosSizes.listRowVertical),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            modifier = Modifier.weight(1f),
            style = if (selected) NostosType.sectionLabel else MaterialTheme.typography.bodyLarge,
            color = if (selected) colors.text else colors.muted,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (selected) {
            Spacer(Modifier.width(NostosSpacing.small))
            Icon(
                painter = painterResource(R.drawable.ic_headphones),
                contentDescription = null,
                modifier = Modifier.size(NostosSizes.iconSmall),
                tint = colors.accent,
            )
        }
        Spacer(Modifier.width(NostosSpacing.small))
        Text(
            text = label,
            style = NostosType.tabularDetail,
            color = colors.lightText,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AudioReadBookSheet(
    bookTitle: String?,
    onDismiss: () -> Unit,
    onReadAlong: () -> Unit,
    onSwitchToEbook: () -> Unit,
) {
    val colors = NostosTheme.colors
    val haptics = rememberNostosHaptics()
    val trail: @Composable () -> Unit = {
        Icon(
            painter = painterResource(R.drawable.ic_caret_right),
            contentDescription = null,
            modifier = Modifier.size(NostosSizes.choiceTrailSize),
            tint = colors.muted,
        )
    }
    NostosSheet(onDismissRequest = onDismiss) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = NostosSpacing.screen)
                    .padding(bottom = NostosSpacing.xLarge)
                    .testTag("player-read-sheet"),
        ) {
            ReaderSheetHeader(
                title = stringResource(R.string.player_read_sheet_title),
                onClose = onDismiss,
                closeDescription = stringResource(R.string.player_read_sheet_close),
            )
            if (!bookTitle.isNullOrBlank()) {
                Text(
                    text = bookTitle,
                    modifier = Modifier.padding(bottom = NostosSpacing.medium),
                    style = NostosType.detailMuted,
                    color = colors.muted,
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(NostosSpacing.small)) {
                NostosChoiceRow(
                    title = stringResource(R.string.player_read_along_title),
                    subtitle = stringResource(R.string.player_read_along_sub),
                    leadingIcon = painterResource(R.drawable.ic_headphones),
                    trailing = trail,
                    onClick = {
                        haptics.tapSelection()
                        onReadAlong()
                    },
                    modifier = Modifier.testTag("player-read-along"),
                )
                NostosChoiceRow(
                    title = stringResource(R.string.player_switch_ebook_title),
                    subtitle = stringResource(R.string.player_switch_ebook_sub),
                    leadingIcon = painterResource(R.drawable.ic_book),
                    trailing = trail,
                    onClick = {
                        haptics.tapSelection()
                        onSwitchToEbook()
                    },
                    modifier = Modifier.testTag("player-switch-ebook"),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun SpeedSheet(
    player: PlayerUiState,
    onDismiss: () -> Unit,
    onSpeedSelect: (Float) -> Unit,
    onSkipBackwardSelect: (Int) -> Unit,
    onSkipForwardSelect: (Int) -> Unit,
) {
    val colors = NostosTheme.colors
    val haptics = rememberNostosHaptics()
    NostosSheet(onDismissRequest = onDismiss) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = NostosSpacing.screen)
                    .padding(bottom = NostosSpacing.xScreen),
        ) {
            ReaderSheetHeader(
                title = stringResource(R.string.player_speed_title),
                onClose = onDismiss,
            )
            Spacer(Modifier.height(NostosSpacing.small))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
                verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
            ) {
                SPEED_OPTIONS.forEach { speed ->
                    val selected = kotlin.math.abs(player.playbackRate - speed) < 0.001f
                    NostosChip(
                        label = stringResource(R.string.player_speed_option, localizedSpeed(speed)),
                        selected = selected,
                        onClick = {
                            haptics.tapSelection()
                            onSpeedSelect(speed)
                        },
                    )
                }
            }
            SectionHeading(text = stringResource(R.string.player_skip_settings))
            Text(
                text = stringResource(R.string.player_skip_backward_setting),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.muted,
            )
            Spacer(Modifier.height(NostosSpacing.xSmall))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
                verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
            ) {
                AudioDefaults.SKIP_OPTIONS_SECONDS.forEach { seconds ->
                    NostosChip(
                        label = pluralStringResource(R.plurals.player_skip_seconds_option, seconds, seconds),
                        selected = player.skipBackwardSeconds == seconds,
                        onClick = {
                            haptics.tapSelection()
                            onSkipBackwardSelect(seconds)
                        },
                    )
                }
            }
            Spacer(Modifier.height(NostosSpacing.medium))
            Text(
                text = stringResource(R.string.player_skip_forward_setting),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.muted,
            )
            Spacer(Modifier.height(NostosSpacing.xSmall))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
                verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
            ) {
                AudioDefaults.SKIP_OPTIONS_SECONDS.forEach { seconds ->
                    NostosChip(
                        label = pluralStringResource(R.plurals.player_skip_seconds_option, seconds, seconds),
                        selected = player.skipForwardSeconds == seconds,
                        onClick = {
                            haptics.tapSelection()
                            onSkipForwardSelect(seconds)
                        },
                    )
                }
            }
            Spacer(Modifier.height(NostosSpacing.medium))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SleepSheet(
    player: PlayerUiState,
    onDismiss: () -> Unit,
    onMinutesSelect: (Int?) -> Unit,
    onEndOfChapter: () -> Unit,
) {
    val colors = NostosTheme.colors
    val haptics = rememberNostosHaptics()
    NostosSheet(onDismissRequest = onDismiss) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = NostosSpacing.screen)
                    .padding(bottom = NostosSpacing.xScreen),
        ) {
            ReaderSheetHeader(
                title = stringResource(R.string.player_sleep_timer_title),
                onClose = onDismiss,
            )
            Spacer(Modifier.height(NostosSpacing.small))
            SleepOptionRow(
                label = stringResource(R.string.player_sleep_off),
                selected = player.sleepTimerMinutes == null && !player.sleepAtChapterEnd,
                onClick = {
                    haptics.tapSelection()
                    onMinutesSelect(null)
                },
            )
            AudioDefaults.SLEEP_OPTIONS_MINUTES.forEach { minutes ->
                SleepOptionRow(
                    label = pluralStringResource(R.plurals.player_sleep_minutes, minutes, minutes),
                    selected = player.sleepTimerMinutes == minutes,
                    onClick = {
                        haptics.tapSelection()
                        onMinutesSelect(minutes)
                    },
                )
            }
            SleepOptionRow(
                label = stringResource(R.string.player_sleep_end_chapter),
                selected = player.sleepAtChapterEnd,
                onClick = {
                    haptics.tapSelection()
                    onEndOfChapter()
                },
            )
            Spacer(Modifier.height(NostosSpacing.small))
        }
    }
}

@Composable
private fun SleepOptionRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = NostosTheme.colors
    val state = stringResource(if (selected) R.string.settings_selected else R.string.state_not_selected)
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = NostosSizes.touchTarget)
                .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
                .semantics(mergeDescendants = true) {
                    role = Role.RadioButton
                    this.selected = selected
                    stateDescription = state
                }.padding(vertical = NostosSpacing.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
            color = colors.text,
        )
        if (selected) {
            Icon(
                painter = painterResource(R.drawable.ic_check),
                contentDescription = stringResource(R.string.settings_selected),
                modifier = Modifier.size(NostosSizes.iconSmall),
                tint = colors.text,
            )
        }
    }
    LineDivider()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ClipsSheet(
    state: AudioPlayerUiState,
    onDismiss: () -> Unit,
    onPlayClip: (Annotation) -> Unit,
    onEditClip: (Annotation, Double, Double, String, List<String>) -> Unit,
    onDeleteClip: (Annotation) -> Unit,
    onRepin: (Annotation) -> Unit,
    onClearError: () -> Unit,
) {
    val colors = NostosTheme.colors
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingDelete by remember { mutableStateOf<Annotation?>(null) }
    NostosSheet(onDismissRequest = onDismiss) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = NostosSpacing.screen)
                    .padding(bottom = NostosSpacing.xScreen),
        ) {
            ReaderSheetHeader(
                title = stringResource(R.string.player_clips_title),
                onClose = onDismiss,
            )
            if (state.clipEditFailed) {
                HelpNotice(
                    title = stringResource(R.string.player_clip_save_failed),
                    modifier = Modifier.padding(top = NostosSpacing.small),
                    danger = true,
                )
            }
            Spacer(Modifier.height(NostosSpacing.small))
            if (state.annotations.isEmpty()) {
                Text(
                    text = stringResource(R.string.player_clips_empty),
                    modifier = Modifier.padding(vertical = NostosSpacing.large),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.muted,
                )
            } else {
                state.annotations.forEach { annotation ->
                    val start = annotation.clipStartSeconds ?: parseAudioSeconds(annotation.sourceAnchorValue)
                    val end = annotation.clipEndSeconds ?: parseAudioSeconds(annotation.passageEnd)
                    if (editingId == annotation.id && start != null && end != null) {
                        ClipEditor(
                            annotation = annotation,
                            initialStart = start,
                            initialEnd = end,
                            topics = state.topics,
                            onCancel = {
                                onClearError()
                                editingId = null
                            },
                            onSave = { newStart, newEnd, content, topicIds ->
                                onEditClip(annotation, newStart, newEnd, content, topicIds)
                                editingId = null
                            },
                        )
                    } else {
                        ClipSummary(
                            annotation = annotation,
                            topics = state.topics,
                            onPlay = { onPlayClip(annotation) },
                            onEdit = {
                                onClearError()
                                editingId = annotation.id
                            },
                            onDelete = { pendingDelete = annotation },
                            onRepin = { onRepin(annotation) },
                        )
                    }
                    LineDivider(modifier = Modifier.padding(vertical = NostosSpacing.small))
                }
            }
        }
    }
    pendingDelete?.let { clip ->
        NostosDialog(
            title = stringResource(R.string.audio_clip_delete_confirm_title),
            body = stringResource(R.string.audio_clip_delete_confirm_body),
            confirmText = stringResource(R.string.audio_clip_delete),
            onConfirm = {
                pendingDelete = null
                if (editingId == clip.id) editingId = null
                onDeleteClip(clip)
            },
            onDismiss = { pendingDelete = null },
            danger = true,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ClipSummary(
    annotation: Annotation,
    topics: List<Topic>,
    onPlay: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onRepin: () -> Unit,
) {
    val colors = NostosTheme.colors
    val start = annotation.clipStartSeconds ?: parseAudioSeconds(annotation.sourceAnchorValue)
    val end = annotation.clipEndSeconds ?: parseAudioSeconds(annotation.passageEnd)
    val topicNames =
        annotation.topicIds.mapNotNull { id -> topics.firstOrNull { it.id == id }?.name }
    val needsRepin = annotation.placedState == page.nostos.shared.repository.PlacedState.NotPlaced
    val isClip = start != null && end != null
    val noteTime = start ?: parseAudioSeconds(annotation.cfiRange)
    val timeText =
        when {
            start != null && end != null -> {
                stringResource(
                    R.string.player_clip_range,
                    AudioPlaybackMath.formatTime(start),
                    AudioPlaybackMath.formatTime(end),
                )
            }

            noteTime != null -> {
                stringResource(R.string.player_note_time, AudioPlaybackMath.formatTime(noteTime))
            }

            else -> {
                ""
            }
        }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = timeText,
                modifier = Modifier.weight(1f),
                style = NostosType.detailMuted,
                color = colors.muted,
            )
            if (isClip) {
                NostosIconButton(
                    painter = painterResource(R.drawable.ic_play),
                    contentDescription = stringResource(R.string.player_clip_play),
                    onClick = onPlay,
                )
            }
            ClipMenu(
                label = stringResource(R.string.player_clip_actions, timeText),
                onEdit = onEdit.takeIf { isClip },
                onDelete = onDelete,
            )
        }
        if (annotation.content.isNotBlank()) {
            TopicLinkedText(
                text = annotation.content,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.text,
            )
        }
        if (topicNames.isNotEmpty()) {
            FlowRow(
                modifier = Modifier.padding(top = NostosSpacing.xSmall),
                horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
            ) {
                topicNames.forEach { name -> TopicLabel(name) }
            }
        }
        if (needsRepin) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.reader_not_placed_description),
                    modifier = Modifier.weight(1f),
                    style = NostosType.detailMuted,
                    color = colors.muted,
                )
                NostosTextAction(
                    text = stringResource(R.string.reader_repin_action),
                    onClick = onRepin,
                )
            }
        }
    }
}

@Composable
private fun ClipMenu(
    label: String,
    onEdit: (() -> Unit)?,
    onDelete: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        NostosTopBarIconButton(
            painter = painterResource(R.drawable.ic_more_vertical),
            contentDescription = label,
            onClick = { open = true },
            tint = NostosTheme.colors.muted,
            inset = NostosSizes.topBarOverflowInset,
        )
        NostosMenu(expanded = open, onDismissRequest = { open = false }) {
            if (onEdit != null) {
                NostosMenuItem(
                    text = stringResource(R.string.player_clip_edit),
                    onClick = {
                        open = false
                        onEdit()
                    },
                )
            }
            NostosMenuItem(
                text = stringResource(R.string.audio_clip_delete),
                onClick = {
                    open = false
                    onDelete()
                },
                danger = true,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ClipEditor(
    annotation: Annotation,
    initialStart: Double,
    initialEnd: Double,
    topics: List<Topic>,
    onCancel: () -> Unit,
    onSave: (Double, Double, String, List<String>) -> Unit,
) {
    val colors = NostosTheme.colors
    var startText by remember(annotation.id) { mutableStateOf(formatAudioSeconds(initialStart)) }
    var endText by remember(annotation.id) { mutableStateOf(formatAudioSeconds(initialEnd)) }
    var content by remember(annotation.id) { mutableStateOf(annotation.content) }
    var selectedTopicIds by remember(annotation.id) { mutableStateOf(annotation.topicIds.toSet()) }
    var invalid by remember(annotation.id) { mutableStateOf(false) }
    val parsedStart = parseClockDurationSeconds(startText) ?: parseAudioSeconds(startText)
    val parsedEnd = parseClockDurationSeconds(endText) ?: parseAudioSeconds(endText)

    fun adjust(
        text: String,
        delta: Double,
        update: (String) -> Unit,
    ) {
        val parsed = parseClockDurationSeconds(text) ?: parseAudioSeconds(text) ?: return
        update(formatAudioSeconds((parsed + delta).coerceAtLeast(0.0)))
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.player_clip_edit),
            style = MaterialTheme.typography.titleMedium,
            color = colors.text,
        )
        Spacer(Modifier.height(NostosSpacing.small))
        Text(
            text =
                stringResource(
                    R.string.player_clip_range,
                    AudioPlaybackMath.formatTime(parsedStart ?: initialStart),
                    AudioPlaybackMath.formatTime(parsedEnd ?: initialEnd),
                ),
            style = NostosType.detailMuted,
            color = colors.muted,
        )
        Spacer(Modifier.height(NostosSpacing.small))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                NostosTextField(
                    value = startText,
                    onValueChange = {
                        startText = it
                        invalid = false
                    },
                    label = stringResource(R.string.player_clip_start),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    NostosTextAction(
                        text = stringResource(R.string.player_clip_trim_minus),
                        onClick = {
                            adjust(startText, -5.0) {
                                startText = it
                                invalid = false
                            }
                        },
                    )
                    NostosTextAction(
                        text = stringResource(R.string.player_clip_trim_plus),
                        onClick = {
                            adjust(startText, 5.0) {
                                startText = it
                                invalid = false
                            }
                        },
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                NostosTextField(
                    value = endText,
                    onValueChange = {
                        endText = it
                        invalid = false
                    },
                    label = stringResource(R.string.player_clip_end),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    NostosTextAction(
                        text = stringResource(R.string.player_clip_trim_minus),
                        onClick = {
                            adjust(endText, -5.0) {
                                endText = it
                                invalid = false
                            }
                        },
                    )
                    NostosTextAction(
                        text = stringResource(R.string.player_clip_trim_plus),
                        onClick = {
                            adjust(endText, 5.0) {
                                endText = it
                                invalid = false
                            }
                        },
                    )
                }
            }
        }
        if (invalid) {
            Text(
                text = stringResource(R.string.player_clip_bounds_invalid),
                modifier = Modifier.padding(top = NostosSpacing.xSmall),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.error,
            )
        }
        Spacer(Modifier.height(NostosSpacing.small))
        NostosMultilineField(
            value = content,
            onValueChange = { content = it },
            label = stringResource(R.string.notes_edit_label),
        )
        if (topics.isNotEmpty()) {
            Spacer(Modifier.height(NostosSpacing.small))
            Text(
                text = stringResource(R.string.reader_topic_suggestions),
                style = NostosType.detailMuted,
                color = colors.muted,
            )
            Spacer(Modifier.height(NostosSpacing.xSmall))
            val mentionedKeys = mentionedTopicKeys(content)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
                verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
            ) {
                topics.take(12).forEach { topic ->
                    val key = topicNameKey(topic.name)
                    val isSelected = topic.id in selectedTopicIds || key in mentionedKeys
                    NostosChip(
                        label = topic.name,
                        selected = isSelected,
                        onClick = {
                            val mention = "[[${topic.name}]]"
                            if (isSelected) {
                                selectedTopicIds = selectedTopicIds - topic.id
                                content =
                                    content
                                        .replace(Regex("\\[\\[${Regex.escape(topic.name)}\\]\\]", RegexOption.IGNORE_CASE), "")
                                        .replace(Regex("[ \\t]{2,}"), " ")
                                        .trim()
                            } else {
                                selectedTopicIds = selectedTopicIds + topic.id
                                if (key !in mentionedTopicKeys(content)) {
                                    content = if (content.isBlank()) mention else "$content $mention"
                                }
                            }
                        },
                    )
                }
            }
        }
        Spacer(Modifier.height(NostosSpacing.medium))
        NostosButton(
            text = stringResource(R.string.action_save),
            onClick = {
                val start = parsedStart
                val end = parsedEnd
                if (start == null || end == null || end <= start) {
                    invalid = true
                } else {
                    val mentioned = mentionedTopicKeys(content)
                    val topicIds =
                        (
                            topics.filter { topicNameKey(it.name) in mentioned }.map { it.id } +
                                selectedTopicIds
                        ).distinct()
                    onSave(start, end, content, topicIds)
                }
            },
        )
        Spacer(Modifier.height(NostosSpacing.xSmall))
        NostosButton(
            text = stringResource(R.string.action_cancel),
            onClick = onCancel,
            style = NostosButtonStyle.Quiet,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun AudioNoteSheet(
    draft: AudioNoteDraft,
    topics: List<Topic>,
    onContentChange: (String) -> Unit,
    onToggleTopic: (String) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = NostosTheme.colors
    val timeLabel = AudioPlaybackMath.formatTime(draft.timeSeconds)
    var fieldValue by remember(draft.timeSeconds) {
        mutableStateOf(TextFieldValue(draft.content, TextRange(draft.content.length)))
    }
    LaunchedEffect(draft.content) {
        if (fieldValue.text != draft.content) {
            fieldValue = TextFieldValue(draft.content, TextRange(draft.content.length))
        }
    }
    NostosSheet(onDismissRequest = onDismiss) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = NostosSpacing.screen)
                    .padding(bottom = NostosSpacing.xScreen),
            verticalArrangement = Arrangement.spacedBy(NostosSpacing.medium),
        ) {
            ReaderSheetHeader(
                title = stringResource(R.string.player_note_new_title, timeLabel),
                onClose = onDismiss,
                closeEnabled = !draft.saving,
            )
            NostosMultilineField(
                value = fieldValue,
                onValueChange = { value ->
                    fieldValue = value
                    onContentChange(value.text)
                },
                label = stringResource(R.string.player_note_label),
                placeholder = stringResource(R.string.player_note_placeholder),
                modifier = Modifier.fillMaxWidth().heightIn(min = NostosSizes.noteEditorMinHeight),
                enabled = !draft.saving,
            )
            if (topics.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall)) {
                    Text(
                        text = stringResource(R.string.player_note_topics),
                        style = NostosType.detailMuted,
                        color = colors.muted,
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
                        verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
                    ) {
                        topics.take(12).forEach { topic ->
                            NostosChip(
                                label = topic.name,
                                selected = topic.id in draft.selectedTopicIds,
                                onClick = { onToggleTopic(topic.id) },
                            )
                        }
                    }
                }
            }
            if (draft.failed) {
                HelpNotice(
                    title = stringResource(R.string.player_note_save_failed),
                    danger = true,
                )
            }
            NostosButton(
                text = stringResource(R.string.action_save),
                onClick = onSave,
                enabled = !draft.saving && draft.content.isNotBlank(),
            )
        }
    }
}
