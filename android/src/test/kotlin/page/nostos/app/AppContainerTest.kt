package page.nostos.app

import android.app.Application
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import page.nostos.app.data.AndroidPairingKeyManager
import page.nostos.app.data.AndroidSessionStore
import page.nostos.app.data.AndroidTokenStore
import page.nostos.app.data.DeviceNameProvider
import page.nostos.app.data.ThemeStore
import page.nostos.app.readalong.ReadAlongPresentResult
import page.nostos.app.readalong.ReadAlongReader
import page.nostos.app.testing.TestTokenKeyProvider
import page.nostos.shared.auth.AccountState
import page.nostos.shared.auth.Session
import page.nostos.shared.auth.SessionStore
import page.nostos.shared.protocol.SyncMapCueDto
import page.nostos.shared.repository.AnnotationDraft
import page.nostos.shared.repository.LocalFileState
import page.nostos.shared.sync.SyncResult
import page.nostos.shared.util.LocalClock
import java.io.File
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AppContainerTest {
    private lateinit var context: Application
    private val dbCounter = AtomicInteger(0)

    private class FakeServer {
        val requests: MutableList<Pair<String, String>> =
            Collections.synchronizedList(mutableListOf())
        val requestFlow = MutableSharedFlow<Pair<String, String>>(extraBufferCapacity = 64)

        @Volatile
        var unauthorized = false

        /** JSON array body for the library page. */
        @Volatile
        var libraryBooksJson = "[]"

        /** Hold a file download open until completed. */
        @Volatile
        var fileGate: CompletableDeferred<Unit>? = null

        /** JSON feature list returned by capabilities. */
        @Volatile
        var capabilitiesFeatures: String =
            """["pairing","topics","annotations","progress","files","library","collections"]"""

        /** JSON body answered by locate-audio. */
        @Volatile
        var locateAudioJson: String =
            """{"located":true,"positionSeconds":222.0,"probes":1,"score":0.9,"anchorStored":true}"""

        /** JSON body answered by locate-text. */
        @Volatile
        var locateTextJson: String =
            """{"located":true,"score":0.9,"pdf":{"pageIndex":4,"pageNumber":5,"textOffset":0}}"""

        val locatePaths: MutableList<String> = Collections.synchronizedList(mutableListOf())
        val locateBodies: MutableList<String> = Collections.synchronizedList(mutableListOf())

        /** Optional hook to block or inspect the mock transport before it answers. */
        var beforeAnswer: (suspend (path: String) -> Unit)? = null

        private fun record(
            method: String,
            path: String,
        ) {
            val entry = method to path
            requests += entry
            requestFlow.tryEmit(entry)
        }

        fun newEngine(): HttpClientEngine =
            MockEngine { request ->
                val path = request.url.encodedPath
                record(request.method.value, path)
                beforeAnswer?.invoke(path)
                if (unauthorized && path.startsWith("/mobile/v1/") && path != "/mobile/v1/capabilities") {
                    return@MockEngine respond(
                        """{"error":"missing or invalid token"}""",
                        HttpStatusCode.Unauthorized,
                        headersOf(HttpHeaders.ContentType, "application/json"),
                    )
                }
                when {
                    path == "/mobile/v1/capabilities" -> {
                        respond(
                            """{"protocol":"1","server_version":"1.4.2","features":$capabilitiesFeatures}""",
                            HttpStatusCode.OK,
                            headersOf(HttpHeaders.ContentType, "application/json"),
                        )
                    }

                    path.endsWith("/alignment/locate-audio") -> {
                        locatePaths += path
                        locateBodies += request.body.toByteArray().decodeToString()
                        respond(
                            locateAudioJson,
                            HttpStatusCode.OK,
                            headersOf(HttpHeaders.ContentType, "application/json"),
                        )
                    }

                    path.endsWith("/alignment/locate-text") -> {
                        locatePaths += path
                        locateBodies += request.body.toByteArray().decodeToString()
                        respond(
                            locateTextJson,
                            HttpStatusCode.OK,
                            headersOf(HttpHeaders.ContentType, "application/json"),
                        )
                    }

                    path == "/mobile/v1/topics/sync" -> {
                        respond(
                            """{"topic_kinds":[],"topics":[],"remapped_ids":{},"cursor":"2026-12-22T12:00:00Z","kinds_cursor":"2026-12-22T12:00:00Z"}""",
                            HttpStatusCode.OK,
                            headersOf(HttpHeaders.ContentType, "application/json"),
                        )
                    }

                    path == "/mobile/v1/annotations/sync" -> {
                        respond(
                            """{"annotations":[],"cursor":"2026-12-22T12:00:00Z"}""",
                            HttpStatusCode.OK,
                            headersOf(HttpHeaders.ContentType, "application/json"),
                        )
                    }

                    path == "/mobile/v1/progress/sync" -> {
                        respond(
                            """{"entries":[],"cursor":"2026-12-22T12:00:00Z"}""",
                            HttpStatusCode.OK,
                            headersOf(HttpHeaders.ContentType, "application/json"),
                        )
                    }

                    path == "/mobile/v1/library/revision" -> {
                        respond(
                            """{"revision":"rev-1"}""",
                            HttpStatusCode.OK,
                            headersOf(HttpHeaders.ContentType, "application/json"),
                        )
                    }

                    path == "/mobile/v1/library" -> {
                        respond(
                            """{"revision":"rev-1","books":$libraryBooksJson,"next":null}""",
                            HttpStatusCode.OK,
                            Headers.build {
                                append(HttpHeaders.ContentType, "application/json")
                                append(HttpHeaders.ETag, "\"tag-1\"")
                                append("X-Nostos-Revision", "rev-1")
                            },
                        )
                    }

                    path.startsWith("/mobile/v1/books/") && path.endsWith("/file") -> {
                        fileGate?.await()
                        respond(
                            "book bytes".toByteArray(),
                            HttpStatusCode.OK,
                            headersOf(HttpHeaders.ContentType, "application/octet-stream"),
                        )
                    }

                    path == "/mobile/v1/collections" -> {
                        respond(
                            """{"revision":"rev-1","collections":[]}""",
                            HttpStatusCode.OK,
                            Headers.build {
                                append(HttpHeaders.ContentType, "application/json")
                                append(HttpHeaders.ETag, "\"ctag-1\"")
                                append("X-Nostos-Revision", "rev-1")
                            },
                        )
                    }

                    else -> {
                        respond("", HttpStatusCode.NotFound, headersOf())
                    }
                }
            }
    }

    private class Kit(
        val container: AppContainer,
        val server: FakeServer,
        val keys: TestTokenKeyProvider,
        val tokenStore: AndroidTokenStore,
        val sessionStore: SessionStore,
        val scope: CoroutineScope,
        val dbName: String,
    )

    private class CountingSessionStore(
        private val delegate: SessionStore,
    ) : SessionStore {
        val loads = AtomicInteger(0)

        override val state get() = delegate.state

        override suspend fun load(): Session? {
            loads.incrementAndGet()
            return delegate.load()
        }

        override suspend fun save(session: Session) = delegate.save(session)

        override suspend fun setAccountState(state: AccountState) = delegate.setAccountState(state)

        override suspend fun clear() = delegate.clear()
    }

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        context
            .getSharedPreferences("nostos_session", Application.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        context
            .getSharedPreferences("nostos_preferences", Application.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        File(context.noBackupFilesDir, "device_token.bin").delete()
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
    }

    @After
    fun tearDown() {
        runCatching { WorkManager.getInstance(context).cancelAllWork() }
    }

    private fun createKit(
        session: Session? = null,
        token: String? = null,
        server: FakeServer = FakeServer(),
        wrapSessionStore: ((SessionStore) -> SessionStore)? = null,
        clock: LocalClock = LocalClock { 1_790_000_000_000L },
    ): Kit {
        val dbName = "container-test-${dbCounter.incrementAndGet()}.db"
        val keys = TestTokenKeyProvider()
        val realSessionStore = AndroidSessionStore(context)
        val tokenStore = AndroidTokenStore(context, keys)
        // Seed the stores before initialize so the app starts as a paired phone.
        runBlocking {
            if (session != null) realSessionStore.save(session)
            if (token != null) tokenStore.save(token)
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val sessionStore = wrapSessionStore?.invoke(realSessionStore) ?: realSessionStore
        val container =
            AppContainer(
                context = context,
                scope = scope,
                sessionStore = sessionStore,
                tokenStore = tokenStore,
                themeStore = ThemeStore(context),
                pairingKeyManager = AndroidPairingKeyManager(context),
                deviceNameProvider = DeviceNameProvider { "Pixel 10" },
                engineFactory = { server.newEngine() },
                clock = clock,
                databaseName = dbName,
                openDatabase = { testContext, name ->
                    page.nostos.shared.store
                        .openNostosDatabase(testContext, name, AndroidSQLiteDriver())
                },
                captureDatabaseName = "$dbName-capture",
                openCaptureDatabase = { testContext, name ->
                    page.nostos.shared.store
                        .openCaptureDatabase(testContext, name, AndroidSQLiteDriver())
                },
            )
        return Kit(container, server, keys, tokenStore, sessionStore, scope, dbName)
    }

    private fun pairedSession(origin: String = "https://nostos.test") =
        Session(origin = origin, deviceName = "Pixel 10", accountState = AccountState.SignedIn)

    private suspend fun awaitSyncSuccess(kit: Kit) {
        withTimeout(10_000) {
            kit.container.syncStatus.first { !it.running && it.lastSuccessAtMillis != null }
        }
    }

    private suspend fun expectRequest(
        kit: Kit,
        path: String,
        action: suspend () -> Unit,
    ) = coroutineScope {
        val waiter =
            async(start = CoroutineStart.UNDISPATCHED) {
                withTimeout(10_000) {
                    kit.server.requestFlow.first { it.second == path }
                }
            }
        action()
        waiter.await()
    }

    @Test
    fun doubleTapDownloadsOnceAndWritesASafeFileName(): Unit =
        runBlocking {
            val bookId = "019b6f3e-4444-7000-8000-000000000101"
            val server =
                FakeServer().apply {
                    libraryBooksJson =
                        """[{"id":"$bookId","work_id":"$bookId","type":"ebook","title":"Safe Book","author":"A. Author","format":"epub","has_file":true}]"""
                    fileGate = CompletableDeferred()
                }
            val kit = createKit(session = pairedSession(), token = "tok-1", server = server)
            try {
                kit.container.initialize()
                kit.container.requestSync()
                awaitSyncSuccess(kit)
                assertNotNull(
                    kit.container.libraryRepository
                        .observeBookDetail(bookId)
                        .first(),
                )

                val fileRequested =
                    async(start = CoroutineStart.UNDISPATCHED) {
                        withTimeout(10_000) {
                            kit.server.requestFlow.first { it.second.endsWith("/$bookId/file") }
                        }
                    }
                val first = kit.container.requestBookDownload(bookId)
                val second = kit.container.requestBookDownload(bookId)
                assertSame(first, second)
                withTimeout(10_000) { fileRequested.await() }
                kit.server.fileGate?.complete(Unit)
                withTimeout(10_000) { first.join() }
                withTimeout(10_000) { second.join() }

                assertEquals(1, kit.server.requests.count { it.second.endsWith("/$bookId/file") })
                val file =
                    kit.container.libraryRepository
                        .observeLocalFile(bookId)
                        .first()!!
                assertEquals(LocalFileState.Done, file.state)
                assertTrue(File(File(context.filesDir, AppContainer.BOOK_FILES_DIR), "$bookId.epub").isFile)
            } finally {
                kit.scope.cancel()
            }
        }

    @Test
    fun freshInstallOpensOnConnect(): Unit =
        runBlocking {
            val kit = createKit()
            try {
                kit.container.initialize()
                assertEquals(LaunchState.Connect, kit.container.launchState.value)
                assertNull(kit.container.syncEngine)
                assertNull(kit.sessionStore.load())
            } finally {
                kit.scope.cancel()
            }
        }

    @Test
    fun pairedPhoneOpensOnHomeAndProgressRepositoryAndSyncEngineShareOneOpenBooks(): Unit =
        runBlocking {
            val kit = createKit(session = pairedSession(), token = "tok-1")
            try {
                kit.container.initialize()
                assertEquals(LaunchState.Home(null), kit.container.launchState.value)
                assertNotNull(kit.container.syncEngine)
                assertSame(kit.container.openBooks, kit.container.progressRepository.openBooks)
                assertSame(kit.container.openBooks, kit.container.syncEngine!!.openBooks)
                // Marking a book open through the repository is visible to sync.
                kit.container.progressRepository.openBook("book-1")
                assertTrue(
                    kit.container.syncEngine!!
                        .openBooks
                        .isOpen("book-1"),
                )
            } finally {
                kit.scope.cancel()
            }
        }

    @Test
    fun pairingSameServerKeepsLocalNotesAndOutboxAndSyncsThem(): Unit =
        runBlocking {
            val kit = createKit()
            try {
                kit.container.initialize()
                val noteId =
                    kit.container.annotationRepository.save(
                        AnnotationDraft(
                            bookId = "019b6f3e-4444-7000-8000-000000000001",
                            selectedText = "Quote",
                            content = "A local note",
                            cfiRange = "epubcfi(/6/2!/4/2,/1:0,/1:5)",
                        ),
                    )
                assertEquals(
                    1,
                    kit.container.accountRepository
                        .observePendingChanges()
                        .first(),
                )

                kit.container.completePairing("https://nostos.test", "Pixel 10", "tok-1", replaceLocalData = false)
                awaitSyncSuccess(kit)
                assertEquals(LaunchState.Home(null), kit.container.launchState.value)
                assertEquals("tok-1", kit.tokenStore.load())
                assertEquals("https://nostos.test", kit.sessionStore.load()?.origin)
                assertEquals(
                    "A local note",
                    kit.container.annotationRepository
                        .get(noteId)
                        ?.content,
                )
                assertEquals(
                    0,
                    kit.container.accountRepository
                        .observePendingChanges()
                        .first(),
                )
                assertTrue(kit.server.requests.any { it.second == "/mobile/v1/annotations/sync" })
                assertTrue(kit.server.requests.any { it.second == "/mobile/v1/library" })
                assertTrue(kit.server.requests.any { it.second == "/mobile/v1/collections" })
            } finally {
                kit.scope.cancel()
            }
        }

    @Test
    fun signedOutByServerKeepsLocalDataAndPairingAgainSendsOutbox(): Unit =
        runBlocking {
            val kit = createKit(session = pairedSession(), token = "tok-1")
            try {
                kit.container.initialize()
                val noteId =
                    kit.container.annotationRepository.save(
                        AnnotationDraft(
                            bookId = "019b6f3e-4444-7000-8000-000000000001",
                            content = "Kept through 401",
                            selectedText = "Quote",
                            cfiRange = "epubcfi(/6/2!/4/2,/1:0,/1:5)",
                        ),
                    )
                kit.server.unauthorized = true
                kit.container.requestSync()
                withTimeout(10_000) {
                    kit.container.syncStatus.first { it.signedOutByServer }
                }
                withTimeout(10_000) {
                    kit.container.launchState.first { it == LaunchState.Home(ReconnectReason.SignedOutByServer) }
                }
                assertNull(kit.tokenStore.load())
                assertEquals(
                    "Kept through 401",
                    kit.container.annotationRepository
                        .get(noteId)
                        ?.content,
                )
                assertEquals(
                    1,
                    kit.container.accountRepository
                        .observePendingChanges()
                        .first(),
                )

                kit.server.unauthorized = false
                kit.container.completePairing("https://nostos.test", "Pixel 10", "tok-2", replaceLocalData = false)
                awaitSyncSuccess(kit)
                assertEquals(LaunchState.Home(null), kit.container.launchState.value)
                assertEquals(
                    "Kept through 401",
                    kit.container.annotationRepository
                        .get(noteId)
                        ?.content,
                )
                assertEquals(
                    0,
                    kit.container.accountRepository
                        .observePendingChanges()
                        .first(),
                )
                assertEquals("tok-2", kit.tokenStore.load())
            } finally {
                kit.scope.cancel()
            }
        }

    @Test
    fun differentServerWipesLocalDataAfterConfirmation(): Unit =
        runBlocking {
            val kit = createKit()
            try {
                kit.container.initialize()
                val noteId =
                    kit.container.annotationRepository.save(
                        AnnotationDraft(bookId = "book-1", content = "Old server note", selectedText = "Quote"),
                    )
                kit.container.completePairing("https://nostos.test", "Pixel 10", "tok-1", replaceLocalData = false)
                awaitSyncSuccess(kit)
                assertNotNull(kit.container.annotationRepository.get(noteId))
                val oldFile = File(context.filesDir, "${AppContainer.BOOK_FILES_DIR}/old-server.epub")
                oldFile.parentFile?.mkdirs()
                oldFile.writeText("old server book")

                kit.container.completePairing("https://other.test", "Pixel 10", "tok-other", replaceLocalData = false)
                awaitSyncSuccess(kit)
                assertNull("old server note is removed", kit.container.annotationRepository.get(noteId))
                assertFalse("old server files are removed", oldFile.exists())
                assertEquals(
                    0,
                    kit.container.accountRepository
                        .observePendingChanges()
                        .first(),
                )
                assertEquals("https://other.test", kit.sessionStore.load()?.origin)
                assertEquals("tok-other", kit.tokenStore.load())
                assertEquals(LaunchState.Home(null), kit.container.launchState.value)
            } finally {
                kit.scope.cancel()
            }
        }

    @Test
    fun keyLostAsksToConnectAgainAndKeepsLocalNotesAndOutbox(): Unit =
        runBlocking {
            val kit = createKit(session = pairedSession(), token = null)
            try {
                kit.container.initialize()
                assertEquals(LaunchState.Home(ReconnectReason.KeyUnavailable), kit.container.launchState.value)
                val noteId =
                    kit.container.annotationRepository.save(
                        AnnotationDraft(bookId = "book-1", content = "Still here", selectedText = "Quote"),
                    )
                assertEquals(
                    "Still here",
                    kit.container.annotationRepository
                        .get(noteId)
                        ?.content,
                )
                assertEquals(
                    1,
                    kit.container.accountRepository
                        .observePendingChanges()
                        .first(),
                )
                assertTrue(kit.server.requests.none { it.second == "/mobile/v1/topics/sync" })
            } finally {
                kit.scope.cancel()
            }
        }

    @Test
    fun unpairDeletesDatabaseFilesTokenAndKeysAndReturnsToConnect(): Unit =
        runBlocking {
            val kit = createKit(session = pairedSession(), token = "tok-1")
            try {
                kit.container.initialize()
                val noteId =
                    kit.container.annotationRepository.save(
                        AnnotationDraft(bookId = "book-1", content = "To delete", selectedText = "Quote"),
                    )
                val bookFile = File(context.filesDir, "${AppContainer.BOOK_FILES_DIR}/sample.epub")
                bookFile.parentFile?.mkdirs()
                bookFile.writeText("book bytes")
                val otherFile = File(context.filesDir, "other.txt").apply { writeText("other") }
                assertTrue(context.getDatabasePath(kit.dbName).isFile)
                assertTrue(File(context.noBackupFilesDir, "device_token.bin").isFile)

                kit.container.unpair()

                assertEquals(LaunchState.Connect, kit.container.launchState.value)
                assertNull(kit.sessionStore.load())
                assertNull(kit.tokenStore.load())
                assertTrue(kit.keys.deleted)
                assertFalse("book files are deleted", bookFile.exists())
                assertFalse("local files are deleted", otherFile.exists())
                assertNull("notes are deleted", kit.container.annotationRepository.get(noteId))
                assertTrue(
                    kit.container.libraryRepository
                        .observeLibrary(limit = 10)
                        .first()
                        .isEmpty(),
                )
                assertEquals(
                    0,
                    kit.container.accountRepository
                        .observePendingChanges()
                        .first(),
                )
                assertNull(kit.container.syncEngine)
                // The fresh database still works after unpairing.
                val freshId =
                    kit.container.annotationRepository.save(
                        AnnotationDraft(bookId = "book-2", content = "After unpair", selectedText = "Quote"),
                    )
                assertNotNull(kit.container.annotationRepository.get(freshId))
            } finally {
                kit.scope.cancel()
            }
        }

    @Test
    fun workerSyncAwaitsInitializeAndThenSyncsThePairedPhone(): Unit =
        runBlocking {
            val kit = createKit(session = pairedSession(), token = "tok-1")
            try {
                // Process started by WorkManager: initialize has not finished yet.
                assertEquals(LaunchState.Loading, kit.container.launchState.value)
                val result = kit.container.runWorkerSync()
                assertTrue("expected a real sync, got $result", result is SyncResult.Success)
                assertEquals(LaunchState.Home(null), kit.container.launchState.value)
                assertTrue(kit.server.requests.any { it.second == "/mobile/v1/topics/sync" })
                assertEquals("tok-1", kit.tokenStore.load())
            } finally {
                kit.scope.cancel()
            }
        }

    @Test
    fun initializeRunsOnceWhenCalledConcurrently(): Unit =
        runBlocking {
            var counter: CountingSessionStore? = null
            val kit =
                createKit(
                    wrapSessionStore = { delegate ->
                        CountingSessionStore(delegate).also { counter = it }
                    },
                )
            try {
                coroutineScope {
                    val first = async(Dispatchers.Default) { kit.container.initialize() }
                    val second = async(Dispatchers.Default) { kit.container.initialize() }
                    first.await()
                    second.await()
                }
                assertEquals(1, counter!!.loads.get())
                assertEquals(LaunchState.Connect, kit.container.launchState.value)
                assertNull(kit.container.syncEngine)
            } finally {
                kit.scope.cancel()
            }
        }

    @Test
    fun completePairingSavesTheAccountIdAndAnotherAccountNeedsConfirmation(): Unit =
        runBlocking {
            val kit = createKit()
            try {
                kit.container.initialize()
                kit.container.completePairing(
                    "https://nostos.test",
                    "Pixel 10",
                    "tok-1",
                    replaceLocalData = false,
                    accountId = "account-1",
                )
                awaitSyncSuccess(kit)
                assertEquals("account-1", kit.sessionStore.load()?.accountId)
                val noteId =
                    kit.container.annotationRepository.save(
                        AnnotationDraft(bookId = "book-1", content = "Account one note", selectedText = "Quote"),
                    )

                // The UI asks first; an unconfirmed account switch must not save
                // the token or touch local data.
                var refused = false
                try {
                    kit.container.completePairing(
                        "https://nostos.test",
                        "Pixel 10",
                        "tok-2",
                        replaceLocalData = false,
                        accountId = "account-2",
                    )
                } catch (expected: page.nostos.shared.protocol.NostosError.LocalFailure) {
                    refused = true
                }
                assertTrue("unconfirmed switch is refused", refused)
                assertEquals("account-1", kit.sessionStore.load()?.accountId)
                assertEquals("tok-1", kit.tokenStore.load())
                assertEquals(
                    "Account one note",
                    kit.container.annotationRepository
                        .get(noteId)
                        ?.content,
                )

                kit.container.completePairing(
                    "https://nostos.test",
                    "Pixel 10",
                    "tok-2",
                    replaceLocalData = true,
                    accountId = "account-2",
                )
                awaitSyncSuccess(kit)
                assertEquals("account-2", kit.sessionStore.load()?.accountId)
                assertEquals("tok-2", kit.tokenStore.load())
                assertNull(kit.container.annotationRepository.get(noteId))
            } finally {
                kit.scope.cancel()
            }
        }

    @Test
    fun unpairCancelsAndJoinsRunningSyncBeforeDeleting(): Unit =
        runBlocking {
            val kit = createKit(session = pairedSession(), token = "tok-1")
            try {
                kit.container.initialize()
                val started = CompletableDeferred<Unit>()
                val gate = CompletableDeferred<Unit>()
                kit.server.beforeAnswer = { path ->
                    if (path == "/mobile/v1/topics/sync") {
                        started.complete(Unit)
                        gate.await()
                    }
                }
                val workerSync = async(Dispatchers.Default) { kit.container.runWorkerSync() }
                withTimeout(10_000) { started.await() }

                withTimeout(10_000) { kit.container.unpair() }
                val stoppedSync = withTimeout(10_000) { workerSync.await() }
                assertFalse(
                    "old engine sync is stopped, got $stoppedSync",
                    stoppedSync is SyncResult.Success,
                )
                assertEquals(LaunchState.Connect, kit.container.launchState.value)
                assertNull(kit.container.syncEngine)
                assertNull(kit.sessionStore.load())
                assertNull(kit.tokenStore.load())
                gate.complete(Unit)
            } finally {
                kit.scope.cancel()
            }
        }

    @Test
    fun rePairStopsTheOldSyncBeforeSavingTheNewToken(): Unit =
        runBlocking {
            val kit = createKit(session = pairedSession(), token = "tok-1")
            try {
                kit.container.initialize()
                val started = CompletableDeferred<Unit>()
                val gate = CompletableDeferred<Unit>()
                kit.server.beforeAnswer = { path ->
                    if (path == "/mobile/v1/topics/sync") {
                        started.complete(Unit)
                        gate.await()
                    }
                }
                val oldSync = async(Dispatchers.Default) { kit.container.runWorkerSync() }
                withTimeout(10_000) { started.await() }

                kit.container.completePairing(
                    "https://nostos.test",
                    "Pixel 10",
                    "tok-2",
                    replaceLocalData = false,
                    accountId = "account-1",
                )
                withTimeout(10_000) { oldSync.await() }
                assertEquals("tok-2", kit.tokenStore.load())
                assertEquals("account-1", kit.sessionStore.load()?.accountId)
                assertEquals(LaunchState.Home(null), kit.container.launchState.value)
                gate.complete(Unit)
            } finally {
                kit.scope.cancel()
            }
        }

    @Test
    fun completePairingAndUnpairFinishInTheAppScopeWhenTheCallerIsCancelled(): Unit =
        runBlocking {
            val kit = createKit()
            try {
                kit.container.initialize()
                val pairingCaller = CoroutineScope(Job() + Dispatchers.Unconfined)
                pairingCaller.launch(start = CoroutineStart.UNDISPATCHED) {
                    kit.container.completePairing(
                        "https://nostos.test",
                        "Pixel 10",
                        "tok-1",
                        replaceLocalData = false,
                        accountId = "account-1",
                    )
                }
                pairingCaller.cancel()
                withTimeout(10_000) {
                    kit.container.launchState.first { it == LaunchState.Home(null) }
                }
                assertEquals("tok-1", kit.tokenStore.load())
                assertEquals("account-1", kit.sessionStore.load()?.accountId)

                val unpairCaller = CoroutineScope(Job() + Dispatchers.Unconfined)
                unpairCaller.launch(start = CoroutineStart.UNDISPATCHED) {
                    kit.container.unpair()
                }
                unpairCaller.cancel()
                withTimeout(10_000) {
                    kit.container.launchState.first { it == LaunchState.Connect }
                }
                assertNull(kit.sessionStore.load())
                assertNull(kit.tokenStore.load())
            } finally {
                kit.scope.cancel()
            }
        }

    @Test
    fun syncRunsOnAppOpenNetworkReturnAndShortlyAfterAnEdit(): Unit =
        runBlocking {
            val kit = createKit(session = pairedSession(), token = "tok-1")
            try {
                kit.container.initialize()
                assertTrue(
                    "initializing alone waits until the app opens",
                    kit.server.requests.none { it.second == "/mobile/v1/topics/sync" },
                )

                expectRequest(kit, "/mobile/v1/topics/sync") {
                    kit.container.onAppOpened()
                }
                withTimeout(10_000) { kit.container.syncStatus.first { !it.running } }

                expectRequest(kit, "/mobile/v1/topics/sync") {
                    kit.container.onNetworkReturned()
                }
                withTimeout(10_000) { kit.container.syncStatus.first { !it.running } }

                // The debounce is short (2 s); wait for the sync event instead of sleeping.
                expectRequest(kit, "/mobile/v1/topics/sync") {
                    kit.container.annotationRepository.save(
                        AnnotationDraft(bookId = "book-1", content = "Edited", selectedText = "Quote"),
                    )
                }
                withTimeout(10_000) {
                    kit.container.accountRepository
                        .observePendingChanges()
                        .first { it == 0 }
                }
            } finally {
                kit.scope.cancel()
            }
        }

    @Test
    fun continueInEditionUsesOnDemandLocateLookupsBeforePercentageMath(): Unit =
        runBlocking {
            val textId = "019b6f3e-4444-7000-8000-000000000201"
            val audioId = "019b6f3e-4444-7000-8000-000000000202"
            val server =
                FakeServer().apply {
                    capabilitiesFeatures =
                        """["pairing","topics","annotations","progress","files","library","collections","read_along"]"""
                    libraryBooksJson =
                        """[{"id":"$textId","work_id":"work-1","type":"ebook","title":"Dune","format":"epub","has_file":true},""" +
                        """{"id":"$audioId","work_id":"work-1","type":"audiobook","title":"Dune","duration_seconds":600.0,"has_file":true}]"""
                    locateAudioJson =
                        """{"located":true,"positionSeconds":222.0,"probes":2,"score":0.9,"anchorStored":true}"""
                    locateTextJson =
                        """{"located":true,"score":0.9,"pdf":{"pageIndex":4,"pageNumber":5,"textOffset":0}}"""
                }
            val kit = createKit(session = pairedSession(), token = "tok-1", server = server)
            val reader =
                object : ReadAlongReader {
                    override fun textBookId(): String = textId

                    override fun canSyncText(): Boolean = true

                    override fun setActive(active: Boolean) = Unit

                    override fun end() = Unit

                    override suspend fun presentCue(
                        cue: SyncMapCueDto?,
                        followPage: Boolean,
                        force: Boolean,
                    ): ReadAlongPresentResult = ReadAlongPresentResult.PresentedOffScreen

                    override suspend fun cueAtVisiblePage(cues: List<SyncMapCueDto>): SyncMapCueDto? = null

                    override suspend fun visibleExcerpt(): String? = "Call me Ishmael. Some years ago."
                }
            try {
                kit.container.initialize()
                kit.container.requestSync()
                awaitSyncSuccess(kit)
                kit.container.readAlongSession.attach(reader)
                kit.container.progressRepository.save(textId, "epubcfi(/6/2!/4/2,/1:0)", 25.0)

                val toAudio = kit.container.continueInEdition(textId, audioId)
                assertNotNull(toAudio)
                assertEquals(222.0, toAudio?.positionSeconds ?: 0.0, 0.001)
                assertEquals(
                    222.0,
                    kit.container.progressRepository
                        .get(audioId)
                        ?.positionSeconds ?: 0.0,
                    0.001,
                )
                assertTrue(server.locatePaths.last().endsWith("/books/$textId/alignment/locate-audio"))
                assertTrue(server.locateBodies.last().contains("\"target_book_id\":\"$audioId\""))
                assertTrue(server.locateBodies.last().contains("Call me Ishmael."))

                kit.container.progressRepository.saveAudio(audioId, 300.0, 600.0)
                val toEbook = kit.container.openPairedEbookFromPlayer(audioId, textId)
                assertNotNull(toEbook)
                assertTrue(server.locatePaths.last().endsWith("/books/$audioId/alignment/locate-text"))
                assertTrue(server.locateBodies.last().contains("\"target_book_id\":\"$textId\""))
                assertTrue(server.locateBodies.last().contains("\"position_seconds\":300.0"))
                assertEquals(
                    50.0,
                    kit.container.progressRepository
                        .get(textId)
                        ?.percent ?: 0.0,
                    0.001,
                )
                val locator =
                    kit.container.progressRepository
                        .get(textId)
                        ?.locator
                        .orEmpty()
                assertTrue(locator, locator.contains("\"pageNumber\":5"))
            } finally {
                kit.container.readAlongSession.detach(reader)
                kit.scope.cancel()
            }
        }

    @Test
    fun switchingToTheEpubHandsOverTheHeardSentence(): Unit =
        runBlocking {
            val textId = "019b6f3e-4444-7000-8000-000000000231"
            val audioId = "019b6f3e-4444-7000-8000-000000000232"
            val server =
                FakeServer().apply {
                    capabilitiesFeatures =
                        """["pairing","topics","annotations","progress","files","library","collections","read_along"]"""
                    libraryBooksJson =
                        """[{"id":"$textId","work_id":"work-1","type":"ebook","title":"Dune","format":"epub","has_file":true},""" +
                        """{"id":"$audioId","work_id":"work-1","type":"audiobook","title":"Dune","duration_seconds":600.0,"has_file":true}]"""
                    locateTextJson =
                        """{"located":true,"score":0.9,"sourceText":"Fear is the mind-killer.",""" +
                        """"locator":{"spineIndex":3,"resourceHref":"c3.xhtml","cfi":null,"textOffset":4210}}"""
                }
            val kit = createKit(session = pairedSession(), token = "tok-1", server = server)
            try {
                kit.container.initialize()
                kit.container.requestSync()
                awaitSyncSuccess(kit)
                kit.container.progressRepository.saveAudio(audioId, 300.0, 600.0)

                assertNotNull(kit.container.continueInEdition(audioId, textId))

                val locator =
                    kit.container.progressRepository
                        .get(textId)
                        ?.locator
                        .orEmpty()
                assertEquals("epubcfi(/6/8)", locator)
                val heard = kit.container.heardSentenceFor(textId, locator)
                assertEquals(4210, heard?.offset)
                assertEquals("Fear is the mind-killer.", heard?.quote)
                assertNull("another place is not the heard one", kit.container.heardSentenceFor(textId, "epubcfi(/6/8!/4/2)"))
                assertNull(kit.container.heardSentenceFor(audioId, locator))
            } finally {
                kit.scope.cancel()
            }
        }

    @Test
    fun theAudiobookContinuesFromThePageAndAFinishedEbookLeavesItAlone(): Unit =
        runBlocking {
            val textId = "019b6f3e-4444-7000-8000-000000000221"
            val audioId = "019b6f3e-4444-7000-8000-000000000222"
            val server =
                FakeServer().apply {
                    libraryBooksJson =
                        """[{"id":"$textId","work_id":"work-1","type":"ebook","title":"Dune","format":"epub","has_file":true},""" +
                        """{"id":"$audioId","work_id":"work-1","type":"audiobook","title":"Dune","duration_seconds":600.0,"has_file":true}]"""
                }
            var now = 1_790_000_000_000L
            val kit =
                createKit(session = pairedSession(), token = "tok-1", server = server, clock = LocalClock { now })
            try {
                kit.container.initialize()
                kit.container.requestSync()
                awaitSyncSuccess(kit)
                val progress = kit.container.progressRepository
                progress.save(textId, "phone:25", 25.0)
                now += 60_000L
                progress.saveAudio(audioId, 300.0, 600.0)

                assertEquals(
                    "the page is the place, also when the audiobook was used later",
                    150.0,
                    kit.container.continueInEdition(textId, audioId)?.positionSeconds ?: 0.0,
                    0.001,
                )
                assertEquals(150.0, progress.get(audioId)?.positionSeconds ?: 0.0, 0.001)

                now += 60_000L
                progress.save(textId, "phone:100", 100.0)
                assertEquals(
                    "a finished ebook does not send the audiobook to its end",
                    150.0,
                    kit.container.continueInEdition(textId, audioId)?.positionSeconds ?: 0.0,
                    0.001,
                )
                assertEquals(25.0, progress.get(audioId)?.percent ?: 0.0, 0.001)
            } finally {
                kit.scope.cancel()
            }
        }

    @Test
    fun lookupEditionHandoffSkipsSavingQueueingAndSync(): Unit =
        runBlocking {
            val textId = "019b6f3e-4444-7000-8000-000000000211"
            val audioId = "019b6f3e-4444-7000-8000-000000000212"
            val server =
                FakeServer().apply {
                    libraryBooksJson =
                        """[{"id":"$textId","work_id":"work-1","type":"ebook","title":"Dune","format":"epub","has_file":true},""" +
                        """{"id":"$audioId","work_id":"work-1","type":"audiobook","title":"Dune","duration_seconds":600.0,"has_file":true}]"""
                }
            val kit = createKit(session = pairedSession(), token = "tok-1", server = server)
            try {
                kit.container.initialize()
                kit.container.requestSync()
                awaitSyncSuccess(kit)
                kit.container.progressRepository.save(textId, "phone:25", 25.0)

                val toAudio = kit.container.continueInEdition(textId, audioId, lookupMode = true)
                assertNotNull(toAudio)
                assertEquals(25.0, toAudio?.percent ?: 0.0, 0.001)
                assertEquals(150.0, toAudio?.positionSeconds ?: 0.0, 0.001)
                assertNull(
                    "lookup editions must not write the target audio progress",
                    kit.container.progressRepository.get(audioId),
                )

                val savedText = kit.container.progressRepository.get(textId)
                kit.container.progressRepository.saveAudio(audioId, 300.0, 600.0)
                val toEbook = kit.container.openPairedEbookFromPlayer(audioId, textId, lookupMode = true)
                assertNotNull(toEbook)
                assertEquals(50.0, toEbook?.percent ?: 0.0, 0.001)
                val after = kit.container.progressRepository.get(textId)
                assertEquals("phone:25", after?.locator)
                assertEquals(25.0, after?.percent ?: 0.0, 0.001)
                assertEquals(savedText?.locator, after?.locator)
                assertEquals(
                    300.0,
                    kit.container.progressRepository
                        .get(audioId)
                        ?.positionSeconds ?: 0.0,
                    0.001,
                )
            } finally {
                kit.scope.cancel()
            }
        }
}
