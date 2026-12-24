package page.nostos.app.ui.assistant

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import page.nostos.app.AppContainer
import page.nostos.shared.protocol.AssistantAnchorPromptWire
import page.nostos.shared.protocol.AssistantChangeStepWire
import page.nostos.shared.protocol.AssistantChangesetActionResponseWire
import page.nostos.shared.protocol.AssistantChangesetApplyRequestWire
import page.nostos.shared.protocol.AssistantChangesetWire
import page.nostos.shared.protocol.AssistantEvidenceReferenceWire
import page.nostos.shared.protocol.AssistantHistoryMessageWire
import page.nostos.shared.protocol.AssistantResolvedBookWire
import page.nostos.shared.protocol.AssistantSourceReferenceWire
import page.nostos.shared.protocol.AssistantSuggestionWire
import page.nostos.shared.protocol.AssistantTurnCancelWire
import page.nostos.shared.protocol.AssistantTurnErrorWire
import page.nostos.shared.protocol.AssistantTurnEventWire
import page.nostos.shared.protocol.AssistantTurnFailureWire
import page.nostos.shared.protocol.AssistantTurnRequestWire
import page.nostos.shared.protocol.AssistantTurnResponseWire
import page.nostos.shared.protocol.NostosError
import page.nostos.shared.repository.AssistantAvailability
import page.nostos.shared.util.UuidV7

/** What the assistant sheet shows while availability is known. */
enum class AskNostosAvailability {
    Checking,
    Available,
    Unavailable,
    Offline,
}

/** A safe reason to show for a failed request. */
enum class AskNostosErrorKind {
    Offline,
    Timeout,
    Unavailable,
    Unauthorised,
    RateLimited,
    Server,
    Malformed,
    Other,
}

data class AskNostosErrorInfo(
    val kind: AskNostosErrorKind,
    val serverMessage: String? = null,
    val code: String? = null,
    val canRetry: Boolean = true,
)

data class AskNostosChangesetError(
    val serverMessage: String? = null,
    val code: String? = null,
    val kind: AskNostosErrorKind? = null,
)

enum class AskNostosChangesetAction {
    Apply,
    Discard,
    Undo,
}

sealed interface AskNostosItem {
    val id: String

    data class User(
        override val id: String,
        val text: String,
    ) : AskNostosItem

    data class Assistant(
        override val id: String,
        val turnId: String,
        val reply: String = "",
        val acknowledgement: String? = null,
        val evidence: List<AssistantEvidenceReferenceWire> = emptyList(),
        val sources: List<AssistantSourceReferenceWire> = emptyList(),
        val suggestions: List<AssistantSuggestionWire> = emptyList(),
        val changeset: AssistantChangesetWire? = null,
        val changesetConflicts: List<String> = emptyList(),
        val changesetError: AskNostosChangesetError? = null,
        val anchorPrompt: AssistantAnchorPromptWire? = null,
        val anchorPromptAnswered: Boolean = false,
        val isStreaming: Boolean = true,
        val activityMessage: String? = null,
        val failureMessage: String? = null,
        val failureCode: String? = null,
        val failureKind: AskNostosErrorKind? = null,
        val failureRetryable: Boolean = true,
        val cancelled: Boolean = false,
        val capturedNoteId: String? = null,
        val executedCapabilities: List<String> = emptyList(),
        val error: AssistantTurnErrorWire? = null,
        val resolvedBook: AssistantResolvedBookWire? = null,
    ) : AskNostosItem
}

data class AskNostosUiState(
    val context: AskNostosContext = AskNostosContext(),
    val availability: AskNostosAvailability = AskNostosAvailability.Checking,
    val conversationId: String = "",
    val items: List<AskNostosItem> = emptyList(),
    val isStreaming: Boolean = false,
    val activeTurnId: String? = null,
    val activityMessage: String? = null,
    val busyChangesetId: String? = null,
    val busyChangesetAction: AskNostosChangesetAction? = null,
    val error: AskNostosErrorInfo? = null,
) {
    /** The deterministic follow-up waiting for an answer, if any. */
    val pendingAnchorPrompt: AssistantAnchorPromptWire?
        get() {
            val latest = items.lastOrNull { it is AskNostosItem.Assistant } as? AskNostosItem.Assistant ?: return null
            if (latest.anchorPromptAnswered) return null
            return latest.anchorPrompt
        }
}

/**
 * Ask Nostos conversation state. It owns one conversation at a time, streams
 * NDJSON turn events, and reports every mutation so the app can pull the new
 * server state into the local database.
 */
class AskNostosViewModel(
    private val availabilityCheck: suspend () -> AssistantAvailability,
    private val streamTurnSource: (AssistantTurnRequestWire) -> Flow<AssistantTurnEventWire>,
    private val cancelTurnAction: suspend (String, String) -> AssistantTurnCancelWire,
    private val applyChangesetAction: suspend (String, AssistantChangesetApplyRequestWire) -> AssistantChangesetActionResponseWire,
    private val discardChangesetAction: suspend (String, String) -> AssistantChangesetActionResponseWire,
    private val undoChangesetAction: suspend (String, String) -> AssistantChangesetActionResponseWire,
    private val syncNeeded: () -> Unit = {},
    private val newId: () -> String = { UuidV7.newId() },
    initialContext: AskNostosContext = AskNostosContext(),
) : ViewModel() {
    private data class Attempt(
        val turnId: String,
        val request: AssistantTurnRequestWire,
        val assistantId: String,
    )

    private val _state = MutableStateFlow(AskNostosUiState(context = initialContext))
    val state: StateFlow<AskNostosUiState> = _state.asStateFlow()

    private var streamJob: Job? = null
    private var checkJob: Job? = null
    private var lastAttempt: Attempt? = null

    init {
        refreshAvailability()
    }

    /** Updates the context attached to the next turn. */
    fun updateContext(context: AskNostosContext) {
        _state.update { current ->
            if (current.context == context) current else current.copy(context = context)
        }
    }

    /** Checks availability when the sheet opens. */
    fun ensureAvailability() {
        if (_state.value.isStreaming) return
        if (_state.value.availability == AskNostosAvailability.Checking && checkJob?.isActive == true) return
        if (_state.value.availability != AskNostosAvailability.Available) {
            refreshAvailability()
        }
    }

    /** Rechecks server support and clears a previous availability result. */
    fun refreshAvailability() {
        checkJob?.cancel()
        checkJob =
            viewModelScope.launch {
                _state.update { it.copy(availability = AskNostosAvailability.Checking) }
                val result =
                    try {
                        availabilityCheck()
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (_: Throwable) {
                        AssistantAvailability.Offline
                    }
                val availability =
                    when (result) {
                        AssistantAvailability.Available -> AskNostosAvailability.Available
                        AssistantAvailability.Unavailable -> AskNostosAvailability.Unavailable
                        AssistantAvailability.Offline -> AskNostosAvailability.Offline
                    }
                _state.update { current ->
                    current.copy(
                        availability = availability,
                        error =
                            current.error?.takeUnless {
                                availability != AskNostosAvailability.Available &&
                                    it.kind == AskNostosErrorKind.Unavailable
                            },
                    )
                }
            }
    }

    /** Sends a normal user message. Returns false when no turn started. */
    fun sendMessage(text: String): Boolean = startTurn(text = text)

    /**
     * Answers the pending deterministic anchor prompt. Book questions cannot be
     * skipped; the server asks again until it knows the book.
     */
    fun answerContinuation(
        text: String,
        skipped: Boolean = false,
    ): Boolean {
        val prompt = _state.value.pendingAnchorPrompt ?: return false
        if (skipped && prompt.kind == PROMPT_KIND_BOOK) return false
        val message =
            text.trim().ifEmpty {
                if (skipped) SKIPPED_ANSWER else return false
            }
        return startTurn(
            text = message,
            continuationId = prompt.continuationId,
            skipped = skipped,
        )
    }

    private fun startTurn(
        text: String,
        continuationId: String? = null,
        skipped: Boolean = false,
    ): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return false
        val current = _state.value
        if (current.isStreaming) return false
        if (current.availability != AskNostosAvailability.Available) return false

        val conversationId = current.conversationId.ifBlank { newId() }
        val turnId = newId()
        val history = buildHistory(current.items)
        val request =
            AssistantTurnRequestWire(
                clientId = conversationId,
                idempotencyKey = turnId,
                message = trimmed,
                context = current.context.toWire(),
                history = history.ifEmpty { null },
                conversationId = conversationId,
                turnId = turnId,
                continuationId = continuationId,
                continuationSkipped = skipped,
            )
        val userId = newId()
        val assistantId = newId()
        _state.update { latest ->
            latest.copy(
                conversationId = conversationId,
                items =
                    latest.items.map { item ->
                        if (item is AskNostosItem.Assistant && !item.anchorPromptAnswered) {
                            item.copy(anchorPromptAnswered = true)
                        } else {
                            item
                        }
                    } + AskNostosItem.User(id = userId, text = trimmed) +
                        AskNostosItem.Assistant(
                            id = assistantId,
                            turnId = turnId,
                            isStreaming = true,
                        ),
                isStreaming = true,
                activeTurnId = turnId,
                activityMessage = null,
                error = null,
            )
        }
        val attempt = Attempt(turnId = turnId, request = request, assistantId = assistantId)
        lastAttempt = attempt
        launchTurn(attempt)
        return true
    }

    private fun buildHistory(items: List<AskNostosItem>): List<AssistantHistoryMessageWire> {
        val history = mutableListOf<AssistantHistoryMessageWire>()
        for (item in items) {
            when (item) {
                is AskNostosItem.User -> {
                    history += AssistantHistoryMessageWire(role = ROLE_USER, text = item.text)
                }

                is AskNostosItem.Assistant -> {
                    val usable =
                        !item.isStreaming &&
                            item.reply.isNotBlank() &&
                            !item.cancelled &&
                            item.failureMessage == null &&
                            item.failureKind == null &&
                            item.error == null
                    if (usable) {
                        history += AssistantHistoryMessageWire(role = ROLE_ASSISTANT, text = item.reply)
                    }
                }
            }
        }
        return history.takeLast(MAX_HISTORY_MESSAGES)
    }

    private fun launchTurn(attempt: Attempt) {
        streamJob?.cancel()
        streamJob =
            viewModelScope.launch {
                var terminalHandled = false
                try {
                    streamTurnSource(attempt.request).collect { event ->
                        if (!isCurrent(attempt)) return@collect
                        if (event.turnId.isNotBlank() && event.turnId != attempt.turnId) return@collect
                        when (event.kind) {
                            AssistantTurnEventWire.KIND_STARTED -> {
                                updateAssistant(attempt.assistantId) { it.copy(activityMessage = null) }
                            }

                            AssistantTurnEventWire.KIND_ACTIVITY -> {
                                val message = event.activity?.message
                                _state.update { it.copy(activityMessage = message) }
                                updateAssistant(attempt.assistantId) { it.copy(activityMessage = message) }
                            }

                            AssistantTurnEventWire.KIND_COMPLETED -> {
                                terminalHandled = true
                                applyResponse(attempt.assistantId, event.response)
                                completeTurn(attempt, event.response)
                            }

                            AssistantTurnEventWire.KIND_FAILED -> {
                                terminalHandled = true
                                if (event.response != null) applyResponse(attempt.assistantId, event.response)
                                failTurn(attempt, event.failure, event.response)
                            }

                            AssistantTurnEventWire.KIND_CANCELLED -> {
                                terminalHandled = true
                                if (event.response != null) applyResponse(attempt.assistantId, event.response)
                                cancelledByServer(attempt, event.response)
                            }
                        }
                    }
                    if (!terminalHandled && isCurrent(attempt)) {
                        failTransport(attempt, AskNostosErrorKind.Server)
                    }
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Throwable) {
                    if (isCurrent(attempt)) failTransport(attempt, errorKind(error))
                }
            }
    }

    private fun isCurrent(attempt: Attempt): Boolean {
        val current = _state.value
        return current.activeTurnId == attempt.turnId && current.isStreaming
    }

    private fun updateAssistant(
        assistantId: String,
        transform: (AskNostosItem.Assistant) -> AskNostosItem.Assistant,
    ) {
        _state.update { current ->
            current.copy(
                items =
                    current.items.map { item ->
                        if (item is AskNostosItem.Assistant && item.id == assistantId) transform(item) else item
                    },
            )
        }
    }

    private fun applyResponse(
        assistantId: String,
        response: AssistantTurnResponseWire?,
    ) {
        if (response == null) return
        updateAssistant(assistantId) { current ->
            current.copy(
                reply = response.reply.ifBlank { current.reply },
                acknowledgement = response.acknowledgement ?: current.acknowledgement,
                evidence = response.evidence.orEmpty(),
                sources = response.sources.orEmpty(),
                suggestions = response.suggestions,
                changeset = response.changeset ?: current.changeset,
                changesetConflicts = if (response.changeset != null) emptyList() else current.changesetConflicts,
                changesetError = if (response.changeset != null) null else current.changesetError,
                anchorPrompt = response.anchorPrompt,
                anchorPromptAnswered = if (response.anchorPrompt == null) current.anchorPromptAnswered else false,
                capturedNoteId = response.capturedNoteId ?: current.capturedNoteId,
                executedCapabilities = response.executedCapabilities.orEmpty(),
                error = response.error,
                resolvedBook = response.resolvedBook ?: current.resolvedBook,
            )
        }
    }

    private fun completeTurn(
        attempt: Attempt,
        response: AssistantTurnResponseWire?,
    ) {
        updateAssistant(attempt.assistantId) {
            it.copy(isStreaming = false, activityMessage = null, failureKind = null)
        }
        val responseError = response?.error
        _state.update { current ->
            current.copy(
                isStreaming = false,
                activeTurnId = null,
                activityMessage = null,
                error =
                    responseError?.let {
                        AskNostosErrorInfo(
                            kind = AskNostosErrorKind.Server,
                            serverMessage = it.message,
                            code = it.code,
                            canRetry = false,
                        )
                    },
            )
        }
        lastAttempt = null
        if (responseMutated(response)) syncNeeded()
    }

    private fun failTurn(
        attempt: Attempt,
        failure: AssistantTurnFailureWire?,
        response: AssistantTurnResponseWire?,
    ) {
        val retryable = failure?.retryable ?: true
        updateAssistant(attempt.assistantId) {
            it.copy(
                isStreaming = false,
                activityMessage = null,
                failureMessage = failure?.message,
                failureCode = failure?.code,
                failureKind = AskNostosErrorKind.Server,
                failureRetryable = retryable,
            )
        }
        _state.update { current ->
            current.copy(
                isStreaming = false,
                activeTurnId = null,
                activityMessage = null,
                error =
                    AskNostosErrorInfo(
                        kind = AskNostosErrorKind.Server,
                        serverMessage = failure?.message,
                        code = failure?.code,
                        canRetry = retryable,
                    ),
            )
        }
        if (responseMutated(response)) syncNeeded()
    }

    private fun cancelledByServer(
        attempt: Attempt,
        response: AssistantTurnResponseWire?,
    ) {
        updateAssistant(attempt.assistantId) {
            it.copy(isStreaming = false, activityMessage = null, cancelled = true)
        }
        _state.update { current ->
            current.copy(isStreaming = false, activeTurnId = null, activityMessage = null)
        }
        lastAttempt = null
        if (responseMutated(response)) syncNeeded()
    }

    private fun failTransport(
        attempt: Attempt,
        kind: AskNostosErrorKind,
    ) {
        updateAssistant(attempt.assistantId) {
            it.copy(
                isStreaming = false,
                activityMessage = null,
                failureKind = kind,
                failureRetryable = true,
            )
        }
        _state.update { current ->
            if (kind == AskNostosErrorKind.Unavailable) {
                current.copy(
                    isStreaming = false,
                    activeTurnId = null,
                    activityMessage = null,
                    availability = AskNostosAvailability.Unavailable,
                    error = null,
                )
            } else {
                current.copy(
                    isStreaming = false,
                    activeTurnId = null,
                    activityMessage = null,
                    error = AskNostosErrorInfo(kind = kind, canRetry = true),
                )
            }
        }
    }

    private fun responseMutated(response: AssistantTurnResponseWire?): Boolean {
        if (response == null) return false
        if (!response.executedCapabilities.isNullOrEmpty()) return true
        if (!response.capturedNoteId.isNullOrBlank()) return true
        return response.changeset?.status == CHANGESET_APPLIED
    }

    private fun errorKind(error: Throwable): AskNostosErrorKind =
        when (error) {
            is NostosError.Offline, is NostosError.NotFound -> {
                AskNostosErrorKind.Offline
            }

            is NostosError.Timeout -> {
                AskNostosErrorKind.Timeout
            }

            is NostosError.Unauthorised, is NostosError.Forbidden -> {
                AskNostosErrorKind.Unauthorised
            }

            is NostosError.RateLimited -> {
                AskNostosErrorKind.RateLimited
            }

            is NostosError.ServerError -> {
                if (error.status == 404 || error.status == 405) {
                    AskNostosErrorKind.Unavailable
                } else {
                    AskNostosErrorKind.Server
                }
            }

            is NostosError.MalformedAnswer -> {
                AskNostosErrorKind.Malformed
            }

            else -> {
                AskNostosErrorKind.Other
            }
        }

    /** Stops the in-flight turn locally and asks the server to stop too. */
    fun stopTurn() {
        val current = _state.value
        val turnId = current.activeTurnId ?: return
        val conversationId = current.conversationId
        streamJob?.cancel()
        streamJob = null
        lastAttempt = null
        _state.update { latest ->
            latest.copy(
                items =
                    latest.items.map { item ->
                        if (item is AskNostosItem.Assistant && item.turnId == turnId && item.isStreaming) {
                            item.copy(isStreaming = false, activityMessage = null, cancelled = true)
                        } else {
                            item
                        }
                    },
                isStreaming = false,
                activeTurnId = null,
                activityMessage = null,
            )
        }
        if (conversationId.isNotBlank() && turnId.isNotBlank()) {
            viewModelScope.launch {
                try {
                    cancelTurnAction(conversationId, turnId)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    // A stale stop is harmless; the next message starts fresh.
                }
            }
        }
    }

    /** Clears the transcript and starts a new conversation. */
    fun newConversation() {
        if (_state.value.isStreaming) stopTurn()
        streamJob?.cancel()
        streamJob = null
        lastAttempt = null
        _state.update { current ->
            current.copy(
                conversationId = newId(),
                items = emptyList(),
                isStreaming = false,
                activeTurnId = null,
                activityMessage = null,
                busyChangesetId = null,
                busyChangesetAction = null,
                error = null,
            )
        }
    }

    /** Retries the failed turn, or rechecks availability when needed. */
    fun retry() {
        val current = _state.value
        if (current.isStreaming) return
        val attempt = lastAttempt
        val failedItem =
            attempt?.let { target ->
                current.items.firstOrNull {
                    it is AskNostosItem.Assistant && it.id == target.assistantId
                } as? AskNostosItem.Assistant
            }
        val retryableFailure =
            failedItem != null &&
                (failedItem.failureKind != null || failedItem.failureMessage != null || failedItem.error != null)
        if (attempt != null && failedItem != null && retryableFailure && current.availability == AskNostosAvailability.Available) {
            _state.update { latest ->
                latest.copy(
                    items =
                        latest.items.map { item ->
                            if (item is AskNostosItem.Assistant && item.id == attempt.assistantId) {
                                item.copy(
                                    isStreaming = true,
                                    activityMessage = null,
                                    failureMessage = null,
                                    failureCode = null,
                                    failureKind = null,
                                    failureRetryable = true,
                                    cancelled = false,
                                    error = null,
                                )
                            } else {
                                item
                            }
                        },
                    isStreaming = true,
                    activeTurnId = attempt.turnId,
                    activityMessage = null,
                    error = null,
                )
            }
            launchTurn(attempt)
        } else {
            refreshAvailability()
        }
    }

    private fun findChangeset(changesetId: String): AssistantChangesetWire? {
        val items = _state.value.items
        for (item in items) {
            if (item is AskNostosItem.Assistant && item.changeset?.changesetId == changesetId) {
                return item.changeset
            }
        }
        return null
    }

    /** Toggles whether a review changeset step will be included when applied. */
    fun toggleChangesetStep(
        changesetId: String,
        stepIndex: Int,
    ) {
        if (_state.value.busyChangesetId != null) return
        _state.update { current ->
            current.copy(
                items =
                    current.items.map { item ->
                        val changeset = (item as? AskNostosItem.Assistant)?.changeset
                        if (item is AskNostosItem.Assistant &&
                            changeset != null &&
                            changeset.changesetId == changesetId &&
                            changeset.status == CHANGESET_REVIEW
                        ) {
                            item.copy(
                                changeset =
                                    changeset.copy(
                                        steps =
                                            changeset.steps.map { step ->
                                                if (step.index == stepIndex && step.skippedReason == null) {
                                                    step.copy(included = !step.included)
                                                } else {
                                                    step
                                                }
                                            },
                                    ),
                            )
                        } else {
                            item
                        }
                    },
            )
        }
    }

    /** Applies a review changeset, leaving out unchecked steps. */
    fun applyChangeset(changesetId: String) {
        val changeset = findChangeset(changesetId) ?: return
        if (changeset.status != CHANGESET_REVIEW) return
        val excluded =
            changeset.steps
                .filter { !it.included && it.skippedReason == null }
                .map(AssistantChangeStepWire::index)
        val request =
            AssistantChangesetApplyRequestWire(
                actionToken = changeset.actionToken,
                excluded = excluded,
                diffHash = changeset.diffHash,
            )
        runChangesetAction(
            changesetId = changesetId,
            action = AskNostosChangesetAction.Apply,
            mutates = true,
        ) {
            applyChangesetAction(changesetId, request)
        }
    }

    /** Sets a review changeset aside. */
    fun discardChangeset(changesetId: String) {
        val changeset = findChangeset(changesetId) ?: return
        if (changeset.status != CHANGESET_REVIEW) return
        runChangesetAction(
            changesetId = changesetId,
            action = AskNostosChangesetAction.Discard,
            mutates = false,
        ) {
            discardChangesetAction(changesetId, changeset.actionToken)
        }
    }

    /** Undoes an applied changeset when the server still allows it. */
    fun undoChangeset(changesetId: String) {
        val changeset = findChangeset(changesetId) ?: return
        if (changeset.status != CHANGESET_APPLIED || !changeset.canUndo) return
        runChangesetAction(
            changesetId = changesetId,
            action = AskNostosChangesetAction.Undo,
            mutates = true,
        ) {
            undoChangesetAction(changesetId, changeset.actionToken)
        }
    }

    private fun runChangesetAction(
        changesetId: String,
        action: AskNostosChangesetAction,
        mutates: Boolean,
        block: suspend () -> AssistantChangesetActionResponseWire,
    ) {
        if (_state.value.busyChangesetId != null) return
        _state.update { current ->
            current.copy(
                busyChangesetId = changesetId,
                busyChangesetAction = action,
                items =
                    current.items.map { item ->
                        if (item is AskNostosItem.Assistant && item.changeset?.changesetId == changesetId) {
                            item.copy(changesetError = null)
                        } else {
                            item
                        }
                    },
            )
        }
        viewModelScope.launch {
            try {
                val response = block()
                settleChangeset(changesetId, response, mutates)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Throwable) {
                failChangesetAction(changesetId, errorKind(error))
            }
        }
    }

    private fun settleChangeset(
        changesetId: String,
        response: AssistantChangesetActionResponseWire,
        mutates: Boolean,
    ) {
        _state.update { current ->
            current.copy(
                busyChangesetId = if (current.busyChangesetId == changesetId) null else current.busyChangesetId,
                busyChangesetAction = if (current.busyChangesetId == changesetId) null else current.busyChangesetAction,
                items =
                    current.items.map { item ->
                        if (item is AskNostosItem.Assistant && item.changeset?.changesetId == changesetId) {
                            item.copy(
                                changeset = response.changeset ?: item.changeset,
                                changesetConflicts = if (response.success) response.conflicts else item.changesetConflicts,
                                changesetError =
                                    if (response.success) {
                                        null
                                    } else {
                                        AskNostosChangesetError(
                                            serverMessage = response.errorMessage,
                                            code = response.errorCode,
                                            kind =
                                                if (response.errorMessage.isNullOrBlank()) {
                                                    AskNostosErrorKind.Server
                                                } else {
                                                    null
                                                },
                                        )
                                    },
                            )
                        } else {
                            item
                        }
                    },
            )
        }
        if (response.success && mutates) syncNeeded()
    }

    private fun failChangesetAction(
        changesetId: String,
        kind: AskNostosErrorKind,
    ) {
        _state.update { current ->
            current.copy(
                busyChangesetId = if (current.busyChangesetId == changesetId) null else current.busyChangesetId,
                busyChangesetAction = if (current.busyChangesetId == changesetId) null else current.busyChangesetAction,
                items =
                    current.items.map { item ->
                        if (item is AskNostosItem.Assistant && item.changeset?.changesetId == changesetId) {
                            item.copy(changesetError = AskNostosChangesetError(kind = kind))
                        } else {
                            item
                        }
                    },
            )
        }
    }

    companion object {
        const val PROMPT_KIND_BOOK = "book"
        const val CHANGESET_REVIEW = "review"
        const val CHANGESET_APPLIED = "applied"
        private const val ROLE_USER = "user"
        private const val ROLE_ASSISTANT = "assistant"
        private const val MAX_HISTORY_MESSAGES = 24
        private const val SKIPPED_ANSWER = "I don't know"

        /** Wires the app container into an [AskNostosViewModel] for any owner. */
        fun factory(container: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    if (!modelClass.isAssignableFrom(AskNostosViewModel::class.java)) {
                        error("Unknown ViewModel: ${modelClass.name}")
                    }
                    return AskNostosViewModel(
                        availabilityCheck = { container.assistantRepository.checkAvailability() },
                        streamTurnSource = { request -> container.assistantRepository.streamTurn(request) },
                        cancelTurnAction = { conversationId, turnId ->
                            container.assistantRepository.cancelTurn(conversationId, turnId)
                        },
                        applyChangesetAction = { changesetId, request ->
                            container.assistantRepository.applyChangeset(changesetId, request)
                        },
                        discardChangesetAction = { changesetId, actionToken ->
                            container.assistantRepository.discardChangeset(changesetId, actionToken)
                        },
                        undoChangesetAction = { changesetId, actionToken ->
                            container.assistantRepository.undoChangeset(changesetId, actionToken)
                        },
                        syncNeeded = {
                            container.requestSync()
                            container.requestCaptureSync()
                        },
                    ) as T
                }
            }
    }
}
