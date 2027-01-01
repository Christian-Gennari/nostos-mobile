package page.nostos.app.ui.screens.home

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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import page.nostos.app.LaunchState
import page.nostos.app.ReconnectReason
import page.nostos.app.data.DailyHighlightStore
import page.nostos.app.ui.util.DayPart
import page.nostos.app.ui.util.dayKey
import page.nostos.app.ui.util.dayName
import page.nostos.app.ui.util.dayPart
import page.nostos.app.ui.util.monthName
import page.nostos.app.ui.util.nextDayPartChangeMillis
import page.nostos.app.ui.util.stableIndex
import page.nostos.app.ui.util.startOfMonthMillis
import page.nostos.shared.repository.Annotation
import page.nostos.shared.repository.BookSummary
import page.nostos.shared.repository.HomeDesk
import page.nostos.shared.sync.SyncStatus
import java.time.ZoneId
import java.util.Locale

/** One highlight the desk shows for the whole day. */
data class HomeHighlight(
    val annotationId: String,
    val bookId: String,
    val bookTitle: String,
    val author: String?,
    val quote: String,
    val pen: String?,
    val passage: String?,
    val monthName: String,
)

/** One immutable state for the Home desk. */
data class HomeUiState(
    val reconnect: ReconnectReason? = null,
    val syncing: Boolean = false,
    val refreshing: Boolean = false,
    val loaded: Boolean = false,
    val loading: Boolean = false,
    val error: Boolean = false,
    val greetingDay: String = "",
    val greetingPart: DayPart = DayPart.Evening,
    val current: BookSummary? = null,
    val openBooks: List<BookSummary> = emptyList(),
    val hasAnyBooks: Boolean = false,
    val highlight: HomeHighlight? = null,
)

private data class HomeContent(
    val desk: HomeDesk,
    val bookCount: Int,
    val highlights: List<Annotation>,
    val books: List<BookSummary>,
)

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(
    launchState: StateFlow<LaunchState>,
    syncStatus: StateFlow<SyncStatus>,
    private val deskFlow: Flow<HomeDesk>,
    private val bookCountFlow: Flow<Int>,
    observeHighlightsBefore: (Long) -> Flow<List<Annotation>>,
    /** Every edition: a highlight can belong to an edition the library list hides. */
    private val booksFlow: Flow<List<BookSummary>>,
    private val highlightStore: DailyHighlightStore,
    private val onRefresh: () -> Unit,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val zone: ZoneId = ZoneId.systemDefault(),
    private val localeProvider: () -> Locale = { Locale.getDefault() },
) : ViewModel() {
    private val pulled = MutableStateFlow(false)
    private val content = MutableStateFlow<HomeContent?>(null)
    private val error = MutableStateFlow(false)
    private val loadingVisible = MutableStateFlow(false)
    private val nowMillis = MutableStateFlow(clock())
    private var loadJob: Job? = null
    private var tickerJob: Job? = null

    private val highlightsFlow: Flow<List<Annotation>> =
        nowMillis
            .map { startOfMonthMillis(it, zone) }
            .distinctUntilChanged()
            .flatMapLatest { monthStart -> observeHighlightsBefore(monthStart) }

    init {
        load()
        scheduleTicker()
        viewModelScope.launch {
            delay(LOADING_DELAY_MILLIS)
            if (content.value == null && !error.value) loadingVisible.value = true
        }
        viewModelScope.launch {
            syncStatus.collect { status ->
                if (!status.running) pulled.value = false
            }
        }
    }

    /** Recomputes the greeting, month limit and daily highlight when the day turns. */
    fun onAppForeground() {
        nowMillis.value = clock()
        scheduleTicker()
    }

    private fun scheduleTicker() {
        tickerJob?.cancel()
        tickerJob =
            viewModelScope.launch {
                while (true) {
                    val current = clock()
                    nowMillis.value = current
                    val delayMillis = (nextDayPartChangeMillis(current, zone) - current).coerceAtLeast(1L)
                    delay(delayMillis)
                    val after = clock()
                    // A stopped clock (for example in a test) ends the loop.
                    if (after <= current) break
                    nowMillis.value = after
                }
            }
    }

    private fun load() {
        loadJob?.cancel()
        error.value = false
        loadingVisible.value = false
        loadJob =
            viewModelScope.launch {
                try {
                    combine(deskFlow, bookCountFlow, highlightsFlow, booksFlow) { desk, count, highlights, books ->
                        HomeContent(desk, count, highlights, books)
                    }.collect { newContent ->
                        content.value = newContent
                        error.value = false
                    }
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    error.value = true
                }
            }
    }

    private fun resolveHighlight(
        currentContent: HomeContent,
        nowMillis: Long,
    ): HomeHighlight? {
        val annotations = currentContent.highlights
        if (annotations.isEmpty()) return null
        val day = dayKey(nowMillis, zone)
        val storedId = highlightStore.chosenId(day)
        val chosen =
            annotations.firstOrNull { it.id == storedId }
                ?: annotations[stableIndex(day, annotations.size)].also { highlightStore.remember(day, it.id) }
        val quote = chosen.selectedText?.takeIf { it.isNotBlank() } ?: chosen.content
        if (quote.isBlank()) return null
        val book = currentContent.books.firstOrNull { it.id == chosen.bookId }
        return HomeHighlight(
            annotationId = chosen.id,
            bookId = chosen.bookId,
            bookTitle = book?.title.orEmpty(),
            author = book?.author,
            quote = quote,
            pen = chosen.highlightColour,
            passage = chosen.passageTitle,
            monthName = monthName(chosen.createdAtMillis, localeProvider(), zone),
        )
    }

    private fun stateFor(
        launch: LaunchState,
        status: SyncStatus,
        pulledNow: Boolean,
        currentContent: HomeContent?,
        hasError: Boolean,
        showLoading: Boolean,
    ): HomeUiState {
        val now = clock()
        return HomeUiState(
            reconnect = (launch as? LaunchState.Home)?.reconnect,
            syncing = status.running,
            refreshing = status.running && pulledNow,
            loaded = currentContent != null,
            loading = showLoading && currentContent == null && !hasError,
            error = hasError && currentContent == null,
            greetingDay = dayName(now, localeProvider(), zone),
            greetingPart = dayPart(now, zone),
            current = currentContent?.desk?.current,
            openBooks = currentContent?.desk?.open.orEmpty(),
            hasAnyBooks = (currentContent?.bookCount ?: 0) > 0,
            highlight = currentContent?.let { resolveHighlight(it, now) },
        )
    }

    val state: StateFlow<HomeUiState> =
        combine(
            launchState,
            syncStatus,
            pulled,
            nowMillis,
        ) { launch, status, pulledNow, now ->
            Quad(launch, status, pulledNow, now)
        }.combine(
            combine(content, error, loadingVisible) { currentContent, hasError, showLoading ->
                Triple(currentContent, hasError, showLoading)
            },
        ) { (launch, status, pulledNow, _), (currentContent, hasError, showLoading) ->
            stateFor(launch, status, pulledNow, currentContent, hasError, showLoading)
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue =
                HomeUiState(
                    reconnect = (launchState.value as? LaunchState.Home)?.reconnect,
                    syncing = syncStatus.value.running,
                    greetingDay = dayName(clock(), localeProvider(), zone),
                    greetingPart = dayPart(clock(), zone),
                ),
        )

    private data class Quad<A, B, C, D>(
        val first: A,
        val second: B,
        val third: C,
        val fourth: D,
    )

    /** Pull to refresh: shows the pull spinner and asks the container for a sync now. */
    fun refresh() {
        pulled.value = true
        onRefresh()
    }

    /** Tries the local reads again after an unexpected database error. */
    fun retry() {
        load()
    }

    companion object {
        const val LOADING_DELAY_MILLIS = 300L
    }
}
