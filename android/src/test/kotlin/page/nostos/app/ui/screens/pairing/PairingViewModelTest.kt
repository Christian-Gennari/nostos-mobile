package page.nostos.app.ui.screens.pairing

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import page.nostos.app.data.DeviceNameProvider
import page.nostos.app.data.PairingGateway
import page.nostos.app.data.ServerCheck
import page.nostos.app.testing.MainDispatcherRule
import page.nostos.shared.protocol.NostosError
import page.nostos.shared.protocol.PairPollResponse
import page.nostos.shared.protocol.PairStartResponse
import page.nostos.shared.server.ServerOrigin
import page.nostos.shared.server.ServerScheme

@OptIn(ExperimentalCoroutinesApi::class)
class PairingViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private class FakePairingGateway : PairingGateway {
        val checkInputs = mutableListOf<String>()
        var checkResult: ServerCheck =
            ServerCheck.Ready(ServerOrigin(ServerScheme.Https, "nostos.test"), "1.4.2", emptyList())

        val startCalls = mutableListOf<Triple<String, String, String>>()
        var started = PairStartResponse(pairId = "pair-1", code = "K7M2QP", expiresAt = "2026-12-22T12:30:00Z")
        var startError: Throwable? = null
        val pollCalls = mutableListOf<String>()
        val pollResponses = ArrayDeque<suspend () -> PairPollResponse>()

        override suspend fun checkServer(input: String): ServerCheck {
            checkInputs += input
            return checkResult
        }

        override suspend fun startPairing(
            originUrl: String,
            deviceName: String,
            devicePublicKey: String,
        ): PairStartResponse {
            startCalls += Triple(originUrl, deviceName, devicePublicKey)
            startError?.let { throw it }
            return started
        }

        override suspend fun pollPairing(
            originUrl: String,
            pairId: String,
        ): PairPollResponse {
            pollCalls += pairId
            val next = pollResponses.removeFirstOrNull() ?: { PairPollResponse("pending") }
            return next()
        }

        override fun pairingPublicKey(): String = "cHVibGljLWtleQ"
    }

    private data class Completion(
        val originUrl: String,
        val deviceName: String,
        val token: String,
        val replaceLocalData: Boolean,
    )

    private fun savedState(
        origin: String = "https://nostos.test",
        replaceLocalData: Boolean = false,
        httpOnly: Boolean = false,
    ) = SavedStateHandle(
        mapOf(
            "originUrl" to origin,
            "replaceLocalData" to replaceLocalData,
            "httpOnly" to httpOnly,
        ),
    )

    private val createdViewModels = mutableListOf<PairingViewModel>()

    private fun runPairingTest(block: suspend TestScope.() -> Unit) =
        runTest(mainDispatcherRule.dispatcher) {
            try {
                block()
            } finally {
                createdViewModels.forEach { it.viewModelScope.cancel() }
                createdViewModels.clear()
            }
        }

    private fun createViewModel(
        gateway: FakePairingGateway,
        saved: SavedStateHandle = savedState(),
        returnEvents: MutableSharedFlow<Boolean> = MutableSharedFlow(extraBufferCapacity = 4),
        completions: MutableList<Completion> = mutableListOf(),
    ): PairingViewModel =
        PairingViewModel(
            gateway = gateway,
            savedState = saved,
            deviceNameProvider = DeviceNameProvider { "Pixel 10" },
            completePairing = { origin, name, token, replace ->
                completions += Completion(origin, name, token, replace)
            },
            returnEvents = returnEvents,
        ).also { createdViewModels += it }

    @Test
    fun deviceNameIsValidatedBeforeAnyRequest(): Unit =
        runPairingTest {
            val gateway = FakePairingGateway()
            val viewModel = createViewModel(gateway)
            runCurrent()
            assertEquals("Pixel 10", viewModel.state.value.deviceName)

            viewModel.updateDeviceName("   ")
            viewModel.startPairing()
            runCurrent()
            assertEquals(DeviceNameProblem.Empty, viewModel.state.value.deviceNameProblem)
            assertTrue(gateway.startCalls.isEmpty())

            viewModel.updateDeviceName("x".repeat(81))
            viewModel.startPairing()
            runCurrent()
            assertEquals(DeviceNameProblem.TooLong, viewModel.state.value.deviceNameProblem)
            assertTrue(gateway.startCalls.isEmpty())
        }

    @Test
    fun startShowsCodeOpensPageAndPollsUntilApproved(): Unit =
        runPairingTest {
            val gateway = FakePairingGateway()
            val completions = mutableListOf<Completion>()
            val viewModel = createViewModel(gateway, completions = completions)
            val events = mutableListOf<PairingEvent>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                viewModel.events.collect { events += it }
            }
            runCurrent()

            viewModel.startPairing()
            runCurrent()
            assertEquals(PairingPhase.Waiting, viewModel.state.value.phase)
            assertEquals("K7M2QP", viewModel.state.value.code)
            assertEquals(listOf(Triple("https://nostos.test", "Pixel 10", "cHVibGljLWtleQ")), gateway.startCalls)
            assertEquals(
                listOf(PairingEvent.OpenPage("https://nostos.test/pair?code=K7M2QP&return=app")),
                events,
            )
            assertEquals("hitting the poll endpoint is not allowed before the interval", 0, gateway.pollCalls.size)

            gateway.pollResponses += { PairPollResponse("pending") }
            advanceTimeBy(2_000)
            runCurrent()
            assertEquals(listOf("pair-1"), gateway.pollCalls)
            assertNull(viewModel.state.value.pollError)

            gateway.pollResponses += { PairPollResponse("approved", token = "device-token") }
            advanceTimeBy(2_000)
            runCurrent()
            assertEquals(2, gateway.pollCalls.size)
            assertEquals(
                listOf(Completion("https://nostos.test", "Pixel 10", "device-token", false)),
                completions,
            )
            assertEquals(PairingPhase.Approved, viewModel.state.value.phase)
            assertEquals(PairingEvent.Approved, events.last())

            // Polling stops after approval.
            advanceTimeBy(10_000)
            runCurrent()
            assertEquals(2, gateway.pollCalls.size)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun appReturnAndReturnLinkTriggerAnImmediatePoll(): Unit =
        runPairingTest {
            val gateway = FakePairingGateway()
            val returnEvents = MutableSharedFlow<Boolean>(extraBufferCapacity = 4)
            val viewModel = createViewModel(gateway, returnEvents = returnEvents)
            runCurrent()
            viewModel.startPairing()
            runCurrent()
            gateway.pollResponses += { PairPollResponse("pending") }

            advanceTimeBy(100)
            runCurrent()
            assertEquals(0, gateway.pollCalls.size)
            viewModel.onAppReturned(false)
            runCurrent()
            assertEquals(1, gateway.pollCalls.size)

            gateway.pollResponses += { PairPollResponse("pending") }
            returnEvents.tryEmit(false)
            runCurrent()
            assertEquals(2, gateway.pollCalls.size)

            gateway.pollResponses += { PairPollResponse("pending") }
            viewModel.onHostResumed()
            runCurrent()
            assertEquals(3, gateway.pollCalls.size)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun deniedReturnLinkOrDeniedPollStopsPollingAndShowsDenied(): Unit =
        runPairingTest {
            val gateway = FakePairingGateway()
            val returnEvents = MutableSharedFlow<Boolean>(extraBufferCapacity = 4)
            val viewModel = createViewModel(gateway, returnEvents = returnEvents)
            runCurrent()
            viewModel.startPairing()
            runCurrent()

            // denied=1 from nostos://paired?denied=1 arrives through the bus.
            returnEvents.tryEmit(true)
            runCurrent()
            assertEquals(PairingPhase.Denied, viewModel.state.value.phase)
            advanceTimeBy(10_000)
            runCurrent()
            assertEquals(0, gateway.pollCalls.size)

            // Asking for a new code works and polls again.
            gateway.started = PairStartResponse(pairId = "pair-2", code = "NEW123", expiresAt = "2026-12-22T12:40:00Z")
            viewModel.startPairing()
            runCurrent()
            assertEquals(PairingPhase.Waiting, viewModel.state.value.phase)
            assertEquals("NEW123", viewModel.state.value.code)
            gateway.pollResponses += { PairPollResponse("denied") }
            advanceTimeBy(2_000)
            runCurrent()
            assertEquals(PairingPhase.Denied, viewModel.state.value.phase)
            assertEquals(1, gateway.pollCalls.size)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun returnLinkNeverPairsByItselfWhenNotWaiting(): Unit =
        runPairingTest {
            val gateway = FakePairingGateway()
            val viewModel = createViewModel(gateway)
            runCurrent()
            assertEquals(PairingPhase.Ready, viewModel.state.value.phase)
            viewModel.onAppReturned(false)
            viewModel.onAppReturned(true)
            runCurrent()
            assertTrue(gateway.startCalls.isEmpty())
            assertTrue(gateway.pollCalls.isEmpty())
            assertEquals(PairingPhase.Ready, viewModel.state.value.phase)
        }

    @Test
    fun expiredCodeShowsExpiredAndAllowsANewCode(): Unit =
        runPairingTest {
            val gateway = FakePairingGateway()
            val viewModel = createViewModel(gateway)
            runCurrent()
            viewModel.startPairing()
            runCurrent()
            gateway.pollResponses += { PairPollResponse("expired") }
            advanceTimeBy(2_000)
            runCurrent()
            assertEquals(PairingPhase.Expired, viewModel.state.value.phase)
            advanceTimeBy(10_000)
            runCurrent()
            assertEquals(1, gateway.pollCalls.size)

            gateway.started = PairStartResponse(pairId = "pair-3", code = "NEW999", expiresAt = "2026-12-22T12:50:00Z")
            viewModel.startPairing()
            runCurrent()
            assertEquals(PairingPhase.Waiting, viewModel.state.value.phase)
            assertEquals("NEW999", viewModel.state.value.code)
            assertEquals(2, gateway.startCalls.size)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun rateLimitedPollWaitsTheRetryAfterAndIsNotWokenEarly(): Unit =
        runPairingTest {
            val gateway = FakePairingGateway()
            val viewModel = createViewModel(gateway)
            try {
                runCurrent()
                viewModel.startPairing()
                runCurrent()
                gateway.pollResponses += { throw NostosError.RateLimited(retryAfterSeconds = 5) }
                advanceTimeBy(2_000)
                runCurrent()
                assertEquals(1, gateway.pollCalls.size)
                assertTrue(viewModel.state.value.pollError is NostosError.RateLimited)

                // App return does not shorten the server's Retry-After.
                viewModel.onAppReturned(false)
                runCurrent()
                advanceTimeBy(1_000)
                runCurrent()
                assertEquals(1, gateway.pollCalls.size)

                gateway.pollResponses += { PairPollResponse("pending") }
                advanceTimeBy(3_999)
                runCurrent()
                assertEquals(1, gateway.pollCalls.size)
                advanceTimeBy(1)
                runCurrent()
                assertEquals(2, gateway.pollCalls.size)
                assertNull(viewModel.state.value.pollError)
            } finally {
                viewModel.viewModelScope.cancel()
            }
        }

    @Test
    fun startErrorIsShownAndRetryStartsPairing(): Unit =
        runPairingTest {
            val gateway = FakePairingGateway()
            gateway.startError = NostosError.RateLimited(retryAfterSeconds = 9)
            val viewModel = createViewModel(gateway)
            runCurrent()
            viewModel.startPairing()
            runCurrent()
            assertEquals(PairingPhase.Ready, viewModel.state.value.phase)
            assertTrue(viewModel.state.value.startError is NostosError.RateLimited)
            assertEquals(1, gateway.startCalls.size)
            assertTrue(gateway.pollCalls.isEmpty())

            gateway.startError = null
            viewModel.startPairing()
            runCurrent()
            assertEquals(PairingPhase.Waiting, viewModel.state.value.phase)
            assertNull(viewModel.state.value.startError)
            assertEquals(2, gateway.startCalls.size)
            viewModel.viewModelScope.cancel()
        }

    @Test
    fun savedStateRestoresWaitingPairingAndResumesPollingWithReplaceFlag(): Unit =
        runPairingTest {
            val gateway = FakePairingGateway()
            gateway.pollResponses += { PairPollResponse("approved", token = "restored-token") }
            val saved =
                SavedStateHandle(
                    mapOf(
                        "originUrl" to "https://nostos.test",
                        "replaceLocalData" to true,
                        "httpOnly" to false,
                        "pairing_phase" to "Waiting",
                        "pairing_pair_id" to "pair-1",
                        "pairing_code" to "K7M2QP",
                        "pairing_device_name" to "Saved Phone",
                    ),
                )
            val completions = mutableListOf<Completion>()
            val viewModel = createViewModel(gateway, saved = saved, completions = completions)
            runCurrent()
            assertEquals(PairingPhase.Waiting, viewModel.state.value.phase)
            assertEquals("K7M2QP", viewModel.state.value.code)
            assertEquals("Saved Phone", viewModel.state.value.deviceName)

            advanceTimeBy(2_000)
            runCurrent()
            assertEquals(
                listOf(Completion("https://nostos.test", "Saved Phone", "restored-token", true)),
                completions,
            )
            assertEquals(PairingPhase.Approved, viewModel.state.value.phase)
            viewModel.viewModelScope.cancel()
        }
}
