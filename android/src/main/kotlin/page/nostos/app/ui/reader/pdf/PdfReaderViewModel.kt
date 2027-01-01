package page.nostos.app.ui.reader.pdf

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import page.nostos.app.data.LookupResumeOfferStore
import page.nostos.app.ui.reader.PassageDraftState
import page.nostos.app.ui.reader.PassageMark
import page.nostos.app.ui.reader.PassageMarkStore
import page.nostos.app.ui.reader.RepinUiState
import page.nostos.app.ui.reader.orderedPassageEnds
import page.nostos.app.ui.reader.passageExcerpt
import page.nostos.app.ui.util.mentionedTopicKeys
import page.nostos.app.ui.util.topicNameKey
import page.nostos.shared.lookup.LookupEffect
import page.nostos.shared.lookup.LookupEntryStatus
import page.nostos.shared.lookup.LookupIntent
import page.nostos.shared.lookup.LookupJump
import page.nostos.shared.lookup.LookupMedia
import page.nostos.shared.lookup.LookupOpenRequest
import page.nostos.shared.lookup.LookupPageTurn
import page.nostos.shared.lookup.LookupPlace
import page.nostos.shared.lookup.LookupSession
import page.nostos.shared.lookup.LookupState
import page.nostos.shared.repository.Annotation
import page.nostos.shared.repository.AnnotationDraft
import page.nostos.shared.repository.Book
import page.nostos.shared.repository.BookDetail
import page.nostos.shared.repository.BookSummary
import page.nostos.shared.repository.LocalFileInfo
import page.nostos.shared.repository.LocalFileState
import page.nostos.shared.repository.ProgressState
import page.nostos.shared.repository.ReadingStatus
import page.nostos.shared.repository.Topic
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

/** Which note editor the PDF reader has open. */
enum class PdfEditorMode {
    NewHighlight,
    PageNote,
    EditHighlight,
}

/** Words selected over a page break. A highlight cannot hold them, but a passage can. */
data class PdfCrossPageWords(
    val firstPage: Int,
    val lastPage: Int,
    val text: String,
)

/** A transient message shown over the PDF page. */
enum class PdfReaderNotice {
    CrossPageSelection,
    SaveFailed,
}

/** A pending jump into the WebView, consumed once the controller applies it. */
data class PdfJump(
    val pageNumber: Int,
    val yPercent: Double,
    val id: Long,
)

/** A newer position from another device offered as a quiet jump. */
data class PdfRemoteOffer(
    val pageNumber: Int,
    val yPercent: Double,
    val percent: Double,
)

/** The note editor sheet state. */
data class PdfEditorState(
    val mode: PdfEditorMode,
    val annotationId: String? = null,
    val pageNumber: Int,
    val selection: PdfSelection? = null,
    val quote: String? = null,
    val text: String = "",
    val cursor: Int = 0,
    val colour: String = PdfPen.DEFAULT_ID,
    val suggestions: List<String> = emptyList(),
    val showPens: Boolean = true,
    val saving: Boolean = false,
    val failed: Boolean = false,
)

/** Words typed for a highlight's note that was closed before it was saved. */
data class PdfUnsavedNote(
    val pageNumber: Int,
    val rects: List<PdfRect>,
    val text: String,
)

/** One immutable state for the PDF reader. */
data class PdfReaderUiState(
    val bookId: String,
    val title: String = "",
    val author: String? = null,
    val language: String? = null,
    val editions: List<BookSummary> = emptyList(),
    val pdfPath: String? = null,
    val contentReady: Boolean = false,
    val unavailable: Boolean = false,
    val webError: Boolean = false,
    val webReady: Boolean = false,
    val numPages: Int = 0,
    val initialPage: Int = 1,
    val initialYPercent: Double = 0.0,
    val currentPage: Int = 1,
    val currentYPercent: Double = 0.0,
    val highlights: List<PdfHighlight> = emptyList(),
    val topicNames: List<String> = emptyList(),
    val topics: List<Topic> = emptyList(),
    val outline: List<PdfOutlineEntry> = emptyList(),
    val remoteOffer: PdfRemoteOffer? = null,
    val selection: PdfSelection? = null,
    val selectionPen: String = PdfPen.DEFAULT_ID,
    val selectionMoving: Boolean = false,
    val selectionSaveFailed: Boolean = false,
    /** A note the person closed without saving, offered again for the same words. */
    val unsavedNote: PdfUnsavedNote? = null,
    val editor: PdfEditorState? = null,
    val notice: PdfReaderNotice? = null,
    val crossPageWords: PdfCrossPageWords? = null,
    val saving: Boolean = false,
    val showContents: Boolean = false,
    val showNotes: Boolean = false,
    val showGoToPage: Boolean = false,
    val goToPageInput: String = "",
    val goToPageError: Boolean = false,
    val jumpRequest: PdfJump? = null,
    val clearSelectionSignal: Int = 0,
    val webReloadSignal: Int = 0,
    val darkReading: Boolean = false,
    val singlePage: Boolean = false,
    val zoom: PdfZoom = PdfZoom.FitWidth,
    val renderedZoomPercent: Double? = null,
    val rotation: Int = 0,
    val pageInverted: Boolean = true,
    val showViewSettings: Boolean = false,
    val passageMark: PassageMark? = null,
    val passageDraft: PassageDraftState? = null,
    val repin: RepinUiState? = null,
    val lookup: LookupState = LookupState(),
)

/**
 * State and durable writes for the PDF reader. Every annotation write goes
 * through [AnnotationRepository] before the UI dismisses the selection bar or
 * editor, and requests a sync through [scheduleSync].
 */
class PdfReaderViewModel(
    private val bookId: String,
    private val initialPage: Int? = null,
    private val initialNoteId: String? = null,
    initialDark: Boolean = false,
    private val observeBookDetail: (String) -> Flow<BookDetail?>,
    private val observeAnnotations: (String) -> Flow<List<Annotation>>,
    private val observeTopics: () -> Flow<List<Topic>>,
    private val observeProgress: (String) -> Flow<ProgressState?>,
    private val getProgress: suspend (String) -> ProgressState?,
    private val saveProgress: suspend (String, String, Double) -> Unit,
    private val acceptRemotePosition: suspend (String) -> Boolean,
    private val dismissRemotePosition: suspend (String) -> Unit,
    private val saveAnnotation: suspend (AnnotationDraft) -> String,
    private val deleteAnnotation: suspend (String) -> Boolean,
    private val openBook: () -> Unit = {},
    private val closeBook: () -> Unit = {},
    private val scheduleSync: () -> Unit = {},
    private val initialOpenIntent: LookupIntent = LookupIntent.Continue,
    private val initialLookupLocator: String? = null,
    private val initialLookupPercent: Double? = null,
    private val reopenProgress: suspend (String, String, Double) -> Unit = { id, locator, percent ->
        saveProgress(id, locator, percent)
    },
    private val restoreProgress: suspend (
        bookId: String,
        locator: String,
        percent: Double,
        readingStatus: ReadingStatus,
        finishedAtMillis: Long?,
        reopenPending: Boolean,
    ) -> Unit = { id, locator, percent, _, _, _ ->
        saveProgress(id, locator, percent)
    },
    private val resumeOfferStore: LookupResumeOfferStore = LookupResumeOfferStore.None,
    private val pdfViewPreferencesStore: PdfViewPreferencesStore = PdfViewPreferencesStore.None,
    private val passageMarkStore: PassageMarkStore = PassageMarkStore.None,
    private val passageTitleForPages: (Int, Int) -> String = { first, last ->
        if (first == last) first.toString() else "$first–$last"
    },
    @Suppress("LongParameterList")
    private val repinAnnotation: suspend (
        id: String,
        sourceAnchorKind: String,
        sourceAnchorValue: String?,
        cfiRange: String?,
        passageEnd: String?,
        selectedText: String?,
        contextBefore: String?,
        contextAfter: String?,
        passageTitle: String?,
    ) -> Boolean = { _, _, _, _, _, _, _, _, _ -> false },
) : ViewModel() {
    private val initialViewPreferences: PdfViewPreferences = pdfViewPreferencesStore.load(bookId)
    private val initialPassageMark: PassageMark? = passageMarkStore.read(bookId)

    private val _state =
        MutableStateFlow(
            PdfReaderUiState(
                bookId = bookId,
                initialPage = initialPage?.takeIf { it > 0 } ?: 1,
                currentPage = initialPage?.takeIf { it > 0 } ?: 1,
                darkReading = initialDark,
                singlePage = initialViewPreferences.scrollMode == PdfScrollMode.Page,
                zoom = initialViewPreferences.zoom,
                rotation = initialViewPreferences.rotation,
                pageInverted = initialViewPreferences.pageInverted ?: true,
                passageMark = initialPassageMark,
            ),
        )
    val state: StateFlow<PdfReaderUiState> = _state.asStateFlow()

    private var detail: BookDetail? = null
    private var annotations: List<Annotation> = emptyList()
    private var topics: List<Topic> = emptyList()
    private var storedProgress: ProgressState? = null
    private var pendingStartPercent: Double? = null
    private var annotationsLoaded = false
    private var storedProgressLoaded = false
    private var initialResolved = false
    private var firstPositionReport = true
    private var pendingPosition: PdfPosition? = null
    private var pendingPercent: Double = 0.0
    private var positionJob: Job? = null
    private var lastSavedPosition: PdfPosition? = null
    private var jumpCounter = 0L
    private val lookupSession = LookupSession()
    private var savedPlace: LookupPlace? = null
    private var savedReadingStatus: ReadingStatus = ReadingStatus.Unread
    private var savedFinishedAtMillis: Long? = null
    private var savedReopenPending: Boolean = false
    private var lookupJumpInFlight = false
    private var suppressNextLookupRestoreSave = false

    init {
        openBook()
        viewModelScope.launch {
            try {
                observeBookDetail(bookId).collect { onBookDetail(it) }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                onBookDetail(null)
            }
        }
        viewModelScope.launch {
            try {
                observeAnnotations(bookId).collect { onAnnotations(it) }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                annotationsLoaded = true
                maybeResolveInitial()
            }
        }
        viewModelScope.launch {
            try {
                observeTopics().collect { onTopics(it) }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                // Topic suggestions stay empty; notes still save.
            }
        }
        viewModelScope.launch {
            try {
                observeProgress(bookId).collect { onProgress(it) }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                // The remote offer is optional.
            }
        }
        viewModelScope.launch {
            val stored = runCatching { getProgress(bookId) }.getOrNull()
            storedProgress = stored
            storedProgressLoaded = true
            maybeResolveInitial()
        }
    }

    private fun onBookDetail(value: BookDetail?) {
        detail = value
        val localFile = value?.localFile
        val path = localFile?.localPath?.takeIf { it.isNotBlank() }
        val available =
            value != null &&
                isPdfBook(value.book, localFile) &&
                localFile?.state == LocalFileState.Done &&
                path != null
        _state.update { current ->
            current.copy(
                title = value?.book?.title.orEmpty(),
                author = value?.book?.author,
                language = value?.book?.language,
                editions = value?.editions.orEmpty(),
                pdfPath = path,
                unavailable = !available,
            )
        }
        if (!available) return
        maybeResolveInitial()
    }

    private fun onAnnotations(list: List<Annotation>) {
        annotations = list
        annotationsLoaded = true
        val highlights =
            list
                .map(PdfHighlightCodec::fromAnnotation)
                .sortedWith(
                    compareBy<PdfHighlight>(
                        { it.pageNumber ?: Int.MAX_VALUE },
                        { it.createdAtMillis },
                        { it.id },
                    ),
                )
        _state.update { it.copy(highlights = highlights) }
        maybeResolveInitial()
    }

    private fun onTopics(list: List<Topic>) {
        topics = list
        val names =
            list
                .map { it.name.trim() }
                .filter { it.isNotEmpty() }
                .distinctBy { topicNameKey(it) }
                .sortedWith(String.CASE_INSENSITIVE_ORDER)
        _state.update { current ->
            val editor =
                current.editor?.let { edit ->
                    edit.copy(suggestions = topicSuggestionsFor(edit.text, edit.cursor, names))
                }
            current.copy(topicNames = names, topics = list, editor = editor)
        }
    }

    private fun onProgress(progress: ProgressState?) {
        val remote = progress?.remotePosition
        if (remote == null) {
            _state.update { it.copy(remoteOffer = null) }
            return
        }
        val position = PdfHighlightCodec.parsePosition(remote.locator)
        if (position == null) {
            _state.update { it.copy(remoteOffer = null) }
            return
        }
        val page =
            _state.value.numPages
                .takeIf { it > 0 }
                ?.let { position.pageNumber.coerceIn(1, it) }
                ?: position.pageNumber
        _state.update { current ->
            current.copy(
                remoteOffer =
                    PdfRemoteOffer(
                        pageNumber = page,
                        yPercent = position.yPercent,
                        percent = remote.percent.coerceIn(0.0, 100.0),
                    ),
            )
        }
    }

    private fun maybeResolveInitial() {
        if (initialResolved) return
        val currentDetail = detail ?: return
        val localFile = currentDetail.localFile
        val path = localFile?.localPath?.takeIf { it.isNotBlank() } ?: return
        if (!isPdfBook(currentDetail.book, localFile)) return
        if (localFile.state != LocalFileState.Done) return
        if (!storedProgressLoaded) return
        if (initialNoteId != null && !annotationsLoaded) return

        val intent =
            if (initialNoteId != null) {
                LookupIntent.Lookup
            } else {
                initialOpenIntent
            }
        var page = 1
        var y = 0.0
        val noteModel =
            initialNoteId
                ?.let { id -> annotations.firstOrNull { it.id == id } }
                ?.let(PdfHighlightCodec::fromAnnotation)
        val notePage = noteModel?.pageNumber
        val transientLocator = initialLookupLocator?.takeIf { it.isNotBlank() }
        val transientPercent =
            initialLookupPercent
                ?.takeIf { it.isFinite() }
                ?.coerceIn(0.0, 100.0)
        if (notePage != null && notePage > 0) {
            page = notePage
            y =
                if (noteModel.yPercent > 0.0) {
                    noteModel.yPercent
                } else {
                    (noteModel.rects.minOfOrNull { it.top } ?: 0.0).coerceIn(0.0, 1.0)
                }
        } else if (initialPage != null && initialPage > 0) {
            page = initialPage
            y = 0.0
        } else if (intent == LookupIntent.Lookup && (transientLocator != null || transientPercent != null)) {
            val parsed = transientLocator?.let(PdfHighlightCodec::parsePosition)
            if (parsed != null) {
                page = parsed.pageNumber
                y = parsed.yPercent
            } else if (transientPercent != null && transientPercent > 0.0) {
                pendingStartPercent = transientPercent
            }
        } else {
            val stored = storedProgress?.let { PdfHighlightCodec.parsePosition(it.locator) }
            if (stored != null) {
                page = stored.pageNumber
                y = stored.yPercent
            } else if (storedProgress != null && storedProgress!!.percent > 0.0) {
                // A handoff from the audiobook stores only the mapped percentage.
                pendingStartPercent = storedProgress!!.percent.coerceIn(0.0, 100.0)
            }
        }
        val storedPlace =
            storedProgress
                ?.takeIf {
                    it.readingStatus != ReadingStatus.Unread &&
                        (it.locator.isNotBlank() || it.percent > 0.0)
                }?.let { LookupPlace(locator = it.locator, percent = it.percent) }
        savedPlace = storedPlace
        savedReadingStatus = storedProgress?.readingStatus ?: currentDetail.book.readingStatus
        savedFinishedAtMillis = currentDetail.book.finishedAtMillis
        savedReopenPending = storedProgress?.reopenPending ?: false
        val editionFinished =
            currentDetail.book.readingStatus == ReadingStatus.Finished ||
                storedProgress?.readingStatus == ReadingStatus.Finished
        val workFinished =
            currentDetail.editions.any { it.readingStatus == ReadingStatus.Finished }
        lookupSession.open(
            LookupOpenRequest(
                media = LookupMedia.Pdf,
                intent = intent,
                savedPlace = storedPlace,
                editionFinished = editionFinished,
                workFinished = workFinished,
            ),
        )
        if (!lookupSession.state.isActive && storedPlace != null) {
            lookupSession.showResumeOffer(resumeOfferStore.hasOffer(bookId))
        }
        initialResolved = true
        _state.update { current ->
            current.copy(
                unavailable = false,
                contentReady = true,
                initialPage = page,
                initialYPercent = y,
                currentPage = page,
                currentYPercent = y,
                pdfPath = path,
                lookup = lookupSession.state,
            )
        }
        lastSavedPosition = PdfPosition(page, y)
        firstPositionReport = true
    }

    fun initialStateJson(): String {
        val current = _state.value
        return PdfWebPayloads.initialStateJson(
            bookUrl = PdfAssetServer.PDF_PATH,
            initialPage = current.initialPage,
            initialYPercent = current.initialYPercent,
            dark = current.darkReading,
            singlePage = current.singlePage,
            highlights = current.highlights,
            zoom = current.zoom.storageValue,
            rotation = current.rotation,
            pageInverted = current.pageInverted,
        )
    }

    fun onDocumentReady(numPages: Int) {
        if (numPages <= 0) return
        _state.update { current ->
            current.copy(
                webReady = true,
                webError = false,
                numPages = numPages,
                initialPage = current.initialPage.coerceIn(1, numPages),
                currentPage = current.currentPage.coerceIn(1, numPages),
                remoteOffer =
                    current.remoteOffer?.copy(
                        pageNumber = current.remoteOffer.pageNumber.coerceIn(1, numPages),
                    ),
            )
        }
        val percent = pendingStartPercent ?: return
        pendingStartPercent = null
        val target = pageForPercent(percent, numPages)
        if (target > 1) {
            goToPosition(target, 0.0)
        }
    }

    private fun pageForPercent(
        percent: Double,
        numPages: Int,
    ): Int =
        if (numPages > 0) {
            ((percent.coerceIn(0.0, 100.0) / 100.0) * numPages).roundToInt().coerceIn(1, numPages)
        } else {
            1
        }

    fun onOutline(json: String) {
        val outline = PdfHighlightCodec.parseOutline(json)
        _state.update { it.copy(outline = outline) }
    }

    fun onWebError() {
        _state.update { it.copy(webError = true) }
    }

    fun retryWeb() {
        _state.update { current ->
            current.copy(
                webError = false,
                webReady = false,
                webReloadSignal = current.webReloadSignal + 1,
                initialPage = current.currentPage,
                initialYPercent = current.currentYPercent,
            )
        }
    }

    fun onPositionChanged(
        pageNumber: Int,
        yPercent: Double,
        numPages: Int,
        fromReadAloud: Boolean = false,
    ) {
        if (!initialResolved || pageNumber <= 0) return
        val pages = if (numPages > 0) numPages else _state.value.numPages
        val boundedPage = if (pages > 0) pageNumber.coerceIn(1, pages) else pageNumber
        val y = if (yPercent.isFinite()) yPercent.coerceIn(0.0, 1.0) else 0.0
        val position = PdfPosition(boundedPage, y)
        val current = _state.value
        val previous = PdfPosition(current.currentPage, current.currentYPercent)
        _state.update { s ->
            s.copy(
                currentPage = boundedPage,
                currentYPercent = y,
                numPages = pages,
                webReady = true,
                webError = false,
                initialPage = if (pages > 0) s.initialPage.coerceIn(1, pages) else s.initialPage,
            )
        }
        if (firstPositionReport) {
            firstPositionReport = false
            val atStart =
                position.pageNumber == current.initialPage &&
                    abs(position.yPercent - current.initialYPercent) <= 0.005
            if (atStart) {
                lastSavedPosition = position
                return
            }
        }
        if (lookupSession.state.isActive) {
            if (fromReadAloud) return
            if (lookupSession.state.active?.status == LookupEntryStatus.Finished) return
            val place = LookupPlace(locator = position.locator(), percent = percentFor(position.pageNumber, pages))
            if (lookupJumpInFlight) {
                lookupJumpInFlight = false
                lookupSession.onJumpLanded(place)
                publishLookup()
                return
            }
            val direction =
                if (position.pageNumber > previous.pageNumber ||
                    (position.pageNumber == previous.pageNumber && position.yPercent >= previous.yPercent)
                ) {
                    LookupPageTurn.Next
                } else {
                    LookupPageTurn.Previous
                }
            lookupSession.onPageTurn(direction, place)
            val stillActive = lookupSession.state.isActive
            if (!stillActive) {
                lastSavedPosition = position
                pendingPosition = null
                positionJob?.cancel()
                positionJob = null
                savedPlace = savedPlace ?: place
            }
            publishLookup()
            return
        }
        if (suppressNextLookupRestoreSave) {
            suppressNextLookupRestoreSave = false
            lastSavedPosition = position
            return
        }
        if (position.isSame(pendingPosition) || position.isSame(lastSavedPosition)) return
        pendingPosition = position
        pendingPercent = percentFor(position.pageNumber, pages)
        savedPlace = LookupPlace(position.locator(), pendingPercent)
        if (savedReadingStatus == ReadingStatus.Unread) {
            savedReadingStatus = ReadingStatus.Reading
        }
        positionJob?.cancel()
        positionJob =
            viewModelScope.launch {
                delay(POSITION_SAVE_DELAY_MILLIS)
                persistPendingPosition()
            }
    }

    /** Saves any pending reading position now; called when the reader goes to the background. */
    suspend fun flushPosition() {
        if (!lookupSession.canSaveProgress()) return
        positionJob?.cancel()
        positionJob = null
        persistPendingPosition()
    }

    private suspend fun persistPendingPosition() {
        if (!lookupSession.canSaveProgress()) return
        val position = pendingPosition ?: return
        val percent = pendingPercent
        val saved =
            try {
                saveProgress(bookId, position.locator(), percent)
                true
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                false
            }
        if (saved) {
            lastSavedPosition = position
            savedPlace = LookupPlace(position.locator(), percent)
            if (savedReadingStatus == ReadingStatus.Unread) {
                savedReadingStatus = ReadingStatus.Reading
            }
            if (pendingPosition?.isSame(position) == true) pendingPosition = null
        }
    }

    // Lookup mode

    private fun publishLookup() {
        _state.update { it.copy(lookup = lookupSession.state) }
    }

    private fun currentLookupPlace(): LookupPlace? {
        val current = _state.value
        if (current.currentPage > 0) {
            val position = PdfPosition(current.currentPage, current.currentYPercent)
            return LookupPlace(
                locator = position.locator(),
                percent = percentFor(position.pageNumber, current.numPages),
            )
        }
        return savedPlace
    }

    private fun beginJumpLookup(jump: LookupJump) {
        val pending = pendingPosition
        val pendingPlace =
            pending?.let {
                LookupPlace(
                    locator = it.locator(),
                    percent = percentFor(it.pageNumber, _state.value.numPages),
                )
            }
        val place = savedPlace ?: pendingPlace
        if (!lookupSession.state.isActive) {
            if (pending != null && !pending.isSame(lastSavedPosition)) {
                val flushPosition = pending
                val flushPercent = percentFor(flushPosition.pageNumber, _state.value.numPages)
                positionJob?.cancel()
                positionJob = null
                pendingPosition = null
                lastSavedPosition = flushPosition
                savedPlace = LookupPlace(flushPosition.locator(), flushPercent)
                if (savedReadingStatus == ReadingStatus.Unread) {
                    savedReadingStatus = ReadingStatus.Reading
                }
                viewModelScope.launch { persistPendingPositionDirect(flushPosition, flushPercent) }
            }
            lookupSession.onJump(jump, LookupMedia.Pdf, savedPlace = place)
        }
        if (lookupSession.state.isActive) lookupJumpInFlight = true
        publishLookup()
    }

    private suspend fun persistPendingPositionDirect(
        position: PdfPosition,
        percent: Double,
    ) {
        val saved =
            try {
                saveProgress(bookId, position.locator(), percent)
                true
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                false
            }
        if (saved) {
            lastSavedPosition = position
            savedPlace = LookupPlace(position.locator(), percent)
            if (savedReadingStatus == ReadingStatus.Unread) {
                savedReadingStatus = ReadingStatus.Reading
            }
        }
    }

    private fun writeCommittedPlace(place: LookupPlace) {
        lastSavedPosition =
            PdfHighlightCodec.parsePosition(place.locator)?.let {
                PdfPosition(it.pageNumber, it.yPercent)
            }
        savedPlace = place
        viewModelScope.launch {
            val saved =
                try {
                    saveProgress(bookId, place.locator, place.percent)
                    true
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    false
                }
            if (saved) scheduleSync()
        }
    }

    fun goBackLookup() {
        val effect = lookupSession.goBack()
        if (effect is LookupEffect.Closed) {
            if (effect.recordResumeOffer) resumeOfferStore.markOffer(bookId)
            lookupJumpInFlight = false
            publishLookup()
            val place = effect.restore ?: return
            val pages = _state.value.numPages
            val parsed = PdfHighlightCodec.parsePosition(place.locator)
            val page =
                when {
                    parsed != null -> parsed.pageNumber
                    pages > 0 -> pageForPercent(place.percent, pages)
                    else -> return
                }
            val y = parsed?.yPercent ?: 0.0
            val target = PdfPosition(page.coerceIn(1, if (pages > 0) pages else Int.MAX_VALUE), y)
            lastSavedPosition = target
            savedPlace = place
            suppressNextLookupRestoreSave = true
            goToPosition(target.pageNumber, target.yPercent, persist = false)
        }
    }

    fun readFromHereLookup() {
        val place = currentLookupPlace() ?: return
        val effect =
            lookupSession.readFromHere(
                currentPlace = place,
                previousReadingStatus = savedReadingStatus,
                previousFinishedAtMillis = savedFinishedAtMillis,
                previousReopenPending = savedReopenPending,
            )
        if (effect is LookupEffect.CommitPlace) {
            lookupJumpInFlight = false
            if (savedReadingStatus == ReadingStatus.Unread) {
                savedReadingStatus = ReadingStatus.Reading
            }
            publishLookup()
            writeCommittedPlace(place)
        }
    }

    fun undoLookupMove() {
        val effect = lookupSession.undoMove()
        if (effect is LookupEffect.RestorePlace) {
            publishLookup()
            val place = effect.place
            val locator = place?.locator.orEmpty()
            val percent = place?.percent ?: 0.0
            val status =
                effect.readingStatus
                    ?: if (place == null) ReadingStatus.Unread else ReadingStatus.Reading
            savedPlace = place
            savedReadingStatus = status
            savedFinishedAtMillis = effect.finishedAtMillis
            savedReopenPending = effect.reopenPending
            lastSavedPosition =
                place?.let {
                    PdfHighlightCodec.parsePosition(it.locator)?.let { parsed -> PdfPosition(parsed.pageNumber, parsed.yPercent) }
                        ?: PdfPosition(pageForPercent(it.percent, _state.value.numPages), 0.0)
                }
                    ?: PdfPosition(1, 0.0)
            suppressNextLookupRestoreSave = true
            viewModelScope.launch {
                val restored =
                    try {
                        restoreProgress(
                            bookId,
                            locator,
                            percent,
                            status,
                            effect.finishedAtMillis,
                            effect.reopenPending,
                        )
                        true
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (_: Throwable) {
                        false
                    }
                if (restored) scheduleSync()
            }
            val pages = _state.value.numPages
            val parsed = place?.let { PdfHighlightCodec.parsePosition(it.locator) }
            val page =
                when {
                    parsed != null -> parsed.pageNumber
                    pages > 0 && place != null -> pageForPercent(place.percent, pages)
                    else -> 1
                }
            val y = parsed?.yPercent ?: 0.0
            goToPosition(page, y, persist = false)
        }
    }

    fun dismissLookupMoveUndo() {
        lookupSession.dismissMoveUndo()
        publishLookup()
    }

    fun requestReadAgainLookup() {
        lookupSession.requestReadAgain()
        publishLookup()
    }

    fun cancelReadAgainLookup() {
        lookupSession.cancelReadAgain()
        publishLookup()
    }

    fun confirmReadAgainLookup() {
        val place = currentLookupPlace() ?: return
        val effect = lookupSession.confirmReadAgain(place)
        if (effect is LookupEffect.CommitPlace && effect.reopen) {
            lookupJumpInFlight = false
            savedPlace = place
            savedReadingStatus = ReadingStatus.Reading
            savedFinishedAtMillis = null
            savedReopenPending = true
            lastSavedPosition =
                PdfHighlightCodec.parsePosition(place.locator)?.let {
                    PdfPosition(it.pageNumber, it.yPercent)
                }
            publishLookup()
            viewModelScope.launch {
                val reopened =
                    try {
                        reopenProgress(bookId, place.locator, place.percent)
                        true
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (_: Throwable) {
                        false
                    }
                if (reopened) scheduleSync()
            }
        }
    }

    fun continueResumeOffer() {
        if (lookupSession.chooseContinue()) resumeOfferStore.clearOffer(bookId)
        publishLookup()
    }

    fun dismissResumeOffer() {
        if (lookupSession.dismissResumeOffer()) resumeOfferStore.clearOffer(bookId)
        publishLookup()
    }

    fun onReadAlongDetached() {
        lookupSession.onReadAlongDetached(currentLookupPlace() ?: savedPlace)
        publishLookup()
    }

    fun onReadAlongReturnedToAudio() {
        if (lookupSession.state.active?.fromReadAlongDetached == true) {
            lookupSession.returnToAudio()
            publishLookup()
        }
    }

    private fun percentFor(
        page: Int,
        numPages: Int,
    ): Double =
        if (numPages > 0) {
            floor((page.toDouble() / numPages) * 100.0).coerceIn(0.0, 100.0)
        } else {
            0.0
        }

    // --- Navigation ---

    fun openContents() {
        _state.update { it.copy(showContents = true, showNotes = false, showGoToPage = false) }
    }

    fun closeContents() {
        _state.update { it.copy(showContents = false) }
    }

    fun openNotes() {
        _state.update { it.copy(showNotes = true, showContents = false, showGoToPage = false) }
    }

    fun closeNotes() {
        _state.update { it.copy(showNotes = false) }
    }

    fun openGoToPage() {
        _state.update {
            it.copy(
                showGoToPage = true,
                goToPageInput = it.currentPage.toString(),
                goToPageError = false,
                showContents = false,
                showNotes = false,
            )
        }
    }

    fun closeGoToPage() {
        _state.update { it.copy(showGoToPage = false, goToPageInput = "", goToPageError = false) }
    }

    fun updateGoToPageInput(value: String) {
        _state.update { it.copy(goToPageInput = value, goToPageError = false) }
    }

    fun confirmGoToPage() {
        val current = _state.value
        val page = current.goToPageInput.trim().toIntOrNull()
        val max = current.numPages
        if (page == null || page < 1 || (max > 0 && page > max)) {
            _state.update { it.copy(goToPageError = true) }
            return
        }
        beginJumpLookup(LookupJump.PageJump)
        if (!goToPosition(page, 0.0)) {
            _state.update { it.copy(goToPageError = true) }
        }
    }

    fun goToPage(pageNumber: Int): Boolean {
        val current = _state.value
        val max = if (current.numPages > 0) current.numPages else Int.MAX_VALUE
        if (pageNumber < 1 || pageNumber > max) return false
        beginJumpLookup(LookupJump.Toc)
        return goToPosition(pageNumber, 0.0)
    }

    fun goToPosition(
        pageNumber: Int,
        yPercent: Double = 0.0,
        persist: Boolean = true,
    ): Boolean {
        val current = _state.value
        val max = if (current.numPages > 0) current.numPages else Int.MAX_VALUE
        if (pageNumber < 1 || pageNumber > max) return false
        val y = if (yPercent.isFinite()) yPercent.coerceIn(0.0, 1.0) else 0.0
        val position = PdfPosition(pageNumber, y)
        val percent = percentFor(pageNumber, current.numPages)
        val jump = PdfJump(pageNumber, y, ++jumpCounter)
        _state.update {
            it.copy(
                currentPage = pageNumber,
                currentYPercent = y,
                jumpRequest = jump,
                showContents = false,
                showNotes = false,
                showGoToPage = false,
                goToPageInput = "",
                goToPageError = false,
            )
        }
        if (!initialResolved) return true
        firstPositionReport = false
        if (!persist || !lookupSession.canSaveProgress()) {
            pendingPosition = null
            positionJob?.cancel()
            positionJob = null
            return true
        }
        pendingPosition = position
        pendingPercent = percent
        savedPlace = LookupPlace(position.locator(), percent)
        if (savedReadingStatus == ReadingStatus.Unread) {
            savedReadingStatus = ReadingStatus.Reading
        }
        positionJob?.cancel()
        positionJob =
            viewModelScope.launch {
                persistPendingPosition()
            }
        return true
    }

    fun consumeJump(id: Long) {
        _state.update { current ->
            if (current.jumpRequest?.id == id) current.copy(jumpRequest = null) else current
        }
    }

    fun openNotesEntry(id: String) {
        val highlight = _state.value.highlights.firstOrNull { it.id == id } ?: return
        val page = highlight.pageNumber ?: return
        _state.update { it.copy(showNotes = false) }
        beginJumpLookup(LookupJump.Note)
        goToPosition(page, highlight.jumpYPercent())
    }

    // Re-pin: a stale highlight or passage gets a new place from a selection or the current page.

    fun beginRepin(id: String) {
        val model = state.value.highlights.firstOrNull { it.id == id } ?: return
        _state.update { current ->
            current.copy(
                repin =
                    RepinUiState(
                        annotationId = id,
                        isPassage = model.kind == page.nostos.shared.repository.AnnotationKind.Passage,
                    ),
                selection = null,
                editor = null,
                showNotes = false,
                showContents = false,
                showGoToPage = false,
                showViewSettings = false,
                notice = null,
            )
        }
    }

    fun cancelRepin() {
        if (state.value.repin?.saving == true) return
        val hadSelection = state.value.selection != null
        _state.update {
            it.copy(
                repin = null,
                selection = null,
                clearSelectionSignal = if (hadSelection) it.clearSelectionSignal + 1 else it.clearSelectionSignal,
            )
        }
    }

    fun saveRepinFromSelection() {
        val current = state.value
        val repin = current.repin ?: return
        if (repin.saving) return
        val selection = current.selection ?: return
        val page = selection.pageNumber.toString()
        submitRepin(
            repin = repin,
            sourceAnchorKind = PdfHighlightCodec.SOURCE_ANCHOR_KIND,
            sourceAnchorValue = page,
            cfiRange = PdfHighlightCodec.highlightRangeJson(selection.pageNumber, selection.rects),
            passageEnd = if (repin.isPassage) page else null,
            selectedText = selection.selectedText,
        )
    }

    fun useCurrentPlaceForRepin() {
        val current = state.value
        val repin = current.repin ?: return
        if (repin.saving) return
        val page =
            current.currentPage.coerceAtLeast(1).let { p ->
                if (current.numPages > 0) p.coerceIn(1, current.numPages) else p
            }
        val pageText = page.toString()
        submitRepin(
            repin = repin,
            sourceAnchorKind = PdfHighlightCodec.SOURCE_ANCHOR_KIND,
            sourceAnchorValue = pageText,
            cfiRange = PdfHighlightCodec.positionRangeJson(page, 0.0),
            passageEnd = if (repin.isPassage) pageText else null,
            selectedText = null,
        )
    }

    private fun submitRepin(
        repin: RepinUiState,
        sourceAnchorKind: String,
        sourceAnchorValue: String?,
        cfiRange: String?,
        passageEnd: String?,
        selectedText: String?,
    ) {
        _state.update { current ->
            if (current.repin?.annotationId == repin.annotationId) {
                current.copy(repin = current.repin.copy(saving = true, failed = false))
            } else {
                current
            }
        }
        viewModelScope.launch {
            val saved =
                try {
                    repinAnnotation(
                        repin.annotationId,
                        sourceAnchorKind,
                        sourceAnchorValue,
                        cfiRange,
                        passageEnd,
                        selectedText,
                        null,
                        null,
                        null,
                    )
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    false
                }
            if (saved) {
                scheduleSync()
                _state.update { latest ->
                    if (latest.repin?.annotationId == repin.annotationId) {
                        val hadSelection = latest.selection != null
                        latest.copy(
                            repin = null,
                            selection = null,
                            clearSelectionSignal =
                                if (hadSelection) {
                                    latest.clearSelectionSignal + 1
                                } else {
                                    latest.clearSelectionSignal
                                },
                        )
                    } else {
                        latest
                    }
                }
            } else {
                _state.update { latest ->
                    latest.copy(
                        repin =
                            latest.repin
                                ?.takeIf { it.annotationId == repin.annotationId }
                                ?.copy(saving = false, failed = true),
                    )
                }
            }
        }
    }

    // Passages: two marks in either order, then save sheet.

    /** Uses the open selection's page and words as one end of a passage. */
    fun markPassageFromSelection() {
        val selection = state.value.selection ?: return
        val page = selection.pageNumber.toString()
        val mark =
            PassageMark(
                format = PassageMark.FORMAT_PDF,
                start = page,
                end = page,
                excerpt = passageExcerpt(selection.selectedText),
            )
        _state.update {
            it.copy(
                selection = null,
                notice = null,
                clearSelectionSignal = it.clearSelectionSignal + 1,
            )
        }
        takePassageMark(mark)
    }

    /** Keeps words that run over a page break; they also complete a passage that was started. */
    fun keepCrossPageWords() {
        val current = state.value
        val words = current.crossPageWords ?: return
        val mark =
            PassageMark(
                format = PassageMark.FORMAT_PDF,
                start = words.firstPage.toString(),
                end = words.lastPage.toString(),
                excerpt = passageExcerpt(words.text),
            )
        cancelSelection()
        if (current.passageMark != null) {
            takePassageMark(mark)
            return
        }
        val draft = buildPdfPassageDraft(mark, mark) ?: return
        _state.update { it.copy(passageDraft = draft.copy(selectedText = words.text)) }
    }

    /** Marks the page on screen, the only way to mark a scanned PDF's pages. */
    fun markPassageHere() {
        val current = state.value
        if (current.numPages <= 0) return
        val page = current.currentPage.coerceIn(1, current.numPages).toString()
        takePassageMark(
            PassageMark(
                format = PassageMark.FORMAT_PDF,
                start = page,
                end = page,
            ),
        )
    }

    private fun takePassageMark(mark: PassageMark) {
        val first = state.value.passageMark
        if (first == null || first.format != mark.format) {
            _state.update { it.copy(passageMark = mark, passageDraft = null) }
            passageMarkStore.write(bookId, mark)
            return
        }
        val draft = buildPdfPassageDraft(first, mark)
        if (draft == null) {
            _state.update { it.copy(passageMark = mark) }
            passageMarkStore.write(bookId, mark)
            return
        }
        _state.update { it.copy(passageMark = first, passageDraft = draft) }
    }

    private fun buildPdfPassageDraft(
        a: PassageMark,
        b: PassageMark,
    ): PassageDraftState? {
        val ends = orderedPassageEnds(a, b) ?: return null
        val first = ends.first.toIntOrNull() ?: return null
        val last = ends.second.toIntOrNull() ?: return null
        val chapter =
            _state.value.outline
                .filter { it.pageNumber in 1..first }
                .maxByOrNull { it.pageNumber }
                ?.title
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
        val rangeTitle = passageTitleForPages(first, last)
        val aStart = a.start.toIntOrNull() ?: first
        val bStart = b.start.toIntOrNull() ?: last
        val orderedMarks = if (aStart <= bStart) listOf(a, b) else listOf(b, a)
        val excerpts =
            orderedMarks
                .map { it.excerpt.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
        val selectedText = excerpts.joinToString(" … ").takeIf { it.isNotBlank() }
        return PassageDraftState(
            format = PassageMark.FORMAT_PDF,
            anchorKind = PdfHighlightCodec.SOURCE_ANCHOR_KIND,
            start = ends.first,
            end = ends.second,
            title = chapter ?: rangeTitle,
            opening = excerpts.joinToString("\n…\n").ifBlank { rangeTitle },
            closing = rangeTitle,
            selectedText = selectedText,
        )
    }

    fun goToPassageMark() {
        val mark = state.value.passageMark ?: return
        val page = mark.start.toIntOrNull() ?: return
        beginJumpLookup(LookupJump.Highlight)
        goToPosition(page, 0.0)
    }

    fun cancelPassageMark() {
        _state.update { it.copy(passageMark = null, passageDraft = null) }
        passageMarkStore.write(bookId, null)
    }

    fun updatePassageTitle(title: String) {
        _state.update { current ->
            val draft = current.passageDraft ?: return@update current
            if (draft.saving) current else current.copy(passageDraft = draft.copy(title = title, failed = false))
        }
    }

    fun updatePassageNote(note: String) {
        _state.update { current ->
            val draft = current.passageDraft ?: return@update current
            if (draft.saving) current else current.copy(passageDraft = draft.copy(note = note, failed = false))
        }
    }

    fun togglePassageTopic(topicId: String) {
        _state.update { current ->
            val draft = current.passageDraft ?: return@update current
            if (draft.saving) return@update current
            val selected =
                if (topicId in draft.selectedTopicIds) {
                    draft.selectedTopicIds - topicId
                } else {
                    draft.selectedTopicIds + topicId
                }
            current.copy(passageDraft = draft.copy(selectedTopicIds = selected, failed = false))
        }
    }

    fun dismissPassageDraft() {
        if (state.value.passageDraft?.saving == true) return
        _state.update { it.copy(passageDraft = null) }
    }

    fun savePassageDraft() {
        val current = state.value
        val draft = current.passageDraft ?: return
        if (draft.saving) return
        val title = draft.title.trim()
        if (title.isEmpty()) return
        _state.update { it.copy(passageDraft = draft.copy(saving = true, failed = false)) }
        val mentionKeys = mentionedTopicKeys(draft.note)
        val mentionedIds =
            current.topics
                .filter { topicNameKey(it.name) in mentionKeys }
                .map { it.id }
        val topicIds = (draft.selectedTopicIds + mentionedIds).distinct()
        val annotation =
            AnnotationDraft(
                bookId = bookId,
                kind = page.nostos.shared.repository.AnnotationKind.Passage,
                selectedText = draft.selectedText,
                content = draft.note.trim(),
                highlightColour = PdfPen.normalise(current.selectionPen),
                cfiRange = null,
                sourceAnchorKind = draft.anchorKind,
                sourceAnchorValue = draft.start,
                passageTitle = title,
                passageEnd = draft.end,
                topicIds = topicIds,
            )
        viewModelScope.launch {
            val saved = saveDraft(annotation)
            if (saved) {
                passageMarkStore.write(bookId, null)
                _state.update { latest ->
                    if (latest.passageDraft?.start == draft.start && latest.passageDraft?.end == draft.end) {
                        latest.copy(passageDraft = null, passageMark = null)
                    } else {
                        latest.copy(passageMark = null)
                    }
                }
            } else {
                _state.update { latest ->
                    latest.copy(
                        passageDraft =
                            latest.passageDraft
                                ?.takeIf { it.start == draft.start && it.end == draft.end }
                                ?.copy(saving = false, failed = true),
                    )
                }
            }
        }
    }

    // --- Re-pin / navigation helpers ---

    /** Jumps to the page of a highlight named by an Ask Nostos evidence card. */
    fun jumpToAnnotation(id: String) {
        val highlight = _state.value.highlights.firstOrNull { it.id == id } ?: return
        val page = highlight.pageNumber ?: return
        beginJumpLookup(LookupJump.Note)
        goToPosition(page, highlight.jumpYPercent())
    }

    // --- Remote position ---

    fun jumpToRemote() {
        if (lookupSession.state.isActive) return
        val offer = _state.value.remoteOffer ?: return
        viewModelScope.launch {
            val accepted =
                try {
                    acceptRemotePosition(bookId)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    false
                }
            if (!accepted) return@launch
            scheduleSync()
            _state.update { it.copy(remoteOffer = null) }
            goToPosition(offer.pageNumber, offer.yPercent)
        }
    }

    fun dismissRemote() {
        if (_state.value.remoteOffer == null) return
        _state.update { it.copy(remoteOffer = null) }
        viewModelScope.launch {
            try {
                dismissRemotePosition(bookId)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                // Dismissing the offer is only a convenience.
            }
        }
    }

    // --- Selection and notes ---

    fun onSelectionChanged(payload: String) {
        val selection = PdfHighlightCodec.parseSelection(payload) ?: return
        _state.update {
            if (it.saving) {
                it
            } else {
                it.copy(
                    selection = selection,
                    selectionMoving = false,
                    selectionSaveFailed = false,
                    notice = null,
                )
            }
        }
    }

    /** The words are changing under a finger or a scroll; the popup waits until they rest. */
    fun onSelectionMoving() {
        _state.update { if (it.selection == null || it.saving) it else it.copy(selectionMoving = true) }
    }

    fun onSelectionCleared() {
        _state.update { current ->
            if (current.saving) return@update current
            current.copy(
                selection = null,
                selectionMoving = false,
                selectionSaveFailed = false,
                notice =
                    if (current.notice == PdfReaderNotice.CrossPageSelection) {
                        null
                    } else {
                        current.notice
                    },
            )
        }
    }

    fun onCrossPageSelection(words: PdfCrossPageWords) {
        _state.update {
            it.copy(
                selection = null,
                crossPageWords = words,
                notice = PdfReaderNotice.CrossPageSelection,
            )
        }
    }

    fun selectSelectionPen(colour: String) {
        val pen = PdfPen.fromId(colour)
        _state.update { it.copy(selectionPen = pen.id) }
    }

    fun cancelSelection() {
        _state.update {
            it.copy(
                selection = null,
                crossPageWords = null,
                notice = null,
                clearSelectionSignal = it.clearSelectionSignal + 1,
            )
        }
    }

    fun dismissNotice() {
        if (state.value.notice == PdfReaderNotice.CrossPageSelection) {
            cancelSelection()
            return
        }
        _state.update { it.copy(notice = null) }
    }

    /** One tap on a pen keeps the selected words in that colour. */
    fun highlightSelection(colour: String) {
        if (_state.value.saving) return
        selectSelectionPen(colour)
        saveSelectionPassage()
    }

    fun saveSelectionPassage() {
        val current = _state.value
        val selection = current.selection ?: return
        if (current.saving) return
        val draft =
            pdfHighlightDraft(
                bookId = bookId,
                selection = selection,
                colour = current.selectionPen,
                content = "",
                topicIds = emptyList(),
            )
        viewModelScope.launch {
            _state.update { it.copy(saving = true, selectionSaveFailed = false) }
            val saved = saveDraft(draft)
            if (saved) {
                _state.update {
                    it.copy(
                        saving = false,
                        selection = null,
                        notice = null,
                        clearSelectionSignal = it.clearSelectionSignal + 1,
                    )
                }
            } else {
                _state.update {
                    it.copy(saving = false, selectionSaveFailed = true)
                }
            }
        }
    }

    fun openEditorForSelection() {
        val current = _state.value
        val selection = current.selection ?: return
        val text =
            current.unsavedNote
                ?.takeIf { it.pageNumber == selection.pageNumber && it.rects == selection.rects }
                ?.text
                .orEmpty()
        _state.update {
            it.copy(
                editor =
                    PdfEditorState(
                        mode = PdfEditorMode.NewHighlight,
                        pageNumber = selection.pageNumber,
                        selection = selection,
                        quote = selection.selectedText,
                        text = text,
                        cursor = text.length,
                        colour = PdfPen.normalise(it.selectionPen),
                        showPens = true,
                    ),
                notice = null,
            )
        }
    }

    fun openPageNoteEditor() {
        val page = _state.value.currentPage.coerceAtLeast(1)
        _state.update {
            it.copy(
                editor =
                    PdfEditorState(
                        mode = PdfEditorMode.PageNote,
                        pageNumber = page,
                        text = "",
                        cursor = 0,
                        colour = PdfPen.DEFAULT_ID,
                        showPens = false,
                    ),
                showContents = false,
                showNotes = false,
                showGoToPage = false,
                notice = null,
            )
        }
    }

    fun onHighlightTapped(id: String) {
        openEditorForHighlight(id)
    }

    fun openEditorForHighlight(id: String) {
        val current = _state.value
        val model = current.highlights.firstOrNull { it.id == id } ?: return
        val annotation = model.annotation
        val showPens = !annotation.selectedText.isNullOrBlank() || model.rects.isNotEmpty()
        val content = annotation.content
        _state.update {
            it.copy(
                editor =
                    PdfEditorState(
                        mode = PdfEditorMode.EditHighlight,
                        annotationId = annotation.id,
                        pageNumber = model.pageNumber ?: it.currentPage,
                        quote = annotation.selectedText?.takeIf { text -> text.isNotBlank() },
                        text = content,
                        cursor = content.length,
                        colour = if (showPens) model.colour else PdfPen.DEFAULT_ID,
                        suggestions = topicSuggestionsFor(content, content.length, it.topicNames),
                        showPens = showPens,
                    ),
                showContents = false,
                showNotes = false,
                showGoToPage = false,
                notice = null,
            )
        }
    }

    fun editNoteFromNotes(id: String) {
        openEditorForHighlight(id)
    }

    fun dismissEditor() {
        _state.update { current ->
            val editor = current.editor ?: return@update current
            if (editor.saving) return@update current
            val selection = editor.selection
            current.copy(
                editor = null,
                unsavedNote =
                    if (selection != null && editor.text.isNotBlank()) {
                        PdfUnsavedNote(selection.pageNumber, selection.rects, editor.text)
                    } else {
                        null
                    },
            )
        }
    }

    fun updateEditorText(
        text: String,
        cursor: Int = text.length,
    ) {
        _state.update { current ->
            val editor = current.editor ?: return@update current
            val bounded = cursor.coerceIn(0, text.length)
            current.copy(
                editor =
                    editor.copy(
                        text = text,
                        cursor = bounded,
                        suggestions = topicSuggestionsFor(text, bounded, current.topicNames),
                        failed = false,
                    ),
            )
        }
    }

    fun editorInsertTopic(topicName: String) {
        _state.update { current ->
            val editor = current.editor ?: return@update current
            val replaced = replaceActiveTopicMention(editor.text, editor.cursor, topicName) ?: return@update current
            val (text, cursor) = replaced
            current.copy(
                editor =
                    editor.copy(
                        text = text,
                        cursor = cursor,
                        suggestions = topicSuggestionsFor(text, cursor, current.topicNames),
                        failed = false,
                    ),
            )
        }
    }

    fun selectEditorColour(colour: String) {
        val pen = PdfPen.fromId(colour)
        val current = _state.value
        val editor = current.editor ?: return
        if (!editor.showPens || editor.colour == pen.id || editor.saving) return
        _state.update { it.copy(editor = it.editor?.copy(colour = pen.id, failed = false)) }
        if (editor.mode != PdfEditorMode.EditHighlight) return
        val id = editor.annotationId ?: return
        val model = current.highlights.firstOrNull { it.id == id } ?: return
        if (model.colour == pen.id) return
        val draft =
            pdfEditDraft(
                annotation = model.annotation,
                content = model.annotation.content,
                colour = pen.id,
                topicIds = model.annotation.topicIds,
            )
        viewModelScope.launch {
            val saved = saveDraft(draft)
            if (!saved) {
                _state.update { state ->
                    state.copy(
                        notice = PdfReaderNotice.SaveFailed,
                        editor = state.editor?.copy(failed = true),
                    )
                }
            }
        }
    }

    fun saveEditor() {
        val current = _state.value
        val editor = current.editor ?: return
        if (editor.saving) return
        val content = editor.text.trim()
        val draft =
            when (editor.mode) {
                PdfEditorMode.NewHighlight -> {
                    val selection = editor.selection ?: return
                    if (content.isEmpty()) return
                    pdfHighlightDraft(
                        bookId = bookId,
                        selection = selection,
                        colour = editor.colour,
                        content = content,
                        topicIds = mentionedTopicIds(editor.text, topics),
                    )
                }

                PdfEditorMode.PageNote -> {
                    if (content.isEmpty()) return
                    pdfPageNoteDraft(
                        bookId = bookId,
                        pageNumber = editor.pageNumber,
                        content = content,
                        topicIds = mentionedTopicIds(editor.text, topics),
                    )
                }

                PdfEditorMode.EditHighlight -> {
                    val id = editor.annotationId ?: return
                    val model = current.highlights.firstOrNull { it.id == id } ?: return
                    val annotation = model.annotation
                    val contentChanged = content != annotation.content
                    val topicIds =
                        if (contentChanged) {
                            mentionedTopicIds(
                                content = editor.text,
                                topics = topics,
                                existingTopicIds = annotation.topicIds,
                                existingContent = annotation.content,
                            )
                        } else {
                            annotation.topicIds
                        }
                    val colour = if (editor.showPens) editor.colour else annotation.highlightColour
                    pdfEditDraft(
                        annotation = annotation,
                        content = content,
                        colour = colour,
                        topicIds = topicIds,
                    )
                }
            }
        viewModelScope.launch {
            _state.update { state ->
                state.copy(editor = state.editor?.copy(saving = true, failed = false))
            }
            val saved = saveDraft(draft)
            if (saved) {
                val clearSelection = editor.mode == PdfEditorMode.NewHighlight
                _state.update { state ->
                    state.copy(
                        editor = null,
                        unsavedNote = null,
                        selection = if (clearSelection) null else state.selection,
                        clearSelectionSignal =
                            if (clearSelection) {
                                state.clearSelectionSignal + 1
                            } else {
                                state.clearSelectionSignal
                            },
                        notice = null,
                        saving = false,
                    )
                }
            } else {
                _state.update { state ->
                    state.copy(
                        editor = state.editor?.copy(saving = false, failed = true),
                        notice = PdfReaderNotice.SaveFailed,
                    )
                }
            }
        }
    }

    fun deleteEditorAnnotation() {
        val current = _state.value
        val editor = current.editor ?: return
        val id = editor.annotationId ?: return
        if (editor.mode != PdfEditorMode.EditHighlight || editor.saving) return
        viewModelScope.launch {
            _state.update { state ->
                state.copy(editor = state.editor?.copy(saving = true, failed = false))
            }
            val deleted =
                try {
                    val ok = deleteAnnotation(id)
                    if (ok) scheduleSync()
                    ok
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    false
                }
            if (deleted) {
                _state.update { it.copy(editor = null, notice = null) }
            } else {
                _state.update {
                    it.copy(
                        editor = it.editor?.copy(saving = false, failed = true),
                        notice = PdfReaderNotice.SaveFailed,
                    )
                }
            }
        }
    }

    private suspend fun saveDraft(draft: AnnotationDraft): Boolean =
        try {
            saveAnnotation(draft)
            scheduleSync()
            true
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Throwable) {
            false
        }

    private fun saveViewPreferences() {
        val current = _state.value
        pdfViewPreferencesStore.save(
            bookId,
            PdfViewPreferences(
                rotation = current.rotation,
                zoom = current.zoom,
                scrollMode = if (current.singlePage) PdfScrollMode.Page else PdfScrollMode.Scroll,
                pageInverted = current.pageInverted,
            ),
        )
    }

    private fun setRotation(degrees: Int) {
        val rotation = PdfViewPreferences.normaliseRotation(degrees)
        val current = _state.value
        if (current.rotation == rotation) return
        _state.update { it.copy(rotation = rotation) }
        saveViewPreferences()
    }

    fun rotateClockwise() = setRotation(_state.value.rotation + 90)

    fun rotateCounterClockwise() = setRotation(_state.value.rotation + 270)

    fun resetRotation() = setRotation(0)

    fun openViewSettings() {
        _state.update { it.copy(showViewSettings = true) }
    }

    fun closeViewSettings() {
        _state.update { it.copy(showViewSettings = false) }
    }

    fun selectZoom(zoom: PdfZoom) {
        if (_state.value.zoom == zoom) return
        _state.update { it.copy(zoom = zoom) }
        saveViewPreferences()
    }

    fun zoomIn() {
        selectZoom(_state.value.zoom.step(1, _state.value.renderedZoomPercent))
    }

    fun zoomOut() {
        selectZoom(_state.value.zoom.step(-1, _state.value.renderedZoomPercent))
    }

    fun selectScrollMode(mode: PdfScrollMode) {
        val page = mode == PdfScrollMode.Page
        if (_state.value.singlePage == page) return
        _state.update { it.copy(singlePage = page) }
        saveViewPreferences()
    }

    fun setPageInverted(inverted: Boolean) {
        if (_state.value.pageInverted == inverted) return
        _state.update { it.copy(pageInverted = inverted) }
        saveViewPreferences()
    }

    /** The WebView reports its settled zoom and scale after pinch, resize or a preset. */
    fun onViewStateChanged(json: String) {
        val payload =
            runCatching {
                kotlinx.serialization.json.Json
                    .parseToJsonElement(json) as? kotlinx.serialization.json.JsonObject
            }.getOrNull() ?: return
        val rendered =
            payload["renderedPercent"]
                ?.let { element -> (element as? kotlinx.serialization.json.JsonPrimitive)?.content?.toDoubleOrNull() }
                ?.takeIf { it.isFinite() && it > 0.0 }
        val reportedZoom =
            payload["zoom"]?.let { element ->
                when (element) {
                    is kotlinx.serialization.json.JsonPrimitive -> element.content
                    else -> null
                }
            }
        val zoom = reportedZoom?.let(PdfZoom::fromWire)
        var zoomChanged = false
        _state.update { current ->
            val nextZoom = zoom ?: current.zoom
            zoomChanged = nextZoom != current.zoom
            current.copy(
                zoom = nextZoom,
                renderedZoomPercent = rendered ?: current.renderedZoomPercent,
            )
        }
        if (zoomChanged) saveViewPreferences()
    }

    fun toggleDarkReading() {
        _state.update { it.copy(darkReading = !it.darkReading) }
    }

    fun toggleSinglePage() {
        _state.update { it.copy(singlePage = !it.singlePage) }
        saveViewPreferences()
    }

    override fun onCleared() {
        if (lookupSession.closeWithoutActing()) {
            resumeOfferStore.markOffer(bookId)
        }
        positionJob?.cancel()
        closeBook()
    }

    companion object {
        const val POSITION_SAVE_DELAY_MILLIS = 500L
    }
}

/** Whether [detail] is a downloaded PDF book that this reader can open. */
fun isPdfDownloaded(detail: BookDetail): Boolean {
    val localFile = detail.localFile ?: return false
    val path = localFile.localPath ?: return false
    return localFile.state == LocalFileState.Done &&
        path.isNotBlank() &&
        isPdfBook(detail.book, localFile)
}

/** Whether the book format or local file name names a PDF. */
fun isPdfBook(
    book: Book,
    localFile: LocalFileInfo?,
): Boolean {
    if (book.format?.trim()?.equals("pdf", ignoreCase = true) == true) return true
    return localFile?.localPath?.trim()?.endsWith(".pdf", ignoreCase = true) == true
}
