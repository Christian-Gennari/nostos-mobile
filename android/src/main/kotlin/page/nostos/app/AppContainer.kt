package page.nostos.app

import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import coil3.ImageLoader
import io.ktor.client.engine.HttpClientEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import page.nostos.app.data.AndroidDeviceNameProvider
import page.nostos.app.data.AndroidDiskSpaceChecker
import page.nostos.app.data.AndroidDownloadNetworkChecker
import page.nostos.app.data.AndroidPairingKeyManager
import page.nostos.app.data.AndroidSessionStore
import page.nostos.app.data.AndroidTokenStore
import page.nostos.app.data.AndroidVoiceRecorder
import page.nostos.app.data.BookDownloadManager
import page.nostos.app.data.BookUploadScheduler
import page.nostos.app.data.DailyHighlightStore
import page.nostos.app.data.DeviceNameProvider
import page.nostos.app.data.DiskSpaceChecker
import page.nostos.app.data.DownloadNetworkChecker
import page.nostos.app.data.DownloadOutcome
import page.nostos.app.data.DownloadPreferences
import page.nostos.app.data.DownloadWorkScheduler
import page.nostos.app.data.LanguageStore
import page.nostos.app.data.LibraryChoicesStore
import page.nostos.app.data.NetworkPairingGateway
import page.nostos.app.data.NetworkWatcher
import page.nostos.app.data.PagePhotoPreferences
import page.nostos.app.data.PairingGateway
import page.nostos.app.data.PairingReturnBus
import page.nostos.app.data.PlaybackPreferencesStore
import page.nostos.app.data.ReadAloudPreferencesStore
import page.nostos.app.data.ReaderPreferencesStore
import page.nostos.app.data.ReadyBookFile
import page.nostos.app.data.RecentSearchStore
import page.nostos.app.data.SharedPrefsDailyHighlightStore
import page.nostos.app.data.SharedPrefsDownloadPreferences
import page.nostos.app.data.SharedPrefsLibraryChoicesStore
import page.nostos.app.data.SharedPrefsLookupResumeOfferStore
import page.nostos.app.data.SharedPrefsPlaybackPreferencesStore
import page.nostos.app.data.SharedPrefsReadAloudPreferencesStore
import page.nostos.app.data.SharedPrefsReaderPreferencesStore
import page.nostos.app.data.SharedPrefsRecentSearchStore
import page.nostos.app.data.SyncScheduler
import page.nostos.app.data.ThemeStore
import page.nostos.app.data.VoiceRecorder
import page.nostos.app.data.WorkManagerBookUploadScheduler
import page.nostos.app.data.WorkManagerDownloadScheduler
import page.nostos.app.data.buildAppOkHttpClient
import page.nostos.app.data.prepareBookFile
import page.nostos.app.player.AudioPlayerController
import page.nostos.app.player.ClipPlayerController
import page.nostos.app.readalong.ControllerReadAlongAudio
import page.nostos.app.readalong.ReadAlongSession
import page.nostos.app.readaloud.AndroidDeviceSpeechEngine
import page.nostos.app.readaloud.AndroidReadAloudAudioPlayer
import page.nostos.app.readaloud.ReadAloudAudioFocus
import page.nostos.app.readaloud.ReadAloudService
import page.nostos.app.readaloud.ReadAloudSession
import page.nostos.app.readaloud.ReadAloudStatus
import page.nostos.app.ui.capture.FileBookDraft
import page.nostos.app.ui.components.CoilCoverImageProvider
import page.nostos.app.ui.components.CoverImageProvider
import page.nostos.app.ui.components.buildCoverImageLoader
import page.nostos.app.ui.reader.epub.EpubCfiBridge
import page.nostos.app.ui.reader.epub.HeardSentence
import page.nostos.app.ui.reader.pdf.PdfHighlightCodec
import page.nostos.app.widget.ContinueWidgetState
import page.nostos.app.widget.WidgetUpdater
import page.nostos.app.widget.continueWidgetStateFrom
import page.nostos.shared.auth.AccountState
import page.nostos.shared.auth.Session
import page.nostos.shared.auth.SessionStore
import page.nostos.shared.protocol.LocateAudioResponse
import page.nostos.shared.protocol.NostosApi
import page.nostos.shared.protocol.NostosError
import page.nostos.shared.protocol.androidHttpEngine
import page.nostos.shared.readaloud.pdfCuePageNumber
import page.nostos.shared.repository.AccountRepository
import page.nostos.shared.repository.AnnotationRepository
import page.nostos.shared.repository.AssistantRepository
import page.nostos.shared.repository.AudioRepository
import page.nostos.shared.repository.Book
import page.nostos.shared.repository.BookEditRepository
import page.nostos.shared.repository.BookType
import page.nostos.shared.repository.CaptureRepository
import page.nostos.shared.repository.CoverSource
import page.nostos.shared.repository.DiscoverBookFetch
import page.nostos.shared.repository.DiscoverCopy
import page.nostos.shared.repository.DiscoverRepository
import page.nostos.shared.repository.DiscoverSnapshot
import page.nostos.shared.repository.EditionHandoff
import page.nostos.shared.repository.EditionHandoffTarget
import page.nostos.shared.repository.LibraryRepository
import page.nostos.shared.repository.OpenBooks
import page.nostos.shared.repository.ProgressRepository
import page.nostos.shared.repository.ReadingListRepository
import page.nostos.shared.repository.ReadingStatus
import page.nostos.shared.repository.SearchRepository
import page.nostos.shared.repository.ServerFeatures
import page.nostos.shared.repository.TopicRepository
import page.nostos.shared.repository.WritingRepository
import page.nostos.shared.repository.formatAudioSeconds
import page.nostos.shared.repository.parseAudioSeconds
import page.nostos.shared.store.CaptureDatabase
import page.nostos.shared.store.NostosDatabase
import page.nostos.shared.store.openNostosDatabase
import page.nostos.shared.sync.CaptureStepOutcome
import page.nostos.shared.sync.CaptureSyncEngine
import page.nostos.shared.sync.CaptureSyncOutcome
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

/** A pending request to open the full audiobook player with a lookup or continue intent. */
data class PendingPlayer(
    val bookId: String,
    val openIntent: page.nostos.app.ui.reader.ReaderOpenIntent = page.nostos.app.ui.reader.ReaderOpenIntent.CONTINUE,
    val startSeconds: Double? = null,
)

/** From this percent on an edition counts as read to the end. */
private const val FINISHED_PERCENT = 99.5

/** How long a switch between ebook and audiobook may look for the sentence; the server may have to listen to the audio first. */
private const val LOCATE_SENTENCE_TIMEOUT_MILLIS = 30_000L

/** The same search while the audio keeps playing; the sync map corrects the page afterwards. */
private const val LOCATE_WHILE_PLAYING_TIMEOUT_MILLIS = 2_000L

/**
 * The single hand-wired object graph for the app: one application-wide
 * coroutine scope, Room on Android, OkHttp, repositories, sync engine,
 * stores, WorkManager scheduling and network/edit triggers.
 */
@OptIn(FlowPreview::class)
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class AppContainer(
    context: Context,
    val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    val sessionStore: SessionStore = AndroidSessionStore(context),
    val tokenStore: AndroidTokenStore = AndroidTokenStore(context),
    val themeStore: ThemeStore = ThemeStore(context),
    val pagePhotoPreferences: PagePhotoPreferences = PagePhotoPreferences(context),
    val languageStore: LanguageStore = LanguageStore(context),
    private val pairingKeyManager: AndroidPairingKeyManager = AndroidPairingKeyManager(context),
    private val deviceNameProvider: DeviceNameProvider = AndroidDeviceNameProvider(context),
    private val engineFactory: (() -> HttpClientEngine)? = null,
    val clock: LocalClock = LocalClock.System,
    private val databaseName: String = DATABASE_NAME,
    private val openDatabase: (Context, String) -> NostosDatabase = { context, name ->
        openNostosDatabase(context, name)
    },
    private val captureDatabaseName: String = CaptureDatabase.DATABASE_NAME,
    private val openCaptureDatabase: (Context, String) -> CaptureDatabase = { context, name ->
        page.nostos.shared.store
            .openCaptureDatabase(context, name)
    },
    private val schedulerFactory: (Context) -> SyncScheduler = { SyncScheduler(it) },
    private val bookUploadSchedulerFactory: (Context) -> BookUploadScheduler = { WorkManagerBookUploadScheduler(it) },
    val downloadPreferences: DownloadPreferences = SharedPrefsDownloadPreferences(context),
    private val diskSpaceChecker: DiskSpaceChecker = AndroidDiskSpaceChecker(context),
    private val downloadNetworkChecker: DownloadNetworkChecker = AndroidDownloadNetworkChecker(context),
    private val downloadSchedulerFactory: (Context) -> DownloadWorkScheduler = { WorkManagerDownloadScheduler(it) },
    private val networkWatcherFactory: (Context, () -> Unit) -> NetworkWatcher = { c, callback ->
        NetworkWatcher(c, callback)
    },
    gatewayFactory: (() -> HttpClientEngine, LocalClock) -> PairingGateway = { engine, localClock ->
        NetworkPairingGateway(engineFactory = engine, clock = localClock, keySource = pairingKeyManager)
    },
) {
    private val appContext = context.applicationContext
    val okHttpClient: OkHttpClient =
        buildAppOkHttpClient(
            tokenProvider = { runBlocking { tokenStore.load() } },
            originProvider = { sessionStore.state.value?.origin },
        )
    private val engineProvider: () -> HttpClientEngine = engineFactory ?: { androidHttpEngine(okHttpClient) }
    private val scheduler = schedulerFactory(appContext)
    private val downloadScheduler = downloadSchedulerFactory(appContext)
    private val bookUploadScheduler = bookUploadSchedulerFactory(appContext)
    private val networkWatcher = networkWatcherFactory(appContext) { onNetworkReturned() }

    /** Context for Android-only helpers such as network checks and OCR. */
    val applicationContext: Context
        get() = appContext

    /** On-device Tesseract OCR with the bundled English and Swedish models. */
    val ocrEngine: page.nostos.app.data.OcrEngine by lazy {
        page.nostos.app.data
            .TesseractOcrEngine(appContext)
    }

    /** Online ISBN lookup: the paired server when it supports it, else Open Library. */
    val isbnLookup: page.nostos.app.data.IsbnLookup =
        page.nostos.app.data
            .ServerFirstIsbnLookup(
                fallback =
                    page.nostos.app.data
                        .OpenLibraryIsbnLookup(),
                isOnline = {
                    page.nostos.app.data.NetworkStatus
                        .isOnline(appContext)
                },
                supportsServerLookup = {
                    this::serverFeatures.isInitialized && serverFeatures.supports(ServerFeatures.ISBN_LOOKUP)
                },
                apiProvider = { api },
            )

    /** In-app updater for signed GitHub Releases APKs (disabled when running with test engines). */
    val appUpdateController: page.nostos.app.update.AppUpdateController =
        page.nostos.app.update.AppUpdateController(
            context = appContext,
            scope = scope,
            currentVersionName =
                runCatching {
                    @Suppress("DEPRECATION")
                    appContext.packageManager.getPackageInfo(appContext.packageName, 0).versionName
                }.getOrNull().orEmpty(),
            isOnline = {
                page.nostos.app.data.NetworkStatus
                    .isOnline(appContext)
            },
            clock = clock,
            enabled = engineFactory == null,
        )

    /** Covers use the app's own authenticated OkHttp client and a versioned disk cache. */
    private val coverImageLoader: ImageLoader by lazy { buildCoverImageLoader(appContext, okHttpClient) }
    val coverImageProvider: CoverImageProvider by lazy {
        CoilCoverImageProvider(
            context = appContext,
            imageLoader = coverImageLoader,
            originProvider = { sessionStore.state.value?.origin },
        )
    }

    /** Sibling covers for editions without one; read by every `BookCover`. */
    val borrowedCovers: StateFlow<Map<String, CoverSource>> by lazy {
        libraryRepository
            .observeBorrowedCovers()
            .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyMap())
    }

    /** The local library view, sort and filter choices. */
    val libraryChoicesStore: LibraryChoicesStore = SharedPrefsLibraryChoicesStore(appContext)

    /** Recent searches stay on this phone only. */
    val recentSearchStore: RecentSearchStore = SharedPrefsRecentSearchStore(appContext)

    /** The highlight the desk shows for the whole day. */
    val dailyHighlightStore: DailyHighlightStore = SharedPrefsDailyHighlightStore(appContext)

    /** The reader's typography, theme and page choices. */
    val readerPreferencesStore: ReaderPreferencesStore = SharedPrefsReaderPreferencesStore(appContext)

    /** Per-book audiobook speed and the device's skip button lengths. */
    val playbackPreferencesStore: PlaybackPreferencesStore = SharedPrefsPlaybackPreferencesStore(appContext)

    /** Ask Nostos voice notes, recorded only into the app's private cache. */
    val voiceRecorder: VoiceRecorder =
        AndroidVoiceRecorder(appContext) {
            // Otherwise the microphone hears the book.
            playerController.pause()
            readAloudSession.pause()
        }

    /** The read-aloud voice and speed remembered on this phone. */
    val readAloudPreferencesStore: ReadAloudPreferencesStore = SharedPrefsReadAloudPreferencesStore(appContext)

    /** Pairing return links/resumes feed this bus. */
    val pairingReturns = PairingReturnBus()

    val pairingGateway: PairingGateway = gatewayFactory(engineProvider, clock)

    val deviceNames: DeviceNameProvider = deviceNameProvider

    /** The shared open-book registry; the same instance goes to progress and sync. */
    var openBooks: OpenBooks = OpenBooks()
        private set

    private var database: NostosDatabase = openDatabase(appContext, databaseName)
    private var captureDatabase: CaptureDatabase = openCaptureDatabase(appContext, captureDatabaseName)

    lateinit var libraryRepository: LibraryRepository
        private set
    lateinit var bookEditRepository: BookEditRepository
        private set
    lateinit var serverFeatures: ServerFeatures
        private set
    lateinit var readingListRepository: ReadingListRepository
        private set
    lateinit var writingRepository: WritingRepository
        private set
    lateinit var captureRepository: CaptureRepository
        private set
    lateinit var discoverRepository: DiscoverRepository
        private set
    lateinit var captureSyncEngine: CaptureSyncEngine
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
    lateinit var assistantRepository: AssistantRepository
        private set
    lateinit var downloadManager: BookDownloadManager
        private set
    lateinit var audioRepository: AudioRepository
        private set
    lateinit var playerController: AudioPlayerController
        private set
    lateinit var clipPlayerController: ClipPlayerController
        private set

    /** Read-aloud voices, controller and voice choice for the open book. */
    lateinit var readAloudSession: ReadAloudSession
        private set

    /** The paired companion audiobook for the open reader. */
    lateinit var readAlongSession: ReadAlongSession
        private set

    private lateinit var readAloudAudioFocus: ReadAloudAudioFocus
    private var readAloudPlaybackJob: Job? = null
    private var readAloudAudiobookJob: Job? = null

    private var api: NostosApi? = null
    private var engineOrigin: String? = null
    private var engineAccountId: String? = null
    var syncEngine: SyncEngine? = null
        private set

    private var editTriggerJob: Job? = null
    private var tombstoneWakeJob: Job? = null
    private var captureEditTriggerJob: Job? = null
    private var discoverEditTriggerJob: Job? = null
    private var writingEditTriggerJob: Job? = null
    private var captureWakeJob: Job? = null
    private var statusJob: Job? = null
    private var widgetJob: Job? = null
    private val initMutex = Mutex()
    private val graphMutex = Mutex()
    private val captureSyncMutex = Mutex()
    private var observersStarted = false
    private var initialized = false
    private var pendingOpenSync = false

    private val mutableLaunchState = MutableStateFlow<LaunchState>(LaunchState.Loading)
    val launchState: StateFlow<LaunchState> = mutableLaunchState.asStateFlow()

    private val mutableSyncStatus = MutableStateFlow(SyncStatus())
    val syncStatus: StateFlow<SyncStatus> = mutableSyncStatus.asStateFlow()

    private val mutableWidgetState = MutableStateFlow<ContinueWidgetState>(ContinueWidgetState.Empty)
    val widgetState: StateFlow<ContinueWidgetState> = mutableWidgetState.asStateFlow()

    private val mutableLaunchTarget = MutableStateFlow<AppLaunchTarget>(AppLaunchTarget.None)
    val launchTarget: StateFlow<AppLaunchTarget> = mutableLaunchTarget.asStateFlow()

    private val mutablePendingPlayer = MutableStateFlow<PendingPlayer?>(null)
    val pendingPlayer: StateFlow<PendingPlayer?> = mutablePendingPlayer.asStateFlow()

    private val mutablePendingReadAlongAudio = MutableStateFlow<String?>(null)

    /** The sentence of the last switch from an audiobook, for the reader that opens there. */
    @Volatile
    private var heardSentence: HeardSentence? = null

    init {
        bindRepositories()
        runCatching { voiceRecorder.clearCache() }
    }

    /** Reads a widget, shortcut or deep-link intent into the pending launch target. */
    fun handleLaunchIntent(intent: Intent?) {
        val target = parseAppLaunchTarget(intent)
        if (target != AppLaunchTarget.None) mutableLaunchTarget.value = target
    }

    /** Marks the pending launch target as handled after navigation or reader launch. */
    fun consumeLaunchTarget() {
        mutableLaunchTarget.value = AppLaunchTarget.None
    }

    /**
     * Asks the app shell to open the audiobook player for [bookId]. The player
     * may hold this book at an older place, so a [startSeconds] to continue
     * from goes to the player itself: a route that comes back does not repeat it.
     */
    fun requestPlayer(
        bookId: String,
        openIntent: page.nostos.app.ui.reader.ReaderOpenIntent =
            page.nostos.app.ui.reader.ReaderOpenIntent.CONTINUE,
        startSeconds: Double? = null,
    ) {
        val lookup = openIntent == page.nostos.app.ui.reader.ReaderOpenIntent.LOOKUP
        if (!lookup && startSeconds != null) playerController.openBook(bookId, startSeconds)
        mutablePendingPlayer.value = PendingPlayer(bookId, openIntent, startSeconds.takeIf { lookup })
    }

    /** Marks the pending player screen as handled after navigation. */
    fun consumePendingPlayer() {
        mutablePendingPlayer.value = null
    }

    /** Asks the next attached reader to resume the companion for [audioBookId] without pausing. */
    fun requestReadAlongAttach(audioBookId: String) {
        mutablePendingReadAlongAudio.value = audioBookId
    }

    /** Returns and clears the audiobook id waiting to re-attach to a newly opened reader. */
    fun consumePendingReadAlongAudio(): String? {
        val pending = mutablePendingReadAlongAudio.value
        mutablePendingReadAlongAudio.value = null
        return pending
    }

    /** Called from [NostosApplication] on process start. */
    fun start() {
        scope.launch { initialize() }
    }

    /** Loads the session, sync engine and observers once, also from a worker process. */
    suspend fun initialize() {
        initMutex.withLock {
            if (initialized) return
            val session = sessionStore.load()
            if (session == null) {
                mutableLaunchState.value = LaunchState.Connect
            } else {
                ensureSyncEngine(session.origin, session.accountId)
                val token = tokenStore.load()
                mutableLaunchState.value = LaunchState.Home(reconnectReason(session, token))
                scheduler.ensureScheduled()
            }
            startObservers()
            runCatching { downloadManager.recover() }
            initialized = true
            consumePendingOpenSync()
            requestCaptureSync()
            schedulePendingBookUploads()
            appUpdateController.cleanupStaleApks()
            appUpdateController.checkForUpdates(manual = false)
        }
    }

    private fun startObservers() {
        if (observersStarted) return
        observersStarted = true
        startWidgetObserver()
        networkWatcher.start()
        scope.launch {
            downloadPreferences.wifiOnly.collect { enabled -> downloadManager.onWifiOnlyChanged(enabled) }
        }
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
        tombstoneWakeJob?.cancel()
        captureEditTriggerJob?.cancel()
        discoverEditTriggerJob?.cancel()
        writingEditTriggerJob?.cancel()
        captureWakeJob?.cancel()
        if (::downloadManager.isInitialized) downloadManager.close()
        if (::playerController.isInitialized) playerController.release()
        if (::clipPlayerController.isInitialized) clipPlayerController.release()
        readAloudPlaybackJob?.cancel()
        readAloudAudiobookJob?.cancel()
        if (::readAlongSession.isInitialized) readAlongSession.close()
        if (::readAloudSession.isInitialized) readAloudSession.stop()
        libraryRepository = LibraryRepository(database)
        serverFeatures = ServerFeatures(database)
        bookEditRepository =
            BookEditRepository(
                db = database,
                clock = clock,
                apiProvider = { api },
                openBooks = openBooks,
            )
        annotationRepository = AnnotationRepository(database, clock)
        topicRepository = TopicRepository(database, clock)
        progressRepository = ProgressRepository(database, clock, openBooks)
        searchRepository = SearchRepository(database)
        accountRepository = AccountRepository(database)
        assistantRepository =
            AssistantRepository(
                apiProvider = { api },
                sessionStore = sessionStore,
                tokenStore = tokenStore,
            )
        audioRepository = AudioRepository(database, clock)
        playerController =
            AudioPlayerController(
                context = appContext,
                scope = scope,
                library = libraryRepository,
                audio = audioRepository,
                progress = progressRepository,
                preferences = playbackPreferencesStore,
                tokenProvider = { tokenStore.load() },
                originProvider = { sessionStore.state.value?.origin },
                okHttpClient = okHttpClient,
                onSyncNeeded = { scheduleSync() },
                resumeOfferStore = SharedPrefsLookupResumeOfferStore(appContext),
            )
        clipPlayerController =
            ClipPlayerController(
                context = appContext,
                scope = scope,
                library = libraryRepository,
                audio = audioRepository,
                tokenProvider = { tokenStore.load() },
                originProvider = { sessionStore.state.value?.origin },
                okHttpClient = okHttpClient,
            )
        bindReadAloud()
        readingListRepository = ReadingListRepository(captureDatabase, clock, serverFeatures = serverFeatures)
        writingRepository =
            WritingRepository(
                db = database,
                captureDb = captureDatabase,
                clock = clock,
                serverFeatures = serverFeatures,
            )
        captureRepository =
            CaptureRepository(
                mainDb = database,
                captureDb = captureDatabase,
                annotations = annotationRepository,
                clock = clock,
            )
        discoverRepository = DiscoverRepository(captureDatabase, clock)
        captureSyncEngine =
            CaptureSyncEngine(
                database,
                captureDatabase,
                clock,
                discoverRepository = discoverRepository,
            )
        captureEditTriggerJob =
            scope.launch {
                readingListRepository
                    .observePendingCount()
                    .debounce(EDIT_SYNC_DEBOUNCE_MILLIS)
                    .collect { pending ->
                        if (pending > 0) requestCaptureSync()
                    }
            }
        discoverEditTriggerJob =
            scope.launch {
                discoverRepository
                    .observePendingCount()
                    .debounce(EDIT_SYNC_DEBOUNCE_MILLIS)
                    .collect { pending ->
                        if (pending > 0) requestCaptureSync()
                    }
            }
        writingEditTriggerJob =
            scope.launch {
                writingRepository
                    .observePendingCount()
                    .debounce(EDIT_SYNC_DEBOUNCE_MILLIS)
                    .collect { pending ->
                        if (pending > 0) requestCaptureSync()
                    }
            }
        downloadManager =
            BookDownloadManager(
                scope = scope,
                repository = libraryRepository,
                audioRepository = audioRepository,
                apiProvider = { api },
                booksDirectory = File(appContext.filesDir, BOOK_FILES_DIR),
                clock = clock,
                diskSpaceChecker = diskSpaceChecker,
                networkChecker = downloadNetworkChecker,
                preferences = downloadPreferences,
                scheduler = downloadScheduler,
            )
        editTriggerJob =
            scope.launch {
                accountRepository
                    .observePendingChanges()
                    .debounce(EDIT_SYNC_DEBOUNCE_MILLIS)
                    .collect { pending ->
                        if (pending > 0) {
                            requestSync()
                            scheduleDeferredDeleteWake()
                        }
                    }
            }
        if (observersStarted) startWidgetObserver()
    }

    /**
     * Wires read aloud: the two voices, the phone's voice preference, audio
     * focus and the foreground service while it plays. The audiobook pauses
     * when reading aloud starts; the audiobook starting stops reading aloud.
     */
    private fun bindReadAloud() {
        readAloudAudioFocus =
            ReadAloudAudioFocus(appContext) {
                readAloudSession.pauseForInterruption()
            }
        readAloudSession =
            ReadAloudSession(
                scope = scope,
                preferences = readAloudPreferencesStore,
                featureEnabled = { serverFeatures.supports(ServerFeatures.READ_ALOUD) },
                readStatus = { language ->
                    val client = api ?: throw NostosError.Offline()
                    client.readAloudStatus(language)
                },
                fetchSpeech = { text, voiceId, language ->
                    val client = api ?: throw NostosError.Offline()
                    client.readAloudSpeech(text, voice = voiceId, language = language)
                },
                audioPlayer = AndroidReadAloudAudioPlayer(appContext),
                speechEngine = AndroidDeviceSpeechEngine(appContext),
                pauseAudiobook = { playerController.pause() },
                stopReadAlong = { if (::readAlongSession.isInitialized) readAlongSession.stopForReadAloud() },
            )
        readAlongSession =
            ReadAlongSession(
                scope = scope,
                audio = ControllerReadAlongAudio(playerController),
                featureEnabled = { serverFeatures.supports(ServerFeatures.READ_ALONG) },
                readStatus = { textBookId, audioBookId ->
                    val client = api ?: throw NostosError.Offline()
                    client.readAlongStatus(textBookId, audioBookId)
                },
                prepareSync = { textBookId, audioBookId, request ->
                    val client = api ?: throw NostosError.Offline()
                    client.prepareReadAlong(textBookId, audioBookId, request)
                },
                fetchMap = { textBookId, audioBookId, ifNoneMatch ->
                    val client = api ?: throw NostosError.Offline()
                    client.readAlongMap(textBookId, audioBookId, ifNoneMatch)
                },
                locateAudio = { textBookId, audioBookId, excerpt ->
                    val client = api ?: throw NostosError.Offline()
                    client.locateAudio(textBookId, audioBookId, excerpt)
                },
                locateText = { audioBookId, textBookId, positionSeconds ->
                    val client = api ?: throw NostosError.Offline()
                    client.locateText(audioBookId, textBookId, positionSeconds)
                },
                savedAudioPosition = { audioBookId ->
                    val progress = progressRepository.get(audioBookId)
                    progress?.positionSeconds ?: parseAudioSeconds(progress?.locator)
                },
                audioDuration = { audioBookId -> libraryRepository.book(audioBookId)?.let(::audioDurationOf) },
                stopReadAloud = { readAloudSession.stop() },
            )
        readAloudPlaybackJob =
            scope.launch {
                readAloudSession.state
                    .map { it.status }
                    .distinctUntilChanged()
                    .collect { status ->
                        when (status) {
                            ReadAloudStatus.Starting, ReadAloudStatus.Playing -> {
                                if (readAloudAudioFocus.acquire()) {
                                    ReadAloudService.start(appContext)
                                } else if (status == ReadAloudStatus.Starting) {
                                    // A call holds the sound, and there is no sentence to resume at yet.
                                    readAloudSession.stop()
                                } else {
                                    readAloudSession.pauseForInterruption()
                                }
                            }

                            ReadAloudStatus.Paused -> {
                                readAloudAudioFocus.abandon()
                            }

                            ReadAloudStatus.Idle -> {
                                readAloudAudioFocus.abandon()
                            }
                        }
                    }
            }
        readAloudAudiobookJob =
            scope.launch {
                playerController.state
                    .map { it.isPlaying }
                    .distinctUntilChanged()
                    .collect { playing ->
                        if (playing) readAloudSession.stopForAudiobook()
                    }
            }
    }

    /**
     * Keeps the home-screen widget and the dynamic continue shortcut in step
     * with the current desk book whenever progress or the library changes.
     */
    private fun startWidgetObserver() {
        widgetJob?.cancel()
        widgetJob =
            scope.launch {
                try {
                    libraryRepository.observeHomeDesk(limit = 1).collect { desk ->
                        val state = continueWidgetStateFrom(desk)
                        mutableWidgetState.value = state
                        runCatching { WidgetUpdater.refresh(appContext, state) }
                        runCatching { AppShortcuts.updateDynamicShortcut(appContext, desk.current) }
                    }
                } catch (cancellation: kotlinx.coroutines.CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    // The widget is an extra surface; a failed refresh never breaks the app.
                }
            }
    }

    /** Wakes the sync engine when the undo window of a queued delete ends. */
    private fun scheduleDeferredDeleteWake() {
        tombstoneWakeJob?.cancel()
        tombstoneWakeJob =
            scope.launch {
                val delayMillis = annotationRepository.nextDeferredDeleteDelayMillis() ?: return@launch
                // An expired window is sent by the sync already requested; only a
                // future window needs a wake-up.
                if (delayMillis <= 0) return@launch
                delay(delayMillis)
                val home = mutableLaunchState.value as? LaunchState.Home ?: return@launch
                if (home.reconnect != null) return@launch
                syncEngine?.requestSync()
            }
    }

    private suspend fun ensureSyncEngine(
        origin: String,
        accountId: String?,
    ) {
        val normalised = origin.trimEnd('/')
        if (
            engineOrigin == normalised &&
            engineAccountId == accountId &&
            syncEngine != null &&
            api != null
        ) {
            return
        }
        stopGraph()
        val newApi =
            NostosApi(
                baseUrl = normalised,
                engine = engineProvider(),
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
                accountId = accountId,
                captureSourceFor = { annotationId -> captureRepository.captureSourceFor(annotationId) },
                pendingBookLocalIds = { captureRepository.localIdsAwaitingServer() },
            )
        api = newApi
        engineOrigin = normalised
        engineAccountId = accountId
        syncEngine = newEngine
        mutableSyncStatus.value = newEngine.status.value
        statusJob =
            scope.launch {
                newEngine.status.collect { status ->
                    mutableSyncStatus.value = status
                    if (!status.running) {
                        scheduleDeferredDeleteWake()
                        if (status.lastSuccessAtMillis != null) {
                            scope.launch { downloadManager.scheduleRefreshes() }
                            requestCaptureSync()
                            schedulePendingBookUploads()
                        }
                    }
                }
            }
    }

    /**
     * Stops the old sync engine (cancels and joins its worker and every
     * running syncNow) and closes its API client before anything is replaced.
     */
    private suspend fun stopGraph() {
        statusJob?.cancelAndJoin()
        statusJob = null
        tombstoneWakeJob?.cancel()
        tombstoneWakeJob = null
        val oldEngine = syncEngine
        syncEngine = null
        engineOrigin = null
        engineAccountId = null
        oldEngine?.stop()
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

    /**
     * Pushes queued paper books, shared uploads and To read list edits, then
     * pulls the reading list. Quiet when offline or not paired.
     */
    fun requestCaptureSync(): Job? {
        val home = mutableLaunchState.value as? LaunchState.Home ?: return null
        if (home.reconnect != null) return null
        val currentApi = api ?: return null
        return scope.launch {
            captureSyncMutex.withLock {
                val outcome = runCaptureSyncQuietly(currentApi)
                scheduleCaptureWake()
                if ((outcome?.createdBooks ?: 0) > 0) requestSync()
            }
        }
    }

    /**
     * Pulls the Writing Studio tree and pushes queued document writes,
     * waiting for the answer. False when the phone is offline or not paired.
     */
    suspend fun syncDocuments(): Boolean {
        initialize()
        val home = mutableLaunchState.value as? LaunchState.Home ?: return false
        if (home.reconnect != null) return false
        val currentApi = api ?: return false
        return captureSyncMutex.withLock {
            try {
                captureSyncEngine.syncWritings(currentApi).syncedWritings
            } catch (cancellation: CancellationException) {
                currentCoroutineContext().ensureActive()
                false
            } catch (_: Throwable) {
                false
            }
        }
    }

    /**
     * Pushes queued Discover writes, then fetches one page of suggestions into
     * the local database. Null when offline or not paired.
     */
    suspend fun refreshDiscover(seed: Int): DiscoverSnapshot? =
        withDiscoverApi { currentApi ->
            captureSyncMutex.withLock {
                discoverRepository.pushPending(currentApi)
                discoverRepository.refresh(currentApi, seed)
            }
        }

    /** Fetches one suggested book's page into the local database. */
    suspend fun refreshDiscoverBook(
        title: String,
        author: String,
    ): DiscoverBookFetch = withDiscoverApi { discoverRepository.refreshBook(it, title, author) } ?: DiscoverBookFetch.NoAnswer

    /** Free editions of one book the server can import, or null when it did not answer. */
    suspend fun findDiscoverCopies(
        title: String,
        author: String,
    ): List<DiscoverCopy>? = withDiscoverApi { discoverRepository.copies(it, title, author) }

    /** Asks the server to import a free edition. */
    suspend fun importDiscoverCopy(copy: DiscoverCopy): Boolean =
        withDiscoverApi { it.importDiscoverCopy(copy.providerId, copy.externalId) } != null

    private suspend fun <T> withDiscoverApi(block: suspend (NostosApi) -> T): T? {
        initialize()
        val home = mutableLaunchState.value as? LaunchState.Home ?: return null
        if (home.reconnect != null) return null
        val currentApi = api ?: return null
        return try {
            block(currentApi)
        } catch (cancellation: CancellationException) {
            currentCoroutineContext().ensureActive()
            null
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Fetches one document and its kept notes into the local database so it
     * reads offline. False when the phone could not reach the server.
     */
    suspend fun refreshDocument(writingId: String): Boolean {
        initialize()
        val home = mutableLaunchState.value as? LaunchState.Home ?: return false
        if (home.reconnect != null) return false
        val currentApi = api ?: return false
        return captureSyncMutex.withLock {
            try {
                captureSyncEngine.refreshWriting(currentApi, writingId)
            } catch (cancellation: CancellationException) {
                currentCoroutineContext().ensureActive()
                false
            } catch (_: Throwable) {
                false
            }
        }
    }

    /**
     * Runs one capture sync and keeps transient failures quiet. Cancellation
     * from a closed API client after re-pairing is ignored; cancellation of
     * this coroutine still propagates.
     */
    private suspend fun runCaptureSyncQuietly(currentApi: NostosApi): CaptureSyncOutcome? =
        try {
            captureSyncEngine.syncAll(currentApi)
        } catch (cancellation: CancellationException) {
            currentCoroutineContext().ensureActive()
            null
        } catch (_: Throwable) {
            null
        }

    private fun scheduleCaptureWake() {
        captureWakeJob?.cancel()
        captureWakeJob =
            scope.launch {
                val delayMillis = runCatching { readingListRepository.nextDeferredDeleteDelayMillis() }.getOrNull() ?: return@launch
                if (delayMillis <= 0L) return@launch
                delay(delayMillis)
                requestCaptureSync()
            }
    }

    /** Queues every active pending paper book or upload for WorkManager. */
    fun schedulePendingBookUploads() {
        scope.launch {
            val home = mutableLaunchState.value as? LaunchState.Home ?: return@launch
            if (home.reconnect != null) return@launch
            val pending =
                runCatching { captureRepository.observeActivePendingBooks().first() }
                    .getOrDefault(emptyList())
            for (book in pending) {
                if (book.error == null) bookUploadScheduler.enqueue(book.localId)
            }
        }
    }

    /** Queues one pending book or staged file upload in WorkManager. */
    fun enqueueBookUpload(localId: String) {
        bookUploadScheduler.enqueue(localId)
    }

    /** Adds a copied book file with the details the person confirmed; returns this phone's id of the book. */
    suspend fun addFileBook(
        file: ReadyBookFile,
        draft: FileBookDraft,
    ): String {
        val staged = file.staged
        val localId =
            runInAppScope {
                captureRepository.addSharedFileBook(
                    title = draft.title,
                    author = draft.author,
                    isbn = draft.isbn,
                    format = staged.kind.format,
                    mediaType = staged.kind.mediaType,
                    localFilePath = staged.stagingPath,
                    fileName = staged.fileName,
                    contentType = staged.kind.contentType,
                    totalBytes = staged.totalBytes,
                    sha256 = staged.sha256,
                    editionOf = draft.editionOf,
                )
            }
        enqueueBookUpload(localId)
        requestCaptureSync()
        return localId
    }

    /** Adds the file at [uriText] as another edition of [book]; false when it cannot be read. */
    suspend fun addFileEdition(
        book: Book,
        uriText: String,
    ): Boolean {
        val file = prepareBookFile(applicationContext, uriText.toUri()) ?: return false
        return try {
            addFileBook(file, FileBookDraft(title = book.title, author = book.author, isbn = null, editionOf = book.id))
            true
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            java.io.File(file.staged.stagingPath).delete()
            false
        }
    }

    /** The file upload of a book, or null when none is recorded. */
    fun observeBookFileUpload(bookId: String) = captureRepository.observeFileUpload(bookId)

    /**
     * Records a staged replacement file for [bookId] and queues the resumable
     * upload so a killed app resumes it.
     */
    suspend fun startBookFileReplace(
        bookId: String,
        staged: page.nostos.app.data.StagedBookFile,
    ): Boolean {
        val started =
            runCatching {
                captureRepository.startReplaceFile(
                    bookId = bookId,
                    localFilePath = staged.stagingPath,
                    fileName = staged.fileName,
                    contentType = staged.contentType,
                    totalBytes = staged.totalBytes,
                    sha256 = staged.sha256,
                )
            }.getOrDefault(false)
        if (started) enqueueBookUpload(bookId)
        return started
    }

    /** Clears a failed upload marker and queues it again. */
    fun retryBookUpload(localId: String) {
        scope.launch {
            captureRepository.retryPendingBook(localId)
            bookUploadScheduler.enqueue(localId)
        }
    }

    /** Runs one pending book creation and resumable upload for WorkManager. */
    suspend fun runBookUpload(localId: String): CaptureStepOutcome? {
        initialize()
        val home = mutableLaunchState.value as? LaunchState.Home ?: return null
        if (home.reconnect != null) return null
        val currentApi = api ?: return null
        val outcome =
            try {
                captureSyncEngine.uploadPendingBook(localId, currentApi)
            } catch (cancellation: CancellationException) {
                currentCoroutineContext().ensureActive()
                CaptureSyncOutcome(outcome = CaptureStepOutcome.Retry)
            } catch (_: Throwable) {
                CaptureSyncOutcome(outcome = CaptureStepOutcome.Retry)
            }
        requestSync()
        return outcome.outcome
    }

    /**
     * Requests a background sync after a local write such as a highlight or a
     * page turn. It never blocks the caller and stays quiet when offline.
     */
    fun scheduleSync(): Job? = requestSync()

    /** Runs one sync and waits; WorkManager uses this. Null when not paired. */
    suspend fun runWorkerSync(): SyncResult? {
        initialize()
        val home = mutableLaunchState.value as? LaunchState.Home ?: return null
        if (home.reconnect != null) return null
        val result = syncEngine?.syncNow() ?: return null
        val currentApi = api
        if (currentApi != null) {
            captureSyncMutex.withLock {
                runCaptureSyncQuietly(currentApi)
                scheduleCaptureWake()
            }
            schedulePendingBookUploads()
        }
        return result
    }

    /** Number of local changes waiting in the outbox. */
    suspend fun pendingChangesCount(): Int = runCatching { accountRepository.observePendingChanges().first() }.getOrDefault(0)

    /**
     * Runs durable local writes in the application scope, so a rotation or
     * a closed screen never cancels a change halfway through.
     */
    suspend fun <T> runInAppScope(block: suspend () -> T): T = scope.async { block() }.await()

    /** Starts one download per book; a second tap while it runs returns the same job. */
    fun requestBookDownload(bookId: String): Job = downloadManager.requestDownload(bookId)

    /** Starts a download on mobile data even when Wi-Fi-only is enabled. */
    fun requestDownloadOnMobileData(bookId: String): Job = downloadManager.requestDownload(bookId, allowMetered = true)

    fun pauseDownload(bookId: String) {
        scope.launch { downloadManager.pause(bookId) }
    }

    fun resumeDownload(bookId: String): Job = downloadManager.requestDownload(bookId)

    fun cancelDownload(bookId: String) {
        scope.launch { downloadManager.cancel(bookId) }
    }

    fun removeDownload(bookId: String) {
        scope.launch { downloadManager.remove(bookId) }
    }

    /** Queues every book file in a collection and its child collections. */
    fun requestCollectionDownload(collectionId: String): Job = downloadManager.requestCollection(collectionId)

    fun removeCollectionDownloads(collectionId: String) {
        scope.launch { downloadManager.removeCollection(collectionId) }
    }

    fun clearAllDownloads() {
        scope.launch { downloadManager.removeAll() }
    }

    /** Free bytes on the phone volume that stores book files. */
    fun availableStorageBytes(): Long {
        val directory = File(appContext.filesDir, BOOK_FILES_DIR).apply { mkdirs() }
        return diskSpaceChecker.availableBytes(directory)
    }

    /**
     * Downloads one book file in the application scope and records its state
     * on this phone.
     */
    suspend fun downloadBookFile(bookId: String): Boolean = downloadManager.downloadNow(bookId)

    /** Runs one queued download for WorkManager; null when the phone is not paired. */
    suspend fun runWorkerDownload(bookId: String): DownloadOutcome? {
        initialize()
        val home = mutableLaunchState.value as? LaunchState.Home ?: return null
        if (home.reconnect != null) return null
        return downloadManager.runWorker(bookId)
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
        requestCaptureSync()
        schedulePendingBookUploads()
        downloadManager.onNetworkAvailable()
    }

    /**
     * Moves progress from one edition of a work to its sibling ebook or
     * audiobook and saves the mapped target position, queued for sync.
     * In [lookupMode] the handoff is computed as a transient target place but
     * the database, outbox and sync are left untouched.
     *
     * As on the web, the target opens at the page or moment the person is at
     * now, also when the target was used later. Only a finished source has no
     * place to hand over: then the target opens where it was and nothing is
     * overwritten.
     */
    suspend fun continueInEdition(
        sourceBookId: String,
        targetBookId: String,
        lookupMode: Boolean = false,
        locateTimeoutMillis: Long = LOCATE_SENTENCE_TIMEOUT_MILLIS,
    ): EditionHandoffTarget? {
        val source = libraryRepository.book(sourceBookId) ?: return null
        val target = libraryRepository.book(targetBookId) ?: return null
        val heardSeconds = playheadOf(sourceBookId)
        val sourceProgress = progressRepository.get(sourceBookId)
        if (!lookupMode) {
            val sourcePercent =
                heardSeconds?.let { EditionHandoff.audioSecondsToEbookPercent(it, audioDurationOf(source)) }
                    ?: sourceProgress?.percent
                    ?: source.progressPercent
            if (sourcePercent >= FINISHED_PERCENT) ownPlaceOf(target).let { return it }
        }
        return when (target.type) {
            BookType.Audiobook -> {
                val percent =
                    readAlongSession.progressPercentFor(sourceBookId)
                        ?: sourceProgress?.percent
                        ?: source.progressPercent
                val duration = audioDurationOf(target)
                val excerpt =
                    if (serverFeatures.supports(ServerFeatures.READ_ALONG)) {
                        readAlongSession.visibleExcerptFor(sourceBookId)
                    } else {
                        null
                    }
                val located = locateAudioQuietly(sourceBookId, target.id, excerpt, locateTimeoutMillis)
                val locatedSeconds =
                    if (located != null) {
                        if (located.located && located.positionSeconds.isFinite()) {
                            located.positionSeconds.coerceAtLeast(0.0)
                        } else {
                            located.approximatePositionSeconds
                                ?.takeIf { it.isFinite() }
                                ?.coerceAtLeast(0.0)
                        }
                    } else {
                        null
                    }
                val handoff =
                    if (locatedSeconds != null) {
                        val mappedPercent =
                            if (duration != null && duration > 0.0) {
                                (locatedSeconds / duration * 100.0).coerceIn(0.0, 100.0)
                            } else {
                                percent
                            }
                        EditionHandoffTarget(
                            targetBookId = target.id,
                            targetType = BookType.Audiobook,
                            percent = mappedPercent,
                            positionSeconds = locatedSeconds,
                            locator = "audio:${formatAudioSeconds(locatedSeconds)}",
                        )
                    } else {
                        EditionHandoff.toAudiobook(target.id, percent, duration)
                    }
                if (!lookupMode) {
                    progressRepository.saveAudio(
                        bookId = target.id,
                        positionSeconds = handoff.positionSeconds ?: 0.0,
                        durationSeconds = duration,
                        readingStatus = ReadingStatus.Reading,
                    )
                    scheduleSync()
                }
                handoff
            }

            BookType.Ebook -> {
                val position =
                    heardSeconds
                        ?: sourceProgress?.positionSeconds
                        ?: parseAudioSeconds(sourceProgress?.locator)
                        ?: parseAudioSeconds(source.location)
                val duration = audioDurationOf(source)
                val fallbackPercent = sourceProgress?.percent ?: source.progressPercent
                val placement =
                    locateEbookPlacement(
                        audioBookId = sourceBookId,
                        textBookId = target.id,
                        positionSeconds = position,
                        audioDurationSeconds = duration,
                        fallbackPercent = fallbackPercent,
                        timeoutMillis = locateTimeoutMillis,
                    )
                heardSentence = placement?.heard
                val handoff =
                    if (placement != null) {
                        EditionHandoffTarget(
                            targetBookId = target.id,
                            targetType = BookType.Ebook,
                            percent = placement.percent,
                            positionSeconds = null,
                            locator = placement.locator,
                        )
                    } else {
                        EditionHandoff.toEbook(
                            targetBookId = target.id,
                            audioSeconds = position,
                            audioDurationSeconds = duration,
                            fallbackPercent = fallbackPercent,
                        )
                    }
                if (!lookupMode) {
                    progressRepository.save(
                        bookId = target.id,
                        locator = handoff.locator,
                        percent = handoff.percent,
                        readingStatus = ReadingStatus.Reading,
                    )
                    scheduleSync()
                }
                handoff
            }

            BookType.Physical -> {
                null
            }
        }
    }

    /** Where the player is in [bookId] now; the saved place can be seconds behind it. */
    private fun playheadOf(bookId: String): Double? =
        playerController.state.value
            .takeIf { it.bookId == bookId && it.loaded && !it.error }
            ?.positionSeconds
            ?.takeIf { it.isFinite() && it >= 0.0 }

    /** The heard sentence for the place [locator] in [bookId], when that place came from the audiobook. */
    fun heardSentenceFor(
        bookId: String,
        locator: String,
    ): HeardSentence? = heardSentence?.takeIf { it.bookId == bookId && it.locator == locator }

    /** The target's own saved place, or its beginning when it has none. */
    private suspend fun ownPlaceOf(target: Book): EditionHandoffTarget {
        val usable = progressRepository.get(target.id)?.takeIf { it.percent < FINISHED_PERCENT }
        return EditionHandoffTarget(
            targetBookId = target.id,
            targetType = target.type,
            percent = usable?.percent ?: 0.0,
            positionSeconds =
                if (target.type == BookType.Audiobook) {
                    usable?.positionSeconds ?: parseAudioSeconds(usable?.locator) ?: 0.0
                } else {
                    null
                },
            locator = usable?.locator.orEmpty(),
        )
    }

    /**
     * Opens the paired ebook at the moment the audiobook is playing without
     * pausing playback, so it waits only briefly for the exact sentence. Uses the cached sync map, then the server's
     * locate-text lookup, then the proportional fallback in [continueInEdition].
     */
    suspend fun openPairedEbookFromPlayer(
        audioBookId: String,
        targetBookId: String,
        lookupMode: Boolean = false,
    ): EditionHandoffTarget? =
        continueInEdition(
            audioBookId,
            targetBookId,
            lookupMode,
            locateTimeoutMillis = LOCATE_WHILE_PLAYING_TIMEOUT_MILLIS,
        )

    private data class LocatedEbookPlacement(
        val locator: String,
        val percent: Double,
        val heard: HeardSentence? = null,
    )

    private suspend fun locateAudioQuietly(
        textBookId: String,
        audioBookId: String,
        excerpt: String?,
        timeoutMillis: Long,
    ): LocateAudioResponse? {
        if (excerpt.isNullOrBlank() || !serverFeatures.supports(ServerFeatures.READ_ALONG)) return null
        val client = api ?: return null
        return try {
            kotlinx.coroutines.withTimeoutOrNull(timeoutMillis) {
                client.locateAudio(textBookId, audioBookId, excerpt)
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Throwable) {
            null
        }
    }

    private suspend fun locateEbookPlacement(
        audioBookId: String,
        textBookId: String,
        positionSeconds: Double?,
        audioDurationSeconds: Double?,
        fallbackPercent: Double,
        timeoutMillis: Long,
    ): LocatedEbookPlacement? {
        if (positionSeconds == null || !positionSeconds.isFinite() || positionSeconds < 0.0) return null
        val mappedPercent =
            EditionHandoff.audioSecondsToEbookPercent(positionSeconds, audioDurationSeconds)
                ?: fallbackPercent
        val cue = readAlongSession.cachedCueFor(audioBookId, textBookId, positionSeconds)
        if (cue != null) {
            val locator =
                if (cue.pageIndex != null) {
                    PdfHighlightCodec.positionRangeJson(pdfCuePageNumber(cue), 0.0)
                } else if (cue.spineIndex >= 0) {
                    "epubcfi(${EpubCfiBridge.spineBase(cue.spineIndex)})"
                } else {
                    ""
                }
            if (locator.isNotEmpty()) {
                val heard =
                    HeardSentence(textBookId, locator, cue.startOffset, cue.anchorText)
                        .takeIf { cue.pageIndex == null }
                return LocatedEbookPlacement(locator, mappedPercent, heard)
            }
        }
        if (!serverFeatures.supports(ServerFeatures.READ_ALONG)) return null
        val client = api ?: return null
        val response =
            try {
                kotlinx.coroutines.withTimeoutOrNull(timeoutMillis) {
                    client.locateText(audioBookId, textBookId, positionSeconds)
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                null
            } ?: return null
        if (!response.located) return null
        val pdf = response.pdf
        val epubLocator = response.locator
        val epubCfi = epubLocator?.cfi.orEmpty()
        val locator =
            when {
                pdf != null -> {
                    PdfHighlightCodec.positionRangeJson(pdf.pageNumber.coerceAtLeast(1), 0.0)
                }

                epubCfi.isNotBlank() -> {
                    epubCfi
                }

                epubLocator != null && epubLocator.spineIndex >= 0 -> {
                    "epubcfi(${EpubCfiBridge.spineBase(epubLocator.spineIndex)})"
                }

                else -> {
                    ""
                }
            }
        if (locator.isEmpty()) return null
        // The server names the chapter and an offset into its prose; the reader finds the words there.
        val heard =
            epubLocator
                ?.takeIf { pdf == null && epubCfi.isBlank() }
                ?.let { HeardSentence(textBookId, locator, it.textOffset, response.sourceText ?: response.excerpt) }
        return LocatedEbookPlacement(locator, mappedPercent, heard)
    }

    private fun audioDurationOf(book: page.nostos.shared.repository.Book): Double? =
        book.totalDurationSeconds
            ?: book.playableTracks
                .filter { it.durationSeconds > 0.0 }
                .maxOfOrNull { it.startOffsetSeconds + it.durationSeconds }
                ?.takeIf { it > 0.0 }

    fun currentSessionOrigin(): String? = sessionStore.state.value?.origin

    fun currentReconnectReason(): ReconnectReason? = (mutableLaunchState.value as? LaunchState.Home)?.reconnect

    /**
     * Saves a finished pairing in the app scope so it survives a ViewModel or
     * NavHost rebuild. Pairing again with the same server and account keeps the
     * local database, outbox and cached page tags; a different server, another
     * account after confirmation, or an explicit replacement wipes them first.
     * The first sync starts at once.
     */
    suspend fun completePairing(
        originUrl: String,
        deviceName: String,
        token: String,
        replaceLocalData: Boolean,
        accountId: String? = null,
    ) {
        scope
            .async {
                graphMutex.withLock {
                    doCompletePairing(originUrl, deviceName, token, replaceLocalData, accountId)
                }
            }.await()
    }

    private suspend fun doCompletePairing(
        originUrl: String,
        deviceName: String,
        token: String,
        replaceLocalData: Boolean,
        accountId: String?,
    ) {
        val normalisedOrigin = originUrl.trimEnd('/')
        val previous = sessionStore.load()
        val sameServer = previous != null && previous.origin.trimEnd('/') == normalisedOrigin
        val differentServer = previous != null && !sameServer
        val resolvedAccountId = accountId ?: previous?.takeIf { sameServer }?.accountId
        val previousAccountId = previous?.accountId
        val anotherAccount =
            sameServer &&
                previousAccountId != null &&
                resolvedAccountId != null &&
                previousAccountId != resolvedAccountId
        if (anotherAccount && !replaceLocalData) {
            throw NostosError.LocalFailure(
                IllegalStateException("another account needs confirmation before replacing local data"),
            )
        }
        stopGraph()
        if (replaceLocalData || differentServer) {
            tokenStore.clear()
            downloadManager.close()
            downloadScheduler.cancelAll()
            bookUploadScheduler.cancelAll()
            clearLocalFiles()
            rebuildDatabase()
        }
        tokenStore.save(token)
        sessionStore.save(
            Session(
                origin = normalisedOrigin,
                deviceName = deviceName.trim(),
                accountState = AccountState.SignedIn,
                accountId = resolvedAccountId,
            ),
        )
        ensureSyncEngine(normalisedOrigin, resolvedAccountId)
        scheduler.ensureScheduled()
        mutableLaunchState.value = LaunchState.Home(null)
        pendingOpenSync = false
        requestSync()
        requestCaptureSync()
        schedulePendingBookUploads()
    }

    /**
     * Unpairing stops the old engine, deletes the database, files, token and
     * keys, then returns to Connect. WorkManager's periodic sync is cancelled.
     * It runs to the end in the app scope.
     */
    suspend fun unpair() {
        scope
            .async {
                graphMutex.withLock {
                    doUnpair()
                }
            }.await()
    }

    private suspend fun doUnpair() {
        stopGraph()
        scheduler.cancel()
        downloadManager.close()
        downloadScheduler.cancelAll()
        bookUploadScheduler.cancelAll()
        tokenStore.clear()
        tokenStore.deleteKey()
        pairingKeyManager.deleteKey()
        clearLocalFiles()
        sessionStore.clear()
        closeDatabaseAndDelete()
        reopenDatabases()
        mutableLaunchState.value = LaunchState.Connect
    }

    private suspend fun rebuildDatabase() {
        stopGraph()
        closeDatabaseAndDelete()
        reopenDatabases()
    }

    private fun reopenDatabases() {
        database = openDatabase(appContext, databaseName)
        captureDatabase = openCaptureDatabase(appContext, captureDatabaseName)
        openBooks = OpenBooks()
        bindRepositories()
    }

    private fun closeDatabaseAndDelete() {
        runCatching { database.close() }
        runCatching { appContext.deleteDatabase(databaseName) }
        runCatching { captureDatabase.close() }
        runCatching { appContext.deleteDatabase(captureDatabaseName) }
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
        const val DOWNLOAD_BUFFER_BYTES = 16 * 1024
    }
}
