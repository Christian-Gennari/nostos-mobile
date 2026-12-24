package page.nostos.app.ui.screens.connect

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import page.nostos.app.ReconnectReason
import page.nostos.app.data.NOSTOS_CLOUD_ORIGIN
import page.nostos.app.data.PairingGateway
import page.nostos.app.data.ServerCheck
import page.nostos.shared.protocol.NostosError
import page.nostos.shared.server.ServerAddressError

enum class ConnectTarget {
    Cloud,
    OwnServer,
}

/** One immutable state for the Connect screen. */
data class ConnectUiState(
    val ownServerOpen: Boolean = false,
    val address: String = "",
    val checking: Boolean = false,
    val checkingTarget: ConnectTarget? = null,
    val addressError: ServerAddressError? = null,
    val serverError: NostosError? = null,
    val httpWarning: ServerCheck.Ready? = null,
    val removeDataPrompt: ServerCheck.Ready? = null,
    val notice: ReconnectReason? = null,
)

sealed interface ConnectEvent {
    data class OpenPairing(
        val originUrl: String,
        val httpOnly: Boolean,
        val replaceLocalData: Boolean,
    ) : ConnectEvent
}

/**
 * Connect flow: cloud or own address, capabilities check before any pairing
 * request, HTTP warning for a private address, and the different-server
 * local-data confirmation.
 */
class ConnectViewModel(
    private val gateway: PairingGateway,
    private val savedState: SavedStateHandle,
    private val currentSessionOrigin: () -> String?,
    private val noticeProvider: () -> ReconnectReason? = { null },
) : ViewModel() {
    private val mutableState =
        MutableStateFlow(
            ConnectUiState(
                ownServerOpen = savedState[KEY_OWN_SERVER] ?: false,
                address = savedState[KEY_ADDRESS] ?: "",
                notice = noticeProvider(),
            ),
        )
    val state: StateFlow<ConnectUiState> = mutableState.asStateFlow()

    private val mutableEvents = MutableSharedFlow<ConnectEvent>(extraBufferCapacity = 1)
    val events: SharedFlow<ConnectEvent> = mutableEvents.asSharedFlow()

    fun connectCloud() {
        if (mutableState.value.checking) return
        checkAndRoute(NOSTOS_CLOUD_ORIGIN, ConnectTarget.Cloud)
    }

    fun toggleOwnServer() {
        val open = !mutableState.value.ownServerOpen
        mutableState.update { it.copy(ownServerOpen = open) }
        savedState[KEY_OWN_SERVER] = open
    }

    fun updateAddress(value: String) {
        mutableState.update { it.copy(address = value, addressError = null, serverError = null) }
        savedState[KEY_ADDRESS] = value
    }

    fun submitAddress() {
        if (mutableState.value.checking) return
        checkAndRoute(mutableState.value.address, ConnectTarget.OwnServer)
    }

    fun confirmHttp() {
        val check = mutableState.value.httpWarning ?: return
        mutableState.update { it.copy(httpWarning = null) }
        routeAfterReady(check)
    }

    fun cancelHttp() {
        mutableState.update { it.copy(httpWarning = null) }
    }

    fun confirmRemoveData() {
        val check = mutableState.value.removeDataPrompt ?: return
        mutableState.update { it.copy(removeDataPrompt = null) }
        mutableEvents.tryEmit(
            ConnectEvent.OpenPairing(
                originUrl = check.originUrl,
                httpOnly = check.httpOnly,
                replaceLocalData = true,
            ),
        )
    }

    fun cancelRemoveData() {
        mutableState.update { it.copy(removeDataPrompt = null) }
    }

    private fun checkAndRoute(
        input: String,
        target: ConnectTarget,
    ) {
        mutableState.update {
            it.copy(
                checking = true,
                checkingTarget = target,
                addressError = null,
                serverError = null,
                httpWarning = null,
                removeDataPrompt = null,
            )
        }
        viewModelScope.launch {
            val result =
                try {
                    gateway.checkServer(input)
                } catch (error: NostosError) {
                    ServerCheck.Failed(error)
                } catch (error: Throwable) {
                    ServerCheck.Failed(NostosError.LocalFailure(error))
                }
            when (result) {
                is ServerCheck.InvalidAddress -> {
                    mutableState.update {
                        it.copy(checking = false, checkingTarget = null, addressError = result.error)
                    }
                }

                is ServerCheck.Failed -> {
                    mutableState.update {
                        it.copy(checking = false, checkingTarget = null, serverError = result.error)
                    }
                }

                is ServerCheck.Ready -> {
                    mutableState.update {
                        it.copy(
                            checking = false,
                            checkingTarget = null,
                            httpWarning = result.takeIf { ready -> ready.httpOnly },
                        )
                    }
                    if (!result.httpOnly) routeAfterReady(result)
                }
            }
        }
    }

    private fun routeAfterReady(check: ServerCheck.Ready) {
        val previous = currentSessionOrigin()?.trimEnd('/')
        if (previous != null && previous != check.originUrl.trimEnd('/')) {
            mutableState.update { it.copy(removeDataPrompt = check) }
            return
        }
        mutableEvents.tryEmit(
            ConnectEvent.OpenPairing(
                originUrl = check.originUrl,
                httpOnly = check.httpOnly,
                replaceLocalData = false,
            ),
        )
    }

    private companion object {
        const val KEY_OWN_SERVER = "connect_own_server"
        const val KEY_ADDRESS = "connect_address"
    }
}
