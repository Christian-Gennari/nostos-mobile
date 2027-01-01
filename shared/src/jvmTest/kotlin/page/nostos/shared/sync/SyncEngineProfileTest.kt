package page.nostos.shared.sync

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import page.nostos.shared.repository.AccountRepository
import page.nostos.shared.support.FakeNostosServer
import page.nostos.shared.support.FakeResponse
import page.nostos.shared.support.MutableClock
import page.nostos.shared.support.createTestDevice
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class SyncEngineProfileTest {
    private fun FakeNostosServer.profileRequests(): Int = requestLog.count { it.path == "/mobile/v1/account" }

    @Test
    fun syncStoresTheProfileAndAsksAgainAfterAnHour(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            server.accountName = "Ada Lovelace"
            server.accountEmail = "ada@example.com"
            server.accountPlan = "Standard"
            val device = createTestDevice(server, clock)
            val accounts = AccountRepository(device.database)
            try {
                assertIs<SyncResult.Success>(device.engine.syncNow())
                val first = assertNotNull(accounts.observeAccount().first())
                assertEquals("Ada Lovelace", first.name)
                assertEquals("ada@example.com", first.email)
                assertEquals("Standard", first.planName)

                server.accountPlan = "Pro"
                server.resetRequestLog()
                assertIs<SyncResult.Success>(device.engine.syncNow())
                assertEquals(0, server.profileRequests())

                clock.advance(SyncEngine.PROFILE_REFRESH_MILLIS)
                assertIs<SyncResult.Success>(device.engine.syncNow())
                assertEquals(1, server.profileRequests())
                assertEquals("Pro", accounts.observeAccount().first()?.planName)
            } finally {
                device.close()
            }
        }

    @Test
    fun aMissingNameKeepsTheStoredOneAndAMissingPlanClearsIt(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            server.accountName = "Ada Lovelace"
            server.accountEmail = "ada@example.com"
            server.accountPlan = "Pro"
            val device = createTestDevice(server, clock)
            val accounts = AccountRepository(device.database)
            try {
                assertIs<SyncResult.Success>(device.engine.syncNow())
                server.accountName = null
                server.accountEmail = null
                server.accountPlan = null
                clock.advance(SyncEngine.PROFILE_REFRESH_MILLIS)
                assertIs<SyncResult.Success>(device.engine.syncNow())

                val account = assertNotNull(accounts.observeAccount().first())
                assertEquals("Ada Lovelace", account.name)
                assertEquals("ada@example.com", account.email)
                assertNull(account.planName)
            } finally {
                device.close()
            }
        }

    @Test
    fun aFailedProfileReadNeverFailsTheRound(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            server.forcedError = { request ->
                if (request.path == "/mobile/v1/account") {
                    FakeResponse(
                        status = 503,
                        headers = mapOf("Content-Type" to "application/json"),
                        body = """{"error":"busy"}""".encodeToByteArray(),
                    )
                } else {
                    null
                }
            }
            val device = createTestDevice(server, clock)
            try {
                assertIs<SyncResult.Success>(device.engine.syncNow())
                assertNull(AccountRepository(device.database).observeAccount().first()?.planName)
            } finally {
                device.close()
            }
        }
}
