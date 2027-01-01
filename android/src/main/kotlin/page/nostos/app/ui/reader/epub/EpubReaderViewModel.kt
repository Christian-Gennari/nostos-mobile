package page.nostos.app.ui.reader.epub

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.readium.r2.shared.publication.Locator
import page.nostos.app.data.LookupResumeOfferStore
import page.nostos.app.data.ReaderPreferencesStore
import page.nostos.app.ui.reader.HighlightPen
import page.nostos.app.ui.reader.PassageDraftState
import page.nostos.app.ui.reader.PassageMark
import page.nostos.app.ui.reader.PassageMarkStore
import page.nostos.app.ui.reader.PixelBounds
import page.nostos.app.ui.reader.ReaderPageMode
import page.nostos.app.ui.reader.ReaderPreferences
import page.nostos.app.ui.reader.ReaderTheme
import page.nostos.app.ui.reader.ReaderTypeface
import page.nostos.app.ui.reader.RepinUiState
import page.nostos.app.ui.reader.cfiPointEnds
import page.nostos.app.ui.reader.cfiRangeFromEnds
import page.nostos.app.ui.reader.compareCfi
import page.nostos.app.ui.reader.orderedPassageEnds
import page.nostos.app.ui.reader.passageExcerpt
import page.nostos.app.ui.util.parseTopicMentions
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
import page.nostos.shared.repository.AnnotationKind
import page.nostos.shared.repository.BookDetail
import page.nostos.shared.repository.BookSummary
import page.nostos.shared.repository.BookType
import page.nostos.shared.repository.LocalFileState
import page.nostos.shared.repository.PlacedState
import page.nostos.shared.repository.ProgressState
import page.nostos.shared.repository.ReadingStatus
import page.nostos.shared.repository.Topic

/** Which reader drawer or sheet is open. */
enum class ReaderSheet {
    None,
    Toc,
    Search,
    Notes,
    Text,
}

/** How an annotation anchor resolved on this phone. */
enum class PlacementState {
    Unknown,
    Placed,
    Unplaced,
}

/** Where the reader should open when the book first loads. */
sealed interface EpubStartPosition {
    data object None : EpubStartPosition

    data class Ready(
        val locator: String?,
        val percent: Double,
        val annotationId: String? = null,
        val quote: String? = null,
        val contextBefore: String? = null,
        val contextAfter: String? = null,
        val heard: HeardSentence? = null,
    ) : EpubStartPosition
}

/** One table-of-contents row, flattened from the publication and its children. */
data class EpubTocEntry(
    val id: String,
    val title: String,
    val href: String,
    val depth: Int,
    val locator: Locator? = null,
)

/** One in-book search hit. */
data class ReaderSearchResult(
    val title: String?,
    val snippet: String,
    val locator: Locator,
)

/** In-book search sheet state. */
data class ReaderSearchState(
    val query: String = "",
    val searching: Boolean = false,
    val searched: Boolean = false,
    val results: List<ReaderSearchResult> = emptyList(),
    val failed: Boolean = false,
)

/** A captured text selection with its exact CFI, words and context. */
data class ReaderSelection(
    val cfi: String,
    val text: String,
    val before: String,
    val after: String,
    val rect: PixelBounds? = null,
    val chapterHref: String? = null,
    val chapterTitle: String? = null,
    val passageTitle: String? = null,
)

/** A topic suggestion for an open `[[` mention. */
data class TopicSuggestion(
    val id: String,
    val name: String,
)

/** Words typed for a note that was closed before it was saved. */
data class UnsavedNote(
    val anchor: String,
    val content: String,
)

/** A note being written for the current selection. */
data class ReaderNoteDraft(
    val selection: ReaderSelection,
    val content: String = "",
    val pen: HighlightPen = HighlightPen.Sage,
    val suggestions: List<TopicSuggestion> = emptyList(),
    val saving: Boolean = false,
    val failed: Boolean = false,
)

/** Editing an existing highlight, note or passage. */
data class ReaderAnnotationEditor(
    val id: String,
    val kind: AnnotationKind,
    val quote: String?,
    val content: String,
    val pen: HighlightPen,
    val suggestions: List<TopicSuggestion> = emptyList(),
    val saving: Boolean = false,
    val failed: Boolean = false,
)

/** A one-shot request for the navigator host to move somewhere. */
data class ReaderNavigationRequest(
    val id: Long,
    val href: String? = null,
    val locator: Locator? = null,
    val locatorString: String? = null,
    val percent: Double? = null,
    val quoteText: String? = null,
    val quoteBefore: String? = null,
    val quoteAfter: String? = null,
)

/** The image inspector overlay content. */
class ReaderImageInspect(
    val title: String? = null,
    val caption: String? = null,
    val imageBytes: ByteArray? = null,
)

/** One immutable snapshot of the reader activity. */
data class EpubReaderUiState(
    val bookId: String = "",
    val loading: Boolean = true,
    val error: Boolean = false,
    val bookTitle: String = "",
    val bookAuthor: String? = null,
    val bookLanguage: String? = null,
    val localPath: String? = null,
    val audioEditionId: String? = null,
    val editions: List<BookSummary> = emptyList(),
    val startPosition: EpubStartPosition = EpubStartPosition.None,
    val preferences: ReaderPreferences = ReaderPreferences(),
    val toc: List<EpubTocEntry> = emptyList(),
    val currentHref: String? = null,
    val percent: Double = 0.0,
    val remotePercent: Double? = null,
    val remoteLocator: String? = null,
    val annotations: List<Annotation> = emptyList(),
    val topics: List<Topic> = emptyList(),
    val placements: Map<String, PlacementState> = emptyMap(),
    val selection: ReaderSelection? = null,
    val selectionPen: HighlightPen = HighlightPen.Sage,
    val savingSelection: Boolean = false,
    val selectionMoving: Boolean = false,
    val selectionSaveFailed: Boolean = false,
    /** A note the person closed without saving, offered again for the same words. */
    val unsavedNote: UnsavedNote? = null,
    val noteDraft: ReaderNoteDraft? = null,
    val annotationEditor: ReaderAnnotationEditor? = null,
    val sheet: ReaderSheet = ReaderSheet.None,
    val chromeVisible: Boolean = false,
    val search: ReaderSearchState = ReaderSearchState(),
    val navigation: ReaderNavigationRequest? = null,
    val footnoteText: String? = null,
    val imageInspect: ReaderImageInspect? = null,
    val passageMark: PassageMark? = null,
    val passageDraft: PassageDraftState? = null,
    val repin: RepinUiState? = null,
    val lookup: LookupState = LookupState(),
)

/**
 * Holds all reader state and side effects outside Readium's WebView so the
 * reader logic can be unit tested with fake repositories.
 */
class EpubReaderViewModel(
    private val bookId: String,
    private val initialAnnotationId: String?,
    private val preferencesStore: ReaderPreferencesStore,
    private val observeBookDetail: (String) -> Flow<BookDetail?>,
    private val observeAnnotations: (String) -> Flow<List<Annotation>>,
    private val observeTopics: () -> Flow<List<Topic>>,
    private val observeProgress: (String) -> Flow<ProgressState?>,
    private val getProgress: suspend (String) -> ProgressState?,
    private val saveProgress: suspend (bookId: String, locator: String, percent: Double) -> Unit,
    private val acceptRemote: suspend (String) -> Boolean,
    private val dismissRemote: suspend (String) -> Unit,
    private val saveAnnotation: suspend (AnnotationDraft) -> String,
    private val deleteAnnotationRow: suspend (String) -> Boolean,
    private val setPlacedState: suspend (String, PlacedState) -> Boolean,
    private val searchPublication: suspend (String) -> List<ReaderSearchResult> = { emptyList() },
    private val openBook: (String) -> Unit = {},
    private val closeBook: (String) -> Unit = {},
    private val scheduleSync: () -> Unit = {},
    private val initialOpenIntent: LookupIntent = LookupIntent.Continue,
    private val initialLookupLocator: String? = null,
    private val initialLookupPercent: Double? = null,
    private val reopenProgress: suspend (bookId: String, locator: String, percent: Double) -> Unit = { id, locator, percent ->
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
    /** The sentence the audiobook had reached, when the given place came from it. */
    private val heardSentence: (locator: String) -> HeardSentence? = { null },
    private val passageMarkStore: PassageMarkStore = PassageMarkStore.None,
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
    private val initialPassageMark: PassageMark? = passageMarkStore.read(bookId)
    private val _state =
        MutableStateFlow(
            EpubReaderUiState(
                bookId = bookId,
                preferences = preferencesStore.load(),
                passageMark = initialPassageMark,
            ),
        )
    val state: StateFlow<EpubReaderUiState> = _state.asStateFlow()

    private var contentJob: Job? = null
    private var progressJob: Job? = null
    private var searchJob: Job? = null
    private var nextNavigationId = 0L
    private var lastSavedLocator: String? = null
    private var lastSavedPercent: Double? = null
    private var lastKnownLocator: String? = null
    private var lastKnownPercent: Double = 0.0
    private val lookupSession = LookupSession()
    private var savedPlace: LookupPlace? = null
    private var savedReadingStatus: ReadingStatus = ReadingStatus.Unread
    private var savedFinishedAtMillis: Long? = null
    private var savedReopenPending: Boolean = false
    private var lookupJumpInFlight = false
    private var suppressNextLookupRestoreSave = false
    private var hasDirtyPosition = false

    init {
        openBook(bookId)
        observeContent()
        observeProgressChanges()
        computeStartPosition()
    }

    private fun observeContent() {
        contentJob?.cancel()
        contentJob =
            viewModelScope.launch {
                try {
                    combine(
                        observeBookDetail(bookId),
                        observeAnnotations(bookId),
                        observeTopics(),
                    ) { detail, annotations, topics -> Triple(detail, annotations, topics) }
                        .collect { (detail, annotations, topics) ->
                            val localPath =
                                detail
                                    ?.localFile
                                    ?.takeIf { it.state == LocalFileState.Done }
                                    ?.localPath
                                    ?.takeIf { it.isNotBlank() }
                            val missing = detail == null || localPath == null
                            _state.update { current ->
                                val placements = current.placements.toMutableMap()
                                val liveIds = annotations.map { it.id }.toSet()
                                placements.keys.retainAll(liveIds)
                                for (annotation in annotations) {
                                    if (annotation.placedState == PlacedState.NotPlaced) {
                                        placements[annotation.id] = PlacementState.Unplaced
                                    } else if (annotation.id !in placements) {
                                        placements[annotation.id] = PlacementState.Unknown
                                    }
                                }
                                val noteDraft =
                                    current.noteDraft?.let { draft ->
                                        draft.copy(suggestions = topicSuggestions(draft.content, topics))
                                    }
                                val editor =
                                    current.annotationEditor?.let { open ->
                                        open.copy(suggestions = topicSuggestions(open.content, topics))
                                    }
                                current.copy(
                                    loading = false,
                                    error = missing,
                                    bookTitle = detail?.book?.title.orEmpty(),
                                    bookAuthor = detail?.book?.author,
                                    bookLanguage = detail?.book?.language,
                                    localPath = localPath,
                                    audioEditionId =
                                        detail
                                            ?.editions
                                            ?.firstOrNull { it.type == BookType.Audiobook && it.hasFile && it.id != detail.book.id }
                                            ?.id,
                                    editions = detail?.editions.orEmpty(),
                                    annotations = annotations,
                                    topics = topics,
                                    placements = placements,
                                    noteDraft = noteDraft,
                                    annotationEditor = editor,
                                )
                            }
                        }
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    _state.update { it.copy(loading = false, error = true) }
                }
            }
    }

    private fun observeProgressChanges() {
        progressJob?.cancel()
        progressJob =
            viewModelScope.launch {
                try {
                    observeProgress(bookId).collect { progress ->
                        _state.update { current ->
                            current.copy(
                                remotePercent = progress?.remotePosition?.percent,
                                remoteLocator = progress?.remotePosition?.locator,
                                percent =
                                    if (current.currentHref == null && progress != null) {
                                        progress.percent
                                    } else {
                                        current.percent
                                    },
                            )
                        }
                    }
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    // The reader still works from the loaded publication.
                }
            }
    }

    private fun computeStartPosition() {
        viewModelScope.launch {
            val detail = runCatching { observeBookDetail(bookId).first() }.getOrNull()
            val annotations =
                runCatching { observeAnnotations(bookId).first() }
                    .getOrNull()
                    .orEmpty()
            val progress = runCatching { getProgress(bookId) }.getOrNull()
            val target = initialAnnotationId?.let { id -> annotations.firstOrNull { it.id == id } }
            val annotationCfi = target?.cfiRange?.takeIf { it.isNotBlank() }
            val intent =
                if (initialAnnotationId != null) {
                    LookupIntent.Lookup
                } else {
                    initialOpenIntent
                }
            val transientLocator = initialLookupLocator?.takeIf { it.isNotBlank() }
            val transientPercent =
                initialLookupPercent
                    ?.takeIf { it.isFinite() }
                    ?.coerceIn(0.0, 100.0)
            val lookupTransient =
                intent == LookupIntent.Lookup && (transientLocator != null || transientPercent != null)
            val locator =
                when {
                    annotationCfi != null -> annotationCfi
                    lookupTransient -> transientLocator
                    else -> progress?.locator?.takeIf { it.isNotBlank() }
                }
            val percent =
                when {
                    annotationCfi != null -> progress?.percent ?: 0.0
                    lookupTransient -> transientPercent ?: (progress?.percent ?: 0.0)
                    else -> progress?.percent ?: 0.0
                }
            val storedPlace =
                progress
                    ?.takeIf {
                        it.readingStatus != ReadingStatus.Unread &&
                            (it.locator.isNotBlank() || it.percent > 0.0)
                    }?.let { LookupPlace(locator = it.locator, percent = it.percent) }
            savedPlace = storedPlace
            savedReadingStatus = progress?.readingStatus ?: detail?.book?.readingStatus ?: ReadingStatus.Unread
            savedFinishedAtMillis = detail?.book?.finishedAtMillis
            savedReopenPending = progress?.reopenPending ?: false
            hasDirtyPosition = false
            if (lastKnownLocator == null && locator != null) {
                lastKnownLocator = locator
                lastKnownPercent = percent
            }
            val editionFinished =
                detail?.book?.readingStatus == ReadingStatus.Finished ||
                    progress?.readingStatus == ReadingStatus.Finished
            val workFinished =
                detail?.editions.orEmpty().any { it.readingStatus == ReadingStatus.Finished }
            lookupSession.open(
                LookupOpenRequest(
                    media = LookupMedia.Epub,
                    intent = intent,
                    savedPlace = storedPlace,
                    editionFinished = editionFinished,
                    workFinished = workFinished,
                ),
            )
            if (!lookupSession.state.isActive && storedPlace != null) {
                lookupSession.showResumeOffer(resumeOfferStore.hasOffer(bookId))
            }
            _state.update { current ->
                current.copy(
                    startPosition =
                        EpubStartPosition.Ready(
                            locator = locator,
                            percent = percent,
                            annotationId = initialAnnotationId,
                            quote = target?.selectedText,
                            contextBefore = target?.contextBefore,
                            contextAfter = target?.contextAfter,
                            heard = locator?.takeIf { annotationCfi == null }?.let(heardSentence),
                        ),
                    percent = if (current.currentHref == null) percent else current.percent,
                    lookup = lookupSession.state,
                )
            }
        }
    }

    override fun onCleared() {
        if (lookupSession.closeWithoutActing()) {
            resumeOfferStore.markOffer(bookId)
        }
        closeBook(bookId)
    }

    // Preferences

    fun updatePreferences(preferences: ReaderPreferences) {
        preferencesStore.save(preferences)
        _state.update { it.copy(preferences = preferences) }
    }

    fun setTheme(theme: ReaderTheme) = updatePreferences(state.value.preferences.copy(theme = theme))

    fun setPageMode(mode: ReaderPageMode) = updatePreferences(state.value.preferences.copy(pageMode = mode))

    fun setTypeface(typeface: ReaderTypeface) = updatePreferences(state.value.preferences.copy(typeface = typeface))

    fun stepFontSize(steps: Int) = updatePreferences(state.value.preferences.withFontSizeStep(steps))

    fun stepLineHeight(steps: Int) = updatePreferences(state.value.preferences.withLineHeightStep(steps))

    fun stepMargins(steps: Int) = updatePreferences(state.value.preferences.withMarginsStep(steps))

    fun setVolumeKeysTurnPages(enabled: Boolean) = updatePreferences(state.value.preferences.copy(volumeKeysTurnPages = enabled))

    // Reading position and remote offers

    fun onLocationChanged(
        locator: String?,
        percent: Double,
        href: String? = null,
        fromReadAloud: Boolean = false,
    ) {
        val clamped = percent.coerceIn(0.0, 100.0)
        val cfi = locator?.trim()?.takeIf { it.isNotEmpty() }
        val previousPercent = lastKnownPercent
        val place = cfi?.let { LookupPlace(locator = it, percent = clamped) }
        if (lookupSession.state.isActive && place != null) {
            lastKnownPercent = clamped
            lastKnownLocator = cfi
            _state.update { current ->
                current.copy(
                    currentHref = href ?: current.currentHref,
                    percent = clamped,
                )
            }
            if (fromReadAloud) return
            if (lookupSession.state.active?.status == LookupEntryStatus.Finished) return
            if (lookupJumpInFlight) {
                lookupJumpInFlight = false
                lookupSession.onJumpLanded(place)
                publishLookup()
                return
            }
            val direction =
                if (clamped < previousPercent) LookupPageTurn.Previous else LookupPageTurn.Next
            lookupSession.onPageTurn(direction, place)
            val stillActive = lookupSession.state.isActive
            if (!stillActive) {
                lastSavedLocator =
                    lookupSession.state.active
                        ?.savedPlace
                        ?.locator
                        ?: cfi
                lastSavedPercent = clamped
                savedPlace = savedPlace ?: place
                hasDirtyPosition = false
            }
            publishLookup()
            if (!stillActive) {
                // Auto-return landed on the saved place; nothing moved, so write nothing.
                return
            }
            return
        }
        lastKnownPercent = clamped
        if (cfi != null) lastKnownLocator = cfi
        _state.update { current ->
            current.copy(
                currentHref = href ?: current.currentHref,
                percent = clamped,
            )
        }
        if (cfi == null) return
        if (suppressNextLookupRestoreSave) {
            suppressNextLookupRestoreSave = false
            lastSavedLocator = cfi
            lastSavedPercent = clamped
            hasDirtyPosition = false
            return
        }
        if (cfi == lastSavedLocator && clamped == lastSavedPercent) return
        lastSavedLocator = cfi
        lastSavedPercent = clamped
        hasDirtyPosition = true
        savedPlace = LookupPlace(cfi, clamped)
        if (savedReadingStatus == ReadingStatus.Unread) {
            savedReadingStatus = ReadingStatus.Reading
        }
        viewModelScope.launch {
            persistPosition(cfi, clamped)
        }
    }

    /** Saves the last position even when it did not change, for pause and stop. */
    fun flushPosition() {
        if (!lookupSession.canSaveProgress()) return
        if (!hasDirtyPosition) return
        val cfi = lastKnownLocator ?: return
        val percent = lastKnownPercent
        lastSavedLocator = cfi
        lastSavedPercent = percent
        viewModelScope.launch {
            persistPosition(cfi, percent)
        }
    }

    private suspend fun persistPosition(
        locator: String,
        percent: Double,
        bypassLookupGate: Boolean = false,
    ) {
        if (!bypassLookupGate && !lookupSession.canSaveProgress()) return
        val saved =
            try {
                saveProgress(bookId, locator, percent)
                true
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                false
            }
        if (saved) {
            savedPlace = LookupPlace(locator = locator, percent = percent)
            if (lastKnownLocator == locator && lastKnownPercent == percent) {
                hasDirtyPosition = false
            }
            scheduleSync()
        }
    }

    // Lookup mode

    private fun publishLookup() {
        _state.update { it.copy(lookup = lookupSession.state) }
    }

    private fun currentLookupPlace(): LookupPlace? =
        lastKnownLocator?.let { LookupPlace(locator = it, percent = lastKnownPercent) }
            ?: savedPlace

    private fun beginJumpLookup(jump: LookupJump) {
        if (!lookupSession.state.isActive) {
            val pendingLocator = lastKnownLocator
            val pendingPercent = lastKnownPercent
            val place =
                savedPlace
                    ?: pendingLocator?.let { LookupPlace(locator = it, percent = pendingPercent) }
            if (pendingLocator != null &&
                (pendingLocator != lastSavedLocator || pendingPercent != lastSavedPercent)
            ) {
                // Flush pending reading progress before entering lookup on a started book.
                val flushLocator = pendingLocator
                val flushPercent = pendingPercent
                lastSavedLocator = flushLocator
                lastSavedPercent = flushPercent
                if (savedReadingStatus == ReadingStatus.Unread) {
                    savedReadingStatus = ReadingStatus.Reading
                }
                viewModelScope.launch {
                    persistPosition(flushLocator, flushPercent, bypassLookupGate = true)
                }
            }
            lookupSession.onJump(jump, LookupMedia.Epub, savedPlace = place)
            if (lookupSession.state.isActive) lookupJumpInFlight = true
        } else {
            lookupJumpInFlight = true
        }
        publishLookup()
    }

    /** Called before Readium follows an internal chapter link. */
    fun onInternalLinkFollowed() {
        beginJumpLookup(LookupJump.InternalLink)
    }

    fun goBackLookup() {
        val effect = lookupSession.goBack()
        if (effect is LookupEffect.Closed) {
            if (effect.recordResumeOffer) resumeOfferStore.markOffer(bookId)
            lookupJumpInFlight = false
            hasDirtyPosition = false
            publishLookup()
            val place = effect.restore ?: return
            lastSavedLocator = place.locator
            lastSavedPercent = place.percent
            lastKnownLocator = place.locator
            lastKnownPercent = place.percent
            suppressNextLookupRestoreSave = true
            requestNavigation { id ->
                ReaderNavigationRequest(
                    id = id,
                    locatorString = place.locator.takeIf { it.isNotBlank() },
                    percent = place.percent,
                )
            }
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
            lastSavedLocator = place.locator
            lastSavedPercent = place.percent
            savedPlace = place
            if (savedReadingStatus == ReadingStatus.Unread) {
                savedReadingStatus = ReadingStatus.Reading
            }
            hasDirtyPosition = true
            publishLookup()
            viewModelScope.launch { persistPosition(place.locator, place.percent) }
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
            lastSavedLocator = locator
            lastSavedPercent = percent
            if (place != null) {
                lastKnownLocator = place.locator
                lastKnownPercent = place.percent
            } else {
                lastKnownLocator = null
                lastKnownPercent = 0.0
            }
            savedPlace = place
            savedReadingStatus = status
            savedFinishedAtMillis = effect.finishedAtMillis
            savedReopenPending = effect.reopenPending
            hasDirtyPosition = false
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
            requestNavigation { id ->
                ReaderNavigationRequest(
                    id = id,
                    locatorString = place?.locator?.takeIf { it.isNotBlank() },
                    percent = percent,
                )
            }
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
            lastSavedLocator = place.locator
            lastSavedPercent = place.percent
            savedPlace = place
            savedReadingStatus = ReadingStatus.Reading
            savedFinishedAtMillis = null
            savedReopenPending = true
            hasDirtyPosition = false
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

    fun jumpToRemoteOffer() {
        if (lookupSession.state.isActive) return
        val remoteLocator = state.value.remoteLocator
        val percent = state.value.remotePercent ?: return
        viewModelScope.launch {
            val accepted =
                try {
                    acceptRemote(bookId)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    false
                }
            if (!accepted) return@launch
            scheduleSync()
            _state.update { current ->
                current.copy(
                    remotePercent = null,
                    remoteLocator = null,
                    navigation =
                        ReaderNavigationRequest(
                            id = ++nextNavigationId,
                            locatorString = remoteLocator?.takeIf { it.isNotBlank() },
                            percent = percent,
                        ),
                )
            }
        }
    }

    fun dismissRemoteOffer() {
        _state.update { it.copy(remotePercent = null, remoteLocator = null) }
        viewModelScope.launch {
            try {
                dismissRemote(bookId)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                // A failed dismiss leaves the local offer for the next sync.
            }
        }
    }

    fun navigationHandled(id: Long) {
        _state.update { current ->
            if (current.navigation?.id == id) current.copy(navigation = null) else current
        }
    }

    private fun requestNavigation(build: (Long) -> ReaderNavigationRequest) {
        _state.update { current ->
            current.copy(
                navigation = build(++nextNavigationId),
                sheet = ReaderSheet.None,
                chromeVisible = false,
            )
        }
    }

    // Table of contents and search

    fun setTableOfContents(entries: List<EpubTocEntry>) {
        _state.update { it.copy(toc = entries) }
    }

    fun openTocEntry(entry: EpubTocEntry) {
        beginJumpLookup(LookupJump.Toc)
        requestNavigation { id ->
            ReaderNavigationRequest(
                id = id,
                href = entry.href,
                locator = entry.locator,
            )
        }
    }

    fun openSheet(sheet: ReaderSheet) {
        _state.update { it.copy(sheet = sheet, chromeVisible = true) }
    }

    fun closeSheet() {
        _state.update { it.copy(sheet = ReaderSheet.None) }
    }

    fun updateSearchQuery(query: String) {
        _state.update { it.copy(search = it.search.copy(query = query)) }
    }

    fun submitSearch() {
        val query =
            state.value.search.query
                .trim()
        searchJob?.cancel()
        if (query.isEmpty()) {
            _state.update { it.copy(search = ReaderSearchState(query = it.search.query)) }
            return
        }
        _state.update { current ->
            current.copy(
                search =
                    current.search.copy(
                        searching = true,
                        searched = false,
                        failed = false,
                        results = emptyList(),
                    ),
            )
        }
        searchJob =
            viewModelScope.launch {
                val outcome =
                    try {
                        Result.success(searchPublication(query))
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (error: Throwable) {
                        Result.failure(error)
                    }
                _state.update { current ->
                    if (current.search.query.trim() != query) {
                        current
                    } else {
                        outcome.fold(
                            onSuccess = { results ->
                                current.copy(
                                    search =
                                        current.search.copy(
                                            searching = false,
                                            searched = true,
                                            failed = false,
                                            results = results,
                                        ),
                                )
                            },
                            onFailure = {
                                current.copy(
                                    search =
                                        current.search.copy(
                                            searching = false,
                                            searched = true,
                                            failed = true,
                                            results = emptyList(),
                                        ),
                                )
                            },
                        )
                    }
                }
            }
    }

    fun openSearchResult(result: ReaderSearchResult) {
        beginJumpLookup(LookupJump.Search)
        requestNavigation { id ->
            ReaderNavigationRequest(
                id = id,
                href = result.locator.href.toString(),
                locator = result.locator,
            )
        }
    }

    // Chrome

    fun toggleChrome() {
        _state.update { current ->
            if (current.sheet != ReaderSheet.None ||
                current.selection != null ||
                current.noteDraft != null ||
                current.annotationEditor != null ||
                current.imageInspect != null ||
                current.footnoteText != null
            ) {
                current
            } else {
                current.copy(chromeVisible = !current.chromeVisible)
            }
        }
    }

    fun hideChrome() {
        _state.update { it.copy(chromeVisible = false) }
    }

    // Selection and highlights

    fun onSelectionCaptured(selection: ReaderSelection) {
        _state.update { current ->
            if (current.savingSelection || current.noteDraft != null) {
                current
            } else {
                current.copy(
                    selection = selection,
                    selectionMoving = false,
                    selectionSaveFailed = false,
                    annotationEditor = null,
                    sheet = ReaderSheet.None,
                    chromeVisible = false,
                )
            }
        }
    }

    /** The words are changing under a finger; the popup waits until they rest. */
    fun onSelectionMoving() {
        _state.update { current ->
            if (current.selection == null || current.savingSelection || current.noteDraft != null) {
                current
            } else {
                current.copy(selectionMoving = true)
            }
        }
    }

    /** The page has no selected words any more. A note or a save under way keeps its own copy. */
    fun onSelectionLost() {
        _state.update { current ->
            if (current.savingSelection || current.noteDraft != null) {
                current
            } else {
                current.copy(selection = null, selectionMoving = false, selectionSaveFailed = false)
            }
        }
    }

    fun selectPen(pen: HighlightPen) {
        _state.update { current ->
            current.copy(
                selectionPen = pen,
                noteDraft = current.noteDraft?.copy(pen = pen, failed = false),
            )
        }
    }

    fun saveHighlight(pen: HighlightPen = state.value.selectionPen) {
        saveSelection(kind = AnnotationKind.Note, pen = pen, content = "")
    }

    fun savePassage(pen: HighlightPen = state.value.selectionPen) {
        saveSelection(kind = AnnotationKind.Passage, pen = pen, content = "")
    }

    private fun saveSelection(
        kind: AnnotationKind,
        pen: HighlightPen,
        content: String,
    ) {
        val current = state.value
        val selection = current.selection ?: return
        if (current.savingSelection) return
        _state.update { it.copy(savingSelection = true, selectionSaveFailed = false, selectionPen = pen) }
        viewModelScope.launch {
            val draft =
                AnnotationDraft(
                    bookId = bookId,
                    kind = kind,
                    selectedText = selection.text,
                    content = content,
                    highlightColour = pen.wireName,
                    cfiRange = selection.cfi,
                    sourceAnchorKind = EPUB_CFI_ANCHOR,
                    sourceAnchorValue = null,
                    contextBefore = selection.before,
                    contextAfter = selection.after,
                    passageTitle = selection.passageTitle ?: selection.chapterTitle,
                    topicIds = linkedTopicIds(content, state.value.topics),
                )
            val saved =
                try {
                    saveAnnotation(draft)
                    true
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    false
                }
            if (saved) {
                scheduleSync()
                _state.update { latest ->
                    if (latest.selection == selection) {
                        latest.copy(
                            selection = null,
                            noteDraft = null,
                            savingSelection = false,
                        )
                    } else {
                        latest.copy(savingSelection = false)
                    }
                }
            } else {
                _state.update { it.copy(savingSelection = false, selectionSaveFailed = true) }
            }
        }
    }

    fun dismissSelection() {
        if (state.value.savingSelection) return
        _state.update {
            it.copy(
                selection = null,
                selectionMoving = false,
                selectionSaveFailed = false,
                noteDraft = null,
                savingSelection = false,
            )
        }
    }

    fun beginNoteFromSelection() {
        val current = state.value
        val selection = current.selection ?: return
        val pen = current.selectionPen
        val content =
            current.unsavedNote
                ?.takeIf { it.anchor == selection.cfi }
                ?.content
                .orEmpty()
        _state.update {
            it.copy(
                noteDraft =
                    ReaderNoteDraft(
                        selection = selection,
                        content = content,
                        pen = pen,
                        suggestions = topicSuggestions(content, current.topics),
                        saving = false,
                        failed = false,
                    ),
            )
        }
    }

    fun updateNoteDraft(content: String) {
        _state.update { current ->
            val draft = current.noteDraft ?: return@update current
            current.copy(
                noteDraft =
                    draft.copy(
                        content = content,
                        suggestions = topicSuggestions(content, current.topics),
                        failed = false,
                    ),
            )
        }
    }

    fun applyNoteTopicSuggestion(suggestion: TopicSuggestion) {
        val draft = state.value.noteDraft ?: return
        val updated = insertTopicMention(draft.content, suggestion.name)
        updateNoteDraft(updated)
    }

    fun saveNoteDraft() {
        val current = state.value
        val draft = current.noteDraft ?: return
        if (draft.saving) return
        _state.update { it.copy(noteDraft = draft.copy(saving = true, failed = false)) }
        viewModelScope.launch {
            val annotation =
                AnnotationDraft(
                    bookId = bookId,
                    kind = AnnotationKind.Note,
                    selectedText = draft.selection.text,
                    content = draft.content,
                    highlightColour = draft.pen.wireName,
                    cfiRange = draft.selection.cfi,
                    sourceAnchorKind = EPUB_CFI_ANCHOR,
                    sourceAnchorValue = null,
                    contextBefore = draft.selection.before,
                    contextAfter = draft.selection.after,
                    passageTitle = draft.selection.passageTitle ?: draft.selection.chapterTitle,
                    topicIds = linkedTopicIds(draft.content, state.value.topics),
                )
            val saved =
                try {
                    saveAnnotation(annotation)
                    true
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    false
                }
            if (saved) {
                scheduleSync()
                _state.update { latest ->
                    latest.copy(
                        selection = null,
                        noteDraft = null,
                        unsavedNote = null,
                        savingSelection = false,
                    )
                }
            } else {
                _state.update { latest ->
                    latest.copy(
                        noteDraft = latest.noteDraft?.copy(saving = false, failed = true),
                    )
                }
            }
        }
    }

    /** Closes the note and goes back to the selected words. Typed words wait for the next try. */
    fun cancelNoteDraft() {
        _state.update { current ->
            val draft = current.noteDraft ?: return@update current
            if (draft.saving) return@update current
            current.copy(
                noteDraft = null,
                unsavedNote =
                    draft.content
                        .takeIf { it.isNotBlank() }
                        ?.let { UnsavedNote(draft.selection.cfi, it) },
            )
        }
    }

    // Existing annotation editor

    fun openAnnotationEditor(id: String) {
        val current = state.value
        val annotation = current.annotations.firstOrNull { it.id == id } ?: return
        val editor =
            ReaderAnnotationEditor(
                id = annotation.id,
                kind = annotation.kind,
                quote = annotation.selectedText?.takeIf { it.isNotBlank() },
                content = annotation.content,
                pen = HighlightPen.fromWire(annotation.highlightColour),
                suggestions = topicSuggestions(annotation.content, current.topics),
            )
        _state.update {
            it.copy(
                annotationEditor = editor,
                selection = null,
                noteDraft = null,
                sheet = ReaderSheet.None,
                chromeVisible = false,
            )
        }
    }

    fun updateAnnotationEditorContent(content: String) {
        _state.update { current ->
            val editor = current.annotationEditor ?: return@update current
            current.copy(
                annotationEditor =
                    editor.copy(
                        content = content,
                        suggestions = topicSuggestions(content, current.topics),
                        failed = false,
                    ),
            )
        }
    }

    fun updateAnnotationEditorColour(pen: HighlightPen) {
        _state.update { current ->
            val editor = current.annotationEditor ?: return@update current
            current.copy(annotationEditor = editor.copy(pen = pen, failed = false))
        }
    }

    fun applyAnnotationEditorTopicSuggestion(suggestion: TopicSuggestion) {
        val editor = state.value.annotationEditor ?: return
        updateAnnotationEditorContent(insertTopicMention(editor.content, suggestion.name))
    }

    fun recolorAnnotation(
        id: String,
        pen: HighlightPen,
    ) {
        val current = state.value
        val annotation = current.annotations.firstOrNull { it.id == id } ?: return
        val draft = annotation.toDraft(colour = pen.wireName)
        _state.update { latest ->
            latest.copy(
                annotationEditor =
                    latest.annotationEditor
                        ?.takeIf { it.id == id }
                        ?.copy(pen = pen, failed = false),
            )
        }
        viewModelScope.launch {
            val saved =
                try {
                    saveAnnotation(draft)
                    true
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    false
                }
            if (saved) {
                scheduleSync()
            } else {
                _state.update { latest ->
                    latest.copy(
                        annotationEditor =
                            latest.annotationEditor
                                ?.takeIf { it.id == id }
                                ?.copy(failed = true),
                    )
                }
            }
        }
    }

    fun saveAnnotationEditor() {
        val current = state.value
        val editor = current.annotationEditor ?: return
        val annotation = current.annotations.firstOrNull { it.id == editor.id } ?: return
        if (editor.saving) return
        _state.update { it.copy(annotationEditor = editor.copy(saving = true, failed = false)) }
        val keepExistingLinks = editor.content == annotation.content
        val linked =
            if (keepExistingLinks) {
                annotation.topicIds
            } else {
                linkedTopicIds(editor.content, current.topics)
            }
        val draft =
            annotation.toDraft(
                colour = editor.pen.wireName,
                content = editor.content,
                topicIds = linked,
            )
        viewModelScope.launch {
            val saved =
                try {
                    saveAnnotation(draft)
                    true
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    false
                }
            if (saved) {
                scheduleSync()
                _state.update { latest ->
                    if (latest.annotationEditor?.id == editor.id) {
                        latest.copy(annotationEditor = null)
                    } else {
                        latest
                    }
                }
            } else {
                _state.update { latest ->
                    latest.copy(
                        annotationEditor =
                            latest.annotationEditor
                                ?.takeIf { it.id == editor.id }
                                ?.copy(saving = false, failed = true),
                    )
                }
            }
        }
    }

    fun deleteAnnotationEditor() {
        val editor = state.value.annotationEditor ?: return
        deleteAnnotationById(editor.id)
    }

    fun deleteAnnotation(id: String) {
        deleteAnnotationById(id)
    }

    private fun deleteAnnotationById(id: String) {
        viewModelScope.launch {
            val deleted =
                try {
                    deleteAnnotationRow(id)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    false
                }
            if (deleted) {
                scheduleSync()
                _state.update { current ->
                    current.copy(
                        annotationEditor =
                            if (current.annotationEditor?.id == id) {
                                null
                            } else {
                                current.annotationEditor
                            },
                        placements = current.placements - id,
                    )
                }
            } else {
                _state.update { current ->
                    current.copy(
                        annotationEditor =
                            current.annotationEditor
                                ?.takeIf { it.id == id }
                                ?.copy(saving = false, failed = true),
                    )
                }
            }
        }
    }

    fun dismissAnnotationEditor() {
        if (state.value.annotationEditor?.saving == true) return
        _state.update { it.copy(annotationEditor = null) }
    }

    // Placement tracking keeps unplaced highlights visible in the list.

    fun applyPlacementResults(
        placedIds: Set<String>,
        unplacedIds: Set<String>,
    ) {
        val current = state.value
        val placements = current.placements.toMutableMap()
        placedIds.forEach { id -> placements[id] = PlacementState.Placed }
        unplacedIds.forEach { id -> placements[id] = PlacementState.Unplaced }
        _state.update { it.copy(placements = placements) }
        if (unplacedIds.isNotEmpty()) {
            viewModelScope.launch {
                for (id in unplacedIds) {
                    val annotation = state.value.annotations.firstOrNull { it.id == id } ?: continue
                    if (annotation.placedState == PlacedState.NotPlaced) continue
                    try {
                        setPlacedState(id, PlacedState.NotPlaced)
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (_: Throwable) {
                        // Placement is local metadata; the note stays visible either way.
                    }
                }
            }
        }
    }

    fun jumpToAnnotation(id: String) {
        val current = state.value
        val annotation = current.annotations.firstOrNull { it.id == id } ?: return
        val cfi = annotation.cfiRange?.takeIf { it.isNotBlank() }
        val unplaced =
            current.placements[id] == PlacementState.Unplaced ||
                annotation.placedState == PlacedState.NotPlaced
        if (unplaced || cfi == null) {
            openAnnotationEditor(id)
            return
        }
        beginJumpLookup(LookupJump.Note)
        requestNavigation { navId ->
            ReaderNavigationRequest(
                id = navId,
                locatorString = cfi,
                quoteText = annotation.selectedText,
                quoteBefore = annotation.contextBefore,
                quoteAfter = annotation.contextAfter,
            )
        }
    }

    // Footnote and image overlays

    fun showFootnote(text: String) {
        _state.update {
            it.copy(
                footnoteText = text,
                sheet = ReaderSheet.None,
                selection = null,
                noteDraft = null,
                chromeVisible = false,
            )
        }
    }

    fun dismissFootnote() {
        _state.update { it.copy(footnoteText = null) }
    }

    fun onOpenFailed() {
        _state.update { it.copy(loading = false, error = true) }
    }

    fun updateImageBytes(bytes: ByteArray?) {
        _state.update { current ->
            val image = current.imageInspect ?: return@update current
            current.copy(
                imageInspect =
                    ReaderImageInspect(
                        title = image.title,
                        caption = image.caption,
                        imageBytes = bytes,
                    ),
            )
        }
    }

    fun showImage(image: ReaderImageInspect) {
        _state.update {
            it.copy(
                imageInspect = image,
                sheet = ReaderSheet.None,
                selection = null,
                noteDraft = null,
                chromeVisible = false,
            )
        }
    }

    fun dismissImage() {
        _state.update { it.copy(imageInspect = null) }
    }

    // Re-pin: a stale highlight or passage gets a new place from a new selection.

    /** Leaves the notes list and asks the reader to select the text again. */
    fun beginRepin(id: String) {
        val annotation = state.value.annotations.firstOrNull { it.id == id } ?: return
        _state.update { current ->
            current.copy(
                repin =
                    RepinUiState(
                        annotationId = id,
                        isPassage = annotation.kind == AnnotationKind.Passage,
                    ),
                selection = null,
                noteDraft = null,
                annotationEditor = null,
                savingSelection = false,
                sheet = ReaderSheet.None,
                chromeVisible = false,
            )
        }
    }

    fun cancelRepin() {
        if (state.value.repin?.saving == true) return
        _state.update {
            it.copy(
                repin = null,
                selection = null,
                noteDraft = null,
                savingSelection = false,
            )
        }
    }

    fun saveRepinFromSelection() {
        val current = state.value
        val repin = current.repin ?: return
        if (repin.saving) return
        val selection = current.selection ?: return
        val ends = cfiPointEnds(selection.cfi) ?: return
        _state.update { it.copy(repin = repin.copy(saving = true, failed = false)) }
        viewModelScope.launch {
            val saved =
                try {
                    repinAnnotation(
                        repin.annotationId,
                        EPUB_CFI_ANCHOR,
                        ends.first,
                        selection.cfi,
                        if (repin.isPassage) ends.second else null,
                        selection.text,
                        selection.before,
                        selection.after,
                        selection.passageTitle ?: selection.chapterTitle,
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
                        latest.copy(
                            repin = null,
                            selection = null,
                            savingSelection = false,
                            placements = latest.placements + (repin.annotationId to PlacementState.Placed),
                        )
                    } else {
                        latest.copy(selection = null, savingSelection = false)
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

    /** Uses the open selection as one end of a passage. */
    fun markPassageFromSelection() {
        val selection = state.value.selection ?: return
        val ends = cfiPointEnds(selection.cfi) ?: return
        val mark =
            PassageMark(
                format = PassageMark.FORMAT_EPUB,
                start = ends.first,
                end = ends.second,
                excerpt = passageExcerpt(selection.text),
                label = selection.chapterTitle ?: selection.passageTitle,
            )
        discardSelectionForPassage()
        takePassageMark(mark)
    }

    private fun discardSelectionForPassage() {
        _state.update { current ->
            current.copy(selection = null, noteDraft = null, savingSelection = false)
        }
    }

    private fun takePassageMark(mark: PassageMark) {
        val first = state.value.passageMark
        if (first == null || first.format != mark.format) {
            _state.update { it.copy(passageMark = mark, passageDraft = null) }
            passageMarkStore.write(bookId, mark)
            return
        }
        val draft = buildEpubPassageDraft(first, mark)
        if (draft == null) {
            _state.update { it.copy(passageMark = mark) }
            passageMarkStore.write(bookId, mark)
            return
        }
        _state.update { it.copy(passageMark = first, passageDraft = draft) }
    }

    private fun buildEpubPassageDraft(
        a: PassageMark,
        b: PassageMark,
    ): PassageDraftState? {
        val ends = orderedPassageEnds(a, b) ?: return null
        val startMark = if (compareCfi(a.start, b.start) <= 0) a else b
        val endMark = if (compareCfi(a.end, b.end) >= 0) a else b
        val orderedMarks = listOf(startMark, endMark)
        val excerpts =
            orderedMarks
                .map { it.excerpt.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
        val selectedText = excerpts.joinToString(" … ").takeIf { it.isNotBlank() }
        val title =
            startMark.label?.takeIf { it.isNotBlank() }
                ?: endMark.label?.takeIf { it.isNotBlank() }
                ?: selectedText?.let { passageExcerpt(it, 48) }
                ?: ""
        return PassageDraftState(
            format = PassageMark.FORMAT_EPUB,
            anchorKind = EPUB_CFI_ANCHOR,
            start = ends.first,
            end = ends.second,
            title = title,
            opening = startMark.excerpt.ifBlank { ends.first },
            closing = endMark.excerpt.ifBlank { ends.second },
            selectedText = selectedText,
        )
    }

    fun goToPassageMark() {
        val mark = state.value.passageMark ?: return
        beginJumpLookup(LookupJump.Highlight)
        requestNavigation { navId ->
            ReaderNavigationRequest(
                id = navId,
                locatorString = mark.start,
                quoteText = mark.excerpt.takeIf { it.isNotBlank() },
            )
        }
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
        val topicIds = (draft.selectedTopicIds + linkedTopicIds(draft.note, current.topics)).distinct()
        val annotation =
            AnnotationDraft(
                bookId = bookId,
                kind = AnnotationKind.Passage,
                selectedText = draft.selectedText,
                content = draft.note.trim(),
                highlightColour = current.selectionPen.wireName,
                cfiRange = cfiRangeFromEnds(draft.start, draft.end),
                sourceAnchorKind = EPUB_CFI_ANCHOR,
                sourceAnchorValue = draft.start,
                contextBefore = null,
                contextAfter = null,
                passageTitle = title,
                passageEnd = draft.end,
                topicIds = topicIds,
            )
        viewModelScope.launch {
            val saved =
                try {
                    saveAnnotation(annotation)
                    true
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    false
                }
            if (saved) {
                scheduleSync()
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

    private fun Annotation.toDraft(
        colour: String? = highlightColour,
        content: String = this.content,
        topicIds: List<String> = this.topicIds,
    ): AnnotationDraft =
        AnnotationDraft(
            id = id,
            bookId = bookId,
            kind = kind,
            selectedText = selectedText,
            content = content,
            highlightColour = colour,
            cfiRange = cfiRange,
            sourceAnchorKind = sourceAnchorKind,
            sourceAnchorValue = sourceAnchorValue,
            contextBefore = contextBefore,
            contextAfter = contextAfter,
            passageTitle = passageTitle,
            passageEnd = passageEnd,
            topicIds = topicIds,
        )

    private fun linkedTopicIds(
        content: String,
        topics: List<Topic>,
    ): List<String> {
        if (content.isBlank() || topics.isEmpty()) return emptyList()
        val mentioned =
            parseTopicMentions(content)
                .mapNotNull { it.topicName }
                .map(::topicNameKey)
                .toSet()
        if (mentioned.isEmpty()) return emptyList()
        return topics.filter { topicNameKey(it.name) in mentioned }.map { it.id }.distinct()
    }

    companion object {
        const val EPUB_CFI_ANCHOR = "epub_cfi"

        /**
         * Suggests known topics for the unfinished `[[` mention at the end of
         * [content]. Prefix matches come first, then alphabetical.
         */
        fun topicSuggestions(
            content: String,
            topics: List<Topic>,
            limit: Int = 5,
        ): List<TopicSuggestion> {
            val open = content.lastIndexOf("[[")
            if (open < 0) return emptyList()
            val close = content.lastIndexOf("]]")
            if (close > open) return emptyList()
            val fragment = content.substring(open + 2)
            if (fragment.contains('\n') || fragment.contains(']') || fragment.contains('[')) return emptyList()
            val query = topicNameKey(fragment)
            return topics
                .sortedWith(
                    compareBy<Topic>(
                        { if (topicNameKey(it.name).startsWith(query)) 0 else 1 },
                        { topicNameKey(it.name) },
                    ),
                ).filter { query.isEmpty() || topicNameKey(it.name).contains(query) }
                .take(limit)
                .map { TopicSuggestion(it.id, it.name) }
        }

        /** Replaces the unfinished `[[...` token at the end with `[[Name]] `. */
        fun insertTopicMention(
            content: String,
            topicName: String,
        ): String {
            val open = content.lastIndexOf("[[")
            if (open < 0) return content
            val close = content.lastIndexOf("]]")
            if (close > open) return content
            return content.substring(0, open) + "[[$topicName]] "
        }
    }
}
