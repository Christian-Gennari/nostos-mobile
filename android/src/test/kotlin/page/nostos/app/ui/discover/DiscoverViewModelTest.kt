package page.nostos.app.ui.discover

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import page.nostos.app.testing.MainDispatcherRule
import page.nostos.shared.repository.BookSummary
import page.nostos.shared.repository.DiscoverBook
import page.nostos.shared.repository.DiscoverBookFetch
import page.nostos.shared.repository.DiscoverCopy
import page.nostos.shared.repository.DiscoverPick
import page.nostos.shared.repository.DiscoverPreferences
import page.nostos.shared.repository.DiscoverPreferencesPatch
import page.nostos.shared.repository.DiscoverSection
import page.nostos.shared.repository.DiscoverSnapshot
import page.nostos.shared.repository.ReadingListDraft
import page.nostos.shared.repository.ReadingListEntry

@OptIn(ExperimentalCoroutinesApi::class)
class DiscoverViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private fun pick(title: String) =
        DiscoverPick(
            key = "book:author|${title.lowercase()}",
            title = title,
            author = "An Author",
            isbn = "9780140135589",
            publishedDate = "1977",
            why = "Cited in 4 of your books.",
            recommendedBy = "After Virtue",
        )

    private fun snapshot(
        seed: Int = 0,
        booksRead: Int = 9,
        detailsPending: Boolean = false,
        titles: List<String> = listOf("Reasons and Persons", "Natural Goodness"),
    ) = DiscoverSnapshot(
        seed = seed,
        preferences = DiscoverPreferences(),
        spotlight = pick("Ethics"),
        sections = listOf(DiscoverSection(id = "cited", title = "Cited", picks = titles.map(::pick))),
        collections = emptyList(),
        fetchedAtMillis = 1_790_000_000_000L,
        booksRead = booksRead,
        booksTotal = 9,
        detailsPending = detailsPending,
    )

    private val snapshots = MutableStateFlow<DiscoverSnapshot?>(null)
    private val preferences = MutableStateFlow<DiscoverPreferences?>(null)
    private val pendingDismissals = MutableStateFlow<Set<String>>(emptySet())
    private val entries = MutableStateFlow<List<ReadingListEntry>>(emptyList())
    private val books = MutableStateFlow<List<BookSummary>>(emptyList())

    /** What the server answers, in order; the last one again after that. A null is a failure. */
    private var answers: List<DiscoverSnapshot?> = listOf(snapshot())
    private val askedSeeds = mutableListOf<Int>()
    private var online = true
    private var pendingChanges = 0
    private var writeFails = false

    private fun TestScope.listModel(): DiscoverViewModel {
        val model =
            DiscoverViewModel(
                observeSnapshot = { snapshots },
                observePreferences = { preferences },
                observePendingDismissKeys = { pendingDismissals },
                observeReadingList = { entries },
                observeBooks = { books },
                writePreferences = { patch: DiscoverPreferencesPatch ->
                    if (writeFails) error("disk full")
                    preferences.value = DiscoverPreferences(excludedCollectionIds = patch.excludedCollectionIds.orEmpty())
                },
                resetPreferencesLocally = { preferences.value = DiscoverPreferences() },
                refreshRemote = { seed ->
                    val answer = answers[minOf(askedSeeds.size, answers.lastIndex)]
                    askedSeeds += seed
                    answer?.copy(seed = seed)?.also { snapshots.value = it }
                },
                onPendingChange = { pendingChanges += 1 },
                isOnline = { online },
            )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.state.collect {} }
        runCurrent()
        return model
    }

    @Test
    fun nothingIsShownUntilEveryBookIsRead() =
        runTest(mainDispatcherRule.dispatcher) {
            answers = listOf(snapshot(booksRead = 4), snapshot())
            val model = listModel()
            assertFalse(model.state.value.loaded)
            assertEquals(4, model.state.value.booksRead)

            advanceTimeBy(1_000)
            runCurrent()
            assertTrue(model.state.value.loaded)
            assertFalse(model.state.value.refreshing)
            assertEquals(2, askedSeeds.size)
        }

    @Test
    fun booksShowWhileDescriptionsStillArrive() =
        runTest(mainDispatcherRule.dispatcher) {
            answers = listOf(snapshot(detailsPending = true), snapshot())
            val model = listModel()
            assertTrue(model.state.value.loaded)
            assertFalse(model.state.value.refreshing)

            advanceTimeBy(10_000)
            runCurrent()
            assertEquals("asks once more and then stops", 2, askedSeeds.size)
        }

    @Test
    fun theLastPageOpensOfflineAndSaysSo() =
        runTest(mainDispatcherRule.dispatcher) {
            snapshots.value = snapshot(seed = 3)
            online = false
            val model = listModel()
            assertTrue(model.state.value.loaded)
            assertTrue(model.state.value.stale)
            assertTrue(askedSeeds.isEmpty())

            online = true
            model.retry()
            runCurrent()
            assertEquals("the reader's own page", listOf(3), askedSeeds)
            assertFalse(model.state.value.stale)
        }

    @Test
    fun aFailedRefreshKeepsTheBooks() =
        runTest(mainDispatcherRule.dispatcher) {
            snapshots.value = snapshot()
            answers = listOf(null)
            val model = listModel()
            assertTrue(model.state.value.loaded)
            assertTrue(model.state.value.stale)
            assertFalse(model.state.value.refreshing)
        }

    @Test
    fun showOthersAsksForTheNextPage() =
        runTest(mainDispatcherRule.dispatcher) {
            val model = listModel()
            model.showOthers()
            runCurrent()
            assertEquals(listOf(0, 1), askedSeeds)
        }

    @Test
    fun aDismissedBookIsGoneAtOnce() =
        runTest(mainDispatcherRule.dispatcher) {
            val model = listModel()
            pendingDismissals.value = setOf(pick("Ethics").key, pick("Natural Goodness").key)
            runCurrent()
            assertNull(model.state.value.spotlight)
            assertEquals(
                listOf("Reasons and Persons"),
                model.state.value.sections
                    .single()
                    .picks
                    .map { it.title },
            )
        }

    @Test
    fun aCollectionIsLeftOutAndTakenBackIn() =
        runTest(mainDispatcherRule.dispatcher) {
            val model = listModel()
            model.showOthers()
            model.toggleCollection("work")
            runCurrent()
            assertEquals(listOf("work"), model.state.value.excludedCollectionIds)
            assertEquals("starts from the first page again", 0, askedSeeds.last())
            assertEquals(1, pendingChanges)

            model.toggleCollection("work")
            runCurrent()
            assertTrue(
                model.state.value.excludedCollectionIds
                    .isEmpty(),
            )

            writeFails = true
            model.toggleCollection("work")
            runCurrent()
            assertTrue(model.state.value.saveFailed)
        }

    // ---- one book ---------------------------------------------------------

    private val bookPage = MutableStateFlow<DiscoverBook?>(null)
    private val savedDrafts = mutableListOf<ReadingListDraft>()
    private val dismissed = mutableListOf<String>()
    private val imported = mutableListOf<DiscoverCopy>()
    private var pageFetch = DiscoverBookFetch.Saved
    private var copies: List<DiscoverCopy>? = emptyList()

    private fun TestScope.bookModel(): DiscoverBookViewModel {
        val model =
            DiscoverBookViewModel(
                title = "Ethics",
                author = "An Author",
                observeBook = { _, _ -> bookPage },
                observeSnapshot = { snapshots },
                observeReadingList = { entries },
                observeBooks = { books },
                refreshBook = { _, _ ->
                    if (pageFetch == DiscoverBookFetch.Saved) {
                        bookPage.value = DiscoverBook(pick = pick("Ethics").copy(why = "4 of your books name this one."))
                    }
                    pageFetch
                },
                findCopies = { _, _ -> copies },
                importCopy = { copy -> imported.add(copy) },
                saveReadingListEntry = { draft ->
                    savedDrafts += draft
                    entries.value = listOf(ReadingListEntry(id = "entry-1", title = draft.title, author = draft.author))
                    "entry-1"
                },
                dismissPick = { key -> dismissed += key },
                onPendingChange = { pendingChanges += 1 },
            )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.state.collect {} }
        runCurrent()
        return model
    }

    @Test
    fun theReasonStaysTheOneThatBroughtTheReaderHere() =
        runTest(mainDispatcherRule.dispatcher) {
            snapshots.value = snapshot()
            val model = bookModel()
            assertEquals(
                "Cited in 4 of your books.",
                model.state.value.ui.pick.why,
            )
            assertFalse(model.state.value.loading)
        }

    @Test
    fun aPageThatWasNeverOpenedNeedsAConnection() =
        runTest(mainDispatcherRule.dispatcher) {
            pageFetch = DiscoverBookFetch.NoAnswer
            val model = bookModel()
            assertTrue(model.state.value.unavailable)

            pageFetch = DiscoverBookFetch.Saved
            model.refresh()
            runCurrent()
            assertFalse(model.state.value.unavailable)
        }

    @Test
    fun anOlderServerIsNotCalledAMissingConnection() =
        runTest(mainDispatcherRule.dispatcher) {
            pageFetch = DiscoverBookFetch.NotOnServer
            snapshots.value = snapshot().copy(spotlight = pick("Ethics").copy(description = "A short account."))
            val model = bookModel()
            assertTrue(model.state.value.notOnServer)
            assertFalse(model.state.value.unavailable)
            assertEquals(
                "A short account.",
                model.state.value.ui.pick.description,
            )
        }

    @Test
    fun savingKeepsTheReasonAndShowsInToRead() =
        runTest(mainDispatcherRule.dispatcher) {
            snapshots.value = snapshot()
            val model = bookModel()
            model.save()
            model.save()
            runCurrent()
            val draft = savedDrafts.single()
            assertEquals("Cited in 4 of your books.", draft.notes)
            assertEquals("After Virtue", draft.recommendedBy)
            assertFalse(draft.isNextUp)
            assertTrue(model.state.value.ui.inToRead)
            assertEquals(1, pendingChanges)
        }

    @Test
    fun findingACopyTellsWhatItFound() =
        runTest(mainDispatcherRule.dispatcher) {
            val model = bookModel()
            model.findCopy()
            runCurrent()
            assertEquals(DiscoverCopies.NoneFree, model.state.value.copies)

            copies = null
            model.findCopy()
            runCurrent()
            assertEquals(DiscoverCopies.Failed, model.state.value.copies)

            val copy = DiscoverCopy("gutenberg", "Project Gutenberg", "158", "Emma", isAudiobook = false)
            copies = listOf(copy)
            model.findCopy()
            runCurrent()
            assertEquals(DiscoverCopies.Found(listOf(copy)), model.state.value.copies)
            model.getCopy(copy)
            runCurrent()
            assertEquals(listOf(copy), imported)
            assertEquals(DiscoverCopies.OnItsWay, model.state.value.copies)
        }

    @Test
    fun notForMeDismissesAndLeaves() =
        runTest(mainDispatcherRule.dispatcher) {
            val model = bookModel()
            var left = false
            model.notForMe { left = true }
            runCurrent()
            assertEquals(listOf("book:author|ethics"), dismissed)
            assertTrue(left)
        }
}
