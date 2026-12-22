package page.nostos.app

import android.content.Context
import io.ktor.client.engine.HttpClientEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import page.nostos.app.data.AndroidDeviceNameProvider
import page.nostos.app.data.AndroidPairingKeyManager
import page.nostos.app.data.AndroidSessionStore
import page.nostos.app.data.AndroidTokenStore
import page.nostos.app.data.DeviceNameProvider
import page.nostos.app.data.NetworkPairingGateway
import page.nostos.app.data.NetworkWatcher
import page.nostos.app.data.PairingGateway
import page.nostos.app.data.PairingReturnBus
import page.nostos.app.data.SyncScheduler
import page.nostos.app.data.ThemeStore
import page.nostos.shared.auth.AccountState
import page.nostos.shared.auth.Session
import page.nostos.shared.protocol.NostosApi
import page.nostos.shared.protocol.androidHttpEngine
import page.nostos.shared.repository.AccountRepository
import page.nostos.shared.repository.AnnotationRepository
import page.nostos.shared.repository.LibraryRepository
import page.nostos.shared.repository.OpenBooks
import page.nostos.shared.repository.ProgressRepository
import page.nostos.shared.repository.SearchRepository
import page.nostos.shared.repository.TopicRepository
import page.nostos.shared.store.NostosDatabase
import page.nostos.shared.store.openNostosDatabase
import page.nostos.shared.sync.SyncEngine
import page.nostos.shared.sync.SyncResult
import page.nostos.shared.sync.SyncStatus
import page.nostos.shared.util.LocalClock
import java.io.File

/** Why Home asks the person to connect again. */
enum class ReconnectReason {
    /** The server answered 401 (token revoked or expired). */
    SignedOutByServer,

    /** The encrypted token could not be read (KeyStore key lost or unreadable). */
    KeyUnavailable,
}

/** The app-level destination chosen from the stored session and token. */
sealed interface LaunchState {
    data object Loading : LaunchState

    /** No paired session: the app opens on Connect. */
    data object Connect : LaunchState

    /** A paired session: the app opens on Home; a notice may ask to connect again. */
    data class Home(
        val reconnect: ReconnectReason? = null,
    ) : LaunchState
}

/**
 * The single hand-wired object graph for the app: one application-wide
 * coroutine scope, Room on Android, OkHttp, repositories, sync engine,
 * stores, WorkManager scheduling and network/edit triggers.
 */
@OptIn(FlowPreview::class)
class AppContainer(
    context: Context,
    val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    val sessionStore: AndroidSessionStore = AndroidSessionStore(context),
    val tokenStore: AndroidTokenStore = AndroidTokenStore(context),
    val themeStore: ThemeStore = ThemeStore(context),
    private val pairingKeyManager: AndroidPairingKeyManager = AndroidPairingKeyManager(context),
    private val deviceNameProvider: DeviceNameProvider = AndroidDeviceNameProvider(context),
    private val engineFactory: () -> HttpClientEngine = { androidHttpEngine() },
    private val clock: LocalClock = LocalClock.System,
    private val databaseName: String = DATABASE_NAME,
    private val openDatabase: (Context, String) -> NostosDatabase = { context, name ->
        openNostosDatabase(context, name)
    },
    private val schedulerFactory: (Context) -> SyncScheduler = { SyncScheduler(it) },
    private val networkWatcherFactory: (Context, () -> Unit) -> NetworkWatcher = { c, callback ->
        NetworkWatcher(c, callback)
    },
    gatewayFactory: (() -> HttpClientEngine, LocalClock) -> PairingGateway = { engine, localClock ->
        NetworkPairingGateway(engineFactory = engine, clock = localClock, keySource = pairingKeyManager)
    },
) {
    private val appContext = context.applicationContext
    private val scheduler = schedulerFactory(appContext)
    private val networkWatcher = networkWatcherFactory(appContext) { onNetworkReturned() }

    /** Pairing return links/resumes feed this bus. */
    val pairingReturns = PairingReturnBus()

    val pairingGateway: PairingGateway = gatewayFactory(engineFactory, clock)

    val deviceNames: DeviceNameProvider = deviceNameProvider

    /** The shared open-book registry; the same instance goes to progress and sync. */
    var openBooks: OpenBooks = OpenBooks()
        private set

    private var database: NostosDatabase = openDatabase(appContext, databaseName)

    lateinit var libraryRepository: LibraryRepository
        private set
    lateinit var annotationRepository: AnnotationRepository
        private set
    lateinit var topicRepository: TopicRepository
        private set
    lateinit var progressRepository: ProgressRepository
        private set
    lateinit var searchRepository: SearchRepository
        private set
    lateinit var accountRepository: AccountRepository
        private set

    private var api: NostosApi? = null
    private var engineOrigin: String? = null
    var syncEngine: SyncEngine? = null
        private set

    private var editTriggerJob: Job? = null
    private var statusJob: Job? = null
    private var observersStarted = false
    private var initialized = false
    private var pendingOpenSync = false

    private val mutableLaunchState = MutableStateFlow<LaunchState>(LaunchState.Loading)
    val launchState: StateFlow<LaunchState> = mutableLaunchState.asStateFlow()

    private val mutableSyncStatus = MutableStateFlow(SyncStatus())
    val syncStatus: StateFlow<SyncStatus> = mutableSyncStatus.asStateFlow()

    init {
        bindRepositories()
    }

    /** Called from [NostosApplication] on process start. */
    fun start() {
        scope.launch { initialize() }
    }

    suspend fun initialize() {
        if (initialized) return
        val session = sessionStore.load()
        if (session == null) {
            mutableLaunchState.value = LaunchState.Connect
        } else {
            ensureSyncEngine(session.origin)
            val token = tokenStore.load()
            mutableLaunchState.value = LaunchState.Home(reconnectReason(session, token))
            scheduler.ensureScheduled()
        }
        startObservers()
        initialized = true
        consumePendingOpenSync()
    }

    private fun startObservers() {
        if (observersStarted) return
        observersStarted = true
        networkWatcher.start()
        scope.launch {
            sessionStore.state.collect { session ->
                if (!initialized) return@collect
                val token = if (session == null) null else tokenStore.load()
                mutableLaunchState.value =
                    when {
                        session == null -> {
                            LaunchState.Connect
                        }

                        session.accountState == AccountState.SignedOutByServer -> {
                            LaunchState.Home(ReconnectReason.SignedOutByServer)
                        }

                        token == null -> {
                            LaunchState.Home(ReconnectReason.KeyUnavailable)
                        }

                        else -> {
                            LaunchState.Home(null)
                        }
                    }
            }
        }
    }

    private fun reconnectReason(
        session: Session,
        token: String?,
    ): ReconnectReason? =
        when {
            session.accountState == AccountState.SignedOutByServer -> ReconnectReason.SignedOutByServer
            token == null -> ReconnectReason.KeyUnavailable
            else -> null
        }

    private fun bindRepositories() {
        editTriggerJob?.cancel()
        libraryRepository = LibraryRepository(database)
        annotationRepository = AnnotationRepository(database, clock)
        topicRepository = TopicRepository(database, clock)
        progressRepository = ProgressRepository(database, clock, openBooks)
        searchRepository = SearchRepository(database)
        accountRepository = AccountRepository(database)
        editTriggerJob =
            scope.launch {
                accountRepository
                    .observePendingChanges()
                    .debounce(EDIT_SYNC_DEBOUNCE_MILLIS)
                    .collect { pending ->
                        if (pending > 0) requestSync()
                    }
            }
    }

    private fun ensureSyncEngine(origin: String) {
        val normalised = origin.trimEnd('/')
        if (engineOrigin == normalised && syncEngine != null && api != null) return
        closeGraph()
        val newApi =
            NostosApi(
                baseUrl = normalised,
                engine = engineFactory(),
                tokenProvider = { tokenStore.load() },
                clock = clock,
            )
        val newEngine =
            SyncEngine(
                db = database,
                api = newApi,
                tokenStore = tokenStore,
                sessionStore = sessionStore,
                clock = clock,
                scope = scope,
                openBooks = openBooks,
            )
        api = newApi
        engineOrigin = normalised
        syncEngine = newEngine
        mutableSyncStatus.value = newEngine.status.value
        statusJob =
            scope.launch {
                newEngine.status.collect { status ->
                    mutableSyncStatus.value = status
                }
            }
    }

    private fun closeGraph() {
        statusJob?.cancel()
        statusJob = null
        syncEngine = null
        engineOrigin = null
        api?.close()
        api = null
        mutableSyncStatus.value = SyncStatus()
    }

    /** Requests a sync in the application scope; null when not paired or signed out. */
    fun requestSync(): Job? {
        val home = mutableLaunchState.value as? LaunchState.Home ?: return null
        if (home.reconnect != null) return null
        return syncEngine?.requestSync()
    }

    /** Runs one sync and waits; WorkManager uses this. Null when not paired. */
    suspend fun runWorkerSync(): SyncResult? {
        val home = mutableLaunchState.value as? LaunchState.Home ?: return null
        if (home.reconnect != null) return null
        return syncEngine?.syncNow()
    }

    /** The app came to the foreground: sync once when paired and signed in. */
    fun onAppOpened() {
        pendingOpenSync = true
        consumePendingOpenSync()
    }

    private fun consumePendingOpenSync() {
        if (!pendingOpenSync) return
        val home = mutableLaunchState.value as? LaunchState.Home ?: return
        pendingOpenSync = false
        if (home.reconnect != null) return
        requestSync()
    }

    internal fun onNetworkReturned() {
        val home = mutableLaunchState.value as? LaunchState.Home ?: return
        if (home.reconnect != null) return
        requestSync()
    }

    fun currentSessionOrigin(): String? = sessionStore.state.value?.origin

    fun currentReconnectReason(): ReconnectReason? = (mutableLaunchState.value as? LaunchState.Home)?.reconnect

    /**
     * Saves a finished pairing. Pairing again with the same server keeps the
     * local database, outbox and cached page tags; a different server (or an
     * explicit confirmed replacement) wipes them first. The first sync starts
     * at once.
     */
    suspend fun completePairing(
        originUrl: String,
        deviceName: String,
        token: String,
        replaceLocalData: Boolean,
    ) {
        val normalisedOrigin = originUrl.trimEnd('/')
        val previous = sessionStore.load()
        val differentServer = previous != null && previous.origin.trimEnd('/') != normalisedOrigin
        closeGraph()
        if (replaceLocalData || differentServer) {
            tokenStore.clear()
            clearLocalFiles()
            rebuildDatabase()
        }
        tokenStore.save(token)
        sessionStore.save(
            Session(
                origin = normalisedOrigin,
                deviceName = deviceName.trim(),
                accountState = AccountState.SignedIn,
            ),
        )
        ensureSyncEngine(normalisedOrigin)
        scheduler.ensureScheduled()
        mutableLaunchState.value = LaunchState.Home(null)
        pendingOpenSync = false
        requestSync()
    }

    /**
     * Unpairing deletes the database, files, token and keys, then returns to
     * Connect. WorkManager's periodic sync is cancelled.
     */
    suspend fun unpair() {
        closeGraph()
        scheduler.cancel()
        tokenStore.clear()
        tokenStore.deleteKey()
        pairingKeyManager.deleteKey()
        clearLocalFiles()
        sessionStore.clear()
        closeDatabaseAndDelete()
        database = openDatabase(appContext, databaseName)
        bindRepositories()
        mutableLaunchState.value = LaunchState.Connect
    }

    private suspend fun rebuildDatabase() {
        closeDatabaseAndDelete()
        database = openDatabase(appContext, databaseName)
        openBooks = OpenBooks()
        bindRepositories()
    }

    private fun closeDatabaseAndDelete() {
        runCatching { database.close() }
        runCatching { appContext.deleteDatabase(databaseName) }
    }

    private fun clearLocalFiles() {
        runCatching {
            File(appContext.filesDir, BOOK_FILES_DIR).deleteRecursively()
            appContext.filesDir?.listFiles()?.forEach { it.deleteRecursively() }
            appContext.cacheDir?.listFiles()?.forEach { it.deleteRecursively() }
        }
    }

    companion object {
        const val DATABASE_NAME = "nostos.db"
        const val BOOK_FILES_DIR = "books"
        const val EDIT_SYNC_DEBOUNCE_MILLIS = 2_000L
    }
}
