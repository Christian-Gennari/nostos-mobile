package page.nostos.app.ui.assistant

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import page.nostos.app.testing.MainDispatcherRule
import page.nostos.shared.protocol.AssistantAnchorPromptWire
import page.nostos.shared.protocol.AssistantChangeStepWire
import page.nostos.shared.protocol.AssistantChangesetActionResponseWire
import page.nostos.shared.protocol.AssistantChangesetApplyRequestWire
import page.nostos.shared.protocol.AssistantChangesetWire
import page.nostos.shared.protocol.AssistantEvidenceHandleWire
import page.nostos.shared.protocol.AssistantEvidenceReferenceWire
import page.nostos.shared.protocol.AssistantHistoryMessageWire
import page.nostos.shared.protocol.AssistantTurnActivityWire
import page.nostos.shared.protocol.AssistantTurnCancelWire
import page.nostos.shared.protocol.AssistantTurnEventWire
import page.nostos.shared.protocol.AssistantTurnFailureWire
import page.nostos.shared.protocol.AssistantTurnRequestWire
import page.nostos.shared.protocol.AssistantTurnResponseWire
import page.nostos.shared.protocol.NostosError
import page.nostos.shared.repository.AssistantAvailability

@OptIn(ExperimentalCoroutinesApi::class)
class AskNostosViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private class FakeAssistant {
        var availability = AssistantAvailability.Available
        var availabilityCalls = 0
        var streamCalls = 0
        val requests = mutableListOf<AssistantTurnRequestWire>()
        var streamImpl: (AssistantTurnRequestWire) -> Flow<AssistantTurnEventWire> = { flowOf() }
        val cancelled = mutableListOf<Pair<String, String>>()
        val applied = mutableListOf<Pair<String, AssistantChangesetApplyRequestWire>>()
        val discarded = mutableListOf<Pair<String, String>>()
        val undone = mutableListOf<Pair<String, String>>()
        var applyResult: AssistantChangesetActionResponseWire =
            AssistantChangesetActionResponseWire(success = true)
        var discardResult: AssistantChangesetActionResponseWire =
            AssistantChangesetActionResponseWire(success = true)
        var undoResult: AssistantChangesetActionResponseWire =
            AssistantChangesetActionResponseWire(success = true)
        var syncs = 0
        private var nextId = 0

        fun viewModel(context: AskNostosContext = AskNostosContext()): AskNostosViewModel =
            AskNostosViewModel(
                availabilityCheck = {
                    availabilityCalls += 1
                    availability
                },
                streamTurnSource = { request ->
                    streamCalls += 1
                    requests += request
                    streamImpl(request)
                },
                cancelTurnAction = { conversationId, turnId ->
                    cancelled += conversationId to turnId
                    AssistantTurnCancelWire(accepted = true, state = "not_active")
                },
                applyChangesetAction = { changesetId, request ->
                    applied += changesetId to request
                    applyResult
                },
                discardChangesetAction = { changesetId, actionToken ->
                    discarded += changesetId to actionToken
                    discardResult
                },
                undoChangesetAction = { changesetId, actionToken ->
                    undone += changesetId to actionToken
                    undoResult
                },
                syncNeeded = { syncs += 1 },
                newId = { "id-${++nextId}" },
                initialContext = context,
            )
    }

    private fun completed(
        turnId: String,
        response: AssistantTurnResponseWire,
    ): AssistantTurnEventWire =
        AssistantTurnEventWire(
            turnId = turnId,
            sequence = 3,
            kind = AssistantTurnEventWire.KIND_COMPLETED,
            response = response,
        )

    private fun completedFlow(response: AssistantTurnResponseWire): (AssistantTurnRequestWire) -> Flow<AssistantTurnEventWire> =
        { request ->
            flowOf(completed(request.turnId.orEmpty(), response))
        }

    private fun reviewChangeset(
        id: String = "changeset-1",
        status: String = "review",
        canUndo: Boolean = false,
    ): AssistantChangesetWire =
        AssistantChangesetWire(
            changesetId = id,
            status = status,
            steps =
                listOf(
                    AssistantChangeStepWire(index = 0, summary = "Create collection ‘Essays’", included = true),
                    AssistantChangeStepWire(index = 1, summary = "Move a book", included = false, skippedReason = "Already moved"),
                    AssistantChangeStepWire(index = 2, summary = "Add a book", included = false),
                ),
            diffHash = "hash-1",
            actionToken = "token-1",
            reviewReasons = listOf("It creates a new collection."),
            canUndo = canUndo,
        )

    private fun evidence(): AssistantEvidenceReferenceWire =
        AssistantEvidenceReferenceWire(
            handle =
                AssistantEvidenceHandleWire(
                    kind = "note",
                    noteId = "note-1",
                    bookId = "book-1",
                ),
            label = "Steppenwolf · Note",
            excerpt = "A wolf of the steppes",
        )

    @Test
    fun checksAvailabilityAndStreamsActivityEvidenceAndChangeset(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeAssistant()
            val events = MutableSharedFlow<AssistantTurnEventWire>(extraBufferCapacity = 8)
            fake.streamImpl = { events }
            val context =
                AskNostosContext(
                    surface = "book-detail",
                    route = "/books/book-1",
                    bookId = "book-1",
                    bookTitle = "Steppenwolf",
                    bookFormat = "ebook",
                )
            val viewModel = fake.viewModel(context)
            runCurrent()
            assertEquals(1, fake.availabilityCalls)
            assertEquals(AskNostosAvailability.Available, viewModel.state.value.availability)

            assertTrue(viewModel.sendMessage("What did I note?"))
            runCurrent()
            val sent = fake.requests.single()
            assertEquals("What did I note?", sent.message)
            assertEquals(sent.conversationId, sent.clientId)
            assertEquals(sent.turnId, sent.idempotencyKey)
            assertEquals("book-detail", sent.context.surface)
            assertEquals("Steppenwolf", sent.context.bookTitle)
            assertEquals("book-1", sent.context.bookId)
            assertNull(sent.history)
            assertEquals(
                1,
                viewModel.state.value.items
                    .count { it is AskNostosItem.User },
            )
            assertEquals(
                1,
                viewModel.state.value.items
                    .count { it is AskNostosItem.Assistant },
            )
            assertTrue(viewModel.state.value.isStreaming)
            assertEquals(sent.turnId, viewModel.state.value.activeTurnId)

            val turnId = sent.turnId.orEmpty()
            events.tryEmit(
                AssistantTurnEventWire(
                    turnId = turnId,
                    sequence = 1,
                    kind = AssistantTurnEventWire.KIND_STARTED,
                ),
            )
            events.tryEmit(
                AssistantTurnEventWire(
                    turnId = turnId,
                    sequence = 2,
                    kind = AssistantTurnEventWire.KIND_ACTIVITY,
                    activity = AssistantTurnActivityWire(code = "search_library", message = "Searching your library…"),
                ),
            )
            runCurrent()
            assertEquals("Searching your library…", viewModel.state.value.activityMessage)
            val streamingAssistant =
                viewModel.state.value.items
                    .last() as AskNostosItem.Assistant
            assertEquals("Searching your library…", streamingAssistant.activityMessage)
            assertTrue(streamingAssistant.isStreaming)

            val response =
                AssistantTurnResponseWire(
                    reply = "You noted three passages.",
                    acknowledgement = "Found them.",
                    suggestions = emptyList(),
                    changeset = reviewChangeset(),
                    executedCapabilities = listOf("notes_link_existing_topic"),
                    evidence = listOf(evidence()),
                    resolvedBook =
                        page.nostos.shared.protocol
                            .AssistantResolvedBookWire("book-1", "Steppenwolf"),
                )
            events.tryEmit(completed(turnId, response))
            runCurrent()
            val state = viewModel.state.value
            assertFalse(state.isStreaming)
            assertNull(state.activityMessage)
            assertNull(state.activeTurnId)
            assertNull(state.error)
            assertEquals(1, fake.syncs)
            val assistant = state.items.last() as AskNostosItem.Assistant
            assertEquals("You noted three passages.", assistant.reply)
            assertEquals("Found them.", assistant.acknowledgement)
            assertEquals(listOf(evidence()), assistant.evidence)
            assertNotNull(assistant.changeset)
            assertEquals("review", assistant.changeset?.status)
            assertFalse(assistant.isStreaming)

            // The next turn carries the completed exchange as history.
            fake.streamImpl = completedFlow(AssistantTurnResponseWire(reply = "Second reply"))
            assertTrue(viewModel.sendMessage("And then?"))
            runCurrent()
            val second = fake.requests[1]
            assertEquals(
                listOf(
                    AssistantHistoryMessageWire(role = "user", text = "What did I note?"),
                    AssistantHistoryMessageWire(role = "assistant", text = "You noted three passages."),
                ),
                second.history,
            )
            assertEquals("book-1", second.context.bookId)
        }

    @Test
    fun historyKeepsOnlyTheLastTwelveExchanges(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeAssistant()
            var reply = 0
            fake.streamImpl = { request ->
                reply += 1
                flowOf(completed(request.turnId.orEmpty(), AssistantTurnResponseWire(reply = "reply-$reply")))
            }
            val viewModel = fake.viewModel()
            runCurrent()
            for (index in 1..14) {
                assertTrue(viewModel.sendMessage("message-$index"))
                runCurrent()
                assertFalse(viewModel.state.value.isStreaming)
            }
            assertTrue(viewModel.sendMessage("final"))
            runCurrent()
            val lastRequest = fake.requests.last()
            val history = lastRequest.history.orEmpty()
            assertEquals(24, history.size)
            assertEquals("message-3", history.first().text)
            assertEquals("reply-3", history[1].text)
            assertEquals("message-14", history[22].text)
            assertEquals("reply-14", history[23].text)
        }

    @Test
    fun stopTurnCancelsTheStreamAndAsksTheServerToStop(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeAssistant()
            val neverEnding = MutableSharedFlow<AssistantTurnEventWire>(extraBufferCapacity = 2)
            fake.streamImpl = { neverEnding }
            val viewModel = fake.viewModel()
            runCurrent()
            assertTrue(viewModel.sendMessage("Long question"))
            runCurrent()
            val conversationId = viewModel.state.value.conversationId
            val turnId =
                viewModel.state.value.activeTurnId
                    .orEmpty()
            assertTrue(turnId.isNotBlank())

            viewModel.stopTurn()
            runCurrent()
            val state = viewModel.state.value
            assertFalse(state.isStreaming)
            assertNull(state.activeTurnId)
            val assistant = state.items.last() as AskNostosItem.Assistant
            assertTrue(assistant.cancelled)
            assertFalse(assistant.isStreaming)
            assertEquals(listOf(conversationId to turnId), fake.cancelled)
        }

    @Test
    fun applyingAndUndoingAChangesetReplaceTheCardAndTriggerSync(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeAssistant()
            fake.applyResult =
                AssistantChangesetActionResponseWire(
                    success = true,
                    changeset = reviewChangeset(status = "applied", canUndo = true),
                    conflicts = emptyList(),
                )
            fake.undoResult =
                AssistantChangesetActionResponseWire(
                    success = true,
                    changeset = reviewChangeset(status = "undone", canUndo = false),
                    conflicts = listOf("A rating changed"),
                )
            fake.streamImpl =
                completedFlow(
                    AssistantTurnResponseWire(
                        reply = "Here is a plan.",
                        changeset = reviewChangeset(),
                    ),
                )
            val viewModel = fake.viewModel()
            runCurrent()
            assertTrue(viewModel.sendMessage("Organise my shelf"))
            runCurrent()
            assertEquals(0, fake.syncs)

            viewModel.applyChangeset("changeset-1")
            runCurrent()
            val appliedRequest = fake.applied.single()
            assertEquals("changeset-1", appliedRequest.first)
            assertEquals("token-1", appliedRequest.second.actionToken)
            assertEquals("hash-1", appliedRequest.second.diffHash)
            assertEquals(listOf(2), appliedRequest.second.excluded)
            assertEquals(1, fake.syncs)
            var changeset =
                (
                    viewModel.state.value.items
                        .last() as AskNostosItem.Assistant
                ).changeset
            assertEquals("applied", changeset?.status)
            assertTrue(changeset?.canUndo == true)
            assertNull(viewModel.state.value.busyChangesetId)

            viewModel.undoChangeset("changeset-1")
            runCurrent()
            val undoCall = fake.undone.single()
            assertEquals("changeset-1", undoCall.first)
            assertEquals("token-1", undoCall.second)
            assertEquals(2, fake.syncs)
            changeset =
                (
                    viewModel.state.value.items
                        .last() as AskNostosItem.Assistant
                ).changeset
            assertEquals("undone", changeset?.status)
            assertEquals(
                listOf("A rating changed"),
                (
                    viewModel.state.value.items
                        .last() as AskNostosItem.Assistant
                ).changesetConflicts,
            )
            assertNull(viewModel.state.value.busyChangesetId)

            // An undone changeset cannot be undone again.
            viewModel.undoChangeset("changeset-1")
            runCurrent()
            assertEquals(1, fake.undone.size)
        }

    @Test
    fun discardChangesetDoesNotTriggerSyncAndReportsServerErrors(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeAssistant()
            fake.discardResult =
                AssistantChangesetActionResponseWire(
                    success = false,
                    errorCode = "stale",
                    errorMessage = "The review is already closed.",
                    changeset = reviewChangeset(status = "discarded"),
                )
            fake.streamImpl =
                completedFlow(
                    AssistantTurnResponseWire(
                        reply = "Here is a plan.",
                        changeset = reviewChangeset(),
                    ),
                )
            val viewModel = fake.viewModel()
            runCurrent()
            assertTrue(viewModel.sendMessage("Organise"))
            runCurrent()
            viewModel.discardChangeset("changeset-1")
            runCurrent()
            assertEquals(listOf("changeset-1" to "token-1"), fake.discarded)
            assertEquals(0, fake.syncs)
            val assistant =
                viewModel.state.value.items
                    .last() as AskNostosItem.Assistant
            assertEquals("discarded", assistant.changeset?.status)
            assertEquals("The review is already closed.", assistant.changesetError?.serverMessage)
            assertEquals("stale", assistant.changesetError?.code)
            assertNull(viewModel.state.value.busyChangesetId)
        }

    @Test
    fun transportFailureShowsRetryBannerAndRetryReusesTheTurnId(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeAssistant()
            var attempt = 0
            fake.streamImpl = { request ->
                attempt += 1
                if (attempt == 1) {
                    throw NostosError.Timeout()
                }
                flowOf(completed(request.turnId.orEmpty(), AssistantTurnResponseWire(reply = "Recovered.")))
            }
            val viewModel = fake.viewModel()
            runCurrent()
            assertTrue(viewModel.sendMessage("Will this time work?"))
            runCurrent()
            val failedState = viewModel.state.value
            assertFalse(failedState.isStreaming)
            assertEquals(AskNostosErrorKind.Timeout, failedState.error?.kind)
            assertTrue(failedState.error?.canRetry == true)
            val failedAssistant = failedState.items.last() as AskNostosItem.Assistant
            assertEquals(AskNostosErrorKind.Timeout, failedAssistant.failureKind)
            assertEquals(1, fake.requests.size)
            val firstTurnId = fake.requests.single().turnId

            viewModel.retry()
            runCurrent()
            assertEquals(2, fake.requests.size)
            assertEquals(firstTurnId, fake.requests[1].turnId)
            val recovered = viewModel.state.value
            assertNull(recovered.error)
            assertFalse(recovered.isStreaming)
            assertEquals(1, recovered.items.count { it is AskNostosItem.User })
            val assistant = recovered.items.last() as AskNostosItem.Assistant
            assertEquals("Recovered.", assistant.reply)
            assertNull(assistant.failureKind)
        }

    @Test
    fun failedEventPreservesCommittedResponseAndSetsNonRetryableBanner(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeAssistant()
            fake.streamImpl = { request ->
                flowOf(
                    AssistantTurnEventWire(
                        turnId = request.turnId.orEmpty(),
                        sequence = 2,
                        kind = AssistantTurnEventWire.KIND_FAILED,
                        failure =
                            AssistantTurnFailureWire(
                                code = "provider_timeout",
                                message = "The model did not answer.",
                                retryable = false,
                            ),
                        response =
                            AssistantTurnResponseWire(
                                reply = "",
                                suggestions = emptyList(),
                                executedCapabilities = listOf("reading_list_add"),
                            ),
                    ),
                )
            }
            val viewModel = fake.viewModel()
            runCurrent()
            assertTrue(viewModel.sendMessage("Remember this"))
            runCurrent()
            val state = viewModel.state.value
            assertFalse(state.isStreaming)
            assertEquals(1, fake.syncs)
            assertEquals(AskNostosErrorKind.Server, state.error?.kind)
            assertEquals("The model did not answer.", state.error?.serverMessage)
            assertEquals("provider_timeout", state.error?.code)
            assertFalse(state.error?.canRetry == true)
            val assistant = state.items.last() as AskNostosItem.Assistant
            assertEquals("The model did not answer.", assistant.failureMessage)
            assertEquals("provider_timeout", assistant.failureCode)
            assertEquals(listOf("reading_list_add"), assistant.executedCapabilities)
        }

    @Test
    fun unavailableAndOfflineStatesBlockSendingUntilTheServerAnswers(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeAssistant()
            fake.availability = AssistantAvailability.Unavailable
            val viewModel = fake.viewModel()
            runCurrent()
            assertEquals(AskNostosAvailability.Unavailable, viewModel.state.value.availability)
            assertFalse(viewModel.sendMessage("Hello"))
            assertTrue(
                viewModel.state.value.items
                    .isEmpty(),
            )

            fake.availability = AssistantAvailability.Offline
            viewModel.refreshAvailability()
            runCurrent()
            assertEquals(AskNostosAvailability.Offline, viewModel.state.value.availability)
            assertFalse(viewModel.sendMessage("Hello"))
            assertTrue(fake.requests.isEmpty())

            fake.availability = AssistantAvailability.Available
            viewModel.refreshAvailability()
            runCurrent()
            assertEquals(AskNostosAvailability.Available, viewModel.state.value.availability)
            fake.streamImpl = { request ->
                throw NostosError.ServerError(404)
            }
            assertTrue(viewModel.sendMessage("Hello"))
            runCurrent()
            assertEquals(AskNostosAvailability.Unavailable, viewModel.state.value.availability)
            assertNull(viewModel.state.value.error)
        }

    @Test
    fun anchorPromptAnswersAndSkipsUseTheContinuationId(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeAssistant()
            var call = 0
            fake.streamImpl = { request ->
                call += 1
                val response =
                    when (call) {
                        1 -> {
                            AssistantTurnResponseWire(
                                reply = "I need the page.",
                                suggestions = emptyList(),
                                anchorPrompt =
                                    AssistantAnchorPromptWire(
                                        kind = "physical_page",
                                        question = "Which page is this from?",
                                        continuationId = "cont-1",
                                    ),
                            )
                        }

                        2 -> {
                            AssistantTurnResponseWire(
                                reply = "Saved.",
                                suggestions = emptyList(),
                            )
                        }

                        3 -> {
                            AssistantTurnResponseWire(
                                reply = "Which book is this note for?",
                                suggestions = emptyList(),
                                anchorPrompt =
                                    AssistantAnchorPromptWire(
                                        kind = "book",
                                        question = "Which book is this note for?",
                                        continuationId = "cont-2",
                                    ),
                            )
                        }

                        else -> {
                            AssistantTurnResponseWire(
                                reply = "Filed under Steppenwolf.",
                                suggestions = emptyList(),
                            )
                        }
                    }
                flowOf(completed(request.turnId.orEmpty(), response))
            }
            val viewModel = fake.viewModel()
            runCurrent()
            assertTrue(viewModel.sendMessage("Remember this quote"))
            runCurrent()
            assertEquals(
                "cont-1",
                viewModel.state.value.pendingAnchorPrompt
                    ?.continuationId,
            )

            assertTrue(viewModel.answerContinuation("Page 42"))
            runCurrent()
            val continuationRequest = fake.requests[1]
            assertEquals("Page 42", continuationRequest.message)
            assertEquals("cont-1", continuationRequest.continuationId)
            assertFalse(continuationRequest.continuationSkipped)
            assertNull(viewModel.state.value.pendingAnchorPrompt)
            assertEquals(
                "Saved.",
                (
                    viewModel.state.value.items
                        .last() as AskNostosItem.Assistant
                ).reply,
            )

            assertTrue(viewModel.sendMessage("Save another note"))
            runCurrent()
            assertEquals(
                "cont-2",
                viewModel.state.value.pendingAnchorPrompt
                    ?.continuationId,
            )
            // Book questions cannot be skipped.
            assertFalse(viewModel.answerContinuation("I don't know", skipped = true))
            runCurrent()
            assertEquals(3, fake.requests.size)
            assertTrue(viewModel.answerContinuation("Steppenwolf"))
            runCurrent()
            val bookAnswer = fake.requests[3]
            assertEquals("Steppenwolf", bookAnswer.message)
            assertEquals("cont-2", bookAnswer.continuationId)
            assertFalse(bookAnswer.continuationSkipped)
        }

    @Test
    fun newConversationClearsTranscriptAndConversationId(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeAssistant()
            fake.streamImpl = completedFlow(AssistantTurnResponseWire(reply = "Done."))
            val viewModel = fake.viewModel()
            runCurrent()
            assertTrue(viewModel.sendMessage("First"))
            runCurrent()
            val firstConversation = viewModel.state.value.conversationId
            assertTrue(firstConversation.isNotBlank())
            assertFalse(
                viewModel.state.value.items
                    .isEmpty(),
            )

            viewModel.newConversation()
            val state = viewModel.state.value
            assertTrue(state.items.isEmpty())
            assertNull(state.error)
            assertNull(state.activeTurnId)
            assertFalse(state.isStreaming)
            assertTrue(state.conversationId.isNotBlank())
            assertTrue(state.conversationId != firstConversation)
        }
}
