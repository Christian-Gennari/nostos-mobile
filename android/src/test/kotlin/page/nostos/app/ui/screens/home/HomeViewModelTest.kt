package page.nostos.app.ui.screens.home

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import page.nostos.app.LaunchState
import page.nostos.app.ReconnectReason
import page.nostos.app.testing.MainDispatcherRule
import page.nostos.shared.sync.SyncStatus

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun mapsReconnectReasonAndSyncStateAndRefreshes(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val launch = MutableStateFlow<LaunchState>(LaunchState.Home(ReconnectReason.SignedOutByServer))
            val status = MutableStateFlow(SyncStatus(running = false))
            var refreshes = 0
            val viewModel = HomeViewModel(launch, status, onRefresh = { refreshes += 1 })
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                viewModel.state.collect {}
            }
            runCurrent()
            assertEquals(ReconnectReason.SignedOutByServer, viewModel.state.value.reconnect)
            assertTrue(!viewModel.state.value.syncing)

            status.value = SyncStatus(running = true)
            runCurrent()
            assertTrue(viewModel.state.value.syncing)
            assertEquals(ReconnectReason.SignedOutByServer, viewModel.state.value.reconnect)

            launch.value = LaunchState.Home(null)
            runCurrent()
            assertNull(viewModel.state.value.reconnect)

            launch.value = LaunchState.Home(ReconnectReason.KeyUnavailable)
            runCurrent()
            assertEquals(ReconnectReason.KeyUnavailable, viewModel.state.value.reconnect)

            viewModel.refresh()
            assertEquals(1, refreshes)
        }
}
