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
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TopicReadingListApiTest {
    private val clock =
        object : LocalClock {
            override fun nowMillis(): Long = 1_790_000_000_000L
        }

    private class Recorded(
        var method: String = "",
        var path: String = "",
        var body: ByteArray = ByteArray(0),
    )

    private fun apiWith(
        recorded: MutableList<Recorded>,
        answer: (String, String) -> Pair<HttpStatusCode, String> = { method, _ ->
            when (method) {
                "DELETE" -> {
                    HttpStatusCode.NoContent to ""
                }

                "POST" -> {
                    HttpStatusCode.Created to
                        """{"kind_id":"k1","name":"Quote","normalized_name":"QUOTE","color_key":"kind-7","sort_order":7}"""
                }

                else -> {
                    HttpStatusCode.OK to
                        """{"topic":{"topic_id":"t1","name":"Topic","normalized_name":"TOPIC","updated_at":"2026-12-25T10:00:00Z"},"merged_into":null}"""
                }
            }
        },
    ): NostosApi =
        NostosApi(
            baseUrl = "https://nostos.test",
            engine =
                MockEngine { request: HttpRequestData ->
                    val method = request.method.value
                    val path = request.url.encodedPath
                    recorded +=
                        Recorded(
                            method = method,
                            path = path,
                            body = request.body.toByteArray(),
                        )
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
    fun topicWriteRoutesUseTheirMethodsPathsAndBodies(): Unit =
        runBlocking {
            val recorded = mutableListOf<Recorded>()
            val api =
                apiWith(recorded) { method, path ->
                    when {
                        path == "/mobile/v1/topics/kind" -> {
                            HttpStatusCode.OK to
                                """{"topics":[{"topic_id":"t1","name":"Topic","normalized_name":"TOPIC","kind_id":"k2","kind_source":"reader","updated_at":"2026-12-25T10:00:00Z"}]}"""
                        }

                        path == "/mobile/v1/topics/t1/description" -> {
                            HttpStatusCode.OK to
                                """{"topic":{"topic_id":"t1","name":"Topic","normalized_name":"TOPIC","description":"Words","updated_at":"2026-12-25T10:00:00Z"},"merged_into":null}"""
                        }

                        path == "/mobile/v1/topics/t1/merge" -> {
                            HttpStatusCode.OK to
                                """{"topic":{"topic_id":"t2","name":"Target","normalized_name":"TARGET","updated_at":"2026-12-25T10:00:00Z"},"merged_into":"t2"}"""
                        }

                        method == "DELETE" -> {
                            HttpStatusCode.NoContent to ""
                        }

                        else -> {
                            HttpStatusCode.OK to
                                """{"topic":{"topic_id":"t1","name":"Renamed","normalized_name":"RENAMED","updated_at":"2026-12-25T10:00:00Z"},"merged_into":null}"""
                        }
                    }
                }
            val renamed = api.renameTopic("t1", "Renamed")
            assertEquals("Renamed", renamed.topic.name)
            assertNull(renamed.mergedInto)
            assertEquals("PUT /mobile/v1/topics/t1", "${recorded.last().method} ${recorded.last().path}")
            assertTrue(
                recorded
                    .last()
                    .body
                    .decodeToString()
                    .contains("\"name\":\"Renamed\""),
            )

            val merged = api.mergeTopic("t1", "t2")
            assertEquals("t2", merged.mergedInto)
            assertEquals("t2", merged.topic.topicId)
            assertEquals("POST /mobile/v1/topics/t1/merge", "${recorded.last().method} ${recorded.last().path}")
            assertTrue(
                recorded
                    .last()
                    .body
                    .decodeToString()
                    .contains("\"target_id\":\"t2\""),
            )

            val described = api.setTopicDescription("t1", "Words")
            assertEquals("Words", described.topic.description)
            assertEquals("PUT /mobile/v1/topics/t1/description", "${recorded.last().method} ${recorded.last().path}")
            assertTrue(
                recorded
                    .last()
                    .body
                    .decodeToString()
                    .contains("\"description\":\"Words\""),
            )

            val kindSet = api.setTopicsKind(listOf("t1", "t2"), null)
            assertEquals("k2", kindSet.topics.single().kindId)
            assertEquals("PUT /mobile/v1/topics/kind", "${recorded.last().method} ${recorded.last().path}")
            val kindBody = recorded.last().body.decodeToString()
            assertTrue(kindBody.contains("\"topic_ids\":[\"t1\",\"t2\"]"), kindBody)
            assertTrue(kindBody.contains("\"kind_id\":null"), kindBody)

            api.deleteTopic("t1")
            assertEquals("DELETE /mobile/v1/topics/t1", "${recorded.last().method} ${recorded.last().path}")
            api.close()
        }

    @Test
    fun topicKindRoutesUseTheirMethodsPathsAndBodies(): Unit =
        runBlocking {
            val recorded = mutableListOf<Recorded>()
            val allKinds =
                "{\"topic_kinds\":[{\"kind_id\":\"k1\",\"name\":\"Quote\",\"normalized_name\":\"QUOTE\"," +
                    "\"color_key\":\"kind-7\",\"sort_order\":7}]}"
            val api =
                apiWith(recorded) { method, path ->
                    when {
                        method == "POST" -> {
                            HttpStatusCode.Created to
                                """{"kind_id":"k1","name":"Quote","normalized_name":"QUOTE","color_key":"kind-7","sort_order":7}"""
                        }

                        path == "/mobile/v1/topic-kinds/order" -> {
                            HttpStatusCode.OK to allKinds
                        }

                        method == "PUT" -> {
                            HttpStatusCode.OK to allKinds
                        }

                        else -> {
                            HttpStatusCode.NoContent to ""
                        }
                    }
                }
            val created = api.createTopicKind("Quote", "kind-7")
            assertEquals("k1", created.kindId)
            assertEquals("POST /mobile/v1/topic-kinds", "${recorded.last().method} ${recorded.last().path}")
            val createBody = recorded.last().body.decodeToString()
            assertTrue(createBody.contains("\"name\":\"Quote\"") && createBody.contains("\"color_key\":\"kind-7\""), createBody)

            val updated = api.updateTopicKind("k1", UpdateTopicKindRequest(name = "Quote", colorKey = "kind-1", swapColor = true))
            assertEquals(listOf("k1"), updated.map { it.kindId })
            assertEquals("PUT /mobile/v1/topic-kinds/k1", "${recorded.last().method} ${recorded.last().path}")
            val updateBody = recorded.last().body.decodeToString()
            assertTrue(updateBody.contains("\"color_key\":\"kind-1\"") && updateBody.contains("\"swap_color\":true"), updateBody)

            val ordered = api.reorderTopicKinds(listOf("k1", "k2"))
            assertEquals("k1", ordered.single().kindId)
            assertEquals("PUT /mobile/v1/topic-kinds/order", "${recorded.last().method} ${recorded.last().path}")
            assertTrue(
                recorded
                    .last()
                    .body
                    .decodeToString()
                    .contains("\"ids\":[\"k1\",\"k2\"]"),
            )

            api.deleteTopicKind("k1")
            assertEquals("DELETE /mobile/v1/topic-kinds/k1", "${recorded.last().method} ${recorded.last().path}")
            api.close()
        }

    @Test
    fun readingListLinkAndAcquiredRoutesUseTheirMethodsPathsAndBodies(): Unit =
        runBlocking {
            val recorded = mutableListOf<Recorded>()
            val api =
                apiWith(recorded) { method, path ->
                    if (path.endsWith("/acquired")) {
                        HttpStatusCode.NoContent to ""
                    } else {
                        HttpStatusCode.OK to
                            """{"id":"r1","title":"Wish","suggested_books":[{"id":"b1","title":"Book","author":"Ann","cover_url":"/c","cover_version":"v1"}]}"""
                    }
                }
            val linked = api.linkReadingListEntry("r1", null)
            assertEquals("r1", linked.id)
            assertEquals("b1", linked.suggestedBooks.single().id)
            assertEquals("PUT /mobile/v1/reading-list/r1/link", "${recorded.last().method} ${recorded.last().path}")
            assertEquals("""{"book_id":null}""", recorded.last().body.decodeToString())

            api.linkReadingListEntry("r1", "b1")
            assertEquals("""{"book_id":"b1"}""", recorded.last().body.decodeToString())

            api.markReadingListAcquired("r1", "b1")
            assertEquals("POST /mobile/v1/reading-list/r1/acquired", "${recorded.last().method} ${recorded.last().path}")
            assertEquals("""{"book_id":"b1"}""", recorded.last().body.decodeToString())
            api.close()
        }
}
