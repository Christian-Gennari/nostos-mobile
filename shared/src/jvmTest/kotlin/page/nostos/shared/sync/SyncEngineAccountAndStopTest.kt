package page.nostos.shared.sync

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import page.nostos.shared.auth.AccountState
import page.nostos.shared.auth.Session
import page.nostos.shared.protocol.NostosError
import page.nostos.shared.store.AccountStates
import page.nostos.shared.support.FakeBook
import page.nostos.shared.support.FakeNostosServer
import page.nostos.shared.support.FakeResponse
import page.nostos.shared.support.MutableClock
import page.nostos.shared.support.createTestDevice
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SyncEngineAccountAndStopTest {
    private val bookId = "019b6f3e-4444-7000-8000-000000000001"

    private fun unauthorizedJson(): FakeResponse =
        FakeResponse(
            status = 401,
            headers = mapOf("Content-Type" to "application/json"),
            body = """{"error":"missing or invalid token"}""".encodeToByteArray(),
        )

    @Test
    fun everySyncRoundIsBoundToTheAccountTheEngineWasMadeFor(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            server.addBook(FakeBook(id = bookId, title = "Account Book"))
            val token = server.issueToken()
            val device =
                createTestDevice(
                    server,
                    clock,
                    name = "Phone",
                    token = token,
                    accountId = "account-a",
                )
            try {
                assertIs<SyncResult.Success>(device.engine.syncNow())
                server.resetRequestLog()

                device.sessionStore.save(
                    Session(
                        origin = "https://nostos.test",
                        deviceName = "Phone",
                        accountState = AccountState.SignedIn,
                        accountId = "account-b",
                    ),
                )
                val refused = device.engine.syncNow()
                assertFalse(refused is SyncResult.Success, "old engine must not sync for another account")
                assertEquals(0, server.requestLog.size, "no request may leave for the wrong account")
                assertEquals(token, device.tokenStore.load())
                assertEquals(AccountState.SignedIn, device.sessionStore.load()?.accountState)
                assertEquals(
                    AccountStates.SIGNED_IN,
                    device.database
                        .serverAccountDao()
                        .get()
                        ?.state,
                )
                assertFalse(device.engine.status.value.signedOutByServer)
            } finally {
                device.close()
            }
        }

    @Test
    fun stale401DoesNotClearANewerTokenOrSignOutTheSession(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            server.addBook(FakeBook(id = bookId, title = "Token Book"))
            val token = server.issueToken()
            val device = createTestDevice(server, clock, name = "Phone", token = token)
            try {
                assertIs<SyncResult.Success>(device.engine.syncNow())

                server.beforeHandle = { request ->
                    if (request.path == "/mobile/v1/topics/sync") {
                        device.tokenStore.save("newer-token")
                    }
                }
                server.forcedError = { request ->
                    if (request.path == "/mobile/v1/topics/sync") unauthorizedJson() else null
                }
                val result = device.engine.syncNow()
                assertFalse(result is SyncResult.SignedOut, "a stale 401 is not a sign-out")
                assertIs<NostosError.Unauthorised>((result as SyncResult.Failed).error)
                assertEquals("newer-token", device.tokenStore.load(), "the newer token must stay")
                assertEquals(AccountState.SignedIn, device.sessionStore.load()?.accountState)
                assertEquals(
                    AccountStates.SIGNED_IN,
                    device.database
                        .serverAccountDao()
                        .get()
                        ?.state,
                )
                assertFalse(device.engine.status.value.signedOutByServer)
            } finally {
                device.close()
            }
        }

    @Test
    fun stopCancelsAndJoinsARunningSyncNowAndRefusesNewWork(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            server.addBook(FakeBook(id = bookId, title = "Stop Book"))
            val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
            val device = createTestDevice(server, clock, name = "Phone", scope = scope)
            try {
                val started = CompletableDeferred<Unit>()
                val gate = CompletableDeferred<Unit>()
                server.beforeHandle = { request ->
                    if (request.path == "/mobile/v1/topics/sync") {
                        started.complete(Unit)
                        gate.await()
                    }
                }
                val running = async(Dispatchers.Default) { device.engine.syncNow() }
                withTimeout(5_000) { started.await() }

                withTimeout(5_000) { device.engine.stop() }
                assertTrue(running.isCompleted, "stop must join the running syncNow")

                val result = withTimeout(5_000) { running.await() }
                assertFalse(result is SyncResult.Success)

                val requestsAfterStop = server.requestCount
                val refused = device.engine.syncNow()
                assertFalse(refused is SyncResult.Success)
                assertEquals(requestsAfterStop, server.requestCount, "stopped engine sends no request")
                assertNull(device.engine.requestSync(), "stopped engine refuses background work")
                assertFalse(device.engine.status.value.running)
            } finally {
                scope.cancel()
                device.close()
            }
        }

    @Test
    fun stopCancelsTheBackgroundWorkerDuringBackoffAndRefusesNewWork(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            server.addBook(FakeBook(id = bookId, title = "Backoff Book"))
            val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
            val sleeping = CompletableDeferred<Unit>()
            val gate = CompletableDeferred<Unit>()
            val delays = mutableListOf<Long>()
            val device =
                createTestDevice(
                    server,
                    clock,
                    name = "Phone",
                    scope = scope,
                    sleeper = { delayMillis ->
                        delays += delayMillis
                        sleeping.complete(Unit)
                        gate.await()
                    },
                )
            try {
                server.forcedError = { request ->
                    if (request.path == "/mobile/v1/topics/sync") {
                        FakeResponse(
                            status = 503,
                            headers = mapOf("Content-Type" to "application/json"),
                            body = """{"error":"busy"}""".encodeToByteArray(),
                        )
                    } else {
                        null
                    }
                }
                val worker = device.engine.requestSync()
                assertTrue(worker != null)
                withTimeout(5_000) { sleeping.await() }
                assertEquals(1, delays.size)

                withTimeout(5_000) { device.engine.stop() }
                assertTrue(worker.isCompleted, "stop must join the background worker")
                val requestsAfterStop = server.requestCount
                gate.complete(Unit)
                delay(100)
                assertEquals(requestsAfterStop, server.requestCount, "no round after stop")
                assertNull(device.engine.requestSync())
                assertFalse(device.engine.syncNow() is SyncResult.Success)
                assertEquals(requestsAfterStop, server.requestCount)
            } finally {
                scope.cancel()
                device.close()
            }
        }
}
