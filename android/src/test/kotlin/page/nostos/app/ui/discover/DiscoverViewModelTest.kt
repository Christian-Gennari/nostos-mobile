package page.nostos.app.ui.discover

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import page.nostos.app.testing.MainDispatcherRule
import page.nostos.app.testing.SampleData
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

@OptIn(ExperimentalCoroutinesApi::class)
class DiscoverViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val ownedBook =
        SampleData.summaries
            .first()
            .copy(
                id = "owned-book",
                title = "Middlemarch",
                author = "George Eliot",
                isbn = "9780141018980",
            )

    private fun pick(
        key: String,
        title: String = "Title $key",
        author: String = "Author $key",
        isbn: String? = null,
        publishedDate: String? = null,
        why: String = "Why $key",
        recommendedBy: String = "Editors",
        readingListEntryId: String? = null,
        readingListTier: String? = null,
        ownedBookId: String? = null,
        coverUrl: String? = null,
    ): DiscoverPick =
        DiscoverPick(
            key = key,
            title = title,
            author = author,
            isbn = isbn,
            publishedDate = publishedDate,
            lengthLabel = "~4h",
            formatLabel = "Ebook",
            mediaKind = "ebook",
            sourceLabel = "Editorial shelf",
            why = why,
            signal = "Signal $key",
            recommendedBy = recommendedBy,
            isInstantDownload = true,
            coverUrl = coverUrl,
            readingListEntryId = readingListEntryId,
            readingListTier = readingListTier,
            ownedBookId = ownedBookId,
        )

    private fun snapshot(
        mood: DiscoverMood = DiscoverMood.All,
        spotlight: DiscoverPick? = pick("spotlight"),
        table: List<DiscoverPick> = emptyList(),
        shelves: List<DiscoverShelfPick> = emptyList(),
        preferences: DiscoverPreferences = DiscoverPreferences(),
        collections: List<DiscoverCollectionOption> = emptyList(),
    ): DiscoverSnapshot =
        DiscoverSnapshot(
            mood = mood,
            seed = 0,
            preferences = preferences,
            libraryBookCount = 24,
            usingLibrarySignals = true,
            spotlight = spotlight,
            table = table,
            waitingOnShelves = shelves,
            collections = collections,
            fetchedAtMillis = 1_790_000_000_000L,
        )

    private inner class Fixture {
        val snapshots = MutableStateFlow<Map<DiscoverMood, DiscoverSnapshot?>>(emptyMap())
        val preferences = MutableStateFlow<DiscoverPreferences?>(null)
        val pendingDismissKeys = MutableStateFlow<Set<String>>(emptySet())
        val pendingCount = MutableStateFlow(0)
        val entries = MutableStateFlow<List<ReadingListEntry>>(emptyList())
        val books = MutableStateFlow<List<BookSummary>>(listOf(ownedBook))

        val preferencePatches = mutableListOf<DiscoverPreferencesPatch>()
        val dismissedKeys = mutableListOf<String>()
        var resets = 0
        val refreshCalls = mutableListOf<Pair<DiscoverMood, Int>>()
        val savedDrafts = mutableListOf<ReadingListDraft>()
        val nextUpCalls = mutableListOf<Pair<String, Boolean>>()
        var pendingChanges = 0
        var refreshResult = true
        var online = true

        fun create(): DiscoverViewModel =
            DiscoverViewModel(
                observeSnapshot = { mood -> snapshots.map { it[mood] } },
                observePreferences = { preferences },
                observePendingDismissKeys = { pendingDismissKeys },
                observePendingCount = { pendingCount },
                observeReadingList = { entries },
                observeBooks = { books },
                writePreferences = { patch ->
                    preferencePatches += patch
                    val current = preferences.value ?: DiscoverPreferences.Default
                    preferences.value =
                        current.copy(
                            useLibrary = patch.useLibrary ?: current.useLibrary,
                            useNotes = patch.useNotes ?: current.useNotes,
                            includeShelves = patch.includeShelves ?: current.includeShelves,
                            instantOnly = patch.instantOnly ?: current.instantOnly,
                            includeAudio = patch.includeAudio ?: current.includeAudio,
                            excludedCollectionIds =
                                patch.excludedCollectionIds ?: current.excludedCollectionIds,
                        )
                },
                dismissPickLocally = { key ->
                    dismissedKeys += key
                    pendingDismissKeys.value = pendingDismissKeys.value + key
                },
                resetPreferencesLocally = {
                    resets += 1
                    preferences.value = DiscoverPreferences.Default
                    pendingDismissKeys.value = emptySet()
                },
                refreshRemote = { mood, seedValue ->
                    refreshCalls += mood to seedValue
                    if (refreshResult) {
                        preferences.value = preferences.value ?: DiscoverPreferences.Default
                    }
                    refreshResult
                },
                saveReadingListEntry = { draft ->
                    savedDrafts += draft
                    val id = "saved-${savedDrafts.size}"
                    val entry =
                        ReadingListEntry(
                            id = id,
                            title = draft.title,
                            author = draft.author,
                            isbn = draft.isbn,
                            notes = draft.notes,
                            recommendedBy = draft.recommendedBy,
                            publishedDate = draft.publishedDate,
                            bookId = draft.bookId,
                            isNextUp = draft.isNextUp,
                            nextPosition = if (draft.isNextUp) 0 else null,
                        )
                    entries.value = entries.value + entry
                    id
                },
                setNextUp = { id, nextUp ->
                    nextUpCalls += id to nextUp
                    entries.value =
                        entries.value.map { entry ->
                            if (entry.id == id) {
                                entry.copy(
                                    isNextUp = nextUp,
                                    nextPosition = if (nextUp) 0 else null,
                                )
                            } else {
                                entry
                            }
                        }
                    true
                },
                onPendingChange = { pendingChanges += 1 },
                isOnline = { online },
            )
    }

    private fun kotlinx.coroutines.test.TestScope.start(viewModel: DiscoverViewModel) {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.state.collect {}
        }
        runCurrent()
    }

    @Test
    fun derivesLiveTiersByEntryIdIsbnTitleAuthorAndServerFallback(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            fixture.snapshots.value =
                mapOf(
                    DiscoverMood.All to
                        snapshot(
                            spotlight =
                                pick(
                                    "spot",
                                    title = "Spotlight",
                                    readingListEntryId = "server-entry",
                                ),
                            table =
                                listOf(
                                    pick(
                                        "isbn",
                                        title = "ISBN Pick",
                                        author = "Someone",
                                        isbn = "0141018984",
                                    ),
                                    pick(
                                        "title",
                                        title = "The  Rings of Saturn!",
                                        author = "W. G. Sebald",
                                    ),
                                    pick(
                                        "fallback",
                                        title = "Fallback",
                                        author = "Other",
                                        readingListTier = "someday",
                                    ),
                                    pick("none", title = "None", author = "Nobody"),
                                ),
                        ),
                )
            fixture.entries.value =
                listOf(
                    ReadingListEntry(
                        id = "local-spot",
                        serverId = "server-entry",
                        title = "Other title",
                        isNextUp = true,
                        nextPosition = 0,
                    ),
                    ReadingListEntry(
                        id = "local-isbn",
                        title = "Different title",
                        isbn = "9780141018980",
                        isNextUp = false,
                    ),
                    ReadingListEntry(
                        id = "local-title",
                        title = "the rings of saturn",
                        author = "w g sebald",
                        isNextUp = true,
                        nextPosition = 1,
                    ),
                )
            val viewModel = fixture.create()
            start(viewModel)

            val state = viewModel.state.value
            assertEquals(DiscoverPickTier.NextUp, state.spotlight?.tier)
            assertEquals("local-spot", state.spotlight?.localEntryId)
            assertEquals(DiscoverPickTier.Someday, state.table[0].tier)
            assertEquals("local-isbn", state.table[0].localEntryId)
            assertEquals(DiscoverPickTier.NextUp, state.table[1].tier)
            assertEquals("local-title", state.table[1].localEntryId)
            assertEquals(DiscoverPickTier.Someday, state.table[2].tier)
            assertNull(state.table[2].localEntryId)
            assertEquals(DiscoverPickTier.None, state.table[3].tier)
            assertTrue(state.loaded)
            assertEquals(24, state.libraryBookCount)
        }

    @Test
    fun pendingDismissHidesSpotlightAndPromotesTheNextPick(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            fixture.snapshots.value =
                mapOf(
                    DiscoverMood.All to
                        snapshot(
                            spotlight = pick("spot"),
                            table = listOf(pick("first"), pick("second")),
                        ),
                )
            fixture.pendingDismissKeys.value = setOf("spot")
            val viewModel = fixture.create()
            start(viewModel)

            val state = viewModel.state.value
            assertEquals("first", state.spotlight?.pick?.key)
            assertEquals(listOf("second"), state.table.map { it.pick.key })
        }

    @Test
    fun dismissQueuesKeyAndUpdatesTheTableImmediately(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val spotlightPick = pick("spot")
            val firstTable = pick("first")
            fixture.snapshots.value =
                mapOf(
                    DiscoverMood.All to
                        snapshot(
                            spotlight = spotlightPick,
                            table = listOf(firstTable),
                        ),
                )
            val viewModel = fixture.create()
            start(viewModel)
            assertEquals(
                "spot",
                viewModel.state.value.spotlight
                    ?.pick
                    ?.key,
            )

            viewModel.dismiss(spotlightPick)
            runCurrent()

            assertEquals(listOf("spot"), fixture.dismissedKeys)
            assertEquals(1, fixture.pendingChanges)
            assertEquals(
                "first",
                viewModel.state.value.spotlight
                    ?.pick
                    ?.key,
            )
            assertTrue(
                viewModel.state.value.table
                    .isEmpty(),
            )
        }

    @Test
    fun savePickCreatesDraftLinksOwnedBookOnlyWhenLocalAndUpdatesTierImmediately(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val localOwned =
                pick(
                    key = "local-owned",
                    title = "Owned Pick",
                    author = "Author",
                    isbn = "9780141018980",
                    publishedDate = "1871",
                    why = "Because you loved Middlemarch",
                    recommendedBy = "Nostos editors",
                    ownedBookId = ownedBook.id,
                )
            val missingOwned =
                pick(
                    key = "missing-owned",
                    title = "Missing Book",
                    ownedBookId = "not-in-library",
                )
            fixture.snapshots.value =
                mapOf(
                    DiscoverMood.All to
                        snapshot(
                            spotlight = localOwned,
                            table = listOf(missingOwned),
                        ),
                )
            val viewModel = fixture.create()
            start(viewModel)

            viewModel.savePick(localOwned, true)
            runCurrent()

            val firstDraft = fixture.savedDrafts.single()
            assertEquals("Owned Pick", firstDraft.title)
            assertEquals("Author", firstDraft.author)
            assertEquals("9780141018980", firstDraft.isbn)
            assertEquals("Because you loved Middlemarch", firstDraft.notes)
            assertEquals("Nostos editors", firstDraft.recommendedBy)
            assertEquals("1871", firstDraft.publishedDate)
            assertEquals(ownedBook.id, firstDraft.bookId)
            assertTrue(firstDraft.isNextUp)
            assertEquals(1, fixture.pendingChanges)
            assertEquals(
                DiscoverPickTier.NextUp,
                viewModel.state.value.spotlight
                    ?.tier,
            )
            assertEquals(
                "saved-1",
                viewModel.state.value.spotlight
                    ?.localEntryId,
            )

            viewModel.savePick(localOwned, false)
            runCurrent()
            assertEquals(listOf("saved-1" to false), fixture.nextUpCalls)
            assertEquals(1, fixture.savedDrafts.size)
            assertEquals(
                DiscoverPickTier.Someday,
                viewModel.state.value.spotlight
                    ?.tier,
            )

            viewModel.savePick(missingOwned, false)
            runCurrent()
            assertEquals(2, fixture.savedDrafts.size)
            assertNull(fixture.savedDrafts[1].bookId)
            assertFalse(fixture.savedDrafts[1].isNextUp)
            assertEquals(
                DiscoverPickTier.Someday,
                viewModel.state.value.table
                    .single()
                    .tier,
            )
        }

    @Test
    fun moodChipAndRefreshChangeQueryAndKeepCachedSnapshotOnOfflineFailure(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            fixture.snapshots.value =
                mapOf(
                    DiscoverMood.All to snapshot(spotlight = pick("all")),
                    DiscoverMood.Essays to snapshot(mood = DiscoverMood.Essays, spotlight = pick("essays")),
                )
            val viewModel = fixture.create()
            start(viewModel)
            assertEquals(listOf(DiscoverMood.All to 0), fixture.refreshCalls)
            assertEquals(
                "all",
                viewModel.state.value.spotlight
                    ?.pick
                    ?.key,
            )

            viewModel.selectMood(DiscoverMood.Essays)
            runCurrent()
            assertEquals(DiscoverMood.Essays, viewModel.state.value.selectedMood)
            assertEquals(
                "essays",
                viewModel.state.value.spotlight
                    ?.pick
                    ?.key,
            )
            assertEquals(DiscoverMood.Essays to 0, fixture.refreshCalls.last())

            viewModel.refreshPicks()
            runCurrent()
            assertEquals(1, viewModel.state.value.seed)
            assertEquals(DiscoverMood.Essays to 1, fixture.refreshCalls.last())

            fixture.refreshResult = false
            viewModel.refreshPicks()
            runCurrent()
            assertEquals(2, viewModel.state.value.seed)
            assertTrue(viewModel.state.value.stale)
            assertTrue(viewModel.state.value.loaded)
            assertEquals(
                "essays",
                viewModel.state.value.spotlight
                    ?.pick
                    ?.key,
            )

            fixture.online = false
            val callsBefore = fixture.refreshCalls.size
            viewModel.retry()
            runCurrent()
            assertEquals(callsBefore, fixture.refreshCalls.size)
            assertTrue(viewModel.state.value.stale)
        }

    @Test
    fun initialOfflineWithoutSnapshotIsUnloadedAndStaleUntilRetry(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            fixture.online = false
            val viewModel = fixture.create()
            start(viewModel)

            assertFalse(viewModel.state.value.loaded)
            assertTrue(viewModel.state.value.stale)
            assertTrue(fixture.refreshCalls.isEmpty())

            fixture.online = true
            fixture.snapshots.value = mapOf(DiscoverMood.All to snapshot())
            viewModel.retry()
            runCurrent()
            assertTrue(viewModel.state.value.loaded)
            assertFalse(viewModel.state.value.stale)
            assertEquals(1, fixture.refreshCalls.size)
        }

    @Test
    fun tunePreferencesApplyLocallyIncludingCollectionsAndReset(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            fixture.preferences.value = DiscoverPreferences.Default
            fixture.snapshots.value =
                mapOf(
                    DiscoverMood.All to
                        snapshot(
                            collections =
                                listOf(
                                    DiscoverCollectionOption("c1", "Classics", 8),
                                    DiscoverCollectionOption("c2", "Work", 4),
                                ),
                        ),
                )
            val viewModel = fixture.create()
            start(viewModel)

            viewModel.openTune()
            runCurrent()
            assertTrue(viewModel.state.value.tuneOpen)

            viewModel.setUseLibrary(false)
            runCurrent()
            assertEquals(false, fixture.preferencePatches.last().useLibrary)
            assertFalse(viewModel.state.value.preferences.useLibrary)
            assertTrue(viewModel.state.value.customizationCount >= 1)

            viewModel.setUseNotes(false)
            runCurrent()
            assertEquals(false, fixture.preferencePatches.last().useNotes)

            viewModel.setIncludeShelves(false)
            runCurrent()
            assertFalse(viewModel.state.value.preferences.includeShelves)

            viewModel.setInstantOnly(true)
            runCurrent()
            assertTrue(viewModel.state.value.preferences.instantOnly)

            viewModel.setIncludeAudio(false)
            runCurrent()
            assertFalse(viewModel.state.value.preferences.includeAudio)

            viewModel.toggleCollectionExcluded("c1")
            runCurrent()
            assertEquals(listOf("c1"), viewModel.state.value.preferences.excludedCollectionIds)
            viewModel.toggleCollectionExcluded("c2")
            runCurrent()
            assertEquals(listOf("c1", "c2"), viewModel.state.value.preferences.excludedCollectionIds)
            viewModel.toggleCollectionExcluded("c1")
            runCurrent()
            assertEquals(listOf("c2"), viewModel.state.value.preferences.excludedCollectionIds)

            val refreshesBeforeReset = fixture.refreshCalls.size
            viewModel.resetPreferences()
            runCurrent()
            assertEquals(1, fixture.resets)
            assertEquals(DiscoverPreferences.Default, viewModel.state.value.preferences)
            assertEquals(refreshesBeforeReset + 1, fixture.refreshCalls.size)
            assertTrue(fixture.pendingChanges > 0)

            viewModel.closeTune()
            runCurrent()
            assertFalse(viewModel.state.value.tuneOpen)
        }

    @Test
    fun shelvesHonorIncludeShelvesAndHideEntriesMovedToNextUp(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val libraryShelf =
                DiscoverShelfPick(
                    kind = "library",
                    title = "Middlemarch",
                    bookId = ownedBook.id,
                    why = "Unread",
                    originLabel = "Unread",
                )
            val readingShelf =
                DiscoverShelfPick(
                    kind = "reading-list",
                    title = "Invisible Cities",
                    readingListEntryId = "list-1",
                    why = "Someday",
                    originLabel = "To read",
                )
            fixture.snapshots.value =
                mapOf(DiscoverMood.All to snapshot(spotlight = null, shelves = listOf(libraryShelf, readingShelf)))
            fixture.preferences.value = DiscoverPreferences.Default
            val viewModel = fixture.create()
            start(viewModel)
            assertEquals(
                listOf("Middlemarch", "Invisible Cities"),
                viewModel.state.value.waitingOnShelves
                    .map { it.pick.title },
            )

            fixture.preferences.value = DiscoverPreferences.Default.copy(includeShelves = false)
            runCurrent()
            assertTrue(
                viewModel.state.value.waitingOnShelves
                    .isEmpty(),
            )

            fixture.preferences.value = DiscoverPreferences.Default
            fixture.entries.value =
                listOf(ReadingListEntry(id = "local-list", serverId = "list-1", title = "Invisible Cities", isNextUp = true))
            runCurrent()
            assertEquals(
                listOf("Middlemarch"),
                viewModel.state.value.waitingOnShelves
                    .map { it.pick.title },
            )

            fixture.entries.value = emptyList()
            runCurrent()
            assertEquals(2, viewModel.state.value.waitingOnShelves.size)
            assertNull(viewModel.state.value.spotlight)
        }

    @Test
    fun collectionsSurviveUncachedMoodSwitchAndOwnedBookIdIsPreserved(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val collections =
                listOf(
                    DiscoverCollectionOption("c1", "Classics", 8),
                    DiscoverCollectionOption("c2", "Essays", 3),
                )
            fixture.snapshots.value =
                mapOf(
                    DiscoverMood.All to
                        snapshot(
                            spotlight = pick("owned", ownedBookId = ownedBook.id),
                            collections = collections,
                        ),
                )
            val viewModel = fixture.create()
            start(viewModel)

            assertEquals(collections, viewModel.state.value.collections)
            assertEquals(
                ownedBook.id,
                viewModel.state.value.spotlight
                    ?.ownedBookId,
            )

            viewModel.selectMood(DiscoverMood.Short)
            runCurrent()

            assertEquals(DiscoverMood.Short, viewModel.state.value.selectedMood)
            assertEquals(collections, viewModel.state.value.collections)
        }
}
