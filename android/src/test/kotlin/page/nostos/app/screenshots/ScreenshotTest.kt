package page.nostos.app.screenshots

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.Density
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import page.nostos.app.ReconnectReason
import page.nostos.app.testing.SampleData
import page.nostos.app.testing.TestCoverImageProvider
import page.nostos.app.ui.components.LocalCoverImageProvider
import page.nostos.app.ui.screens.connect.ConnectScreen
import page.nostos.app.ui.screens.connect.ConnectUiState
import page.nostos.app.ui.screens.home.HomeHighlight
import page.nostos.app.ui.screens.home.HomeScreen
import page.nostos.app.ui.screens.home.HomeUiState
import page.nostos.app.ui.screens.pairing.DeviceNameProblem
import page.nostos.app.ui.screens.pairing.PairingPhase
import page.nostos.app.ui.screens.pairing.PairingScreen
import page.nostos.app.ui.screens.pairing.PairingUiState
import page.nostos.app.ui.screens.settings.SettingsScreen
import page.nostos.app.ui.screens.settings.SettingsUiState
import page.nostos.app.ui.screens.settings.UnpairPrompt
import page.nostos.app.ui.screens.settings.feedbackUrl
import page.nostos.app.ui.screens.settings.webSettingsLinks
import page.nostos.app.ui.screens.sync.SyncProgressScreen
import page.nostos.app.ui.screens.sync.SyncProgressUiState
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.app.ui.util.DayPart
import page.nostos.app.update.AppUpdateState
import page.nostos.shared.auth.AccountState
import page.nostos.shared.protocol.NostosError
import page.nostos.shared.repository.AccountInfo
import page.nostos.shared.server.ServerAddressError
import page.nostos.shared.server.ServerOrigin
import page.nostos.shared.server.ServerScheme

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class ScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    private enum class Preview {
        Connect,
        ConnectOwnServerError,
        ConnectOffline,
        ConnectHttpWarning,
        ConnectRemoveData,
        ConnectNoticeKeyLost,
        PairingReady,
        PairingStarting,
        PairingReadyNameError,
        PairingWaiting,
        PairingOtherDevice,
        PairingExpired,
        PairingDenied,
        PairingStartError,
        PairingVerifyingAccount,
        PairingAnotherAccount,
        PairingAccountError,
        SyncProgress,
        SyncError,
        SyncDone,
        HomeDesk,
        HomeFirstRun,
        HomeNothingOpen,
        HomeSignedOut,
        HomeKeyLost,
        HomeLoading,
        Settings,
        SettingsPaper,
        SettingsSignedOut,
        SettingsUnpairPending,
        SettingsUnpairConfirm,
        SettingsUnpairing,
        SettingsSyncFailed,
    }

    private var preview by mutableStateOf(Preview.Connect)
    private var theme by mutableStateOf(ThemeMode.Light)
    private var fontScale by mutableFloatStateOf(1f)

    private fun capture(
        name: String,
        previewValue: Preview,
        themeValue: ThemeMode = ThemeMode.Light,
        scale: Float = 1f,
        scrollToBottom: Boolean = false,
    ) {
        composeRule.runOnIdle {
            preview = previewValue
            theme = themeValue
            fontScale = scale
        }
        composeRule.waitForIdle()
        if (scrollToBottom) {
            composeRule
                .onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
                .performSemanticsAction(SemanticsActions.ScrollBy) { action ->
                    action(0f, 10_000f)
                }
            composeRule.waitForIdle()
        }
        // A dialog is a window of its own; it is the last root on screen.
        composeRule.onAllNodes(isRoot()).onLast().captureRoboImage("screenshots/$name")
    }

    private fun lightAndDark(
        base: String,
        previewValue: Preview,
    ) {
        capture("$base-light.png", previewValue, ThemeMode.Light)
        capture("$base-dark.png", previewValue, ThemeMode.Dark)
    }

    private val sampleAccount =
        AccountInfo(
            origin = "https://app.nostos.page",
            deviceName = "Pixel 10",
            serverVersion = "1.4.2",
            state = AccountState.SignedIn,
            pairedAtMillis = 1_790_000_000_000L,
            lastSyncAtMillis = SampleData.FIXED_NOW,
        )

    private val httpOrigin = ServerOrigin(ServerScheme.Http, "192.168.1.20", 5099)
    private val httpsOrigin = ServerOrigin(ServerScheme.Https, "app.nostos.page")

    @Composable
    private fun PreviewContent() {
        when (preview) {
            Preview.Connect -> {
                ConnectScreen(
                    state = ConnectUiState(),
                    onConnectCloud = {},
                    onToggleOwnServer = {},
                    onAddressChange = {},
                    onSubmitOwnServer = {},
                    onContinueHttp = {},
                    onCancelHttp = {},
                    onConfirmRemoveData = {},
                    onCancelRemoveData = {},
                )
            }

            Preview.ConnectOwnServerError -> {
                ConnectScreen(
                    state =
                        ConnectUiState(
                            ownServerOpen = true,
                            address = "http://nostos.example.com",
                            addressError = ServerAddressError.InsecurePublicHost("nostos.example.com"),
                        ),
                    onConnectCloud = {},
                    onToggleOwnServer = {},
                    onAddressChange = {},
                    onSubmitOwnServer = {},
                    onContinueHttp = {},
                    onCancelHttp = {},
                    onConfirmRemoveData = {},
                    onCancelRemoveData = {},
                )
            }

            Preview.ConnectOffline -> {
                ConnectScreen(
                    state =
                        ConnectUiState(
                            ownServerOpen = true,
                            address = "https://nostos.example.com",
                            serverError = NostosError.Offline(),
                        ),
                    onConnectCloud = {},
                    onToggleOwnServer = {},
                    onAddressChange = {},
                    onSubmitOwnServer = {},
                    onContinueHttp = {},
                    onCancelHttp = {},
                    onConfirmRemoveData = {},
                    onCancelRemoveData = {},
                )
            }

            Preview.ConnectHttpWarning -> {
                ConnectScreen(
                    state =
                        ConnectUiState(
                            ownServerOpen = true,
                            address = "192.168.1.20:5099",
                            httpWarning =
                                page.nostos.app.data.ServerCheck.Ready(
                                    origin = httpOrigin,
                                    serverVersion = "1.4.2",
                                    features = emptyList(),
                                ),
                        ),
                    onConnectCloud = {},
                    onToggleOwnServer = {},
                    onAddressChange = {},
                    onSubmitOwnServer = {},
                    onContinueHttp = {},
                    onCancelHttp = {},
                    onConfirmRemoveData = {},
                    onCancelRemoveData = {},
                )
            }

            Preview.ConnectRemoveData -> {
                ConnectScreen(
                    state =
                        ConnectUiState(
                            removeDataPrompt =
                                page.nostos.app.data.ServerCheck.Ready(
                                    origin = ServerOrigin(ServerScheme.Https, "books.example.com"),
                                    serverVersion = "1.4.2",
                                    features = emptyList(),
                                ),
                        ),
                    onConnectCloud = {},
                    onToggleOwnServer = {},
                    onAddressChange = {},
                    onSubmitOwnServer = {},
                    onContinueHttp = {},
                    onCancelHttp = {},
                    onConfirmRemoveData = {},
                    onCancelRemoveData = {},
                )
            }

            Preview.ConnectNoticeKeyLost -> {
                ConnectScreen(
                    state = ConnectUiState(notice = ReconnectReason.KeyUnavailable),
                    onConnectCloud = {},
                    onToggleOwnServer = {},
                    onAddressChange = {},
                    onSubmitOwnServer = {},
                    onContinueHttp = {},
                    onCancelHttp = {},
                    onConfirmRemoveData = {},
                    onCancelRemoveData = {},
                )
            }

            Preview.PairingReady -> {
                PairingScreen(
                    state =
                        PairingUiState(
                            originUrl = "https://app.nostos.page",
                            shortAddress = "app.nostos.page/pair",
                            deviceName = "Pixel 10",
                        ),
                    onBack = {},
                    onDeviceNameChange = {},
                    onGetCode = {},
                    onOpenPageAgain = {},
                    onToggleOtherDevice = {},
                    onCheckAgain = {},
                )
            }

            Preview.PairingStarting -> {
                PairingScreen(
                    state =
                        PairingUiState(
                            originUrl = "https://app.nostos.page",
                            shortAddress = "app.nostos.page/pair",
                            deviceName = "Pixel 10",
                            phase = PairingPhase.Starting,
                        ),
                    onBack = {},
                    onDeviceNameChange = {},
                    onGetCode = {},
                    onOpenPageAgain = {},
                    onToggleOtherDevice = {},
                    onCheckAgain = {},
                )
            }

            Preview.PairingReadyNameError -> {
                PairingScreen(
                    state =
                        PairingUiState(
                            originUrl = "https://app.nostos.page",
                            shortAddress = "app.nostos.page/pair",
                            deviceName = "Pixel 10 from the living room table",
                            deviceNameProblem = DeviceNameProblem.TooLong,
                        ),
                    onBack = {},
                    onDeviceNameChange = {},
                    onGetCode = {},
                    onOpenPageAgain = {},
                    onToggleOtherDevice = {},
                    onCheckAgain = {},
                )
            }

            Preview.PairingWaiting -> {
                PairingScreen(
                    state =
                        PairingUiState(
                            originUrl = "https://app.nostos.page",
                            shortAddress = "app.nostos.page/pair",
                            deviceName = "Pixel 10",
                            phase = PairingPhase.Waiting,
                            code = "K7M2QP",
                        ),
                    onBack = {},
                    onDeviceNameChange = {},
                    onGetCode = {},
                    onOpenPageAgain = {},
                    onToggleOtherDevice = {},
                    onCheckAgain = {},
                )
            }

            Preview.PairingOtherDevice -> {
                PairingScreen(
                    state =
                        PairingUiState(
                            originUrl = "http://192.168.1.20:5099",
                            shortAddress = "192.168.1.20:5099/pair",
                            httpOnly = true,
                            deviceName = "Pixel 10",
                            phase = PairingPhase.Waiting,
                            code = "K7M2QP",
                            showOtherDevice = true,
                        ),
                    onBack = {},
                    onDeviceNameChange = {},
                    onGetCode = {},
                    onOpenPageAgain = {},
                    onToggleOtherDevice = {},
                    onCheckAgain = {},
                )
            }

            Preview.PairingExpired -> {
                PairingScreen(
                    state =
                        PairingUiState(
                            originUrl = "https://app.nostos.page",
                            shortAddress = "app.nostos.page/pair",
                            deviceName = "Pixel 10",
                            phase = PairingPhase.Expired,
                        ),
                    onBack = {},
                    onDeviceNameChange = {},
                    onGetCode = {},
                    onOpenPageAgain = {},
                    onToggleOtherDevice = {},
                    onCheckAgain = {},
                )
            }

            Preview.PairingDenied -> {
                PairingScreen(
                    state =
                        PairingUiState(
                            originUrl = "https://app.nostos.page",
                            shortAddress = "app.nostos.page/pair",
                            deviceName = "Pixel 10",
                            phase = PairingPhase.Denied,
                        ),
                    onBack = {},
                    onDeviceNameChange = {},
                    onGetCode = {},
                    onOpenPageAgain = {},
                    onToggleOtherDevice = {},
                    onCheckAgain = {},
                )
            }

            Preview.PairingStartError -> {
                PairingScreen(
                    state =
                        PairingUiState(
                            originUrl = "https://app.nostos.page",
                            shortAddress = "app.nostos.page/pair",
                            deviceName = "Pixel 10",
                            startError = NostosError.UntrustedCertificate(),
                        ),
                    onBack = {},
                    onDeviceNameChange = {},
                    onGetCode = {},
                    onOpenPageAgain = {},
                    onToggleOtherDevice = {},
                    onCheckAgain = {},
                )
            }

            Preview.PairingVerifyingAccount -> {
                PairingScreen(
                    state =
                        PairingUiState(
                            originUrl = "https://app.nostos.page",
                            shortAddress = "app.nostos.page/pair",
                            deviceName = "Pixel 10",
                            phase = PairingPhase.VerifyingAccount,
                        ),
                    onBack = {},
                    onDeviceNameChange = {},
                    onGetCode = {},
                    onOpenPageAgain = {},
                    onToggleOtherDevice = {},
                    onCheckAgain = {},
                )
            }

            Preview.PairingAnotherAccount -> {
                PairingScreen(
                    state =
                        PairingUiState(
                            originUrl = "https://app.nostos.page",
                            shortAddress = "app.nostos.page/pair",
                            deviceName = "Pixel 10",
                            phase = PairingPhase.AnotherAccount,
                            unsentChanges = 3,
                        ),
                    onBack = {},
                    onDeviceNameChange = {},
                    onGetCode = {},
                    onOpenPageAgain = {},
                    onToggleOtherDevice = {},
                    onCheckAgain = {},
                )
            }

            Preview.PairingAccountError -> {
                PairingScreen(
                    state =
                        PairingUiState(
                            originUrl = "https://app.nostos.page",
                            shortAddress = "app.nostos.page/pair",
                            deviceName = "Pixel 10",
                            phase = PairingPhase.AccountError,
                            accountError = NostosError.Offline(),
                        ),
                    onBack = {},
                    onDeviceNameChange = {},
                    onGetCode = {},
                    onOpenPageAgain = {},
                    onToggleOtherDevice = {},
                    onCheckAgain = {},
                )
            }

            Preview.SyncProgress -> {
                SyncProgressScreen(
                    state = SyncProgressUiState(running = true, fetchedBooks = 340, totalBooks = 1020, showContent = true),
                    onGoHome = {},
                    onRetry = {},
                )
            }

            Preview.SyncError -> {
                SyncProgressScreen(
                    state = SyncProgressUiState(running = false, error = NostosError.Offline(), showContent = true),
                    onGoHome = {},
                    onRetry = {},
                )
            }

            Preview.SyncDone -> {
                SyncProgressScreen(
                    state = SyncProgressUiState(running = false, fetchedBooks = 1020, totalBooks = 1020, done = true, showContent = true),
                    onGoHome = {},
                    onRetry = {},
                )
            }

            Preview.HomeDesk -> {
                HomeScreen(state = sampleHomeState(), discoverSupported = true, onOpenSettings = {
                }, onConnectAgain = {}, onRefresh = {}, onOpenLibrary = {}, onOpenBook = {
                    _,
                    _,
                    ->
                })
            }

            Preview.HomeFirstRun -> {
                HomeScreen(
                    state = sampleHomeState().copy(current = null, openBooks = emptyList(), hasAnyBooks = false, highlight = null),
                    onOpenSettings = {},
                    onConnectAgain = {},
                    onRefresh = {},
                    onOpenLibrary = {},
                    onOpenBook = { _, _ -> },
                )
            }

            Preview.HomeNothingOpen -> {
                HomeScreen(
                    state = sampleHomeState().copy(current = null, openBooks = emptyList(), hasAnyBooks = true),
                    onOpenSettings = {},
                    onConnectAgain = {},
                    onRefresh = {},
                    onOpenLibrary = {},
                    onOpenBook = { _, _ -> },
                )
            }

            Preview.HomeSignedOut -> {
                HomeScreen(
                    state = sampleHomeState().copy(reconnect = ReconnectReason.SignedOutByServer),
                    onOpenSettings = {},
                    onConnectAgain = {},
                    onRefresh = {},
                    onOpenLibrary = {},
                    onOpenBook = { _, _ -> },
                )
            }

            Preview.HomeKeyLost -> {
                HomeScreen(
                    state = sampleHomeState().copy(reconnect = ReconnectReason.KeyUnavailable),
                    onOpenSettings = {},
                    onConnectAgain = {},
                    onRefresh = {},
                    onOpenLibrary = {},
                    onOpenBook = { _, _ -> },
                )
            }

            Preview.HomeLoading -> {
                HomeScreen(
                    state = HomeUiState(loaded = false, loading = true, greetingDay = "Tuesday", greetingPart = DayPart.Evening),
                    onOpenSettings = {},
                    onConnectAgain = {},
                    onRefresh = {},
                    onOpenLibrary = {},
                    onOpenBook = { _, _ -> },
                )
            }

            Preview.Settings -> {
                SettingsScreen(
                    state =
                        SettingsUiState(
                            account = sampleAccount,
                            pendingChanges = 3,
                            theme = ThemeMode.System,
                            webSettings = webSettingsLinks(sampleAccount.origin),
                            feedbackUrl = feedbackUrl(sampleAccount.origin),
                            showUpdates = true,
                            updateState = AppUpdateState.UpToDate,
                        ),
                    onOpenBilling = {},
                    onBack = {},
                    onConnectAgain = {},
                    onSyncNow = {},
                    onThemeSelect = {},
                    onUnpairClicked = {},
                    onCancelUnpair = {},
                    onSyncFirst = {},
                    onUnpairAnyway = {},
                )
            }

            Preview.SettingsPaper -> {
                SettingsScreen(
                    state =
                        SettingsUiState(
                            account = sampleAccount,
                            pendingChanges = 0,
                            theme = ThemeMode.Sepia,
                        ),
                    onBack = {},
                    onConnectAgain = {},
                    onSyncNow = {},
                    onThemeSelect = {},
                    onUnpairClicked = {},
                    onCancelUnpair = {},
                    onSyncFirst = {},
                    onUnpairAnyway = {},
                )
            }

            Preview.SettingsSignedOut -> {
                SettingsScreen(
                    state =
                        SettingsUiState(
                            account = sampleAccount.copy(state = AccountState.SignedOutByServer),
                            pendingChanges = 2,
                            reconnect = ReconnectReason.SignedOutByServer,
                            theme = ThemeMode.System,
                        ),
                    onBack = {},
                    onConnectAgain = {},
                    onSyncNow = {},
                    onThemeSelect = {},
                    onUnpairClicked = {},
                    onCancelUnpair = {},
                    onSyncFirst = {},
                    onUnpairAnyway = {},
                )
            }

            Preview.SettingsUnpairPending -> {
                SettingsScreen(
                    state =
                        SettingsUiState(
                            account = sampleAccount,
                            pendingChanges = 3,
                            theme = ThemeMode.System,
                            prompt = UnpairPrompt.PendingChanges(3),
                        ),
                    onBack = {},
                    onConnectAgain = {},
                    onSyncNow = {},
                    onThemeSelect = {},
                    onUnpairClicked = {},
                    onCancelUnpair = {},
                    onSyncFirst = {},
                    onUnpairAnyway = {},
                )
            }

            Preview.SettingsUnpairConfirm -> {
                SettingsScreen(
                    state =
                        SettingsUiState(
                            account = sampleAccount,
                            pendingChanges = 0,
                            theme = ThemeMode.System,
                            prompt = UnpairPrompt.Confirm,
                        ),
                    onBack = {},
                    onConnectAgain = {},
                    onSyncNow = {},
                    onThemeSelect = {},
                    onUnpairClicked = {},
                    onCancelUnpair = {},
                    onSyncFirst = {},
                    onUnpairAnyway = {},
                )
            }

            Preview.SettingsUnpairing -> {
                SettingsScreen(
                    state =
                        SettingsUiState(
                            account = sampleAccount,
                            pendingChanges = 0,
                            theme = ThemeMode.System,
                            prompt = UnpairPrompt.Unpairing,
                        ),
                    onBack = {},
                    onConnectAgain = {},
                    onSyncNow = {},
                    onThemeSelect = {},
                    onUnpairClicked = {},
                    onCancelUnpair = {},
                    onSyncFirst = {},
                    onUnpairAnyway = {},
                )
            }

            Preview.SettingsSyncFailed -> {
                SettingsScreen(
                    state =
                        SettingsUiState(
                            account = sampleAccount,
                            pendingChanges = 2,
                            theme = ThemeMode.System,
                            prompt = UnpairPrompt.SyncFailed(NostosError.Offline(), 2),
                        ),
                    onBack = {},
                    onConnectAgain = {},
                    onSyncNow = {},
                    onThemeSelect = {},
                    onUnpairClicked = {},
                    onCancelUnpair = {},
                    onSyncFirst = {},
                    onUnpairAnyway = {},
                )
            }
        }
    }

    private fun sampleHomeState(): HomeUiState {
        val moby = SampleData.summaries.first { it.id == SampleData.MOBY_ID }
        val middlemarch = SampleData.summaries.first { it.id == SampleData.MIDDLEMARCH_ID }
        val meditations = SampleData.summaries.first { it.id == SampleData.MEDITATIONS_ID }
        val silence = SampleData.annotations.first { it.id == SampleData.ANNOTATION_SILENCE }
        return HomeUiState(
            loaded = true,
            greetingDay = "Tuesday",
            greetingPart = DayPart.Evening,
            current = moby.copy(readingStatus = page.nostos.shared.repository.ReadingStatus.Reading, progressPercent = 8.0),
            openBooks =
                listOf(
                    middlemarch.copy(readingStatus = page.nostos.shared.repository.ReadingStatus.Reading, progressPercent = 31.0),
                    meditations.copy(readingStatus = page.nostos.shared.repository.ReadingStatus.Reading, progressPercent = 31.0),
                ),
            hasAnyBooks = true,
            highlight =
                HomeHighlight(
                    annotationId = silence.id,
                    bookId = silence.bookId,
                    bookTitle = "Middlemarch",
                    author = "George Eliot",
                    quote = silence.selectedText.orEmpty(),
                    pen = silence.highlightColour,
                    passage = silence.passageTitle,
                    monthName = "October",
                ),
        )
    }

    private fun setPreviewContent() {
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            val coverProvider = remember { TestCoverImageProvider() }
            CompositionLocalProvider(
                LocalDensity provides Density(baseDensity.density, fontScale = fontScale),
                LocalCoverImageProvider provides coverProvider,
            ) {
                NostosTheme(themeMode = theme) {
                    Box(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .background(NostosTheme.colors.background),
                    ) {
                        PreviewContent()
                    }
                }
            }
        }
    }

    @Test
    fun connectScreenshots() {
        setPreviewContent()
        capture("connect-light.png", Preview.Connect, ThemeMode.Light)
        capture("connect-dark.png", Preview.Connect, ThemeMode.Dark)
        capture("connect-200-light.png", Preview.Connect, ThemeMode.Light, 2f)
        lightAndDark("connect-own-server-error", Preview.ConnectOwnServerError)
        lightAndDark("connect-offline", Preview.ConnectOffline)
        lightAndDark("connect-http-warning", Preview.ConnectHttpWarning)
        lightAndDark("connect-remove-data", Preview.ConnectRemoveData)
        lightAndDark("connect-notice-key-lost", Preview.ConnectNoticeKeyLost)
    }

    @Test
    fun pairingScreenshots() {
        setPreviewContent()
        capture("pairing-ready-light.png", Preview.PairingReady, ThemeMode.Light)
        capture("pairing-ready-dark.png", Preview.PairingReady, ThemeMode.Dark)
        capture("pairing-ready-200-light.png", Preview.PairingReady, ThemeMode.Light, 2f)
        lightAndDark("pairing-starting", Preview.PairingStarting)
        lightAndDark("pairing-name-error", Preview.PairingReadyNameError)
        capture("pairing-waiting-light.png", Preview.PairingWaiting, ThemeMode.Light)
        capture("pairing-waiting-dark.png", Preview.PairingWaiting, ThemeMode.Dark)
        capture("pairing-waiting-200-light.png", Preview.PairingWaiting, ThemeMode.Light, 2f)
        lightAndDark("pairing-other-device", Preview.PairingOtherDevice)
        lightAndDark("pairing-expired", Preview.PairingExpired)
        lightAndDark("pairing-denied", Preview.PairingDenied)
        lightAndDark("pairing-start-error", Preview.PairingStartError)
        lightAndDark("pairing-verifying-account", Preview.PairingVerifyingAccount)
        lightAndDark("pairing-another-account", Preview.PairingAnotherAccount)
        lightAndDark("pairing-account-error", Preview.PairingAccountError)
    }

    @Test
    fun syncProgressScreenshots() {
        setPreviewContent()
        capture("sync-progress-light.png", Preview.SyncProgress, ThemeMode.Light)
        capture("sync-progress-dark.png", Preview.SyncProgress, ThemeMode.Dark)
        capture("sync-progress-200-light.png", Preview.SyncProgress, ThemeMode.Light, 2f)
        lightAndDark("sync-error", Preview.SyncError)
        lightAndDark("sync-done", Preview.SyncDone)
    }

    @Test
    fun homeScreenshots() {
        setPreviewContent()
        capture("home-light.png", Preview.HomeDesk, ThemeMode.Light)
        capture("home-dark.png", Preview.HomeDesk, ThemeMode.Dark)
        capture("home-150-light.png", Preview.HomeDesk, ThemeMode.Light, 1.5f)
        capture("home-200-light.png", Preview.HomeDesk, ThemeMode.Light, 2f)
        lightAndDark("home-first-run", Preview.HomeFirstRun)
        capture("home-first-run-200-light.png", Preview.HomeFirstRun, ThemeMode.Light, 2f)
        lightAndDark("home-nothing-open", Preview.HomeNothingOpen)
        lightAndDark("home-signed-out", Preview.HomeSignedOut)
        lightAndDark("home-key-lost", Preview.HomeKeyLost)
        capture("home-loading-light.png", Preview.HomeLoading, ThemeMode.Light)
        capture(
            "home-200-signed-out-light.png",
            Preview.HomeSignedOut,
            ThemeMode.Light,
            2f,
        )
    }

    @Test
    fun settingsScreenshots() {
        setPreviewContent()
        capture("settings-light.png", Preview.Settings, ThemeMode.Light)
        capture("settings-dark.png", Preview.Settings, ThemeMode.Dark)
        capture("settings-200-light.png", Preview.Settings, ThemeMode.Light, 2f)
        capture("settings-paper.png", Preview.SettingsPaper, ThemeMode.Sepia)
        lightAndDark("settings-signed-out", Preview.SettingsSignedOut)
        capture("settings-main-bottom-light.png", Preview.Settings, ThemeMode.Light, scrollToBottom = true)
        capture("settings-main-bottom-dark.png", Preview.Settings, ThemeMode.Dark, scrollToBottom = true)
        capture("settings-unpair-pending-light.png", Preview.SettingsUnpairPending, ThemeMode.Light)
        capture("settings-unpair-pending-dark.png", Preview.SettingsUnpairPending, ThemeMode.Dark)
        capture("settings-unpair-confirm-light.png", Preview.SettingsUnpairConfirm, ThemeMode.Light)
        capture("settings-unpair-confirm-dark.png", Preview.SettingsUnpairConfirm, ThemeMode.Dark)
        capture("settings-unpairing-light.png", Preview.SettingsUnpairing, ThemeMode.Light)
        capture("settings-unpairing-dark.png", Preview.SettingsUnpairing, ThemeMode.Dark)
        capture("settings-sync-failed-light.png", Preview.SettingsSyncFailed, ThemeMode.Light)
        capture("settings-sync-failed-dark.png", Preview.SettingsSyncFailed, ThemeMode.Dark)
    }
}
