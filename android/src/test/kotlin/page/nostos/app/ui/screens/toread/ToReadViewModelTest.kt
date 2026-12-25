package page.nostos.app.ui.screens.toread

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import page.nostos.app.testing.MainDispatcherRule
import page.nostos.app.testing.SampleData
import page.nostos.shared.repository.LibraryWriteFailure
import page.nostos.shared.repository.LibraryWriteKind
import page.nostos.shared.repository.LibraryWriteResult
import page.nostos.shared.repository.ReadingListDraft
import page.nostos.shared.repository.ReadingListEntry
import page.nostos.shared.repository.ReadingListSuggestedBook

@OptIn(ExperimentalCoroutinesApi::class)
class ToReadViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private class Fixture {
        val entries =
            MutableStateFlow(
                listOf(
                    ReadingListEntry(
                        id = "a",
                        title = "Alpha",
                        author = "Author A",
                        notes = "Why A",
                        bookId = SampleData.summaries.first().id,
                        isNextUp = true,
                        nextPosition = 0,
                    ),
                    ReadingListEntry(id = "b", title = "Beta", nextPosition = 1, isNextUp = true),
                    ReadingListEntry(id = "c", title = "Gamma", notes = "Someday"),
                ),
            )
        val books = MutableStateFlow(SampleData.summaries)
        val pending = MutableStateFlow(2)
        val savedDrafts = mutableListOf<ReadingListDraft>()
        val toggles = mutableListOf<Pair<String, Boolean>>()
        val moves = mutableListOf<Pair<String, Boolean>>()
        val deleted = mutableListOf<String>()
        val restored = mutableListOf<String>()
        val dismissed = mutableListOf<Pair<String, String>>()
        val unlinked = mutableListOf<String>()
        val acquired = mutableListOf<Pair<String, String>>()
        val clearedFailures = mutableListOf<String>()
        val failures = MutableStateFlow(emptyList<LibraryWriteFailure>())
        val linkSupported = MutableStateFlow(true)
        var changes = 0
        var saveResult: Result<String> = Result.success("ok")
        var deleteResult = true
        var restoreResult = true
        var unlinkResult: LibraryWriteResult = LibraryWriteResult.Queued("a")
        var acquireResult: LibraryWriteResult = LibraryWriteResult.Queued("s")

        fun create(): ToReadViewModel =
            ToReadViewModel(
                observeEntries = { entries },
                observeBooks = { books },
                observePendingCount = { pending },
                saveEntry = { draft ->
                    savedDrafts += draft
                    saveResult
                },
                setNextUp = { id, next ->
                    toggles += id to next
                    true
                },
                moveNextUp = { id, up ->
                    moves += id to up
                    true
                },
                deleteEntry = { id ->
                    deleted += id
                    deleteResult
                },
                restoreEntry = { id ->
                    restored += id
                    restoreResult
                },
                dismissSuggestedBook = { entryId, bookId ->
                    dismissed += entryId to bookId
                    true
                },
                observeFailures = { failures },
                observeLinkSupported = { linkSupported },
                unlinkEntry = { id ->
                    unlinked += id
                    unlinkResult
                },
                markAcquired = { entryId, bookId ->
                    acquired += entryId to bookId
                    acquireResult
                },
                clearFailure = { entityId -> clearedFailures += entityId },
                onLocalChange = { changes += 1 },
            )
    }

    @Test
    fun splitsNextUpFromSomedayAndLinksLibraryBooks(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            val state = viewModel.state.value
            assertTrue(state.loaded)
            assertEquals(listOf("Alpha", "Beta"), state.nextUp.map { it.entry.title })
            assertEquals(listOf("Gamma"), state.someday.map { it.entry.title })
            assertEquals(2, state.pendingCount)
            assertNotNull(state.nextUp.first().book)
        }

    @Test
    fun addEditValidatesTitleAndSavesDraftWithLink(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            viewModel.openAdd()
            viewModel.saveEdit()
            runCurrent()
            assertTrue(
                viewModel.state.value.editing
                    ?.missingTitle == true,
            )
            assertTrue(fixture.savedDrafts.isEmpty())

            val book = SampleData.summaries.first()
            viewModel.updateEditTitle("New Book")
            viewModel.updateEditAuthor("Writer")
            viewModel.updateEditNotes("Reason")
            viewModel.updateEditRecommendedBy("Friend")
            viewModel.updateEditIsbn("9780143127741")
            viewModel.updateEditNextUp(true)
            viewModel.selectEditBook(book)
            viewModel.saveEdit()
            runCurrent()
            val draft = fixture.savedDrafts.single()
            assertEquals("New Book", draft.title)
            assertEquals("Writer", draft.author)
            assertEquals("Reason", draft.notes)
            assertEquals("Friend", draft.recommendedBy)
            assertEquals("9780143127741", draft.isbn)
            assertTrue(draft.isNextUp)
            assertEquals(book.id, draft.bookId)
            assertNull(viewModel.state.value.editing)
            assertEquals(1, fixture.changes)
        }

    @Test
    fun editValidationFailureKeepsSheetOpen(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            fixture.saveResult = Result.failure(IllegalStateException("disk"))
            viewModel.openEdit("a")
            viewModel.updateEditTitle("Changed")
            viewModel.saveEdit()
            runCurrent()
            val editing = viewModel.state.value.editing
            assertNotNull(editing)
            assertTrue(editing!!.failed)
            assertFalse(editing.saving)
        }

    @Test
    fun toggleMoveDeleteAndUndoCallLocalWrites(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            viewModel.toggleNextUp("c", true)
            viewModel.moveUp("b")
            viewModel.moveDown("a")
            runCurrent()
            assertEquals(listOf("c" to true), fixture.toggles)
            assertEquals(listOf("b" to true, "a" to false), fixture.moves)

            viewModel.delete("a")
            runCurrent()
            assertEquals(listOf("a"), fixture.deleted)
            assertEquals(
                "a",
                viewModel.state.value.undo
                    ?.id,
            )

            viewModel.undoDelete()
            runCurrent()
            assertEquals(listOf("a"), fixture.restored)
            assertNull(viewModel.state.value.undo)
            assertTrue(fixture.changes >= 3)
        }

    @Test
    fun linkSuggestedSavesLinkAndDismissSuggestionIsLocal(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val suggested =
                ReadingListSuggestedBook(
                    id = SampleData.summaries.last().id,
                    title = SampleData.summaries.last().title,
                    author = SampleData.summaries.last().author,
                )
            fixture.entries.value =
                listOf(
                    ReadingListEntry(
                        id = "s",
                        title = "Wanted",
                        author = "Writer",
                        notes = "Why",
                        recommendedBy = "Friend",
                        isbn = "9780143127741",
                        publishedDate = "2020",
                        suggestedBooks = listOf(suggested),
                    ),
                )
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            assertEquals(
                1,
                viewModel.state.value.someday
                    .single()
                    .entry.visibleSuggestedBooks.size,
            )

            viewModel.linkSuggested("s", suggested.id)
            runCurrent()
            val draft = fixture.savedDrafts.single()
            assertEquals("s", draft.id)
            assertEquals("Wanted", draft.title)
            assertEquals("Writer", draft.author)
            assertEquals("Why", draft.notes)
            assertEquals("Friend", draft.recommendedBy)
            assertEquals("9780143127741", draft.isbn)
            assertEquals("2020", draft.publishedDate)
            assertEquals(suggested.id, draft.bookId)
            assertEquals(1, fixture.changes)

            viewModel.dismissSuggestion("s", suggested.id)
            runCurrent()
            assertEquals(listOf("s" to suggested.id), fixture.dismissed)
        }

    @Test
    fun unlinkClearsTheEditSheetBookAndCallsTheQueuedWrite(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            viewModel.openEdit("a")
            runCurrent()
            val before = viewModel.state.value.editing
            assertNotNull(before)
            assertEquals(SampleData.summaries.first().id, before!!.bookId)
            assertEquals("Middlemarch", before.bookTitle)

            viewModel.unlink("a")
            runCurrent()
            assertEquals(listOf("a"), fixture.unlinked)
            val after = viewModel.state.value.editing
            assertNull(after?.bookId)
            assertNull(after?.bookTitle)
            assertEquals(1, fixture.changes)

            fixture.linkSupported.value = false
            runCurrent()
            assertFalse(viewModel.state.value.linkWritesSupported)
        }

    @Test
    fun unlinkFromBookSelectionOnlyRunsForLinkedEntries(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            viewModel.openEdit("c")
            runCurrent()
            viewModel.selectEditBook(null)
            runCurrent()
            assertTrue(fixture.unlinked.isEmpty())
            assertNull(
                viewModel.state.value.editing
                    ?.bookId,
            )

            viewModel.openEdit("a")
            runCurrent()
            viewModel.selectEditBook(null)
            runCurrent()
            assertEquals(listOf("a"), fixture.unlinked)
            assertNull(
                viewModel.state.value.editing
                    ?.bookId,
            )
        }

    @Test
    fun refusedWritesAppearAndDismissClearsThem(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val failure =
                LibraryWriteFailure(
                    kind = LibraryWriteKind.ReadingList,
                    entityId = "a",
                    status = 409,
                    message = "Could not unlink.",
                    failedAtMillis = 123L,
                )
            fixture.failures.value = listOf(failure)
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            assertEquals(listOf(failure), viewModel.state.value.failures)
            viewModel.dismissFailure("a")
            runCurrent()
            assertEquals(listOf("a"), fixture.clearedFailures)
        }

    @Test
    fun acquireOrdersLinkedAndSuggestedBooksFirstThenMarksAcquired(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val suggested =
                ReadingListSuggestedBook(
                    id = SampleData.summaries[2].id,
                    title = SampleData.summaries[2].title,
                    author = SampleData.summaries[2].author,
                )
            val linked = SampleData.summaries[1]
            fixture.entries.value =
                listOf(
                    ReadingListEntry(
                        id = "s",
                        title = "Wanted",
                        author = "Writer",
                        isbn = "9780143127741",
                        publishedDate = "2020",
                        linkedBookId = linked.id,
                        suggestedBooks = listOf(suggested),
                    ),
                )
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            viewModel.openAcquire("s")
            runCurrent()
            val acquire = viewModel.state.value.acquire
            assertNotNull(acquire)
            assertEquals("s", acquire!!.entryId)
            assertEquals("Wanted", acquire.title)
            assertEquals("9780143127741", acquire.isbn)
            assertEquals("2020", acquire.publishedDate)
            assertEquals(linked.id, acquire.choices.first().id)
            assertEquals(suggested.id, acquire.choices[1].id)
            assertEquals(SampleData.summaries.size, acquire.choices.size)
            assertEquals(
                SampleData.summaries.size,
                acquire.choices
                    .map { it.id }
                    .toSet()
                    .size,
            )

            viewModel.acquireWithBook(suggested.id)
            runCurrent()
            assertEquals(listOf("s" to suggested.id), fixture.acquired)
            assertNull(viewModel.state.value.acquire)
            assertEquals(1, fixture.changes)
        }

    @Test
    fun acquireFailureKeepsSheetOpenWithNotice(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            fixture.entries.value = listOf(ReadingListEntry(id = "s", title = "Wanted"))
            fixture.acquireResult = LibraryWriteResult.Invalid("Unknown reading list entry")
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            viewModel.openAcquire("s")
            viewModel.acquireWithBook(SampleData.summaries.first().id)
            runCurrent()
            val acquire = viewModel.state.value.acquire
            assertNotNull(acquire)
            assertFalse(acquire!!.busy)
            assertTrue(acquire.failed)
            assertEquals(0, fixture.changes)
            viewModel.closeAcquire()
            runCurrent()
            assertNull(viewModel.state.value.acquire)
        }

    @Test
    fun failedUndoShowsRestoreFailed(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            viewModel.delete("b")
            runCurrent()
            fixture.restoreResult = false
            viewModel.undoDelete()
            runCurrent()
            assertTrue(
                viewModel.state.value.undo
                    ?.restoreFailed == true,
            )
        }
}
