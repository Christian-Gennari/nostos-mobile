package page.nostos.app.ui.screens.documents

import androidx.lifecycle.SavedStateHandle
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
import page.nostos.shared.repository.Writing
import page.nostos.shared.repository.WritingType

@OptIn(ExperimentalCoroutinesApi::class)
class DocumentsViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private class Fixture {
        val writings =
            MutableStateFlow(
                listOf(
                    Writing(
                        id = "folder-a",
                        name = "Essays",
                        type = WritingType.Folder,
                        parentId = null,
                        updatedAt = "2026-12-20T10:00:00Z",
                        updatedAtMillis = 100,
                        content = null,
                        contentUpdatedAt = null,
                    ),
                    Writing(
                        id = "folder-b",
                        name = "Book notes",
                        type = WritingType.Folder,
                        parentId = null,
                        updatedAt = "2026-12-21T10:00:00Z",
                        updatedAtMillis = 200,
                        content = null,
                        contentUpdatedAt = null,
                    ),
                    Writing(
                        id = "doc-root-old",
                        name = "Old root",
                        type = WritingType.Document,
                        parentId = null,
                        updatedAt = "2026-12-10T10:00:00Z",
                        updatedAtMillis = 1_000,
                        content = null,
                        contentUpdatedAt = null,
                    ),
                    Writing(
                        id = "doc-root-new",
                        name = "New root",
                        type = WritingType.Document,
                        parentId = null,
                        updatedAt = "2026-12-12T10:00:00Z",
                        updatedAtMillis = 3_000,
                        content = null,
                        contentUpdatedAt = null,
                    ),
                    Writing(
                        id = "doc-in-a",
                        name = "Nested essay",
                        type = WritingType.Document,
                        parentId = "folder-a",
                        updatedAt = "2026-12-11T10:00:00Z",
                        updatedAtMillis = 2_000,
                        content = "<p>Words</p>",
                        contentUpdatedAt = "2026-12-11T10:00:00Z",
                    ),
                ),
            )
        val supported = MutableStateFlow(true)
        val failures = MutableStateFlow(emptyList<LibraryWriteFailure>())
        val pending = MutableStateFlow(0)
        var syncResult = true
        var syncCalls = 0
        val cleared = mutableListOf<Pair<LibraryWriteKind, String>>()

        fun create(savedState: SavedStateHandle = SavedStateHandle()): DocumentsViewModel =
            DocumentsViewModel(
                observeWritings = { writings },
                observeSupported = { supported },
                observeFailures = { failures },
                observePendingCount = { pending },
                syncDocuments = {
                    syncCalls += 1
                    syncResult
                },
                clearFailure = { kind, entityId ->
                    cleared += kind to entityId
                },
                savedState = savedState,
            )
    }

    @Test
    fun rootShowsFoldersByNameAndDocumentsNewestFirst(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            val state = viewModel.state.value
            assertTrue(state.supported)
            assertTrue(state.loaded)
            assertEquals(listOf("folder-b", "folder-a"), state.folders.map { it.id })
            assertEquals(listOf("doc-root-new", "doc-root-old"), state.documents.map { it.id })
            assertNull(state.folderId)
            assertNull(state.folderName)
            assertFalse(state.searching)
            assertEquals(1, fixture.syncCalls)
        }

    @Test
    fun openFolderSearchesAllNamesAndGoesUp(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val saved = SavedStateHandle()
            val viewModel = fixture.create(saved)
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()

            viewModel.openFolder("folder-a")
            runCurrent()
            var state = viewModel.state.value
            assertEquals("folder-a", state.folderId)
            assertEquals("Essays", state.folderName)
            assertTrue(state.folders.isEmpty())
            assertEquals(listOf("doc-in-a"), state.documents.map { it.id })
            assertFalse(state.hasParentFolder)
            assertEquals("folder-a", saved.get<String>("documents_folder"))

            viewModel.updateQuery("  NESTED ")
            runCurrent()
            state = viewModel.state.value
            assertTrue(state.searching)
            assertEquals("  NESTED ", state.query)
            assertEquals(listOf("doc-in-a"), state.documents.map { it.id })
            assertTrue(state.folders.isEmpty())
            assertEquals("  NESTED ", saved.get<String>("documents_query"))

            viewModel.updateQuery("book")
            runCurrent()
            state = viewModel.state.value
            assertEquals(listOf("folder-b"), state.folders.map { it.id })
            assertTrue(state.documents.isEmpty())

            viewModel.updateQuery("no such document")
            runCurrent()
            assertTrue(viewModel.state.value.isEmpty)

            viewModel.clearQuery()
            runCurrent()
            state = viewModel.state.value
            assertEquals("", state.query)
            assertEquals(listOf("doc-in-a"), state.documents.map { it.id })
            assertNull(saved.get<String>("documents_query"))

            assertTrue(viewModel.goUp())
            runCurrent()
            state = viewModel.state.value
            assertNull(state.folderId)
            assertEquals(listOf("doc-root-new", "doc-root-old"), state.documents.map { it.id })
            assertNull(saved.get<String>("documents_folder"))
            assertFalse(viewModel.goUp())
        }

    @Test
    fun missingFolderFallsBackToRootAndNestedFolderGoesToParent(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            fixture.writings.value =
                fixture.writings.value +
                Writing(
                    id = "folder-child",
                    name = "Child",
                    type = WritingType.Folder,
                    parentId = "folder-a",
                    updatedAt = "2026-12-22T10:00:00Z",
                    updatedAtMillis = 300,
                    content = null,
                    contentUpdatedAt = null,
                )
            val viewModel = fixture.create(SavedStateHandle(mapOf("documents_folder" to "gone")))
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            assertNull(viewModel.state.value.folderId)

            viewModel.openFolder("folder-child")
            runCurrent()
            assertEquals("folder-child", viewModel.state.value.folderId)
            assertTrue(viewModel.state.value.hasParentFolder)
            assertTrue(viewModel.goUp())
            runCurrent()
            assertEquals("folder-a", viewModel.state.value.folderId)
            assertEquals("Essays", viewModel.state.value.folderName)
        }

    @Test
    fun offlineSyncSetsOfflineAndRetryClearsIt(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            fixture.syncResult = false
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            var state = viewModel.state.value
            assertTrue(state.loaded)
            assertTrue(state.offline)
            assertEquals(listOf("doc-root-new", "doc-root-old"), state.documents.map { it.id })

            fixture.syncResult = true
            viewModel.retry()
            runCurrent()
            state = viewModel.state.value
            assertFalse(state.offline)
            assertEquals(2, fixture.syncCalls)
        }

    @Test
    fun failureDismissCallsStoreAndPendingCountIsExposed(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val failure =
                LibraryWriteFailure(
                    kind = LibraryWriteKind.Writing,
                    entityId = "doc-root-new/note-1",
                    status = 404,
                    message = "writing not found",
                    failedAtMillis = 10,
                )
            fixture.failures.value = listOf(failure)
            fixture.pending.value = 2
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            assertEquals(listOf(failure), viewModel.state.value.failures)
            assertEquals(2, viewModel.state.value.pendingCount)

            viewModel.dismissFailure(failure)
            runCurrent()
            assertEquals(listOf(LibraryWriteKind.Writing to "doc-root-new/note-1"), fixture.cleared)
        }

    @Test
    fun unsupportedFeatureReportsNotSupported(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            fixture.supported.value = false
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            val state = viewModel.state.value
            assertFalse(state.supported)
            assertTrue(state.documents.isEmpty())
            assertTrue(state.folders.isEmpty())
        }
}
