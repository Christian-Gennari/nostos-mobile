package page.nostos.app.ui.screens.sync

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
import page.nostos.shared.protocol.NostosError
import page.nostos.shared.sync.SyncStatus

@OptIn(ExperimentalCoroutinesApi::class)
class SyncProgressViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun mapsFetchedCountsDoneAndErrors(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val status = MutableStateFlow(SyncStatus(running = true))
            var retries = 0
            val viewModel = SyncProgressViewModel(status, onRetry = { retries += 1 })
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                viewModel.state.collect {}
            }
            runCurrent()
            assertTrue(viewModel.state.value.running)
            assertEquals(0, viewModel.state.value.fetchedBooks)
            assertNull(viewModel.state.value.totalBooks)

            status.value = SyncStatus(running = true, libraryBooksFetched = 340, libraryBooksTotal = 1020)
            runCurrent()
            assertEquals(340, viewModel.state.value.fetchedBooks)
            assertEquals(1020, viewModel.state.value.totalBooks)
            assertFalse(viewModel.state.value.done)

            status.value = SyncStatus(running = false, lastSuccessAtMillis = 1234, libraryBooksFetched = 1020, libraryBooksTotal = 1020)
            runCurrent()
            assertTrue(viewModel.state.value.done)
            assertNull(viewModel.state.value.error)

            status.value = SyncStatus(running = false, lastError = NostosError.Offline())
            runCurrent()
            assertTrue(viewModel.state.value.error is NostosError.Offline)
            assertFalse(viewModel.state.value.done)

            // 401 is handled by the signed-out notice, not this error panel.
            status.value = SyncStatus(running = false, lastError = NostosError.Unauthorised)
            runCurrent()
            assertNull(viewModel.state.value.error)

            viewModel.retry()
            assertEquals(1, retries)
        }
}
