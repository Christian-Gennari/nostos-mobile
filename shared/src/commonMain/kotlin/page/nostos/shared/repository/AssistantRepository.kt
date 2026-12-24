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
import page.nostos.shared.protocol.AssistantTurnCancelWire
import page.nostos.shared.protocol.AssistantTurnEventWire
import page.nostos.shared.protocol.AssistantTurnRequestWire
import page.nostos.shared.protocol.NostosApi
import page.nostos.shared.protocol.NostosError

/** What the app knows about the server's Ask Nostos support. */
enum class AssistantAvailability {
    Available,
    Unavailable,
    Offline,
}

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
     * Checks whether the paired server can run the assistant. A server without
     * `/mobile/v1/assistant/status` answers 404/405 and is reported as
     * [AssistantAvailability.Unavailable].
     */
    suspend fun checkAvailability(): AssistantAvailability {
        val session = sessionStore.load() ?: return AssistantAvailability.Unavailable
        if (session.accountState != AccountState.SignedIn) return AssistantAvailability.Unavailable
        if (tokenStore.load().isNullOrBlank()) return AssistantAvailability.Unavailable
        val api = apiProvider() ?: return AssistantAvailability.Unavailable
        return try {
            val status = api.assistantStatus()
            if (status.available) AssistantAvailability.Available else AssistantAvailability.Unavailable
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: NostosError.ServerError) {
            if (error.status == 404 || error.status == 405) {
                AssistantAvailability.Unavailable
            } else {
                AssistantAvailability.Offline
            }
        } catch (_: NostosError.Unauthorised) {
            AssistantAvailability.Unavailable
        } catch (_: NostosError.Forbidden) {
            AssistantAvailability.Unavailable
        } catch (_: NostosError) {
            AssistantAvailability.Offline
        }
    }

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
