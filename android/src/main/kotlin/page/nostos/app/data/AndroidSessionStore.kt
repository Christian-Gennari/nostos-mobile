package page.nostos.app.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import page.nostos.shared.auth.AccountState
import page.nostos.shared.auth.Session
import page.nostos.shared.auth.SessionStore

/**
 * The paired server session in private SharedPreferences. It never holds a
 * token; the token lives encrypted in [AndroidTokenStore].
 */
class AndroidSessionStore(
    context: Context,
) : SessionStore {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val mutableState = MutableStateFlow(read())
    override val state: StateFlow<Session?> = mutableState.asStateFlow()

    override suspend fun load(): Session? = mutableState.value

    override suspend fun save(session: Session) {
        prefs.edit {
            putString(KEY_ORIGIN, session.origin)
            putString(KEY_DEVICE_NAME, session.deviceName)
            putString(KEY_ACCOUNT_STATE, session.accountState.name)
            putString(KEY_ACCOUNT_ID, session.accountId)
        }
        mutableState.value = session
    }

    override suspend fun setAccountState(state: AccountState) {
        val current = mutableState.value ?: return
        save(current.copy(accountState = state))
    }

    override suspend fun clear() {
        prefs.edit { clear() }
        mutableState.value = null
    }

    private fun read(): Session? {
        val origin = prefs.getString(KEY_ORIGIN, null)?.takeIf { it.isNotBlank() } ?: return null
        val state =
            runCatching {
                AccountState.valueOf(prefs.getString(KEY_ACCOUNT_STATE, null) ?: AccountState.SignedIn.name)
            }.getOrDefault(AccountState.SignedIn)
        return Session(
            origin = origin,
            deviceName = prefs.getString(KEY_DEVICE_NAME, null),
            accountState = state,
            accountId = prefs.getString(KEY_ACCOUNT_ID, null)?.takeIf { it.isNotBlank() },
        )
    }

    private companion object {
        const val PREFS_NAME = "nostos_session"
        const val KEY_ORIGIN = "origin"
        const val KEY_DEVICE_NAME = "device_name"
        const val KEY_ACCOUNT_STATE = "account_state"
        const val KEY_ACCOUNT_ID = "account_id"
    }
}
