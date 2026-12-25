package page.nostos.app.ui.screens.documents

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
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
import page.nostos.shared.repository.LibraryWriteResult
import page.nostos.shared.repository.Writing
import page.nostos.shared.repository.WritingType

@OptIn(ExperimentalCoroutinesApi::class)
class DocumentPickerViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private fun document(
        id: String,
        name: String,
    ) = Writing(
        id = id,
        name = name,
        type = WritingType.Document,
        parentId = null,
        updatedAt = "2026-12-25T10:00:00Z",
        updatedAtMillis = 1_790_000_000_000L,
        content = null,
        contentUpdatedAt = null,
    )

    private inner class Fixture {
        val docs =
            MutableStateFlow(
                listOf(
                    document("doc-beta", "Beta notes"),
                    Writing(
                        id = "folder-1",
                        name = "Folder",
                        type = WritingType.Folder,
                        parentId = null,
                        updatedAt = "2026-12-25T10:00:00Z",
                        updatedAtMillis = 1,
                        content = null,
                        contentUpdatedAt = null,
                    ),
                    document("doc-alpha", "Alpha draft"),
                ),
            )
        val supported = MutableStateFlow(true)
        var observeDocuments: () -> Flow<List<Writing>> = { docs }
        var createResult: LibraryWriteResult = LibraryWriteResult.Queued("new-id")
        var attachResults: Map<String, LibraryWriteResult> = emptyMap()
        var kept: Set<String> = emptySet()
        var createGate: CompletableDeferred<Unit>? = null
        var attachGate: CompletableDeferred<Unit>? = null
        val createdTitles = mutableListOf<String>()
        val attached = mutableListOf<Pair<String, String>>()

        fun create(noteIds: List<String> = listOf("note-1", "note-2")): DocumentPickerViewModel =
            DocumentPickerViewModel(
                noteIds = noteIds,
                observeDocuments = { observeDocuments() },
                observeSupported = { supported },
                createDocument = { title ->
                    createdTitles += title
                    createGate?.await()
                    createResult
                },
                attachNote = { writingId, noteId ->
                    attached += writingId to noteId
                    attachGate?.await()
                    attachResults[noteId] ?: LibraryWriteResult.Queued(writingId)
                },
                keptNoteIds = { kept },
            )
    }

    @Test
    fun loadsDocumentsSortedAndFiltersByNameWithSelectionState(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            var state = viewModel.state.value
            assertTrue(state.supported)
            assertFalse(state.loading)
            assertEquals(2, state.noteCount)
            assertEquals(listOf("doc-alpha", "doc-beta"), state.documents.map { it.id })
            assertEquals(listOf("doc-alpha", "doc-beta"), state.filtered.map { it.id })
            assertFalse(state.newDocument)
            assertNull(state.selectedId)
            assertFalse(state.canConfirm)

            viewModel.updateQuery("  BET ")
            runCurrent()
            state = viewModel.state.value
            assertEquals("  BET ", state.query)
            assertEquals(listOf("doc-beta"), state.filtered.map { it.id })

            viewModel.updateQuery("")
            viewModel.chooseExisting("doc-beta")
            runCurrent()
            state = viewModel.state.value
            assertEquals("doc-beta", state.selectedId)
            assertFalse(state.newDocument)
            assertTrue(state.canConfirm)

            viewModel.chooseExisting("missing")
            runCurrent()
            assertEquals("doc-beta", viewModel.state.value.selectedId)

            viewModel.chooseNew()
            runCurrent()
            state = viewModel.state.value
            assertTrue(state.newDocument)
            assertNull(state.selectedId)
            assertFalse(state.canConfirm)
            viewModel.updateNewTitle("  ")
            runCurrent()
            assertFalse(viewModel.state.value.canConfirm)
            viewModel.updateNewTitle("  Fresh title  ")
            runCurrent()
            assertTrue(viewModel.state.value.canConfirm)

            viewModel.chooseExisting("doc-alpha")
            runCurrent()
            state = viewModel.state.value
            assertFalse(state.newDocument)
            assertEquals("doc-alpha", state.selectedId)
            viewModel.setOpenAfter(true)
            runCurrent()
            assertTrue(viewModel.state.value.openAfter)
        }

    @Test
    fun confirmNewDocumentShowsBusyAndKeepsEveryNoteInTheCreatedDocument(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            fixture.docs.value = emptyList()
            fixture.createGate = CompletableDeferred()
            fixture.createResult = LibraryWriteResult.Queued("new-id")
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            var state = viewModel.state.value
            assertTrue(state.newDocument)
            assertFalse(state.canConfirm)

            viewModel.confirm()
            runCurrent()
            assertTrue(fixture.createdTitles.isEmpty())
            assertTrue(viewModel.state.value.missingTitle)

            viewModel.updateNewTitle("  Fresh essay  ")
            viewModel.confirm()
            runCurrent()
            state = viewModel.state.value
            assertTrue(state.busy)
            assertFalse(state.canConfirm)
            assertEquals(listOf("Fresh essay"), fixture.createdTitles)

            fixture.createGate?.complete(Unit)
            runCurrent()
            state = viewModel.state.value
            assertFalse(state.busy)
            assertEquals(listOf("new-id" to "note-1", "new-id" to "note-2"), fixture.attached)
            val done = requireNotNull(state.done)
            assertEquals("new-id", done.writingId)
            assertEquals("Fresh essay", done.writingName)
            assertEquals(2, done.addedCount)
            assertEquals(0, done.alreadyCount)
            assertEquals(0, done.failedCount)
            assertFalse(state.canConfirm)

            // A second confirm after done does nothing.
            viewModel.confirm()
            runCurrent()
            assertEquals(1, fixture.createdTitles.size)
        }

    @Test
    fun confirmNewDocumentRequiresTitleAndReportsCreateFailureOrUnsupported(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            fixture.docs.value = emptyList()
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            viewModel.confirm()
            runCurrent()
            assertTrue(viewModel.state.value.missingTitle)
            assertTrue(fixture.createdTitles.isEmpty())

            viewModel.updateNewTitle("Draft")
            fixture.createResult = LibraryWriteResult.Invalid("bad")
            viewModel.confirm()
            runCurrent()
            var state = viewModel.state.value
            assertEquals(DocumentPickerError.CreateFailed, state.error)
            assertNull(state.done)
            assertFalse(state.busy)
            assertTrue(fixture.attached.isEmpty())

            viewModel.updateNewTitle("Draft again")
            fixture.createResult = LibraryWriteResult.Unsupported("writings")
            viewModel.confirm()
            runCurrent()
            state = viewModel.state.value
            assertEquals(DocumentPickerError.Unsupported, state.error)
            assertNull(state.done)
        }

    @Test
    fun confirmExistingCountsAlreadyKeptNotesAndAttachesOnlyMissingOnes(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            fixture.kept = setOf("note-1")
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            viewModel.chooseExisting("doc-alpha")
            viewModel.confirm()
            runCurrent()
            val state = viewModel.state.value
            assertEquals(listOf("doc-alpha" to "note-2"), fixture.attached)
            val done = requireNotNull(state.done)
            assertEquals("doc-alpha", done.writingId)
            assertEquals("Alpha draft", done.writingName)
            assertEquals(1, done.addedCount)
            assertEquals(1, done.alreadyCount)
            assertEquals(0, done.failedCount)
            assertEquals(2, done.succeededCount)
        }

    @Test
    fun confirmExistingWithEveryNoteAlreadyKeptAddsNothing(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            fixture.kept = setOf("note-1", "note-2")
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            viewModel.chooseExisting("doc-beta")
            viewModel.confirm()
            runCurrent()
            val done = requireNotNull(viewModel.state.value.done)
            assertTrue(fixture.attached.isEmpty())
            assertEquals(0, done.addedCount)
            assertEquals(2, done.alreadyCount)
            assertEquals(0, done.failedCount)
        }

    @Test
    fun partialAttachFailureIsCountedInDoneState(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            fixture.attachResults = mapOf("note-2" to LibraryWriteResult.Invalid("unknown note"))
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            viewModel.chooseExisting("doc-alpha")
            viewModel.confirm()
            runCurrent()
            val done = requireNotNull(viewModel.state.value.done)
            assertEquals(1, done.addedCount)
            assertEquals(0, done.alreadyCount)
            assertEquals(1, done.failedCount)
        }

    @Test
    fun loadErrorRetryUnsupportedAndResetWork(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            var failNext = true
            fixture.observeDocuments = {
                if (failNext) {
                    flow { error("broken") }
                } else {
                    fixture.docs
                }
            }
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            var state = viewModel.state.value
            assertTrue(state.loadError)
            assertFalse(state.loading)

            failNext = false
            viewModel.retryLoad()
            runCurrent()
            state = viewModel.state.value
            assertFalse(state.loadError)
            assertEquals(2, state.documents.size)

            viewModel.updateQuery("alpha")
            viewModel.chooseExisting("doc-alpha")
            viewModel.setOpenAfter(true)
            viewModel.confirm()
            runCurrent()
            assertTrue(viewModel.state.value.done != null)
            viewModel.reset()
            runCurrent()
            state = viewModel.state.value
            assertEquals("", state.query)
            assertNull(state.selectedId)
            assertFalse(state.openAfter)
            assertNull(state.done)
            assertEquals(2, state.filtered.size)

            fixture.supported.value = false
            runCurrent()
            assertFalse(viewModel.state.value.supported)
            viewModel.confirm()
            runCurrent()
            assertNull(viewModel.state.value.done)
            assertEquals(0, fixture.createdTitles.size)
        }
}
