package page.nostos.app.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import page.nostos.app.R
import page.nostos.app.ReconnectReason
import page.nostos.app.data.ServerCheck
import page.nostos.app.testing.SampleData
import page.nostos.app.ui.screens.connect.ConnectScreen
import page.nostos.app.ui.screens.connect.ConnectUiState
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
import page.nostos.shared.protocol.NostosError
import page.nostos.shared.repository.AccountInfo
import page.nostos.shared.server.ServerOrigin
import page.nostos.shared.server.ServerScheme

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class ScreenSemanticsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val strings = RuntimeEnvironment.getApplication()

    private fun headingMatcher() = SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)

    private fun buttonMatcher() = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)

    private fun assertButton(text: String) {
        composeRule
            .onNode(hasText(text) and hasClickAction())
            .assert(buttonMatcher())
    }

    private val sampleAccount =
        AccountInfo(
            origin = "https://app.nostos.page",
            deviceName = "Pixel 10",
            serverVersion = "1.4.2",
            state = AccountState.SignedIn,
            pairedAtMillis = 1_790_000_000_000L,
            lastSyncAtMillis = System.currentTimeMillis() - 60_000L,
        )

    @Test
    fun connectScreenAnnouncesWordmarkAsHeadingAndButtonsAsButtons() {
        composeRule.setContent {
            NostosTheme(themeMode = ThemeMode.Light) {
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
        }
        composeRule
            .onNodeWithText(strings.getString(R.string.app_name))
            .assert(headingMatcher())
        assertButton(strings.getString(R.string.connect_cloud))
        assertButton(strings.getString(R.string.connect_use_own))
        composeRule.onNodeWithText(strings.getString(R.string.connect_tagline)).assertIsDisplayed()
    }

    @Test
    fun httpWarningHidesTheFirstContinueAndKeepsCancelVisibleAt360x780() {
        composeRule.setContent {
            NostosTheme(themeMode = ThemeMode.Light) {
                ConnectScreen(
                    state =
                        ConnectUiState(
                            ownServerOpen = true,
                            address = "192.168.1.20:5099",
                            httpWarning =
                                ServerCheck.Ready(
                                    origin = ServerOrigin(ServerScheme.Http, "192.168.1.20", 5099),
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
        }
        composeRule.onNodeWithText(strings.getString(R.string.connect_http_continue)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.connect_continue)).assertDoesNotExist()
        composeRule.onNodeWithText(strings.getString(R.string.action_cancel)).assertIsDisplayed()
    }

    @Test
    fun homeShowsSyncingLineWithoutMovingContentBelowAndAnnouncesRoles() {
        val moby = SampleData.summaries.first { it.id == SampleData.MOBY_ID }
        var state by
            mutableStateOf(
                HomeUiState(
                    loaded = true,
                    greetingDay = "Tuesday",
                    greetingPart = DayPart.Evening,
                    current = moby,
                    hasAnyBooks = true,
                ),
            )
        composeRule.setContent {
            NostosTheme(themeMode = ThemeMode.Light) {
                HomeScreen(
                    state = state,
                    onOpenSettings = {},
                    onConnectAgain = {},
                    onRefresh = {},
                    onOpenLibrary = {},
                    onOpenBook = { _, _ -> },
                )
            }
        }
        composeRule
            .onNodeWithText("Tuesday evening")
            .assert(headingMatcher())
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.home_open_settings))
            .assert(buttonMatcher())
        composeRule.onNodeWithText(strings.getString(R.string.sync_running)).assertDoesNotExist()
        val before =
            composeRule
                .onNodeWithText("Moby-Dick")
                .fetchSemanticsNode()
                .boundsInRoot

        composeRule.runOnIdle { state = state.copy(syncing = true, refreshing = false) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(strings.getString(R.string.sync_running)).assertIsDisplayed()
        val during =
            composeRule
                .onNodeWithText("Moby-Dick")
                .fetchSemanticsNode()
                .boundsInRoot
        assertEquals("syncing line must not move the content below it", before.top, during.top, 0.01f)
        assertEquals(before.bottom, during.bottom, 0.01f)
        assertButton(strings.getString(R.string.home_continue))
    }

    @Test
    fun settingsHidesSignedInAccountRowAndShowsItWhenSignedOut() {
        var state by mutableStateOf(SettingsUiState(account = sampleAccount))
        composeRule.setContent {
            NostosTheme(themeMode = ThemeMode.Light) {
                SettingsScreen(
                    state = state,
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
        composeRule
            .onNodeWithText(strings.getString(R.string.settings_title))
            .assert(headingMatcher())
        composeRule.onNodeWithText("Signed in").assertDoesNotExist()
        assertButton(strings.getString(R.string.settings_sync_now))

        composeRule.runOnIdle {
            state =
                SettingsUiState(
                    account = sampleAccount.copy(state = AccountState.SignedOutByServer),
                    reconnect = ReconnectReason.SignedOutByServer,
                    pendingChanges = 2,
                )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(strings.getString(R.string.settings_signed_out)).assertIsDisplayed()
        assertButton(strings.getString(R.string.action_connect_again))
    }

    @Test
    fun pairingAnnouncesTitleBackAndButtonsAndShowsAnotherAccountChoices() {
        var state by mutableStateOf(PairingUiState(deviceName = "Pixel 10"))
        composeRule.setContent {
            NostosTheme(themeMode = ThemeMode.Light) {
                PairingScreen(
                    state = state,
                    onBack = {},
                    onDeviceNameChange = {},
                    onGetCode = {},
                    onOpenPageAgain = {},
                    onToggleOtherDevice = {},
                    onCheckAgain = {},
                    onRetryAccountCheck = {},
                    onRemoveDataAndContinue = {},
                    onCancelAnotherAccount = {},
                    onUseAnotherServer = {},
                )
            }
        }
        composeRule
            .onNodeWithText(strings.getString(R.string.pairing_title))
            .assert(headingMatcher())
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.action_back))
            .assert(buttonMatcher())
        assertButton(strings.getString(R.string.pairing_get_code))
        assertButton(strings.getString(R.string.pairing_use_another_server))

        composeRule.runOnIdle {
            state =
                PairingUiState(
                    originUrl = "https://nostos.test",
                    shortAddress = "nostos.test/pair",
                    deviceName = "Pixel 10",
                    phase = PairingPhase.AnotherAccount,
                    unsentChanges = 2,
                )
        }
        composeRule.waitForIdle()
        composeRule
            .onNodeWithText(strings.getString(R.string.pairing_another_account_title))
            .assertIsDisplayed()
        composeRule.onNodeWithText("2 unsent changes", substring = true).assertIsDisplayed()
        assertButton(strings.getString(R.string.pairing_remove_data_continue))
        assertButton(strings.getString(R.string.action_cancel))

        composeRule.runOnIdle {
            state =
                state.copy(
                    phase = PairingPhase.AccountError,
                    accountError = NostosError.Offline(),
                )
        }
        composeRule.waitForIdle()
        assertButton(strings.getString(R.string.action_try_again))
    }

    @Test
    fun syncProgressTitleIsAHeadingAndChangesWhenDone() {
        var state by
            mutableStateOf(
                SyncProgressUiState(running = true, fetchedBooks = 2, totalBooks = 4, showContent = true),
            )
        composeRule.setContent {
            NostosTheme(themeMode = ThemeMode.Light) {
                SyncProgressScreen(
                    state = state,
                    onGoHome = {},
                    onRetry = {},
                )
            }
        }
        composeRule
            .onNodeWithText(strings.getString(R.string.sync_progress_title))
            .assert(headingMatcher())
        assertButton(strings.getString(R.string.action_go_home))

        composeRule.runOnIdle {
            state =
                SyncProgressUiState(
                    running = false,
                    fetchedBooks = 4,
                    totalBooks = 4,
                    done = true,
                    showContent = true,
                )
        }
        composeRule.waitForIdle()
        composeRule
            .onNodeWithText(strings.getString(R.string.sync_progress_done_title))
            .assert(headingMatcher())
        composeRule.onNodeWithText(strings.getString(R.string.sync_progress_title)).assertDoesNotExist()
        assertButton(strings.getString(R.string.action_go_home))
    }
}
