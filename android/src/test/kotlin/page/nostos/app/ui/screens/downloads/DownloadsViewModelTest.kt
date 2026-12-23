package page.nostos.app.ui.screens.downloads

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import page.nostos.app.testing.MainDispatcherRule
import page.nostos.shared.repository.BookType
import page.nostos.shared.repository.Collection
import page.nostos.shared.repository.DownloadedBook
import page.nostos.shared.repository.DownloadedCollectionLink
import page.nostos.shared.repository.LocalFileFailureReasons
import page.nostos.shared.repository.LocalFileInfo
import page.nostos.shared.repository.LocalFileState

@OptIn(ExperimentalCoroutinesApi::class)
class DownloadsViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private fun downloaded(
        id: String,
        title: String,
        state: LocalFileState,
        bytes: Long = 100L,
        total: Long? = 200L,
        needsRefresh: Boolean = false,
        failureReason: String? = null,
    ): DownloadedBook =
        DownloadedBook(
            bookId = id,
            title = title,
            author = "Author",
            coverVersion = null,
            type = BookType.Ebook,
            format = "epub",
            file =
                LocalFileInfo(
                    bookId = id,
                    state = state,
                    bytes = bytes,
                    totalBytes = total,
                    needsRefresh = needsRefresh,
                    failureReason = failureReason,
                ),
        )

    @Test
    fun groupsActiveAndDownloadedBooksAndSummarisesStorageAndCollections(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val downloads =
                MutableStateFlow(
                    listOf(
                        downloaded("running", "Running", LocalFileState.Running, bytes = 50, total = 200),
                        downloaded("paused", "Paused", LocalFileState.Paused, bytes = 60, total = 200),
                        downloaded("waiting", "Waiting", LocalFileState.WaitingWifi, bytes = 0, total = 200),
                        downloaded("failed", "Failed", LocalFileState.Failed, failureReason = LocalFileFailureReasons.NO_SPACE),
                        downloaded("done-1", "Done One", LocalFileState.Done, bytes = 1000, total = 1000),
                        downloaded("done-2", "Done Two", LocalFileState.Done, bytes = 2000, total = 2000, needsRefresh = true),
                    ),
                )
            val wifiOnly = MutableStateFlow(true)
            var free = 9000L
            val calls = mutableListOf<String>()
            val viewModel =
                DownloadsViewModel(
                    observeDownloads = { downloads },
                    wifiOnlyFlow = wifiOnly,
                    availableBytes = { free },
                    observeCollections = {
                        flowOf(
                            listOf(
                                Collection("c1", "Classics", null),
                                Collection("c2", "Empty", null),
                            ),
                        )
                    },
                    observeCollectionLinks = { flowOf(listOf(DownloadedCollectionLink("c1", "done-1"))) },
                    onSetWifiOnly = { calls += "wifi:$it" },
                    onDownload = { calls += "download:$it" },
                    onPause = { calls += "pause:$it" },
                    onResume = { calls += "resume:$it" },
                    onCancel = { calls += "cancel:$it" },
                    onDownloadAnyway = { calls += "anyway:$it" },
                    onRemove = { calls += "remove:$it" },
                    onClearAll = { calls += "clear" },
                    onRemoveCollection = { calls += "removeCollection:$it" },
                )
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            val state = viewModel.state.value
            assertTrue(state.loaded)
            assertEquals(
                setOf("running", "paused", "waiting", "failed"),
                state.active.map { it.bookId }.toSet(),
            )
            assertEquals(listOf("done-1", "done-2"), state.downloaded.map { it.bookId })
            assertEquals(2, state.downloadedCount)
            assertEquals(3000L, state.totalBytesUsed)
            assertEquals(9000L, state.freeBytes)
            assertEquals(DownloadCollectionSummary("c1", "Classics", 1), state.collections.single())
            assertTrue(state.wifiOnly)
            assertTrue(
                state.downloaded
                    .last()
                    .file.needsRefresh,
            )

            viewModel.setWifiOnly(false)
            viewModel.download("done-2")
            viewModel.pause("running")
            viewModel.resume("paused")
            viewModel.cancel("running")
            viewModel.downloadAnyway("waiting")
            viewModel.remove("done-1")
            assertEquals(
                listOf(
                    "wifi:false",
                    "download:done-2",
                    "pause:running",
                    "resume:paused",
                    "cancel:running",
                    "anyway:waiting",
                    "remove:done-1",
                ),
                calls,
            )
            wifiOnly.value = false
            free = 7000L
            downloads.value = downloads.value.dropLast(1)
            runCurrent()
            assertEquals(false, viewModel.state.value.wifiOnly)
            assertEquals(7000L, viewModel.state.value.freeBytes)
            assertEquals(1, viewModel.state.value.downloadedCount)
            assertEquals(1000L, viewModel.state.value.totalBytesUsed)
        }

    @Test
    fun promptsConfirmClearAllAndCollectionRemoval(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val calls = mutableListOf<String>()
            val viewModel =
                DownloadsViewModel(
                    observeDownloads = { MutableStateFlow(emptyList()) },
                    wifiOnlyFlow = MutableStateFlow(true),
                    availableBytes = { 100L },
                    onClearAll = { calls += "clear" },
                    onRemoveCollection = { calls += "collection:$it" },
                )
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            assertNull(viewModel.state.value.prompt)

            viewModel.requestClearAll()
            runCurrent()
            assertEquals(DownloadsPrompt.ClearAll, viewModel.state.value.prompt)
            viewModel.cancelPrompt()
            runCurrent()
            assertNull(viewModel.state.value.prompt)
            assertTrue(calls.isEmpty())

            viewModel.requestClearAll()
            viewModel.confirmPrompt()
            runCurrent()
            assertNull(viewModel.state.value.prompt)

            viewModel.requestRemoveCollection("c1", "Classics")
            runCurrent()
            assertEquals(DownloadsPrompt.RemoveCollection("c1", "Classics"), viewModel.state.value.prompt)
            viewModel.cancelPrompt()
            runCurrent()
            assertNull(viewModel.state.value.prompt)

            viewModel.requestRemoveCollection("c1", "Classics")
            viewModel.confirmPrompt()
            runCurrent()
            assertEquals(listOf("clear", "collection:c1"), calls)
        }
}
