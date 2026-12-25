package page.nostos.shared.protocol

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import page.nostos.shared.util.LocalClock
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LibraryWriteApiTest {
    private val clock =
        object : LocalClock {
            override fun nowMillis(): Long = 1_790_000_000_000L
        }

    private class Recorded(
        var method: String = "",
        var path: String = "",
        var headers: Map<String, String> = emptyMap(),
        var body: ByteArray = ByteArray(0),
    )

    private fun apiWith(
        recorded: MutableList<Recorded>,
        status: HttpStatusCode = HttpStatusCode.OK,
        responseBody: String = """{"id":"b1","title":"Book"}""",
    ): NostosApi =
        NostosApi(
            baseUrl = "https://nostos.test",
            engine =
                MockEngine { request: HttpRequestData ->
                    val headers =
                        request.headers
                            .entries()
                            .associate { it.key.lowercase() to it.value.first() }
                            .toMutableMap()
                    request.body.contentType?.let { type ->
                        if ("content-type" !in headers) {
                            headers["content-type"] = type.toString().substringBefore(';').trim()
                        }
                    }
                    recorded +=
                        Recorded(
                            method = request.method.value,
                            path = request.url.encodedPath,
                            headers = headers,
                            body = request.body.toByteArray(),
                        )
                    respond(
                        content = responseBody,
                        status = status,
                        headers = headersOf(HttpHeaders.ContentType, "application/json"),
                    )
                },
            tokenProvider = { "token" },
            clock = clock,
        )

    @Test
    fun bookEditOmitUnnamedAndSendsClearingValues(): Unit =
        runBlocking {
            val recorded = mutableListOf<Recorded>()
            val api = apiWith(recorded)
            val book =
                api.editBook(
                    "b1",
                    BookEditRequest(
                        rating = 0,
                        favourite = false,
                        personalReview = "",
                        collectionIds = emptyList(),
                    ),
                )
            assertEquals("b1", book.id)
            val request = recorded.single()
            assertEquals("PATCH", request.method)
            assertEquals("/mobile/v1/books/b1", request.path)
            val json = request.body.decodeToString()
            assertTrue(json.contains("\"rating\":0"), json)
            assertTrue(json.contains("\"favourite\":false"), json)
            assertTrue(json.contains("\"personal_review\":\"\""), json)
            assertTrue(json.contains("\"collection_ids\":[]"), json)
            assertFalse(json.contains("\"title\""), "unnamed null fields stay out of the body: $json")
            assertFalse(json.contains("null"), "null means no change and is never sent: $json")
            api.close()
        }

    @Test
    fun collectionUpdateAlwaysSendsParentIdEvenWhenNull(): Unit =
        runBlocking {
            val recorded = mutableListOf<Recorded>()
            val api = apiWith(recorded, HttpStatusCode.OK, """{"id":"c1","name":"Root","parent_id":null}""")
            val collection = api.updateCollection("c1", UpdateCollectionRequest(name = "Root", parentId = null))
            assertEquals("Root", collection.name)
            val request = recorded.single()
            assertEquals("PUT", request.method)
            assertEquals("/mobile/v1/collections/c1", request.path)
            val json = request.body.decodeToString()
            assertTrue(json.contains("\"name\":\"Root\""), json)
            assertTrue(json.contains("\"parent_id\":null"), json)
            api.close()
        }

    @Test
    fun coverUsesRawBytesAndOtherRoutesUseTheirMethods(): Unit =
        runBlocking {
            val recorded = mutableListOf<Recorded>()
            val api = apiWith(recorded)
            val bytes = byteArrayOf(1, 2, 3, 4)
            api.uploadCover("b1", bytes, "image/png")
            assertEquals("PUT", recorded.last().method)
            assertEquals("/mobile/v1/books/b1/cover", recorded.last().path)
            assertEquals("image/png", recorded.last().headers["content-type"])
            assertContentEquals(bytes, recorded.last().body)

            api.deleteCover("b1")
            assertEquals("DELETE", recorded.last().method)
            assertEquals("/mobile/v1/books/b1/cover", recorded.last().path)

            val recordedDelete = mutableListOf<Recorded>()
            val deleteApi = apiWith(recordedDelete, HttpStatusCode.NoContent, "")
            deleteApi.deleteBook("b1")
            assertEquals("DELETE", recordedDelete.single().method)
            assertEquals("/mobile/v1/books/b1", recordedDelete.single().path)
            deleteApi.close()

            api.createCollection(CreateCollectionRequest(id = "c1", name = "Shelf", parentId = null))
            assertEquals("POST", recorded.last().method)
            assertEquals("/mobile/v1/collections", recorded.last().path)
            val createJson = recorded.last().body.decodeToString()
            assertTrue(createJson.contains("\"id\":\"c1\""), createJson)
            assertTrue(createJson.contains("\"name\":\"Shelf\""), createJson)
            assertFalse(createJson.contains("parent_id"), "an unnamed parent is left out on create: $createJson")

            api.deleteCollection("c1")
            assertEquals("DELETE", recorded.last().method)
            assertEquals("/mobile/v1/collections/c1", recorded.last().path)

            api.linkWork("b1", "b2")
            assertEquals("POST", recorded.last().method)
            assertEquals("/mobile/v1/books/b1/work/link", recorded.last().path)
            assertTrue(
                recorded
                    .last()
                    .body
                    .decodeToString()
                    .contains("\"target_book_id\":\"b2\""),
            )

            api.unlinkWork("b1")
            assertEquals("POST", recorded.last().method)
            assertEquals("/mobile/v1/books/b1/work/unlink", recorded.last().path)

            val suggestionsApi =
                apiWith(
                    mutableListOf<Recorded>(),
                    HttpStatusCode.OK,
                    """{"books":[{"id":"b2","title":"Other"}]}""",
                )
            val suggestions = suggestionsApi.workSuggestions("b1")
            assertEquals(listOf("b2"), suggestions.map { it.id })
            suggestionsApi.close()
            api.close()
        }

    @Test
    fun serverErrorCarriesTheSafeErrorMessage(): Unit =
        runBlocking {
            val api =
                apiWith(
                    mutableListOf(),
                    HttpStatusCode.UnprocessableEntity,
                    """{"error":"Title is invalid"}""",
                )
            val failure =
                kotlin.test.assertFailsWith<NostosError.ServerError> {
                    api.editBook("b1", BookEditRequest(title = ""))
                }
            assertEquals(422, failure.status)
            assertEquals("Title is invalid", failure.detail)
            api.close()
        }
}
