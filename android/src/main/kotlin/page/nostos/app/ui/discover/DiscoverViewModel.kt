package page.nostos.app.ui.discover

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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import page.nostos.shared.repository.BookSummary
import page.nostos.shared.repository.DiscoverCollectionOption
import page.nostos.shared.repository.DiscoverPreferences
import page.nostos.shared.repository.DiscoverPreferencesPatch
import page.nostos.shared.repository.DiscoverSection
import page.nostos.shared.repository.DiscoverSnapshot
import page.nostos.shared.repository.ReadingListEntry

/** One immutable state for the Discover screen. */
data class DiscoverUiState(
    /** True when there is an answer to show, from now or from the last visit. */
    val loaded: Boolean = false,
    val refreshing: Boolean = false,
    /** True when the last refresh failed or the phone is offline. */
    val stale: Boolean = false,
    /** Set while the server reads the library for the first time. */
    val booksRead: Int = 0,
    val booksTotal: Int = 0,
    val spotlight: DiscoverPickUi? = null,
    val sections: List<DiscoverSection> = emptyList(),
    val collections: List<DiscoverCollectionOption> = emptyList(),
    val excludedCollectionIds: List<String> = emptyList(),
    val dismissedCount: Int = 0,
    val collectionsOpen: Boolean = false,
    val saveFailed: Boolean = false,
) {
    val hasPicks: Boolean get() = spotlight != null || sections.isNotEmpty()

    val hasSettings: Boolean get() = collections.isNotEmpty() || dismissedCount > 0
}

/** The books that the reader's own books, notes and authors lead to. */
class DiscoverViewModel(
    observeSnapshot: () -> Flow<DiscoverSnapshot?>,
    observePreferences: () -> Flow<DiscoverPreferences?>,
    observePendingDismissKeys: () -> Flow<Set<String>>,
    observeReadingList: () -> Flow<List<ReadingListEntry>>,
    observeBooks: () -> Flow<List<BookSummary>>,
    private val writePreferences: suspend (DiscoverPreferencesPatch) -> Unit,
    private val resetPreferencesLocally: suspend () -> Unit,
    /** Fetches one page into the local database and answers with it, or null when that failed. */
    private val refreshRemote: suspend (Int) -> DiscoverSnapshot?,
    private val onPendingChange: () -> Unit = {},
    private val isOnline: () -> Boolean = { true },
) : ViewModel() {
    private data class Flags(
        val refreshing: Boolean = false,
        val stale: Boolean = false,
        val collectionsOpen: Boolean = false,
        val saveFailed: Boolean = false,
    )

    private val flags = MutableStateFlow(Flags())
    private val snapshots = observeSnapshot()
    private var seed = 0
    private var refreshJob: Job? = null

    val state: StateFlow<DiscoverUiState> =
        combine(
            combine(snapshots, observePreferences(), observePendingDismissKeys(), ::Triple),
            combine(observeReadingList(), observeBooks(), ::Pair),
            flags,
        ) { (snapshot, preferences, dismissed), (readingList, books), flags ->
            buildState(snapshot, preferences, dismissed, readingList, books, flags)
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = DiscoverUiState(refreshing = true),
        )

    init {
        viewModelScope.launch {
            // The page the reader left stays theirs when they come back.
            seed = snapshots.first()?.seed ?: 0
            refresh()
        }
    }

    fun showOthers() {
        seed += 1
        refresh()
    }

    /** Asks for the same page again. */
    fun retry() = refresh()

    fun openCollections() {
        flags.value = flags.value.copy(collectionsOpen = true)
    }

    fun closeCollections() {
        flags.value = flags.value.copy(collectionsOpen = false)
    }

    /** Follows the books of a collection, or leaves them out. */
    fun toggleCollection(collectionId: String) {
        val current = state.value.excludedCollectionIds
        val updated = if (collectionId in current) current - collectionId else current + collectionId
        change { writePreferences(DiscoverPreferencesPatch(excludedCollectionIds = updated)) }
    }

    /** Brings dismissed books and left-out collections back. */
    fun startOver() = change(resetPreferencesLocally)

    private fun change(write: suspend () -> Unit) {
        viewModelScope.launch {
            val written =
                try {
                    write()
                    true
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    false
                }
            flags.value = flags.value.copy(saveFailed = !written)
            if (!written) return@launch
            onPendingChange()
            seed = 0
            refresh()
        }
    }

    private fun refresh() {
        refreshJob?.cancel()
        if (!isOnline()) {
            flags.value = flags.value.copy(refreshing = false, stale = true)
            return
        }
        flags.value = flags.value.copy(refreshing = true)
        refreshJob =
            viewModelScope.launch {
                var failed = false
                var asked = 0
                do {
                    if (asked > 0) delay(ASK_AGAIN_MILLIS)
                    val answer =
                        try {
                            refreshRemote(seed)
                        } catch (cancellation: CancellationException) {
                            throw cancellation
                        } catch (_: Throwable) {
                            null
                        }
                    asked += 1
                    failed = answer == null
                    // Descriptions may still arrive, but there is a page to read.
                    if (answer != null && !answer.stillReading) {
                        flags.value = flags.value.copy(refreshing = false, stale = false)
                    }
                    val more = answer != null && (answer.stillReading || answer.detailsPending)
                } while (more && asked < MAX_QUESTIONS)
                flags.value = flags.value.copy(refreshing = false, stale = failed)
            }
    }

    private fun buildState(
        snapshot: DiscoverSnapshot?,
        savedPreferences: DiscoverPreferences?,
        dismissed: Set<String>,
        readingList: List<ReadingListEntry>,
        books: List<BookSummary>,
        flags: Flags,
    ): DiscoverUiState {
        val preferences = savedPreferences ?: snapshot?.preferences ?: DiscoverPreferences()
        val ready = snapshot?.takeUnless { it.stillReading }
        val booksById = books.associateBy { it.id }
        return DiscoverUiState(
            loaded = ready != null,
            refreshing = flags.refreshing,
            stale = flags.stale,
            booksRead = snapshot?.booksRead ?: 0,
            booksTotal = snapshot?.booksTotal ?: 0,
            spotlight =
                ready
                    ?.spotlight
                    ?.takeIf { it.key !in dismissed }
                    ?.let { toPickUi(it, readingList, booksById) },
            sections =
                ready
                    ?.sections
                    .orEmpty()
                    .map { section -> section.copy(picks = section.picks.filter { it.key !in dismissed }) }
                    .filter { it.picks.isNotEmpty() },
            collections = snapshot?.collections.orEmpty(),
            excludedCollectionIds = preferences.excludedCollectionIds,
            dismissedCount = preferences.dismissedCount,
            collectionsOpen = flags.collectionsOpen,
            saveFailed = flags.saveFailed,
        )
    }

    private companion object {
        /** Between two questions while the server still reads or looks things up. */
        const val ASK_AGAIN_MILLIS = 700L
        const val MAX_QUESTIONS = 60
    }
}
