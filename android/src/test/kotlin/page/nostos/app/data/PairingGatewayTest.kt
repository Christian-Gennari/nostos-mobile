package page.nostos.app.data

import android.app.Application
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import kotlinx.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import page.nostos.app.ui.screens.pairing.PairingViewModel
import page.nostos.shared.protocol.NostosError
import page.nostos.shared.protocol.NostosJson
import page.nostos.shared.protocol.PairStartRequest
import page.nostos.shared.server.ServerScheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PairingGatewayTest {
    private val capabilitiesJson =
        """{"protocol":"1","server_version":"1.4.2","features":["pairing","topics","annotations","progress","files","library","collections"]}"""

    private fun jsonHeaders() = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())

    @Test
    fun checkServerTriesHttpsFirstThenPrivateHttpWithoutAnyPairingRequest(): Unit =
        runBlocking {
            val requests = mutableListOf<Pair<String, String>>()
            val gateway =
                NetworkPairingGateway(
                    keySource =
                        page.nostos.app.data
                            .PairingKeySource { "cHVibGljLWtleQ" },
                    engineFactory = {
                        MockEngine { request ->
                            val protocol = request.url.protocol.name
                            requests += request.method.value to request.url.encodedPath
                            if (protocol == "https") throw IOException("connection refused")
                            respond(capabilitiesJson, HttpStatusCode.OK, jsonHeaders())
                        }
                    },
                )
            val result = gateway.checkServer("192.168.1.20:5099")
            assertTrue("expected Ready, got $result", result is ServerCheck.Ready)
            val ready = result as ServerCheck.Ready
            assertEquals(ServerScheme.Http, ready.origin.scheme)
            assertEquals("http://192.168.1.20:5099", ready.originUrl)
            assertTrue(ready.httpOnly)
            assertEquals(
                listOf("192.168.1.20:5099/pair", "app.nostos.page/pair"),
                listOf(
                    ready.shortAddress,
                    ServerCheck
                        .Ready(
                            page.nostos.shared.server
                                .ServerOrigin(ServerScheme.Https, "app.nostos.page"),
                            "1",
                            emptyList(),
                        ).shortAddress,
                ),
            )
            assertEquals(2, requests.size)
            assertTrue(requests.all { it.second == "/mobile/v1/capabilities" })
            assertTrue(requests.none { it.second.contains("pair") })
        }

    @Test
    fun checkServerReportsInvalidAddressWithoutNetwork(): Unit =
        runBlocking {
            var networkCalls = 0
            val gateway =
                NetworkPairingGateway(
                    keySource =
                        page.nostos.app.data
                            .PairingKeySource { "cHVibGljLWtleQ" },
                    engineFactory = {
                        MockEngine {
                            networkCalls += 1
                            respond(capabilitiesJson, HttpStatusCode.OK, jsonHeaders())
                        }
                    },
                )
            val invalid = gateway.checkServer("http://nostos.example.com")
            assertTrue("expected InvalidAddress, got $invalid", invalid is ServerCheck.InvalidAddress)
            assertEquals(0, networkCalls)
        }

    @Test
    fun checkServerRejectsANonNostosWebsiteAndAnOldServer(): Unit =
        runBlocking {
            val htmlGateway =
                NetworkPairingGateway(
                    keySource =
                        page.nostos.app.data
                            .PairingKeySource { "cHVibGljLWtleQ" },
                    engineFactory = {
                        MockEngine {
                            respond(
                                "<html>hello</html>",
                                HttpStatusCode.OK,
                                headersOf(HttpHeaders.ContentType, "text/html"),
                            )
                        }
                    },
                )
            val notNostos = htmlGateway.checkServer("https://nostos.example.com")
            assertTrue("expected Failed, got $notNostos", notNostos is ServerCheck.Failed)
            assertTrue(notNostos is ServerCheck.Failed && notNostos.error is NostosError.NotANostosServer)

            val oldGateway =
                NetworkPairingGateway(
                    keySource =
                        page.nostos.app.data
                            .PairingKeySource { "cHVibGljLWtleQ" },
                    engineFactory = {
                        MockEngine { request ->
                            if (request.url.encodedPath == "/mobile/v1/capabilities") {
                                respond("", HttpStatusCode.NotFound, headersOf())
                            } else {
                                respond(
                                    """{"deploymentMode":"SelfHosted","requiresAuthentication":false}""",
                                    HttpStatusCode.OK,
                                    jsonHeaders(),
                                )
                            }
                        }
                    },
                )
            val old = oldGateway.checkServer("https://nostos.example.com")
            assertTrue("expected Failed, got $old", old is ServerCheck.Failed)
            assertTrue(old is ServerCheck.Failed && old.error is NostosError.ServerTooOld)
        }

    @Test
    fun startPairingPostsDeviceNameAndKeyAndPollUsesPairId(): Unit =
        runBlocking {
            var startBody = ""
            var startPath = ""
            var pollPath = ""
            val gateway =
                NetworkPairingGateway(
                    keySource =
                        page.nostos.app.data
                            .PairingKeySource { "cHVibGljLWtleQ" },
                    engineFactory = {
                        MockEngine { request ->
                            when {
                                request.url.encodedPath == "/mobile/v1/pair/start" -> {
                                    startPath = request.url.encodedPath
                                    startBody = request.body.toByteArray().decodeToString()
                                    respond(
                                        """{"pair_id":"pair-1","code":"K7M2QP","expires_at":"2026-12-22T12:30:00Z"}""",
                                        HttpStatusCode.OK,
                                        jsonHeaders(),
                                    )
                                }

                                request.url.encodedPath.startsWith("/mobile/v1/pair/") -> {
                                    pollPath = request.url.encodedPath
                                    respond("""{"status":"pending"}""", HttpStatusCode.OK, jsonHeaders())
                                }

                                else -> {
                                    respond("", HttpStatusCode.NotFound, headersOf())
                                }
                            }
                        }
                    },
                )
            val started = gateway.startPairing("https://nostos.test", "Pixel 10", "cHVibGljLWtleQ")
            assertEquals("pair-1", started.pairId)
            assertEquals("K7M2QP", started.code)
            assertEquals("/mobile/v1/pair/start", startPath)
            val sent = NostosJson.decodeFromString(PairStartRequest.serializer(), startBody)
            assertEquals("Pixel 10", sent.deviceName)
            assertEquals("cHVibGljLWtleQ", sent.devicePublicKey)

            val polled = gateway.pollPairing("https://nostos.test", "pair-1")
            assertEquals("pending", polled.status)
            assertEquals("/mobile/v1/pair/pair-1", pollPath)
        }

    @Test
    fun accountIdUsesTheApprovedTokenAndTreats404AsMissingFeature(): Unit =
        runBlocking {
            var authorization = ""
            var requestedPath = ""
            val gateway =
                NetworkPairingGateway(
                    keySource =
                        page.nostos.app.data
                            .PairingKeySource { "cHVibGljLWtleQ" },
                    engineFactory = {
                        MockEngine { request ->
                            requestedPath = request.url.encodedPath
                            authorization = request.headers[HttpHeaders.Authorization].orEmpty()
                            if (request.url.host == "old.test") {
                                respond("", HttpStatusCode.NotFound, headersOf())
                            } else {
                                respond("""{"account":"acc-42"}""", HttpStatusCode.OK, jsonHeaders())
                            }
                        }
                    },
                )
            assertEquals("acc-42", gateway.accountId("https://nostos.test", "device-token"))
            assertEquals("/mobile/v1/account", requestedPath)
            assertEquals("Bearer device-token", authorization)
            assertEquals(null, gateway.accountId("https://old.test", "device-token"))
        }

    @Test
    fun pairingUrLAndShortAddressAreBuiltFromTheOrigin() {
        val origin =
            page.nostos.shared.server
                .ServerOrigin(ServerScheme.Https, "app.nostos.page")
        assertEquals(
            "https://app.nostos.page/pair?code=K7M2QP&return=app",
            pairingPageUrl(origin, "K7M2QP"),
        )
        assertEquals(
            "https://app.nostos.page/pair?code=A%2BB%20C&return=app",
            pairingPageUrl("https://app.nostos.page/", "A+B C"),
        )
        assertEquals("192.168.1.20:5099/pair", PairingViewModel.shortAddressFor("http://192.168.1.20:5099"))
        assertEquals("app.nostos.page/pair", PairingViewModel.shortAddressFor("https://app.nostos.page/"))
    }
}
