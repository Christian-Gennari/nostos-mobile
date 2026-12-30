package page.nostos.app.ui.screens.settings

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
import page.nostos.app.data.NOSTOS_FEEDBACK_URL
import page.nostos.app.testing.TestScreenshotSurface
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.shared.auth.AccountState
import page.nostos.shared.repository.AccountInfo

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class SettingsWebLinksSemanticsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val strings = RuntimeEnvironment.getApplication()

    private fun account(origin: String) =
        AccountInfo(
            origin = origin,
            deviceName = "Pixel 10",
            serverVersion = "1.4.2",
            state = AccountState.SignedIn,
            pairedAtMillis = 1L,
            lastSyncAtMillis = 2L,
        )

    private fun cloudState() =
        SettingsUiState(
            account = account("https://app.nostos.page"),
            webSettings = webSettingsLinks("https://app.nostos.page"),
            feedbackUrl = feedbackUrl("https://app.nostos.page"),
        )

    private fun selfHostedState() =
        SettingsUiState(
            account = account("https://nostos.example.com"),
            webSettings = webSettingsLinks("https://nostos.example.com"),
            feedbackUrl = feedbackUrl("https://nostos.example.com"),
        )

    private var state by mutableStateOf(cloudState())
    private val opened = mutableListOf<String>()

    private fun setContent() {
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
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
                    onOpenWebSettings = { opened += it },
                )
            }
        }
    }

    private fun openWebSection() {
        composeRule.onNodeWithTag("settings-web-toggle").performScrollTo().performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun cloudShowsWebSectionsAccountAndFeedbackAndEachOpensItsUrl() {
        setContent()
        val heading = strings.getString(R.string.settings_section_web)
        composeRule.onNodeWithText(heading).performScrollTo().assertIsDisplayed()

        val sections =
            listOf(
                R.string.settings_web_library to "/settings?section=library",
                R.string.settings_web_import to "/settings?section=import",
                R.string.settings_web_assistant to "/settings?section=assistant",
                R.string.settings_web_apps to "/settings?section=apps",
                R.string.settings_web_companions to "/settings?section=devices",
                R.string.settings_web_data to "/settings/library",
                R.string.settings_web_account to "/settings?section=account",
            )
        val button = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)
        for ((labelRes, path) in sections) {
            val label = strings.getString(labelRes)
            openWebSection()
            val node = composeRule.onNode(hasText(label) and hasClickAction())
            node.performScrollTo().assertIsDisplayed().assert(button)
            node.performClick()
            composeRule.runOnIdle { assertEquals("https://app.nostos.page$path", opened.last()) }
        }
        val feedback = composeRule.onNodeWithText(strings.getString(R.string.settings_web_feedback))
        feedback
            .performScrollTo()
            .assertIsDisplayed()
            .assert(button)
            .performClick()
        composeRule.runOnIdle { assertEquals(NOSTOS_FEEDBACK_URL, opened.last()) }
        composeRule.runOnIdle {
            assertEquals(sections.size + 1, opened.size)
            assertTrue(opened.none { it.contains("token", ignoreCase = true) })
            assertTrue(opened.none { it.contains("@") })
        }
    }

    @Test
    fun selfHostedShowsOnlySelfHostedSectionsAndNoFeedback() {
        state = selfHostedState()
        setContent()
        openWebSection()
        val button = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)
        composeRule
            .onNodeWithText(strings.getString(R.string.settings_web_connections))
            .performScrollTo()
            .assertIsDisplayed()
            .assert(button)
            .performClick()
        composeRule.runOnIdle {
            assertEquals("https://nostos.example.com/settings?section=connections", opened.single())
        }
        openWebSection()
        composeRule
            .onNodeWithText(strings.getString(R.string.settings_web_external))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule
            .onNode(hasText(strings.getString(R.string.settings_web_account)) and hasClickAction())
            .assertDoesNotExist()
        composeRule
            .onNode(hasText(strings.getString(R.string.settings_web_feedback)) and hasClickAction())
            .assertDoesNotExist()
    }

    @Test
    fun unknownServerHasNoWebSection() {
        state = SettingsUiState()
        setContent()
        composeRule.onNodeWithText(strings.getString(R.string.settings_section_web)).assertDoesNotExist()
        composeRule.onNodeWithText(strings.getString(R.string.settings_web_feedback)).assertDoesNotExist()
    }
}
