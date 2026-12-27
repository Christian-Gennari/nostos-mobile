package page.nostos.shared.sync

import kotlinx.coroutines.runBlocking
import page.nostos.shared.repository.ServerFeatures
import page.nostos.shared.store.AccountStates
import page.nostos.shared.support.Cut
import page.nostos.shared.support.CutKind
import page.nostos.shared.support.FakeNostosServer
import page.nostos.shared.support.FakeResponse
import page.nostos.shared.support.MutableClock
import page.nostos.shared.support.createTestDevice
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class SyncEngineCapabilitiesTest {
    private val baseFeatures =
        listOf(
            "pairing",
            "topics",
            "annotations",
            "progress",
            "files",
            "library",
            "collections",
        )

    @Test
    fun existingPairedAccountRefreshesFeaturesAndServerVersionOnSync(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            server.capabilitiesFeatures = baseFeatures
            server.capabilitiesServerVersion = "1.0.0"
            val device = createTestDevice(server, clock)
            try {
                assertIs<SyncResult.Success>(device.engine.syncNow())
                val first = assertNotNull(device.database.serverAccountDao().get())
                assertEquals("1.0.0", first.serverVersion)
                assertFalse(ServerFeatures.DISCOVER in ServerFeatures.parse(first.features))
                assertEquals(AccountStates.SIGNED_IN, first.state)

                server.capabilitiesFeatures = baseFeatures + ServerFeatures.DISCOVER
                server.capabilitiesServerVersion = "1.1.0"
                server.resetRequestLog()
                assertIs<SyncResult.Success>(device.engine.syncNow())

                val refreshed = assertNotNull(device.database.serverAccountDao().get())
                assertEquals("1.1.0", refreshed.serverVersion)
                assertTrue(ServerFeatures.DISCOVER in ServerFeatures.parse(refreshed.features))
                assertEquals(AccountStates.SIGNED_IN, refreshed.state)
                assertEquals(first.pairedAtMillis, refreshed.pairedAtMillis)
                assertEquals(first.origin, refreshed.origin)
                val firstRequest = server.requestLog.first()
                assertEquals("GET", firstRequest.method)
                assertEquals("/mobile/v1/capabilities", firstRequest.path)
            } finally {
                device.close()
            }
        }

    @Test
    fun capabilityRefreshKeepsStateClockOffsetAndPairingTime(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            server.capabilitiesFeatures = baseFeatures
            server.capabilitiesServerVersion = "1.0.0"
            val device = createTestDevice(server, clock)
            try {
                assertIs<SyncResult.Success>(device.engine.syncNow())
                val before = assertNotNull(device.database.serverAccountDao().get())
                device.database.serverAccountDao().upsert(before.copy(clockOffsetMillis = 12_345L))

                server.capabilitiesFeatures = baseFeatures + ServerFeatures.DISCOVER
                server.capabilitiesServerVersion = "1.1.0"
                server.resetRequestLog()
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
                val result = device.engine.syncNow()
                assertFalse(result is SyncResult.Success)

                val after = assertNotNull(device.database.serverAccountDao().get())
                assertEquals("1.1.0", after.serverVersion)
                assertTrue(ServerFeatures.DISCOVER in ServerFeatures.parse(after.features))
                assertEquals(AccountStates.SIGNED_IN, after.state)
                assertEquals(12_345L, after.clockOffsetMillis)
                assertEquals(before.pairedAtMillis, after.pairedAtMillis)
            } finally {
                device.close()
            }
        }

    @Test
    fun offlineCapabilitiesFailureKeepsStoredFeaturesAndSyncContinues(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            server.capabilitiesFeatures = baseFeatures
            server.capabilitiesServerVersion = "1.0.0"
            val device = createTestDevice(server, clock)
            try {
                assertIs<SyncResult.Success>(device.engine.syncNow())
                val before = assertNotNull(device.database.serverAccountDao().get())

                server.resetRequestLog()
                server.cut = Cut(server.requestCount, CutKind.BeforeRequest)
                val result = device.engine.syncNow()

                assertIs<SyncResult.Success>(result)
                val after = assertNotNull(device.database.serverAccountDao().get())
                assertEquals(before.features, after.features)
                assertEquals(before.serverVersion, after.serverVersion)
                assertEquals(before.pairedAtMillis, after.pairedAtMillis)
                assertEquals(AccountStates.SIGNED_IN, after.state)
                assertTrue(server.requestLog.any { it.path == "/mobile/v1/topics/sync" })
            } finally {
                device.close()
            }
        }

    @Test
    fun newAccountStillStoresCapabilitiesAtPairing(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            server.capabilitiesFeatures = baseFeatures + ServerFeatures.DISCOVER
            server.capabilitiesServerVersion = "1.2.3"
            val device = createTestDevice(server, clock)
            try {
                assertIs<SyncResult.Success>(device.engine.syncNow())
                val account = assertNotNull(device.database.serverAccountDao().get())
                assertEquals("1.2.3", account.serverVersion)
                assertTrue(ServerFeatures.DISCOVER in ServerFeatures.parse(account.features))
                assertEquals(AccountStates.SIGNED_IN, account.state)
            } finally {
                device.close()
            }
        }
}
