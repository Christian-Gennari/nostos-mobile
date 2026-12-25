package page.nostos.shared.support

import androidx.room.Room
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import page.nostos.shared.auth.AccountState
import page.nostos.shared.auth.InMemorySessionStore
import page.nostos.shared.auth.InMemoryTokenStore
import page.nostos.shared.auth.Session
import page.nostos.shared.protocol.NostosApi
import page.nostos.shared.repository.AnnotationRepository
import page.nostos.shared.repository.BookEditRepository
import page.nostos.shared.repository.LibraryRepository
import page.nostos.shared.repository.OpenBooks
import page.nostos.shared.repository.ProgressRepository
import page.nostos.shared.repository.SearchRepository
import page.nostos.shared.repository.ServerFeatures
import page.nostos.shared.repository.TopicRepository
import page.nostos.shared.store.NostosDatabase
import page.nostos.shared.store.configureNostosDatabase
import page.nostos.shared.sync.SyncEngine
import page.nostos.shared.util.LocalClock
import kotlin.random.Random

/** A clock tests move by hand; the fake server and devices read the same one. */
class MutableClock(
    var millis: Long = 1_790_000_000_000L,
) : LocalClock {
    override fun nowMillis(): Long = millis

    fun advance(millis: Long) {
        this.millis += millis
    }
}

/** A clock offset from the shared clock, to simulate a wrong phone clock. */
class SkewedClock(
    private val base: LocalClock,
    val skewMillis: Long,
) : LocalClock {
    override fun nowMillis(): Long = base.nowMillis() + skewMillis
}

fun newInMemoryDatabase(): NostosDatabase =
    Room
        .inMemoryDatabaseBuilder<NostosDatabase>()
        .configureNostosDatabase()
        .build()

/**
 * One phone: its database, token, API client, sync engine and repositories.
 */
class TestDevice(
    val name: String,
    val database: NostosDatabase,
    val tokenStore: InMemoryTokenStore,
    val sessionStore: InMemorySessionStore,
    val api: NostosApi,
    val engine: SyncEngine,
    val clock: LocalClock,
    val openBooks: OpenBooks,
) {
    val library = LibraryRepository(database)
    val bookEdit = BookEditRepository(database, clock, apiProvider = { api }, openBooks = openBooks)
    val serverFeatures = ServerFeatures(database)
    val annotations = AnnotationRepository(database, clock)
    val topics = TopicRepository(database, clock)
    val progress = ProgressRepository(database, clock, openBooks)
    val search = SearchRepository(database)

    fun close() {
        api.close()
        database.close()
    }
}

fun createTestDevice(
    server: FakeNostosServer,
    sharedClock: LocalClock,
    name: String = "Phone",
    localClock: LocalClock = sharedClock,
    token: String = server.issueToken(),
    clientRandom: Random = Random(42),
    scope: CoroutineScope? = null,
    sleeper: (suspend (Long) -> Unit)? = null,
    accountId: String? = null,
    captureSourceFor: suspend (String) -> String? = { null },
    pendingBookLocalIds: suspend () -> Set<String> = { emptySet() },
    database: NostosDatabase = newInMemoryDatabase(),
): TestDevice {
    val tokenStore = InMemoryTokenStore(token)
    val sessionStore =
        InMemorySessionStore(
            Session(
                origin = "https://nostos.test",
                deviceName = name,
                accountState = AccountState.SignedIn,
                accountId = accountId,
            ),
        )
    val openBooks = OpenBooks()
    val api =
        NostosApi(
            baseUrl = "https://nostos.test",
            engine = server.createEngine(),
            tokenProvider = { tokenStore.load() },
            clock = localClock,
        )
    val engine =
        SyncEngine(
            db = database,
            api = api,
            tokenStore = tokenStore,
            sessionStore = sessionStore,
            clock = localClock,
            random = clientRandom,
            scope = scope,
            sleeper = sleeper ?: { delay(it) },
            openBooks = openBooks,
            accountId = accountId,
            captureSourceFor = captureSourceFor,
            pendingBookLocalIds = pendingBookLocalIds,
        )
    return TestDevice(name, database, tokenStore, sessionStore, api, engine, localClock, openBooks)
}

/** Starts pairing and approves it on the fake server, returning the pair id and token. */
suspend fun pairDevice(
    server: FakeNostosServer,
    api: NostosApi,
    deviceName: String = "Pixel",
): Pair<String, String> {
    val started = api.startPairing(deviceName, "a".repeat(64))
    val token = server.approvePairing(started.pairId)
    val polled = api.pollPairing(started.pairId)
    require(polled.status == "approved") { "pairing was not approved" }
    require(polled.token == token) { "polled token differs" }
    return started.pairId to token
}
