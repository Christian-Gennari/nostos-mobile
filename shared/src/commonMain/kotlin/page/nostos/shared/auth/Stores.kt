package page.nostos.shared.auth

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Whether the paired account may talk to the server. */
enum class AccountState {
    SignedIn,

    /** The server refused the token (401); local data and outbox are kept. */
    SignedOutByServer,
}

/** What the app knows about the paired server; never a token. */
data class Session(
    val origin: String,
    val deviceName: String? = null,
    val accountState: AccountState = AccountState.SignedIn,
    /** The opaque account id from `/mobile/v1/account`, once known. */
    val accountId: String? = null,
)

/**
 * The paired server session. The Android version lives with pairing; the
 * in-memory version is for tests.
 */
interface SessionStore {
    /** The current session as a flow, for screens that follow pairing state. */
    val state: StateFlow<Session?>

    /** The current session, or null before pairing. */
    suspend fun load(): Session?

    /** Saves a new session, for example after pairing succeeds. */
    suspend fun save(session: Session)

    /** Changes only the account state. */
    suspend fun setAccountState(state: AccountState)

    /** Forgets the session (unpair). */
    suspend fun clear()
}

/**
 * The device token from pairing. The Android version encrypts it with a
 * Keystore key and keeps it out of backups; the in-memory version is for tests.
 */
interface TokenStore {
    /** The token, or null when not paired. */
    suspend fun load(): String?

    /** Saves the token. */
    suspend fun save(token: String)

    /** Deletes the token. */
    suspend fun clear()
}

/** An in-memory [SessionStore] for tests. */
class InMemorySessionStore(
    initial: Session? = null,
) : SessionStore {
    private val mutex = Mutex()
    private val mutableState = MutableStateFlow(initial)
    override val state: StateFlow<Session?> = mutableState.asStateFlow()

    override suspend fun load(): Session? = mutableState.value

    override suspend fun save(session: Session) {
        mutex.withLock {
            mutableState.value = session
        }
    }

    override suspend fun setAccountState(state: AccountState) {
        mutex.withLock {
            mutableState.value = mutableState.value?.copy(accountState = state)
        }
    }

    override suspend fun clear() {
        mutex.withLock { mutableState.value = null }
    }
}

/** An in-memory [TokenStore] for tests. */
class InMemoryTokenStore(
    initial: String? = null,
) : TokenStore {
    private val mutex = Mutex()
    private var token: String? = initial

    override suspend fun load(): String? = mutex.withLock { token }

    override suspend fun save(token: String) {
        mutex.withLock { this.token = token }
    }

    override suspend fun clear() {
        mutex.withLock { token = null }
    }
}
