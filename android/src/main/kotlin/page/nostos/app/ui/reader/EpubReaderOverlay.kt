package page.nostos.app.ui.reader

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import page.nostos.app.R
import page.nostos.app.readalong.ReadAlongUiState
import page.nostos.app.readaloud.ReadAloudUiState
import page.nostos.app.ui.components.BackButton
import page.nostos.app.ui.components.HelpNotice
import page.nostos.app.ui.components.LineDivider
import page.nostos.app.ui.components.NostosIconButton
import page.nostos.app.ui.components.NostosMenu
import page.nostos.app.ui.components.NostosMenuItem
import page.nostos.app.ui.components.NostosMenuLabel
import page.nostos.app.ui.components.NostosProgressBar
import page.nostos.app.ui.components.NostosTextAction
import page.nostos.app.ui.reader.epub.EpubCfiBridge
import page.nostos.app.ui.reader.epub.EpubReaderUiState
import page.nostos.app.ui.reader.epub.ReaderSheet
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.shared.repository.BookSummary
import page.nostos.shared.repository.BookType
import kotlin.math.roundToInt

/**
 * All Compose chrome for the EPUB reader. The WebView lives underneath in the
 * host Activity; this overlay only draws the quiet top bar, footer, selection
 * bar, sheets and popovers.
 */
@Composable
fun EpubReaderOverlay(
    state: EpubReaderUiState,
    actions: EpubReaderActions,
    modifier: Modifier = Modifier,
    readAloudState: ReadAloudUiState = ReadAloudUiState(),
    readAloudActions: ReadAloudActions = ReadAloudActions(),
    readAlongState: ReadAlongUiState = ReadAlongUiState(),
    readAlongActions: ReadAlongActions = ReadAlongActions(),
    readAlongEnabled: Boolean = false,
) {
    var listenSheetOpen by remember { mutableStateOf(false) }
    var switchEditionCandidates by remember { mutableStateOf<List<BookSummary>?>(null) }
    val otherTextEditions =
        remember(state.bookId, state.editions) {
            state.editions.filter { it.id != state.bookId && it.hasFile && it.type != BookType.Audiobook }
        }
    val hasOtherTextEditions =
        remember(state.bookId, otherTextEditions) {
            switchEditionTargets(state.bookId, otherTextEditions).isNotEmpty()
        }
    val audiobooks =
        remember(state.bookId, state.editions) {
            pairedAudiobooks(state.bookId, state.editions)
        }
    val editionSwitch = rememberEditionSwitchState()
    val closeListenSheet = {
        editionSwitch.cancel()
        listenSheetOpen = false
    }
    val openFullPlayer: (String) -> Unit = { audioBookId ->
        if (audiobooks.size > 1) {
            listenSheetOpen = false
            switchEditionCandidates = audiobooks
        } else {
            listenSheetOpen = true
            editionSwitch.start {
                actions.onSwitchToAudio(audioBookId)
                listenSheetOpen = false
            }
        }
    }
    val fullPlayerAudioId = audiobooks.firstOrNull()?.id ?: state.audioEditionId
    val canListenAlong = readAlongEnabled && audiobooks.isNotEmpty()
    val listenActive = readAlongState.active || readAloudState.active
    val showListenControl = canListenAlong || fullPlayerAudioId != null || readAloudState.available || listenActive
    val modal =
        state.sheet != ReaderSheet.None ||
            state.selection != null ||
            state.noteDraft != null ||
            state.annotationEditor != null ||
            state.footnoteText != null ||
            state.imageInspect != null ||
            state.passageDraft != null ||
            listenSheetOpen ||
            switchEditionCandidates != null
    BackHandler(enabled = modal) {
        when {
            switchEditionCandidates != null -> switchEditionCandidates = null
            listenSheetOpen -> closeListenSheet()
            else -> actions.onBack()
        }
    }
    Box(modifier = modifier.fillMaxSize()) {
        when {
            state.error -> {
                ReaderErrorOverlay(onBack = actions.onBack)
            }

            state.loading -> {
                Box(
                    modifier = Modifier.fillMaxSize().background(NostosTheme.colors.background),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.book_loading),
                        style = MaterialTheme.typography.bodyLarge,
                        color = NostosTheme.colors.muted,
                    )
                }
            }

            state.imageInspect != null -> {
                ImageInspectorOverlay(
                    image = state.imageInspect,
                    actions = actions,
                )
            }

            state.footnoteText != null -> {
                FootnoteOverlay(
                    text = state.footnoteText,
                    actions = actions,
                )
            }

            state.annotationEditor != null -> {
                AnnotationEditorSheet(state = state, actions = actions)
            }

            state.noteDraft != null -> {
                NoteDraftSheet(state = state, actions = actions)
            }

            state.passageDraft != null -> {
                PassageDraftSheet(
                    draft = state.passageDraft,
                    topics = state.topics,
                    penColour = state.selectionPen.wireName,
                    onTitleChange = actions.onPassageTitleChange,
                    onNoteChange = actions.onPassageNoteChange,
                    onToggleTopic = actions.onPassageToggleTopic,
                    onSave = actions.onPassageSave,
                    onDismiss = actions.onPassageDismiss,
                )
            }

            state.selection != null -> {
                SelectionBarOverlay(state = state, actions = actions)
            }

            state.sheet != ReaderSheet.None -> {
                when (state.sheet) {
                    ReaderSheet.Toc -> TocSheet(state, actions)
                    ReaderSheet.Search -> SearchSheet(state, actions)
                    ReaderSheet.Notes -> NotesSheet(state, actions)
                    ReaderSheet.Text -> TextSettingsSheet(state, actions)
                    ReaderSheet.None -> Unit
                }
            }

            else -> {
                val showChrome = state.chromeVisible
                val remotePercent = state.remotePercent?.takeIf { !state.lookup.isActive }
                if (showChrome || remotePercent != null) {
                    Column(
                        modifier =
                            Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth(),
                    ) {
                        if (showChrome) {
                            ReaderTopBar(
                                title = state.bookTitle,
                                author = state.bookAuthor,
                                onBack = actions.onBack,
                                onSearch = { actions.onOpenSheet(ReaderSheet.Search) },
                                hasOtherEditions = hasOtherTextEditions,
                                onOpenSwitchEdition = { switchEditionCandidates = otherTextEditions },
                            )
                        }
                        if (remotePercent != null) {
                            RemoteOfferBanner(
                                percent = remotePercent,
                                applyStatusBarPadding = !showChrome,
                                onJump = actions.onRemoteJump,
                                onDismiss = actions.onRemoteDismiss,
                            )
                        }
                    }
                }
                Column(
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val listening = readAlongState.active || readAloudState.active
                    if (state.lookup.showsBar(controlsVisible = showChrome && !listening) &&
                        !readAlongState.needsRoom()
                    ) {
                        ReaderLookupBar(
                            lookup = state.lookup,
                            actions = actions.lookupActions,
                            modifier =
                                Modifier
                                    .padding(
                                        start = NostosSpacing.small,
                                        end = NostosSpacing.small,
                                        top = NostosSpacing.xSmall,
                                    ).then(
                                        // Below it, the footer or the audio bar already clears the system bar.
                                        if (showChrome || listening) {
                                            Modifier
                                        } else {
                                            Modifier.navigationBarsPadding()
                                        },
                                    ),
                        )
                    }
                    val barModifier =
                        Modifier
                            .align(Alignment.CenterHorizontally)
                            .then(if (!showChrome) Modifier.navigationBarsPadding() else Modifier)
                            .padding(
                                start = NostosSpacing.xSmall,
                                end = NostosSpacing.xSmall,
                                top = NostosSpacing.xSmall,
                                bottom = NostosSpacing.small,
                            )
                    if (readAlongState.active) {
                        ReadAlongBar(
                            state = readAlongState,
                            actions = readAlongActions,
                            editions = audiobooks,
                            canSyncText = readAlongEnabled,
                            canMatchPlace = true,
                            canReadAloud = readAloudState.available || readAloudState.active,
                            resting = !showChrome,
                            modifier = barModifier,
                        )
                    } else {
                        ReadAloudBar(
                            state = readAloudState,
                            actions = readAloudActions,
                            resting = !showChrome,
                            modifier = barModifier,
                            audiobooks = if (canListenAlong) audiobooks else emptyList(),
                            onSelectAudiobook = actions.onListenAlong,
                        )
                    }
                    if (showChrome) {
                        ReaderFooter(
                            state = state,
                            actions = actions,
                            showListen = showListenControl,
                            listenActive = listenActive,
                            onListenClick = {
                                when {
                                    readAlongState.active -> {
                                        readAlongActions.onStop()
                                    }

                                    readAloudState.active -> {
                                        readAloudActions.onStop()
                                    }

                                    canListenAlong -> {
                                        listenSheetOpen = true
                                    }

                                    audiobooks.isNotEmpty() && readAloudState.available -> {
                                        listenSheetOpen = true
                                    }

                                    fullPlayerAudioId != null -> {
                                        openFullPlayer(fullPlayerAudioId)
                                    }

                                    readAloudState.available -> {
                                        readAloudActions.onReadAloud()
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }
        if (listenSheetOpen) {
            ListenWhileReadingSheet(
                bookTitle = state.bookTitle,
                readAloudOffered = readAloudState.available,
                onReadAloud = {
                    listenSheetOpen = false
                    readAloudActions.onReadAloud()
                },
                onDismiss = closeListenSheet,
                audiobooks = audiobooks,
                readAlongEnabled = readAlongEnabled,
                onAudiobook = { audioBookId ->
                    listenSheetOpen = false
                    actions.onListenAlong(audioBookId)
                },
                onOpenFullPlayer = openFullPlayer,
                fullPlayerStatus = editionSwitch.statusText(),
            )
        }
        switchEditionCandidates?.let { candidates ->
            SwitchEditionDialog(
                bookTitle = state.bookTitle,
                editions = candidates,
                sourceBookId = state.bookId,
                onChoose = actions.onChooseEdition,
                onOpenWhereLeft = actions.onOpenEditionWhereLeft,
                onDismiss = { switchEditionCandidates = null },
            )
        }
        state.passageMark?.let { mark ->
            val showPill =
                state.repin == null &&
                    state.passageDraft == null &&
                    state.selection == null &&
                    state.noteDraft == null &&
                    state.annotationEditor == null &&
                    state.imageInspect == null &&
                    state.footnoteText == null &&
                    state.sheet == ReaderSheet.None &&
                    !state.error &&
                    !state.loading
            if (showPill) {
                PassageMarkPill(
                    mark = mark,
                    onGoToMark = actions.onPassageGoToMark,
                    onCancel = actions.onPassageCancel,
                    modifier =
                        Modifier
                            .align(Alignment.TopCenter)
                            .statusBarsPadding()
                            .padding(
                                top = if (state.chromeVisible) NostosSizes.topBarHeight else NostosSpacing.small,
                                start = NostosSpacing.medium,
                                end = NostosSpacing.medium,
                            ),
                )
            }
        }
        ReaderReadAgainDialog(
            visible = state.lookup.readAgainConfirmPending,
            onConfirm = actions.lookupActions.onConfirmReadAgain,
            onDismiss = actions.lookupActions.onCancelReadAgain,
        )
        state.repin?.let { repin ->
            val showRepin =
                state.passageDraft == null &&
                    state.selection == null &&
                    state.noteDraft == null &&
                    state.annotationEditor == null &&
                    state.imageInspect == null &&
                    state.footnoteText == null &&
                    state.sheet == ReaderSheet.None &&
                    !state.error &&
                    !state.loading
            if (showRepin) {
                RepinPill(
                    repin = repin,
                    hint = stringResource(R.string.reader_repin_hint_epub),
                    onCancel = actions.onRepinCancel,
                    modifier =
                        Modifier
                            .align(Alignment.TopCenter)
                            .statusBarsPadding()
                            .padding(
                                top = if (state.chromeVisible) NostosSizes.topBarHeight else NostosSpacing.small,
                                start = NostosSpacing.medium,
                                end = NostosSpacing.medium,
                            ),
                )
            }
        }
    }
}

@Composable
private fun ReaderErrorOverlay(onBack: () -> Unit) {
    val colors = NostosTheme.colors
    Box(
        modifier = Modifier.fillMaxSize().background(colors.background).statusBarsPadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = NostosSpacing.screen)) {
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = NostosSizes.topBarHeight),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BackButton(onClick = onBack)
            }
            HelpNotice(
                title = stringResource(R.string.reader_open_failed_title),
                body = stringResource(R.string.reader_open_failed_body),
                modifier = Modifier.padding(top = NostosSpacing.large),
                danger = true,
            )
        }
    }
}

@Composable
private fun ReaderTopBar(
    title: String,
    author: String?,
    onBack: () -> Unit,
    onSearch: () -> Unit,
    hasOtherEditions: Boolean,
    onOpenSwitchEdition: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    var menuExpanded by remember { mutableStateOf(false) }
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .background(colors.background)
                .statusBarsPadding(),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = ReaderSizes.topBarHeight)
                    .padding(horizontal = NostosSpacing.screen),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BackButton(onClick = onBack)
            Column(
                modifier =
                    Modifier
                        .weight(1f)
                        .padding(end = NostosSpacing.small),
            ) {
                Text(
                    text = title,
                    modifier = Modifier.semantics { heading() },
                    style = NostosType.cardTitle,
                    color = colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!author.isNullOrBlank()) {
                    Text(
                        text = author,
                        style = NostosType.detailMuted,
                        color = colors.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Row(
                modifier = Modifier.offset(x = NostosSizes.topBarIconInset),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NostosIconButton(
                    painter = painterResource(R.drawable.ic_search),
                    contentDescription = stringResource(R.string.reader_search),
                    onClick = onSearch,
                    tint = colors.text,
                )
                if (hasOtherEditions) {
                    Box {
                        NostosIconButton(
                            painter = painterResource(R.drawable.ic_more_vertical),
                            contentDescription = stringResource(R.string.reader_more_actions),
                            onClick = { menuExpanded = true },
                            tint = colors.text,
                        )
                        NostosMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                        ) {
                            NostosMenuLabel(text = stringResource(R.string.reader_more_switch_section))
                            NostosMenuItem(
                                text = stringResource(R.string.switch_edition_title),
                                hint = stringResource(R.string.reader_more_switch_ebook_hint),
                                painter = painterResource(R.drawable.ic_arrow_square_out),
                                onClick = {
                                    menuExpanded = false
                                    onOpenSwitchEdition()
                                },
                            )
                        }
                    }
                }
            }
        }
        LineDivider()
    }
}

@Composable
private fun RemoteOfferBanner(
    percent: Double,
    applyStatusBarPadding: Boolean,
    onJump: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .background(colors.surface)
                .then(if (applyStatusBarPadding) Modifier.statusBarsPadding() else Modifier),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = NostosSizes.touchTarget)
                    .padding(start = NostosSpacing.screen, end = NostosSpacing.small),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.reader_remote_ahead, percent.roundToInt().coerceIn(0, 100)),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.text,
            )
            NostosTextAction(
                text = stringResource(R.string.reader_remote_jump),
                onClick = onJump,
            )
            NostosIconButton(
                painter = painterResource(R.drawable.ic_close),
                contentDescription = stringResource(R.string.reader_remote_dismiss),
                onClick = onDismiss,
                tint = colors.muted,
            )
        }
        LineDivider()
    }
}

@Composable
private fun ReaderFooter(
    state: EpubReaderUiState,
    actions: EpubReaderActions,
    showListen: Boolean,
    listenActive: Boolean,
    onListenClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    val percent = state.percent.coerceIn(0.0, 100.0)
    val progressDesc = stringResource(R.string.reader_progress_description)
    val currentHref = EpubCfiBridge.normalizeHref(state.currentHref)
    val chapter =
        state.toc
            .firstOrNull { entry ->
                currentHref.isNotEmpty() && EpubCfiBridge.normalizeHref(entry.href) == currentHref
            }?.title
            ?.takeIf { it.isNotBlank() && it != state.bookTitle }
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .background(colors.surface)
                .navigationBarsPadding(),
    ) {
        LineDivider()
        Column(modifier = Modifier.padding(horizontal = NostosSpacing.screen)) {
            NostosProgressBar(
                progress = (percent / 100.0).toFloat().coerceIn(0f, 1f),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(top = NostosSpacing.medium, bottom = NostosSpacing.small)
                        .semantics { contentDescription = progressDesc },
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (chapter != null) {
                    Text(
                        text = chapter,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }
                Text(
                    text = stringResource(R.string.reader_percent, percent.roundToInt().coerceIn(0, 100)),
                    style = NostosType.tabularDetail,
                    color = colors.lightText,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = NostosSpacing.xSmall, bottom = NostosSpacing.xSmall),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ReaderIconAction(
                    painter = painterResource(R.drawable.ic_list),
                    label = stringResource(R.string.reader_chrome_contents),
                    onClick = { actions.onOpenSheet(ReaderSheet.Toc) },
                    modifier = Modifier.weight(1f),
                )
                ReaderIconAction(
                    painter = painterResource(R.drawable.ic_notebook),
                    label = stringResource(R.string.reader_chrome_notes),
                    onClick = { actions.onOpenSheet(ReaderSheet.Notes) },
                    showBadge = state.annotations.isNotEmpty(),
                    modifier = Modifier.weight(1f),
                )
                ReaderIconAction(
                    painter = painterResource(R.drawable.ic_sparkle_filled),
                    label = stringResource(R.string.reader_chrome_ask),
                    onClick = actions.onAskNostos,
                    accent = true,
                    modifier = Modifier.weight(1f),
                )
                ReaderIconAction(
                    painter = painterResource(R.drawable.ic_text_aa),
                    label = stringResource(R.string.reader_chrome_text),
                    onClick = { actions.onOpenSheet(ReaderSheet.Text) },
                    modifier = Modifier.weight(1f),
                )
                if (showListen) {
                    ReaderIconAction(
                        painter = painterResource(R.drawable.ic_headphones),
                        label = stringResource(R.string.reader_chrome_listen),
                        contentDescription =
                            if (listenActive) {
                                stringResource(R.string.reader_topbar_stop_listening)
                            } else {
                                null
                            },
                        accent = listenActive,
                        onClick = onListenClick,
                        modifier = Modifier.weight(1f).testTag("reader-listen"),
                    )
                }
            }
        }
    }
}
