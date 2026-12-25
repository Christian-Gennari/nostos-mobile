package page.nostos.shared.protocol

import kotlinx.coroutines.runBlocking
import page.nostos.shared.support.FakeNostosServer
import page.nostos.shared.support.MutableClock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

class IsbnLookupApiTest {
    private val clock = MutableClock()

    private fun apiFor(server: FakeNostosServer): NostosApi {
        val token = server.issueToken()
        return NostosApi(
            baseUrl = "https://nostos.test",
            engine = server.createEngine(),
            tokenProvider = { token },
            clock = clock,
        )
    }

    @Test
    fun lookupReturnsServerMetadataInSnakeCase(): Unit =
        runBlocking {
            val server = FakeNostosServer(clock)
            server.addIsbnMetadata(
                "9780143127741",
                IsbnLookupResponse(
                    title = "The Book",
                    subtitle = "A Subtitle",
                    author = "A Writer",
                    publisher = "Press",
                    publishedDate = "2015",
                    pageCount = 240,
                    placeOfPublication = "London",
                    volumeNumber = "2",
                    firstPublished = "2014",
                ),
            )
            val api = apiFor(server)
            try {
                val capabilities = api.capabilities()
                assertTrue("isbn_lookup" in capabilities.features)
                val found = api.lookupIsbn("9780143127741")
                assertEquals("The Book", found.title)
                assertEquals("A Subtitle", found.subtitle)
                assertEquals("A Writer", found.author)
                assertEquals("Press", found.publisher)
                assertEquals("2015", found.publishedDate)
                assertEquals(240, found.pageCount)
                assertEquals("London", found.placeOfPublication)
                assertEquals("2", found.volumeNumber)
                assertEquals("2014", found.firstPublished)
                val request = server.requestLog.last()
                assertEquals("GET", request.method)
                assertEquals("/mobile/v1/books/lookup/9780143127741", request.path)

                val byIsbn10 = api.lookupIsbn("0143127748")
                assertEquals("The Book", byIsbn10.title)
            } finally {
                api.close()
            }
        }

    @Test
    fun lookupUsesContractStatusesForInvalidMissingAndUnavailable(): Unit =
        runBlocking {
            val server = FakeNostosServer(clock)
            val api = apiFor(server)
            try {
                val invalid =
                    assertFailsWith<NostosError.ServerError> {
                        api.lookupIsbn("not-an-isbn")
                    }
                assertEquals(400, invalid.status)

                val missing =
                    assertFailsWith<NostosError.ServerError> {
                        api.lookupIsbn("9780143127741")
                    }
                assertEquals(404, missing.status)
                assertIs<NostosError.ServerError>(missing)

                server.isbnLookupUnavailable = true
                server.addIsbnMetadata("9780143127741", IsbnLookupResponse(title = "The Book"))
                val unavailable =
                    assertFailsWith<NostosError.ServerError> {
                        api.lookupIsbn("9780143127741")
                    }
                assertEquals(503, unavailable.status)
            } finally {
                api.close()
            }
        }
}
