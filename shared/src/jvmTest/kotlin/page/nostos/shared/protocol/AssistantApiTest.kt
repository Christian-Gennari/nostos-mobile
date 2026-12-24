package page.nostos.shared.protocol

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.io.IOException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import page.nostos.shared.auth.AccountState
import page.nostos.shared.auth.InMemorySessionStore
import page.nostos.shared.auth.InMemoryTokenStore
import page.nostos.shared.auth.Session
import page.nostos.shared.repository.AssistantAvailability
import page.nostos.shared.repository.AssistantRepository
import page.nostos.shared.support.MutableClock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class AssistantApiTest {
    private fun api(
        token: String? = "device-token",
        handler: suspend io.ktor.client.engine.mock.MockRequestHandleScope.(
            io.ktor.client.request.HttpRequestData,
        ) -> io.ktor.client.request.HttpResponseData,
    ): NostosApi =
        NostosApi(
            baseUrl = "https://nostos.test",
            engine = MockEngine(handler),
            tokenProvider = { token },
            clock = MutableClock(),
        )

    @Test
    fun statusReadsAvailabilityWithBearerToken(): Unit =
        runBlocking {
            var path = ""
            var authorization = ""
            val client =
                api { request ->
                    path = request.url.encodedPath
                    authorization = request.headers[HttpHeaders.Authorization].orEmpty()
                    respond(
                        """{"available":true,"futureField":1}""",
                        HttpStatusCode.OK,
                        headersOf(HttpHeaders.ContentType, "application/json"),
                    )
                }
            val status = client.assistantStatus()
            assertTrue(status.available)
            assertEquals("/mobile/v1/assistant/status", path)
            assertEquals("Bearer device-token", authorization)

            val unavailable =
                api { _ ->
                    respond(
                        """{"available":false}""",
                        HttpStatusCode.OK,
                        headersOf(HttpHeaders.ContentType, "application/json"),
                    )
                }
            assertFalse(unavailable.assistantStatus().available)
        }

    @Test
    fun streamEmitsCasesInOrderAndSendsCamelCaseTurnRequest(): Unit =
        runBlocking {
            var requestPath = ""
            var authorization = ""
            var contentType = ""
            var sentBody = ""
            val ndjson =
                listOf(
                    """{"turnId":"turn-1","sequence":1,"kind":"started"}""",
                    """{"turnId":"turn-1","sequence":2,"kind":"activity","activity":{"code":"search_library","message":"Searching your library…"}}""",
                    """{"turnId":"turn-1","sequence":3,"kind":"completed","response":{"reply":"Found one passage.","suggestions":[],"evidence":[{"handle":{"kind":"book","bookId":"book-1"},"label":"Steppenwolf","excerpt":"A wolf of the steppes"}],"sources":null,"resolvedBook":{"bookId":"book-1","bookTitle":"Steppenwolf"}}}""",
                ).joinToString("\n") + "\n"
            val client =
                api { request ->
                    requestPath = request.url.encodedPath
                    authorization = request.headers[HttpHeaders.Authorization].orEmpty()
                    contentType =
                        request.body.contentType
                            ?.toString()
                            .orEmpty()
                    sentBody = request.body.toByteArray().decodeToString()
                    respond(
                        ndjson,
                        HttpStatusCode.OK,
                        headersOf(HttpHeaders.ContentType, "application/x-ndjson; charset=utf-8"),
                    )
                }
            val request =
                AssistantTurnRequestWire(
                    clientId = "conversation-1",
                    idempotencyKey = "turn-1",
                    message = "What is Steppenwolf about?",
                    context =
                        AssistantContextWire(
                            surface = "book-detail",
                            route = "/books/book-1",
                            bookId = "book-1",
                            bookTitle = "Steppenwolf",
                            bookFormat = "ebook",
                        ),
                    history = listOf(AssistantHistoryMessageWire(role = "user", text = "Hi")),
                    conversationId = "conversation-1",
                    turnId = "turn-1",
                )
            val events = client.streamAssistantTurn(request).toList()
            assertEquals("/mobile/v1/assistant/turn/stream", requestPath)
            assertEquals("Bearer device-token", authorization)
            assertTrue(contentType.contains("application/json"), "content type was $contentType")
            val sent = Json.parseToJsonElement(sentBody).jsonObject
            assertEquals("conversation-1", sent["clientId"]?.jsonPrimitive?.content)
            assertEquals("turn-1", sent["idempotencyKey"]?.jsonPrimitive?.content)
            assertEquals("turn-1", sent["turnId"]?.jsonPrimitive?.content)
            assertEquals("conversation-1", sent["conversationId"]?.jsonPrimitive?.content)
            assertEquals("What is Steppenwolf about?", sent["message"]?.jsonPrimitive?.content)
            assertEquals("Steppenwolf", sent["context"]!!.jsonObject["bookTitle"]?.jsonPrimitive?.content)
            assertEquals(
                "user",
                sent["history"]!!
                    .let { it as kotlinx.serialization.json.JsonArray }[0]
                    .jsonObject["role"]
                    ?.jsonPrimitive
                    ?.content,
            )
            assertFalse(sent.containsKey("client_id"))

            assertEquals(
                listOf(
                    AssistantTurnEventWire.KIND_STARTED,
                    AssistantTurnEventWire.KIND_ACTIVITY,
                    AssistantTurnEventWire.KIND_COMPLETED,
                ),
                events.map { it.kind },
            )
            assertEquals(listOf(1L, 2L, 3L), events.map { it.sequence })
            assertEquals("Searching your library…", events[1].activity?.message)
            assertEquals("Found one passage.", events[2].response?.reply)
            assertEquals(
                "Steppenwolf",
                events[2]
                    .response
                    ?.evidence
                    ?.first()
                    ?.label,
            )
            assertEquals("book-1", events[2].response?.resolvedBook?.bookId)
        }

    @Test
    fun streamErrorsMapToTypedErrorsAndMissingTokenIsUnauthorised(): Unit =
        runBlocking {
            val notFound =
                api { _ ->
                    respond("", HttpStatusCode.NotFound, headersOf(HttpHeaders.ContentType, "application/json"))
                }
            val error =
                assertFailsWith<NostosError.ServerError> {
                    notFound.streamAssistantTurn(AssistantTurnRequestWire(message = "Hi")).toList()
                }
            assertEquals(404, error.status)

            val malformed =
                api { _ ->
                    respond(
                        """{"turnId":"turn-1","sequence":1,"kind":"completed","response":{"reply":""}}""",
                        HttpStatusCode.OK,
                        headersOf(HttpHeaders.ContentType, "application/x-ndjson"),
                    )
                }
            // A valid completed event still parses; a broken line raises MalformedAnswer.
            assertEquals(1, malformed.streamAssistantTurn(AssistantTurnRequestWire(message = "Hi")).toList().size)
            val broken =
                api { _ ->
                    respond(
                        """{"turnId":"turn-1",""",
                        HttpStatusCode.OK,
                        headersOf(HttpHeaders.ContentType, "application/x-ndjson"),
                    )
                }
            assertIs<NostosError.MalformedAnswer>(
                assertFailsWith<NostosError> {
                    broken.streamAssistantTurn(AssistantTurnRequestWire(message = "Hi")).toList()
                },
            )

            val noToken = api(token = null) { _ -> respond("", HttpStatusCode.OK, headersOf()) }
            assertIs<NostosError.Unauthorised>(
                assertFailsWith<NostosError> {
                    noToken.streamAssistantTurn(AssistantTurnRequestWire(message = "Hi")).toList()
                },
            )
        }

    @Test
    fun cancelApplyDiscardAndUndoUseTheirRoutesAndCamelCaseBodies(): Unit =
        runBlocking {
            val requests = mutableListOf<Triple<String, String, JsonObject>>()
            val client =
                api { request ->
                    val body = request.body.toByteArray().decodeToString()
                    val parsed = if (body.isBlank()) JsonObject(emptyMap()) else Json.parseToJsonElement(body).jsonObject
                    requests += Triple(request.method.value, request.url.encodedPath, parsed)
                    val bodyText =
                        when {
                            request.url.encodedPath.endsWith("/cancel") -> {
                                """{"accepted":true,"state":"cancelling"}"""
                            }

                            request.url.encodedPath.endsWith("/apply") -> {
                                """{"success":true,"errorCode":null,"errorMessage":null,"changeset":{"changesetId":"changeset-1","status":"applied","steps":[],"diff":{},"diffHash":"hash-1","actionToken":"token-1","reviewReasons":[],"canUndo":true},"conflicts":[]}"""
                            }

                            request.url.encodedPath.endsWith("/undo") -> {
                                """{"success":true,"errorCode":null,"errorMessage":null,"changeset":{"changesetId":"changeset-1","status":"undone","steps":[],"diff":{},"diffHash":"hash-1","actionToken":"token-1","reviewReasons":[],"canUndo":false},"conflicts":["A rating changed"]}"""
                            }

                            else -> {
                                """{"success":true,"changeset":{"changesetId":"changeset-1","status":"discarded","steps":[],"diff":{},"diffHash":"hash-1","actionToken":"token-1","reviewReasons":[],"canUndo":false},"conflicts":[]}"""
                            }
                        }
                    respond(
                        bodyText,
                        HttpStatusCode.OK,
                        headersOf(HttpHeaders.ContentType, "application/json"),
                    )
                }

            val cancel = client.cancelAssistantTurn("conversation-1", "turn-1")
            assertTrue(cancel.accepted)
            assertEquals("cancelling", cancel.state)

            val apply =
                client.applyAssistantChangeset(
                    "changeset-1",
                    AssistantChangesetApplyRequestWire(
                        actionToken = "token-1",
                        excluded = listOf(2),
                        diffHash = "hash-1",
                    ),
                )
            assertTrue(apply.success)
            assertEquals("applied", apply.changeset?.status)
            assertTrue(apply.changeset?.canUndo == true)

            val discard = client.discardAssistantChangeset("changeset-1", "token-1")
            assertEquals("discarded", discard.changeset?.status)

            val undo = client.undoAssistantChangeset("changeset-1", "token-1")
            assertEquals("undone", undo.changeset?.status)
            assertEquals(listOf("A rating changed"), undo.conflicts)

            assertEquals(
                listOf(
                    "/mobile/v1/assistant/turn/cancel",
                    "/mobile/v1/assistant/changesets/changeset-1/apply",
                    "/mobile/v1/assistant/changesets/changeset-1/discard",
                    "/mobile/v1/assistant/changesets/changeset-1/undo",
                ),
                requests.map { it.second },
            )
            assertTrue(requests.all { it.first == "POST" })
            assertEquals("conversation-1", requests[0].third["conversationId"]?.jsonPrimitive?.content)
            assertEquals("turn-1", requests[0].third["turnId"]?.jsonPrimitive?.content)
            assertEquals("token-1", requests[1].third["actionToken"]?.jsonPrimitive?.content)
            assertEquals("hash-1", requests[1].third["diffHash"]?.jsonPrimitive?.content)
            assertEquals(
                listOf(2L),
                (requests[1].third["excluded"] as kotlinx.serialization.json.JsonArray).map { it.jsonPrimitive.content.toLong() },
            )
            assertEquals("token-1", requests[2].third["actionToken"]?.jsonPrimitive?.content)
            assertEquals("token-1", requests[3].third["actionToken"]?.jsonPrimitive?.content)
        }

    @Test
    fun repositoryReportsUnavailableFor404AndOfflineForTransportFailure(): Unit =
        runBlocking {
            fun repository(
                api: NostosApi,
                token: String? = "device-token",
            ): AssistantRepository =
                AssistantRepository(
                    apiProvider = { api },
                    sessionStore = InMemorySessionStore(Session("https://nostos.test", "Pixel", AccountState.SignedIn)),
                    tokenStore = InMemoryTokenStore(token),
                )

            val available =
                repository(
                    api { _ ->
                        respond(
                            """{"available":true}""",
                            HttpStatusCode.OK,
                            headersOf(HttpHeaders.ContentType, "application/json"),
                        )
                    },
                )
            assertEquals(AssistantAvailability.Available, available.checkAvailability())

            val disabled =
                repository(
                    api { _ ->
                        respond(
                            """{"available":false}""",
                            HttpStatusCode.OK,
                            headersOf(HttpHeaders.ContentType, "application/json"),
                        )
                    },
                )
            assertEquals(AssistantAvailability.Unavailable, disabled.checkAvailability())

            var calls = 0
            val missingRoute =
                repository(
                    api { _ ->
                        calls += 1
                        respond("", HttpStatusCode.NotFound, headersOf(HttpHeaders.ContentType, "application/json"))
                    },
                )
            assertEquals(AssistantAvailability.Unavailable, missingRoute.checkAvailability())
            assertEquals(1, calls)

            val offline =
                repository(
                    api { _ -> throw IOException("connection refused") },
                )
            assertEquals(AssistantAvailability.Offline, offline.checkAvailability())

            var tokenCalls = 0
            val noToken =
                repository(
                    api { _ ->
                        tokenCalls += 1
                        respond("""{"available":true}""", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
                    },
                    token = null,
                )
            assertEquals(AssistantAvailability.Unavailable, noToken.checkAvailability())
            assertEquals(0, tokenCalls)

            val streamError =
                assertFailsWith<NostosError.Unauthorised> {
                    noToken.streamTurn(AssistantTurnRequestWire(message = "Hi")).toList()
                }
            assertIs<NostosError.Unauthorised>(streamError)
        }
}
