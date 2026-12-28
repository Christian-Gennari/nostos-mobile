package page.nostos.app.ui.reader

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import page.nostos.app.ui.components.NostosMenuSeparator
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
    var switchEditionOpen by remember { mutableStateOf(false) }
    val hasOtherEditions =
        remember(state.bookId, state.editions) {
            switchEditionTargets(state.bookId, state.editions).isNotEmpty()
        }
    val audiobooks =
        remember(state.bookId, state.editions) {
            pairedAudiobooks(state.bookId, state.editions)
        }
    val canListenAlong = readAlongEnabled && audiobooks.isNotEmpty()
    val modal =
        state.sheet != ReaderSheet.None ||
            state.selection != null ||
            state.noteDraft != null ||
            state.annotationEditor != null ||
            state.footnoteText != null ||
            state.imageInspect != null ||
            state.passageDraft != null ||
            listenSheetOpen ||
            switchEditionOpen
    BackHandler(enabled = modal) {
        when {
            switchEditionOpen -> switchEditionOpen = false
            listenSheetOpen -> listenSheetOpen = false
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
                                readAloudState = readAloudState,
                                readAloudActions = readAloudActions,
                                readAlongState = readAlongState,
                                readAlongActions = readAlongActions,
                                onOpenListen = { listenSheetOpen = true },
                                canListenAlong = canListenAlong,
                                audiobooks = audiobooks,
                                onListenAlong = actions.onListenAlong,
                                hasOtherEditions = hasOtherEditions,
                                onOpenSwitchEdition = { switchEditionOpen = true },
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
                    if (state.lookup.isActive ||
                        state.lookup.moveUndo != null ||
                        state.lookup.resumeOfferVisible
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
                                    ).windowInsetsPadding(WindowInsets.navigationBars),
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
                            onListenHere = { listenSheetOpen = true }.takeIf { canListenAlong },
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
                onDismiss = { listenSheetOpen = false },
                audiobooks = audiobooks,
                readAlongEnabled = readAlongEnabled,
                onAudiobook = { audioBookId ->
                    listenSheetOpen = false
                    actions.onListenAlong(audioBookId)
                },
            )
        }
        if (switchEditionOpen) {
            SwitchEditionDialog(
                bookTitle = state.bookTitle,
                editions = state.editions,
                sourceBookId = state.bookId,
                onChoose = actions.onChooseEdition,
                onOpenWhereLeft = actions.onOpenEditionWhereLeft,
                onDismiss = { switchEditionOpen = false },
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
    readAloudState: ReadAloudUiState,
    readAloudActions: ReadAloudActions,
    readAlongState: ReadAlongUiState,
    readAlongActions: ReadAlongActions,
    onOpenListen: () -> Unit,
    canListenAlong: Boolean,
    audiobooks: List<BookSummary>,
    onListenAlong: (String) -> Unit,
    hasOtherEditions: Boolean,
    onOpenSwitchEdition: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    var menuExpanded by remember { mutableStateOf(false) }
    val hasMoreMenu =
        readAloudState.available ||
            readAloudState.active ||
            readAlongState.active ||
            canListenAlong ||
            hasOtherEditions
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
                ReaderListenButton(
                    readAlongState = readAlongState,
                    readAlongActions = readAlongActions,
                    readAloudState = readAloudState,
                    readAloudActions = readAloudActions,
                    canListenAlong = canListenAlong,
                    audiobooks = audiobooks,
                    onListenAlong = onListenAlong,
                )
                if (hasMoreMenu) {
                    Box {
                        NostosIconButton(
                            painter = painterResource(R.drawable.ic_more_vertical),
                            contentDescription = stringResource(R.string.reader_more_actions),
                            onClick = { menuExpanded = true },
                            tint = if (readAloudState.active || readAlongState.active) colors.accent else colors.text,
                        )
                        NostosMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                        ) {
                            if (readAloudState.available || readAloudState.active || readAlongState.active || canListenAlong) {
                                NostosMenuLabel(text = stringResource(R.string.reader_more_listen_section))
                                if (readAlongState.active) {
                                    NostosMenuItem(
                                        text = stringResource(R.string.reader_more_stop_listening_along),
                                        painter = painterResource(R.drawable.ic_stop),
                                        onClick = {
                                            menuExpanded = false
                                            readAlongActions.onStop()
                                        },
                                    )
                                } else if (readAloudState.active) {
                                    NostosMenuItem(
                                        text = stringResource(R.string.reader_more_stop_read_aloud),
                                        painter = painterResource(R.drawable.ic_stop),
                                        onClick = {
                                            menuExpanded = false
                                            readAloudActions.onStop()
                                        },
                                    )
                                } else {
                                    val listenHint =
                                        when {
                                            canListenAlong && readAloudState.available -> {
                                                stringResource(R.string.reader_more_listen_paired_hint)
                                            }

                                            canListenAlong -> {
                                                stringResource(R.string.reader_more_listen_paired_only_hint)
                                            }

                                            else -> {
                                                stringResource(R.string.reader_more_listen_hint)
                                            }
                                        }
                                    NostosMenuItem(
                                        text = stringResource(R.string.reader_more_listen),
                                        hint = listenHint,
                                        painter = painterResource(R.drawable.ic_headphones),
                                        onClick = {
                                            menuExpanded = false
                                            onOpenListen()
                                        },
                                    )
                                }
                            }
                            if (hasOtherEditions) {
                                if (readAloudState.available || readAloudState.active || readAlongState.active ||
                                    canListenAlong
                                ) {
                                    NostosMenuSeparator()
                                }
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
    onListenHere: (() -> Unit)?,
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
                state.audioEditionId?.let { audioId ->
                    ReaderIconAction(
                        painter = painterResource(R.drawable.ic_headphones),
                        label = stringResource(R.string.reader_chrome_listen),
                        // With a paired audiobook the book stays open; else this opens the player.
                        onClick = { onListenHere?.invoke() ?: actions.onSwitchToAudio(audioId) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}
