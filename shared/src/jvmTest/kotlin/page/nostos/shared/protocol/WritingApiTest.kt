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
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WritingApiTest {
    private val clock =
        object : LocalClock {
            override fun nowMillis(): Long = 1_790_000_000_000L
        }

    private class Recorded(
        val method: String,
        val path: String,
        val body: String,
    )

    private fun apiWith(
        recorded: MutableList<Recorded>,
        answer: (String, String) -> Pair<HttpStatusCode, String>,
    ): NostosApi =
        NostosApi(
            baseUrl = "https://nostos.test",
            engine =
                MockEngine { request: HttpRequestData ->
                    val method = request.method.value
                    val path = request.url.encodedPath
                    recorded += Recorded(method, path, request.body.toByteArray().decodeToString())
                    val (status, content) = answer(method, path)
                    respond(
                        content = content,
                        status = status,
                        headers = headersOf(HttpHeaders.ContentType, "application/json"),
                    )
                },
            tokenProvider = { "token" },
            clock = clock,
        )

    @Test
    fun writingRoutesUseTheMobileSurfaceAndSnakeCaseFields(): Unit =
        runBlocking {
            val recorded = mutableListOf<Recorded>()
            val api =
                apiWith(recorded) { method, path ->
                    when {
                        method == "GET" && path == "/mobile/v1/writings" -> {
                            HttpStatusCode.OK to
                                """{"writings":[{"id":"w1","name":"Essays","type":"Folder","parent_id":null,"updated_at":"2026-12-25T10:00:00Z"},{"id":"w2","name":"Draft","type":"Document","parent_id":"w1","updated_at":"2026-12-25T11:00:00Z"}]}"""
                        }

                        method == "GET" && path == "/mobile/v1/writings/w2" -> {
                            HttpStatusCode.OK to
                                """{"id":"w2","name":"Draft","type":"Document","parent_id":"w1","content":"<p>Hello</p>","updated_at":"2026-12-25T11:00:00Z"}"""
                        }

                        method == "POST" && path == "/mobile/v1/writings" -> {
                            HttpStatusCode.Created to
                                """{"id":"019b6f3e-4444-7000-8000-000000000099","name":"New Draft","type":"Document","parent_id":null,"updated_at":"2026-12-25T12:00:00Z"}"""
                        }

                        method == "GET" && path == "/mobile/v1/writings/w2/notes" -> {
                            HttpStatusCode.OK to
                                """[{"id":"n1","book_id":"b1","book_title":"Phaedrus","content":"A note","selected_text":"words","cfi_range":"epubcfi(/6/2)","created_at":"2026-12-25T09:00:00Z","added_at":"2026-12-25T09:30:00Z","source_anchor_kind":"epub_cfi","source_anchor_value":"epubcfi(/6/2)","anchor_verified":true,"kind":"note","anchor_needs_repin":false}]"""
                        }

                        method == "POST" && path == "/mobile/v1/writings/w2/notes" -> {
                            HttpStatusCode.Created to
                                """{"id":"n1","book_id":"b1","content":"A note","created_at":"2026-12-25T09:00:00Z","added_at":"2026-12-25T09:30:00Z","source_anchor_kind":"epub_cfi","anchor_verified":true,"kind":"note","anchor_needs_repin":false}"""
                        }

                        method == "DELETE" && path == "/mobile/v1/writings/w2/notes/n1" -> {
                            HttpStatusCode.NoContent to ""
                        }

                        else -> {
                            HttpStatusCode.NotFound to """{"error":"writing not found"}"""
                        }
                    }
                }

            val list = api.writings().writings
            assertEquals(listOf("w1", "w2"), list.map { it.id })
            assertEquals("Folder", list.first().type)
            assertNull(list.first().parentId)
            assertEquals("w1", list.last().parentId)
            assertEquals("GET /mobile/v1/writings", unit(recorded.last()))

            val content = api.writing("w2")
            assertEquals("<p>Hello</p>", content.content)
            assertEquals("w1", content.parentId)
            assertEquals("GET /mobile/v1/writings/w2", unit(recorded.last()))

            val created =
                api.createWriting(
                    CreateWritingRequest(
                        id = "019b6f3e-4444-7000-8000-000000000099",
                        name = "New Draft",
                        type = "Document",
                    ),
                )
            assertEquals("New Draft", created.name)
            assertEquals("POST /mobile/v1/writings", unit(recorded.last()))
            val createBody = recorded.last().body
            assertTrue(createBody.contains("\"id\":\"019b6f3e-4444-7000-8000-000000000099\""), createBody)
            assertTrue(createBody.contains("\"name\":\"New Draft\""), createBody)
            assertTrue(createBody.contains("\"type\":\"Document\""), createBody)

            val notes = api.writingNotes("w2")
            val note = notes.single()
            assertEquals("n1", note.id)
            assertEquals("Phaedrus", note.bookTitle)
            assertEquals("words", note.selectedText)
            assertEquals("epubcfi(/6/2)", note.cfiRange)
            assertEquals("epub_cfi", note.sourceAnchorKind)
            assertTrue(note.anchorVerified)
            assertEquals("GET /mobile/v1/writings/w2/notes", unit(recorded.last()))

            val attached = api.attachWritingNote("w2", "n1")
            assertEquals("n1", attached.id)
            assertEquals("POST /mobile/v1/writings/w2/notes", unit(recorded.last()))
            assertTrue(recorded.last().body.contains("\"note_id\":\"n1\""), recorded.last().body)

            api.detachWritingNote("w2", "n1")
            assertEquals("DELETE /mobile/v1/writings/w2/notes/n1", unit(recorded.last()))

            val missing = assertFailsWith<NostosError.ServerError> { api.writing("gone") }
            assertEquals(404, missing.status)
            assertEquals("writing not found", missing.detail)
            api.close()
        }

    private fun unit(record: Recorded): String = "${record.method} ${record.path}"
}
