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
import page.nostos.shared.repository.Collection
import page.nostos.shared.repository.SearchResults
import page.nostos.shared.repository.Topic

/** One note hit with the title and file state of its book. */
data class SearchNoteResult(
    val hit: AnnotationSearchHit,
    val bookTitle: String?,
    val bookDownloaded: Boolean = false,
    val bookFormat: String? = null,
)

/** What the typed text is restricted to; `>`, `#` and `@` select a scope. */
enum class SearchScope {
    All,
    Commands,
    Topics,
    Books,
}

/** Splits a leading scope sign from the words to search. */
data class ParsedSearchQuery(
    val scope: SearchScope,
    val term: String,
)

private const val SCOPE_COMMANDS = '>'
private const val SCOPE_TOPICS = '#'
private const val SCOPE_BOOKS = '@'

fun parseSearchQuery(raw: String): ParsedSearchQuery {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return ParsedSearchQuery(SearchScope.All, "")
    val scope =
        when (trimmed[0]) {
            SCOPE_COMMANDS -> SearchScope.Commands
            SCOPE_TOPICS -> SearchScope.Topics
            SCOPE_BOOKS -> SearchScope.Books
            else -> return ParsedSearchQuery(SearchScope.All, trimmed)
        }
    return ParsedSearchQuery(scope, trimmed.substring(1).trim())
}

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
    val collections: List<Collection> = emptyList(),
    val allTopicIdsByName: Map<String, String> = emptyMap(),
    val recentSearches: List<String> = emptyList(),
    val scope: SearchScope = SearchScope.All,
    val term: String = "",
) {
    val isEmpty: Boolean
        get() = searched && books.isEmpty() && notes.isEmpty() && topics.isEmpty() && collections.isEmpty()
}

class SearchViewModel(
    private val search: suspend (String) -> SearchResults,
    observeBooks: () -> Flow<List<BookSummary>>,
    /** Every edition, for lookups by book id; [observeBooks] hides all but one edition of a work. */
    observeEditions: () -> Flow<List<BookSummary>>,
    private val recentStore: RecentSearchStore,
    private val savedState: SavedStateHandle,
    observeAllTopics: () -> Flow<List<Topic>> = { flowOf(emptyList()) },
    observeCollections: () -> Flow<List<Collection>> = { flowOf(emptyList()) },
) : ViewModel() {
    private val query = MutableStateFlow(savedState.get<String>(KEY_QUERY).orEmpty())
    private val results = MutableStateFlow<SearchResults?>(null)
    private val error = MutableStateFlow(false)
    private val searching = MutableStateFlow(false)
    private val loadingVisible = MutableStateFlow(false)
    private val recent = MutableStateFlow(recentStore.load())
    private val library = MutableStateFlow(SearchLibrary())
    private val allTopics = MutableStateFlow<List<Topic>>(emptyList())
    private val collections = MutableStateFlow<List<Collection>>(emptyList())
    private var searchJob: Job? = null
    private var loadingJob: Job? = null

    init {
        viewModelScope.launch {
            try {
                combine(observeBooks(), observeEditions(), ::SearchLibrary).collect { library.value = it }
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
        viewModelScope.launch {
            try {
                observeCollections().collect { collections.value = it }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                // Collections are optional; the rest of the results still work.
            }
        }
        val initial = parseSearchQuery(query.value)
        if (initial.term.isNotEmpty() && initial.scope != SearchScope.Commands) runSearch(initial.term)
    }

    private fun currentSearchTerm(): String? {
        val parsed = parseSearchQuery(query.value)
        if (parsed.term.isEmpty() || parsed.scope == SearchScope.Commands) return null
        return parsed.term
    }

    private fun cancelSearchJobs() {
        searchJob?.cancel()
        loadingJob?.cancel()
        searchJob = null
        loadingJob = null
    }

    private fun runSearch(text: String) {
        cancelSearchJobs()
        error.value = false
        loadingVisible.value = false
        searching.value = true
        loadingJob =
            viewModelScope.launch {
                delay(LOADING_DELAY_MILLIS)
                if (currentSearchTerm() == text && searching.value) loadingVisible.value = true
            }
        searchJob =
            viewModelScope.launch {
                try {
                    val found = search(text)
                    if (currentSearchTerm() == text) {
                        results.value = found
                        error.value = false
                    }
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    if (currentSearchTerm() == text) {
                        error.value = true
                        results.value = null
                    }
                } finally {
                    if (currentSearchTerm() == text) {
                        searching.value = false
                        loadingVisible.value = false
                    }
                }
            }
    }

    private fun buildState(
        currentQuery: String,
        currentResults: SearchResults?,
        currentLibrary: SearchLibrary,
        currentTopics: List<Topic>,
        currentCollections: List<Collection>,
        currentRecent: List<String>,
        isSearching: Boolean,
        showLoading: Boolean,
        hasError: Boolean,
    ): SearchUiState {
        val parsed = parseSearchQuery(currentQuery)
        val term = parsed.term
        val scope = parsed.scope
        val booksById = currentLibrary.editions.associateBy { it.id }
        val active = if (term.isEmpty() || scope == SearchScope.Commands) null else currentResults
        val searchingNow = term.isNotEmpty() && scope != SearchScope.Commands && isSearching
        val showBooks = scope == SearchScope.All || scope == SearchScope.Books
        val showNotes = scope == SearchScope.All
        val showTopics = scope == SearchScope.All || scope == SearchScope.Topics
        val visibleBooks =
            when {
                !showBooks -> {
                    emptyList()
                }

                term.isEmpty() && scope == SearchScope.Books -> {
                    currentLibrary.books.take(SCOPED_LIMIT)
                }

                else -> {
                    active?.books.orEmpty()
                }
            }
        val visibleNotes =
            if (!showNotes) {
                emptyList()
            } else {
                active?.annotations.orEmpty().map { hit ->
                    val book = booksById[hit.bookId]
                    SearchNoteResult(
                        hit = hit,
                        bookTitle = book?.title,
                        bookDownloaded = book?.downloaded == true,
                        bookFormat = book?.format,
                    )
                }
            }
        val visibleTopics =
            when {
                !showTopics -> {
                    emptyList()
                }

                term.isEmpty() && scope == SearchScope.Topics -> {
                    currentTopics.take(SCOPED_LIMIT)
                }

                else -> {
                    active?.topics.orEmpty()
                }
            }
        val visibleCollections =
            if (scope != SearchScope.All || term.isEmpty()) {
                emptyList()
            } else {
                val needle = foldSearchText(term)
                currentCollections
                    .filter { collection -> foldSearchText(collection.name).contains(needle) }
                    .take(COLLECTION_LIMIT)
            }
        val searched =
            when {
                scope == SearchScope.Commands -> currentQuery.isNotBlank()
                term.isEmpty() -> scope != SearchScope.All
                else -> active != null
            }
        return SearchUiState(
            query = currentQuery,
            searched = searched,
            searching = searchingNow,
            loading = showLoading && isSearching && term.isNotEmpty() && scope != SearchScope.Commands,
            error = hasError && term.isNotEmpty() && scope != SearchScope.Commands,
            books = visibleBooks,
            notes = visibleNotes,
            topics = visibleTopics,
            collections = visibleCollections,
            allTopicIdsByName = topicIdsByName(currentTopics),
            recentSearches = currentRecent,
            scope = scope,
            term = term,
        )
    }

    val state: StateFlow<SearchUiState> =
        combine(
            combine(query, results, library, error, allTopics) { currentQuery, currentResults, currentLibrary, hasError, currentTopics ->
                SearchContent(currentQuery, currentResults, currentLibrary, hasError, currentTopics, emptyList())
            },
            collections,
        ) { content, currentCollections ->
            content.copy(collections = currentCollections)
        }.combine(
            combine(recent, searching, loadingVisible) { currentRecent, isSearching, showLoading ->
                RecentAndStatus(currentRecent, isSearching, showLoading)
            },
        ) { content, status ->
            buildState(
                currentQuery = content.query,
                currentResults = content.results,
                currentLibrary = content.library,
                currentTopics = content.topics,
                currentCollections = content.collections,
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
        val parsed = parseSearchQuery(value)
        if (parsed.term.isEmpty() || parsed.scope == SearchScope.Commands) {
            cancelSearchJobs()
            results.value = null
            searching.value = false
            loadingVisible.value = false
            error.value = false
        } else {
            runSearch(parsed.term)
        }
    }

    /** Keeps the current search in the phone's recent list, after a submit or opening a result. */
    fun recordSearch() {
        val parsed = parseSearchQuery(query.value)
        if (parsed.scope == SearchScope.Commands) return
        val text = parsed.term
        if (text.isEmpty()) return
        recentStore.add(text)
        recent.value = addRecentSearch(recent.value, text)
    }

    fun clearRecentSearches() {
        recentStore.clear()
        recent.value = emptyList()
    }

    fun retry() {
        val term = currentSearchTerm() ?: return
        runSearch(term)
    }

    private data class SearchLibrary(
        val books: List<BookSummary> = emptyList(),
        val editions: List<BookSummary> = emptyList(),
    )

    private data class SearchContent(
        val query: String,
        val results: SearchResults?,
        val library: SearchLibrary,
        val error: Boolean,
        val topics: List<Topic>,
        val collections: List<Collection>,
    )

    private data class RecentAndStatus(
        val recent: List<String>,
        val searching: Boolean,
        val loadingVisible: Boolean,
    )

    companion object {
        const val KEY_QUERY = "search_query"
        const val LOADING_DELAY_MILLIS = 300L
        private const val SCOPED_LIMIT = 8
        private const val COLLECTION_LIMIT = 4
    }
}
