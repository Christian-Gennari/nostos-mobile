package page.nostos.app.screenshots

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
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
import page.nostos.app.ui.screens.pairing.PairingPhase
import page.nostos.app.ui.screens.pairing.PairingScreen
import page.nostos.app.ui.screens.pairing.PairingUiState
import page.nostos.app.ui.screens.settings.SettingsScreen
import page.nostos.app.ui.screens.settings.SettingsUiState
import page.nostos.app.ui.screens.sync.SyncProgressScreen
import page.nostos.app.ui.screens.sync.SyncProgressUiState
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.app.ui.util.DayPart
import page.nostos.shared.auth.AccountState
import page.nostos.shared.repository.AccountInfo

/** Main screens at 320 dp width and 200% text size: nothing may be cut. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w320dp-h780dp-mdpi", application = Application::class)
class SmallWidthScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    private enum class Screen {
        Connect,
        Pairing,
        Sync,
        Home,
        Settings,
    }

    private var screen by mutableStateOf(Screen.Connect)

    private val account =
        AccountInfo(
            origin = "https://app.nostos.page",
            deviceName = "Pixel 10",
            serverVersion = "1.4.2",
            state = AccountState.SignedIn,
            pairedAtMillis = 1_790_000_000_000L,
            lastSyncAtMillis = System.currentTimeMillis() - 60_000L,
        )

    private fun capture(
        name: String,
        value: Screen,
    ) {
        composeRule.runOnIdle { screen = value }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("screenshots/$name")
    }

    @Test
    fun mainScreensAt320dpAnd200Percent() {
        composeRule.setContent {
            val base = LocalDensity.current
            val coverProvider = remember { TestCoverImageProvider() }
            CompositionLocalProvider(
                LocalDensity provides Density(base.density, fontScale = 2f),
                LocalCoverImageProvider provides coverProvider,
            ) {
                NostosTheme(themeMode = ThemeMode.Light) {
                    Box(Modifier.fillMaxSize().background(NostosTheme.colors.background)) {
                        when (screen) {
                            Screen.Connect -> {
                                ConnectScreen(
                                    state =
                                        ConnectUiState(
                                            notice = ReconnectReason.KeyUnavailable,
                                            ownServerOpen = true,
                                            address = "http://nostos.example.com",
                                            addressError =
                                                page.nostos.shared.server.ServerAddressError.InsecurePublicHost(
                                                    "nostos.example.com",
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

                            Screen.Pairing -> {
                                PairingScreen(
                                    state =
                                        PairingUiState(
                                            originUrl = "https://app.nostos.page",
                                            shortAddress = "app.nostos.page/pair",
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

                            Screen.Sync -> {
                                SyncProgressScreen(
                                    state =
                                        SyncProgressUiState(
                                            running = true,
                                            fetchedBooks = 340,
                                            totalBooks = 1020,
                                            showContent = true,
                                        ),
                                    onGoHome = {},
                                    onRetry = {},
                                )
                            }

                            Screen.Home -> {
                                val middlemarch = SampleData.summaries.first { it.id == SampleData.MIDDLEMARCH_ID }
                                val meditations = SampleData.summaries.first { it.id == SampleData.MEDITATIONS_ID }
                                val silence = SampleData.annotations.first { it.id == SampleData.ANNOTATION_SILENCE }
                                HomeScreen(
                                    state =
                                        HomeUiState(
                                            reconnect = page.nostos.app.ReconnectReason.SignedOutByServer,
                                            loaded = true,
                                            greetingDay = "Tuesday",
                                            greetingPart = DayPart.Evening,
                                            current = SampleData.summaries.first { it.id == SampleData.MOBY_ID },
                                            openBooks = listOf(middlemarch, meditations),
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
                                        ),
                                    onOpenSettings = {},
                                    onConnectAgain = {},
                                    onRefresh = {},
                                    onOpenLibrary = {},
                                    onOpenBook = { _, _ -> },
                                )
                            }

                            Screen.Settings -> {
                                SettingsScreen(
                                    state =
                                        SettingsUiState(
                                            account = account,
                                            pendingChanges = 300,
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
                        }
                    }
                }
            }
        }
        capture("connect-320-200-light.png", Screen.Connect)
        capture("pairing-waiting-320-200-light.png", Screen.Pairing)
        capture("sync-progress-320-200-light.png", Screen.Sync)
        capture("home-signed-out-320-200-light.png", Screen.Home)
        capture("settings-320-200-light.png", Screen.Settings)
    }
}
