package page.nostos.app.data

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import page.nostos.shared.protocol.NostosApi
import page.nostos.shared.protocol.NostosError
import page.nostos.shared.util.LocalClock

class IsbnLookupTest {
    private val clock =
        object : LocalClock {
            override fun nowMillis(): Long = 1_790_000_000_000L
        }

    private class Fallback : IsbnLookup {
        var calls = mutableListOf<String>()

        override suspend fun lookup(isbn: String): IsbnMetadata? {
            calls += isbn
            return IsbnMetadata(title = "Fallback title", author = "Fallback author")
        }
    }

    private inner class ServerStub(
        private val status: HttpStatusCode = HttpStatusCode.OK,
        private val body: String =
            """{"title":"Server title","author":"Server author","publisher":"Press","published_date":"2015","page_count":240}""",
    ) {
        val paths = mutableListOf<String>()
        val api: NostosApi =
            NostosApi(
                baseUrl = "https://nostos.test",
                engine =
                    MockEngine { request ->
                        paths += "${request.method.value} ${request.url.encodedPath}"
                        respond(
                            content = body,
                            status = status,
                            headers = headersOf(HttpHeaders.ContentType, "application/json"),
                        )
                    },
                tokenProvider = { "token" },
                clock = clock,
            )
    }

    @Test
    fun usesServerLookupWhenFeatureIsSupportedAndOnline(): Unit =
        runBlocking {
            val fallback = Fallback()
            val server = ServerStub()
            val lookup =
                ServerFirstIsbnLookup(
                    fallback = fallback,
                    isOnline = { true },
                    supportsServerLookup = { true },
                    apiProvider = { server.api },
                )
            val found = lookup.lookup("9780143127741")
            assertEquals("Server title", found?.title)
            assertEquals("Server author", found?.author)
            assertEquals("Press", found?.publisher)
            assertEquals("2015", found?.publishedDate)
            assertEquals(240, found?.pageCount)
            assertTrue(fallback.calls.isEmpty())
            assertEquals(listOf("GET /mobile/v1/books/lookup/9780143127741"), server.paths)
            server.api.close()
        }

    @Test
    fun keepsFallbackWithoutFeatureOrWhenOffline(): Unit =
        runBlocking {
            val fallback = Fallback()
            val server = ServerStub()
            val unsupported =
                ServerFirstIsbnLookup(
                    fallback = fallback,
                    isOnline = { true },
                    supportsServerLookup = { false },
                    apiProvider = { server.api },
                )
            assertEquals("Fallback title", unsupported.lookup("9780143127741")?.title)
            assertTrue(server.paths.isEmpty())

            val offline =
                ServerFirstIsbnLookup(
                    fallback = fallback,
                    isOnline = { false },
                    supportsServerLookup = { true },
                    apiProvider = { server.api },
                )
            assertEquals("Fallback title", offline.lookup("0143127748")?.title)
            assertTrue(server.paths.isEmpty())
            assertEquals(listOf("9780143127741", "0143127748"), fallback.calls)
            server.api.close()
        }

    @Test
    fun serverNotFoundReturnsNullWithoutFallback(): Unit =
        runBlocking {
            val fallback = Fallback()
            val server = ServerStub(HttpStatusCode.NotFound, """{"error":"No book metadata found for this ISBN."}""")
            val lookup =
                ServerFirstIsbnLookup(
                    fallback = fallback,
                    isOnline = { true },
                    supportsServerLookup = { true },
                    apiProvider = { server.api },
                )
            assertNull(lookup.lookup("9780143127741"))
            assertTrue(fallback.calls.isEmpty())
            assertEquals(1, server.paths.size)
            server.api.close()
        }

    @Test
    fun serverUnavailablePropagatesSoTheScreenCanSayUnavailable(): Unit =
        runBlocking {
            val fallback = Fallback()
            val server =
                ServerStub(
                    HttpStatusCode.ServiceUnavailable,
                    """{"error":"Book metadata services are temporarily unavailable."}""",
                )
            val lookup =
                ServerFirstIsbnLookup(
                    fallback = fallback,
                    isOnline = { true },
                    supportsServerLookup = { true },
                    apiProvider = { server.api },
                )
            val error =
                assertThrows(NostosError.ServerError::class.java) {
                    runBlocking { lookup.lookup("9780143127741") }
                }
            assertEquals(503, error.status)
            assertTrue(fallback.calls.isEmpty())
            server.api.close()
        }
}
