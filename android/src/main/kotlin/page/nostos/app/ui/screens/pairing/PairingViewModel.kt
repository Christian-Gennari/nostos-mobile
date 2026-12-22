package page.nostos.app.ui.screens.pairing

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import page.nostos.app.data.DeviceNameProvider
import page.nostos.app.data.PairingGateway
import page.nostos.app.data.pairingPageUrl
import page.nostos.shared.auth.Session
import page.nostos.shared.protocol.NostosError

enum class PairingPhase {
    Ready,
    Starting,
    Waiting,
    VerifyingAccount,
    AnotherAccount,
    AccountError,
    Expired,
    Denied,
    Approved,
}

enum class DeviceNameProblem {
    Empty,
    TooLong,
}

/** One immutable state for the Pairing screen. */
data class PairingUiState(
    val originUrl: String = "",
    val shortAddress: String = "",
    val httpOnly: Boolean = false,
    val deviceName: String = "",
    val phase: PairingPhase = PairingPhase.Ready,
    val code: String? = null,
    val startError: NostosError? = null,
    val pollError: NostosError? = null,
    val accountError: NostosError? = null,
    val unsentChanges: Int = 0,
    val deviceNameProblem: DeviceNameProblem? = null,
    val showOtherDevice: Boolean = false,
)

sealed interface PairingEvent {
    data class OpenPage(
        val url: String,
    ) : PairingEvent

    data object Approved : PairingEvent
}

/**
 * The pairing flow: device name and real key on `pair/start`, code shown
 * large, the page opened in the browser, polling at the server's pace and
 * also immediately when the app returns or `nostos://paired` arrives.
 * A return link only asks for a poll; it never pairs by itself.
 */
class PairingViewModel(
    private val gateway: PairingGateway,
    private val savedState: SavedStateHandle,
    private val deviceNameProvider: DeviceNameProvider,
    private val completePairing: suspend (
        originUrl: String,
        deviceName: String,
        token: String,
        replaceLocalData: Boolean,
        accountId: String?,
    ) -> Unit,
    returnEvents: Flow<Boolean>,
    private val storedSession: suspend () -> Session? = { null },
    private val pendingChanges: suspend () -> Int = { 0 },
    private val pollIntervalMillis: Long = DEFAULT_POLL_INTERVAL_MILLIS,
) : ViewModel() {
    private val originUrl: String = savedState[KEY_ORIGIN] ?: ""
    private val httpOnly: Boolean = savedState[KEY_HTTP_ONLY] ?: false
    private val replaceLocalData: Boolean = savedState[KEY_REPLACE_LOCAL] ?: false

    private val mutableState =
        MutableStateFlow(
            PairingUiState(
                originUrl = originUrl,
                shortAddress = shortAddressFor(originUrl),
                httpOnly = httpOnly,
                deviceName = savedState[KEY_DEVICE_NAME] ?: deviceNameProvider.deviceName(),
                phase = savedPhase(),
                code = savedState[KEY_CODE],
                showOtherDevice = savedState[KEY_SHOW_OTHER] ?: false,
            ),
        )
    val state: StateFlow<PairingUiState> = mutableState.asStateFlow()

    private val mutableEvents = MutableSharedFlow<PairingEvent>(extraBufferCapacity = 2)
    val events: SharedFlow<PairingEvent> = mutableEvents.asSharedFlow()

    private val wakeChannel = Channel<Unit>(capacity = Channel.CONFLATED)
    private var polling = false
    private var pollJob: Job? = null

    /** The approved token stays only in this ViewModel's memory until saved. */
    private var pendingApprovedToken: String? = null
    private var pendingApprovedAccountId: String? = null
    private var completing = false

    init {
        viewModelScope.launch {
            returnEvents.collect { denied -> onAppReturned(denied) }
        }
        val pairId = savedState.get<String>(KEY_PAIR_ID)
        if (mutableState.value.phase == PairingPhase.Waiting && !pairId.isNullOrBlank()) {
            beginPolling(pairId)
        }
    }

    fun updateDeviceName(value: String) {
        mutableState.update {
            it.copy(deviceName = value, deviceNameProblem = null, startError = null)
        }
        savedState[KEY_DEVICE_NAME] = value
    }

    fun toggleOtherDevice() {
        val show = !mutableState.value.showOtherDevice
        mutableState.update { it.copy(showOtherDevice = show) }
        savedState[KEY_SHOW_OTHER] = show
    }

    fun openPageAgain() {
        val code = mutableState.value.code ?: return
        if (code.isBlank()) return
        mutableEvents.tryEmit(PairingEvent.OpenPage(pairingPageUrl(originUrl, code)))
    }

    fun startPairing() {
        val current = mutableState.value
        if (current.phase == PairingPhase.Starting || current.phase == PairingPhase.Approved) return
        val name = current.deviceName.trim()
        val nameProblem =
            when {
                name.isEmpty() -> DeviceNameProblem.Empty
                name.length > MAX_DEVICE_NAME_LENGTH -> DeviceNameProblem.TooLong
                else -> null
            }
        if (nameProblem != null) {
            mutableState.update { it.copy(deviceNameProblem = nameProblem) }
            return
        }
        stopPolling()
        while (wakeChannel.tryReceive().isSuccess) {
            // Drain stale poll wakeups from a previous pair attempt.
        }
        pendingApprovedToken = null
        pendingApprovedAccountId = null
        completing = false
        savedState.remove<String>(KEY_PAIR_ID)
        savedState.remove<String>(KEY_CODE)
        mutableState.update {
            it.copy(
                phase = PairingPhase.Starting,
                code = null,
                startError = null,
                pollError = null,
                accountError = null,
                unsentChanges = 0,
                deviceNameProblem = null,
                showOtherDevice = false,
            )
        }
        savePhase(PairingPhase.Starting)
        viewModelScope.launch {
            try {
                val publicKey = gateway.pairingPublicKey()
                val started = gateway.startPairing(originUrl, name, publicKey)
                if (started.pairId.isBlank() || started.code.isBlank()) {
                    throw NostosError.MalformedAnswer()
                }
                savedState[KEY_PAIR_ID] = started.pairId
                savedState[KEY_CODE] = started.code
                savePhase(PairingPhase.Waiting)
                mutableState.update {
                    it.copy(
                        phase = PairingPhase.Waiting,
                        code = started.code,
                        startError = null,
                        pollError = null,
                    )
                }
                mutableEvents.emit(PairingEvent.OpenPage(pairingPageUrl(originUrl, started.code)))
                beginPolling(started.pairId)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: NostosError) {
                failStart(error)
            } catch (error: Throwable) {
                failStart(NostosError.LocalFailure(error))
            }
        }
    }

    /** Called when the activity comes back to the foreground. */
    fun onHostResumed() {
        requestImmediatePoll()
    }

    /** "Check again" while waiting: asks for a poll now. */
    fun checkNow() {
        onHostResumed()
    }

    /** A `nostos://paired` link or app return. It only polls or shows denied. */
    fun onAppReturned(denied: Boolean) {
        if (mutableState.value.phase != PairingPhase.Waiting) return
        if (denied) {
            stopPolling()
            finishTerminal(PairingPhase.Denied)
        } else {
            requestImmediatePoll()
        }
    }

    private fun requestImmediatePoll() {
        val current = mutableState.value
        if (current.phase != PairingPhase.Waiting) return
        // During a server Retry-After wait the poll is not woken early.
        if (current.pollError is NostosError.RateLimited) return
        wakeChannel.trySend(Unit)
    }

    private fun beginPolling(pairId: String) {
        pollJob?.cancel()
        polling = true
        pollJob =
            viewModelScope.launch {
                pollLoop(pairId)
            }
    }

    private fun stopPolling() {
        polling = false
        pollJob?.cancel()
        pollJob = null
    }

    private suspend fun pollLoop(pairId: String) {
        var waitMillis = pollIntervalMillis
        while (polling && currentCoroutineContext().isActive) {
            val current = mutableState.value
            if (current.phase != PairingPhase.Waiting) return
            if (!waitForNextPoll(waitMillis, wakeable = current.pollError !is NostosError.RateLimited)) {
                return
            }
            val stateNow = mutableState.value
            if (stateNow.phase != PairingPhase.Waiting || !polling) return
            if (savedState.get<String>(KEY_PAIR_ID) != pairId) return

            val answer =
                try {
                    gateway.pollPairing(originUrl, pairId)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: NostosError) {
                    mutableState.update { it.copy(pollError = error) }
                    waitMillis = pollWaitFor(error)
                    continue
                } catch (error: Throwable) {
                    val local = NostosError.LocalFailure(error)
                    mutableState.update { it.copy(pollError = local) }
                    waitMillis = pollIntervalMillis
                    continue
                }

            if (mutableState.value.phase != PairingPhase.Waiting || !polling) return
            when (answer.status.trim().lowercase()) {
                "approved" -> {
                    val token = answer.token
                    if (token.isNullOrBlank()) {
                        mutableState.update { it.copy(pollError = NostosError.MalformedAnswer()) }
                        waitMillis = pollIntervalMillis
                    } else {
                        handleApproved(token)
                        return
                    }
                }

                "expired" -> {
                    polling = false
                    finishTerminal(PairingPhase.Expired)
                    return
                }

                "denied" -> {
                    polling = false
                    finishTerminal(PairingPhase.Denied)
                    return
                }

                "pending" -> {
                    mutableState.update { it.copy(pollError = null) }
                    waitMillis = pollIntervalMillis
                }

                else -> {
                    mutableState.update { it.copy(pollError = NostosError.MalformedAnswer()) }
                    waitMillis = pollIntervalMillis
                }
            }
        }
    }

    private suspend fun waitForNextPoll(
        waitMillis: Long,
        wakeable: Boolean,
    ): Boolean {
        if (!wakeable) {
            delay(waitMillis)
            return polling && mutableState.value.phase == PairingPhase.Waiting
        }
        withTimeoutOrNull(waitMillis) {
            wakeChannel.receive()
        }
        return polling && mutableState.value.phase == PairingPhase.Waiting
    }

    private fun pollWaitFor(error: NostosError): Long =
        when (error) {
            is NostosError.RateLimited -> {
                val seconds = error.retryAfterSeconds
                if (seconds != null && seconds > 0) {
                    seconds * 1_000L
                } else {
                    pollIntervalMillis
                }
            }

            else -> {
                pollIntervalMillis
            }
        }

    private suspend fun handleApproved(token: String) {
        polling = false
        pendingApprovedToken = token
        pendingApprovedAccountId = null
        mutableState.update {
            it.copy(
                phase = PairingPhase.VerifyingAccount,
                pollError = null,
                accountError = null,
                unsentChanges = 0,
            )
        }
        verifyAccountAndComplete()
    }

    /** "Try again" after a network error while reading the account id. */
    fun retryAccountCheck() {
        if (mutableState.value.phase != PairingPhase.AccountError) return
        if (pendingApprovedToken == null) return
        mutableState.update { it.copy(phase = PairingPhase.VerifyingAccount, accountError = null) }
        viewModelScope.launch {
            try {
                verifyAccountAndComplete()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: NostosError) {
                failAccountCheck(error)
            } catch (error: Throwable) {
                failAccountCheck(NostosError.LocalFailure(error))
            }
        }
    }

    private suspend fun verifyAccountAndComplete() {
        val token = pendingApprovedToken ?: return
        val previous = storedSession()
        val fetchedId =
            try {
                gateway.accountId(originUrl, token)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: NostosError) {
                failAccountCheck(error)
                return
            } catch (error: Throwable) {
                failAccountCheck(NostosError.LocalFailure(error))
                return
            }
        val sameServer = previous != null && previous.origin.trimEnd('/') == originUrl.trimEnd('/')
        val storedId = previous?.accountId
        when {
            fetchedId == null -> {
                // Server lacks the account feature: keep the rule by address.
                completePending(token, replaceLocalData, accountId = null)
            }

            !sameServer || storedId == null -> {
                // First pairing, another server, or an older session without an id.
                completePending(token, replaceLocalData, accountId = fetchedId)
            }

            storedId == fetchedId -> {
                completePending(token, replaceLocalData, accountId = fetchedId)
            }

            else -> {
                pendingApprovedAccountId = fetchedId
                val pending = runCatching { pendingChanges() }.getOrDefault(0)
                mutableState.update {
                    it.copy(
                        phase = PairingPhase.AnotherAccount,
                        accountError = null,
                        unsentChanges = pending,
                    )
                }
            }
        }
    }

    /** Removes local data after the person confirmed a different account. */
    fun removeDataAndContinue() {
        if (mutableState.value.phase != PairingPhase.AnotherAccount) return
        val token = pendingApprovedToken ?: return
        val id = pendingApprovedAccountId
        mutableState.update { it.copy(phase = PairingPhase.VerifyingAccount, accountError = null) }
        viewModelScope.launch {
            completePending(token, replaceLocalData = true, accountId = id)
        }
    }

    /** Cancels the other-account switch; nothing local or stored changes. */
    fun cancelAnotherAccount() {
        if (mutableState.value.phase != PairingPhase.AnotherAccount) return
        pendingApprovedToken = null
        pendingApprovedAccountId = null
        polling = false
        savedState.remove<String>(KEY_PAIR_ID)
        savedState.remove<String>(KEY_CODE)
        savePhase(PairingPhase.Ready)
        mutableState.update {
            it.copy(
                phase = PairingPhase.Ready,
                code = null,
                pollError = null,
                startError = null,
                accountError = null,
                unsentChanges = 0,
            )
        }
    }

    private suspend fun completePending(
        token: String,
        replaceLocalData: Boolean,
        accountId: String?,
    ) {
        if (completing) return
        completing = true
        try {
            completePairing(
                originUrl,
                mutableState.value.deviceName.trim(),
                token,
                replaceLocalData,
                accountId,
            )
            pendingApprovedToken = null
            pendingApprovedAccountId = null
            savePhase(PairingPhase.Approved)
            mutableState.update {
                it.copy(
                    phase = PairingPhase.Approved,
                    accountError = null,
                    unsentChanges = 0,
                )
            }
            mutableEvents.emit(PairingEvent.Approved)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: NostosError) {
            failStart(error)
        } catch (error: Throwable) {
            failStart(NostosError.LocalFailure(error))
        } finally {
            completing = false
        }
    }

    private fun failAccountCheck(error: NostosError) {
        polling = false
        mutableState.update {
            it.copy(
                phase = PairingPhase.AccountError,
                accountError = error,
            )
        }
    }

    private fun failStart(error: NostosError) {
        polling = false
        pendingApprovedToken = null
        pendingApprovedAccountId = null
        savedState.remove<String>(KEY_PAIR_ID)
        savedState.remove<String>(KEY_CODE)
        savePhase(PairingPhase.Ready)
        mutableState.update {
            it.copy(
                phase = PairingPhase.Ready,
                code = null,
                startError = error,
                pollError = null,
                accountError = null,
                unsentChanges = 0,
            )
        }
    }

    private fun finishTerminal(phase: PairingPhase) {
        polling = false
        savedState.remove<String>(KEY_PAIR_ID)
        savedState.remove<String>(KEY_CODE)
        savePhase(phase)
        mutableState.update {
            it.copy(phase = phase, code = null, pollError = null, startError = null)
        }
    }

    private fun savedPhase(): PairingPhase {
        val stored = savedState.get<String>(KEY_PHASE) ?: return PairingPhase.Ready
        return runCatching { PairingPhase.valueOf(stored) }.getOrDefault(PairingPhase.Ready)
    }

    private fun savePhase(phase: PairingPhase) {
        savedState[KEY_PHASE] = phase.name
    }

    companion object {
        const val DEFAULT_POLL_INTERVAL_MILLIS = 2_000L
        const val MAX_DEVICE_NAME_LENGTH = 80
        const val KEY_ORIGIN = "originUrl"
        const val KEY_HTTP_ONLY = "httpOnly"
        const val KEY_REPLACE_LOCAL = "replaceLocalData"
        private const val KEY_DEVICE_NAME = "pairing_device_name"
        private const val KEY_PHASE = "pairing_phase"
        private const val KEY_PAIR_ID = "pairing_pair_id"
        private const val KEY_CODE = "pairing_code"
        private const val KEY_SHOW_OTHER = "pairing_show_other"

        fun shortAddressFor(originUrl: String): String = originUrl.substringAfter("://", originUrl).trimEnd('/') + "/pair"
    }
}
