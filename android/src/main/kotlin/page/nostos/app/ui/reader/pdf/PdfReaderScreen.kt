package page.nostos.app.ui.reader.pdf

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import page.nostos.app.R
import page.nostos.app.readalong.ReadAlongUiState
import page.nostos.app.readaloud.ReadAloudUiState
import page.nostos.app.ui.components.BackButton
import page.nostos.app.ui.components.HelpNotice
import page.nostos.app.ui.components.LineDivider
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosChip
import page.nostos.app.ui.components.NostosIconButton
import page.nostos.app.ui.components.NostosMenu
import page.nostos.app.ui.components.NostosMenuItem
import page.nostos.app.ui.components.NostosMenuLabel
import page.nostos.app.ui.components.NostosMenuSeparator
import page.nostos.app.ui.components.NostosMultilineField
import page.nostos.app.ui.components.NostosProgressBar
import page.nostos.app.ui.components.NostosSegmented
import page.nostos.app.ui.components.NostosSheet
import page.nostos.app.ui.components.NostosTextAction
import page.nostos.app.ui.components.NostosTextField
import page.nostos.app.ui.components.QuoteBlock
import page.nostos.app.ui.components.TopicLinkedText
import page.nostos.app.ui.components.highlightPen
import page.nostos.app.ui.reader.ListenWhileReadingSheet
import page.nostos.app.ui.reader.PassageDraftSheet
import page.nostos.app.ui.reader.PassageMarkPill
import page.nostos.app.ui.reader.ReadAlongActions
import page.nostos.app.ui.reader.ReadAlongBar
import page.nostos.app.ui.reader.ReadAloudActions
import page.nostos.app.ui.reader.ReadAloudBar
import page.nostos.app.ui.reader.ReaderIconAction
import page.nostos.app.ui.reader.ReaderListenButton
import page.nostos.app.ui.reader.ReaderLookupActions
import page.nostos.app.ui.reader.ReaderLookupBar
import page.nostos.app.ui.reader.ReaderReadAgainDialog
import page.nostos.app.ui.reader.ReaderSheetHeader
import page.nostos.app.ui.reader.ReaderStepper
import page.nostos.app.ui.reader.RepinPill
import page.nostos.app.ui.reader.SelectionActions
import page.nostos.app.ui.reader.SwitchEditionDialog
import page.nostos.app.ui.reader.SwitchEditionOutcome
import page.nostos.app.ui.reader.pairedAudiobooks
import page.nostos.app.ui.reader.switchEditionTargets
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.shared.repository.BookSummary
import page.nostos.shared.repository.PlacedState

/** Callbacks of the PDF reader chrome; grouped so screens and tests stay readable. */
data class PdfReaderActions(
    val back: () -> Unit = {},
    val openContents: () -> Unit = {},
    val closeContents: () -> Unit = {},
    val openNotes: () -> Unit = {},
    val closeNotes: () -> Unit = {},
    val openGoToPage: () -> Unit = {},
    val closeGoToPage: () -> Unit = {},
    val updateGoToPageInput: (String) -> Unit = {},
    val confirmGoToPage: () -> Unit = {},
    val goToPage: (Int) -> Unit = {},
    val openNoteFromNotes: (String) -> Unit = {},
    val editNoteFromNotes: (String) -> Unit = {},
    val openPageNoteEditor: () -> Unit = {},
    val selectSelectionPen: (String) -> Unit = {},
    val saveSelectionPassage: () -> Unit = {},
    val addNoteToSelection: () -> Unit = {},
    val cancelSelection: () -> Unit = {},
    val dismissNotice: () -> Unit = {},
    val selectEditorColour: (String) -> Unit = {},
    val editorTextChange: (String, Int) -> Unit = { _, _ -> },
    val editorInsertTopic: (String) -> Unit = {},
    val saveEditor: () -> Unit = {},
    val dismissEditor: () -> Unit = {},
    val deleteEditorAnnotation: () -> Unit = {},
    val toggleDarkReading: () -> Unit = {},
    val toggleSinglePage: () -> Unit = {},
    val jumpRemote: () -> Unit = {},
    val dismissRemote: () -> Unit = {},
    val retryWeb: () -> Unit = {},
    val zoomIn: () -> Unit = {},
    val zoomOut: () -> Unit = {},
    val fitWidth: () -> Unit = {},
    val askNostos: () -> Unit = {},
    val openViewSettings: () -> Unit = {},
    val closeViewSettings: () -> Unit = {},
    val rotateLeft: () -> Unit = {},
    val rotateRight: () -> Unit = {},
    val resetRotation: () -> Unit = {},
    val selectZoom: (PdfZoom) -> Unit = {},
    val selectScrollMode: (PdfScrollMode) -> Unit = {},
    val setPageInverted: (Boolean) -> Unit = {},
    val markPassage: () -> Unit = {},
    val markPassageHere: () -> Unit = {},
    val goToPassageMark: () -> Unit = {},
    val cancelPassageMark: () -> Unit = {},
    val passageTitleChange: (String) -> Unit = {},
    val passageNoteChange: (String) -> Unit = {},
    val passageToggleTopic: (String) -> Unit = {},
    val passageSave: () -> Unit = {},
    val passageDismiss: () -> Unit = {},
    val repinNote: (String) -> Unit = {},
    val repinCancel: () -> Unit = {},
    val saveRepin: () -> Unit = {},
    val useCurrentPlaceRepin: () -> Unit = {},
    val consumeJump: (Long) -> Unit = {},
    val chooseEdition: suspend (String) -> SwitchEditionOutcome = { SwitchEditionOutcome.Failed },
    val openEditionWhereLeft: (String) -> Unit = {},
    val listenAlong: (String) -> Unit = {},
    val lookupActions: ReaderLookupActions = ReaderLookupActions(),
)

/**
 * The PDF reader screen: local-only WebView, native chrome and sheets.
 * [webContent] is the actual WebView slot; tests pass nothing in its place.
 */
@Composable
fun PdfReaderScreen(
    state: PdfReaderUiState,
    webViewSupported: Boolean,
    modifier: Modifier = Modifier,
    webViewMajor: Int? = null,
    actions: PdfReaderActions = PdfReaderActions(),
    webController: PdfWebController? = null,
    webContent: @Composable (Modifier) -> Unit = {},
    readAloudState: ReadAloudUiState = ReadAloudUiState(),
    readAloudActions: ReadAloudActions = ReadAloudActions(),
    readAlongState: ReadAlongUiState = ReadAlongUiState(),
    readAlongActions: ReadAlongActions = ReadAlongActions(),
    readAlongEnabled: Boolean = false,
) {
    LaunchedEffect(webController, state.highlights) {
        if (webController != null) {
            webController.setHighlights(PdfWebPayloads.highlightsJson(state.highlights))
        }
    }
    LaunchedEffect(webController, state.darkReading) {
        webController?.setDark(state.darkReading)
    }
    LaunchedEffect(webController, state.singlePage) {
        webController?.setSinglePage(state.singlePage)
    }
    LaunchedEffect(webController, state.rotation) {
        webController?.setRotation(state.rotation)
    }
    LaunchedEffect(webController, state.zoom) {
        webController?.setZoom(state.zoom)
    }
    LaunchedEffect(webController, state.pageInverted) {
        webController?.setPageInverted(state.pageInverted)
    }
    LaunchedEffect(webController, state.jumpRequest?.id, state.webReady) {
        val jump = state.jumpRequest
        if (webController != null && jump != null && state.webReady) {
            webController.goToPosition(jump.pageNumber, jump.yPercent)
            actions.consumeJump(jump.id)
        }
    }
    LaunchedEffect(webController, state.clearSelectionSignal) {
        if (webController != null && state.clearSelectionSignal > 0) {
            webController.clearSelection()
        }
    }
    LaunchedEffect(webController, state.webReloadSignal) {
        if (webController != null && state.webReloadSignal > 0) {
            webController.reload()
        }
    }
    when {
        !webViewSupported -> {
            PdfWebViewUnsupportedScreen(
                currentMajor = webViewMajor,
                onBack = actions.back,
                modifier = modifier,
            )
        }

        state.unavailable -> {
            PdfUnavailableScreen(onBack = actions.back, modifier = modifier)
        }

        else -> {
            PdfReaderChrome(
                state = state,
                actions = actions,
                webContent = webContent,
                modifier = modifier,
                readAloudState = readAloudState,
                readAloudActions = readAloudActions,
                readAlongState = readAlongState,
                readAlongActions = readAlongActions,
                readAlongEnabled = readAlongEnabled,
            )
        }
    }
}

@Composable
private fun PdfWebViewUnsupportedScreen(
    currentMajor: Int?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(colors.background)
                .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier =
                Modifier
                    .widthIn(max = NostosSizes.contentMaxWidth)
                    .fillMaxSize()
                    .padding(horizontal = NostosSpacing.screen),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = NostosSizes.topBarHeight),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BackButton(onClick = onBack)
            }
            Text(
                text = stringResource(R.string.pdf_webview_unsupported_title),
                modifier = Modifier.padding(top = NostosSpacing.xLarge).semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
                color = colors.text,
            )
            Text(
                text =
                    stringResource(
                        R.string.pdf_webview_unsupported_body,
                        PdfWebViewVersion.MIN_MAJOR,
                    ),
                modifier = Modifier.padding(top = NostosSpacing.medium),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.muted,
            )
            if (currentMajor != null) {
                Text(
                    text = stringResource(R.string.pdf_webview_unsupported_current, currentMajor),
                    modifier = Modifier.padding(top = NostosSpacing.small),
                    style = NostosType.detailMuted,
                    color = colors.lightText,
                )
            }
        }
    }
}

@Composable
private fun PdfUnavailableScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(colors.background)
                .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier =
                Modifier
                    .widthIn(max = NostosSizes.contentMaxWidth)
                    .fillMaxSize()
                    .padding(horizontal = NostosSpacing.screen),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = NostosSizes.topBarHeight),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BackButton(onClick = onBack)
            }
            Text(
                text = stringResource(R.string.pdf_unavailable_title),
                modifier = Modifier.padding(top = NostosSpacing.xLarge).semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
                color = colors.text,
            )
            Text(
                text = stringResource(R.string.pdf_unavailable_body),
                modifier = Modifier.padding(top = NostosSpacing.medium),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.muted,
            )
        }
    }
}

@Composable
private fun PdfReaderChrome(
    state: PdfReaderUiState,
    actions: PdfReaderActions,
    webContent: @Composable (Modifier) -> Unit,
    modifier: Modifier = Modifier,
    readAloudState: ReadAloudUiState = ReadAloudUiState(),
    readAloudActions: ReadAloudActions = ReadAloudActions(),
    readAlongState: ReadAlongUiState = ReadAlongUiState(),
    readAlongActions: ReadAlongActions = ReadAlongActions(),
    readAlongEnabled: Boolean = false,
) {
    val colors = NostosTheme.colors
    var showListenSheet by remember { mutableStateOf(false) }
    var showSwitchEdition by remember { mutableStateOf(false) }
    BackHandler(enabled = showListenSheet || showSwitchEdition) {
        if (showSwitchEdition) showSwitchEdition = false else showListenSheet = false
    }
    val hasOtherEditions =
        remember(state.bookId, state.editions) {
            switchEditionTargets(state.bookId, state.editions).isNotEmpty()
        }
    val audiobooks =
        remember(state.bookId, state.editions) {
            pairedAudiobooks(state.bookId, state.editions)
        }
    val canListenAlong = readAlongEnabled && audiobooks.isNotEmpty()
    val selection = state.selection
    val showSelectionBar = selection != null && state.editor == null
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = colors.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            PdfReaderTopBar(
                state = state,
                actions = actions,
                readAloudState = readAloudState,
                readAloudActions = readAloudActions,
                readAlongState = readAlongState,
                readAlongActions = readAlongActions,
                onOpenListen = { showListenSheet = true },
                canListenAlong = canListenAlong,
                audiobooks = audiobooks,
                onListenAlong = actions.listenAlong,
                hasOtherEditions = hasOtherEditions,
                onOpenSwitchEdition = { showSwitchEdition = true },
            )
        },
        bottomBar = {
            Column(modifier = Modifier.fillMaxWidth()) {
                if (state.lookup.isActive ||
                    state.lookup.moveUndo != null ||
                    state.lookup.resumeOfferVisible
                ) {
                    ReaderLookupBar(
                        lookup = state.lookup,
                        actions = actions.lookupActions,
                        modifier =
                            Modifier
                                .align(Alignment.CenterHorizontally)
                                .padding(
                                    horizontal = NostosSpacing.small,
                                    vertical = NostosSpacing.xSmall,
                                ),
                    )
                }
                if (!showSelectionBar) {
                    PdfReaderBottomBar(
                        state = state,
                        actions = actions,
                    )
                }
            }
        },
    ) { padding ->
        Box(
            modifier =
                Modifier
                    .padding(padding)
                    .fillMaxSize()
                    .background(colors.background),
        ) {
            if (state.contentReady) {
                webContent(Modifier.fillMaxSize())
            }
            if (!state.contentReady || (!state.webReady && !state.webError)) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.pdf_loading),
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.muted,
                    )
                }
            }
            if (state.webError) {
                PdfWebErrorOverlay(onRetry = actions.retryWeb)
            }
            val topSelection = selection?.takeIf { showSelectionBar && it.preferTop }
            val bottomSelection = selection?.takeIf { showSelectionBar && !it.preferTop }
            Column(
                modifier =
                    Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .padding(horizontal = NostosSpacing.medium, vertical = NostosSpacing.small),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(NostosSpacing.small),
            ) {
                if (!state.lookup.isActive) {
                    state.remoteOffer?.let { offer ->
                        PdfRemoteOfferBanner(offer = offer, actions = actions)
                    }
                }
                state.notice?.let { notice ->
                    PdfNoticeBanner(notice = notice, onDismiss = actions.dismissNotice)
                }
                state.passageMark?.let { mark ->
                    if (state.passageDraft == null && state.selection == null) {
                        PassageMarkPill(
                            mark = mark,
                            onGoToMark = actions.goToPassageMark,
                            onCancel = actions.cancelPassageMark,
                        )
                    }
                }
                state.repin?.let { repin ->
                    if (state.passageDraft == null && state.selection == null) {
                        RepinPill(
                            repin = repin,
                            hint = stringResource(R.string.reader_repin_hint_pdf),
                            onCancel = actions.repinCancel,
                            onUseHere = actions.useCurrentPlaceRepin,
                            useHereLabel = stringResource(R.string.reader_repin_use_page),
                        )
                    }
                }
                if (topSelection != null) {
                    PdfSelectionBar(
                        state = state,
                        selection = topSelection,
                        actions = actions,
                    )
                }
            }
            if (bottomSelection != null) {
                PdfSelectionBar(
                    state = state,
                    selection = bottomSelection,
                    actions = actions,
                    modifier =
                        Modifier
                            .align(Alignment.BottomCenter)
                            .padding(NostosSpacing.medium),
                )
            }
            val barModifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(
                        horizontal = NostosSpacing.medium,
                        vertical = NostosSpacing.small,
                    )
            if (readAlongState.active) {
                ReadAlongBar(
                    state = readAlongState,
                    actions = readAlongActions,
                    editions = audiobooks,
                    canSyncText = readAlongEnabled,
                    canMatchPlace = true,
                    canReadAloud = readAloudState.available || readAloudState.active,
                    modifier = barModifier,
                )
            } else {
                ReadAloudBar(
                    state = readAloudState,
                    actions = readAloudActions,
                    modifier = barModifier,
                    audiobooks = if (canListenAlong) audiobooks else emptyList(),
                    onSelectAudiobook = actions.listenAlong,
                )
            }
        }
    }
    val editor = state.editor
    if (state.showNotes) {
        PdfNotesSheet(
            highlights = state.highlights,
            actions = actions,
        )
    }
    if (state.showContents) {
        PdfContentsSheet(
            outline = state.outline,
            actions = actions,
        )
    }
    if (state.showGoToPage) {
        PdfGoToPageDialog(
            state = state,
            actions = actions,
        )
    }
    if (state.showViewSettings) {
        PdfViewSettingsSheet(
            state = state,
            actions = actions,
        )
    }
    state.passageDraft?.let { draft ->
        PassageDraftSheet(
            draft = draft,
            topics = state.topics,
            penColour = state.selectionPen,
            onTitleChange = actions.passageTitleChange,
            onNoteChange = actions.passageNoteChange,
            onToggleTopic = actions.passageToggleTopic,
            onSave = actions.passageSave,
            onDismiss = actions.passageDismiss,
        )
    }
    if (editor != null) {
        PdfEditorSheet(
            editor = editor,
            actions = actions,
        )
    }
    if (showListenSheet) {
        ListenWhileReadingSheet(
            bookTitle = state.title,
            readAloudOffered = readAloudState.available,
            onReadAloud = {
                showListenSheet = false
                readAloudActions.onReadAloud()
            },
            onDismiss = { showListenSheet = false },
            audiobooks = audiobooks,
            readAlongEnabled = readAlongEnabled,
            onAudiobook = { audioBookId ->
                showListenSheet = false
                actions.listenAlong(audioBookId)
            },
        )
    }
    if (showSwitchEdition) {
        SwitchEditionDialog(
            bookTitle = state.title,
            editions = state.editions,
            sourceBookId = state.bookId,
            onChoose = actions.chooseEdition,
            onOpenWhereLeft = actions.openEditionWhereLeft,
            onDismiss = { showSwitchEdition = false },
        )
    }
    ReaderReadAgainDialog(
        visible = state.lookup.readAgainConfirmPending,
        onConfirm = actions.lookupActions.onConfirmReadAgain,
        onDismiss = actions.lookupActions.onCancelReadAgain,
    )
}

@Composable
private fun PdfReaderTopBar(
    state: PdfReaderUiState,
    actions: PdfReaderActions,
    readAloudState: ReadAloudUiState = ReadAloudUiState(),
    readAloudActions: ReadAloudActions = ReadAloudActions(),
    readAlongState: ReadAlongUiState = ReadAlongUiState(),
    readAlongActions: ReadAlongActions = ReadAlongActions(),
    onOpenListen: () -> Unit = {},
    canListenAlong: Boolean = false,
    audiobooks: List<BookSummary> = emptyList(),
    onListenAlong: (String) -> Unit = {},
    hasOtherEditions: Boolean = false,
    onOpenSwitchEdition: () -> Unit = {},
) {
    val colors = NostosTheme.colors
    var menuExpanded by remember { mutableStateOf(false) }
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .background(colors.background)
                .statusBarsPadding(),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = NostosSizes.topBarHeight)
                    .padding(horizontal = NostosSpacing.screen),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BackButton(onClick = actions.back)
            val pageLabel =
                if (state.numPages > 0) {
                    stringResource(
                        R.string.pdf_page_of,
                        state.currentPage.coerceIn(1, state.numPages),
                        state.numPages,
                    )
                } else {
                    stringResource(R.string.pdf_page, state.currentPage.coerceAtLeast(1))
                }
            Column(
                modifier =
                    Modifier
                        .weight(1f)
                        .heightIn(min = NostosSizes.touchTarget)
                        .padding(start = NostosSpacing.xSmall, end = NostosSpacing.small)
                        .clickable(
                            role = Role.Button,
                            onClickLabel = stringResource(R.string.pdf_go_to_page_action),
                            onClick = actions.openGoToPage,
                        ),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = state.title,
                    modifier = Modifier.semantics { heading() },
                    style = NostosType.cardTitle,
                    color = colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = pageLabel,
                    modifier = Modifier.semantics { role = Role.Button },
                    style = NostosType.tabularDetail,
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                modifier = Modifier.offset(x = NostosSizes.topBarIconInset),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ReaderListenButton(
                    readAlongState = readAlongState,
                    readAlongActions = readAlongActions,
                    readAloudState = readAloudState,
                    readAloudActions = readAloudActions,
                    canListenAlong = canListenAlong,
                    audiobooks = audiobooks,
                    onListenAlong = onListenAlong,
                )
                Box {
                    NostosIconButton(
                        painter = painterResource(R.drawable.ic_more_vertical),
                        contentDescription = stringResource(R.string.pdf_more_actions),
                        onClick = { menuExpanded = true },
                        tint = if (readAloudState.active || readAlongState.active) colors.accent else colors.text,
                    )
                    NostosMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                    ) {
                        NostosMenuLabel(text = stringResource(R.string.pdf_more_page_section))
                        NostosMenuItem(
                            text = stringResource(R.string.pdf_go_to_page_action),
                            painter = painterResource(R.drawable.ic_arrow_right),
                            onClick = {
                                menuExpanded = false
                                actions.openGoToPage()
                            },
                        )
                        NostosMenuItem(
                            text = stringResource(R.string.pdf_page_note_action),
                            painter = painterResource(R.drawable.ic_clip),
                            onClick = {
                                menuExpanded = false
                                actions.openPageNoteEditor()
                            },
                        )
                        NostosMenuItem(
                            text =
                                stringResource(
                                    if (state.passageMark != null) {
                                        R.string.reader_passage_here_complete
                                    } else {
                                        R.string.reader_passage_here_mark
                                    },
                                ),
                            painter = painterResource(R.drawable.ic_passage),
                            onClick = {
                                menuExpanded = false
                                actions.markPassageHere()
                            },
                        )
                        if (readAloudState.available || readAloudState.active || readAlongState.active || canListenAlong) {
                            NostosMenuSeparator()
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
                            NostosMenuSeparator()
                            NostosMenuLabel(text = stringResource(R.string.reader_more_switch_section))
                            NostosMenuItem(
                                text = stringResource(R.string.switch_edition_title),
                                hint = stringResource(R.string.reader_more_switch_pdf_hint),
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
private fun PdfReaderBottomBar(
    state: PdfReaderUiState,
    actions: PdfReaderActions,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    val progressDesc = stringResource(R.string.reader_progress_description)
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .background(colors.surface)
                .navigationBarsPadding(),
    ) {
        LineDivider()
        Column(modifier = Modifier.padding(horizontal = NostosSpacing.screen)) {
            if (state.numPages > 0) {
                val progress =
                    (state.currentPage.coerceIn(1, state.numPages).toFloat() / state.numPages.toFloat())
                        .coerceIn(0f, 1f)
                NostosProgressBar(
                    progress = progress,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(top = NostosSpacing.small)
                            .semantics { contentDescription = progressDesc },
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = NostosSpacing.xSmall),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ReaderIconAction(
                    painter = painterResource(R.drawable.ic_list),
                    label = stringResource(R.string.reader_chrome_contents),
                    contentDescription = stringResource(R.string.pdf_contents_action),
                    onClick = actions.openContents,
                    modifier = Modifier.weight(1f),
                )
                ReaderIconAction(
                    painter = painterResource(R.drawable.ic_notebook),
                    label = stringResource(R.string.reader_chrome_notes),
                    contentDescription = stringResource(R.string.pdf_notes_action),
                    showBadge = state.highlights.isNotEmpty(),
                    onClick = actions.openNotes,
                    modifier = Modifier.weight(1f),
                )
                ReaderIconAction(
                    painter = painterResource(R.drawable.ic_sparkle_filled),
                    label = stringResource(R.string.reader_chrome_ask),
                    onClick = actions.askNostos,
                    accent = true,
                    modifier = Modifier.weight(1f),
                )
                ReaderIconAction(
                    painter = painterResource(R.drawable.ic_text_aa),
                    label = stringResource(R.string.pdf_chrome_view),
                    contentDescription = stringResource(R.string.pdf_view_settings_action),
                    onClick = actions.openViewSettings,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun PdfWebErrorOverlay(onRetry: () -> Unit) {
    val colors = NostosTheme.colors
    Box(
        modifier = Modifier.fillMaxSize().background(colors.background),
        contentAlignment = Alignment.Center,
    ) {
        HelpNotice(
            title = stringResource(R.string.pdf_web_error_title),
            body = stringResource(R.string.pdf_web_error_body),
            modifier =
                Modifier
                    .widthIn(max = NostosSizes.contentMaxWidth)
                    .padding(horizontal = NostosSpacing.screen),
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

@Composable
private fun PdfRemoteOfferBanner(
    offer: PdfRemoteOffer,
    actions: PdfReaderActions,
) {
    val colors = NostosTheme.colors
    Surface(
        modifier = Modifier.widthIn(max = NostosSizes.contentMaxWidth).fillMaxWidth(),
        shape = RoundedCornerShape(NostosSizes.surfaceCorner),
        color = colors.surface,
        border = BorderStroke(NostosSpacing.hairline, colors.border),
        shadowElevation = NostosSizes.coverElevation,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = NostosSpacing.medium, vertical = NostosSpacing.small),
        ) {
            Text(
                text = stringResource(R.string.pdf_remote_banner, offer.pageNumber),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.text,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
            ) {
                NostosTextAction(
                    text = stringResource(R.string.pdf_remote_jump, offer.pageNumber),
                    onClick = actions.jumpRemote,
                )
                NostosTextAction(
                    text = stringResource(R.string.pdf_remote_dismiss),
                    onClick = actions.dismissRemote,
                )
            }
        }
    }
}

@Composable
private fun PdfNoticeBanner(
    notice: PdfReaderNotice,
    onDismiss: () -> Unit,
) {
    val message =
        stringResource(
            when (notice) {
                PdfReaderNotice.CrossPageSelection -> R.string.pdf_cross_page_notice
                PdfReaderNotice.SaveFailed -> R.string.pdf_save_failed
            },
        )
    HelpNotice(
        title = message,
        modifier = Modifier.widthIn(max = NostosSizes.contentMaxWidth).fillMaxWidth(),
        danger = notice == PdfReaderNotice.SaveFailed,
    ) {
        NostosTextAction(
            text = stringResource(R.string.pdf_remote_dismiss),
            onClick = onDismiss,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PdfSelectionBar(
    state: PdfReaderUiState,
    selection: PdfSelection,
    actions: PdfReaderActions,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    val context = LocalContext.current
    val copyLabel = stringResource(R.string.pdf_copy)
    val copiedLabel = stringResource(R.string.pdf_copied)
    val selectionTitle = stringResource(R.string.pdf_selection_title)
    Surface(
        modifier =
            modifier
                .widthIn(max = NostosSizes.contentMaxWidth)
                .fillMaxWidth()
                .semantics { contentDescription = selectionTitle },
        shape = RoundedCornerShape(NostosSizes.surfaceCorner),
        color = colors.surface,
        border = BorderStroke(NostosSpacing.hairline, colors.border),
        shadowElevation = NostosSizes.coverElevation,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(NostosSpacing.medium),
            verticalArrangement = Arrangement.spacedBy(NostosSpacing.small),
        ) {
            if (state.repin != null) {
                val repin = state.repin
                if (repin.failed) {
                    Text(
                        text = stringResource(R.string.reader_repin_failed),
                        style = NostosType.detailMuted,
                        color = colors.error,
                    )
                }
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
                    verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    NostosTextAction(
                        text = stringResource(R.string.action_cancel),
                        onClick = actions.cancelSelection,
                        enabled = !state.saving && !repin.saving,
                    )
                    NostosButton(
                        text =
                            stringResource(
                                if (repin.saving) R.string.pdf_saving else R.string.reader_repin_here,
                            ),
                        onClick = actions.saveRepin,
                        enabled = !state.saving && !repin.saving,
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FlowRow(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
                    ) {
                        PdfPen.entries.forEach { pen ->
                            PdfPenSwatch(
                                pen = pen,
                                selected = state.selectionPen == pen.id,
                                enabled = !state.saving,
                                onClick = { actions.selectSelectionPen(pen.id) },
                            )
                        }
                    }
                    NostosIconButton(
                        painter = painterResource(R.drawable.ic_copy),
                        contentDescription = copyLabel,
                        onClick = {
                            copyToClipboard(context, copyLabel, selection.selectedText, copiedLabel)
                        },
                        enabled = !state.saving,
                        tint = colors.muted,
                    )
                    NostosIconButton(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = stringResource(R.string.action_cancel),
                        onClick = actions.cancelSelection,
                        enabled = !state.saving,
                        tint = colors.muted,
                    )
                }
                SelectionActions(
                    passageStarted = state.passageMark != null,
                    enabled = !state.saving,
                    onAddNote = actions.addNoteToSelection,
                    onSavePassage = actions.saveSelectionPassage,
                    onMarkPassage = actions.markPassage,
                    onAsk = actions.askNostos,
                )
            }
        }
    }
}

@Composable
private fun PdfPenSwatch(
    pen: PdfPen,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = NostosTheme.colors
    val label = stringResource(pen.label)
    val fill =
        when (pen) {
            PdfPen.Amber -> colors.pens.amber
            PdfPen.Sage -> colors.pens.sage
            PdfPen.Sky -> colors.pens.blue
            PdfPen.Rose -> colors.pens.rose
        }
    Box(
        modifier =
            Modifier
                .size(NostosSizes.touchTarget)
                .selectable(
                    selected = selected,
                    enabled = enabled,
                    role = Role.RadioButton,
                    onClick = onClick,
                ).semantics {
                    role = Role.RadioButton
                    this.selected = selected
                    contentDescription = label
                },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier =
                Modifier
                    .size(NostosSizes.pdfPenSize)
                    .background(fill, CircleShape)
                    .border(
                        width =
                            if (selected) {
                                NostosSizes.pdfPenSelectedBorder
                            } else {
                                NostosSpacing.hairline
                            },
                        color = if (selected) colors.text else colors.controlBorder,
                        shape = CircleShape,
                    ),
        )
    }
}

private fun copyToClipboard(
    context: Context,
    label: String,
    text: String,
    copiedMessage: String,
) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, copiedMessage, Toast.LENGTH_SHORT).show()
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun PdfEditorSheet(
    editor: PdfEditorState,
    actions: PdfReaderActions,
) {
    val colors = NostosTheme.colors
    val titleRes =
        when (editor.mode) {
            PdfEditorMode.NewHighlight -> {
                R.string.pdf_add_note_title
            }

            PdfEditorMode.PageNote -> {
                R.string.pdf_page_note_title
            }

            PdfEditorMode.EditHighlight -> {
                if (editor.showPens || editor.quote != null) {
                    R.string.pdf_edit_highlight_title
                } else {
                    R.string.pdf_edit_page_note_title
                }
            }
        }
    var fieldValue by remember(editor.mode, editor.annotationId, editor.pageNumber) {
        mutableStateOf(
            TextFieldValue(
                text = editor.text,
                selection = TextRange(editor.cursor.coerceIn(0, editor.text.length)),
            ),
        )
    }
    LaunchedEffect(editor.text, editor.cursor) {
        if (fieldValue.text != editor.text || fieldValue.selection.start != editor.cursor) {
            fieldValue =
                TextFieldValue(
                    text = editor.text,
                    selection = TextRange(editor.cursor.coerceIn(0, editor.text.length)),
                )
        }
    }
    NostosSheet(onDismissRequest = actions.dismissEditor) {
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
                title = stringResource(titleRes),
                onClose = actions.dismissEditor,
                closeEnabled = !editor.saving,
            )
            Text(
                text = stringResource(R.string.pdf_page, editor.pageNumber),
                style = NostosType.detailMuted,
                color = colors.lightText,
            )
            editor.quote?.let { quote ->
                QuoteBlock(
                    text = quote,
                    style = MaterialTheme.typography.titleLarge,
                    pen = highlightPen(editor.colour),
                )
            }
            if (editor.showPens) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
                    verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    PdfPen.entries.forEach { pen ->
                        PdfPenSwatch(
                            pen = pen,
                            selected = editor.colour == pen.id,
                            enabled = !editor.saving,
                            onClick = { actions.selectEditorColour(pen.id) },
                        )
                    }
                }
            }
            NostosMultilineField(
                value = fieldValue,
                onValueChange = { value ->
                    fieldValue = value
                    actions.editorTextChange(value.text, value.selection.start)
                },
                label = stringResource(R.string.pdf_note_label),
                modifier = Modifier.fillMaxWidth(),
                enabled = !editor.saving,
                placeholder = stringResource(R.string.pdf_note_hint),
            )
            if (editor.suggestions.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall)) {
                    Text(
                        text = stringResource(R.string.pdf_topic_suggestions),
                        style = NostosType.detailMuted,
                        color = colors.muted,
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
                        verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
                    ) {
                        editor.suggestions.forEach { name ->
                            NostosChip(
                                label = name,
                                selected = false,
                                onClick = { actions.editorInsertTopic(name) },
                            )
                        }
                    }
                }
            }
            if (editor.failed) {
                HelpNotice(
                    title = stringResource(R.string.pdf_save_failed),
                    danger = true,
                )
            }
            NostosButton(
                text =
                    stringResource(
                        if (editor.saving) R.string.pdf_saving else R.string.action_save,
                    ),
                onClick = actions.saveEditor,
                enabled =
                    !editor.saving &&
                        (editor.mode == PdfEditorMode.EditHighlight || editor.text.isNotBlank()),
            )
            if (editor.mode == PdfEditorMode.EditHighlight) {
                NostosTextAction(
                    text = stringResource(R.string.notes_delete_action),
                    onClick = actions.deleteEditorAnnotation,
                    enabled = !editor.saving,
                    modifier = Modifier.fillMaxWidth(),
                    danger = true,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PdfNotesSheet(
    highlights: List<PdfHighlight>,
    actions: PdfReaderActions,
) {
    val colors = NostosTheme.colors
    NostosSheet(onDismissRequest = actions.closeNotes) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = NostosSpacing.screen)
                    .padding(bottom = NostosSpacing.xScreen),
        ) {
            ReaderSheetHeader(
                title = stringResource(R.string.pdf_notes_title),
                onClose = actions.closeNotes,
            )
            if (highlights.isEmpty()) {
                Text(
                    text = stringResource(R.string.pdf_notes_empty),
                    modifier = Modifier.padding(top = NostosSpacing.medium),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.muted,
                )
            } else {
                LazyColumn(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = NostosSizes.pdfSheetListMaxHeight)
                            .padding(top = NostosSpacing.medium),
                ) {
                    items(items = highlights, key = { it.id }) { highlight ->
                        PdfNoteRow(highlight = highlight, actions = actions)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PdfNoteRow(
    highlight: PdfHighlight,
    actions: PdfReaderActions,
) {
    val colors = NostosTheme.colors
    val page = highlight.pageNumber
    val needsRepin = highlight.annotation.placedState == PlacedState.NotPlaced
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = NostosSpacing.medium)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Column(
                modifier =
                    Modifier
                        .weight(1f)
                        .then(
                            if (page != null) {
                                Modifier
                                    .heightIn(min = NostosSizes.touchTarget)
                                    .clickable(
                                        role = Role.Button,
                                        onClickLabel = stringResource(R.string.pdf_open_page, page),
                                        onClick = { actions.openNoteFromNotes(highlight.id) },
                                    ).semantics(mergeDescendants = true) { role = Role.Button }
                            } else {
                                Modifier
                            },
                        ),
            ) {
                val quote = highlight.selectedText?.takeIf { it.isNotBlank() }
                if (quote != null) {
                    QuoteBlock(
                        text = quote,
                        style = MaterialTheme.typography.titleLarge,
                        pen = highlightPen(highlight.colour),
                    )
                }
                if (highlight.content.isNotBlank()) {
                    TopicLinkedText(
                        text = highlight.content,
                        modifier =
                            Modifier.padding(
                                top =
                                    if (quote != null) {
                                        NostosSpacing.small
                                    } else {
                                        NostosSpacing.xSmall
                                    },
                            ),
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (quote != null) colors.muted else colors.text,
                    )
                }
                FlowRow(
                    modifier = Modifier.padding(top = NostosSpacing.small),
                    horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
                    verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text =
                            if (page != null) {
                                stringResource(R.string.pdf_page, page)
                            } else {
                                stringResource(R.string.pdf_notes_no_page)
                            },
                        style = NostosType.detailMuted,
                        color = colors.lightText,
                    )
                    if (page != null && highlight.rects.isEmpty()) {
                        Text(
                            text = stringResource(R.string.pdf_note_not_located),
                            style = NostosType.detailMuted,
                            color = colors.lightText,
                        )
                    }
                    if (needsRepin) {
                        Text(
                            text = stringResource(R.string.reader_not_placed_description),
                            style = NostosType.detailMuted,
                            color = colors.text,
                        )
                    }
                }
            }
            if (needsRepin) {
                NostosTextAction(
                    text = stringResource(R.string.reader_repin_action),
                    onClick = { actions.repinNote(highlight.id) },
                )
            }
            NostosTextAction(
                text = stringResource(R.string.notes_edit_action),
                onClick = { actions.editNoteFromNotes(highlight.id) },
            )
        }
        LineDivider(modifier = Modifier.padding(top = NostosSpacing.small))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PdfContentsSheet(
    outline: List<PdfOutlineEntry>,
    actions: PdfReaderActions,
) {
    val colors = NostosTheme.colors
    NostosSheet(onDismissRequest = actions.closeContents) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = NostosSpacing.screen)
                    .padding(bottom = NostosSpacing.xScreen),
        ) {
            ReaderSheetHeader(
                title = stringResource(R.string.pdf_contents_title),
                onClose = actions.closeContents,
            )
            if (outline.isEmpty()) {
                Text(
                    text = stringResource(R.string.pdf_contents_empty),
                    modifier = Modifier.padding(top = NostosSpacing.medium),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.muted,
                )
            } else {
                LazyColumn(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = NostosSizes.pdfSheetListMaxHeight)
                            .padding(top = NostosSpacing.medium),
                ) {
                    itemsIndexed(
                        items = outline,
                        key = { index, entry -> "$index:${entry.pageNumber}:${entry.title}" },
                    ) { _, entry ->
                        Box(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = NostosSizes.touchTarget)
                                    .clickable(
                                        role = Role.Button,
                                        onClickLabel = stringResource(R.string.pdf_open_page, entry.pageNumber),
                                        onClick = { actions.goToPage(entry.pageNumber) },
                                    ).semantics(mergeDescendants = true) { role = Role.Button }
                                    .padding(
                                        start = NostosSpacing.small * entry.depth.coerceIn(0, 6).toFloat(),
                                        top = NostosSpacing.small,
                                        bottom = NostosSpacing.small,
                                    ),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Text(
                                text = entry.title,
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.text,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PdfGoToPageDialog(
    state: PdfReaderUiState,
    actions: PdfReaderActions,
) {
    val colors = NostosTheme.colors
    val errorText =
        if (state.goToPageError) {
            if (state.numPages > 0) {
                stringResource(R.string.pdf_go_to_page_error, state.numPages)
            } else {
                stringResource(R.string.pdf_go_to_page_error_unknown)
            }
        } else {
            null
        }
    NostosSheet(onDismissRequest = actions.closeGoToPage) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = NostosSpacing.screen)
                    .padding(bottom = NostosSpacing.xScreen),
            verticalArrangement = Arrangement.spacedBy(NostosSpacing.medium),
        ) {
            Text(
                text = stringResource(R.string.pdf_go_to_page_title),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
                color = colors.text,
            )
            NostosTextField(
                value = state.goToPageInput,
                onValueChange = actions.updateGoToPageInput,
                label = stringResource(R.string.pdf_go_to_page_label),
                isError = state.goToPageError,
                supportingText = errorText,
                keyboardOptions =
                    KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Go,
                    ),
                keyboardActions = KeyboardActions(onGo = { actions.confirmGoToPage() }),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NostosButton(
                    text = stringResource(R.string.action_cancel),
                    onClick = actions.closeGoToPage,
                    style = NostosButtonStyle.Outline,
                    modifier = Modifier.weight(1f),
                )
                NostosButton(
                    text = stringResource(R.string.pdf_go_to_page_go),
                    onClick = actions.confirmGoToPage,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun PdfViewSettingsSheet(
    state: PdfReaderUiState,
    actions: PdfReaderActions,
) {
    val colors = NostosTheme.colors
    val scrollMode = if (state.singlePage) PdfScrollMode.Page else PdfScrollMode.Scroll
    val selectedPreset: PdfZoom? =
        when (state.zoom) {
            PdfZoom.FitWidth, PdfZoom.WholePage -> state.zoom
            is PdfZoom.Percent -> state.zoom.takeIf { it.value == 100 }
        }
    val zoomOptions: List<Pair<PdfZoom?, String>> =
        listOf(
            PdfZoom.FitWidth to stringResource(R.string.pdf_zoom_fit_width),
            PdfZoom.WholePage to stringResource(R.string.pdf_zoom_whole_page),
            PdfZoom.Percent(100) to stringResource(R.string.pdf_zoom_actual_size),
        )
    NostosSheet(onDismissRequest = actions.closeViewSettings) {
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
                title = stringResource(R.string.pdf_view_settings_title),
                onClose = actions.closeViewSettings,
            )
            PdfSettingsLabel(stringResource(R.string.reader_theme_title))
            NostosSegmented(
                options =
                    listOf(
                        false to stringResource(R.string.reader_theme_light),
                        true to stringResource(R.string.reader_theme_dark),
                    ),
                selected = state.darkReading,
                onSelect = { dark -> if (dark != state.darkReading) actions.toggleDarkReading() },
            )
            PdfSettingsLabel(stringResource(R.string.pdf_settings_reading_mode))
            NostosSegmented(
                options =
                    listOf(
                        PdfScrollMode.Scroll to stringResource(R.string.pdf_scroll_mode_scroll),
                        PdfScrollMode.Page to stringResource(R.string.pdf_scroll_mode_page),
                    ),
                selected = scrollMode,
                onSelect = actions.selectScrollMode,
            )
            PdfSettingsLabel(stringResource(R.string.pdf_settings_page_fit))
            NostosSegmented(
                options = zoomOptions,
                selected = selectedPreset,
                onSelect = { preset -> if (preset != null) actions.selectZoom(preset) },
            )
            Column {
                ReaderStepper(
                    title = stringResource(R.string.pdf_settings_zoom),
                    value = pdfZoomLabel(state.zoom),
                    decreaseDescription = stringResource(R.string.pdf_zoom_out),
                    increaseDescription = stringResource(R.string.pdf_zoom_in),
                    onDecrease = actions.zoomOut,
                    onIncrease = actions.zoomIn,
                )
                PdfRotationRow(rotation = state.rotation, actions = actions)
            }
            if (state.darkReading) {
                PdfSettingsLabel(stringResource(R.string.pdf_settings_page_colours))
                NostosSegmented(
                    options =
                        listOf(
                            true to stringResource(R.string.pdf_page_colour_inverted),
                            false to stringResource(R.string.pdf_page_colour_printed),
                        ),
                    selected = state.pageInverted,
                    onSelect = actions.setPageInverted,
                )
            }
        }
    }
}

@Composable
private fun PdfSettingsLabel(text: String) {
    Text(
        text = text,
        modifier = Modifier.semantics { heading() },
        style = NostosType.sectionLabel,
        color = NostosTheme.colors.text,
    )
}

/** Turn the pages left or right; the way back only shows once they are turned. */
@Composable
private fun PdfRotationRow(
    rotation: Int,
    actions: PdfReaderActions,
) {
    val colors = NostosTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = NostosSizes.touchTarget),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.pdf_settings_rotation),
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
            color = colors.text,
        )
        if (rotation != 0) {
            val resetDescription = stringResource(R.string.pdf_rotate_reset_description)
            NostosTextAction(
                text = stringResource(R.string.pdf_rotate_reset),
                onClick = actions.resetRotation,
                modifier = Modifier.semantics { contentDescription = resetDescription },
            )
        }
        NostosIconButton(
            painter = painterResource(R.drawable.ic_rewind_seconds),
            contentDescription = stringResource(R.string.pdf_rotate_left_description),
            onClick = actions.rotateLeft,
        )
        Text(
            text = stringResource(R.string.pdf_settings_rotation_degrees, rotation),
            modifier = Modifier.widthIn(min = NostosSizes.touchTarget).padding(horizontal = NostosSpacing.xSmall),
            style = MaterialTheme.typography.titleMedium,
            color = colors.text,
            textAlign = TextAlign.Center,
        )
        NostosIconButton(
            painter = painterResource(R.drawable.ic_forward_seconds),
            contentDescription = stringResource(R.string.pdf_rotate_right_description),
            onClick = actions.rotateRight,
        )
    }
}

@Composable
private fun pdfZoomLabel(zoom: PdfZoom): String =
    when (zoom) {
        PdfZoom.FitWidth -> stringResource(R.string.pdf_zoom_fit_width)
        PdfZoom.WholePage -> stringResource(R.string.pdf_zoom_whole_page)
        is PdfZoom.Percent -> stringResource(R.string.pdf_zoom_percent, zoom.value)
    }
