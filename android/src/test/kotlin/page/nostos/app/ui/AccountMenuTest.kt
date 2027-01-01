package page.nostos.app.ui

import android.app.Application
import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import page.nostos.app.R
import page.nostos.app.data.formatOriginHost
import page.nostos.app.data.isNostosCloudOrigin
import page.nostos.app.testing.TestScreenshotSurface
import page.nostos.app.ui.components.AccountDockProfile
import page.nostos.app.ui.components.AccountMenuSheetContent
import page.nostos.app.ui.components.accountInitials
import page.nostos.app.ui.theme.ThemeMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class AccountMenuTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val strings: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun accountInitialsMatchesWebRules() {
        assertEquals("CG", accountInitials("Christian Gennari", "c@example.com"))
        assertEquals("A", accountInitials("Ada", "ada@example.com"))
        assertEquals("AL", accountInitials("Ada Augusta Lovelace", null))
        assertEquals("C", accountInitials("christian@nostos.page", "christian@nostos.page"))
        assertEquals("E", accountInitials(null, "elena@example.com"))
        assertEquals("ÅÖ", accountInitials("Åsa Öberg", null))
        assertEquals("", accountInitials(null, null))
        assertEquals("", accountInitials("   ", ""))
    }

    @Test
    fun cloudOriginDetectionAndHostFormatting() {
        assertTrue(isNostosCloudOrigin("https://app.nostos.page"))
        assertTrue(isNostosCloudOrigin("https://nostos.page"))
        assertTrue(isNostosCloudOrigin("https://staging.nostos.page/"))
        assertFalse(isNostosCloudOrigin("https://books.example.com"))
        assertFalse(isNostosCloudOrigin("http://192.168.1.20:5099"))
        assertFalse(isNostosCloudOrigin(null))

        assertEquals("app.nostos.page", formatOriginHost("https://app.nostos.page"))
        assertEquals("192.168.1.20:5099", formatOriginHost("http://192.168.1.20:5099"))
        assertEquals("books.example.com", formatOriginHost("https://books.example.com:443"))
    }

    @Test
    fun cloudAccountMenuShowsBillingAndTriggersActions() {
        var searchClicks = 0
        var settingsClicks = 0
        var downloadsClicks = 0
        var billingClicks = 0
        var feedbackClicks = 0
        var signOutClicks = 0

        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                AccountMenuSheetContent(
                    profile =
                        AccountDockProfile(
                            origin = "https://app.nostos.page",
                            deviceName = "Pixel 10",
                            isCloud = true,
                        ),
                    onOpenSearch = { searchClicks++ },
                    onOpenSettings = { settingsClicks++ },
                    onOpenDownloads = { downloadsClicks++ },
                    onOpenBilling = { billingClicks++ },
                    onOpenFeedback = { feedbackClicks++ },
                    onConnectAgain = {},
                    onSignOut = { signOutClicks++ },
                )
            }
        }

        composeRule.onNodeWithText(strings.getString(R.string.account_menu_your_account)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.account_menu_badge_cloud)).assertIsDisplayed()
        composeRule.onNodeWithTag("account-menu-plan").assertDoesNotExist()
        composeRule.onNodeWithText("Pixel 10 · app.nostos.page").assertIsDisplayed()
        composeRule.onNodeWithTag("account-menu-billing").assertIsDisplayed()

        composeRule.onNodeWithTag("account-menu-search").performClick()
        composeRule.onNodeWithTag("account-menu-settings").performClick()
        composeRule.onNodeWithTag("account-menu-downloads").performClick()
        composeRule.onNodeWithTag("account-menu-billing").performClick()
        composeRule.onNodeWithTag("account-menu-feedback").performClick()
        composeRule.onNodeWithTag("account-menu-sign-out").performClick()

        assertEquals(1, searchClicks)
        assertEquals(1, settingsClicks)
        assertEquals(1, downloadsClicks)
        assertEquals(1, billingClicks)
        assertEquals(1, feedbackClicks)
        assertEquals(1, signOutClicks)
    }

    @Test
    fun knownCloudProfileShowsNameEmailPlanAndCloud() {
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Dark) {
                AccountMenuSheetContent(
                    profile =
                        AccountDockProfile(
                            displayName = "Ada Lovelace",
                            email = "ada@example.com",
                            planName = "Pro",
                            origin = "https://app.nostos.page",
                            deviceName = "Pixel 10",
                            isCloud = true,
                        ),
                    onOpenSearch = {},
                    onOpenSettings = {},
                    onOpenDownloads = {},
                    onOpenBilling = {},
                    onOpenFeedback = {},
                    onConnectAgain = {},
                    onSignOut = {},
                )
            }
        }

        composeRule.onNodeWithText("AL").assertIsDisplayed()
        composeRule.onNodeWithText("Ada Lovelace").assertIsDisplayed()
        composeRule.onNodeWithText("ada@example.com").assertIsDisplayed()
        composeRule.onNodeWithText("Pro").assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.account_menu_badge_cloud)).assertIsDisplayed()
    }

    @Test
    fun selfHostedAccountMenuHidesBillingAndSupportsReconnectWhenSignedOut() {
        var reconnectClicks = 0

        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Dark) {
                AccountMenuSheetContent(
                    profile =
                        AccountDockProfile(
                            origin = "https://books.example.com",
                            deviceName = "Pixel 10",
                            isCloud = false,
                            signedOutByServer = true,
                        ),
                    onOpenSearch = {},
                    onOpenSettings = {},
                    onOpenDownloads = {},
                    onOpenBilling = {},
                    onOpenFeedback = {},
                    onConnectAgain = { reconnectClicks++ },
                    onSignOut = {},
                )
            }
        }

        composeRule.onNodeWithText("books.example.com").assertIsDisplayed()
        composeRule.onNodeWithText("Pixel 10").assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.account_menu_signed_out_badge)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.account_menu_badge_self_hosted)).assertIsDisplayed()
        composeRule.onNodeWithTag("account-menu-billing").assertDoesNotExist()
        composeRule.onNodeWithTag("account-menu-feedback").assertDoesNotExist()
        composeRule.onNodeWithTag("account-menu-reconnect").assertIsDisplayed().performClick()
        assertEquals(1, reconnectClicks)
    }
}
