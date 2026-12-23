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
import page.nostos.shared.repository.ReadingListDraft
import page.nostos.shared.repository.ReadingListEntry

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
        var changes = 0
        var saveResult: Result<String> = Result.success("ok")
        var deleteResult = true
        var restoreResult = true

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
