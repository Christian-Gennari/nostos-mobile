package page.nostos.app.ui.screens.settings

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import page.nostos.app.LaunchState
import page.nostos.app.data.AppLanguage
import page.nostos.app.data.NOSTOS_FEEDBACK_URL
import page.nostos.app.testing.MainDispatcherRule
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.shared.auth.AccountState
import page.nostos.shared.protocol.NostosError
import page.nostos.shared.repository.AccountInfo
import page.nostos.shared.sync.SyncStatus

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private class Fixture {
        val account =
            MutableStateFlow<AccountInfo?>(
                AccountInfo(
                    origin = "https://app.nostos.page",
                    deviceName = "Pixel 10",
                    serverVersion = "1.4.2",
                    state = AccountState.SignedIn,
                    pairedAtMillis = 1,
                    lastSyncAtMillis = 2,
                ),
            )
        val pending = MutableStateFlow(0)
        val status = MutableStateFlow(SyncStatus())
        val launch = MutableStateFlow<LaunchState>(LaunchState.Home(null))
        val theme = MutableStateFlow(ThemeMode.System)
        val language = MutableStateFlow(AppLanguage.System)
        val wifiOnly = MutableStateFlow(true)
        val skipBackward = MutableStateFlow(30)
        val skipForward = MutableStateFlow(30)
        val wifiOnlyCalls = mutableListOf<Boolean>()
        val languageCalls = mutableListOf<AppLanguage>()
        var syncNowCalls = 0
        val themeCalls = mutableListOf<ThemeMode>()
        var unpairCalls = 0

        suspend fun onUnpair() {
            unpairCalls += 1
        }

        fun create(): SettingsViewModel =
            SettingsViewModel(
                accountFlow = account,
                pendingFlow = pending,
                syncStatusFlow = status,
                launchStateFlow = launch,
                themeFlow = theme,
                onSyncNow = { syncNowCalls += 1 },
                onThemeSelect = {
                    themeCalls += it
                    theme.value = it
                },
                onUnpair = { onUnpair() },
                wifiOnlyFlow = wifiOnly,
                onWifiOnlyChange = {
                    wifiOnlyCalls += it
                    wifiOnly.value = it
                },
                skipBackwardFlow = skipBackward,
                onSkipBackwardChange = { skipBackward.value = it },
                skipForwardFlow = skipForward,
                onSkipForwardChange = { skipForward.value = it },
                languageFlow = language,
                onLanguageSelect = {
                    languageCalls += it
                    language.value = it
                },
            )
    }

    @Test
    fun mapsAccountPendingThemeAndSyncError(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val viewModel = fixture.create()
            val events = mutableListOf<SettingsEvent>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.events.collect { events += it } }
            runCurrent()
            assertEquals(
                "https://app.nostos.page",
                viewModel.state.value.account
                    ?.origin,
            )
            assertEquals(0, viewModel.state.value.pendingChanges)
            assertEquals(ThemeMode.System, viewModel.state.value.theme)
            assertTrue(viewModel.state.value.wifiOnlyDownloads)

            viewModel.setWifiOnlyDownloads(false)
            runCurrent()
            assertEquals(listOf(false), fixture.wifiOnlyCalls)
            assertEquals(false, viewModel.state.value.wifiOnlyDownloads)

            viewModel.setSkipBackwardSeconds(10)
            viewModel.setSkipForwardSeconds(45)
            runCurrent()
            assertEquals(10, viewModel.state.value.skipBackwardSeconds)
            assertEquals(45, viewModel.state.value.skipForwardSeconds)

            fixture.pending.value = 3
            fixture.status.value = SyncStatus(running = false, lastError = NostosError.Offline())
            runCurrent()
            assertEquals(3, viewModel.state.value.pendingChanges)
            assertTrue(viewModel.state.value.lastSyncError is NostosError.Offline)

            viewModel.syncNow()
            assertEquals(1, fixture.syncNowCalls)
            viewModel.selectTheme(ThemeMode.Dark)
            runCurrent()
            assertEquals(listOf(ThemeMode.Dark), fixture.themeCalls)
            assertEquals(ThemeMode.Dark, viewModel.state.value.theme)
        }

    @Test
    fun selectLanguageUpdatesStateAndIgnoresTheAlreadySelectedLanguage(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            assertEquals(AppLanguage.System, viewModel.state.value.language)

            viewModel.selectLanguage(AppLanguage.System)
            runCurrent()
            assertEquals(emptyList<AppLanguage>(), fixture.languageCalls)

            viewModel.selectLanguage(AppLanguage.Swedish)
            runCurrent()
            assertEquals(listOf(AppLanguage.Swedish), fixture.languageCalls)
            assertEquals(AppLanguage.Swedish, viewModel.state.value.language)

            viewModel.selectLanguage(AppLanguage.Swedish)
            runCurrent()
            assertEquals(listOf(AppLanguage.Swedish), fixture.languageCalls)

            viewModel.selectLanguage(AppLanguage.English)
            runCurrent()
            assertEquals(listOf(AppLanguage.Swedish, AppLanguage.English), fixture.languageCalls)
            assertEquals(AppLanguage.English, viewModel.state.value.language)
        }

    @Test
    fun unpairWithoutPendingChangesAsksThenUnpairsAndEmitsEvent(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val viewModel = fixture.create()
            val events = mutableListOf<SettingsEvent>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.events.collect { events += it } }
            runCurrent()
            viewModel.unpairClicked()
            runCurrent()
            assertEquals(UnpairPrompt.Confirm, viewModel.state.value.prompt)
            assertEquals(0, fixture.unpairCalls)
            viewModel.cancelUnpair()
            runCurrent()
            assertNull(viewModel.state.value.prompt)

            viewModel.unpairClicked()
            runCurrent()
            viewModel.unpairAnywayClicked()
            runCurrent()
            assertEquals(1, fixture.unpairCalls)
            assertEquals(listOf(SettingsEvent.Unpaired), events)
        }

    @Test
    fun unpairWithPendingChangesOffersSyncFirstAndUnpairsAfterSuccess(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            fixture.pending.value = 2
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            viewModel.unpairClicked()
            runCurrent()
            assertEquals(UnpairPrompt.PendingChanges(2), viewModel.state.value.prompt)
            assertEquals(0, fixture.unpairCalls)

            viewModel.syncFirstClicked()
            runCurrent()
            assertEquals(UnpairPrompt.Syncing, viewModel.state.value.prompt)
            assertEquals(1, fixture.syncNowCalls)

            fixture.status.value = SyncStatus(running = true)
            runCurrent()
            fixture.status.value = SyncStatus(running = false, lastSuccessAtMillis = 99)
            fixture.pending.value = 0
            runCurrent()
            runCurrent()
            assertEquals(1, fixture.unpairCalls)
        }

    @Test
    fun cannotSyncBeforeUnpairWhenSignedOutOffersUnpairAnyway(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            fixture.pending.value = 3
            fixture.launch.value =
                page.nostos.app.LaunchState
                    .Home(page.nostos.app.ReconnectReason.SignedOutByServer)
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            viewModel.unpairClicked()
            runCurrent()
            viewModel.syncFirstClicked()
            runCurrent()
            val prompt = viewModel.state.value.prompt
            assertTrue(prompt is UnpairPrompt.SyncFailed && prompt.error is NostosError.Unauthorised)
            assertEquals(0, fixture.syncNowCalls)
            viewModel.unpairAnywayClicked()
            runCurrent()
            assertEquals(1, fixture.unpairCalls)
        }

    @Test
    fun failedSyncBeforeUnpairShowsErrorAndAllowsUnpairAnyway(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            fixture.pending.value = 4
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            viewModel.unpairClicked()
            runCurrent()
            viewModel.syncFirstClicked()
            runCurrent()
            fixture.status.value = SyncStatus(running = true)
            runCurrent()
            fixture.status.value = SyncStatus(running = false, lastError = NostosError.Offline())
            runCurrent()
            val prompt = viewModel.state.value.prompt
            assertTrue(prompt is UnpairPrompt.SyncFailed && prompt.error is NostosError.Offline)
            assertEquals(0, fixture.unpairCalls)

            viewModel.unpairAnywayClicked()
            runCurrent()
            assertEquals(1, fixture.unpairCalls)
        }

    @Test
    fun unpairFailureShowsLocalFailureTextAndKeepsLocalData(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val viewModel =
                SettingsViewModel(
                    accountFlow = fixture.account,
                    pendingFlow = fixture.pending,
                    syncStatusFlow = fixture.status,
                    launchStateFlow = fixture.launch,
                    themeFlow = fixture.theme,
                    onSyncNow = {},
                    onThemeSelect = {},
                    onUnpair = { throw IllegalStateException("disk") },
                )
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            viewModel.unpairClicked()
            runCurrent()
            viewModel.unpairAnywayClicked()
            runCurrent()
            val prompt = viewModel.state.value.prompt
            assertTrue(prompt is UnpairPrompt.SyncFailed)
            (prompt as UnpairPrompt.SyncFailed).let {
                assertTrue(it.error is NostosError.LocalFailure)
                assertEquals("Something went wrong on this phone", it.error.message)
            }
        }

    @Test
    fun webSettingsLinksFollowThePairedServerKind(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            val cloudLinks = viewModel.state.value.webSettings
            assertTrue(cloudLinks.any { it.section == WebSettingsSection.Account })
            assertTrue(cloudLinks.none { it.section == WebSettingsSection.AiConnections })
            assertTrue(cloudLinks.none { it.section == WebSettingsSection.ExternalMedia })
            assertEquals(
                "https://app.nostos.page/settings/library",
                cloudLinks.first { it.section == WebSettingsSection.BackupsAndData }.url,
            )
            assertEquals(NOSTOS_FEEDBACK_URL, viewModel.state.value.feedbackUrl)

            fixture.account.value = fixture.account.value?.copy(origin = "https://nostos.example.com")
            runCurrent()
            val selfHosted = viewModel.state.value.webSettings
            assertTrue(selfHosted.none { it.section == WebSettingsSection.Account })
            assertTrue(selfHosted.any { it.section == WebSettingsSection.AiConnections })
            assertTrue(selfHosted.any { it.section == WebSettingsSection.ExternalMedia })
            assertTrue(
                selfHosted.all {
                    it.url.startsWith("https://nostos.example.com/settings")
                },
            )
            assertNull(viewModel.state.value.feedbackUrl)
        }
}
