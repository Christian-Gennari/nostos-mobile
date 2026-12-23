package page.nostos.app.ui.screens.search

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import page.nostos.app.data.RecentSearchStore
import page.nostos.app.data.addRecentSearch
import page.nostos.app.ui.util.topicIdsByName
import page.nostos.shared.repository.AnnotationSearchHit
import page.nostos.shared.repository.BookSummary
import page.nostos.shared.repository.SearchResults
import page.nostos.shared.repository.Topic

/** One note hit with the title and file state of its book. */
data class SearchNoteResult(
    val hit: AnnotationSearchHit,
    val bookTitle: String?,
    val bookDownloaded: Boolean = false,
    val bookFormat: String? = null,
)

/** One immutable state for the Search tab. */
data class SearchUiState(
    val query: String = "",
    val searched: Boolean = false,
    val searching: Boolean = false,
    val loading: Boolean = false,
    val error: Boolean = false,
    val books: List<BookSummary> = emptyList(),
    val notes: List<SearchNoteResult> = emptyList(),
    val topics: List<Topic> = emptyList(),
    val allTopicIdsByName: Map<String, String> = emptyMap(),
    val recentSearches: List<String> = emptyList(),
) {
    val isEmpty: Boolean
        get() = searched && books.isEmpty() && notes.isEmpty() && topics.isEmpty()
}

class SearchViewModel(
    private val search: suspend (String) -> SearchResults,
    observeBooks: () -> Flow<List<BookSummary>>,
    private val recentStore: RecentSearchStore,
    private val savedState: SavedStateHandle,
    observeAllTopics: () -> Flow<List<Topic>> = { flowOf(emptyList()) },
) : ViewModel() {
    private val query = MutableStateFlow(savedState.get<String>(KEY_QUERY).orEmpty())
    private val results = MutableStateFlow<SearchResults?>(null)
    private val error = MutableStateFlow(false)
    private val searching = MutableStateFlow(false)
    private val loadingVisible = MutableStateFlow(false)
    private val recent = MutableStateFlow(recentStore.load())
    private val books = MutableStateFlow<List<BookSummary>>(emptyList())
    private val allTopics = MutableStateFlow<List<Topic>>(emptyList())
    private var searchJob: Job? = null
    private var loadingJob: Job? = null

    init {
        viewModelScope.launch {
            try {
                observeBooks().collect { books.value = it }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                // Book titles are only decoration for note hits; the search still works.
            }
        }
        viewModelScope.launch {
            try {
                observeAllTopics().collect { allTopics.value = it }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                // Topic links in notes still show without ids; search results still work.
            }
        }
        val current = query.value.trim()
        if (current.isNotEmpty()) runSearch(current)
    }

    private fun runSearch(text: String) {
        searchJob?.cancel()
        loadingJob?.cancel()
        error.value = false
        loadingVisible.value = false
        searching.value = true
        loadingJob =
            viewModelScope.launch {
                delay(LOADING_DELAY_MILLIS)
                if (query.value.trim() == text && searching.value) loadingVisible.value = true
            }
        searchJob =
            viewModelScope.launch {
                try {
                    val found = search(text)
                    if (query.value.trim() == text) {
                        results.value = found
                        error.value = false
                    }
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    if (query.value.trim() == text) {
                        error.value = true
                        results.value = null
                    }
                } finally {
                    if (query.value.trim() == text) {
                        searching.value = false
                        loadingVisible.value = false
                    }
                }
            }
    }

    private fun buildState(
        currentQuery: String,
        currentResults: SearchResults?,
        currentBooks: List<BookSummary>,
        currentTopics: List<Topic>,
        currentRecent: List<String>,
        isSearching: Boolean,
        showLoading: Boolean,
        hasError: Boolean,
    ): SearchUiState {
        val trimmed = currentQuery.trim()
        val booksById = currentBooks.associateBy { it.id }
        val active = if (trimmed.isEmpty()) null else currentResults
        return SearchUiState(
            query = currentQuery,
            searched = active != null,
            searching = trimmed.isNotEmpty() && isSearching,
            loading = showLoading && isSearching && trimmed.isNotEmpty(),
            error = hasError && trimmed.isNotEmpty(),
            books = active?.books.orEmpty(),
            notes =
                active?.annotations.orEmpty().map { hit ->
                    val book = booksById[hit.bookId]
                    SearchNoteResult(
                        hit = hit,
                        bookTitle = book?.title,
                        bookDownloaded = book?.downloaded == true,
                        bookFormat = book?.format,
                    )
                },
            topics = active?.topics.orEmpty(),
            allTopicIdsByName = topicIdsByName(currentTopics),
            recentSearches = currentRecent,
        )
    }

    val state: StateFlow<SearchUiState> =
        combine(
            query,
            results,
            books,
            error,
            allTopics,
        ) { currentQuery, currentResults, currentBooks, hasError, currentTopics ->
            SearchContent(currentQuery, currentResults, currentBooks, hasError, currentTopics)
        }.combine(
            combine(recent, searching, loadingVisible) { currentRecent, isSearching, showLoading ->
                RecentAndStatus(currentRecent, isSearching, showLoading)
            },
        ) { content, status ->
            buildState(
                currentQuery = content.query,
                currentResults = content.results,
                currentBooks = content.books,
                currentTopics = content.topics,
                currentRecent = status.recent,
                isSearching = status.searching,
                showLoading = status.loadingVisible,
                hasError = content.error,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue =
                SearchUiState(
                    query = query.value,
                    recentSearches = recent.value,
                ),
        )

    fun updateQuery(value: String) {
        query.value = value
        savedState[KEY_QUERY] = value
        val trimmed = value.trim()
        if (trimmed.isEmpty()) {
            searchJob?.cancel()
            loadingJob?.cancel()
            results.value = null
            searching.value = false
            loadingVisible.value = false
            error.value = false
        } else {
            runSearch(trimmed)
        }
    }

    /** Keeps the current search in the phone's recent list, after a submit or opening a result. */
    fun recordSearch() {
        val text = query.value.trim()
        if (text.isEmpty()) return
        recentStore.add(text)
        recent.value = addRecentSearch(recent.value, text)
    }

    fun clearRecentSearches() {
        recentStore.clear()
        recent.value = emptyList()
    }

    fun retry() {
        val text = query.value.trim()
        if (text.isNotEmpty()) runSearch(text)
    }

    private data class SearchContent(
        val query: String,
        val results: SearchResults?,
        val books: List<BookSummary>,
        val error: Boolean,
        val topics: List<Topic>,
    )

    private data class RecentAndStatus(
        val recent: List<String>,
        val searching: Boolean,
        val loadingVisible: Boolean,
    )

    companion object {
        const val KEY_QUERY = "search_query"
        const val LOADING_DELAY_MILLIS = 300L
    }
}
