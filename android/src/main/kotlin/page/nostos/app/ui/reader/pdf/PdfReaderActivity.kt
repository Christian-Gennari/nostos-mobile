package page.nostos.app.ui.reader.pdf

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import page.nostos.app.AppContainer
import page.nostos.app.MainActivity
import page.nostos.app.NostosApplication
import page.nostos.app.R
import page.nostos.app.data.SharedPrefsLookupResumeOfferStore
import page.nostos.app.data.SharedPrefsPassageMarkStore
import page.nostos.app.data.SharedPrefsPdfViewPreferencesStore
import page.nostos.app.data.wrapWithAppLanguage
import page.nostos.app.readalong.READ_ALONG_SKIP_SECONDS
import page.nostos.app.ui.assistant.AskNostosContext
import page.nostos.app.ui.assistant.AskNostosHost
import page.nostos.app.ui.assistant.AskNostosViewModel
import page.nostos.app.ui.reader.EditionSwitchLauncher
import page.nostos.app.ui.reader.ReadAlongActions
import page.nostos.app.ui.reader.ReadAloudActions
import page.nostos.app.ui.reader.ReaderLauncher
import page.nostos.app.ui.reader.ReaderLookupActions
import page.nostos.app.ui.reader.ReaderOpenIntent
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.isDark
import page.nostos.shared.lookup.LookupIntent
import page.nostos.shared.readaloud.languageTagFromCatalogue
import page.nostos.shared.repository.ServerFeatures
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import android.graphics.Color as AndroidColor

/**
 * Dedicated PDF reader host: edge-to-edge Compose chrome around a local-only
 * WebView running the legacy pdf.js build that the Nostos web app ships.
 */
class PdfReaderActivity :
    ComponentActivity(),
    PdfReaderBridgeHost {
    private val container: AppContainer
        get() = (application as NostosApplication).container

    private val bookId: String by lazy { intent.getStringExtra(EXTRA_BOOK_ID).orEmpty() }

    private val webViewMajor: Int? by lazy { PdfWebViewVersion.currentMajor(this) }

    private val viewModel: PdfReaderViewModel by viewModels {
        object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                @Suppress("UNCHECKED_CAST")
                return createViewModel() as T
            }
        }
    }

    private val assistantViewModel: AskNostosViewModel by lazy {
        ViewModelProvider(this, AskNostosViewModel.factory(container))[AskNostosViewModel::class.java]
    }

    private var askContext by mutableStateOf<AskNostosContext?>(null)

    private var readAloud: PdfReadAloud? = null
    private var readAlongReader: PdfReadAlongSync? = null
    private var readAlongStateJob: kotlinx.coroutines.Job? = null
    private var pdfWebController: PdfWebController? = null
    private val readAloudMoves = AtomicInteger(0)
    private var movesHeld = false
    private val pendingPageText = mutableMapOf<Int, MutableList<CompletableDeferred<PdfPageContent?>>>()
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase.wrapWithAppLanguage())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val darkInitial = initialDark()
        enableEdgeToEdge(
            statusBarStyle = systemBarStyle(darkInitial),
            navigationBarStyle = systemBarStyle(darkInitial),
        )
        super.onCreate(savedInstanceState)
        setContent {
            val themeMode by container.themeStore.themeMode.collectAsStateWithLifecycle()
            NostosTheme(themeMode = themeMode) {
                val state by viewModel.state.collectAsStateWithLifecycle()
                val session = container.readAloudSession
                val readAloudState by session.state.collectAsStateWithLifecycle()
                val readAlongSession = container.readAlongSession
                val readAlongState by readAlongSession.state.collectAsStateWithLifecycle()
                val readAlongEnabled by
                    container.serverFeatures
                        .observeSupports(ServerFeatures.READ_ALONG)
                        .collectAsStateWithLifecycle(initialValue = false)
                val readAloudActions =
                    remember(session) {
                        ReadAloudActions(
                            onPause = session::pause,
                            onResume = session::resume,
                            onPrevious = session::previous,
                            onNext = session::next,
                            onRate = session::setRate,
                            onStop = session::stop,
                            onVoice = session::setVoice,
                            onDismissNotice = session::dismissNotice,
                            onReadAloud = session::chooseReadAloud,
                        )
                    }
                val readAlongActions =
                    remember(readAlongSession) {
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
                            onReadAloud = session::chooseReadAloud,
                        )
                    }
                val colors = NostosTheme.colors
                val view = LocalView.current
                val isDarkTheme = !colors.isLight
                SideEffect {
                    enableEdgeToEdge(
                        statusBarStyle = systemBarStyle(isDarkTheme),
                        navigationBarStyle = systemBarStyle(isDarkTheme),
                    )
                    WindowCompat.getInsetsController(window, view).apply {
                        isAppearanceLightStatusBars = !isDarkTheme
                        isAppearanceLightNavigationBars = !isDarkTheme
                    }
                }
                val context = LocalContext.current
                val bridge = remember { PdfReaderBridge(this@PdfReaderActivity) }
                var webController by remember { mutableStateOf<PdfWebController?>(null) }
                val pdfPath = state.pdfPath
                val server =
                    remember(pdfPath) {
                        pdfPath?.let { path ->
                            PdfAssetServer.fromAssets(context.assets, File(path))
                        }
                    }
                val actions =
                    remember(viewModel) {
                        PdfReaderActions(
                            back = { finish() },
                            openContents = viewModel::openContents,
                            closeContents = viewModel::closeContents,
                            openNotes = viewModel::openNotes,
                            closeNotes = viewModel::closeNotes,
                            openGoToPage = viewModel::openGoToPage,
                            closeGoToPage = viewModel::closeGoToPage,
                            updateGoToPageInput = viewModel::updateGoToPageInput,
                            confirmGoToPage = viewModel::confirmGoToPage,
                            goToPage = { page -> viewModel.goToPage(page) },
                            openNoteFromNotes = viewModel::openNotesEntry,
                            editNoteFromNotes = viewModel::editNoteFromNotes,
                            openPageNoteEditor = viewModel::openPageNoteEditor,
                            highlightSelection = viewModel::highlightSelection,
                            addNoteToSelection = viewModel::openEditorForSelection,
                            askNostos = { askContext = pdfAskNostosContext(viewModel.state.value) },
                            cancelSelection = viewModel::cancelSelection,
                            dismissNotice = viewModel::dismissNotice,
                            selectEditorColour = viewModel::selectEditorColour,
                            editorTextChange = viewModel::updateEditorText,
                            editorInsertTopic = viewModel::editorInsertTopic,
                            saveEditor = viewModel::saveEditor,
                            dismissEditor = viewModel::dismissEditor,
                            deleteEditorAnnotation = viewModel::deleteEditorAnnotation,
                            toggleDarkReading = viewModel::toggleDarkReading,
                            toggleSinglePage = viewModel::toggleSinglePage,
                            openViewSettings = viewModel::openViewSettings,
                            closeViewSettings = viewModel::closeViewSettings,
                            rotateLeft = viewModel::rotateCounterClockwise,
                            rotateRight = viewModel::rotateClockwise,
                            resetRotation = viewModel::resetRotation,
                            selectZoom = viewModel::selectZoom,
                            selectScrollMode = viewModel::selectScrollMode,
                            setPageInverted = viewModel::setPageInverted,
                            markPassage = viewModel::markPassageFromSelection,
                            keepCrossPageWords = viewModel::keepCrossPageWords,
                            markPassageHere = viewModel::markPassageHere,
                            goToPassageMark = viewModel::goToPassageMark,
                            cancelPassageMark = viewModel::cancelPassageMark,
                            passageTitleChange = viewModel::updatePassageTitle,
                            passageNoteChange = viewModel::updatePassageNote,
                            passageToggleTopic = viewModel::togglePassageTopic,
                            passageSave = viewModel::savePassageDraft,
                            passageDismiss = viewModel::dismissPassageDraft,
                            repinNote = viewModel::beginRepin,
                            repinCancel = viewModel::cancelRepin,
                            saveRepin = viewModel::saveRepinFromSelection,
                            useCurrentPlaceRepin = viewModel::useCurrentPlaceForRepin,
                            jumpRemote = viewModel::jumpToRemote,
                            dismissRemote = viewModel::dismissRemote,
                            retryWeb = viewModel::retryWeb,
                            zoomIn = {},
                            zoomOut = {},
                            fitWidth = {},
                            consumeJump = viewModel::consumeJump,
                            chooseEdition = { targetId ->
                                EditionSwitchLauncher.switchFromReader(
                                    activity = this@PdfReaderActivity,
                                    container = container,
                                    sourceBookId = viewModel.state.value.bookId,
                                    targetId = targetId,
                                    openIntent = currentLookupIntent(),
                                )
                            },
                            openEditionWhereLeft = { targetId ->
                                lifecycleScope.launch {
                                    EditionSwitchLauncher.openWhereLeftFromReader(
                                        activity = this@PdfReaderActivity,
                                        container = container,
                                        targetId = targetId,
                                        openIntent = currentLookupIntent(),
                                    )
                                }
                            },
                            switchToAudio = { audioBookId -> switchToAudio(audioBookId) },
                            listenAlong = { audioBookId ->
                                container.readAlongSession.start(audioBookId, currentLookupIntent().toLookupIntent())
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
                    }
                val controller =
                    remember(webController, actions) {
                        actions.copy(
                            zoomIn = { webController?.zoomIn() },
                            zoomOut = { webController?.zoomOut() },
                            fitWidth = { webController?.fitWidth() },
                        )
                    }
                Box(modifier = Modifier.fillMaxSize()) {
                    PdfReaderScreen(
                        state = state,
                        webViewSupported = PdfWebViewVersion.isSupported(webViewMajor),
                        webViewMajor = webViewMajor,
                        actions = controller,
                        webController = webController,
                        readAloudState = readAloudState,
                        readAloudActions = readAloudActions,
                        readAlongState = readAlongState,
                        readAlongActions = readAlongActions,
                        readAlongEnabled = readAlongEnabled,
                        assistantOpen = askContext != null,
                        modifier = Modifier.fillMaxSize(),
                        webContent = { modifier ->
                            val assetServer = server
                            if (assetServer != null && state.contentReady && !state.unavailable) {
                                PdfWebView(
                                    server = assetServer,
                                    bridge = bridge,
                                    backgroundColor = colors.background.toArgb(),
                                    onController = { controller ->
                                        webController = controller
                                        pdfWebController = controller
                                    },
                                    onError = {
                                        viewModel.onWebError()
                                        mainHandler.post { detachReadAloud() }
                                    },
                                    modifier = modifier,
                                )
                            }
                        },
                    )
                    askContext?.let { context ->
                        AskNostosHost(
                            viewModel = assistantViewModel,
                            context = context,
                            onDismiss = { askContext = null },
                            onOpenEvidence = { evidence ->
                                val handle = evidence.handle
                                val noteId = handle.noteId
                                if (noteId != null && (handle.bookId == null || handle.bookId == viewModel.state.value.bookId)) {
                                    viewModel.jumpToAnnotation(noteId)
                                }
                            },
                            onOpenSource = { source ->
                                if (source.bookId.isNotBlank() && source.bookId != viewModel.state.value.bookId) {
                                    ReaderLauncher.open(
                                        context = this@PdfReaderActivity,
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
    }

    override fun onResume() {
        super.onResume()
        if (!movesHeld) return
        movesHeld = false
        mainHandler.postDelayed({ readAloudMoves.updateAndGet { current -> maxOf(0, current - 1) } }, RESUME_SETTLE_MILLIS)
    }

    // While the screen is off the voice still turns pages, but the web view
    // reports those moves only after it draws again. They are not the reader's.
    override fun onPause() {
        super.onPause()
        if (!movesHeld) {
            movesHeld = true
            readAloudMoves.incrementAndGet()
        }
    }

    override fun onStop() {
        super.onStop()
        lifecycleScope.launch {
            viewModel.flushPosition()
        }
    }

    override fun onDestroy() {
        detachReadAloud()
        pendingPageText.clear()
        pdfWebController = null
        mainHandler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    override fun initialStateJson(): String = viewModel.initialStateJson()

    override fun onDocumentReady(numPages: Int) {
        mainHandler.post {
            viewModel.onDocumentReady(numPages)
            attachReadAloud()
        }
    }

    override fun onOutline(json: String) {
        mainHandler.post { viewModel.onOutline(json) }
    }

    override fun onPositionChanged(
        pageNumber: Int,
        yPercent: Double,
        numPages: Int,
        programmatic: Boolean,
    ) {
        mainHandler.post {
            val isProgrammatic = programmatic || readAloudMoves.get() > 0
            viewModel.onPositionChanged(
                pageNumber,
                yPercent,
                numPages,
                fromReadAloud = isProgrammatic,
            )
            if (!isProgrammatic) {
                readAloud?.notifyUserMoved()
                container.readAlongSession.onReaderMoved()
            }
        }
    }

    override fun onSelectionChanged(payload: String) {
        mainHandler.post { viewModel.onSelectionChanged(payload) }
    }

    override fun onSelectionMoving() {
        mainHandler.post { viewModel.onSelectionMoving() }
    }

    override fun onSelectionCleared() {
        mainHandler.post { viewModel.onSelectionCleared() }
    }

    override fun onCrossPageSelection(
        firstPage: Int,
        lastPage: Int,
        text: String,
    ) {
        mainHandler.post { viewModel.onCrossPageSelection(PdfCrossPageWords(firstPage, lastPage, text)) }
    }

    override fun onHighlightTapped(id: String) {
        mainHandler.post { viewModel.openEditorForHighlight(id) }
    }

    override fun onViewStateChanged(json: String) {
        mainHandler.post { viewModel.onViewStateChanged(json) }
    }

    override fun onPageText(
        pageNumber: Int,
        json: String,
    ) {
        val content = if (json.isBlank() || json == "null") null else parsePdfPageContent(json)
        val waiters = synchronized(pendingPageText) { pendingPageText.remove(pageNumber) }
        waiters?.forEach { it.complete(content) }
    }

    override fun onError(message: String) {
        mainHandler.post {
            viewModel.onWebError()
            detachReadAloud()
        }
    }

    private fun attachReadAloud() {
        if (readAloud != null) return
        val textHost = createReadAloudHost()
        val cursor = PdfReadAloud(textHost, lifecycleScope)
        readAloud = cursor
        container.readAloudSession.attach(
            source = cursor,
            title =
                viewModel.state.value.title
                    .takeIf { it.isNotBlank() },
        )
        val syncReader =
            PdfReadAlongSync(
                host = createReadAlongHost(textHost),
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
        readAlongStateJob?.cancel()
        readAlongStateJob =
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
    }

    private fun currentLookupIntent(): ReaderOpenIntent =
        if (viewModel.state.value.lookup.isActive) {
            ReaderOpenIntent.LOOKUP
        } else {
            ReaderOpenIntent.CONTINUE
        }

    private fun ReaderOpenIntent.toLookupIntent(): LookupIntent =
        if (this == ReaderOpenIntent.LOOKUP) LookupIntent.Lookup else LookupIntent.Continue

    private fun openReadAlongInPlayer() {
        val audioBookId = container.readAlongSession.handoffToPlayer() ?: return
        container.requestPlayer(audioBookId, currentLookupIntent())
        startActivity(
            Intent(this@PdfReaderActivity, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        )
        finish()
    }

    private suspend fun switchToAudio(audioEditionId: String) {
        val sourceBookId = viewModel.state.value.bookId
        val openIntent = currentLookupIntent()
        val lookup = openIntent == ReaderOpenIntent.LOOKUP
        val handoff = container.continueInEdition(sourceBookId, audioEditionId, lookupMode = lookup)
        container.requestPlayer(
            audioEditionId,
            openIntent,
            startSeconds = handoff?.positionSeconds,
        )
        startActivity(
            Intent(this@PdfReaderActivity, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        )
        finish()
    }

    private fun detachReadAloud() {
        readAlongStateJob?.cancel()
        readAlongStateJob = null
        if (readAloud != null) {
            container.readAloudSession.detach(readAloud)
            readAloud = null
        }
        if (readAlongReader != null) {
            container.readAlongSession.detach(readAlongReader)
            readAlongReader = null
        }
        val waiters =
            synchronized(pendingPageText) {
                pendingPageText.values.flatten().also { pendingPageText.clear() }
            }
        waiters.forEach { it.complete(null) }
    }

    private fun createReadAlongHost(readAloudHost: PdfReadAloudHost): PdfReadAlongSyncHost =
        object : PdfReadAlongSyncHost {
            override fun pageCount(): Int = readAloudHost.pageCount()

            override fun currentPage(): Int = readAloudHost.currentPage()

            override suspend fun loadPage(pageNumber: Int): PdfPageContent? = readAloudHost.loadPage(pageNumber)

            override fun goToPage(pageNumber: Int) = readAloudHost.goToPage(pageNumber)

            override fun showMark(
                pageNumber: Int,
                rects: List<PageRect>,
                keepInView: Boolean,
            ) {
                if (keepInView) markReadAloudMove()
                pdfWebController?.showReadAloudMark(pageNumber, rectsJson(rects), keepInView)
            }

            override fun clearMark() = readAloudHost.clearMark()
        }

    private fun createReadAloudHost(): PdfReadAloudHost =
        object : PdfReadAloudHost {
            override fun selectionToStart(): PdfSelectionStart? =
                viewModel.state.value.selection?.let { selection ->
                    PdfSelectionStart(selection.pageNumber, selection.selectedText)
                }

            override fun language(): String? = languageTagFromCatalogue(viewModel.state.value.language)

            override fun pageCount(): Int = viewModel.state.value.numPages

            override fun currentPage(): Int =
                viewModel.state.value.currentPage
                    .coerceAtLeast(1)

            override suspend fun loadPage(pageNumber: Int): PdfPageContent? = requestPageText(pageNumber)

            override fun goToPage(pageNumber: Int) {
                markReadAloudMove()
                pdfWebController?.goToPosition(pageNumber, 0.0)
            }

            override fun showMark(
                pageNumber: Int,
                rects: List<PageRect>,
            ) {
                // Scrolling the mark into view can move the page; that is read aloud's doing.
                markReadAloudMove()
                pdfWebController?.showReadAloudMark(pageNumber, rectsJson(rects))
            }

            override fun clearMark() {
                pdfWebController?.clearReadAloudMark()
            }
        }

    private suspend fun requestPageText(pageNumber: Int): PdfPageContent? {
        val controller = pdfWebController ?: return null
        val deferred = CompletableDeferred<PdfPageContent?>()
        synchronized(pendingPageText) {
            pendingPageText.getOrPut(pageNumber) { mutableListOf() }.add(deferred)
        }
        controller.getPageText(pageNumber)
        return withTimeoutOrNull(PAGE_TEXT_TIMEOUT_MILLIS) { deferred.await() }
    }

    private fun markReadAloudMove() {
        readAloudMoves.incrementAndGet()
        mainHandler.postDelayed({ readAloudMoves.updateAndGet { current -> maxOf(0, current - 1) } }, READ_ALOUD_MOVE_SETTLE_MILLIS)
    }

    private fun rectsJson(rects: List<PageRect>): String {
        val array = JSONArray()
        for (rect in rects) {
            array.put(
                JSONObject()
                    .put("left", rect.left)
                    .put("top", rect.top)
                    .put("width", rect.width)
                    .put("height", rect.height),
            )
        }
        return array.toString()
    }

    private fun parsePdfPageContent(json: String): PdfPageContent? =
        runCatching {
            val root = JSONObject(json)
            val geometryJson = root.getJSONObject("geometry")
            val geometry =
                PdfPageGeometry(
                    width = geometryJson.getDouble("width"),
                    height = geometryJson.getDouble("height"),
                    transform = geometryJson.getJSONArray("transform").toDoubleList(),
                )
            val itemsJson = root.getJSONArray("items")
            val items =
                List(itemsJson.length()) { index ->
                    val item = itemsJson.getJSONObject(index)
                    val transform = item.getJSONArray("transform").toDoubleList()
                    PdfTextItem(
                        str = item.optString("str"),
                        transform = if (transform.size >= 6) transform else listOf(1.0, 0.0, 0.0, 1.0, 0.0, 0.0),
                        width = item.optDouble("width", 0.0).takeIf { it.isFinite() } ?: 0.0,
                        height = item.optDouble("height", 0.0).takeIf { it.isFinite() } ?: 0.0,
                        hasEol = item.optBoolean("hasEOL", false),
                    )
                }
            PdfPageContent(items = items, geometry = geometry)
        }.getOrNull()

    private fun JSONArray.toDoubleList(): List<Double> = List(length()) { index -> optDouble(index, 0.0) }

    private fun createViewModel(): PdfReaderViewModel {
        val initialPage = intent.getIntExtra(EXTRA_INITIAL_PAGE, 0).takeIf { it > 0 }
        val initialNoteId =
            intent
                .getStringExtra(EXTRA_INITIAL_NOTE_ID)
                ?.takeIf { it.isNotBlank() }
        val id = bookId
        return PdfReaderViewModel(
            bookId = id,
            initialPage = initialPage,
            initialNoteId = initialNoteId,
            initialDark = initialDark(),
            observeBookDetail = { book -> container.libraryRepository.observeBookDetail(book) },
            observeAnnotations = { book -> container.annotationRepository.observeForBook(book) },
            observeTopics = { container.topicRepository.observeAll() },
            observeProgress = { book -> container.progressRepository.observe(book) },
            getProgress = { book ->
                container.runInAppScope { container.progressRepository.get(book) }
            },
            saveProgress = { book, locator, percent ->
                container.runInAppScope {
                    container.progressRepository.save(book, locator, percent)
                }
            },
            acceptRemotePosition = { book ->
                container.runInAppScope {
                    container.progressRepository.acceptRemote(book)
                }
            },
            dismissRemotePosition = { book ->
                container.runInAppScope {
                    container.progressRepository.dismissRemote(book)
                }
            },
            saveAnnotation = { draft ->
                container.runInAppScope {
                    container.annotationRepository.save(draft)
                }
            },
            deleteAnnotation = { annotationId ->
                container.runInAppScope {
                    container.annotationRepository.delete(annotationId)
                }
            },
            openBook = { container.progressRepository.openBook(id) },
            closeBook = { container.progressRepository.closeBook(id) },
            scheduleSync = { container.scheduleSync() },
            initialOpenIntent =
                if (ReaderLauncher.readOpenIntent(intent) == ReaderOpenIntent.LOOKUP) {
                    LookupIntent.Lookup
                } else {
                    LookupIntent.Continue
                },
            initialLookupLocator = ReaderLauncher.readLookupLocator(intent),
            initialLookupPercent = ReaderLauncher.readLookupPercent(intent),
            reopenProgress = { book, locator, percent ->
                container.runInAppScope {
                    container.progressRepository.reopen(book, locator, percent)
                }
            },
            restoreProgress = { book, locator, percent, readingStatus, finishedAtMillis, reopenPending ->
                container.runInAppScope {
                    container.progressRepository.restoreProgress(
                        bookId = book,
                        locator = locator,
                        percent = percent,
                        readingStatus = readingStatus,
                        finishedAtMillis = finishedAtMillis,
                        reopenPending = reopenPending,
                    )
                }
            },
            resumeOfferStore = SharedPrefsLookupResumeOfferStore(applicationContext),
            pdfViewPreferencesStore = SharedPrefsPdfViewPreferencesStore(applicationContext),
            passageMarkStore = SharedPrefsPassageMarkStore(applicationContext),
            passageTitleForPages = { first, last ->
                if (first == last) {
                    getString(R.string.pdf_passage_single_page_title, first)
                } else {
                    getString(R.string.pdf_passage_pages_title, first, last)
                }
            },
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

    private fun initialDark(): Boolean {
        val systemDark =
            (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
        return container
            .themeStore
            .themeMode.value
            .isDark(systemDark)
    }

    private fun systemBarStyle(dark: Boolean): SystemBarStyle =
        if (dark) {
            SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        } else {
            SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
        }

    companion object {
        private const val PAGE_TEXT_TIMEOUT_MILLIS = 5000L
        private const val READ_ALOUD_MOVE_SETTLE_MILLIS = 400L
        private const val RESUME_SETTLE_MILLIS = 1500L
        private const val EXTRA_BOOK_ID = "page.nostos.app.extra.PDF_BOOK_ID"
        private const val EXTRA_INITIAL_PAGE = "page.nostos.app.extra.PDF_INITIAL_PAGE"
        private const val EXTRA_INITIAL_NOTE_ID = "page.nostos.app.extra.PDF_INITIAL_NOTE_ID"

        /** Opens the local PDF reader for [bookId], optionally at a page or saved note. */
        fun createIntent(
            context: Context,
            bookId: String,
            initialPage: Int? = null,
            initialNoteId: String? = null,
            openIntent: page.nostos.app.ui.reader.ReaderOpenIntent =
                if (initialNoteId != null) {
                    page.nostos.app.ui.reader.ReaderOpenIntent.LOOKUP
                } else {
                    page.nostos.app.ui.reader.ReaderOpenIntent.CONTINUE
                },
            lookupLocator: String? = null,
            lookupPercent: Double? = null,
        ): Intent =
            Intent(context, PdfReaderActivity::class.java).apply {
                putExtra(EXTRA_BOOK_ID, bookId)
                if (initialPage != null) putExtra(EXTRA_INITIAL_PAGE, initialPage)
                if (!initialNoteId.isNullOrBlank()) putExtra(EXTRA_INITIAL_NOTE_ID, initialNoteId)
                putExtra(ReaderLauncher.EXTRA_OPEN_INTENT, openIntent.wire)
                lookupLocator?.takeIf { it.isNotBlank() }?.let { putExtra(ReaderLauncher.EXTRA_LOOKUP_LOCATOR, it) }
                lookupPercent?.let { putExtra(ReaderLauncher.EXTRA_LOOKUP_PERCENT, it) }
            }
    }
}
