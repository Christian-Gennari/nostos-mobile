@file:OptIn(ExperimentalReadiumApi::class)

package page.nostos.app.ui.reader.epub

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalView
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import org.readium.r2.navigator.DecorableNavigator
import org.readium.r2.navigator.Decoration
import org.readium.r2.navigator.HyperlinkNavigator
import org.readium.r2.navigator.epub.EpubNavigatorFactory
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import org.readium.r2.navigator.epub.css.FontStyle
import org.readium.r2.navigator.epub.css.FontWeight
import org.readium.r2.navigator.epub.css.RsProperties
import org.readium.r2.navigator.input.InputListener
import org.readium.r2.navigator.input.TapEvent
import org.readium.r2.navigator.preferences.FontFamily
import org.readium.r2.shared.ExperimentalReadiumApi
import org.readium.r2.shared.publication.Link
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.publication.services.content.Content
import org.readium.r2.shared.util.AbsoluteUrl
import org.readium.r2.shared.util.Url
import org.readium.r2.shared.util.asset.AssetRetriever
import org.readium.r2.shared.util.getOrElse
import org.readium.r2.shared.util.http.DefaultHttpClient
import org.readium.r2.shared.util.mediatype.MediaType
import org.readium.r2.shared.util.toUrl
import org.readium.r2.streamer.PublicationOpener
import org.readium.r2.streamer.parser.DefaultPublicationParser
import page.nostos.app.MainActivity
import page.nostos.app.NostosApplication
import page.nostos.app.R
import page.nostos.app.data.ReaderPreferencesStore
import page.nostos.app.data.SharedPrefsLookupResumeOfferStore
import page.nostos.app.data.SharedPrefsPassageMarkStore
import page.nostos.app.data.wrapWithAppLanguage
import page.nostos.app.readalong.READ_ALONG_SKIP_SECONDS
import page.nostos.app.ui.assistant.AskNostosContext
import page.nostos.app.ui.assistant.AskNostosHost
import page.nostos.app.ui.assistant.AskNostosViewModel
import page.nostos.app.ui.reader.EditionSwitchLauncher
import page.nostos.app.ui.reader.EpubReaderActions
import page.nostos.app.ui.reader.EpubReaderOverlay
import page.nostos.app.ui.reader.PixelBounds
import page.nostos.app.ui.reader.ReadAlongActions
import page.nostos.app.ui.reader.ReadAloudActions
import page.nostos.app.ui.reader.ReaderLauncher
import page.nostos.app.ui.reader.ReaderLookupActions
import page.nostos.app.ui.reader.ReaderOpenIntent
import page.nostos.app.ui.reader.ReaderTheme
import page.nostos.app.ui.reader.nostosColors
import page.nostos.app.ui.reader.pageTurnForVolumeKey
import page.nostos.app.ui.reader.themeMode
import page.nostos.app.ui.reader.toEpubPreferences
import page.nostos.app.ui.theme.AmberPen
import page.nostos.app.ui.theme.BluePen
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.RosePen
import page.nostos.app.ui.theme.SagePen
import page.nostos.app.ui.theme.isDark
import page.nostos.app.ui.util.simpleHtmlToText
import page.nostos.shared.lookup.LookupIntent
import page.nostos.shared.readaloud.heardSentenceSpan
import page.nostos.shared.readaloud.languageTagFromCatalogue
import page.nostos.shared.repository.Annotation
import page.nostos.shared.repository.AnnotationDraft
import page.nostos.shared.repository.PlacedState
import page.nostos.shared.repository.ProgressState
import page.nostos.shared.repository.ReadingStatus
import page.nostos.shared.repository.ServerFeatures
import page.nostos.shared.repository.Topic
import java.io.File
import java.util.Locale
import android.graphics.Color as AndroidColor

/**
 * Production EPUB reader host. Readium's reflowable `EpubNavigatorFragment`
 * fills the screen underneath a Compose overlay with Nostos chrome.
 */
class EpubReaderActivity : FragmentActivity() {
    private var fragmentContainerId = 0
    private var composeView: ComposeView? = null
    private var publication: Publication? = null
    private var navigator: EpubNavigatorFragment? = null
    private var scriptText: String? = null
    private var opening = false
    private var locatorJob: Job? = null
    private var selectionJob: Job? = null
    private var choosingPassage by mutableStateOf(false)
    private var selectionHeld = false

    private val controllerMutex = Mutex()
    private var currentAnnotations: List<Annotation> = emptyList()
    private val resolvedLocators = mutableMapOf<String, Locator>()
    private val resolvedSignatures = mutableMapOf<String, String>()
    private var injectedHref: String? = null
    private var currentChapterIndex = -1
    private var currentSpineBase: String? = null
    private var pendingAnchor: PendingAnchorTarget? = null
    private var pendingProgression: Double? = null
    private var pendingProgressionChapter: Int = -1
    private var suppressSaves = false
    private var askContext by mutableStateOf<AskNostosContext?>(null)

    private var readAloud: EpubReadAloud? = null
    private var readAlongReader: EpubReadAlongSync? = null

    /**
     * Until then the pages shown are steps of opening a place. The chapter's
     * start shows first, so every step is saved and the last one stays.
     */
    private var landingUntilMillis = 0L
    private var readAloudMoves = 0
    private var programmaticMovesInFlight = 0
    private var initialNavigationSettled = false
    private var readAloudDecorationGeneration = 0L
    private var movesHeld = false
    private var awaitChapterHref: String? = null
    private var awaitChapter: CompletableDeferred<Unit>? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    private val assistantViewModel: AskNostosViewModel by lazy {
        val container = (application as NostosApplication).container
        ViewModelProvider(this, AskNostosViewModel.factory(container))[AskNostosViewModel::class.java]
    }

    private val viewModel: EpubReaderViewModel by lazy {
        val container = (application as NostosApplication).container
        val bookId = intent.getStringExtra(ReaderLauncher.EXTRA_BOOK_ID).orEmpty()
        val annotationId = intent.getStringExtra(ReaderLauncher.EXTRA_ANNOTATION_ID)
        val factory =
            viewModelFactory {
                initializer {
                    EpubReaderViewModel(
                        bookId = bookId,
                        initialAnnotationId = annotationId,
                        preferencesStore = container.readerPreferencesStore,
                        observeBookDetail = container.libraryRepository::observeBookDetail,
                        observeAnnotations = container.annotationRepository::observeForBook,
                        observeTopics = container.topicRepository::observeAll,
                        observeProgress = container.progressRepository::observe,
                        getProgress = { id -> container.progressRepository.get(id) },
                        saveProgress = { id, locator, percent ->
                            container.runInAppScope {
                                container.progressRepository.save(id, locator, percent)
                            }
                        },
                        initialOpenIntent =
                            if (ReaderLauncher.readOpenIntent(intent) == ReaderOpenIntent.LOOKUP) {
                                LookupIntent.Lookup
                            } else {
                                LookupIntent.Continue
                            },
                        initialLookupLocator = ReaderLauncher.readLookupLocator(intent),
                        initialLookupPercent = ReaderLauncher.readLookupPercent(intent),
                        heardSentence = { locator -> container.heardSentenceFor(bookId, locator) },
                        reopenProgress = { id, locator, percent ->
                            container.runInAppScope {
                                container.progressRepository.reopen(id, locator, percent)
                            }
                        },
                        restoreProgress = { id, locator, percent, readingStatus, finishedAtMillis, reopenPending ->
                            container.runInAppScope {
                                container.progressRepository.restoreProgress(
                                    bookId = id,
                                    locator = locator,
                                    percent = percent,
                                    readingStatus = readingStatus,
                                    finishedAtMillis = finishedAtMillis,
                                    reopenPending = reopenPending,
                                )
                            }
                        },
                        resumeOfferStore = SharedPrefsLookupResumeOfferStore(applicationContext),
                        acceptRemote = { id ->
                            container.runInAppScope { container.progressRepository.acceptRemote(id) }
                        },
                        dismissRemote = { id ->
                            container.runInAppScope { container.progressRepository.dismissRemote(id) }
                        },
                        saveAnnotation = { draft ->
                            container.runInAppScope { container.annotationRepository.save(draft) }
                        },
                        deleteAnnotationRow = { id ->
                            container.runInAppScope { container.annotationRepository.delete(id) }
                        },
                        setPlacedState = { id, state ->
                            container.runInAppScope {
                                container.annotationRepository.setPlacedState(id, state)
                            }
                        },
                        searchPublication = { query ->
                            val current = publication
                            if (current == null) {
                                emptyList()
                            } else {
                                ReaderPublicationSupport.search(current, query)
                            }
                        },
                        openBook = { id -> container.progressRepository.openBook(id) },
                        closeBook = { id -> container.progressRepository.closeBook(id) },
                        scheduleSync = { container.scheduleSync() },
                        passageMarkStore = SharedPrefsPassageMarkStore(applicationContext),
                        repinAnnotation = {
                            id,
                            sourceAnchorKind,
                            sourceAnchorValue,
                            cfiRange,
                            passageEnd,
                            selectedText,
                            contextBefore,
                            contextAfter,
                            passageTitle,
                            ->
                            container.runInAppScope {
                                container.annotationRepository.repin(
                                    id = id,
                                    sourceAnchorKind = sourceAnchorKind,
                                    sourceAnchorValue = sourceAnchorValue,
                                    cfiRange = cfiRange,
                                    passageEnd = passageEnd,
                                    selectedText = selectedText,
                                    contextBefore = contextBefore,
                                    contextAfter = contextAfter,
                                    passageTitle = passageTitle,
                                )
                            }
                        },
                    )
                }
            }
        ViewModelProvider(this, factory)[EpubReaderViewModel::class.java]
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase.wrapWithAppLanguage())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val initialTheme =
            (application as NostosApplication)
                .container
                .readerPreferencesStore
                .load()
                .theme
        val dark = initialTheme.isDark
        enableEdgeToEdge(
            statusBarStyle = systemBarStyle(dark),
            navigationBarStyle = systemBarStyle(dark),
        )
        super.onCreate(savedInstanceState)
        if (intent.getStringExtra(ReaderLauncher.EXTRA_BOOK_ID).isNullOrBlank()) {
            finish()
            return
        }
        fragmentContainerId = android.view.View.generateViewId()
        val root = FrameLayout(this)
        val fragmentContainer =
            FrameLayout(this).apply {
                id = fragmentContainerId
            }
        root.addView(
            fragmentContainer,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        val overlay = ComposeView(this)
        composeView = overlay
        root.addView(
            overlay,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        setContentView(root)
        val actions = buildActions()
        val readAloudSession = (application as NostosApplication).container.readAloudSession
        val readAloudActions =
            ReadAloudActions(
                onPause = readAloudSession::pause,
                onResume = readAloudSession::resume,
                onPrevious = readAloudSession::previous,
                onNext = readAloudSession::next,
                onRate = readAloudSession::setRate,
                onStop = readAloudSession::stop,
                onVoice = readAloudSession::setVoice,
                onDismissNotice = readAloudSession::dismissNotice,
                onReadAloud = readAloudSession::chooseReadAloud,
            )
        val readAlongSession = (application as NostosApplication).container.readAlongSession
        val readAlongActions =
            ReadAlongActions(
                onTogglePlay = readAlongSession::togglePlay,
                onSkipBack = { readAlongSession.skip(-READ_ALONG_SKIP_SECONDS) },
                onSkipForward = { readAlongSession.skip(READ_ALONG_SKIP_SECONDS) },
                onRate = readAlongSession::setRate,
                onPrepareSync = { readAlongSession.prepareSync() },
                onMatchPageToAudio = readAlongSession::matchPageToAudio,
                onMatchAudioToPage = readAlongSession::matchAudioToPage,
                onSelectEdition = { audioBookId ->
                    readAlongSession.start(audioBookId, currentLookupIntent().toLookupIntent())
                },
                onOpenInPlayer = { openReadAlongInPlayer() },
                onReturnToAudio = readAlongSession::returnToAudio,
                onPlayFromHere = {
                    viewModel.readFromHereLookup()
                    readAlongSession.playFromHere()
                },
                onStop = readAlongSession::stop,
                onDismissNotice = readAlongSession::dismissNotice,
                onRetryLoad = readAlongSession::retryLoad,
                onToggleFollowText = readAlongSession::setFollowTextEnabled,
                onJumpToAheadAudio = readAlongSession::jumpToAheadAudio,
                onReadAloud = readAloudSession::chooseReadAloud,
            )
        overlay.setContent {
            val state by viewModel.state.collectAsStateWithLifecycle()
            val readAloudState by readAloudSession.state.collectAsStateWithLifecycle()
            val readAlongState by readAlongSession.state.collectAsStateWithLifecycle()
            val container = (application as NostosApplication).container
            val readAlongEnabled by
                container.serverFeatures
                    .observeSupports(ServerFeatures.READ_ALONG)
                    .collectAsStateWithLifecycle(initialValue = false)
            val themeMode = state.preferences.theme.themeMode()
            val darkMode = state.preferences.theme.isDark
            val view = LocalView.current
            SideEffect {
                val activity = view.context as? FragmentActivity
                if (activity != null) {
                    activity.enableEdgeToEdge(
                        statusBarStyle = systemBarStyle(darkMode),
                        navigationBarStyle = systemBarStyle(darkMode),
                    )
                    WindowCompat.getInsetsController(activity.window, view).apply {
                        isAppearanceLightStatusBars = !darkMode
                        isAppearanceLightNavigationBars = !darkMode
                    }
                }
            }
            val sheetOverSelection = state.noteDraft != null || askContext != null || choosingPassage
            LaunchedEffect(sheetOverSelection) { holdSelection(sheetOverSelection) }
            NostosTheme(themeMode = themeMode) {
                Box(modifier = Modifier.fillMaxSize()) {
                    EpubReaderOverlay(
                        state = state,
                        actions = remember { actions },
                        readAloudState = readAloudState,
                        readAloudActions = readAloudActions,
                        readAlongState = readAlongState,
                        readAlongActions = readAlongActions,
                        readAlongEnabled = readAlongEnabled,
                    )
                    askContext?.let { context ->
                        AskNostosHost(
                            viewModel = assistantViewModel,
                            context = context,
                            onDismiss = { askContext = null },
                            onOpenEvidence = { evidence ->
                                val handle = evidence.handle
                                val noteId = handle.noteId
                                val currentBookId = viewModel.state.value.bookId
                                if (noteId != null && (handle.bookId == null || handle.bookId == currentBookId)) {
                                    viewModel.jumpToAnnotation(noteId)
                                }
                            },
                            onOpenSource = { source ->
                                if (source.bookId.isNotBlank() && source.bookId != viewModel.state.value.bookId) {
                                    ReaderLauncher.open(
                                        context = this@EpubReaderActivity,
                                        bookId = source.bookId,
                                        format = source.format,
                                        openIntent = ReaderOpenIntent.LOOKUP,
                                    )
                                }
                            },
                        )
                    }
                }
            }
        }
        observeViewModel()
    }

    private fun systemBarStyle(dark: Boolean): SystemBarStyle =
        if (dark) {
            SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        } else {
            SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
        }

    private fun buildActions(): EpubReaderActions =
        EpubReaderActions(
            onBack = { handleBack() },
            onOpenSheet = viewModel::openSheet,
            onCloseSheet = viewModel::closeSheet,
            onTocClick = viewModel::openTocEntry,
            onSearchQueryChange = viewModel::updateSearchQuery,
            onSearchSubmit = viewModel::submitSearch,
            onSearchResultClick = viewModel::openSearchResult,
            onRemoteJump = viewModel::jumpToRemoteOffer,
            onRemoteDismiss = viewModel::dismissRemoteOffer,
            onPenSelect = viewModel::selectPen,
            onSaveHighlight = { pen -> viewModel.saveHighlight(pen) },
            onSavePassage = { viewModel.savePassage() },
            onChoosingPassage = { choosingPassage = it },
            onAddNote = viewModel::beginNoteFromSelection,
            onAskNostos = { openAskNostos() },
            onCopySelection = { copySelection() },
            onDismissSelection = viewModel::dismissSelection,
            onNoteContentChange = viewModel::updateNoteDraft,
            onNoteTopicSuggestion = viewModel::applyNoteTopicSuggestion,
            onSaveNote = viewModel::saveNoteDraft,
            onCancelNote = viewModel::cancelNoteDraft,
            onAnnotationClick = viewModel::jumpToAnnotation,
            onEditorContentChange = viewModel::updateAnnotationEditorContent,
            onEditorRecolor = viewModel::recolorAnnotation,
            onEditorTopicSuggestion = viewModel::applyAnnotationEditorTopicSuggestion,
            onEditorSave = viewModel::saveAnnotationEditor,
            onEditorDelete = viewModel::deleteAnnotationEditor,
            onEditorDismiss = viewModel::dismissAnnotationEditor,
            onFootnoteDismiss = viewModel::dismissFootnote,
            onImageDismiss = viewModel::dismissImage,
            onThemeSelect = viewModel::setTheme,
            onPageModeSelect = viewModel::setPageMode,
            onTypefaceSelect = viewModel::setTypeface,
            onFontSizeStep = viewModel::stepFontSize,
            onLineHeightStep = viewModel::stepLineHeight,
            onMarginsStep = viewModel::stepMargins,
            onVolumeKeysChange = viewModel::setVolumeKeysTurnPages,
            onSwitchToAudio = { audioBookId -> switchToAudio(audioBookId) },
            onMarkPassage = viewModel::markPassageFromSelection,
            onPassageGoToMark = viewModel::goToPassageMark,
            onPassageCancel = viewModel::cancelPassageMark,
            onPassageTitleChange = viewModel::updatePassageTitle,
            onPassageNoteChange = viewModel::updatePassageNote,
            onPassageToggleTopic = viewModel::togglePassageTopic,
            onPassageSave = viewModel::savePassageDraft,
            onPassageDismiss = viewModel::dismissPassageDraft,
            onRepinNote = viewModel::beginRepin,
            onRepinCancel = viewModel::cancelRepin,
            onSaveRepin = viewModel::saveRepinFromSelection,
            onChooseEdition = { targetId ->
                EditionSwitchLauncher.switchFromReader(
                    activity = this,
                    container = (application as NostosApplication).container,
                    sourceBookId = viewModel.state.value.bookId,
                    targetId = targetId,
                    openIntent = currentLookupIntent(),
                )
            },
            onOpenEditionWhereLeft = { targetId ->
                lifecycleScope.launch {
                    EditionSwitchLauncher.openWhereLeftFromReader(
                        activity = this@EpubReaderActivity,
                        container = (application as NostosApplication).container,
                        targetId = targetId,
                        openIntent = currentLookupIntent(),
                    )
                }
            },
            onListenAlong = { audioBookId ->
                (application as NostosApplication).container.readAlongSession.start(audioBookId, currentLookupIntent().toLookupIntent())
            },
            lookupActions =
                ReaderLookupActions(
                    onGoBack = viewModel::goBackLookup,
                    onReadFromHere = viewModel::readFromHereLookup,
                    onUndo = viewModel::undoLookupMove,
                    onDismissUndo = viewModel::dismissLookupMoveUndo,
                    onRequestReadAgain = viewModel::requestReadAgainLookup,
                    onCancelReadAgain = viewModel::cancelReadAgainLookup,
                    onConfirmReadAgain = viewModel::confirmReadAgainLookup,
                    onContinueResumeOffer = viewModel::continueResumeOffer,
                    onDismissResumeOffer = viewModel::dismissResumeOffer,
                ),
        )

    private fun currentLookupIntent(): ReaderOpenIntent =
        if (viewModel.state.value.lookup.isActive) {
            ReaderOpenIntent.LOOKUP
        } else {
            ReaderOpenIntent.CONTINUE
        }

    private fun ReaderOpenIntent.toLookupIntent(): LookupIntent =
        if (this == ReaderOpenIntent.LOOKUP) LookupIntent.Lookup else LookupIntent.Continue

    private fun openReadAlongInPlayer() {
        val container = (application as NostosApplication).container
        val audioBookId = container.readAlongSession.handoffToPlayer() ?: return
        container.requestPlayer(audioBookId, currentLookupIntent())
        startActivity(
            Intent(this@EpubReaderActivity, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        )
        finish()
    }

    private suspend fun switchToAudio(audioEditionId: String) {
        val container = (application as NostosApplication).container
        val sourceBookId = intent.getStringExtra(ReaderLauncher.EXTRA_BOOK_ID).orEmpty()
        val openIntent = currentLookupIntent()
        val lookup = openIntent == ReaderOpenIntent.LOOKUP
        val handoff = container.continueInEdition(sourceBookId, audioEditionId, lookupMode = lookup)
        container.requestPlayer(
            audioEditionId,
            openIntent,
            startSeconds = handoff?.positionSeconds,
        )
        startActivity(
            Intent(this@EpubReaderActivity, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        )
        finish()
    }

    private fun handleBack() {
        if (askContext != null) {
            askContext = null
            return
        }
        val state = viewModel.state.value
        when {
            state.imageInspect != null -> viewModel.dismissImage()
            state.footnoteText != null -> viewModel.dismissFootnote()
            state.annotationEditor != null -> viewModel.dismissAnnotationEditor()
            state.noteDraft != null -> viewModel.cancelNoteDraft()
            state.passageDraft != null -> viewModel.dismissPassageDraft()
            state.selection != null -> viewModel.dismissSelection()
            state.repin != null -> viewModel.cancelRepin()
            state.sheet != ReaderSheet.None -> viewModel.closeSheet()
            else -> finish()
        }
    }

    private fun openAskNostos() {
        val state = viewModel.state.value
        val selection = state.selection
        askContext =
            AskNostosContext(
                surface = "reader",
                route = "/reader/${state.bookId}",
                bookId = state.bookId,
                bookTitle = state.bookTitle.trim().takeIf { it.isNotEmpty() },
                bookFormat = "ebook",
                readerType = "epub",
                epubCfi = selection?.cfi,
                selectedText = selection?.text,
            )
    }

    private fun copySelection() {
        val text =
            viewModel.state.value.selection
                ?.text
                ?.takeIf { it.isNotBlank() } ?: return
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(getString(R.string.notes_copy), text))
        Toast.makeText(this, R.string.pdf_copied, Toast.LENGTH_SHORT).show()
        viewModel.dismissSelection()
    }

    private fun observeViewModel() {
        lifecycleScope.launch {
            viewModel.state
                .map { it.preferences }
                .distinctUntilChanged()
                .collect { preferences ->
                    navigator?.submitPreferences(preferences.toEpubPreferences())
                }
        }
        lifecycleScope.launch {
            viewModel.state
                .map { it.navigation }
                .distinctUntilChanged()
                .collect { request ->
                    if (request != null) {
                        navigateTo(request)
                        viewModel.navigationHandled(request.id)
                    }
                }
        }
        lifecycleScope.launch {
            var previous: ReaderSelection? = null
            viewModel.state
                .map { it.selection }
                .distinctUntilChanged()
                .collect { current ->
                    if (previous != null && current == null) {
                        selectionJob?.cancel()
                        navigator?.clearSelection()
                    }
                    previous = current
                }
        }
        lifecycleScope.launch {
            viewModel.state
                .map { it.annotations }
                .distinctUntilChanged()
                .collect { annotations ->
                    currentAnnotations = annotations
                    val nav = navigator ?: return@collect
                    lifecycleScope.launch {
                        controllerMutex.withLock {
                            reconcileDecorationsLocked(nav)
                        }
                    }
                }
        }
        lifecycleScope.launch {
            val ready =
                viewModel.state
                    .filter { state ->
                        !state.error &&
                            !state.loading &&
                            state.localPath != null &&
                            state.startPosition is EpubStartPosition.Ready
                    }.first()
            openReader(ready)
        }
    }

    private suspend fun openReader(state: EpubReaderUiState) {
        if (opening || publication != null) return
        opening = true
        try {
            val path = state.localPath ?: return
            val file = File(path)
            val pub = withContext(Dispatchers.IO) { openPublication(file) }
            publication = pub
            scriptText =
                withContext(Dispatchers.IO) {
                    assets.open("nostos-cfi.js").bufferedReader().use { it.readText() }
                }
            val start = state.startPosition as EpubStartPosition.Ready
            val resolved = ReaderStartResolver.resolve(pub, start)
            pendingAnchor = resolved.pendingAnchor
            pendingProgression = resolved.pendingProgression
            pendingProgressionChapter =
                if (pendingProgression != null) {
                    ReaderPublicationSupport.readingOrderIndexForHref(
                        pub,
                        resolved.initialLocator?.href?.toString(),
                    )
                } else {
                    -1
                }
            suppressSaves = resolved.pendingAnchor != null || pendingProgression != null
            currentAnnotations = viewModel.state.value.annotations
            viewModel.setTableOfContents(ReaderPublicationSupport.flattenToc(pub.tableOfContents, pub))
            val factory = EpubNavigatorFactory(publication = pub)
            supportFragmentManager.fragmentFactory =
                factory.createFragmentFactory(
                    initialLocator = resolved.initialLocator,
                    initialPreferences = state.preferences.toEpubPreferences(),
                    listener = navigatorListener,
                    paginationListener =
                        object : EpubNavigatorFragment.PaginationListener {
                            override fun onPageLoaded() = Unit
                        },
                    configuration = navigatorConfiguration(),
                )
            supportFragmentManager
                .beginTransaction()
                .add(fragmentContainerId, EpubNavigatorFragment::class.java, null, NAVIGATOR_TAG)
                .commitNow()
            val nav = supportFragmentManager.findFragmentByTag(NAVIGATOR_TAG) as EpubNavigatorFragment
            navigator = nav
            nav.addInputListener(readerInputListener)
            nav.addDecorationListener(HIGHLIGHT_GROUP, highlightDecorationListener)
            nav.submitPreferences(
                viewModel.state.value.preferences
                    .toEpubPreferences(),
            )
            locatorJob =
                lifecycleScope.launch {
                    nav.currentLocator.collect { locator ->
                        try {
                            handleLocator(nav, locator)
                        } catch (cancellation: CancellationException) {
                            throw cancellation
                        } catch (_: Throwable) {
                            // A single failed chapter load must not stop the reader.
                        }
                    }
                }
            val readAloudHost = createReadAloudHost(pub)
            val cursor = EpubReadAloud(readAloudHost)
            readAloud = cursor
            val container = (application as NostosApplication).container
            container.readAloudSession.attach(
                source = cursor,
                title =
                    viewModel.state.value.bookTitle
                        .takeIf { it.isNotBlank() },
            )
            val syncReader =
                EpubReadAlongSync(
                    host = createReadAlongHost(readAloudHost),
                    textBookId = viewModel.state.value.bookId,
                )
            readAlongReader = syncReader
            container.readAlongSession.attach(syncReader)
            val pendingAudio = container.consumePendingReadAlongAudio()
            if (pendingAudio != null) {
                container.readAlongSession.attachToPlaying(pendingAudio, currentLookupIntent().toLookupIntent())
            } else {
                viewModel.state.value.editions
                    .firstOrNull { it.type == page.nostos.shared.repository.BookType.Audiobook }
                    ?.id
                    ?.let { audioId ->
                        container.readAlongSession.prefetchSyncMap(viewModel.state.value.bookId, audioId)
                    }
            }
            lifecycleScope.launch {
                container.readAlongSession.state
                    .map { it.detached && it.hasSyncCues }
                    .distinctUntilChanged()
                    .collect { detached ->
                        if (detached) {
                            viewModel.onReadAlongDetached()
                        } else {
                            viewModel.onReadAlongReturnedToAudio()
                        }
                    }
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Throwable) {
            viewModel.onOpenFailed()
        } finally {
            opening = false
        }
    }

    private suspend fun openPublication(file: File): Publication {
        val httpClient = DefaultHttpClient()
        val assetRetriever = AssetRetriever(applicationContext.contentResolver, httpClient)
        val opener =
            PublicationOpener(
                DefaultPublicationParser(
                    applicationContext,
                    httpClient,
                    assetRetriever,
                    null,
                ),
            )
        val asset =
            assetRetriever.retrieve(file.toUrl(isDirectory = false)).getOrElse {
                error("Could not retrieve book file")
            }
        return opener.open(asset, allowUserInteraction = false).getOrElse {
            error("Could not open book file")
        }
    }

    private fun navigatorConfiguration(): EpubNavigatorFragment.Configuration =
        EpubNavigatorFragment
            .Configuration(
                servedAssets =
                    listOf(
                        "libron_regular.ttf",
                        "libron_italic.ttf",
                        "libron_bold.ttf",
                        "libron_bold_italic.ttf",
                        "newsreader_regular.ttf",
                        "newsreader_medium.ttf",
                        "newsreader_semibold.ttf",
                        "hanken_grotesk_regular.ttf",
                        "hanken_grotesk_medium.ttf",
                        "hanken_grotesk_semibold.ttf",
                    ),
                // An override, because Readium's own colour type has no transparency.
                readiumCssRsProperties =
                    RsProperties(overrides = mapOf("--RS__selectionBackgroundColor" to ReaderTheme.SELECTION_COLOUR)),
                disablePageTurnsWhileScrolling = false,
                selectionActionModeCallback =
                    NostosSelectionActionModeCallback(
                        onSelectionModeStarted = { trackSelection() },
                    ),
                shouldApplyInsetsPadding = true,
            ).apply {
                addFontFamilyDeclaration(FontFamily("Libron")) {
                    addFontFace {
                        addSource("libron_regular.ttf")
                        setFontStyle(FontStyle.NORMAL)
                        setFontWeight(FontWeight.NORMAL)
                    }
                    addFontFace {
                        addSource("libron_italic.ttf")
                        setFontStyle(FontStyle.ITALIC)
                        setFontWeight(FontWeight.NORMAL)
                    }
                    addFontFace {
                        addSource("libron_bold.ttf")
                        setFontStyle(FontStyle.NORMAL)
                        setFontWeight(FontWeight.BOLD)
                    }
                    addFontFace {
                        addSource("libron_bold_italic.ttf")
                        setFontStyle(FontStyle.ITALIC)
                        setFontWeight(FontWeight.BOLD)
                    }
                }
                addFontFamilyDeclaration(FontFamily("Newsreader")) {
                    addFontFace {
                        addSource("newsreader_regular.ttf")
                        setFontStyle(FontStyle.NORMAL)
                        setFontWeight(FontWeight.NORMAL)
                    }
                    addFontFace {
                        addSource("newsreader_medium.ttf")
                        setFontStyle(FontStyle.NORMAL)
                        setFontWeight(FontWeight.MEDIUM)
                    }
                    addFontFace {
                        addSource("newsreader_semibold.ttf")
                        setFontStyle(FontStyle.NORMAL)
                        setFontWeight(FontWeight.SEMI_BOLD)
                    }
                }
                addFontFamilyDeclaration(FontFamily("Hanken Grotesk")) {
                    addFontFace {
                        addSource("hanken_grotesk_regular.ttf")
                        setFontStyle(FontStyle.NORMAL)
                        setFontWeight(FontWeight.NORMAL)
                    }
                    addFontFace {
                        addSource("hanken_grotesk_medium.ttf")
                        setFontStyle(FontStyle.NORMAL)
                        setFontWeight(FontWeight.MEDIUM)
                    }
                    addFontFace {
                        addSource("hanken_grotesk_semibold.ttf")
                        setFontStyle(FontStyle.NORMAL)
                        setFontWeight(FontWeight.SEMI_BOLD)
                    }
                }
            }

    private val navigatorListener =
        object : EpubNavigatorFragment.Listener {
            override fun onExternalLinkActivated(url: AbsoluteUrl) {
                val intent = Intent(Intent.ACTION_VIEW, url.toString().toUri())
                runCatching { startActivity(intent) }
            }

            override fun shouldFollowInternalLink(
                link: Link,
                context: HyperlinkNavigator.LinkContext?,
            ): Boolean {
                if (context is HyperlinkNavigator.FootnoteContext) {
                    val note = simpleHtmlToText(context.noteContent).ifBlank { context.noteContent }
                    viewModel.showFootnote(note)
                    return false
                }
                viewModel.onInternalLinkFollowed()
                return true
            }
        }

    private val readerInputListener =
        object : InputListener {
            override fun onTap(event: TapEvent): Boolean {
                val element = event.targetElement?.content
                if (element is Content.ImageElement) {
                    inspectImage(element)
                    return true
                }
                viewModel.toggleChrome()
                return true
            }
        }

    private val highlightDecorationListener =
        object : DecorableNavigator.Listener {
            override fun onDecorationActivated(event: DecorableNavigator.OnActivatedEvent): Boolean {
                if (event.group != HIGHLIGHT_GROUP) return false
                viewModel.openAnnotationEditor(event.decoration.id)
                return true
            }
        }

    private fun inspectImage(element: Content.ImageElement) {
        val link = element.embeddedLink
        viewModel.showImage(
            ReaderImageInspect(
                title = link.title,
                caption = element.caption?.takeIf { it.isNotBlank() } ?: element.text,
            ),
        )
        lifecycleScope.launch {
            val bytes =
                try {
                    val pub = publication ?: return@launch
                    pub.get(link)?.read()?.getOrNull()
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    null
                }
            viewModel.updateImageBytes(bytes)
        }
    }

    /**
     * Follows the page's own selection until it is gone. Android restarts its
     * text menu each time a selection handle is dropped, so the menu's end says
     * nothing about the words; only the page knows.
     */
    private fun trackSelection() {
        if (selectionJob?.isActive == true) return
        selectionJob =
            lifecycleScope.launch {
                var captured: String? = null
                var last: String? = null
                var misses = 0
                while (misses < SELECTION_MISSES_TO_END) {
                    val state = viewModel.state.value
                    if (!selectionHeld && !state.savingSelection) {
                        val probe = navigator?.evaluateJavascript(EpubCfiBridge.SELECTION_PROBE_SCRIPT)
                        val key = parseJsonObject(probe)?.optString("key").orEmpty()
                        val changed = key != captured
                        misses = if (key.isEmpty()) misses + 1 else 0
                        if (captured != null && changed) viewModel.onSelectionMoving()
                        val settled = captured == null || key == last
                        val hidden = viewModel.state.value.selectionMoving
                        if (key.isNotEmpty() && settled && (changed || hidden) && captureSelection()) {
                            captured = key
                        }
                        last = key
                    }
                    delay(SELECTION_POLL_MILLIS)
                }
                viewModel.onSelectionLost()
            }
    }

    /** Lifts the selection off the page while a sheet is over it, and puts it back after. */
    private suspend fun holdSelection(hold: Boolean) {
        if (hold == selectionHeld) return
        if (hold) {
            selectionHeld = true
            navigator?.evaluateJavascript(EpubCfiBridge.HOLD_SELECTION_SCRIPT)
        } else {
            if (viewModel.state.value.selection != null) {
                navigator?.evaluateJavascript(EpubCfiBridge.RELEASE_SELECTION_SCRIPT)
            }
            selectionHeld = false
        }
    }

    /** Reads the selected words, their anchor and their place on screen. */
    private suspend fun captureSelection(): Boolean {
        val nav = navigator ?: return false
        val pub = publication ?: return false
        val selection =
            try {
                nav.currentSelection()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                null
            } ?: return false
        val href = selection.locator.href.toString()
        val index = ReaderPublicationSupport.readingOrderIndexForHref(pub, href)
        if (index < 0) return false
        val spineBase = EpubCfiBridge.spineBase(index)
        restoreScript(nav)
        val json =
            parseJsonObject(
                nav.evaluateJavascript(EpubCfiBridge.selectionCaptureScript(spineBase)),
            ) ?: return false
        if (!json.optBoolean("found")) return false
        val cfi = json.optString("cfi")
        val text =
            json.optString("text").ifBlank {
                selection.locator.text.highlight
                    .orEmpty()
            }
        if (cfi.isBlank() || text.isBlank()) return false
        val rect =
            selection.rect?.let { bounds ->
                EpubCfiBridge.visibleSelectionBounds(
                    whole = PixelBounds(bounds.left, bounds.top, bounds.right, bounds.bottom),
                    seen = json.optJSONArray("seen")?.let { sides -> List(sides.length()) { sides.optDouble(it, 0.0) } }.orEmpty(),
                    density = resources.displayMetrics.density,
                )
            }
        val chapterTitle = chapterTitleFor(href)
        viewModel.onSelectionCaptured(
            ReaderSelection(
                cfi = cfi,
                text = text,
                before = json.optString("before"),
                after = json.optString("after"),
                rect = rect,
                chapterHref = href,
                chapterTitle = chapterTitle,
                passageTitle = selection.locator.title?.takeIf { it.isNotBlank() } ?: chapterTitle,
            ),
        )
        return true
    }

    private suspend fun handleLocator(
        nav: EpubNavigatorFragment,
        locator: Locator,
    ) {
        // Capture programmatic intent BEFORE waiting on controllerMutex or running JS,
        // so slow chapter loads or decoration reconciliation never re-detach read-along.
        val programmaticAtArrival =
            readAloudMoves > 0 || programmaticMovesInFlight > 0 || !initialNavigationSettled
        controllerMutex.withLock {
            val pub = publication ?: return
            val href = locator.href.toString()
            val normalized = EpubCfiBridge.normalizeHref(href)
            val chapterChanged =
                injectedHref == null || EpubCfiBridge.normalizeHref(injectedHref) != normalized
            if (chapterChanged) {
                injectScriptIntoChapter(nav)
                val index = ReaderPublicationSupport.readingOrderIndexForHref(pub, href)
                injectedHref = href
                currentChapterIndex = index
                currentSpineBase = if (index >= 0) EpubCfiBridge.spineBase(index) else null
            } else {
                restoreScript(nav)
            }
            val waiter = awaitChapter
            if (waiter != null && awaitChapterHref == normalized) {
                awaitChapter = null
                awaitChapterHref = null
                waiter.complete(Unit)
            }
            val progression = pendingProgression
            if (progression != null && currentChapterIndex == pendingProgressionChapter) {
                pendingProgression = null
                landingUntilMillis = SystemClock.uptimeMillis() + LANDING_MILLIS
                markReadAloudMove(READ_ALOUD_MOVE_SETTLE_MILLIS)
                nav.evaluateJavascript(
                    "(function(){ if (window.readium && window.readium.scrollToPosition) { window.readium.scrollToPosition($progression); } })()",
                )
                delay(PROGRESSION_SETTLE_MILLIS)
                suppressSaves = false
            }
            var anchorOutcome: Boolean? = null
            val target = pendingAnchor
            val spineBase = currentSpineBase
            if (target != null && spineBase != null && currentChapterIndex >= 0) {
                val targetIndex = EpubCfiBridge.parseSpineIndex(target.cfi) ?: currentChapterIndex
                if (targetIndex == currentChapterIndex) {
                    pendingAnchor = null
                    val resolved = processAnchorLocked(nav, target, spineBase)
                    landingUntilMillis = SystemClock.uptimeMillis() + LANDING_MILLIS
                    suppressSaves = false
                    anchorOutcome = resolved
                }
            }
            val programmaticMove =
                programmaticAtArrival || readAloudMoves > 0 || programmaticMovesInFlight > 0
            if (chapterChanged || !programmaticMove) {
                reconcileDecorationsLocked(nav)
            }
            if (suppressSaves) return
            if (anchorOutcome == true) return
            val wasInitial = !initialNavigationSettled
            if (wasInitial && pendingAnchor == null && pendingProgression == null) {
                initialNavigationSettled = true
            }
            val script =
                if (!programmaticMove || chapterChanged || wasInitial || SystemClock.uptimeMillis() < landingUntilMillis) {
                    currentSpineBase?.let { EpubCfiBridge.pointCfiScript(it) }
                } else {
                    null
                }
            val json =
                if (script != null) {
                    parseJsonObject(nav.evaluateJavascript(script))
                } else {
                    null
                }
            val cfi =
                if (json?.optBoolean("found") == true) {
                    json.optString("cfi").takeIf { it.isNotBlank() }
                } else {
                    null
                }
            val percent = progressPercent(pub, locator)
            viewModel.onLocationChanged(cfi, percent, href, fromReadAloud = programmaticMove)
            if (!programmaticMove && !wasInitial) {
                readAloud?.notifyUserMoved()
                (application as NostosApplication).container.readAlongSession.onReaderMoved()
            }
        }
    }

    private suspend fun injectScriptIntoChapter(nav: EpubNavigatorFragment) {
        val script = scriptText ?: return
        nav.evaluateJavascript(script)
        var ready = parseJsonObject(nav.evaluateJavascript(EpubCfiBridge.READY_SCRIPT))?.optBoolean("hasScript") == true
        if (!ready) {
            delay(SCRIPT_RETRY_MILLIS)
            nav.evaluateJavascript(script)
            ready = parseJsonObject(nav.evaluateJavascript(EpubCfiBridge.READY_SCRIPT))?.optBoolean("hasScript") == true
        }
        if (!ready) return
    }

    /** Readium loads the page again when its flow changes, and the script goes with the old page. */
    private suspend fun restoreScript(nav: EpubNavigatorFragment) {
        val ready = parseJsonObject(nav.evaluateJavascript(EpubCfiBridge.READY_SCRIPT))?.optBoolean("hasScript")
        if (ready == false) injectScriptIntoChapter(nav)
    }

    private suspend fun processAnchorLocked(
        nav: EpubNavigatorFragment,
        target: PendingAnchorTarget,
        spineBase: String,
    ): Boolean {
        if (target.heard != null && goToHeardSentence(nav, target.heard)) return true
        val script =
            EpubCfiBridge.locateAnchorScript(
                spineBase = spineBase,
                cfi = target.cfi,
                text = target.quoteText,
                before = target.quoteBefore,
                after = target.quoteAfter,
            )
        val json = parseJsonObject(nav.evaluateJavascript(script)) ?: return false
        if (!json.optBoolean("found")) return false
        val link = publication?.readingOrder?.getOrNull(currentChapterIndex) ?: return false
        markReadAloudMove(READ_ALOUD_MOVE_SETTLE_MILLIS)
        nav.go(quoteLocator(link, json) ?: return false, animated = false)
        return true
    }

    /** Opens the page with the sentence the audiobook had reached. */
    private suspend fun goToHeardSentence(
        nav: EpubNavigatorFragment,
        heard: HeardSentence,
    ): Boolean {
        val link = publication?.readingOrder?.getOrNull(currentChapterIndex) ?: return false
        val prose = parseJsonObject(nav.evaluateJavascript(READ_ALOUD_PROSE_SCRIPT))?.optString("text").orEmpty()
        val span = heardSentenceSpan(prose, heard.offset) ?: return false
        val payload =
            parseJsonObject(nav.evaluateJavascript(readAloudSpanPayloadScript(span.start, span.length))) ?: return false
        if (!payload.optBoolean("found")) return false
        val locator = quoteLocator(link, payload) ?: return false
        markReadAloudMove(READ_ALOUD_MOVE_SETTLE_MILLIS)
        nav.go(locator, animated = false)
        return true
    }

    /**
     * A locator for words a script found in the chapter of [link]. The words
     * keep the chapter's own line breaks: Readium's selection locator folds
     * those into spaces, and then finds the words a little off.
     */
    private fun quoteLocator(
        link: Link,
        found: JSONObject,
        title: String? = null,
    ): Locator? {
        val text = found.optString("text").takeIf { it.isNotBlank() } ?: return null
        return Locator(
            href = link.url(),
            mediaType = link.mediaType ?: MediaType.XHTML,
            title = title,
            locations = Locator.Locations(),
            text =
                Locator.Text(
                    before = found.optString("before").takeIf { it.isNotEmpty() },
                    highlight = text,
                    after = found.optString("after").takeIf { it.isNotEmpty() },
                ),
        )
    }

    private suspend fun reconcileDecorationsLocked(nav: EpubNavigatorFragment) {
        val pub = publication ?: return
        val annotations = currentAnnotations
        val annotationsById = annotations.associateBy { it.id }
        val placed = mutableSetOf<String>()
        val unplaced = mutableSetOf<String>()
        val chapterCount = pub.readingOrder.size
        for (annotation in annotations) {
            val cfi = annotation.cfiRange?.takeIf { it.isNotBlank() }
            val spineIndex = EpubCfiBridge.parseSpineIndex(cfi)
            if (cfi == null || spineIndex == null || spineIndex !in 0 until chapterCount) {
                unplaced += annotation.id
            }
        }
        val index = currentChapterIndex
        val spineBase = currentSpineBase
        if (index in 0 until chapterCount && spineBase != null && injectedHref != null) {
            val link = pub.readingOrder[index]
            val chapterTitle = chapterTitleFor(injectedHref)
            for (annotation in annotations) {
                if (annotation.id in unplaced) continue
                if (EpubCfiBridge.parseSpineIndex(annotation.cfiRange) != index) continue
                val signature =
                    (annotation.cfiRange.orEmpty() + "|" + annotation.selectedText.orEmpty())
                val cached = resolvedLocators[annotation.id]
                if (cached == null || resolvedSignatures[annotation.id] != signature) {
                    val script =
                        EpubCfiBridge.resolveAnchorScript(
                            spineBase = spineBase,
                            cfi = annotation.cfiRange,
                            text = annotation.selectedText,
                            before = annotation.contextBefore,
                            after = annotation.contextAfter,
                        )
                    val json = parseJsonObject(nav.evaluateJavascript(script))
                    val locator = json?.takeIf { it.optBoolean("found") }?.let { quoteLocator(link, it, chapterTitle) }
                    if (locator != null) {
                        resolvedLocators[annotation.id] = locator
                        resolvedSignatures[annotation.id] = signature
                    } else {
                        resolvedLocators.remove(annotation.id)
                        resolvedSignatures.remove(annotation.id)
                        unplaced += annotation.id
                    }
                }
                if (annotation.id in resolvedLocators) placed += annotation.id
            }
        }
        val liveIds = annotationsById.keys
        resolvedLocators.keys.retainAll(liveIds)
        resolvedSignatures.keys.retainAll(liveIds)
        val decorations =
            resolvedLocators.mapNotNull { (id, locator) ->
                val annotation = annotationsById[id] ?: return@mapNotNull null
                Decoration(
                    id = id,
                    locator = locator,
                    style = Decoration.Style.Highlight(tint = penTint(annotation.highlightColour)),
                )
            }
        nav.applyDecorations(decorations, HIGHLIGHT_GROUP)
        if (placed.isNotEmpty() || unplaced.isNotEmpty()) {
            viewModel.applyPlacementResults(placedIds = placed, unplacedIds = unplaced)
        }
    }

    private fun penTint(name: String?): Int =
        when (name?.trim()?.lowercase(Locale.ROOT)) {
            "amber", "yellow" -> AmberPen
            "sky", "blue" -> BluePen
            "rose", "pink", "red" -> RosePen
            else -> SagePen
        }.toArgb()

    private fun navigateTo(request: ReaderNavigationRequest) {
        val nav = navigator ?: return
        val pub = publication ?: return
        if (request.locator != null) {
            nav.go(request.locator, animated = false)
            return
        }
        val locatorString = request.locatorString?.trim()?.takeIf { it.isNotEmpty() }
        val cfiSpine = EpubCfiBridge.parseSpineIndex(locatorString)
        if (EpubCfiBridge.isCfi(locatorString) && cfiSpine != null && cfiSpine in pub.readingOrder.indices) {
            pendingAnchor =
                PendingAnchorTarget(
                    cfi = locatorString,
                    quoteText = request.quoteText,
                    quoteBefore = request.quoteBefore,
                    quoteAfter = request.quoteAfter,
                )
            suppressSaves = true
            val currentIndex = currentChapterIndex
            if (currentIndex == cfiSpine && injectedHref != null) {
                lifecycleScope.launch {
                    controllerMutex.withLock {
                        val spineBase = currentSpineBase ?: return@withLock
                        val target = pendingAnchor ?: return@withLock
                        pendingAnchor = null
                        processAnchorLocked(nav, target, spineBase)
                        suppressSaves = false
                    }
                }
            } else {
                pub.locatorFromLink(pub.readingOrder[cfiSpine])?.let { nav.go(it, animated = false) }
            }
            return
        }
        if (!locatorString.isNullOrBlank() && !EpubCfiBridge.isCfi(locatorString)) {
            val parsed = runCatching { Locator.fromJSON(JSONObject(locatorString)) }.getOrNull()
            if (parsed != null) {
                nav.go(parsed, animated = false)
                return
            }
        }
        val href = request.href ?: request.locator?.href?.toString()
        if (href != null && !EpubCfiBridge.isCfi(locatorString)) {
            val index = ReaderPublicationSupport.readingOrderIndexForHref(pub, href)
            if (index in pub.readingOrder.indices) {
                pub.locatorFromLink(pub.readingOrder[index])?.let { nav.go(it, animated = false) }
                return
            }
        }
        val percent = request.percent
        if (percent != null) {
            lifecycleScope.launch {
                ReaderStartResolver.locatorForPercent(pub, percent)?.let { nav.go(it, animated = false) }
            }
        }
    }

    private fun progressPercent(
        pub: Publication,
        locator: Locator,
    ): Double {
        locator.locations.totalProgression?.let { total -> return (total * 100.0).coerceIn(0.0, 100.0) }
        val count = pub.readingOrder.size
        if (count <= 0) return 0.0
        val index =
            ReaderPublicationSupport
                .readingOrderIndexForHref(pub, locator.href.toString())
                .coerceAtLeast(0)
        val within = (locator.locations.progression ?: 0.0).coerceIn(0.0, 1.0)
        return (((index + within) / count) * 100.0).coerceIn(0.0, 100.0)
    }

    private fun chapterTitleFor(href: String?): String? {
        val wanted = EpubCfiBridge.normalizeHref(href)
        if (wanted.isEmpty()) return null
        viewModel.state.value.toc
            .firstOrNull { EpubCfiBridge.normalizeHref(it.href) == wanted }
            ?.title
            ?.takeIf { it.isNotBlank() }
            ?.let { return it }
        return publication
            ?.readingOrder
            ?.firstOrNull { link ->
                EpubCfiBridge.normalizeHref(link.url().toString()) == wanted
            }?.title
            ?.takeIf { it.isNotBlank() }
    }

    private fun parseJsonObject(raw: String?): JSONObject? {
        if (raw.isNullOrBlank() || raw == "null") return null
        return runCatching { JSONObject(raw) }.getOrNull()
    }

    override fun onKeyDown(
        keyCode: Int,
        event: KeyEvent?,
    ): Boolean {
        val state = viewModel.state.value
        val editing =
            state.noteDraft != null ||
                state.annotationEditor != null ||
                state.selection != null ||
                state.sheet != ReaderSheet.None
        val turn = pageTurnForVolumeKey(keyCode, state.preferences.volumeKeysTurnPages && !editing)
        if (turn != null) {
            val nav = navigator
            if (nav != null) {
                val handled =
                    when (turn) {
                        page.nostos.app.ui.reader.ReaderPageTurn.Previous -> nav.goBackward()
                        page.nostos.app.ui.reader.ReaderPageTurn.Next -> nav.goForward()
                    }
                if (handled) return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onResume() {
        super.onResume()
        if (!movesHeld) return
        movesHeld = false
        mainHandler.postDelayed({ readAloudMoves = maxOf(0, readAloudMoves - 1) }, RESUME_SETTLE_MILLIS)
    }

    // While the screen is off the voice still turns pages, but the web view
    // reports those moves only after it draws again. They are not the reader's.
    override fun onPause() {
        super.onPause()
        if (!movesHeld) {
            movesHeld = true
            readAloudMoves++
        }
        viewModel.flushPosition()
    }

    override fun onStop() {
        super.onStop()
        viewModel.flushPosition()
    }

    override fun onDestroy() {
        locatorJob?.cancel()
        locatorJob = null
        val container = (application as NostosApplication).container
        container.readAloudSession.detach(readAloud)
        readAloud = null
        container.readAlongSession.detach(readAlongReader)
        readAlongReader = null
        awaitChapter = null
        awaitChapterHref = null
        mainHandler.removeCallbacksAndMessages(null)
        navigator?.removeInputListener(readerInputListener)
        navigator?.removeDecorationListener(highlightDecorationListener)
        navigator = null
        publication?.close()
        publication = null
        super.onDestroy()
    }

    private fun createReadAlongHost(readAloudHost: EpubReadAloudHost): EpubReadAlongSyncHost =
        object : EpubReadAlongSyncHost {
            override fun currentSpineIndex(): Int = readAloudHost.currentSpineIndex()

            override suspend fun displaySection(index: Int): Boolean = readAloudHost.displaySection(index)

            override suspend fun showSpan(
                spineIndex: Int,
                start: Int,
                length: Int,
                turnPage: Boolean,
            ): EpubSpanResult = showSpanInternal(spineIndex, start, length, turnPage)

            override fun clearMark() = readAloudHost.clearMark()

            override suspend fun visibleProseOffset(): Int? {
                val nav = navigator ?: return null
                val json = parseJsonObject(nav.evaluateJavascript(READ_ALONG_VISIBLE_OFFSET_SCRIPT)) ?: return null
                return if (json.optBoolean("found")) json.optInt("offset") else null
            }

            override suspend fun currentProse(): String? = readAloudHost.currentProse()

            override fun progressPercent(): Double? =
                viewModel.state.value.percent
                    .takeIf { it.isFinite() }
                    ?.coerceIn(0.0, 100.0)
        }

    private fun createReadAloudHost(pub: Publication): EpubReadAloudHost =
        object : EpubReadAloudHost {
            override fun language(): String? =
                languageTagFromCatalogue(pub.metadata.languages.firstOrNull())
                    ?: languageTagFromCatalogue(viewModel.state.value.bookLanguage)

            override fun spineLength(): Int = publication?.readingOrder?.size ?: 0

            override fun currentSpineIndex(): Int = currentChapterIndex

            override suspend fun currentProse(): String? {
                val nav = navigator ?: return null
                val json = parseJsonObject(nav.evaluateJavascript(READ_ALOUD_PROSE_SCRIPT)) ?: return null
                if (!json.optBoolean("found")) return null
                return json.optString("text")
            }

            override suspend fun firstVisibleOffset(): Int? {
                val nav = navigator ?: return null
                val json = parseJsonObject(nav.evaluateJavascript(READ_ALOUD_VISIBLE_OFFSET_SCRIPT)) ?: return null
                return if (json.optBoolean("found")) json.optInt("offset") else null
            }

            override suspend fun displaySection(index: Int): Boolean {
                val nav = navigator ?: return false
                val currentPub = publication ?: return false
                val link = currentPub.readingOrder.getOrNull(index) ?: return false
                val wantedHref = EpubCfiBridge.normalizeHref(link.url().toString())
                if (currentChapterIndex == index && injectedHref != null &&
                    EpubCfiBridge.normalizeHref(injectedHref) == wantedHref
                ) {
                    return true
                }
                val locator = currentPub.locatorFromLink(link) ?: return false
                val waiter = CompletableDeferred<Unit>()
                awaitChapterHref = wantedHref
                awaitChapter = waiter
                programmaticMovesInFlight++
                markReadAloudMove(READ_ALOUD_MOVE_SETTLE_MILLIS)
                return try {
                    nav.go(locator, animated = false)
                    withTimeoutOrNull(READ_ALOUD_CHAPTER_TIMEOUT_MILLIS) { waiter.await() } != null
                } finally {
                    programmaticMovesInFlight = maxOf(0, programmaticMovesInFlight - 1)
                    markReadAloudMove(READ_ALOUD_MOVE_SETTLE_MILLIS)
                    if (awaitChapter === waiter) {
                        awaitChapter = null
                        awaitChapterHref = null
                    }
                }
            }

            override suspend fun showSpan(
                spineIndex: Int,
                start: Int,
                length: Int,
                turnPage: Boolean,
            ) {
                showSpanInternal(spineIndex, start, length, turnPage)
            }

            override fun clearMark() {
                val generation = ++readAloudDecorationGeneration
                lifecycleScope.launch {
                    val nav = navigator ?: return@launch
                    if (generation != readAloudDecorationGeneration) return@launch
                    clearReadAloudDecoration(nav)
                }
            }
        }

    private suspend fun showSpanInternal(
        spineIndex: Int,
        start: Int,
        length: Int,
        turnPage: Boolean,
    ): EpubSpanResult {
        val nav = navigator ?: return EpubSpanResult.Failed
        if (spineIndex != currentChapterIndex) return EpubSpanResult.Failed
        val link = publication?.readingOrder?.getOrNull(currentChapterIndex) ?: return EpubSpanResult.Failed
        val generation = ++readAloudDecorationGeneration
        val payload =
            parseJsonObject(nav.evaluateJavascript(readAloudSpanPayloadScript(start, length)))
                ?: return EpubSpanResult.Failed
        if (!payload.optBoolean("found")) return EpubSpanResult.Failed
        val locator = quoteLocator(link, payload) ?: return EpubSpanResult.Failed
        var visible = payload.optBoolean("visible")
        if (turnPage && !visible) {
            programmaticMovesInFlight++
            markReadAloudMove(READ_ALOUD_MOVE_SETTLE_MILLIS)
            try {
                nav.go(locator, animated = false)
                for (attempt in 0 until READ_ALOUD_PAGE_POLL_ATTEMPTS) {
                    delay(READ_ALOUD_PAGE_POLL_MILLIS)
                    if (proseSpanVisible(nav, start, length)) {
                        visible = true
                        break
                    }
                }
            } finally {
                programmaticMovesInFlight = maxOf(0, programmaticMovesInFlight - 1)
                markReadAloudMove(READ_ALOUD_MOVE_SETTLE_MILLIS)
            }
        }
        if (generation != readAloudDecorationGeneration) return EpubSpanResult.Failed
        val accent =
            viewModel.state.value.preferences.theme
                .nostosColors()
                .accent
                .toArgb()
        val fill =
            AndroidColor.argb(
                READ_ALOUD_FILL_ALPHA,
                AndroidColor.red(accent),
                AndroidColor.green(accent),
                AndroidColor.blue(accent),
            )
        nav.applyDecorations(
            listOf(
                Decoration(
                    id = "$READ_ALOUD_DECORATION_ID-fill",
                    locator = locator,
                    style = Decoration.Style.Highlight(tint = fill),
                ),
                Decoration(
                    id = "$READ_ALOUD_DECORATION_ID-line",
                    locator = locator,
                    style = Decoration.Style.Underline(tint = accent),
                ),
            ),
            READ_ALOUD_GROUP,
        )
        return if (visible) EpubSpanResult.Visible else EpubSpanResult.OffScreen
    }

    private suspend fun proseSpanVisible(
        nav: EpubNavigatorFragment,
        start: Int,
        length: Int,
    ): Boolean {
        val json = parseJsonObject(nav.evaluateJavascript(readAloudSpanVisibleScript(start, length))) ?: return false
        return json.optBoolean("visible")
    }

    private suspend fun clearReadAloudDecoration(nav: EpubNavigatorFragment) {
        try {
            nav.applyDecorations(emptyList(), READ_ALOUD_GROUP)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Throwable) {
            // The old mark goes with the chapter.
        }
    }

    private fun markReadAloudMove(settleMillis: Long) {
        readAloudMoves++
        mainHandler.postDelayed({ readAloudMoves = maxOf(0, readAloudMoves - 1) }, settleMillis)
    }

    private fun readAloudSpanVisibleScript(
        start: Int,
        length: Int,
    ): String =
        "(function(){ var N=window.NostosCfi; if(!N||!N.proseSpanVisible){ return {visible:false}; } return {visible: !!N.proseSpanVisible(document, $start, $length)}; })()"

    private fun readAloudSpanPayloadScript(
        start: Int,
        length: Int,
    ): String =
        "(function(){ var N=window.NostosCfi; if(!N){ return {found:false,visible:false}; } if(N.proseSpanPayload){ return N.proseSpanPayload(document, $start, $length); } if(!N.proseSpanText){ return {found:false,visible:false}; } var t=N.proseSpanText(document, $start, $length); if(!t){ return {found:false,visible:false}; } t.found=true; t.visible=!!(N.proseSpanVisible&&N.proseSpanVisible(document, $start, $length)); return t; })()"

    private companion object {
        const val NAVIGATOR_TAG = "nostos-epub-navigator"
        const val HIGHLIGHT_GROUP = "nostos-highlights"
        const val READ_ALOUD_GROUP = "nostos-read-aloud"
        const val READ_ALOUD_DECORATION_ID = "nostos-read-aloud-sentence"
        const val READ_ALOUD_FILL_ALPHA = 36
        const val SCRIPT_RETRY_MILLIS = 80L
        const val SELECTION_POLL_MILLIS = 120L
        const val SELECTION_MISSES_TO_END = 3
        const val PROGRESSION_SETTLE_MILLIS = 80L
        const val LANDING_MILLIS = 3000L
        const val READ_ALOUD_MOVE_SETTLE_MILLIS = 1200L
        const val RESUME_SETTLE_MILLIS = 1500L
        const val READ_ALOUD_CHAPTER_TIMEOUT_MILLIS = 3000L
        const val READ_ALOUD_PAGE_POLL_ATTEMPTS = 12
        const val READ_ALOUD_PAGE_POLL_MILLIS = 30L
        const val READ_ALOUD_PROSE_SCRIPT =
            "(function(){ var N=window.NostosCfi; if(!N||!N.normalizedProse){ return {found:false}; } return {found:true, text:N.normalizedProse(document)}; })()"
        const val READ_ALOUD_VISIBLE_OFFSET_SCRIPT =
            "(function(){ var N=window.NostosCfi; if(!N||!N.firstVisibleProseOffset){ return {found:false}; } var selected = N.selectionProseOffset ? N.selectionProseOffset(document) : -1; if (selected >= 0) { window.getSelection().removeAllRanges(); } var offset = selected >= 0 ? selected : N.firstVisibleProseOffset(document); return {found: offset >= 0, offset: offset}; })()"
        const val READ_ALONG_VISIBLE_OFFSET_SCRIPT =
            "(function(){ var N=window.NostosCfi; if(!N||!N.firstVisibleProseOffset){ return {found:false}; } var offset = N.firstVisibleProseOffset(document); return {found: offset >= 0, offset: offset}; })()"
    }
}
