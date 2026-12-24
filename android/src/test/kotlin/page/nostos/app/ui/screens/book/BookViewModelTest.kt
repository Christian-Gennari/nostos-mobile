package page.nostos.app.ui.screens.book

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import page.nostos.app.testing.MainDispatcherRule
import page.nostos.app.testing.SampleData
import page.nostos.shared.repository.BookDetail
import page.nostos.shared.repository.LocalFileFailureReasons
import page.nostos.shared.repository.LocalFileInfo
import page.nostos.shared.repository.LocalFileState

@OptIn(ExperimentalCoroutinesApi::class)
class BookViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private fun viewModel(
        detail: BookDetail? = SampleData.middlemarchDetail,
        highlightId: String? = null,
        onRead: () -> Unit = {},
        onDownload: () -> Unit = {},
        onPauseDownload: () -> Unit = {},
        onResumeDownload: () -> Unit = {},
        onCancelDownload: () -> Unit = {},
        onRemoveDownload: () -> Unit = {},
        onDownloadOnMobileData: () -> Unit = {},
        fail: Boolean = false,
    ): BookViewModel =
        BookViewModel(
            bookId = detail?.book?.id ?: "missing",
            highlightId = highlightId,
            observeBookDetail = {
                flow {
                    if (fail) throw IllegalStateException("read failed")
                    emit(detail)
                }
            },
            observeAnnotations = { flowOfAnnotations() },
            observeTopics = { MutableStateFlow(SampleData.topics) },
            onRead = onRead,
            onDownload = onDownload,
            onPauseDownload = onPauseDownload,
            onResumeDownload = onResumeDownload,
            onCancelDownload = onCancelDownload,
            onRemoveDownload = onRemoveDownload,
            onDownloadOnMobileData = onDownloadOnMobileData,
        )

    private fun flowOfAnnotations() = MutableStateFlow(SampleData.annotations.filter { it.bookId == SampleData.MIDDLEMARCH_ID })

    @Test
    fun mapsDetailDescriptionTopicsAnnotationsAndDownloadState(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            var downloads = 0
            val viewModel = viewModel(highlightId = SampleData.ANNOTATION_SILENCE, onDownload = { downloads += 1 })
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            val state = viewModel.state.value
            assertTrue(state.loaded)
            assertFalse(state.missing)
            assertFalse(state.error)
            assertEquals("Middlemarch", state.detail?.book?.title)
            assertEquals("1871", state.detail?.book?.published)
            assertEquals("The World's Classics", state.detail?.book?.series)
            assertEquals("3", state.detail?.book?.volume)
            assertEquals(1, state.detail?.editions?.size)
            assertEquals(2, state.annotations.size)
            assertEquals("Attention", state.topicNames[SampleData.TOPIC_ATTENTION])
            assertEquals(BookPrimaryAction.Download, state.primaryAction)
            assertFalse(state.downloading)
            assertEquals(SampleData.ANNOTATION_SILENCE, state.highlightId)
            assertTrue(state.description.startsWith("Middlemarch follows the lives"))
            assertTrue(state.description.contains("— A study of \"ordinary\" life."))
            assertFalse(state.description.contains("alert"))
            assertFalse(state.description.contains("<"))

            viewModel.download()
            assertEquals(1, downloads)
            assertFalse(viewModel.state.value.readNotice)
        }

    @Test
    fun readAndDownloadActionsAndLocalFileStates(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            var reads = 0
            val moby = viewModel(detail = SampleData.mobyDetail, onRead = { reads += 1 })
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { moby.state.collect {} }
            runCurrent()
            assertEquals(BookPrimaryAction.Read, moby.state.value.primaryAction)
            moby.read()
            runCurrent()
            assertEquals(1, reads)
            assertFalse(moby.state.value.readNotice)

            val pdf =
                viewModel(
                    detail =
                        SampleData.mobyDetail.copy(
                            book = SampleData.mobyBook.copy(format = "pdf"),
                        ),
                )
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { pdf.state.collect {} }
            runCurrent()
            pdf.read()
            runCurrent()
            assertFalse(pdf.state.value.readNotice)

            val unsupported =
                viewModel(
                    detail =
                        SampleData.mobyDetail.copy(
                            book = SampleData.mobyBook.copy(format = "mobi"),
                        ),
                )
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { unsupported.state.collect {} }
            runCurrent()
            unsupported.read()
            runCurrent()
            assertTrue(unsupported.state.value.readNotice)

            val running =
                viewModel(
                    detail =
                        SampleData.middlemarchDetail.copy(
                            localFile = LocalFileInfo(SampleData.MIDDLEMARCH_ID, LocalFileState.Running, bytes = 10),
                        ),
                )
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { running.state.collect {} }
            runCurrent()
            assertEquals(BookPrimaryAction.Download, running.state.value.primaryAction)
            assertTrue(running.state.value.downloading)

            val physical = viewModel(detail = SampleData.detailFor(SampleData.DALLOWAY_ID))
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { physical.state.collect {} }
            runCurrent()
            assertEquals(BookPrimaryAction.None, physical.state.value.primaryAction)
        }

    @Test
    fun downloadShowsProgressPercentAndPlainFailureReasons(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            fun withFile(
                state: LocalFileState,
                bytes: Long = 0,
                total: Long? = null,
                reason: String? = null,
            ): BookViewModel =
                viewModel(
                    detail =
                        SampleData.middlemarchDetail.copy(
                            localFile =
                                LocalFileInfo(
                                    bookId = SampleData.MIDDLEMARCH_ID,
                                    state = state,
                                    bytes = bytes,
                                    totalBytes = total,
                                    failureReason = reason,
                                ),
                        ),
                )

            val running = withFile(LocalFileState.Running, bytes = 420, total = 1000)
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { running.state.collect {} }
            runCurrent()
            assertEquals(42, running.state.value.downloadPercent)
            assertTrue(running.state.value.downloading)
            assertEquals(null, running.state.value.downloadFailure)

            val failures =
                listOf(
                    LocalFileFailureReasons.INTERRUPTED to DownloadFailure.Interrupted,
                    LocalFileFailureReasons.OFFLINE to DownloadFailure.Offline,
                    LocalFileFailureReasons.SERVER to DownloadFailure.Server,
                    LocalFileFailureReasons.STORAGE to DownloadFailure.Storage,
                    LocalFileFailureReasons.NO_SPACE to DownloadFailure.NoSpace,
                    "unknown" to DownloadFailure.Other,
                )
            for ((reason, expected) in failures) {
                val failed = withFile(LocalFileState.Failed, reason = reason)
                backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { failed.state.collect {} }
                runCurrent()
                assertEquals(expected, failed.state.value.downloadFailure)
                assertEquals(BookPrimaryAction.Download, failed.state.value.primaryAction)
                assertFalse(failed.state.value.downloading)
            }
        }

    @Test
    fun missingBookAndErrorStatesAndRetry(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val missing = viewModel(detail = null)
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { missing.state.collect {} }
            runCurrent()
            assertTrue(missing.state.value.loaded)
            assertTrue(missing.state.value.missing)
            assertEquals(BookPrimaryAction.None, missing.state.value.primaryAction)

            val failing = viewModel(fail = true)
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { failing.state.collect {} }
            runCurrent()
            assertTrue(failing.state.value.error)
            failing.retry()
            runCurrent()
            assertTrue(failing.state.value.error)

            val never = MutableStateFlow<BookDetail?>(null)
            val loading =
                BookViewModel(
                    bookId = SampleData.MIDDLEMARCH_ID,
                    highlightId = null,
                    observeBookDetail = { kotlinx.coroutines.flow.flow { never.collect { if (it != null) emit(it) } } },
                    observeAnnotations = { MutableStateFlow(emptyList()) },
                    observeTopics = { MutableStateFlow(emptyList()) },
                )
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { loading.state.collect {} }
            runCurrent()
            assertFalse(loading.state.value.loading)
            advanceTimeBy(300)
            runCurrent()
            assertTrue(loading.state.value.loading)
        }

    @Test
    fun pausedWaitingWifiNoSpaceAndDownloadedStatesExposeTheirActions(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val calls = mutableListOf<String>()

            fun withFile(
                state: LocalFileState,
                bytes: Long = 0,
                total: Long? = null,
                reason: String? = null,
            ): BookViewModel =
                viewModel(
                    detail =
                        SampleData.middlemarchDetail.copy(
                            localFile =
                                LocalFileInfo(
                                    bookId = SampleData.MIDDLEMARCH_ID,
                                    state = state,
                                    bytes = bytes,
                                    totalBytes = total,
                                    failureReason = reason,
                                ),
                        ),
                    onDownload = { calls += "download" },
                    onPauseDownload = { calls += "pause" },
                    onResumeDownload = { calls += "resume" },
                    onCancelDownload = { calls += "cancel" },
                    onRemoveDownload = { calls += "remove" },
                    onDownloadOnMobileData = { calls += "mobile" },
                )

            val paused = withFile(LocalFileState.Paused, bytes = 420, total = 1000)
            val waiting = withFile(LocalFileState.WaitingWifi)
            val noSpace = withFile(LocalFileState.Failed, reason = LocalFileFailureReasons.NO_SPACE)
            val downloaded = withFile(LocalFileState.Done, bytes = 2000, total = 2000)
            val running = withFile(LocalFileState.Running, bytes = 10, total = 1000)
            for (vm in listOf(paused, waiting, noSpace, downloaded, running)) {
                backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect {} }
            }
            runCurrent()

            assertTrue(paused.state.value.paused)
            assertEquals(BookPrimaryAction.Download, paused.state.value.primaryAction)
            assertEquals(42, paused.state.value.downloadPercent)
            paused.resumeDownload()
            paused.cancelDownload()

            assertTrue(waiting.state.value.waitingForWifi)
            assertEquals(BookPrimaryAction.Download, waiting.state.value.primaryAction)
            assertFalse(waiting.state.value.downloading)
            waiting.downloadOnMobileData()
            waiting.cancelDownload()

            assertEquals(DownloadFailure.NoSpace, noSpace.state.value.downloadFailure)
            noSpace.cancelDownload()

            assertTrue(downloaded.state.value.downloaded)
            assertEquals(BookPrimaryAction.Read, downloaded.state.value.primaryAction)
            assertEquals(2000L, downloaded.state.value.downloadedBytes)
            downloaded.removeDownload()

            assertTrue(running.state.value.downloading)
            assertFalse(running.state.value.paused)
            running.pauseDownload()
            running.cancelDownload()

            assertEquals(
                listOf("resume", "cancel", "mobile", "cancel", "cancel", "remove", "pause", "cancel"),
                calls,
            )
        }
}
