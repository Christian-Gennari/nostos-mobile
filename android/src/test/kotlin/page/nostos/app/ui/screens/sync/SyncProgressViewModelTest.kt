package page.nostos.app.ui.screens.sync

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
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
import page.nostos.shared.protocol.NostosError
import page.nostos.shared.sync.SyncStatus

@OptIn(ExperimentalCoroutinesApi::class)
class SyncProgressViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun mapsCountsDoneAndErrorsAndRevealsContentAfter300Ms(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            var now = 10_000L
            val status = MutableStateFlow(SyncStatus(running = true))
            var retries = 0
            val viewModel = SyncProgressViewModel(status, onRetry = { retries += 1 }, clock = { now })
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            assertTrue(viewModel.state.value.running)
            assertEquals(0, viewModel.state.value.fetchedBooks)
            assertNull(viewModel.state.value.totalBooks)
            assertFalse("nothing is drawn in the first 300 ms", viewModel.state.value.showContent)

            status.value = SyncStatus(running = true, libraryBooksFetched = 340, libraryBooksTotal = 1020)
            runCurrent()
            assertEquals(340, viewModel.state.value.fetchedBooks)
            assertEquals(1020, viewModel.state.value.totalBooks)
            assertFalse(viewModel.state.value.done)
            assertFalse(viewModel.state.value.showContent)

            advanceTimeBy(299)
            runCurrent()
            assertFalse(viewModel.state.value.showContent)
            advanceTimeBy(1)
            runCurrent()
            assertTrue(viewModel.state.value.showContent)

            // Finished after more than two seconds: the screen stays with Go to Home.
            now = 13_000L
            status.value =
                SyncStatus(
                    running = false,
                    lastSuccessAtMillis = now,
                    libraryBooksFetched = 1020,
                    libraryBooksTotal = 1020,
                )
            runCurrent()
            assertTrue(viewModel.state.value.done)
            assertNull(viewModel.state.value.error)
            assertFalse("slow first sync must not jump to Home", viewModel.state.value.autoHome)

            status.value = SyncStatus(running = false, lastError = NostosError.Offline())
            runCurrent()
            assertTrue(viewModel.state.value.error is NostosError.Offline)
            assertFalse(viewModel.state.value.done)
            assertFalse(viewModel.state.value.autoHome)

            // 401 is handled by the signed-out notice, not this error panel.
            status.value = SyncStatus(running = false, lastError = NostosError.Unauthorised)
            runCurrent()
            assertNull(viewModel.state.value.error)

            viewModel.retry()
            assertEquals(1, retries)
        }

    @Test
    fun fastSyncGoesHomeByItselfWithoutFlashing(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            var now = 10_000L
            val status = MutableStateFlow(SyncStatus(running = true))
            val viewModel = SyncProgressViewModel(status, onRetry = {}, clock = { now })
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            now = 11_400L
            status.value = SyncStatus(running = false, lastSuccessAtMillis = now, libraryBooksFetched = 2, libraryBooksTotal = 2)
            runCurrent()
            assertTrue(viewModel.state.value.done)
            assertTrue("done within two seconds navigates to Home", viewModel.state.value.autoHome)
            // Content has not been revealed yet, so no half-second screen flashes.
            assertFalse(viewModel.state.value.showContent)

            // A tiny sync finished before 300 ms is still done and auto-homes.
            val instantStatus =
                MutableStateFlow(
                    SyncStatus(running = false, lastSuccessAtMillis = 11_400L, libraryBooksFetched = 1, libraryBooksTotal = 1),
                )
            val instant = SyncProgressViewModel(instantStatus, onRetry = {}, clock = { 11_800L })
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { instant.state.collect {} }
            runCurrent()
            assertTrue(instant.state.value.done)
            assertTrue(instant.state.value.autoHome)
            assertFalse(instant.state.value.showContent)
        }
}
