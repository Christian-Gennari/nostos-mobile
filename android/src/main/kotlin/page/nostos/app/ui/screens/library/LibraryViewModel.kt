package page.nostos.app.ui.screens.library

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import page.nostos.app.data.LibraryChoices
import page.nostos.app.data.LibraryChoicesStore
import page.nostos.app.data.LibraryView
import page.nostos.shared.repository.Book
import page.nostos.shared.repository.BookPatch
import page.nostos.shared.repository.BookSummary
import page.nostos.shared.repository.BookType
import page.nostos.shared.repository.Collection
import page.nostos.shared.repository.LibraryCounts
import page.nostos.shared.repository.LibraryFilter
import page.nostos.shared.repository.LibrarySort
import page.nostos.shared.repository.LibraryWriteFailure
import page.nostos.shared.repository.LibraryWriteKind
import page.nostos.shared.repository.LibraryWriteResult
import page.nostos.shared.repository.ReadingStatus
import java.util.Locale

/** One collection in tree order, with its nesting depth. */
data class CollectionNode(
    val id: String,
    val name: String,
    val parentId: String?,
    val depth: Int,
)

/** One edition shown in the "finish the other editions too" question. */
data class EditionPromptItem(
    val id: String,
    val type: BookType,
    val format: String?,
    val edition: String?,
    val published: String?,
)

/** The web's question when finishing one edition of a work with other unfinished editions. */
data class FinishEditionsPromptState(
    val bookId: String,
    val bookTitle: String,
    val otherEditions: List<EditionPromptItem>,
)

/** The quick-actions sheet for one book. */
data class QuickActionsState(
    val book: BookSummary,
    val collectionIds: Set<String> = emptySet(),
)

/** The collections membership picker for one book. */
data class BookCollectionsState(
    val bookId: String,
    val title: String,
    val selectedIds: Set<String> = emptySet(),
)

/** Which collection name field is open. */
sealed interface CollectionEditorMode {
    /** Adding a collection at the top level or inside [parentId]. */
    data class Create(
        val parentId: String?,
        val parentName: String?,
    ) : CollectionEditorMode

    /** Renaming one collection. */
    data class Rename(
        val collectionId: String,
        val originalName: String,
    ) : CollectionEditorMode
}

/** Why a collection name cannot be saved. */
sealed interface CollectionFormError {
    data object NameRequired : CollectionFormError

    data class NameTaken(
        val name: String,
    ) : CollectionFormError

    data class Failed(
        val message: String?,
    ) : CollectionFormError
}

/** A refused queued write shown as a danger notice until dismissed. */
data class LibraryFailureNotice(
    val kind: LibraryWriteKind,
    val entityId: String,
    val name: String?,
    val message: String?,
    val failedAtMillis: Long,
)

/** The open create or rename collection field and its validation message. */
data class CollectionEditorState(
    val mode: CollectionEditorMode,
    val name: String = "",
    val error: CollectionFormError? = null,
)

/** One destination shown by the move-collection picker; a null id is the top level. */
data class CollectionMoveDestination(
    val id: String?,
    val name: String,
    val depth: Int,
)

/** The open move-collection picker. */
data class CollectionMoveState(
    val collectionId: String,
    val name: String,
    val currentParentId: String?,
    val destinations: List<CollectionMoveDestination>,
)

/** A refused collection change shown inside the collections sheet. */
sealed interface CollectionError {
    data object HasChildren : CollectionError

    data object Cycle : CollectionError

    data object ParentMissing : CollectionError

    data class NameTaken(
        val name: String,
    ) : CollectionError

    data class Failed(
        val message: String?,
    ) : CollectionError
}

/** A modal question owned by the Library screen. */
sealed interface LibraryDialogState {
    /** Deleting one book, with the book's title for the question. */
    data class DeleteBook(
        val bookId: String,
        val title: String,
    ) : LibraryDialogState

    /** Deleting the books ticked in Select mode. */
    data class DeleteSelection(
        val bookIds: List<String>,
    ) : LibraryDialogState

    /** Deleting one collection; its books stay in the library. */
    data class DeleteCollection(
        val collectionId: String,
        val name: String,
        val bookCount: Int,
    ) : LibraryDialogState
}

private data class LibraryOverlay(
    val selecting: Boolean = false,
    val selectedIds: Set<String> = emptySet(),
    val quickActionsBookId: String? = null,
    val bookCollectionsBookId: String? = null,
    val finishPrompt: FinishEditionsPromptState? = null,
    val dialog: LibraryDialogState? = null,
    val collectionsSheetOpen: Boolean = false,
    val collectionEditor: CollectionEditorState? = null,
    val collectionMove: CollectionMoveState? = null,
    val collectionError: CollectionError? = null,
    val fileAddFailed: Boolean = false,
)

private data class LibraryFeatures(
    val canEditBooks: Boolean,
    val canDeleteBooks: Boolean,
    val canManageCollections: Boolean,
)

private data class LibraryAux(
    val hasError: Boolean,
    val showLoading: Boolean,
    val showOptions: Boolean,
    val features: LibraryFeatures,
    val overlay: LibraryOverlay,
)

/** One immutable state for the Library screen. */
data class LibraryUiState(
    val loaded: Boolean = false,
    val loading: Boolean = false,
    val error: Boolean = false,
    val books: List<BookSummary> = emptyList(),
    val totalCount: Int = 0,
    val collections: List<CollectionNode> = emptyList(),
    val view: LibraryView = LibraryView.Grid,
    val sort: LibrarySort = LibrarySort.Recent,
    val filter: LibraryFilter = LibraryFilter(),
    val query: String = "",
    val optionsOpen: Boolean = false,
    val selectedCollection: CollectionNode? = null,
    val counts: LibraryCounts = LibraryCounts(),
    val canEditBooks: Boolean = true,
    val canDeleteBooks: Boolean = true,
    val canManageCollections: Boolean = true,
    val quickActions: QuickActionsState? = null,
    val bookCollections: BookCollectionsState? = null,
    val finishPrompt: FinishEditionsPromptState? = null,
    val selecting: Boolean = false,
    val selectedIds: Set<String> = emptySet(),
    val dialog: LibraryDialogState? = null,
    val collectionsSheetOpen: Boolean = false,
    val collectionEditor: CollectionEditorState? = null,
    val collectionMove: CollectionMoveState? = null,
    val collectionError: CollectionError? = null,
    val failures: List<LibraryFailureNotice> = emptyList(),
    /** The chosen file could not be read or stored. */
    val fileAddFailed: Boolean = false,
) {
    val hasAnyBooks: Boolean get() = totalCount > 0
    val hasActiveFilters: Boolean
        get() =
            filter.collectionId != null ||
                filter.type != null ||
                filter.status != null ||
                filter.downloaded != null ||
                filter.favourites != null ||
                filter.unsorted != null ||
                filter.format != null
    val selectedBooks: List<BookSummary>
        get() = books.filter { it.id in selectedIds }
}

private data class LibraryData(
    val books: List<BookSummary>,
    val totalCount: Int,
    val collections: List<Collection>,
    val counts: LibraryCounts,
    val failures: List<LibraryFailureNotice>,
)

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModel(
    private val observeLibrary: (LibraryFilter, LibrarySort) -> Flow<List<BookSummary>>,
    private val observeCollections: () -> Flow<List<Collection>>,
    private val observeBookCount: () -> Flow<Int>,
    private val observeCounts: () -> Flow<LibraryCounts> = { flowOf(LibraryCounts()) },
    private val choicesStore: LibraryChoicesStore,
    private val savedState: SavedStateHandle,
    private val onSync: () -> Unit = {},
    private val onDownloadCollection: (String) -> Unit = {},
    private val onRemoveCollectionDownloads: (String) -> Unit = {},
    private val observeCanEditBooks: () -> Flow<Boolean> = { flowOf(true) },
    private val observeCanDeleteBooks: () -> Flow<Boolean> = { flowOf(true) },
    private val observeCanManageCollections: () -> Flow<Boolean> = { flowOf(true) },
    private val observeBookCollectionIds: (String) -> Flow<List<String>> = { flowOf(emptyList()) },
    private val editBook: suspend (String, BookPatch) -> Unit = { _, _ -> },
    private val setBookCollections: suspend (String, List<String>) -> Unit = { _, _ -> },
    private val applyReadingStatus: suspend (String, ReadingStatus) -> Unit = { _, _ -> },
    private val applyReadingStatusForWork: suspend (String, ReadingStatus) -> Unit = { _, _ -> },
    private val loadEditions: suspend (String) -> List<Book> = { emptyList() },
    private val deleteBook: suspend (String) -> Unit = {},
    private val addBooksToCollection: suspend (List<String>, String) -> Unit = { _, _ -> },
    private val removeBooksFromCollection: suspend (List<String>, String) -> Unit = { _, _ -> },
    private val applyReadingStatusBatch: suspend (List<String>, ReadingStatus) -> Unit = { _, _ -> },
    private val deleteBooks: suspend (List<String>) -> Unit = {},
    private val createCollection: suspend (String, String?) -> LibraryWriteResult = { _, _ -> LibraryWriteResult.Queued() },
    private val updateCollection: suspend (String, String, String?) -> LibraryWriteResult = { _, _, _ -> LibraryWriteResult.Queued() },
    private val deleteCollection: suspend (String) -> LibraryWriteResult = { LibraryWriteResult.Queued() },
    private val addFileBook: suspend (String) -> Boolean = { true },
    private val observeFailures: () -> Flow<List<LibraryWriteFailure>> = { flowOf(emptyList()) },
    private val resolveFailureName: suspend (LibraryWriteFailure) -> String? = { null },
    private val clearWriteFailure: suspend (LibraryWriteKind, String) -> Unit = { _, _ -> },
) : ViewModel() {
    private val initialChoices = choicesStore.load()
    private val choices = MutableStateFlow(initialChoices)
    private val query = MutableStateFlow(savedState.get<String>(KEY_QUERY).orEmpty())
    private val optionsOpen = MutableStateFlow(savedState.get<Boolean>(KEY_OPTIONS) ?: false)
    private val data = MutableStateFlow<LibraryData?>(null)
    private val error = MutableStateFlow(false)
    private val loadingVisible = MutableStateFlow(false)
    private val overlay =
        MutableStateFlow(
            LibraryOverlay(
                selecting = savedState.get<Boolean>(KEY_SELECTING) ?: false,
                selectedIds =
                    savedState
                        .get<ArrayList<String>>(KEY_SELECTED_IDS)
                        ?.toSet()
                        .orEmpty(),
                quickActionsBookId = savedState.get<String>(KEY_QUICK_ACTIONS_BOOK),
                bookCollectionsBookId = savedState.get<String>(KEY_BOOK_COLLECTIONS_BOOK),
            ),
        )
    private var observeJob: Job? = null

    private val libraryFlow: Flow<List<BookSummary>> =
        choices
            .map { it.filter to it.sort }
            .distinctUntilChanged()
            .flatMapLatest { (filter, sort) -> observeLibrary(filter, sort) }

    private val featuresFlow: Flow<LibraryFeatures> =
        combine(
            observeCanEditBooks(),
            observeCanDeleteBooks(),
            observeCanManageCollections(),
        ) { canEdit, canDelete, canManage ->
            LibraryFeatures(canEdit, canDelete, canManage)
        }

    private val quickActionCollections: Flow<Set<String>> =
        overlay
            .map { it.quickActionsBookId }
            .distinctUntilChanged()
            .flatMapLatest { bookId ->
                if (bookId == null) {
                    flowOf(emptySet())
                } else {
                    observeBookCollectionIds(bookId).map { it.toSet() }
                }
            }

    private val pickerCollections: Flow<Set<String>> =
        overlay
            .map { it.bookCollectionsBookId }
            .distinctUntilChanged()
            .flatMapLatest { bookId ->
                if (bookId == null) {
                    flowOf(emptySet())
                } else {
                    observeBookCollectionIds(bookId).map { it.toSet() }
                }
            }

    private val auxFlow: Flow<LibraryAux> =
        combine(error, loadingVisible, optionsOpen, featuresFlow, overlay) {
            hasError,
            showLoading,
            showOptions,
            features,
            currentOverlay,
            ->
            LibraryAux(hasError, showLoading, showOptions, features, currentOverlay)
        }

    init {
        startObserving()
        viewModelScope.launch {
            delay(LOADING_DELAY_MILLIS)
            if (data.value == null && !error.value) loadingVisible.value = true
        }
    }

    private fun startObserving() {
        observeJob?.cancel()
        error.value = false
        observeJob =
            viewModelScope.launch {
                try {
                    combine(
                        libraryFlow,
                        observeCollections(),
                        observeBookCount(),
                        observeCounts(),
                        observeFailures().map { failures ->
                            failures.map { failure ->
                                LibraryFailureNotice(
                                    kind = failure.kind,
                                    entityId = failure.entityId,
                                    name = resolveFailureName(failure),
                                    message = failure.message,
                                    failedAtMillis = failure.failedAtMillis,
                                )
                            }
                        },
                    ) { books, collections, totalCount, counts, failures ->
                        LibraryData(books, totalCount, collections, counts, failures)
                    }.collect { newData ->
                        data.value = newData
                        error.value = false
                    }
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    error.value = true
                }
            }
    }

    private fun updateChoices(transform: (LibraryChoices) -> LibraryChoices) {
        val updated = transform(choices.value)
        choices.value = updated
        choicesStore.save(updated)
    }

    private fun updateOverlay(transform: (LibraryOverlay) -> LibraryOverlay) {
        val updated = transform(overlay.value)
        if (updated == overlay.value) return
        overlay.value = updated
        savedState[KEY_SELECTING] = updated.selecting
        savedState[KEY_SELECTED_IDS] = ArrayList(updated.selectedIds)
        if (updated.quickActionsBookId == null) {
            savedState.remove<String>(KEY_QUICK_ACTIONS_BOOK)
        } else {
            savedState[KEY_QUICK_ACTIONS_BOOK] = updated.quickActionsBookId
        }
        if (updated.bookCollectionsBookId == null) {
            savedState.remove<String>(KEY_BOOK_COLLECTIONS_BOOK)
        } else {
            savedState[KEY_BOOK_COLLECTIONS_BOOK] = updated.bookCollectionsBookId
        }
    }

    private fun filteredBooks(
        all: List<BookSummary>,
        queryText: String,
    ): List<BookSummary> {
        val needle = queryText.trim().lowercase(Locale.ROOT)
        if (needle.isEmpty()) return all
        return all.filter { book ->
            book.title.lowercase(Locale.ROOT).contains(needle) ||
                book.author?.lowercase(Locale.ROOT)?.contains(needle) == true ||
                book.series?.lowercase(Locale.ROOT)?.contains(needle) == true
        }
    }

    private fun bookFromData(bookId: String): BookSummary? = data.value?.books?.firstOrNull { it.id == bookId }

    private val rawState: Flow<LibraryUiState> =
        combine(
            choices,
            query,
            data,
            auxFlow,
            combine(quickActionCollections, pickerCollections) { quick, picker -> quick to picker },
        ) { currentChoices, queryText, currentData, aux, memberships ->
            val visible = filteredBooks(currentData?.books.orEmpty(), queryText)
            val loaded = currentData != null
            val visibleIds = if (loaded) visible.mapTo(HashSet()) { it.id } else emptySet()
            val selectedIds =
                if (loaded) {
                    aux.overlay.selectedIds.filterTo(LinkedHashSet()) { it in visibleIds }
                } else {
                    aux.overlay.selectedIds
                }
            val quickId =
                if (loaded) {
                    aux.overlay.quickActionsBookId?.takeIf { it in visibleIds }
                } else {
                    null
                }
            val quickBook = quickId?.let { id -> visible.firstOrNull { it.id == id } }
            val pickerId =
                if (loaded) {
                    aux.overlay.bookCollectionsBookId?.takeIf { it in visibleIds }
                } else {
                    null
                }
            val pickerTitle = pickerId?.let { id -> visible.firstOrNull { it.id == id }?.title.orEmpty() }.orEmpty()
            val collections = flattenCollections(currentData?.collections.orEmpty())
            LibraryUiState(
                loaded = loaded,
                loading = aux.showLoading && currentData == null && !aux.hasError,
                error = aux.hasError && currentData == null,
                books = visible,
                totalCount = currentData?.totalCount ?: 0,
                collections = collections,
                view = currentChoices.view,
                sort = currentChoices.sort,
                filter = currentChoices.filter,
                query = queryText,
                optionsOpen = aux.showOptions,
                selectedCollection = collections.firstOrNull { it.id == currentChoices.filter.collectionId },
                counts = currentData?.counts ?: LibraryCounts(),
                canEditBooks = aux.features.canEditBooks,
                canDeleteBooks = aux.features.canDeleteBooks,
                canManageCollections = aux.features.canManageCollections,
                quickActions =
                    quickBook?.let { book ->
                        QuickActionsState(book = book, collectionIds = memberships.first)
                    },
                bookCollections =
                    pickerId?.let { bookId ->
                        BookCollectionsState(
                            bookId = bookId,
                            title = pickerTitle,
                            selectedIds = memberships.second,
                        )
                    },
                finishPrompt = aux.overlay.finishPrompt,
                selecting = aux.overlay.selecting,
                selectedIds = selectedIds,
                dialog = aux.overlay.dialog,
                collectionsSheetOpen = aux.overlay.collectionsSheetOpen,
                collectionEditor = aux.overlay.collectionEditor,
                collectionMove = aux.overlay.collectionMove,
                collectionError = aux.overlay.collectionError,
                fileAddFailed = aux.overlay.fileAddFailed,
                failures =
                    currentData?.failures.orEmpty().map { failure ->
                        val name =
                            when (failure.kind) {
                                LibraryWriteKind.Collection -> {
                                    collections.firstOrNull { it.id == failure.entityId }?.name ?: failure.name
                                }

                                else -> {
                                    visible.firstOrNull { it.id == failure.entityId }?.title ?: failure.name
                                }
                            }
                        failure.copy(name = name)
                    },
            )
        }

    val state: StateFlow<LibraryUiState> =
        rawState
            .onEach { ui ->
                if (!ui.loaded) return@onEach
                val visibleIds = ui.books.mapTo(HashSet()) { it.id }
                val current = overlay.value
                val prunedSelected =
                    if (current.selecting) {
                        current.selectedIds.filterTo(LinkedHashSet()) { it in visibleIds }
                    } else {
                        emptySet()
                    }
                val quickId = current.quickActionsBookId?.takeIf { it in visibleIds }
                val pickerId = current.bookCollectionsBookId?.takeIf { it in visibleIds }
                if (current.selectedIds != prunedSelected ||
                    current.quickActionsBookId != quickId ||
                    current.bookCollectionsBookId != pickerId
                ) {
                    updateOverlay {
                        it.copy(
                            selectedIds = prunedSelected,
                            quickActionsBookId = quickId,
                            bookCollectionsBookId = pickerId,
                        )
                    }
                }
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue =
                    LibraryUiState(
                        view = initialChoices.view,
                        sort = initialChoices.sort,
                        filter = initialChoices.filter,
                        query = query.value,
                        optionsOpen = optionsOpen.value,
                        selecting = overlay.value.selecting,
                        selectedIds = overlay.value.selectedIds,
                    ),
            )

    fun updateQuery(value: String) {
        query.value = value
        savedState[KEY_QUERY] = value
    }

    fun setView(view: LibraryView) {
        updateChoices { it.copy(view = view) }
    }

    fun toggleView() {
        setView(if (state.value.view == LibraryView.Grid) LibraryView.List else LibraryView.Grid)
    }

    fun setSort(sort: LibrarySort) {
        updateChoices { it.copy(sort = sort) }
    }

    fun toggleType(type: BookType) {
        updateChoices { current ->
            val next = if (current.filter.type == type) null else type
            current.copy(
                filter =
                    current.filter.copy(
                        type = next,
                        format = if (next != null) null else current.filter.format,
                    ),
            )
        }
    }

    fun toggleStatus(status: ReadingStatus) {
        updateChoices { current ->
            val next = if (current.filter.status == status) null else status
            current.copy(
                filter =
                    current.filter.copy(
                        status = next,
                        favourites = if (next != null) null else current.filter.favourites,
                        unsorted = if (next != null) null else current.filter.unsorted,
                    ),
            )
        }
    }

    fun toggleFavourites() {
        updateChoices { current ->
            val next = if (current.filter.favourites == true) null else true
            current.copy(
                filter =
                    current.filter.copy(
                        favourites = next,
                        status = if (next != null) null else current.filter.status,
                        unsorted = if (next != null) null else current.filter.unsorted,
                    ),
            )
        }
    }

    fun toggleUnsorted() {
        updateChoices { current ->
            val next = if (current.filter.unsorted == true) null else true
            current.copy(
                filter =
                    current.filter.copy(
                        unsorted = next,
                        status = if (next != null) null else current.filter.status,
                        favourites = if (next != null) null else current.filter.favourites,
                    ),
            )
        }
    }

    fun toggleFormat(format: String = LibraryFilter.FORMAT_PDF) {
        updateChoices { current ->
            val next = if (current.filter.format == format) null else format
            current.copy(
                filter =
                    current.filter.copy(
                        format = next,
                        type = if (next != null) null else current.filter.type,
                    ),
            )
        }
    }

    fun toggleDownloaded() {
        updateChoices { current ->
            val next = if (current.filter.downloaded == true) null else true
            current.copy(filter = current.filter.copy(downloaded = next))
        }
    }

    fun toggleCollection(id: String) {
        updateChoices { current ->
            val next = if (current.filter.collectionId == id) null else id
            current.copy(filter = current.filter.copy(collectionId = next))
        }
    }

    fun clearFilters() {
        updateChoices { current -> current.copy(filter = LibraryFilter()) }
    }

    fun clearSearchAndFilters() {
        updateQuery("")
        clearFilters()
    }

    fun toggleOptions() {
        val open = !optionsOpen.value
        optionsOpen.value = open
        savedState[KEY_OPTIONS] = open
    }

    fun sync() {
        onSync()
    }

    fun downloadSelectedCollection() {
        state.value.selectedCollection
            ?.id
            ?.let(onDownloadCollection)
    }

    fun removeSelectedCollectionDownloads() {
        state.value.selectedCollection
            ?.id
            ?.let(onRemoveCollectionDownloads)
    }

    fun downloadCollection(collectionId: String) {
        onDownloadCollection(collectionId)
    }

    fun removeCollectionDownloads(collectionId: String) {
        onRemoveCollectionDownloads(collectionId)
    }

    fun retry() {
        startObserving()
    }

    // Quick actions

    fun openQuickActions(bookId: String) {
        updateOverlay { it.copy(quickActionsBookId = bookId, bookCollectionsBookId = null) }
    }

    fun dismissQuickActions() {
        updateOverlay { it.copy(quickActionsBookId = null) }
    }

    fun openBookCollections(bookId: String) {
        updateOverlay { it.copy(quickActionsBookId = null, bookCollectionsBookId = bookId) }
    }

    fun dismissBookCollections() {
        updateOverlay { it.copy(bookCollectionsBookId = null) }
    }

    fun toggleBookCollection(collectionId: String) {
        val bookId = overlay.value.bookCollectionsBookId ?: return
        viewModelScope.launch {
            val current = observeBookCollectionIds(bookId).first().toSet()
            val next = if (collectionId in current) current - collectionId else current + collectionId
            setBookCollections(bookId, next.toList())
        }
    }

    fun addChosenFile(uriText: String) {
        if (uriText.isBlank()) return
        updateOverlay { it.copy(fileAddFailed = false) }
        viewModelScope.launch {
            if (!addFileBook(uriText)) updateOverlay { it.copy(fileAddFailed = true) }
        }
    }

    fun dismissFileAddFailure() {
        updateOverlay { it.copy(fileAddFailed = false) }
    }

    fun setFavourite(
        bookId: String,
        favourite: Boolean,
    ) {
        viewModelScope.launch { editBook(bookId, BookPatch(favourite = favourite)) }
    }

    fun setRating(
        bookId: String,
        rating: Int,
    ) {
        viewModelScope.launch { editBook(bookId, BookPatch(rating = rating.coerceIn(0, 5))) }
    }

    fun setReadingStatus(
        bookId: String,
        status: ReadingStatus,
    ) {
        val book = bookFromData(bookId)
        viewModelScope.launch {
            if (status == ReadingStatus.Finished) {
                if (book?.readingStatus == ReadingStatus.Finished) {
                    applyReadingStatus(bookId, ReadingStatus.Reading)
                    return@launch
                }
                val otherEditions =
                    loadEditions(bookId)
                        .filter { it.id != bookId && it.readingStatus != ReadingStatus.Finished }
                if (otherEditions.isEmpty()) {
                    applyReadingStatus(bookId, ReadingStatus.Finished)
                } else {
                    updateOverlay {
                        it.copy(
                            finishPrompt =
                                FinishEditionsPromptState(
                                    bookId = bookId,
                                    bookTitle = book?.title.orEmpty(),
                                    otherEditions =
                                        otherEditions.map { edition ->
                                            EditionPromptItem(
                                                id = edition.id,
                                                type = edition.type,
                                                format = edition.format,
                                                edition = edition.edition,
                                                published = edition.published,
                                            )
                                        },
                                ),
                        )
                    }
                }
            } else {
                applyReadingStatus(bookId, status)
            }
        }
    }

    fun confirmFinishAllEditions() {
        val prompt = overlay.value.finishPrompt ?: return
        updateOverlay { it.copy(finishPrompt = null) }
        viewModelScope.launch { applyReadingStatusForWork(prompt.bookId, ReadingStatus.Finished) }
    }

    fun confirmFinishOnlyEdition() {
        val prompt = overlay.value.finishPrompt ?: return
        updateOverlay { it.copy(finishPrompt = null) }
        viewModelScope.launch { applyReadingStatus(prompt.bookId, ReadingStatus.Finished) }
    }

    fun dismissFinishPrompt() {
        updateOverlay { it.copy(finishPrompt = null) }
    }

    fun enterSelection() {
        updateOverlay {
            it.copy(
                selecting = true,
                selectedIds = emptySet(),
                quickActionsBookId = null,
                bookCollectionsBookId = null,
            )
        }
    }

    fun startSelection(bookId: String) {
        updateOverlay {
            it.copy(
                selecting = true,
                selectedIds = setOf(bookId),
                quickActionsBookId = null,
                bookCollectionsBookId = null,
            )
        }
    }

    fun leaveSelection() {
        updateOverlay { it.copy(selecting = false, selectedIds = emptySet()) }
    }

    fun toggleSelection(bookId: String) {
        if (!overlay.value.selecting) return
        updateOverlay { current ->
            val next = current.selectedIds.toMutableSet()
            if (!next.add(bookId)) next.remove(bookId)
            current.copy(selectedIds = next)
        }
    }

    fun selectAll() {
        if (!overlay.value.selecting) return
        val allIds = state.value.books.mapTo(LinkedHashSet()) { it.id }
        updateOverlay { it.copy(selectedIds = allIds) }
    }

    fun addSelectionToCollection(collectionId: String) {
        val ids = state.value.selectedIds.toList()
        if (ids.isEmpty()) return
        updateOverlay { it.copy(selectedIds = emptySet()) }
        viewModelScope.launch { addBooksToCollection(ids, collectionId) }
    }

    fun removeSelectionFromCollection() {
        val collectionId = choices.value.filter.collectionId ?: return
        val ids = state.value.selectedIds.toList()
        if (ids.isEmpty()) return
        updateOverlay { it.copy(selectedIds = emptySet()) }
        viewModelScope.launch { removeBooksFromCollection(ids, collectionId) }
    }

    fun markSelectionFinished() {
        val selected = state.value.selectedIds
        if (selected.isEmpty()) return
        val pending =
            state.value.books
                .filter { it.id in selected && it.readingStatus != ReadingStatus.Finished }
                .map { it.id }
        if (pending.isEmpty()) return
        updateOverlay { it.copy(selectedIds = emptySet()) }
        viewModelScope.launch { applyReadingStatusBatch(pending, ReadingStatus.Finished) }
    }

    fun requestDeleteSelection() {
        val ids =
            state.value.books
                .map { it.id }
                .filter { it in state.value.selectedIds }
        if (ids.isEmpty()) return
        updateOverlay { it.copy(dialog = LibraryDialogState.DeleteSelection(ids)) }
    }

    fun requestDeleteBook(bookId: String) {
        val title = bookFromData(bookId)?.title.orEmpty()
        updateOverlay {
            it.copy(
                quickActionsBookId = null,
                dialog = LibraryDialogState.DeleteBook(bookId = bookId, title = title),
            )
        }
    }

    fun dismissDialog() {
        updateOverlay { it.copy(dialog = null) }
    }

    fun confirmDialog() {
        val dialog = overlay.value.dialog ?: return
        updateOverlay { it.copy(dialog = null) }
        when (dialog) {
            is LibraryDialogState.DeleteBook -> {
                viewModelScope.launch { deleteBook(dialog.bookId) }
            }

            is LibraryDialogState.DeleteSelection -> {
                updateOverlay { it.copy(selectedIds = emptySet()) }
                viewModelScope.launch { deleteBooks(dialog.bookIds) }
            }

            is LibraryDialogState.DeleteCollection -> {
                viewModelScope.launch {
                    val result = deleteCollection(dialog.collectionId)
                    if (result is LibraryWriteResult.Queued) {
                        if (choices.value.filter.collectionId == dialog.collectionId) {
                            updateChoices { it.copy(filter = it.filter.copy(collectionId = null)) }
                        }
                    } else {
                        updateOverlay {
                            it.copy(collectionError = collectionErrorForResult(result, dialog.name))
                        }
                    }
                }
            }
        }
    }

    // Collections

    private fun currentCollectionNodes(): List<CollectionNode> = flattenCollections(data.value?.collections.orEmpty())

    private fun descendantIds(
        nodes: List<CollectionNode>,
        collectionId: String,
    ): Set<String> {
        val childrenByParent = nodes.groupBy { it.parentId }
        val descendants = linkedSetOf<String>()
        val pending = ArrayDeque<String>()
        pending += collectionId
        while (pending.isNotEmpty()) {
            val current = pending.removeFirst()
            childrenByParent[current].orEmpty().forEach { child ->
                if (descendants.add(child.id)) pending += child.id
            }
        }
        return descendants
    }

    private fun sameCollectionName(
        first: String,
        second: String,
    ): Boolean = first.trim().lowercase(Locale.ROOT) == second.trim().lowercase(Locale.ROOT)

    private fun setEditorError(error: CollectionFormError) {
        updateOverlay { it.copy(collectionEditor = it.collectionEditor?.copy(error = error)) }
    }

    private fun editorErrorForResult(
        result: LibraryWriteResult,
        name: String,
    ): CollectionFormError =
        when (result) {
            is LibraryWriteResult.Invalid -> {
                if (result.message.contains("needs a name", ignoreCase = true)) {
                    CollectionFormError.NameRequired
                } else {
                    CollectionFormError.Failed(result.message)
                }
            }

            is LibraryWriteResult.Rejected -> {
                CollectionFormError.Failed(result.message)
            }

            is LibraryWriteResult.Failed -> {
                CollectionFormError.Failed(null)
            }

            else -> {
                CollectionFormError.Failed(null)
            }
        }

    private fun collectionErrorForResult(
        result: LibraryWriteResult,
        name: String,
    ): CollectionError =
        when (result) {
            is LibraryWriteResult.Invalid -> {
                when {
                    result.message.contains("children", ignoreCase = true) -> CollectionError.HasChildren
                    result.message.contains("descendant", ignoreCase = true) -> CollectionError.Cycle
                    result.message.contains("parent", ignoreCase = true) -> CollectionError.ParentMissing
                    else -> CollectionError.Failed(result.message)
                }
            }

            is LibraryWriteResult.Rejected -> {
                CollectionError.Failed(result.message)
            }

            is LibraryWriteResult.Failed -> {
                CollectionError.Failed(null)
            }

            else -> {
                CollectionError.Failed(null)
            }
        }

    fun openCollectionsSheet() {
        optionsOpen.value = false
        savedState[KEY_OPTIONS] = false
        updateOverlay {
            it.copy(
                collectionsSheetOpen = true,
                collectionEditor = null,
                collectionMove = null,
                collectionError = null,
            )
        }
    }

    fun closeCollectionsSheet() {
        updateOverlay {
            it.copy(
                collectionsSheetOpen = false,
                collectionEditor = null,
                collectionMove = null,
                collectionError = null,
            )
        }
    }

    fun startCreateCollection(parentId: String? = null) {
        val parentName = parentId?.let { id -> currentCollectionNodes().firstOrNull { it.id == id }?.name }
        updateOverlay {
            it.copy(
                collectionEditor =
                    CollectionEditorState(
                        mode = CollectionEditorMode.Create(parentId = parentId, parentName = parentName),
                    ),
                collectionError = null,
            )
        }
    }

    fun startRenameCollection(collectionId: String) {
        val node = currentCollectionNodes().firstOrNull { it.id == collectionId } ?: return
        updateOverlay {
            it.copy(
                collectionEditor =
                    CollectionEditorState(
                        mode = CollectionEditorMode.Rename(collectionId = collectionId, originalName = node.name),
                        name = node.name,
                    ),
                collectionError = null,
            )
        }
    }

    fun updateCollectionEditorName(name: String) {
        updateOverlay { it.copy(collectionEditor = it.collectionEditor?.copy(name = name, error = null)) }
    }

    fun dismissCollectionEditor() {
        updateOverlay { it.copy(collectionEditor = null) }
    }

    fun confirmCollectionEditor() {
        val editor = overlay.value.collectionEditor ?: return
        val name = editor.name.trim()
        val nodes = currentCollectionNodes()
        if (name.isEmpty()) {
            setEditorError(CollectionFormError.NameRequired)
            return
        }
        when (val mode = editor.mode) {
            is CollectionEditorMode.Create -> {
                if (mode.parentId != null && nodes.none { it.id == mode.parentId }) {
                    setEditorError(CollectionFormError.Failed(null))
                    return
                }
                val taken = nodes.any { it.parentId == mode.parentId && sameCollectionName(it.name, name) }
                if (taken) {
                    setEditorError(CollectionFormError.NameTaken(name))
                    return
                }
                viewModelScope.launch {
                    val result = createCollection(name, mode.parentId)
                    if (result is LibraryWriteResult.Queued) {
                        updateOverlay { it.copy(collectionEditor = null) }
                    } else {
                        setEditorError(editorErrorForResult(result, name))
                    }
                }
            }

            is CollectionEditorMode.Rename -> {
                if (name == mode.originalName.trim()) {
                    dismissCollectionEditor()
                    return
                }
                val node = nodes.firstOrNull { it.id == mode.collectionId }
                if (node == null) {
                    dismissCollectionEditor()
                    return
                }
                val taken =
                    nodes.any {
                        it.id != mode.collectionId &&
                            it.parentId == node.parentId &&
                            sameCollectionName(it.name, name)
                    }
                if (taken) {
                    setEditorError(CollectionFormError.NameTaken(name))
                    return
                }
                viewModelScope.launch {
                    val result = updateCollection(mode.collectionId, name, node.parentId)
                    if (result is LibraryWriteResult.Queued) {
                        updateOverlay { it.copy(collectionEditor = null) }
                    } else {
                        setEditorError(editorErrorForResult(result, name))
                    }
                }
            }
        }
    }

    fun startMoveCollection(collectionId: String) {
        val nodes = currentCollectionNodes()
        val node = nodes.firstOrNull { it.id == collectionId } ?: return
        val excluded = descendantIds(nodes, collectionId) + collectionId
        val destinations =
            buildList {
                add(CollectionMoveDestination(id = null, name = "", depth = 0))
                nodes.filter { it.id !in excluded }.forEach { candidate ->
                    add(CollectionMoveDestination(id = candidate.id, name = candidate.name, depth = candidate.depth))
                }
            }
        updateOverlay {
            it.copy(
                collectionMove =
                    CollectionMoveState(
                        collectionId = collectionId,
                        name = node.name,
                        currentParentId = node.parentId,
                        destinations = destinations,
                    ),
                collectionError = null,
            )
        }
    }

    fun dismissCollectionMove() {
        updateOverlay { it.copy(collectionMove = null) }
    }

    fun confirmMoveCollection(newParentId: String?) {
        val move = overlay.value.collectionMove ?: return
        if (newParentId == move.currentParentId) {
            updateOverlay { it.copy(collectionMove = null) }
            return
        }
        val nodes = currentCollectionNodes()
        val excluded = descendantIds(nodes, move.collectionId) + move.collectionId
        if (newParentId != null && newParentId in excluded) {
            updateOverlay { it.copy(collectionMove = null, collectionError = CollectionError.Cycle) }
            return
        }
        if (newParentId != null && nodes.none { it.id == newParentId }) {
            updateOverlay { it.copy(collectionMove = null, collectionError = CollectionError.ParentMissing) }
            return
        }
        val taken =
            nodes.any {
                it.id != move.collectionId &&
                    it.parentId == newParentId &&
                    sameCollectionName(it.name, move.name)
            }
        if (taken) {
            updateOverlay { it.copy(collectionMove = null, collectionError = CollectionError.NameTaken(move.name)) }
            return
        }
        updateOverlay { it.copy(collectionMove = null) }
        viewModelScope.launch {
            val result = updateCollection(move.collectionId, move.name, newParentId)
            if (result !is LibraryWriteResult.Queued) {
                updateOverlay {
                    it.copy(collectionError = collectionErrorForResult(result, move.name))
                }
            }
        }
    }

    fun requestDeleteCollection(collectionId: String) {
        val node = currentCollectionNodes().firstOrNull { it.id == collectionId } ?: return
        val bookCount = state.value.counts.collections[collectionId] ?: 0
        updateOverlay {
            it.copy(
                dialog =
                    LibraryDialogState.DeleteCollection(
                        collectionId = collectionId,
                        name = node.name,
                        bookCount = bookCount,
                    ),
            )
        }
    }

    fun dismissCollectionError() {
        updateOverlay { it.copy(collectionError = null) }
    }

    fun dismissFailure(notice: LibraryFailureNotice) {
        viewModelScope.launch { clearWriteFailure(notice.kind, notice.entityId) }
    }

    companion object {
        const val KEY_QUERY = "library_query"
        const val KEY_OPTIONS = "library_options_open"
        const val KEY_SELECTING = "library_selecting"
        const val KEY_SELECTED_IDS = "library_selected_ids"
        const val KEY_QUICK_ACTIONS_BOOK = "library_quick_actions_book"
        const val KEY_BOOK_COLLECTIONS_BOOK = "library_book_collections_book"
        const val LOADING_DELAY_MILLIS = 300L
    }
}

/** Flattens collections into a tree order with nesting depth; cycles are safe. */
internal fun flattenCollections(collections: List<Collection>): List<CollectionNode> {
    if (collections.isEmpty()) return emptyList()
    val byId = collections.associateBy { it.id }
    val ids = byId.keys
    val children = collections.groupBy { if (it.parentId != null && it.parentId in ids) it.parentId else null }
    val comparator = compareBy<Collection>({ it.name.lowercase(Locale.ROOT) }, { it.id })
    val result = mutableListOf<CollectionNode>()
    val visited = mutableSetOf<String>()

    fun visit(
        node: Collection,
        depth: Int,
    ) {
        if (!visited.add(node.id)) return
        result += CollectionNode(node.id, node.name, node.parentId, depth)
        children[node.id].orEmpty().sortedWith(comparator).forEach { child -> visit(child, depth + 1) }
    }
    children[null].orEmpty().sortedWith(comparator).forEach { root -> visit(root, 0) }
    // A cycle has no root; show the remaining collections at depth zero.
    collections.sortedWith(comparator).forEach { remaining ->
        if (remaining.id !in visited) visit(remaining, 0)
    }
    return result
}
