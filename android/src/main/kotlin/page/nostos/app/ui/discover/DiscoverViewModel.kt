package page.nostos.app.ui.discover

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import page.nostos.shared.repository.BookSummary
import page.nostos.shared.repository.DiscoverCollectionOption
import page.nostos.shared.repository.DiscoverMood
import page.nostos.shared.repository.DiscoverPick
import page.nostos.shared.repository.DiscoverPreferences
import page.nostos.shared.repository.DiscoverPreferencesPatch
import page.nostos.shared.repository.DiscoverShelfPick
import page.nostos.shared.repository.DiscoverSnapshot
import page.nostos.shared.repository.ReadingListDraft
import page.nostos.shared.repository.ReadingListEntry
import page.nostos.shared.util.isbn13FromIsbn10
import page.nostos.shared.util.normalizeIsbn
import java.text.Normalizer
import java.util.Locale

/** How one pick stands in the local To read list. */
enum class DiscoverPickTier {
    None,
    NextUp,
    Someday,
}

/** One pick with its live local To read state. */
data class DiscoverPickUi(
    val pick: DiscoverPick,
    val tier: DiscoverPickTier = DiscoverPickTier.None,
    /** The local To read row id when this phone already has the book on its list. */
    val localEntryId: String? = null,
    /** The pick's library book id, only when that book is in the local library. */
    val ownedBookId: String? = null,
)

/** One book already waiting on a shelf or in To read. */
data class DiscoverShelfUi(
    val pick: DiscoverShelfPick,
    val entryId: String? = null,
    val bookId: String? = null,
)

/** One immutable state for the Discover screen. */
data class DiscoverUiState(
    val selectedMood: DiscoverMood = DiscoverMood.All,
    val seed: Int = 0,
    /** True when a cached snapshot exists for the selected mood. */
    val loaded: Boolean = false,
    val refreshing: Boolean = false,
    /** True when the last refresh failed or the phone is offline. */
    val stale: Boolean = false,
    val preferences: DiscoverPreferences = DiscoverPreferences(),
    val libraryBookCount: Int = 0,
    val usingLibrarySignals: Boolean = false,
    val spotlight: DiscoverPickUi? = null,
    val table: List<DiscoverPickUi> = emptyList(),
    val waitingOnShelves: List<DiscoverShelfUi> = emptyList(),
    val collections: List<DiscoverCollectionOption> = emptyList(),
    val pendingCount: Int = 0,
    val fetchedAtMillis: Long? = null,
    val tuneOpen: Boolean = false,
    val saveFailed: Boolean = false,
) {
    val hasPicks: Boolean get() = spotlight != null || table.isNotEmpty()

    val customizationCount: Int
        get() {
            var count = 0
            if (!preferences.useLibrary) {
                count += 1
            } else if (!preferences.useNotes) {
                count += 1
            }
            if (!preferences.includeShelves) count += 1
            if (preferences.instantOnly) count += 1
            if (!preferences.includeAudio) count += 1
            count += preferences.excludedCollectionIds.size
            return count
        }
}

@OptIn(ExperimentalCoroutinesApi::class)
class DiscoverViewModel(
    private val observeSnapshot: (DiscoverMood) -> Flow<DiscoverSnapshot?>,
    private val observePreferences: () -> Flow<DiscoverPreferences?>,
    private val observePendingDismissKeys: () -> Flow<Set<String>>,
    private val observePendingCount: () -> Flow<Int>,
    private val observeReadingList: () -> Flow<List<ReadingListEntry>>,
    private val observeBooks: () -> Flow<List<BookSummary>>,
    private val writePreferences: suspend (DiscoverPreferencesPatch) -> Unit,
    private val dismissPickLocally: suspend (String) -> Unit,
    private val resetPreferencesLocally: suspend () -> Unit,
    private val refreshRemote: suspend (DiscoverMood, Int) -> Boolean,
    private val saveReadingListEntry: suspend (ReadingListDraft) -> String?,
    private val setNextUp: suspend (String, Boolean) -> Boolean,
    private val onPendingChange: () -> Unit = {},
    private val isOnline: () -> Boolean = { true },
) : ViewModel() {
    private data class DiscoverBase(
        val snapshot: DiscoverSnapshot?,
        val preferences: DiscoverPreferences?,
        val pendingDismissKeys: Set<String>,
    )

    private data class DiscoverLibrary(
        val readingList: List<ReadingListEntry>,
        val books: List<BookSummary>,
        val pendingCount: Int,
    )

    private data class DiscoverFlags(
        val mood: DiscoverMood,
        val seed: Int,
        val refreshing: Boolean,
        val stale: Boolean,
        val tuneOpen: Boolean,
        val saveFailed: Boolean,
    )

    private val mood = MutableStateFlow(DiscoverMood.All)
    private val seed = MutableStateFlow(0)
    private val refreshing = MutableStateFlow(false)
    private val stale = MutableStateFlow(false)
    private val tuneOpen = MutableStateFlow(false)
    private val saveFailed = MutableStateFlow(false)
    private var lastKnownCollections: List<DiscoverCollectionOption> = emptyList()
    private var refreshJob: Job? = null
    private var refreshToken = 0L
    private val inFlightSaves = mutableSetOf<String>()

    private val snapshotFlow: Flow<DiscoverSnapshot?> =
        mood.flatMapLatest { selected -> observeSnapshot(selected) }

    private val baseFlow: Flow<DiscoverBase> =
        combine(
            snapshotFlow,
            observePreferences(),
            observePendingDismissKeys(),
        ) { snapshot, preferences, dismissed ->
            DiscoverBase(snapshot, preferences, dismissed)
        }

    private val libraryFlow: Flow<DiscoverLibrary> =
        combine(
            observeReadingList(),
            observeBooks(),
            observePendingCount(),
        ) { readingList, books, pendingCount ->
            DiscoverLibrary(readingList, books, pendingCount)
        }

    private val flagsFlow: Flow<DiscoverFlags> =
        combine(
            combine(mood, seed, refreshing, stale) { selected, nextSeed, busy, isStale ->
                arrayOf<Any>(selected, nextSeed, busy, isStale)
            },
            combine(tuneOpen, saveFailed) { open, failed -> open to failed },
        ) { values, (open, failed) ->
            DiscoverFlags(
                mood = values[0] as DiscoverMood,
                seed = values[1] as Int,
                refreshing = values[2] as Boolean,
                stale = values[3] as Boolean,
                tuneOpen = open,
                saveFailed = failed,
            )
        }

    val state: StateFlow<DiscoverUiState> =
        combine(baseFlow, libraryFlow, flagsFlow) { base, library, flags ->
            buildState(base, library, flags)
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = DiscoverUiState(),
        )

    init {
        refreshFromNetwork()
    }

    /** Switches the mood, reading its cached snapshot at once and refreshing in the background. */
    fun selectMood(selected: DiscoverMood) {
        if (mood.value == selected) return
        mood.value = selected
        refreshFromNetwork()
    }

    /** Asks for the next table of picks (seed + 1). */
    fun refreshPicks() {
        seed.value += 1
        refreshFromNetwork()
    }

    /** Retries the current mood and seed. */
    fun retry() {
        refreshFromNetwork()
    }

    /** Opens or closes the Tune sheet. */
    fun openTune() {
        tuneOpen.value = true
    }

    fun closeTune() {
        tuneOpen.value = false
    }

    fun setUseLibrary(enabled: Boolean) {
        updatePreferences(DiscoverPreferencesPatch(useLibrary = enabled))
    }

    fun setUseNotes(enabled: Boolean) {
        updatePreferences(DiscoverPreferencesPatch(useNotes = enabled))
    }

    fun setIncludeShelves(enabled: Boolean) {
        updatePreferences(DiscoverPreferencesPatch(includeShelves = enabled))
    }

    fun setInstantOnly(enabled: Boolean) {
        updatePreferences(DiscoverPreferencesPatch(instantOnly = enabled))
    }

    fun setIncludeAudio(enabled: Boolean) {
        updatePreferences(DiscoverPreferencesPatch(includeAudio = enabled))
    }

    fun toggleCollectionExcluded(collectionId: String) {
        val current = state.value.preferences.excludedCollectionIds
        val updated =
            if (collectionId in current) {
                current.filterNot { it == collectionId }
            } else {
                current + collectionId
            }
        updatePreferences(DiscoverPreferencesPatch(excludedCollectionIds = updated))
    }

    /** Applies a tuning change locally, then refreshes the table from the server. */
    fun updatePreferences(patch: DiscoverPreferencesPatch) {
        viewModelScope.launch {
            val written =
                runCatching { writePreferences.invoke(patch) }
                    .isSuccess
            if (!written) {
                saveFailed.value = true
                return@launch
            }
            saveFailed.value = false
            onPendingChange()
            refreshFromNetwork()
        }
    }

    /** Restores default tuning and dismissed picks, then refreshes the table. */
    fun resetPreferences() {
        viewModelScope.launch {
            val written =
                runCatching { resetPreferencesLocally.invoke() }
                    .isSuccess
            if (!written) {
                saveFailed.value = true
                return@launch
            }
            saveFailed.value = false
            onPendingChange()
            refreshFromNetwork()
        }
    }

    /** Removes one pick at once and queues its dismissal for the server. */
    fun dismiss(pick: DiscoverPick) {
        viewModelScope.launch {
            val written =
                runCatching { dismissPickLocally.invoke(pick.key) }
                    .isSuccess
            if (written) onPendingChange()
        }
    }

    /**
     * Saves a pick to Next up or Someday, or moves an existing local To read
     * row when this phone already has it. The UI reads the live tier from the
     * local To read flow, so it updates at once even offline.
     */
    fun savePick(
        pick: DiscoverPick,
        nextUp: Boolean,
    ) {
        if (!inFlightSaves.add(pick.key)) return
        viewModelScope.launch {
            try {
                val current = state.value
                val ui =
                    current.spotlight?.takeIf { it.pick.key == pick.key }
                        ?: current.table.firstOrNull { it.pick.key == pick.key }
                saveFailed.value = false
                val saved =
                    if (ui?.localEntryId != null) {
                        runCatching { setNextUp.invoke(ui.localEntryId, nextUp) }
                            .getOrDefault(false)
                    } else {
                        val draft =
                            ReadingListDraft(
                                title = pick.title,
                                author = pick.author.trim().takeIf { it.isNotEmpty() },
                                isbn = pick.isbn?.trim()?.takeIf { it.isNotEmpty() },
                                notes = pick.why.trim().takeIf { it.isNotEmpty() },
                                recommendedBy = pick.recommendedBy.trim().takeIf { it.isNotEmpty() },
                                publishedDate = pick.publishedDate?.trim()?.takeIf { it.isNotEmpty() },
                                bookId = ui?.ownedBookId,
                                isNextUp = nextUp,
                            )
                        val id =
                            runCatching { saveReadingListEntry.invoke(draft) }
                                .getOrNull()
                        id != null
                    }
                if (saved) {
                    onPendingChange()
                } else {
                    saveFailed.value = true
                }
            } finally {
                inFlightSaves.remove(pick.key)
            }
        }
    }

    private fun refreshFromNetwork() {
        val currentMood = mood.value
        val currentSeed = seed.value
        if (!isOnline()) {
            refreshToken += 1
            refreshJob?.cancel()
            refreshing.value = false
            stale.value = true
            return
        }
        refreshJob?.cancel()
        val token = ++refreshToken
        refreshing.value = true
        refreshJob =
            viewModelScope.launch {
                val ok =
                    try {
                        refreshRemote.invoke(currentMood, currentSeed)
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (_: Throwable) {
                        false
                    }
                if (token == refreshToken) {
                    refreshing.value = false
                    stale.value = !ok
                }
            }
    }

    private fun buildState(
        base: DiscoverBase,
        library: DiscoverLibrary,
        flags: DiscoverFlags,
    ): DiscoverUiState {
        val snapshot = base.snapshot
        if (snapshot != null) {
            lastKnownCollections = snapshot.collections
        }
        val preferences =
            base.preferences
                ?: snapshot?.preferences
                ?: DiscoverPreferences()
        val dismissed = base.pendingDismissKeys
        val rawSpotlight = snapshot?.spotlight
        val rawTable = snapshot?.table.orEmpty()
        val visibleSpotlight = rawSpotlight?.takeIf { it.key !in dismissed }
        val visibleTable = rawTable.filter { it.key !in dismissed }
        val promoteFirst =
            rawSpotlight != null && visibleSpotlight == null && visibleTable.isNotEmpty()
        val spotlightPick =
            when {
                visibleSpotlight != null -> visibleSpotlight
                promoteFirst -> visibleTable.first()
                else -> null
            }
        val tablePicks =
            if (promoteFirst) visibleTable.drop(1) else visibleTable
        val booksById = library.books.associateBy { it.id }
        val nextUpEntryIds =
            library.readingList
                .filter { it.isNextUp }
                .flatMap { listOfNotNull(it.id, it.serverId) }
                .toSet()
        val spotlightUi =
            spotlightPick?.let { pick ->
                toPickUi(pick, library.readingList, booksById)
            }
        val tableUi =
            tablePicks.map { pick ->
                toPickUi(pick, library.readingList, booksById)
            }
        val shelves =
            if (!preferences.includeShelves) {
                emptyList()
            } else {
                snapshot
                    ?.waitingOnShelves
                    .orEmpty()
                    .mapNotNull { shelf ->
                        val shelfEntryId = shelf.readingListEntryId
                        if (
                            shelf.kind == "reading-list" &&
                            shelfEntryId != null &&
                            (
                                shelfEntryId in nextUpEntryIds ||
                                    library.readingList.any {
                                        it.isNextUp &&
                                            (it.id == shelfEntryId || it.serverId == shelfEntryId)
                                    }
                            )
                        ) {
                            return@mapNotNull null
                        }
                        val ownedBookId = shelf.bookId?.takeIf { it.isNotBlank() }
                        DiscoverShelfUi(
                            pick = shelf,
                            entryId = shelfEntryId,
                            bookId = ownedBookId,
                        )
                    }
            }
        return DiscoverUiState(
            selectedMood = flags.mood,
            seed = flags.seed,
            loaded = snapshot != null,
            refreshing = flags.refreshing,
            stale = flags.stale,
            preferences = preferences,
            libraryBookCount = snapshot?.libraryBookCount ?: 0,
            usingLibrarySignals = snapshot?.usingLibrarySignals ?: false,
            spotlight = spotlightUi,
            table = tableUi,
            waitingOnShelves = shelves,
            collections = snapshot?.collections ?: lastKnownCollections,
            pendingCount = library.pendingCount,
            fetchedAtMillis = snapshot?.fetchedAtMillis,
            tuneOpen = flags.tuneOpen,
            saveFailed = flags.saveFailed,
        )
    }

    private fun toPickUi(
        pick: DiscoverPick,
        entries: List<ReadingListEntry>,
        booksById: Map<String, BookSummary>,
    ): DiscoverPickUi {
        val entry = findEntry(pick, entries)
        val tier =
            when {
                entry != null -> if (entry.isNextUp) DiscoverPickTier.NextUp else DiscoverPickTier.Someday
                pick.readingListTier == "next" -> DiscoverPickTier.NextUp
                pick.readingListTier == "someday" -> DiscoverPickTier.Someday
                else -> DiscoverPickTier.None
            }
        val ownedBookId = pick.ownedBookId?.takeIf { it.isNotBlank() && booksById.containsKey(it) }
        return DiscoverPickUi(
            pick = pick,
            tier = tier,
            localEntryId = entry?.id,
            ownedBookId = ownedBookId,
        )
    }

    private fun findEntry(
        pick: DiscoverPick,
        entries: List<ReadingListEntry>,
    ): ReadingListEntry? {
        val entryId = pick.readingListEntryId?.takeIf { it.isNotBlank() }
        if (entryId != null) {
            entries
                .firstOrNull { it.id == entryId || it.serverId == entryId }
                ?.let { return it }
        }
        val owned = pick.ownedBookId?.takeIf { it.isNotBlank() }
        if (owned != null) {
            entries
                .firstOrNull { it.bookId == owned || it.linkedBookId == owned }
                ?.let { return it }
        }
        val isbnKeys = isbnKeys(pick.isbn)
        if (isbnKeys.isNotEmpty()) {
            entries
                .firstOrNull { entry ->
                    val entryKeys = isbnKeys(entry.isbn)
                    entryKeys.isNotEmpty() && entryKeys.any { it in isbnKeys }
                }?.let { return it }
        }
        val title = normalizeText(pick.title)
        val author = normalizeText(pick.author)
        if (title.isNotEmpty()) {
            entries
                .firstOrNull { entry ->
                    normalizeText(entry.title) == title &&
                        normalizeText(entry.author) == author
                }?.let { return it }
        }
        return null
    }

    private fun isbnKeys(raw: String?): Set<String> {
        val normalized = normalizeIsbn(raw) ?: return emptySet()
        if (normalized.length == 10) {
            val thirteen = isbn13FromIsbn10(normalized)
            if (thirteen != null) return setOf(normalized, thirteen)
        }
        return setOf(normalized)
    }

    private fun normalizeText(value: String?): String =
        Normalizer
            .normalize(value.orEmpty().trim(), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .lowercase(Locale.ROOT)
            .replace(Regex("[\\p{Punct}]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
}
