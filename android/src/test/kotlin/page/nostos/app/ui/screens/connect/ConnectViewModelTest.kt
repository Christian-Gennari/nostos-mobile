package page.nostos.app.ui.screens.connect

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import page.nostos.app.ReconnectReason
import page.nostos.app.data.NOSTOS_CLOUD_ORIGIN
import page.nostos.app.data.PairingGateway
import page.nostos.app.data.ServerCheck
import page.nostos.app.testing.MainDispatcherRule
import page.nostos.shared.protocol.NostosError
import page.nostos.shared.protocol.PairPollResponse
import page.nostos.shared.protocol.PairStartResponse
import page.nostos.shared.server.ServerAddressError
import page.nostos.shared.server.ServerOrigin
import page.nostos.shared.server.ServerScheme

@OptIn(ExperimentalCoroutinesApi::class)
class ConnectViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private class FakeGateway : PairingGateway {
        val checkInputs = mutableListOf<String>()
        var result: ServerCheck =
            ServerCheck.Ready(ServerOrigin(ServerScheme.Https, "app.nostos.page"), "1.4.2", emptyList())

        override suspend fun checkServer(input: String): ServerCheck {
            checkInputs += input
            return result
        }

        override suspend fun startPairing(
            originUrl: String,
            deviceName: String,
            devicePublicKey: String,
        ): PairStartResponse = error("Connect must never call pair/start")

        override suspend fun pollPairing(
            originUrl: String,
            pairId: String,
        ): PairPollResponse = error("Connect must never poll")

        override suspend fun accountId(
            originUrl: String,
            token: String,
        ): String? = error("Connect must never read the account")

        override fun pairingPublicKey(): String = error("Connect must never need a key")
    }

    private fun createViewModel(
        gateway: FakeGateway,
        saved: SavedStateHandle = SavedStateHandle(),
        sessionOrigin: String? = null,
        notice: ReconnectReason? = null,
    ): ConnectViewModel =
        ConnectViewModel(
            gateway = gateway,
            savedState = saved,
            currentSessionOrigin = { sessionOrigin },
            noticeProvider = { notice },
        )

    @Test
    fun cloudUsesTheSingleCloudConstantAndOpensPairing(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val gateway = FakeGateway()
            val viewModel = createViewModel(gateway)
            val events = mutableListOf<ConnectEvent>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                viewModel.events.collect { events += it }
            }
            runCurrent()
            viewModel.connectCloud()
            runCurrent()
            assertEquals(listOf(NOSTOS_CLOUD_ORIGIN), gateway.checkInputs)
            assertEquals("https://app.nostos.page", NOSTOS_CLOUD_ORIGIN)
            assertEquals(
                listOf(
                    ConnectEvent.OpenPairing(
                        originUrl = "https://app.nostos.page",
                        httpOnly = false,
                        replaceLocalData = false,
                    ),
                ),
                events,
            )
            assertNull(viewModel.state.value.serverError)
        }

    @Test
    fun invalidAddressAndServerFailuresShowClearProblemsWithoutNavigating(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val gateway = FakeGateway()
            val viewModel = createViewModel(gateway)
            val events = mutableListOf<ConnectEvent>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                viewModel.events.collect { events += it }
            }
            runCurrent()
            viewModel.toggleOwnServer()
            viewModel.updateAddress("http://nostos.example.com")
            gateway.result = ServerCheck.InvalidAddress(ServerAddressError.InsecurePublicHost("nostos.example.com"))
            viewModel.submitAddress()
            runCurrent()
            assertEquals(
                ServerAddressError.InsecurePublicHost("nostos.example.com"),
                viewModel.state.value.addressError,
            )
            assertTrue(events.isEmpty())

            gateway.result = ServerCheck.Failed(NostosError.Offline())
            viewModel.submitAddress()
            runCurrent()
            assertTrue(viewModel.state.value.serverError is NostosError.Offline)
            assertNull(viewModel.state.value.addressError)
            assertTrue(events.isEmpty())
        }

    @Test
    fun privateHttpNeedsAnExplicitContinueTap(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val gateway = FakeGateway()
            val httpOrigin = ServerOrigin(ServerScheme.Http, "192.168.1.20", 5099)
            gateway.result = ServerCheck.Ready(httpOrigin, "1.4.2", emptyList())
            val viewModel = createViewModel(gateway)
            val events = mutableListOf<ConnectEvent>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                viewModel.events.collect { events += it }
            }
            runCurrent()
            viewModel.toggleOwnServer()
            viewModel.updateAddress("192.168.1.20:5099")
            viewModel.submitAddress()
            runCurrent()
            assertNotNull(viewModel.state.value.httpWarning)
            assertTrue("no pairing may start before the tap", events.isEmpty())

            viewModel.confirmHttp()
            assertEquals(
                listOf(
                    ConnectEvent.OpenPairing(
                        originUrl = "http://192.168.1.20:5099",
                        httpOnly = true,
                        replaceLocalData = false,
                    ),
                ),
                events,
            )
            assertNull(viewModel.state.value.httpWarning)

            events.clear()
            viewModel.submitAddress()
            runCurrent()
            assertNotNull(viewModel.state.value.httpWarning)
            viewModel.cancelHttp()
            assertNull(viewModel.state.value.httpWarning)
            assertTrue(events.isEmpty())
        }

    @Test
    fun differentServerAsksBeforeRemovingLocalDataWhileSameServerKeepsIt(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val gateway = FakeGateway()
            val events = mutableListOf<ConnectEvent>()
            val viewModel = createViewModel(gateway, sessionOrigin = "https://old.example.com")
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                viewModel.events.collect { events += it }
            }
            runCurrent()
            gateway.result =
                ServerCheck.Ready(ServerOrigin(ServerScheme.Https, "new.example.com"), "1.4.2", emptyList())
            viewModel.connectCloud()
            runCurrent()
            assertNotNull(viewModel.state.value.removeDataPrompt)
            assertTrue("must ask before opening pairing for another server", events.isEmpty())

            viewModel.confirmRemoveData()
            assertEquals(
                listOf(
                    ConnectEvent.OpenPairing(
                        originUrl = "https://new.example.com",
                        httpOnly = false,
                        replaceLocalData = true,
                    ),
                ),
                events,
            )

            events.clear()
            gateway.result =
                ServerCheck.Ready(ServerOrigin(ServerScheme.Https, "app.nostos.page"), "1.4.2", emptyList())
            val same =
                createViewModel(
                    gateway,
                    sessionOrigin = "https://app.nostos.page/",
                )
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                same.events.collect { events += it }
            }
            runCurrent()
            same.connectCloud()
            runCurrent()
            assertNull(same.state.value.removeDataPrompt)
            assertEquals(
                listOf(
                    ConnectEvent.OpenPairing(
                        originUrl = "https://app.nostos.page",
                        httpOnly = false,
                        replaceLocalData = false,
                    ),
                ),
                events,
            )
        }

    @Test
    fun addressAndOwnServerChoiceSurviveProcessDeathAndNoticeShowsReconnectReason(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val saved = SavedStateHandle()
            val gateway = FakeGateway()
            val first = createViewModel(gateway, saved = saved, notice = ReconnectReason.KeyUnavailable)
            runCurrent()
            assertEquals(ReconnectReason.KeyUnavailable, first.state.value.notice)
            first.toggleOwnServer()
            first.updateAddress("https://books.example.com")
            assertEquals(true, saved["connect_own_server"])
            assertEquals("https://books.example.com", saved["connect_address"])

            val restored = createViewModel(gateway, saved = saved)
            assertEquals(true, restored.state.value.ownServerOpen)
            assertEquals("https://books.example.com", restored.state.value.address)
        }
}
