package page.nostos.shared.protocol

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.runBlocking
import page.nostos.shared.support.Cut
import page.nostos.shared.support.CutKind
import page.nostos.shared.support.FakeBook
import page.nostos.shared.support.FakeNostosServer
import page.nostos.shared.support.MutableClock
import page.nostos.shared.support.pairDevice
import java.io.ByteArrayOutputStream
import javax.net.ssl.SSLHandshakeException
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

class NostosApiTest {
    private fun fixture(name: String): String = requireNotNull(javaClass.getResource("/fixtures/$name")).readText()

    private fun apiWith(
        token: String? = "token",
        handler: suspend io.ktor.client.engine.mock.MockRequestHandleScope.(
            io.ktor.client.request.HttpRequestData,
        ) -> io.ktor.client.request.HttpResponseData,
    ): NostosApi =
        NostosApi(
            baseUrl = "https://nostos.test/",
            engine = MockEngine(handler),
            tokenProvider = { token },
            clock = MutableClock(),
        )

    private fun io.ktor.client.engine.mock.MockRequestHandleScope.jsonResponse(
        body: String,
        status: HttpStatusCode = HttpStatusCode.OK,
        headers: io.ktor.http.Headers = headersOf(HttpHeaders.ContentType, "application/json"),
    ) = respond(body, status, headers)

    @Test
    fun capabilitiesReadsTheFixtureAndAcceptsUnknownFields(): Unit =
        runBlocking {
            var requestedPath = ""
            val api =
                apiWith { request ->
                    requestedPath = request.url.encodedPath
                    jsonResponse(fixture("capabilities.json"))
                }
            val capabilities = api.capabilities()
            assertEquals("/mobile/v1/capabilities", requestedPath)
            assertEquals("1", capabilities.protocol)
            assertEquals("1.4.2", capabilities.serverVersion)
            assertTrue("library" in capabilities.features)
        }

    @Test
    fun capabilitiesDistinguishesNotNostosFromTooOld(): Unit =
        runBlocking {
            val notNostos404 = apiWith { jsonResponse("", HttpStatusCode.NotFound, headersOf()) }
            assertIs<NostosError.NotANostosServer>(assertFailsWith<NostosError> { notNostos404.capabilities() })
            val html =
                apiWith { jsonResponse("<html><body>Hello</body></html>", headers = headersOf(HttpHeaders.ContentType, "text/html")) }
            assertIs<NostosError.NotANostosServer>(assertFailsWith<NostosError> { html.capabilities() })
            val noProtocol = apiWith { jsonResponse("{}") }
            assertIs<NostosError.NotANostosServer>(assertFailsWith<NostosError> { noProtocol.capabilities() })

            val wrongProtocol = apiWith { jsonResponse("""{"protocol":"2","server_version":"9.0.0","features":[]}""") }
            val tooOldProtocol = assertFailsWith<NostosError.ServerTooOld> { wrongProtocol.capabilities() }
            assertEquals("2", tooOldProtocol.protocol)

            val missingFeatures = apiWith { jsonResponse("""{"protocol":"1","server_version":"0.1.0","features":["pairing"]}""") }
            val tooOld = assertFailsWith<NostosError.ServerTooOld> { missingFeatures.capabilities() }
            assertTrue("library" in tooOld.missingFeatures)
            assertTrue("annotations" in tooOld.missingFeatures)
        }

    @Test
    fun httpStatusesBecomeTypedErrors(): Unit =
        runBlocking {
            val unauthorised = apiWith { jsonResponse(fixture("error.json"), HttpStatusCode.Unauthorized) }
            assertIs<NostosError.Unauthorised>(assertFailsWith<NostosError> { unauthorised.libraryRevision() })

            val forbidden = apiWith { jsonResponse("""{"error":"forbidden"}""", HttpStatusCode.Forbidden) }
            assertIs<NostosError.Forbidden>(assertFailsWith<NostosError> { forbidden.libraryRevision() })

            val rateLimited =
                apiWith {
                    jsonResponse(
                        """{"error":"slow down"}""",
                        HttpStatusCode.TooManyRequests,
                        io.ktor.http.Headers.build {
                            append(HttpHeaders.ContentType, "application/json")
                            append(HttpHeaders.RetryAfter, "7")
                        },
                    )
                }
            val limited = assertFailsWith<NostosError.RateLimited> { rateLimited.libraryRevision() }
            assertEquals(7L, limited.retryAfterSeconds)

            val serverError = apiWith { jsonResponse("""{"error":"boom"}""", HttpStatusCode.InternalServerError) }
            assertIs<NostosError.ServerError>(assertFailsWith<NostosError> { serverError.libraryRevision() })
            val notFound = apiWith { jsonResponse("", HttpStatusCode.NotFound, headersOf()) }
            assertEquals(404, assertFailsWith<NostosError.ServerError> { notFound.libraryRevision() }.status)

            val malformed = apiWith { jsonResponse("""{"revision": 42""") }
            assertIs<NostosError.MalformedAnswer>(assertFailsWith<NostosError> { malformed.libraryRevision() })

            val noToken = apiWith(token = null) { jsonResponse("""{"revision":"r"}""") }
            assertIs<NostosError.Unauthorised>(assertFailsWith<NostosError> { noToken.libraryRevision() })
        }

    @Test
    fun transportFailuresBecomeOfflineTimeoutOrUntrustedCertificate(): Unit =
        runBlocking {
            val offline = apiWith { throw kotlinx.io.IOException("connection refused") }
            assertIs<NostosError.Offline>(assertFailsWith<NostosError> { offline.libraryRevision() })

            val timeout = apiWith { request -> throw HttpRequestTimeoutException(request.url.toString(), 10L, null) }
            assertIs<NostosError.Timeout>(assertFailsWith<NostosError> { timeout.libraryRevision() })

            val cert = apiWith { throw SSLHandshakeException("PKIX path building failed") }
            assertIs<NostosError.UntrustedCertificate>(assertFailsWith<NostosError> { cert.libraryRevision() })
        }

    @Test
    fun pairingRoundViaFakeServerAndUnknownPairIs404(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            val api =
                NostosApi(
                    baseUrl = "https://nostos.test",
                    engine = server.createEngine(),
                    tokenProvider = { null },
                    clock = clock,
                )
            val started = api.startPairing("Pixel 10", "a".repeat(64))
            assertEquals("pending", api.pollPairing(started.pairId).status)
            val token = server.approvePairing(started.pairId)
            val approved = api.pollPairing(started.pairId)
            assertEquals("approved", approved.status)
            assertEquals(token, approved.token)

            val badKey =
                assertFailsWith<NostosError.ServerError> {
                    api.startPairing("Pixel 10", "ed25519:abc")
                }
            assertEquals(400, badKey.status)
            val unknown = assertFailsWith<NostosError.ServerError> { api.pollPairing("missing") }
            assertEquals(404, unknown.status)
            assertTrue(pairDevice(server, api).second.isNotEmpty())
        }

    @Test
    fun fileStreamSupportsRangeIfRangeAndResumesAfterAMidBodyCut(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            val token = server.issueToken()
            val book =
                server.addBook(
                    FakeBook(
                        id = "019b6f3e-4444-7000-8000-000000000001",
                        title = "Stream Book",
                        author = "Author",
                    ),
                )
            val bytes = ByteArray(4000) { index -> (index % 251).toByte() }
            server.setBookFile(book.id, bytes)
            server.setCover(book.id, byteArrayOf(1, 2, 3, 4, 5))
            val api =
                NostosApi(
                    baseUrl = "https://nostos.test",
                    engine = server.createEngine(),
                    tokenProvider = { token },
                    clock = clock,
                )

            suspend fun collect(): Pair<BookFileResponse, ByteArray> {
                var headers: BookFileResponse? = null
                val output = ByteArrayOutputStream()
                api.streamBookFile(book.id) { response ->
                    headers = response
                    val buffer = ByteArray(512)
                    while (true) {
                        val read = response.body.readAvailable(buffer, 0, buffer.size)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                    }
                }
                return headers!! to output.toByteArray()
            }

            val (wholeHeaders, wholeBytes) = collect()
            assertEquals(200, wholeHeaders.status)
            assertContentEquals(bytes, wholeBytes)
            val etag = wholeHeaders.etag!!
            assertEquals(bytes.size.toLong(), wholeHeaders.totalLength)

            var rangeHeaders: BookFileResponse? = null
            val tail = ByteArrayOutputStream()
            api.streamBookFile(book.id, rangeStart = 100, ifRange = etag) { response ->
                rangeHeaders = response
                val buffer = ByteArray(128)
                while (true) {
                    val read = response.body.readAvailable(buffer, 0, buffer.size)
                    if (read < 0) break
                    tail.write(buffer, 0, read)
                }
            }
            assertEquals(206, rangeHeaders!!.status)
            assertContentEquals(bytes.copyOfRange(100, bytes.size), tail.toByteArray())

            // Cut in the middle of the body, then resume from what arrived with If-Range.
            val partial = ByteArrayOutputStream()
            var partialEtag: String? = null
            val cutIndex = server.requestCount
            server.cut = Cut(cutIndex, CutKind.MiddleOfBody)
            val failure =
                assertFailsWith<NostosError> {
                    api.streamBookFile(book.id) { response ->
                        partialEtag = response.etag
                        val buffer = ByteArray(256)
                        while (true) {
                            val read = response.body.readAvailable(buffer, 0, buffer.size)
                            if (read < 0) break
                            partial.write(buffer, 0, read)
                        }
                    }
                }
            assertIs<NostosError.Offline>(failure)
            assertTrue(partial.size() < bytes.size, "expected a partial body, got ${partial.size()}")
            assertTrue(partialEtag != null)

            var resumedStatus = 0
            api.streamBookFile(
                bookId = book.id,
                rangeStart = partial.size().toLong(),
                ifRange = partialEtag,
            ) { response ->
                resumedStatus = response.status
                val buffer = ByteArray(256)
                while (true) {
                    val read = response.body.readAvailable(buffer, 0, buffer.size)
                    if (read < 0) break
                    partial.write(buffer, 0, read)
                }
            }
            assertEquals(206, resumedStatus)
            assertContentEquals(bytes, partial.toByteArray())

            // A changed file makes If-Range return the whole new body (200), not the old tail.
            val changed = ByteArray(1500) { index -> (255 - index % 256).toByte() }
            server.setBookFile(book.id, changed)
            var staleStatus = 0
            val restart = ByteArrayOutputStream()
            api.streamBookFile(book.id, rangeStart = 100, ifRange = etag) { response ->
                staleStatus = response.status
                val buffer = ByteArray(128)
                while (true) {
                    val read = response.body.readAvailable(buffer, 0, buffer.size)
                    if (read < 0) break
                    restart.write(buffer, 0, read)
                }
            }
            assertEquals(200, staleStatus)
            assertContentEquals(changed, restart.toByteArray())

            assertContentEquals(byteArrayOf(1, 2, 3, 4, 5), api.fetchCover(book.id, width = 200))
        }
}
