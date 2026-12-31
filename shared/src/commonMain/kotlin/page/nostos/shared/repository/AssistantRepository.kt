package page.nostos.shared.repository

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import page.nostos.shared.auth.AccountState
import page.nostos.shared.auth.SessionStore
import page.nostos.shared.auth.TokenStore
import page.nostos.shared.protocol.AssistantChangesetActionResponseWire
import page.nostos.shared.protocol.AssistantChangesetApplyRequestWire
import page.nostos.shared.protocol.AssistantTranscriptionResponseWire
import page.nostos.shared.protocol.AssistantTurnCancelWire
import page.nostos.shared.protocol.AssistantTurnEventWire
import page.nostos.shared.protocol.AssistantTurnRequestWire
import page.nostos.shared.protocol.NostosApi
import page.nostos.shared.protocol.NostosError
import page.nostos.shared.protocol.PageCaptureRequestWire
import page.nostos.shared.protocol.PageCaptureResponseWire

/** What the app knows about the server's Ask Nostos support. */
enum class AssistantAvailability {
    Available,
    Unavailable,
    Offline,
}

/** The assistant status answer: whether Ask works and whether voice input works. */
data class AssistantStatus(
    val availability: AssistantAvailability,
    val voiceAvailable: Boolean = false,
)

/**
 * Ask Nostos over the paired phone protocol. Resolves the current paired
 * account and bearer token before any request, and treats a missing assistant
 * route (404/405) as an unsupported server instead of a hard failure.
 */
class AssistantRepository(
    private val apiProvider: () -> NostosApi?,
    private val sessionStore: SessionStore,
    private val tokenStore: TokenStore,
) {
    /**
     * Checks whether the paired server can run the assistant and whether it
     * can transcribe voice notes. A server without `/mobile/v1/assistant/status`
     * answers 404/405 and is reported as [AssistantAvailability.Unavailable].
     */
    suspend fun checkStatus(): AssistantStatus {
        val unavailable = AssistantStatus(AssistantAvailability.Unavailable)
        val offline = AssistantStatus(AssistantAvailability.Offline)
        val session = sessionStore.load() ?: return unavailable
        if (session.accountState != AccountState.SignedIn) return unavailable
        if (tokenStore.load().isNullOrBlank()) return unavailable
        val api = apiProvider() ?: return unavailable
        return try {
            val status = api.assistantStatus()
            AssistantStatus(
                availability = if (status.available) AssistantAvailability.Available else AssistantAvailability.Unavailable,
                voiceAvailable = status.voiceAvailable,
            )
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: NostosError.ServerError) {
            if (error.status == 404 || error.status == 405) {
                unavailable
            } else {
                offline
            }
        } catch (_: NostosError.Unauthorised) {
            unavailable
        } catch (_: NostosError.Forbidden) {
            unavailable
        } catch (_: NostosError) {
            offline
        }
    }

    /** Whether the paired server can run the assistant. */
    suspend fun checkAvailability(): AssistantAvailability = checkStatus().availability

    /** Uploads one recorded clip for transcription and returns the server's text. */
    suspend fun transcribe(
        audio: ByteArray,
        fileName: String,
        contentType: String,
    ): AssistantTranscriptionResponseWire = requireApi().transcribeAssistantAudio(audio, fileName, contentType)

    /** Asks the server to find and save the passage on a photographed page. */
    suspend fun capturePage(
        bookId: String,
        request: PageCaptureRequestWire,
    ): PageCaptureResponseWire = requireApi().capturePage(bookId, request)

    /** Streams one assistant turn as ordered NDJSON events. */
    fun streamTurn(request: AssistantTurnRequestWire): Flow<AssistantTurnEventWire> =
        flow {
            val api = requireApi()
            emitAll(api.streamAssistantTurn(request))
        }

    /** Stops one in-flight assistant turn. */
    suspend fun cancelTurn(
        conversationId: String,
        turnId: String,
    ): AssistantTurnCancelWire = requireApi().cancelAssistantTurn(conversationId, turnId)

    /** Applies a reviewed changeset. */
    suspend fun applyChangeset(
        changesetId: String,
        request: AssistantChangesetApplyRequestWire,
    ): AssistantChangesetActionResponseWire = requireApi().applyAssistantChangeset(changesetId, request)

    /** Sets a review changeset aside. */
    suspend fun discardChangeset(
        changesetId: String,
        actionToken: String,
    ): AssistantChangesetActionResponseWire = requireApi().discardAssistantChangeset(changesetId, actionToken)

    /** Undoes an applied changeset. */
    suspend fun undoChangeset(
        changesetId: String,
        actionToken: String,
    ): AssistantChangesetActionResponseWire = requireApi().undoAssistantChangeset(changesetId, actionToken)

    private suspend fun requireApi(): NostosApi {
        val session = sessionStore.load() ?: throw NostosError.Unauthorised
        if (session.accountState != AccountState.SignedIn) throw NostosError.Unauthorised
        if (tokenStore.load().isNullOrBlank()) throw NostosError.Unauthorised
        return apiProvider() ?: throw NostosError.Offline()
    }
}
