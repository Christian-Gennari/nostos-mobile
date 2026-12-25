package page.nostos.app.ui.components

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import page.nostos.app.testing.TestScreenshotSurface
import page.nostos.app.ui.theme.ThemeMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class WebParityComponentsTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun dangerButtonCallsOnClick() {
        var clicks = 0
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                NostosButton(
                    text = "Delete",
                    onClick = { clicks += 1 },
                    style = NostosButtonStyle.Danger,
                )
            }
        }
        composeRule
            .onNodeWithText("Delete")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .performClick()
        assertEquals(1, clicks)
    }

    @Test
    fun segmentedSelectionExposesRadioSemanticsAndChangesSelection() {
        var selected by mutableStateOf("day")
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                NostosSegmented(
                    options = listOf("day" to "Day", "night" to "Night"),
                    selected = selected,
                    onSelect = { selected = it },
                )
            }
        }
        composeRule
            .onNodeWithText("Day")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
            .assertIsSelected()
        composeRule.onNodeWithText("Night").assertIsNotSelected().performClick()
        composeRule.waitForIdle()
        assertEquals("night", selected)
        composeRule.onNodeWithText("Night").assertIsSelected()
        composeRule.onNodeWithText("Day").assertIsNotSelected()
    }

    @Test
    fun dialogConfirmAndCancelCallTheirCallbacks() {
        var open by mutableStateOf(true)
        var result = ""
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                if (open) {
                    NostosDialog(
                        title = "Remove this?",
                        body = "This cannot be undone.",
                        confirmText = "Remove",
                        onConfirm = {
                            result = "confirmed"
                            open = false
                        },
                        onDismiss = {
                            result = "cancelled"
                            open = false
                        },
                    )
                }
            }
        }
        composeRule.onNodeWithText("Remove").performClick()
        composeRule.waitForIdle()
        assertEquals("confirmed", result)

        composeRule.runOnIdle {
            result = ""
            open = true
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.waitForIdle()
        assertEquals("cancelled", result)
    }

    @Test
    fun textFieldIsFoundByItsLabel() {
        var value by mutableStateOf("")
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                NostosTextField(
                    value = value,
                    onValueChange = { value = it },
                    label = "Phone name",
                )
            }
        }
        composeRule.onNodeWithContentDescription("Phone name").assertExists().performTextInput("Pixel")
        composeRule.waitForIdle()
        assertEquals("Pixel", value)
    }
}
