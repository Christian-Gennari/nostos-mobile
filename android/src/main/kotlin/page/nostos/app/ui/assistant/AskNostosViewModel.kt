package page.nostos.app.ui.assistant

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import page.nostos.app.AppContainer
import page.nostos.app.data.RecordedAudio
import page.nostos.app.data.VoiceRecorder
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
import page.nostos.shared.repository.AssistantStatus
import page.nostos.shared.util.UuidV7

/** The push-to-talk lifecycle in the Ask composer. */
enum class AskVoicePhase {
    Idle,
    Recording,
    Transcribing,
}

/** Why the last voice action could not run, so the composer can word it. */
enum class AskVoiceErrorKind {
    PermissionDenied,
    Offline,
    OfflineTranscribe,
    Recorder,
    Empty,
    NotSetUp,
    Busy,
    TooLong,
    UnsupportedFormat,
    Forbidden,
    Failed,
}

data class AskVoiceError(
    val kind: AskVoiceErrorKind,
    val serverMessage: String? = null,
)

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

/** The state of one applied or failed topic suggestion card. */
enum class AskSuggestionStatus {
    Busy,
    Done,
    Failed,
}

data class AskSuggestionOutcome(
    val key: String,
    val status: AskSuggestionStatus,
    val label: String,
    val kind: AskNostosErrorKind? = null,
    val serverMessage: String? = null,
    val contextMissing: Boolean = false,
)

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
        val suggestionOutcome: AskSuggestionOutcome? = null,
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
    val draft: String = "",
    val transcriptSending: Boolean = false,
    val voiceFeatureAvailable: Boolean = false,
    val voiceAvailable: Boolean = false,
    val voiceHiddenForSession: Boolean = false,
    val voicePhase: AskVoicePhase = AskVoicePhase.Idle,
    val voiceElapsedSeconds: Int = 0,
    val voiceError: AskVoiceError? = null,
    val online: Boolean = true,
) {
    /** The deterministic follow-up waiting for an answer, if any. */
    val pendingAnchorPrompt: AssistantAnchorPromptWire?
        get() {
            val latest = items.lastOrNull { it is AskNostosItem.Assistant } as? AskNostosItem.Assistant ?: return null
            if (latest.anchorPromptAnswered) return null
            return latest.anchorPrompt
        }

    /** True when the composer offers the microphone button at rest. */
    val showVoiceButton: Boolean
        get() =
            availability == AskNostosAvailability.Available &&
                voiceFeatureAvailable &&
                voiceAvailable &&
                !voiceHiddenForSession
}

/**
 * Ask Nostos conversation state. It owns one conversation at a time, streams
 * NDJSON turn events, records voice notes, and reports every mutation so the
 * app can pull the new server state into the local database.
 */
class AskNostosViewModel(
    private val availabilityCheck: suspend () -> AssistantStatus,
    private val streamTurnSource: (AssistantTurnRequestWire) -> Flow<AssistantTurnEventWire>,
    private val cancelTurnAction: suspend (String, String) -> AssistantTurnCancelWire,
    private val applyChangesetAction: suspend (String, AssistantChangesetApplyRequestWire) -> AssistantChangesetActionResponseWire,
    private val discardChangesetAction: suspend (String, String) -> AssistantChangesetActionResponseWire,
    private val undoChangesetAction: suspend (String, String) -> AssistantChangesetActionResponseWire,
    private val syncNeeded: () -> Unit = {},
    private val newId: () -> String = { UuidV7.newId() },
    initialContext: AskNostosContext = AskNostosContext(),
    private val voiceRecorder: VoiceRecorder? = null,
    private val transcribeAudio: suspend (RecordedAudio) -> String = { "" },
    private val voiceFeatureFlow: Flow<Boolean> = flowOf(false),
    private val isOnline: () -> Boolean = { true },
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val transcriptAutoSendMillis: Long = TRANSCRIPT_AUTO_SEND_DELAY_MILLIS,
) : ViewModel() {
    private data class Attempt(
        val turnId: String,
        val request: AssistantTurnRequestWire,
        val assistantId: String,
    )

    private data class PendingSuggestionApply(
        val originAssistantId: String,
        val key: String,
        val label: String,
        val noteId: String,
        val turnId: String,
    )

    private val _state = MutableStateFlow(AskNostosUiState(context = initialContext))
    val state: StateFlow<AskNostosUiState> = _state.asStateFlow()

    private var streamJob: Job? = null
    private var checkJob: Job? = null
    private var lastAttempt: Attempt? = null
    private var voiceTimerJob: Job? = null
    private var voiceJob: Job? = null
    private var transcriptJob: Job? = null
    private var voiceSession = 0
    private var pendingSuggestion: PendingSuggestionApply? = null

    init {
        refreshAvailability()
        viewModelScope.launch {
            voiceFeatureFlow.collect { supported ->
                _state.update { current ->
                    if (current.voiceFeatureAvailable == supported) current else current.copy(voiceFeatureAvailable = supported)
                }
            }
        }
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
                _state.update { it.copy(availability = AskNostosAvailability.Checking, online = isOnline()) }
                val result =
                    try {
                        availabilityCheck()
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (_: Throwable) {
                        AssistantStatus(AssistantAvailability.Offline)
                    }
                val availability =
                    when (result.availability) {
                        AssistantAvailability.Available -> AskNostosAvailability.Available
                        AssistantAvailability.Unavailable -> AskNostosAvailability.Unavailable
                        AssistantAvailability.Offline -> AskNostosAvailability.Offline
                    }
                _state.update { current ->
                    current.copy(
                        availability = availability,
                        voiceAvailable = availability == AskNostosAvailability.Available && result.voiceAvailable,
                        online = isOnline(),
                        error =
                            current.error?.takeUnless {
                                availability != AskNostosAvailability.Available &&
                                    it.kind == AskNostosErrorKind.Unavailable
                            },
                    )
                }
            }
    }

    /** Refreshes the connection check the microphone uses. */
    fun refreshNetwork() {
        val online = isOnline()
        _state.update { current -> if (current.online == online) current else current.copy(online = online) }
    }

    /** Called when the sheet opens again. */
    fun onSheetOpened() {
        refreshNetwork()
    }

    /** Updates the composer draft. */
    fun updateDraft(value: String) {
        _state.update { current -> if (current.draft == value) current else current.copy(draft = value) }
    }

    /** Sends the composer draft through the same path as the Send button. */
    fun submitDraft(): Boolean {
        val text = _state.value.draft.trim()
        if (text.isEmpty()) return false
        return submitText(text)
    }

    private fun submitText(text: String): Boolean {
        cancelTranscriptAutoSend()
        val prompt = _state.value.pendingAnchorPrompt
        val started =
            if (prompt != null) {
                answerContinuation(text, skipped = false)
            } else {
                sendMessage(text)
            }
        if (started) {
            _state.update { current -> current.copy(draft = "") }
        }
        return started
    }

    /** Starts a push-to-talk recording when the surface can use voice. */
    fun startVoice() {
        val current = _state.value
        if (current.voicePhase != AskVoicePhase.Idle) return
        if (!current.showVoiceButton) return
        val online = isOnline()
        if (!online) {
            _state.update { it.copy(online = false, voiceError = AskVoiceError(AskVoiceErrorKind.Offline)) }
            return
        }
        val recorder = voiceRecorder
        if (recorder == null) {
            _state.update { it.copy(voiceError = AskVoiceError(AskVoiceErrorKind.Recorder)) }
            return
        }
        _state.update { it.copy(voiceError = null, voiceElapsedSeconds = 0, online = true) }
        val started =
            try {
                recorder.start()
            } catch (_: Throwable) {
                false
            }
        if (!started) {
            _state.update { it.copy(voiceError = AskVoiceError(AskVoiceErrorKind.Recorder)) }
            return
        }
        val session = ++voiceSession
        _state.update { it.copy(voicePhase = AskVoicePhase.Recording, voiceElapsedSeconds = 0) }
        voiceTimerJob?.cancel()
        voiceTimerJob =
            viewModelScope.launch {
                while (isActive && voiceSession == session) {
                    delay(1_000L)
                    if (voiceSession != session) break
                    val elapsed = _state.value.voiceElapsedSeconds + 1
                    _state.update { latest ->
                        if (latest.voicePhase == AskVoicePhase.Recording) {
                            latest.copy(voiceElapsedSeconds = elapsed)
                        } else {
                            latest
                        }
                    }
                    if (elapsed >= MAX_RECORDING_SECONDS) {
                        stopVoice()
                        break
                    }
                }
            }
    }

    /** Records that the microphone permission was denied. */
    fun onVoicePermissionDenied() {
        _state.update { it.copy(voiceError = AskVoiceError(AskVoiceErrorKind.PermissionDenied)) }
    }

    /** Dismisses the voice error line. */
    fun dismissVoiceError() {
        _state.update { current -> if (current.voiceError == null) current else current.copy(voiceError = null) }
    }

    /** Stops the live recording and sends it to the transcribe route. */
    fun stopVoice() {
        if (_state.value.voicePhase != AskVoicePhase.Recording) return
        voiceTimerJob?.cancel()
        voiceTimerJob = null
        val session = voiceSession
        _state.update { it.copy(voicePhase = AskVoicePhase.Transcribing, voiceError = null) }
        val recorder = voiceRecorder
        voiceJob?.cancel()
        voiceJob =
            viewModelScope.launch {
                val audio =
                    try {
                        withContext(ioDispatcher) { recorder?.stop() }
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (_: Throwable) {
                        null
                    }
                if (session != voiceSession) return@launch
                if (audio == null || audio.bytes.isEmpty()) {
                    _state.update {
                        it.copy(
                            voicePhase = AskVoicePhase.Idle,
                            voiceElapsedSeconds = 0,
                            voiceError = AskVoiceError(AskVoiceErrorKind.Empty),
                        )
                    }
                    return@launch
                }
                try {
                    val transcript = withContext(ioDispatcher) { transcribeAudio(audio) }.trim()
                    if (session != voiceSession) return@launch
                    if (transcript.isEmpty()) {
                        _state.update {
                            it.copy(
                                voicePhase = AskVoicePhase.Idle,
                                voiceElapsedSeconds = 0,
                                voiceError = AskVoiceError(AskVoiceErrorKind.Empty),
                            )
                        }
                        return@launch
                    }
                    insertTranscript(transcript)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Throwable) {
                    if (session == voiceSession) failTranscription(error)
                }
            }
    }

    /** Drops the live recording or in-flight transcription and deletes the audio. */
    fun cancelVoice() {
        voiceSession += 1
        voiceTimerJob?.cancel()
        voiceTimerJob = null
        voiceJob?.cancel()
        voiceJob = null
        runCatching { voiceRecorder?.cancel() }
        _state.update {
            it.copy(
                voicePhase = AskVoicePhase.Idle,
                voiceElapsedSeconds = 0,
                voiceError = null,
            )
        }
    }

    /** Stops the microphone and abandons any pending transcript send when the sheet closes. */
    fun onSheetClosed() {
        cancelVoice()
        cancelTranscriptAutoSend()
    }

    /** Stops the microphone when the app goes to the background. */
    fun onAppBackgrounded() {
        cancelVoice()
        cancelTranscriptAutoSend()
    }

    /** Stops the automatic send after a transcript and keeps the text in the box. */
    fun undoTranscriptSend() {
        cancelTranscriptAutoSend()
    }

    private fun insertTranscript(transcript: String) {
        val existing = _state.value.draft.trim()
        val nextDraft = if (existing.isNotEmpty()) "$existing $transcript" else transcript
        _state.update {
            it.copy(
                draft = nextDraft,
                voicePhase = AskVoicePhase.Idle,
                voiceElapsedSeconds = 0,
                voiceError = null,
                online = isOnline(),
            )
        }
        scheduleTranscriptAutoSend()
    }

    private fun scheduleTranscriptAutoSend() {
        transcriptJob?.cancel()
        _state.update { it.copy(transcriptSending = true) }
        transcriptJob =
            viewModelScope.launch {
                delay(transcriptAutoSendMillis)
                transcriptJob = null
                if (!_state.value.transcriptSending) return@launch
                _state.update { it.copy(transcriptSending = false) }
                val text = _state.value.draft.trim()
                if (text.isNotEmpty()) submitText(text)
            }
    }

    private fun cancelTranscriptAutoSend() {
        transcriptJob?.cancel()
        transcriptJob = null
        if (_state.value.transcriptSending) {
            _state.update { it.copy(transcriptSending = false) }
        }
    }

    private fun failTranscription(error: Throwable) {
        var hideForSession = false
        val voiceError =
            when (error) {
                is NostosError.Offline, is NostosError.NotFound, is NostosError.Timeout -> {
                    AskVoiceError(AskVoiceErrorKind.OfflineTranscribe)
                }

                is NostosError.RateLimited -> {
                    AskVoiceError(AskVoiceErrorKind.Busy)
                }

                is NostosError.Forbidden, is NostosError.Unauthorised -> {
                    AskVoiceError(AskVoiceErrorKind.Forbidden)
                }

                is NostosError.ServerError -> {
                    when (error.status) {
                        404, 405, 503 -> {
                            hideForSession = true
                            AskVoiceError(AskVoiceErrorKind.NotSetUp, error.detail)
                        }

                        401, 403 -> {
                            AskVoiceError(AskVoiceErrorKind.Forbidden)
                        }

                        429 -> {
                            AskVoiceError(AskVoiceErrorKind.Busy)
                        }

                        413, 422 -> {
                            AskVoiceError(AskVoiceErrorKind.TooLong)
                        }

                        415 -> {
                            AskVoiceError(AskVoiceErrorKind.UnsupportedFormat)
                        }

                        else -> {
                            AskVoiceError(AskVoiceErrorKind.Failed)
                        }
                    }
                }

                else -> {
                    AskVoiceError(AskVoiceErrorKind.Failed)
                }
            }
        _state.update {
            it.copy(
                voicePhase = AskVoicePhase.Idle,
                voiceElapsedSeconds = 0,
                voiceError = voiceError,
                voiceHiddenForSession = it.voiceHiddenForSession || hideForSession,
                online = isOnline(),
            )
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
        if (pendingSuggestion?.turnId == attempt.turnId) {
            val linked =
                responseError == null &&
                    response?.executedCapabilities.orEmpty().contains(CAPABILITY_LINK_EXISTING_TOPIC)
            settlePendingSuggestion(
                attempt = attempt,
                success = linked,
                kind = if (responseError != null) AskNostosErrorKind.Server else AskNostosErrorKind.Other,
                serverMessage = responseError?.message,
            )
        }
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
        settlePendingSuggestion(
            attempt = attempt,
            success = false,
            kind = AskNostosErrorKind.Server,
            serverMessage = failure?.message,
        )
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
        settlePendingSuggestion(
            attempt = attempt,
            success = false,
            kind = AskNostosErrorKind.Other,
        )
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
        settlePendingSuggestion(
            attempt = attempt,
            success = false,
            kind = kind,
        )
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

    /** Applies one suggested topic link through a normal assistant turn. */
    fun applyTopicSuggestion(
        assistantId: String,
        suggestion: AssistantSuggestionWire,
    ): Boolean {
        val current = _state.value
        if (current.isStreaming) return false
        val item =
            current.items.firstOrNull { it is AskNostosItem.Assistant && it.id == assistantId }
                as? AskNostosItem.Assistant ?: return false
        val key = suggestionKey(suggestion)
        if (item.suggestions.none { suggestionKey(it) == key }) return false
        if (suggestion.kind != SUGGESTION_KIND_TOPIC) return false
        val value = suggestion.value?.trim().orEmpty()
        val noteId = suggestion.noteId?.trim().orEmpty()
        if (value.isEmpty() || noteId.isEmpty()) return false
        if (current.context.brainReviewNoteId != noteId) {
            updateSuggestionOutcome(
                assistantId = assistantId,
                outcome =
                    AskSuggestionOutcome(
                        key = key,
                        status = AskSuggestionStatus.Failed,
                        label = suggestion.label,
                        contextMissing = true,
                    ),
            )
            return false
        }
        updateSuggestionOutcome(
            assistantId = assistantId,
            outcome =
                AskSuggestionOutcome(
                    key = key,
                    status = AskSuggestionStatus.Busy,
                    label = suggestion.label,
                ),
        )
        pendingSuggestion = null
        val message = "Link note $noteId to the existing topic “${suggestion.label}” (ID $value)."
        val started = startTurn(text = message)
        if (!started) {
            updateSuggestionOutcome(
                assistantId = assistantId,
                outcome =
                    AskSuggestionOutcome(
                        key = key,
                        status = AskSuggestionStatus.Failed,
                        label = suggestion.label,
                        kind = AskNostosErrorKind.Unavailable,
                    ),
            )
            return false
        }
        val turnId = _state.value.activeTurnId.orEmpty()
        pendingSuggestion =
            PendingSuggestionApply(
                originAssistantId = assistantId,
                key = key,
                label = suggestion.label,
                noteId = noteId,
                turnId = turnId,
            )
        return true
    }

    /** "None of these": leaves the note unlinked and clears the suggestion cards. */
    fun dismissSuggestions(assistantId: String) {
        val item =
            _state.value.items.firstOrNull { it is AskNostosItem.Assistant && it.id == assistantId }
                as? AskNostosItem.Assistant ?: return
        if (item.suggestionOutcome?.status == AskSuggestionStatus.Busy) return
        if (pendingSuggestion?.originAssistantId == assistantId) pendingSuggestion = null
        _state.update { current ->
            current.copy(
                items =
                    current.items.map { entry ->
                        if (entry is AskNostosItem.Assistant && entry.id == assistantId) {
                            entry.copy(suggestions = emptyList(), suggestionOutcome = null)
                        } else {
                            entry
                        }
                    },
            )
        }
    }

    private fun updateSuggestionOutcome(
        assistantId: String,
        outcome: AskSuggestionOutcome,
    ) {
        _state.update { current ->
            current.copy(
                items =
                    current.items.map { item ->
                        if (item is AskNostosItem.Assistant && item.id == assistantId) {
                            item.copy(suggestionOutcome = outcome)
                        } else {
                            item
                        }
                    },
            )
        }
    }

    private fun settlePendingSuggestion(
        attempt: Attempt,
        success: Boolean,
        kind: AskNostosErrorKind? = null,
        serverMessage: String? = null,
    ) {
        val pending = pendingSuggestion?.takeIf { it.turnId == attempt.turnId } ?: return
        if (success) {
            pendingSuggestion = null
            _state.update { current ->
                current.copy(
                    items =
                        current.items.map { item ->
                            if (item is AskNostosItem.Assistant && item.id == pending.originAssistantId) {
                                item.copy(
                                    suggestions = item.suggestions.filterNot { it.noteId == pending.noteId },
                                    suggestionOutcome =
                                        AskSuggestionOutcome(
                                            key = pending.key,
                                            status = AskSuggestionStatus.Done,
                                            label = pending.label,
                                        ),
                                )
                            } else {
                                item
                            }
                        },
                )
            }
        } else {
            updateSuggestionOutcome(
                assistantId = pending.originAssistantId,
                outcome =
                    AskSuggestionOutcome(
                        key = pending.key,
                        status = AskSuggestionStatus.Failed,
                        label = pending.label,
                        kind = kind,
                        serverMessage = serverMessage,
                    ),
            )
        }
    }

    private fun suggestionKey(suggestion: AssistantSuggestionWire): String =
        suggestion.value?.takeIf { it.isNotBlank() } ?: suggestion.label

    /** Stops the in-flight turn locally and asks the server to stop too. */
    fun stopTurn() {
        val current = _state.value
        val turnId = current.activeTurnId ?: return
        val conversationId = current.conversationId
        val stoppedAttempt = lastAttempt?.takeIf { it.turnId == turnId }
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
        if (stoppedAttempt != null && pendingSuggestion?.turnId == turnId) {
            settlePendingSuggestion(
                attempt = stoppedAttempt,
                success = false,
                kind = AskNostosErrorKind.Other,
            )
            pendingSuggestion = null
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
        cancelVoice()
        cancelTranscriptAutoSend()
        pendingSuggestion = null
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
                draft = "",
                voiceError = null,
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
        const val MAX_RECORDING_SECONDS = 300
        const val TRANSCRIPT_AUTO_SEND_DELAY_MILLIS = 2_000L
        private const val SUGGESTION_KIND_TOPIC = "topic"
        private const val CAPABILITY_LINK_EXISTING_TOPIC = "notes_link_existing_topic"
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
                        availabilityCheck = { container.assistantRepository.checkStatus() },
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
                        voiceRecorder = container.voiceRecorder,
                        transcribeAudio = { audio ->
                            container.assistantRepository
                                .transcribe(audio.bytes, audio.fileName, audio.contentType)
                                .text
                        },
                        voiceFeatureFlow =
                            container.serverFeatures
                                .observeSupports(page.nostos.shared.repository.ServerFeatures.ASSISTANT_VOICE),
                        isOnline = {
                            page.nostos.app.data.NetworkStatus
                                .isOnline(container.applicationContext)
                        },
                    ) as T
                }
            }
    }
}
