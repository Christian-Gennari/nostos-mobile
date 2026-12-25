package page.nostos.app.ui.screens.document

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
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
import page.nostos.shared.repository.LibraryWriteFailure
import page.nostos.shared.repository.LibraryWriteKind
import page.nostos.shared.repository.LibraryWriteResult
import page.nostos.shared.repository.Writing
import page.nostos.shared.repository.WritingKeptNote
import page.nostos.shared.repository.WritingType

@OptIn(ExperimentalCoroutinesApi::class)
class DocumentViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val writingId = "019b6f3e-4444-7000-8000-000000000071"

    private fun writing(content: String? = "<p>Hello</p>") =
        Writing(
            id = writingId,
            name = "First Draft",
            type = WritingType.Document,
            parentId = null,
            updatedAt = "2026-12-25T10:00:00Z",
            updatedAtMillis = 1_790_000_000_000L,
            content = content,
            contentUpdatedAt = if (content != null) "2026-12-25T10:00:00Z" else null,
        )

    private fun keptNote(noteId: String = "note-1") =
        WritingKeptNote(
            writingId = writingId,
            noteId = noteId,
            bookId = "book-1",
            bookTitle = "Phaedrus",
            bookAuthor = "Plato",
            content = "The soul is immortal.",
            selectedText = "ever in motion is immortal",
            cfiRange = "epubcfi(/6/12)",
            sourceAnchorKind = "epub_cfi",
            sourceAnchorValue = "epubcfi(/6/12)",
            anchorVerified = true,
            anchorNeedsRepin = false,
            kind = page.nostos.shared.repository.AnnotationKind.Note,
            passageTitle = null,
            passageEnd = null,
            passageWordCount = null,
            createdAtMillis = 10,
            addedAtMillis = 20,
        )

    private class Fixture(
        val writingId: String,
    ) {
        val writing = MutableStateFlow<Writing?>(null)
        val notes = MutableStateFlow(emptyList<WritingKeptNote>())
        val failures = MutableStateFlow(emptyList<LibraryWriteFailure>())
        val supported = MutableStateFlow(true)
        var refreshResult = true
        var refreshCalls = 0
        var detachResult: LibraryWriteResult = LibraryWriteResult.Queued(writingId)
        val detached = mutableListOf<String>()
        var detachThrows = false
        val cleared = mutableListOf<Pair<LibraryWriteKind, String>>()

        fun create(): DocumentViewModel =
            DocumentViewModel(
                writingId = writingId,
                observeWriting = { writing },
                observeKeptNotes = { notes },
                observeFailures = { failures },
                observeSupported = { supported },
                refreshDocument = {
                    refreshCalls += 1
                    refreshResult
                },
                detachNote = { noteId ->
                    if (detachThrows) error("disk")
                    detached += noteId
                    detachResult
                },
                clearFailure = { kind, entityId -> cleared += kind to entityId },
            )
    }

    @Test
    fun loadsCachedDocumentAndNotesAndRefreshesOnStart(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture(writingId)
            fixture.writing.value = writing()
            fixture.notes.value = listOf(keptNote())
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            val state = viewModel.state.value
            assertTrue(state.loaded)
            assertEquals("First Draft", state.writing?.name)
            assertEquals(listOf("note-1"), state.notes.map { it.noteId })
            assertFalse(state.contentUnavailable)
            assertFalse(state.needsConnection)
            assertEquals(1, fixture.refreshCalls)
        }

    @Test
    fun offlineRefreshMarksUncachedDocumentUnavailableAndKeepsCachedContent(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture(writingId)
            fixture.writing.value = writing(content = null)
            fixture.refreshResult = false
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            var state = viewModel.state.value
            assertTrue(state.contentUnavailable)
            assertTrue(state.needsConnection)

            fixture.refreshResult = true
            viewModel.refresh()
            runCurrent()
            state = viewModel.state.value
            assertFalse(state.contentUnavailable)
            assertFalse(state.needsConnection)
            assertEquals(2, fixture.refreshCalls)

            // With cached content, an offline refresh still leaves the reading page usable.
            fixture.writing.value = writing(content = "<p>Cached</p>")
            fixture.refreshResult = false
            viewModel.refresh()
            runCurrent()
            state = viewModel.state.value
            assertEquals("<p>Cached</p>", state.writing?.content)
            assertFalse(state.needsConnection)
            assertFalse("cached content keeps the page usable offline", state.contentUnavailable)
            assertFalse(state.notFound)
        }

    @Test
    fun missingDocumentReportsNotFound(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture(writingId)
            fixture.writing.value = null
            fixture.refreshResult = true
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            val state = viewModel.state.value
            assertTrue(state.loaded)
            assertTrue(state.notFound)
            assertNull(state.writing)
        }

    @Test
    fun removeNoteDetachesLocallyThroughTheRepository(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture(writingId)
            fixture.writing.value = writing()
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            viewModel.removeNote("note-1")
            runCurrent()
            assertEquals(listOf("note-1"), fixture.detached)
            assertEquals(LibraryWriteResult.Queued(writingId), fixture.detachResult)

            fixture.detachThrows = true
            viewModel.removeNote("note-2")
            runCurrent()
            assertEquals(listOf("note-1"), fixture.detached)
        }

    @Test
    fun dismissFailureClearsThatFailureOnTheRepository(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture(writingId)
            fixture.writing.value = writing()
            val failure =
                LibraryWriteFailure(
                    kind = LibraryWriteKind.Writing,
                    entityId = "$writingId/note-1",
                    status = 404,
                    message = "writing not found",
                    failedAtMillis = 10,
                )
            fixture.failures.value = listOf(failure)
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            assertEquals(listOf(failure), viewModel.state.value.failures)
            viewModel.dismissFailure(failure)
            runCurrent()
            assertEquals(listOf(LibraryWriteKind.Writing to "$writingId/note-1"), fixture.cleared)
        }

    @Test
    fun unsupportedFeatureHidesTheDocumentPage(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture(writingId)
            fixture.supported.value = false
            fixture.writing.value = writing()
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            val state = viewModel.state.value
            assertFalse(state.supported)
            assertFalse(state.notFound)
            assertNull(state.writing)
        }
}
