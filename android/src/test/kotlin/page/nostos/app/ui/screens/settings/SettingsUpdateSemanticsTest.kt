package page.nostos.app.ui.screens.settings

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import page.nostos.app.R
import page.nostos.app.testing.TestScreenshotSurface
import page.nostos.app.ui.components.AccountDockProfile
import page.nostos.app.ui.components.AccountMenuSheetContent
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.app.update.AppReleaseInfo
import page.nostos.app.update.AppUpdateState
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class SettingsUpdateSemanticsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val strings = RuntimeEnvironment.getApplication()

    private val sampleRelease =
        AppReleaseInfo(
            versionName = "0.1.0-alpha.15",
            tagName = "v0.1.0-alpha.15",
            releaseUrl = "https://github.com/Christian-Gennari/nostos-mobile/releases/tag/v0.1.0-alpha.15",
            apkName = "nostos-android-0.1.0-alpha.15.apk",
            apkUrl =
                "https://github.com/Christian-Gennari/nostos-mobile/releases/download/" +
                    "v0.1.0-alpha.15/nostos-android-0.1.0-alpha.15.apk",
            apkSizeBytes = 55_000_000L,
            expectedSha256 = "a".repeat(64),
            checksumUrl = null,
            isPrerelease = true,
        )

    @Test
    fun settingsUpdateAvailableWiresDownloadAndReleaseNotes() {
        var downloaded: AppReleaseInfo? = null
        var openedNotes: String? = null
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Dark) {
                SettingsScreen(
                    state =
                        SettingsUiState(
                            showUpdates = true,
                            updateState = AppUpdateState.Available(sampleRelease),
                        ),
                    onBack = {},
                    onConnectAgain = {},
                    onSyncNow = {},
                    onThemeSelect = {},
                    onUnpairClicked = {},
                    onCancelUnpair = {},
                    onSyncFirst = {},
                    onUnpairAnyway = {},
                    onOpenWebSettings = { openedNotes = it },
                    onDownloadUpdate = { downloaded = it },
                )
            }
        }
        composeRule.onNodeWithTag("settings-update-download").performScrollTo().performClick()
        assertEquals(sampleRelease, downloaded)
        composeRule.onNodeWithTag("settings-update-notes").performScrollTo().performClick()
        assertEquals(sampleRelease.releaseUrl, openedNotes)
    }

    @Test
    fun settingsUpdateReadyToInstallWiresInstallAction() {
        var installed = false
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                SettingsScreen(
                    state =
                        SettingsUiState(
                            showUpdates = true,
                            updateState =
                                AppUpdateState.ReadyToInstall(
                                    release = sampleRelease,
                                    apkFile = File("/tmp/nostos.apk"),
                                    needsInstallPermission = false,
                                ),
                        ),
                    onBack = {},
                    onConnectAgain = {},
                    onSyncNow = {},
                    onThemeSelect = {},
                    onUnpairClicked = {},
                    onCancelUnpair = {},
                    onSyncFirst = {},
                    onUnpairAnyway = {},
                    onInstallUpdate = { installed = true },
                )
            }
        }
        composeRule.onNodeWithTag("settings-update-install").performScrollTo().performClick()
        assertTrue(installed)
    }

    @Test
    fun accountMenuShowsQuietUpdateRowWhenNewVersionIsAvailable() {
        var openedSettings = false
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Dark) {
                AccountMenuSheetContent(
                    profile = AccountDockProfile(displayName = "Christian", origin = "https://app.nostos.page"),
                    onOpenSearch = {},
                    onOpenSettings = { openedSettings = true },
                    onOpenDownloads = {},
                    onOpenBilling = {},
                    onOpenFeedback = {},
                    onConnectAgain = {},
                    onSignOut = {},
                    availableUpdateVersion = "0.1.0-alpha.15",
                )
            }
        }
        composeRule
            .onNodeWithText(strings.getString(R.string.account_menu_update_available, "0.1.0-alpha.15"))
            .assertIsDisplayed()
            .performClick()
        assertTrue(openedSettings)
    }
}
