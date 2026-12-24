package page.nostos.shared.protocol

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AssistantWireTest {
    private fun json(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject

    @Test
    fun requestSerializesWithExactCamelCaseServerFields() {
        val request =
            AssistantTurnRequestWire(
                clientId = "conversation-1",
                idempotencyKey = "turn-1",
                message = "What did I highlight?",
                context =
                    AssistantContextWire(
                        surface = "reader",
                        route = "/reader/book-1",
                        bookId = "book-1",
                        bookTitle = "Steppenwolf",
                        bookFormat = "ebook",
                        readerType = "epub",
                        epubCfi = "epubcfi(/6/2!/4/2/1:0)",
                        selectedText = "A wolf of the steppes",
                        topic = "Solitude",
                        collectionId = "collection-1",
                    ),
                history =
                    listOf(
                        AssistantHistoryMessageWire(role = "user", text = "Hello"),
                        AssistantHistoryMessageWire(role = "assistant", text = "Hi"),
                    ),
                conversationId = "conversation-1",
                turnId = "turn-1",
                continuationId = "continuation-1",
                continuationSkipped = true,
            )
        val encoded = json(AssistantJson.encodeToString(AssistantTurnRequestWire.serializer(), request))
        assertEquals("conversation-1", encoded["clientId"]?.jsonPrimitive?.content)
        assertEquals("turn-1", encoded["idempotencyKey"]?.jsonPrimitive?.content)
        assertEquals("What did I highlight?", encoded["message"]?.jsonPrimitive?.content)
        assertEquals("conversation-1", encoded["conversationId"]?.jsonPrimitive?.content)
        assertEquals("turn-1", encoded["turnId"]?.jsonPrimitive?.content)
        assertEquals("continuation-1", encoded["continuationId"]?.jsonPrimitive?.content)
        assertTrue(encoded["continuationSkipped"]?.jsonPrimitive?.boolean == true)
        val context = encoded["context"]!!.jsonObject
        assertEquals("reader", context["surface"]?.jsonPrimitive?.content)
        assertEquals("Steppenwolf", context["bookTitle"]?.jsonPrimitive?.content)
        assertEquals("epub", context["readerType"]?.jsonPrimitive?.content)
        assertEquals("epubcfi(/6/2!/4/2/1:0)", context["epubCfi"]?.jsonPrimitive?.content)
        assertEquals("A wolf of the steppes", context["selectedText"]?.jsonPrimitive?.content)
        assertEquals("Solitude", context["topic"]?.jsonPrimitive?.content)
        val history = encoded["history"]!!.jsonArray
        assertEquals(2, history.size)
        assertEquals("user", history[0].jsonObject["role"]?.jsonPrimitive?.content)
        assertEquals("Hello", history[0].jsonObject["text"]?.jsonPrimitive?.content)
        assertFalse(encoded.containsKey("client_id"))
        assertFalse(context.containsKey("book_id"))
    }

    @Test
    fun omittedNullableFieldsStayAbsentAndFalseDefaultsAreEncodedSafely() {
        val request =
            AssistantTurnRequestWire(
                clientId = "conversation-2",
                idempotencyKey = "turn-2",
                message = "Hello",
                context = AssistantContextWire(surface = "home", route = "/home"),
            )
        val encoded = json(AssistantJson.encodeToString(AssistantTurnRequestWire.serializer(), request))
        assertFalse(encoded.containsKey("continuationId"))
        assertFalse(encoded.containsKey("processingMode"))
        assertFalse(encoded.containsKey("history"))
        assertFalse(encoded.containsKey("conversationId"))
        assertTrue(encoded.containsKey("continuationSkipped"))
        val context = encoded["context"]!!.jsonObject
        assertFalse(context.containsKey("bookId"))
        assertFalse(context.containsKey("selectedText"))
    }

    @Test
    fun eventDecodesAllFiveKindsWithUnknownFieldsIgnored() {
        val started =
            AssistantJson.decodeFromString(
                AssistantTurnEventWire.serializer(),
                """{"turnId":"turn-1","sequence":1,"kind":"started","futureField":{"x":1}}""",
            )
        assertEquals("turn-1", started.turnId)
        assertEquals(1L, started.sequence)
        assertEquals(AssistantTurnEventWire.KIND_STARTED, started.kind)
        assertNull(started.activity)
        assertNull(started.response)

        val activity =
            AssistantJson.decodeFromString(
                AssistantTurnEventWire.serializer(),
                """{"turnId":"turn-1","sequence":2,"kind":"activity","activity":{"code":"search_library","message":"Searching your library…"},"futureField":true}""",
            )
        assertEquals(AssistantTurnEventWire.KIND_ACTIVITY, activity.kind)
        assertEquals("search_library", activity.activity?.code)
        assertEquals("Searching your library…", activity.activity?.message)

        val completedJson =
            """
            {
              "turnId": "turn-1",
              "sequence": 3,
              "kind": "completed",
              "unknownTopLevel": 42,
              "response": {
                "reply": "You highlighted three passages.",
                "acknowledgement": "Found them.",
                "anchorPrompt": {"kind":"book","question":"Which book is this note for?","continuationId":"cont-9"},
                "suggestions": [{"kind":"topic","label":"Solitude","reason":"Repeated in this note","value":"topic-1","noteId":"note-1"}],
                "changeset": {
                  "changesetId": "changeset-1",
                  "status": "review",
                  "steps": [{"index":0,"summary":"Create collection ‘Essays’","included":true,"dependsOn":[],"topicKind":{"kindKey":"kind-1","kindName":"Idea","createsKind":false,"isNewKind":false},"skippedReason":null}],
                  "diff": {"counts":{"collections":1,"books":0,"edits":0,"topicKinds":0},"memberships":[]},
                  "diffHash": "hash-1",
                  "actionToken": "token-1",
                  "reviewReasons": ["It creates a new collection."],
                  "canUndo": false
                },
                "capturedNoteId": "note-9",
                "executedCapabilities": ["reading_list_add"],
                "sources": [{"bookId":"book-1","bookTitle":"Steppenwolf","bookAuthor":"Hermann Hesse","format":"epub","sourceSha256":"sha","excerpt":"A wolf of the steppes","locators":[{"type":"epub","epubSpineIndex":1,"epubCfi":"epubcfi(/6/2!/4/2/1:0)"}]}],
                "error": null,
                "evidence": [{"handle":{"kind":"note","noteId":"note-1","topicId":null,"bookId":"book-1"},"label":"Steppenwolf · Note","excerpt":"A wolf of the steppes","bookTitle":"Steppenwolf","bookAuthor":"Hermann Hesse","format":"epub"}],
                "resolvedBook": {"bookId":"book-1","bookTitle":"Steppenwolf"},
                "futureResponseField": "ignored"
              }
            }
            """.trimIndent()
        val completed =
            AssistantJson.decodeFromString(AssistantTurnEventWire.serializer(), completedJson)
        assertEquals(AssistantTurnEventWire.KIND_COMPLETED, completed.kind)
        val response = completed.response
        assertNotNull(response)
        assertEquals("You highlighted three passages.", response.reply)
        assertEquals("Found them.", response.acknowledgement)
        assertEquals("book", response.anchorPrompt?.kind)
        assertEquals("cont-9", response.anchorPrompt?.continuationId)
        assertEquals(1, response.suggestions.size)
        assertEquals("Solitude", response.suggestions.first().label)
        assertEquals("topic-1", response.suggestions.first().value)
        val changeset = response.changeset
        assertNotNull(changeset)
        assertEquals("changeset-1", changeset.changesetId)
        assertEquals("review", changeset.status)
        assertEquals("Create collection ‘Essays’", changeset.steps.first().summary)
        assertEquals(
            "Idea",
            changeset.steps
                .first()
                .topicKind
                ?.kindName,
        )
        assertTrue(changeset.diff != null)
        assertEquals("hash-1", changeset.diffHash)
        assertEquals("token-1", changeset.actionToken)
        assertEquals(listOf("It creates a new collection."), changeset.reviewReasons)
        assertFalse(changeset.canUndo)
        assertEquals("note-9", response.capturedNoteId)
        assertEquals(listOf("reading_list_add"), response.executedCapabilities)
        assertEquals("Steppenwolf", response.sources?.first()?.bookTitle)
        assertEquals(
            "epubcfi(/6/2!/4/2/1:0)",
            response.sources
                ?.first()
                ?.locators
                ?.first()
                ?.epubCfi,
        )
        assertEquals(
            "note-1",
            response.evidence
                ?.first()
                ?.handle
                ?.noteId,
        )
        assertEquals("A wolf of the steppes", response.evidence?.first()?.excerpt)
        assertEquals("book-1", response.resolvedBook?.bookId)
        assertNull(response.error)

        val failed =
            AssistantJson.decodeFromString(
                AssistantTurnEventWire.serializer(),
                """{"turnId":"turn-1","sequence":4,"kind":"failed","failure":{"code":"upstream_timeout","message":"The model did not answer.","retryable":true},"response":{"reply":"","suggestions":[],"changeset":null,"executedCapabilities":["reading_list_add"]}}""",
            )
        assertEquals(AssistantTurnEventWire.KIND_FAILED, failed.kind)
        assertEquals("upstream_timeout", failed.failure?.code)
        assertTrue(failed.failure?.retryable == true)
        assertEquals(listOf("reading_list_add"), failed.response?.executedCapabilities)
        assertTrue(failed.response?.suggestions?.isEmpty() == true)

        val cancelled =
            AssistantJson.decodeFromString(
                AssistantTurnEventWire.serializer(),
                """{"turnId":"turn-1","sequence":5,"kind":"cancelled"}""",
            )
        assertEquals(AssistantTurnEventWire.KIND_CANCELLED, cancelled.kind)
        assertNull(cancelled.response)
        assertEquals(0L, cancelled.sequence - 5L)
        assertEquals(5L, cancelled.sequence)
    }

    @Test
    fun changesetActionResponseAndRequestsUseCamelCaseAndSafeDefaults() {
        val response =
            AssistantJson.decodeFromString(
                AssistantChangesetActionResponseWire.serializer(),
                """
                {
                  "success": false,
                  "errorCode": "conflict",
                  "errorMessage": "The library changed after this review.",
                  "changeset": {"changesetId":"changeset-1","status":"review","steps":[],"diff":{},"diffHash":"h","actionToken":"t","reviewReasons":[],"canUndo":false},
                  "conflicts": ["Steppenwolf rating changed"]
                }
                """.trimIndent(),
            )
        assertFalse(response.success)
        assertEquals("conflict", response.errorCode)
        assertEquals("The library changed after this review.", response.errorMessage)
        assertEquals("review", response.changeset?.status)
        assertEquals(listOf("Steppenwolf rating changed"), response.conflicts)

        val apply =
            json(
                AssistantJson.encodeToString(
                    AssistantChangesetApplyRequestWire.serializer(),
                    AssistantChangesetApplyRequestWire(
                        actionToken = "token-1",
                        excluded = listOf(1, 3),
                        diffHash = "hash-1",
                    ),
                ),
            )
        assertEquals("token-1", apply["actionToken"]?.jsonPrimitive?.content)
        assertEquals(listOf(1L, 3L), apply["excluded"]!!.jsonArray.map { it.jsonPrimitive.long })
        assertEquals("hash-1", apply["diffHash"]?.jsonPrimitive?.content)

        val token =
            json(
                AssistantJson.encodeToString(
                    AssistantChangesetTokenRequestWire.serializer(),
                    AssistantChangesetTokenRequestWire(actionToken = "token-1"),
                ),
            )
        assertEquals(setOf("actionToken"), token.keys)

        val minimal =
            AssistantJson.decodeFromString(
                AssistantChangesetActionResponseWire.serializer(),
                """{"success":true}""",
            )
        assertTrue(minimal.success)
        assertTrue(minimal.conflicts.isEmpty())
        assertNull(minimal.changeset)
    }
}
