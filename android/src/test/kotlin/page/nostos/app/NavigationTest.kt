package page.nostos.app

import android.app.Application
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowNetworkCapabilities
import page.nostos.app.data.AndroidPairingKeyManager
import page.nostos.app.data.AndroidSessionStore
import page.nostos.app.data.AndroidTokenStore
import page.nostos.app.data.DeviceNameProvider
import page.nostos.app.data.PairingGateway
import page.nostos.app.data.ServerCheck
import page.nostos.app.data.ThemeStore
import page.nostos.app.testing.TestTokenKeyProvider
import page.nostos.app.ui.NostosApp
import page.nostos.shared.auth.AccountState
import page.nostos.shared.auth.Session
import page.nostos.shared.protocol.PairPollResponse
import page.nostos.shared.protocol.PairStartResponse
import page.nostos.shared.server.ServerOrigin
import page.nostos.shared.server.ServerScheme
import page.nostos.shared.util.LocalClock
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class NavigationTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Application = RuntimeEnvironment.getApplication()
    private val strings = context
    private val dbCounter = AtomicInteger(0)
    private val scopes = mutableListOf<CoroutineScope>()

    @Volatile
    private var syncGate: CompletableDeferred<Unit>? = null

    @Volatile
    private var seeded = false

    @Volatile
    private var audiobookSeeded = false

    @Volatile
    private var writingsEnabled = false

    @Volatile
    private var discoverEnabled = false

    private class FakePairingGateway : PairingGateway {
        var accountId: String? = null

        override suspend fun checkServer(input: String): ServerCheck =
            ServerCheck.Ready(
                origin = ServerOrigin(ServerScheme.Https, "nostos.test"),
                serverVersion = "1.4.2",
                features = listOf("pairing", "topics", "annotations", "progress", "files", "library", "collections", "account"),
            )

        override suspend fun startPairing(
            originUrl: String,
            deviceName: String,
            devicePublicKey: String,
        ): PairStartResponse =
            PairStartResponse(
                pairId = "pair-1",
                code = "K7M2QP",
                expiresAt = "2026-12-22T12:30:00Z",
            )

        override suspend fun pollPairing(
            originUrl: String,
            pairId: String,
        ): PairPollResponse = PairPollResponse(status = "approved", token = "device-token")

        override suspend fun accountId(
            originUrl: String,
            token: String,
        ): String? = accountId

        override fun pairingPublicKey(): String = "cHVibGljLWtleQ"
    }

    @Before
    fun setUp() {
        audiobookSeeded = false
        writingsEnabled = false
        discoverEnabled = false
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
        scopes.forEach { it.cancel() }
        scopes.clear()
        runCatching { WorkManager.getInstance(context).cancelAllWork() }
    }

    private fun fakeHttpEngine(): HttpClientEngine =
        MockEngine { request ->
            val json = headersOf(HttpHeaders.ContentType, "application/json")
            when (request.url.encodedPath) {
                "/mobile/v1/capabilities" -> {
                    val features =
                        buildList {
                            addAll(listOf("pairing", "topics", "annotations", "progress", "files", "library", "collections", "account"))
                            if (writingsEnabled) add("writings")
                            if (discoverEnabled) add("discover")
                        }.joinToString(",") { "\"$it\"" }
                    respond(
                        """{"protocol":"1","server_version":"1.4.2","features":[$features]}""",
                        HttpStatusCode.OK,
                        json,
                    )
                }

                "/mobile/v1/discover" -> {
                    respond(
                        """{"preferences":{"use_library":true,"use_notes":true,"include_shelves":true,"instant_only":false,"include_audio":true,"excluded_collection_ids":[],"dismissed_count":0},"mood":"all","library_book_count":1,"using_library_signals":true,"spotlight":{"key":"k1","title":"Discover Pick","author":"Author","format_label":"Ebook","media_kind":"ebook","source_label":"Editorial shelf","why":"Why this book","signal":"Beside Middlemarch","recommended_by":"Editors"},"table":[],"waiting_on_shelves":[],"collections":[]}""",
                        HttpStatusCode.OK,
                        json,
                    )
                }

                "/mobile/v1/account" -> {
                    respond("""{"account":"account-1"}""", HttpStatusCode.OK, json)
                }

                "/mobile/v1/topics/sync" -> {
                    syncGate?.await()
                    respond(
                        """{"topic_kinds":[],"topics":[],"remapped_ids":{},"cursor":"2026-12-22T12:00:00Z","kinds_cursor":"2026-12-22T12:00:00Z"}""",
                        HttpStatusCode.OK,
                        json,
                    )
                }

                "/mobile/v1/annotations/sync" -> {
                    respond("""{"annotations":[],"cursor":"2026-12-22T12:00:00Z"}""", HttpStatusCode.OK, json)
                }

                "/mobile/v1/progress/sync" -> {
                    respond("""{"entries":[],"cursor":"2026-12-22T12:00:00Z"}""", HttpStatusCode.OK, json)
                }

                "/mobile/v1/library/revision" -> {
                    respond("""{"revision":"rev-1"}""", HttpStatusCode.OK, json)
                }

                "/mobile/v1/library" -> {
                    val books =
                        if (seeded) {
                            val ebook =
                                """{"id":"019b6f3e-4444-7000-8000-000000000002","work_id":"019b6f3e-5555-7000-8000-000000000002","type":"ebook","title":"Middlemarch","author":"George Eliot","series":"The World's Classics","has_file":true,"cover_version":"c-e9588f92","collection_ids":["019b6f3e-9999-7000-8000-000000000001"],"rating":4,"favourite":true,"reading_status":"reading","progress_percent":31,"location":"epubcfi(/6/10!/4/4,/1:0)","last_read_at":"2026-12-22T17:30:00Z","published":"1871","language":"en","format":"epub","description":"<p>A study of provincial life.</p>"}"""
                            val audiobook =
                                """{"id":"019b6f3e-4444-7000-8000-000000000003","work_id":"019b6f3e-5555-7000-8000-000000000002","type":"audiobook","title":"Middlemarch, read aloud","author":"George Eliot","has_file":true,"format":"m4b"}"""
                            if (audiobookSeeded) "[$ebook,$audiobook]" else "[$ebook]"
                        } else {
                            "[]"
                        }
                    respond(
                        """{"revision":"rev-1","books":$books,"next":null}""",
                        HttpStatusCode.OK,
                        headersOf(
                            HttpHeaders.ContentType to listOf("application/json"),
                            HttpHeaders.ETag to listOf("\"tag-1\""),
                            "X-Nostos-Revision" to listOf("rev-1"),
                        ),
                    )
                }

                "/mobile/v1/collections" -> {
                    val collections =
                        if (seeded) {
                            """[{"id":"019b6f3e-9999-7000-8000-000000000001","name":"Classics"}]"""
                        } else {
                            "[]"
                        }
                    respond(
                        """{"revision":"rev-1","collections":$collections}""",
                        HttpStatusCode.OK,
                        headersOf(
                            HttpHeaders.ContentType to listOf("application/json"),
                            HttpHeaders.ETag to listOf("\"ctag-1\""),
                            "X-Nostos-Revision" to listOf("rev-1"),
                        ),
                    )
                }

                "/mobile/v1/writings/sync" -> {
                    respond(
                        """{"folders":[],"writings":[],"cursor":"2026-12-22T12:00:00Z"}""",
                        HttpStatusCode.OK,
                        json,
                    )
                }

                else -> {
                    respond("", HttpStatusCode.NotFound, headersOf())
                }
            }
        }

    private fun createContainer(
        gateway: FakePairingGateway,
        session: Session? = null,
        token: String? = null,
    ): AppContainer {
        val sessionStore = AndroidSessionStore(context)
        val keys = TestTokenKeyProvider()
        val tokenStore = AndroidTokenStore(context, keys)
        runBlocking {
            if (session != null) sessionStore.save(session)
            if (token != null) tokenStore.save(token)
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        scopes += scope
        return AppContainer(
            context = context,
            scope = scope,
            sessionStore = sessionStore,
            tokenStore = tokenStore,
            themeStore = ThemeStore(context),
            pairingKeyManager = AndroidPairingKeyManager(context),
            deviceNameProvider = DeviceNameProvider { "Pixel 10" },
            engineFactory = { fakeHttpEngine() },
            clock = LocalClock { 1_790_000_000_000L },
            databaseName = "navigation-test-${dbCounter.incrementAndGet()}.db",
            openDatabase = { testContext, name ->
                page.nostos.shared.store
                    .openNostosDatabase(testContext, name, AndroidSQLiteDriver())
            },
            captureDatabaseName = "navigation-capture-${dbCounter.incrementAndGet()}.db",
            openCaptureDatabase = { testContext, name ->
                page.nostos.shared.store
                    .openCaptureDatabase(testContext, name, AndroidSQLiteDriver())
            },
            gatewayFactory = { _, _ -> gateway },
        )
    }

    /** Robolectric's network reports no internet until its capabilities say so. */
    private fun connectToTheInternet() {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val capabilities = ShadowNetworkCapabilities.newInstance()
        shadowOf(capabilities).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        shadowOf(manager).setNetworkCapabilities(manager.activeNetwork, capabilities)
    }

    private fun waitForText(text: String) {
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun approvalLandsOnTheFirstSyncScreenThenGoesHomeByItselfWhenDone() {
        val gateway = FakePairingGateway()
        val container = createContainer(gateway)
        runBlocking { container.initialize() }
        val gate = CompletableDeferred<Unit>()
        syncGate = gate
        composeRule.setContent { NostosApp(container) }

        val connectCloud = strings.getString(R.string.connect_cloud)
        waitForText(connectCloud)
        composeRule.onNodeWithText(connectCloud).performClick()

        val pairingTitle = strings.getString(R.string.pairing_title)
        waitForText(pairingTitle)
        composeRule.onNodeWithText(strings.getString(R.string.pairing_get_code)).performClick()
        waitForText(strings.getString(R.string.pairing_waiting))

        runBlocking { container.pairingReturns.onAppReturned(false) }
        val syncTitle = strings.getString(R.string.sync_progress_title)
        waitForText(syncTitle)
        composeRule.onNodeWithText(syncTitle).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.home_first_run_title)).assertDoesNotExist()

        // The fast sync finishes well within two seconds; the app goes to Home by itself.
        gate.complete(Unit)
        waitForText(strings.getString(R.string.home_first_run_title))
        composeRule.onNodeWithText(strings.getString(R.string.home_first_run_title)).assertIsDisplayed()
        syncGate = null
    }

    @Test
    fun realNavHostMovesBetweenTabsRemembersBooksViewAndOpensABookFromTheLibrary() {
        seeded = true
        val gateway = FakePairingGateway()
        val container =
            createContainer(
                gateway,
                session =
                    Session(
                        origin = "https://nostos.test",
                        deviceName = "Pixel 10",
                        accountState = AccountState.SignedIn,
                        accountId = "account-1",
                    ),
                token = "tok-1",
            )
        runBlocking {
            container.initialize()
            container.onAppOpened()
            withTimeout(10_000) {
                container.libraryRepository.observeLibrary(limit = 10).first { it.isNotEmpty() }
            }
        }
        var backDispatcher: OnBackPressedDispatcher? = null
        composeRule.setContent {
            backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            NostosApp(container)
        }
        waitForText(strings.getString(R.string.home_continue))

        // A book opened from Home closes when Books is re-tapped in the dock.
        composeRule.onNodeWithText(strings.getString(R.string.home_continue)).performClick()
        waitForText(strings.getString(R.string.book_action_download))
        composeRule.onNodeWithText(strings.getString(R.string.nav_books)).performClick()
        waitForText(strings.getString(R.string.home_continue))

        // Switch from Home to Library via the native Open Library link.
        composeRule.onNodeWithText(strings.getString(R.string.action_open_library)).performClick()
        waitForText(strings.getString(R.string.library_filter_on_phone))
        waitForText("Middlemarch")
        composeRule.onNodeWithText("Middlemarch").performClick()
        waitForText(strings.getString(R.string.book_action_download))
        composeRule.onNodeWithText("George Eliot").assertIsDisplayed()
        composeRule.onNodeWithText("A study of provincial life.").assertIsDisplayed()

        composeRule.onNodeWithContentDescription(strings.getString(R.string.action_back)).performClick()
        waitForText(strings.getString(R.string.library_filter_on_phone))

        // Leaving Books to Brain and tapping Books returns to the remembered Library view.
        composeRule.onNodeWithText(strings.getString(R.string.nav_notes)).performClick()
        waitForText(strings.getString(R.string.notes_empty_title))
        composeRule.onNodeWithText(strings.getString(R.string.nav_books)).performClick()
        waitForText(strings.getString(R.string.library_filter_on_phone))

        // Re-tapping Books while already on Library pops back to Home.
        composeRule.onNodeWithText(strings.getString(R.string.nav_books)).performClick()
        waitForText(strings.getString(R.string.home_continue))

        // Opening Library from Home and pressing system Back returns cleanly to Home.
        composeRule.onNodeWithText(strings.getString(R.string.action_open_library)).performClick()
        waitForText(strings.getString(R.string.library_filter_on_phone))
        composeRule.runOnIdle { backDispatcher?.onBackPressed() }
        waitForText(strings.getString(R.string.home_continue))

        composeRule.onNodeWithText(strings.getString(R.string.nav_notes)).performClick()
        waitForText(strings.getString(R.string.notes_empty_title))

        // Open the You account popup and navigate to Search everything.
        composeRule.onNodeWithText(strings.getString(R.string.nav_account)).performClick()
        waitForText(strings.getString(R.string.account_menu_search))
        composeRule.onNodeWithText(strings.getString(R.string.account_menu_settings)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.account_menu_search)).performClick()
        waitForText(strings.getString(R.string.search_shortcuts_heading))

        // Navigate back from Search to the dock, then open You again to reach Settings.
        composeRule.onNodeWithContentDescription(strings.getString(R.string.action_back)).performClick()
        waitForText(strings.getString(R.string.notes_empty_title))
        composeRule.onNodeWithText(strings.getString(R.string.nav_account)).performClick()
        waitForText(strings.getString(R.string.account_menu_settings))
        composeRule.onNodeWithText(strings.getString(R.string.account_menu_settings)).performClick()
        waitForText(strings.getString(R.string.settings_title))
        seeded = false
    }

    @Test
    fun backFromASwitchedEditionLeavesTheBookPageForTheLibrary() {
        seeded = true
        audiobookSeeded = true
        val container =
            createContainer(
                FakePairingGateway(),
                session =
                    Session(
                        origin = "https://nostos.test",
                        deviceName = "Pixel 10",
                        accountState = AccountState.SignedIn,
                        accountId = "account-1",
                    ),
                token = "tok-1",
            )
        runBlocking {
            container.initialize()
            container.onAppOpened()
            withTimeout(10_000) {
                container.libraryRepository.observeLibrary(limit = 10).first { it.isNotEmpty() }
            }
        }
        var backDispatcher: OnBackPressedDispatcher? = null
        composeRule.setContent {
            backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            NostosApp(container)
        }
        waitForText(strings.getString(R.string.home_continue))
        composeRule.onNodeWithText(strings.getString(R.string.action_open_library)).performClick()

        fun openBookAndSwitchEditionsTwice() {
            waitForText(strings.getString(R.string.library_filter_on_phone))
            waitForText("Middlemarch")
            composeRule.onNodeWithText("Middlemarch").performClick()
            waitForText("A study of provincial life.")
            composeRule.onNodeWithText("Middlemarch, read aloud").performScrollTo().performClick()
            composeRule.waitUntil(timeoutMillis = 10_000) {
                composeRule.onAllNodesWithText("A study of provincial life.").fetchSemanticsNodes().isEmpty()
            }
            waitForText(strings.getString(R.string.book_other_editions))
            composeRule.onNodeWithText("Middlemarch").performScrollTo().performClick()
            waitForText("A study of provincial life.")
            composeRule.waitForIdle()
        }

        openBookAndSwitchEditionsTwice()
        composeRule.onNodeWithContentDescription(strings.getString(R.string.action_back)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(strings.getString(R.string.library_filter_on_phone)).assertIsDisplayed()

        openBookAndSwitchEditionsTwice()
        composeRule.runOnIdle { backDispatcher?.onBackPressed() }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(strings.getString(R.string.library_filter_on_phone)).assertIsDisplayed()
    }

    @Test
    fun studioTabAppearsWhenWritingsSupportedAndOpensDocumentsAtRoot() {
        writingsEnabled = true
        val gateway = FakePairingGateway()
        val container =
            createContainer(
                gateway,
                session =
                    Session(
                        origin = "https://nostos.test",
                        deviceName = "Pixel 10",
                        accountState = AccountState.SignedIn,
                        accountId = "account-1",
                    ),
                token = "tok-1",
            )
        runBlocking {
            container.initialize()
            container.onAppOpened()
        }
        composeRule.setContent { NostosApp(container) }
        waitForText(strings.getString(R.string.nav_studio))

        // All five symmetric dock slots appear when writings are supported.
        composeRule.onNodeWithText(strings.getString(R.string.nav_books)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.nav_notes)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.nav_ask)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.nav_studio)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.nav_account)).assertIsDisplayed()

        composeRule.onNodeWithText(strings.getString(R.string.nav_studio)).performClick()
        waitForText(strings.getString(R.string.documents_title))
        composeRule.onNodeWithContentDescription(strings.getString(R.string.action_back)).assertDoesNotExist()

        composeRule.onNodeWithText(strings.getString(R.string.nav_books)).performClick()
        waitForText(strings.getString(R.string.home_first_run_title))

        // Studio has its own slot, so the Brain menu does not repeat it.
        composeRule.onNodeWithText(strings.getString(R.string.nav_notes)).performClick()
        waitForText(strings.getString(R.string.brain_place_topics))
        composeRule.onNodeWithTag("brain-menu").performClick()
        composeRule.onNodeWithTag("brain-place-kinds").assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.documents_title)).assertDoesNotExist()
        composeRule.onNodeWithTag("brain-select-toggle").performClick()
        writingsEnabled = false
    }

    @Test
    fun brainKeepsItsPlaceWhenTheReaderGoesHomeAndBack() {
        val container =
            createContainer(
                FakePairingGateway(),
                session =
                    Session(
                        origin = "https://nostos.test",
                        deviceName = "Pixel 10",
                        accountState = AccountState.SignedIn,
                        accountId = "account-1",
                    ),
                token = "tok-1",
            )
        runBlocking {
            container.initialize()
            container.onAppOpened()
        }
        composeRule.setContent { NostosApp(container) }
        waitForText(strings.getString(R.string.home_first_run_title))

        composeRule.onNodeWithText(strings.getString(R.string.nav_notes)).performClick()
        waitForText(strings.getString(R.string.brain_place_topics))
        composeRule.onNodeWithTag("brain-place-topics").performClick()
        composeRule.onNodeWithTag("brain-place-topics").assertIsSelected()

        composeRule.onNodeWithText(strings.getString(R.string.nav_books)).performClick()
        waitForText(strings.getString(R.string.home_first_run_title))
        composeRule.onNodeWithText(strings.getString(R.string.nav_notes)).performClick()
        waitForText(strings.getString(R.string.brain_place_topics))
        composeRule.onNodeWithTag("brain-place-topics").assertIsSelected()
    }

    @Test
    fun connectAgainOpensPairingForTheStoredServerWithAnotherServerAsSecondChoice() {
        val gateway = FakePairingGateway()
        val container =
            createContainer(
                gateway,
                session =
                    Session(
                        origin = "https://nostos.test",
                        deviceName = "Pixel 10",
                        accountState = AccountState.SignedOutByServer,
                        accountId = "account-1",
                    ),
            )
        runBlocking { container.initialize() }
        composeRule.setContent { NostosApp(container) }

        val connectAgain = strings.getString(R.string.action_connect_again)
        waitForText(connectAgain)
        composeRule.onNodeWithText(connectAgain).performClick()

        waitForText(strings.getString(R.string.pairing_title))
        composeRule.onNodeWithText("nostos.test/pair").assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.pairing_use_another_server)).assertIsDisplayed()

        composeRule.onNodeWithText(strings.getString(R.string.pairing_use_another_server)).performClick()
        waitForText(strings.getString(R.string.connect_tagline))
        composeRule.onNodeWithText(strings.getString(R.string.connect_tagline)).assertIsDisplayed()
    }

    @Test
    fun discoverEntryPointsAreHiddenWhenCapabilitiesLackDiscover() {
        discoverEnabled = false
        val container =
            createContainer(
                FakePairingGateway(),
                session =
                    Session(
                        origin = "https://nostos.test",
                        deviceName = "Pixel 10",
                        accountState = AccountState.SignedIn,
                        accountId = "account-1",
                    ),
                token = "tok-1",
            )
        runBlocking {
            container.initialize()
            container.onAppOpened()
        }
        composeRule.setContent { NostosApp(container) }
        waitForText(strings.getString(R.string.home_first_run_title))
        composeRule.waitUntil(timeoutMillis = 10_000) {
            container.syncStatus.value.lastSuccessAtMillis != null
        }
        composeRule.onNodeWithTag("home-open-discover").assertDoesNotExist()

        composeRule.onNodeWithText(strings.getString(R.string.action_open_library)).performClick()
        waitForText(strings.getString(R.string.library_filter_on_phone))
        composeRule.onNodeWithTag("library-toolbar-menu").performClick()
        composeRule.onNodeWithTag("library-open-discover").assertDoesNotExist()
        composeRule.onNodeWithTag("library-open-to-read").performClick()
        waitForText(strings.getString(R.string.toread_title))
        composeRule.onNodeWithTag("toread-open-discover").assertDoesNotExist()
    }

    @Test
    fun discoverEntryPointsAppearOnlyWithDiscoverFeatureAndOpenTheScreen() {
        connectToTheInternet()
        discoverEnabled = true
        val container =
            createContainer(
                FakePairingGateway(),
                session =
                    Session(
                        origin = "https://nostos.test",
                        deviceName = "Pixel 10",
                        accountState = AccountState.SignedIn,
                        accountId = "account-1",
                    ),
                token = "tok-1",
            )
        runBlocking {
            container.initialize()
            container.onAppOpened()
        }
        composeRule.setContent { NostosApp(container) }
        waitForText(strings.getString(R.string.home_first_run_title))
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithTag("home-open-discover").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("home-open-discover").assertIsDisplayed().performClick()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithTag("discover-list").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(strings.getString(R.string.discover_title)).assertIsDisplayed()
        waitForText("Discover Pick")
        composeRule.onNodeWithTag("discover-spotlight").performClick()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithTag("discover-book").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("discover-save").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(strings.getString(R.string.action_back)).performClick()
        waitForText("Discover Pick")

        composeRule.onNodeWithContentDescription(strings.getString(R.string.action_back)).performClick()
        waitForText(strings.getString(R.string.home_first_run_title))

        composeRule.onNodeWithText(strings.getString(R.string.action_open_library)).performClick()
        waitForText(strings.getString(R.string.library_filter_on_phone))
        composeRule.onNodeWithTag("library-toolbar-menu").performClick()
        composeRule.onNodeWithTag("library-open-discover").assertIsDisplayed()
        composeRule.onNodeWithTag("library-open-to-read").performClick()
        waitForText(strings.getString(R.string.toread_title))
        composeRule.onNodeWithTag("toread-open-discover").assertIsDisplayed().performClick()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithTag("discover-list").fetchSemanticsNodes().isNotEmpty()
        }
    }
}
