package page.nostos.app.screenshots

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import page.nostos.app.testing.SampleData
import page.nostos.app.testing.TestScreenshotSurface
import page.nostos.app.ui.screens.settings.SettingsScreen
import page.nostos.app.ui.screens.settings.SettingsUiState
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.app.update.AppReleaseInfo
import page.nostos.app.update.AppUpdateState
import page.nostos.shared.auth.AccountState
import page.nostos.shared.repository.AccountInfo

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class SettingsUpdateScreenshotsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var theme by mutableStateOf(ThemeMode.Light)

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
    fun settingsUpdateAvailableLightAndDark() {
        val state =
            SettingsUiState(
                account =
                    AccountInfo(
                        origin = "https://app.nostos.page",
                        deviceName = "Pixel 10",
                        serverVersion = "1.4.2",
                        state = AccountState.SignedIn,
                        pairedAtMillis = 1L,
                        lastSyncAtMillis = SampleData.FIXED_NOW,
                    ),
                showUpdates = true,
                updateState = AppUpdateState.Available(sampleRelease),
            )
        composeRule.setContent {
            TestScreenshotSurface(themeMode = theme) {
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
        composeRule.onNodeWithTag("settings-update-available").performScrollTo()
        composeRule.onRoot().captureRoboImage("screenshots/settings-update-available-light.png")

        theme = ThemeMode.Dark
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings-update-available").performScrollTo()
        composeRule.onRoot().captureRoboImage("screenshots/settings-update-available-dark.png")
    }
}
