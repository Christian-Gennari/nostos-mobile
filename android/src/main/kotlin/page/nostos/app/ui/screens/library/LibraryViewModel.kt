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
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import page.nostos.app.data.LibraryChoices
import page.nostos.app.data.LibraryChoicesStore
import page.nostos.app.data.LibraryView
import page.nostos.shared.repository.BookSummary
import page.nostos.shared.repository.BookType
import page.nostos.shared.repository.Collection
import page.nostos.shared.repository.LibraryCounts
import page.nostos.shared.repository.LibraryFilter
import page.nostos.shared.repository.LibrarySort
import page.nostos.shared.repository.ReadingStatus
import java.util.Locale

/** One collection in tree order, with its nesting depth. */
data class CollectionNode(
    val id: String,
    val name: String,
    val parentId: String?,
    val depth: Int,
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
}

private data class LibraryData(
    val books: List<BookSummary>,
    val totalCount: Int,
    val collections: List<Collection>,
    val counts: LibraryCounts,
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
) : ViewModel() {
    private val initialChoices = choicesStore.load()
    private val choices = MutableStateFlow(initialChoices)
    private val query = MutableStateFlow(savedState.get<String>(KEY_QUERY).orEmpty())
    private val optionsOpen = MutableStateFlow(savedState.get<Boolean>(KEY_OPTIONS) ?: false)
    private val data = MutableStateFlow<LibraryData?>(null)
    private val error = MutableStateFlow(false)
    private val loadingVisible = MutableStateFlow(false)
    private var observeJob: Job? = null

    private val libraryFlow: Flow<List<BookSummary>> =
        choices
            .map { it.filter to it.sort }
            .distinctUntilChanged()
            .flatMapLatest { (filter, sort) -> observeLibrary(filter, sort) }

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
                    ) { books, collections, totalCount, counts ->
                        LibraryData(books, totalCount, collections, counts)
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

    val state: StateFlow<LibraryUiState> =
        combine(
            choices,
            query,
            data,
            combine(error, loadingVisible, optionsOpen) { hasError, showLoading, showOptions ->
                Triple(hasError, showLoading, showOptions)
            },
        ) { currentChoices, queryText, currentData, (hasError, showLoading, showOptions) ->
            val collections = flattenCollections(currentData?.collections.orEmpty())
            LibraryUiState(
                loaded = currentData != null,
                loading = showLoading && currentData == null && !hasError,
                error = hasError && currentData == null,
                books = filteredBooks(currentData?.books.orEmpty(), queryText),
                totalCount = currentData?.totalCount ?: 0,
                collections = collections,
                view = currentChoices.view,
                sort = currentChoices.sort,
                filter = currentChoices.filter,
                query = queryText,
                optionsOpen = showOptions,
                selectedCollection = collections.firstOrNull { it.id == currentChoices.filter.collectionId },
                counts = currentData?.counts ?: LibraryCounts(),
            )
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

    companion object {
        const val KEY_QUERY = "library_query"
        const val KEY_OPTIONS = "library_options_open"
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
