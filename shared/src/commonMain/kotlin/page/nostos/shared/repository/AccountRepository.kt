package page.nostos.shared.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import page.nostos.shared.auth.AccountState
import page.nostos.shared.store.AccountStates
import page.nostos.shared.store.NostosDatabase

/** The paired server account stored on the phone; never a token. */
data class AccountInfo(
    val origin: String,
    val deviceName: String?,
    val serverVersion: String,
    val state: AccountState,
    val pairedAtMillis: Long,
    val lastSyncAtMillis: Long?,
    /** The person's name and address; null on a server without accounts. */
    val name: String? = null,
    val email: String? = null,
    /** The plan name as the person reads it, for example "Pro". */
    val planName: String? = null,
)

/**
 * Reads the paired account and what still waits in the outbox from the local
 * database. Settings uses it for "last sync" and pending changes.
 */
class AccountRepository(
    private val db: NostosDatabase,
) {
    fun observeAccount(): Flow<AccountInfo?> =
        db.serverAccountDao().observe().map { account ->
            if (account == null) {
                null
            } else {
                AccountInfo(
                    origin = account.origin,
                    deviceName = account.deviceName,
                    serverVersion = account.serverVersion,
                    state =
                        if (account.state == AccountStates.SIGNED_OUT_BY_SERVER) {
                            AccountState.SignedOutByServer
                        } else {
                            AccountState.SignedIn
                        },
                    pairedAtMillis = account.pairedAtMillis,
                    lastSyncAtMillis = account.lastSyncAtMillis,
                    name = account.profileName,
                    email = account.profileEmail,
                    planName = account.planName,
                )
            }
        }

    /** Number of local changes waiting to be sent. */
    fun observePendingChanges(): Flow<Int> = db.outboxDao().observeCount()
}
