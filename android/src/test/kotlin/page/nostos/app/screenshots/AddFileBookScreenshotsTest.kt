package page.nostos.app.screenshots

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import page.nostos.app.R
import page.nostos.app.data.SharedFileKind
import page.nostos.app.testing.SampleData
import page.nostos.app.testing.TestScreenshotSurface
import page.nostos.app.ui.capture.AddFileBookScreen
import page.nostos.app.ui.capture.AddFileBookUiState
import page.nostos.app.ui.theme.ThemeMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class AddFileBookScreenshotsTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun addFileScreenshots() {
        var theme by mutableStateOf(ThemeMode.Light)
        val audio =
            AddFileBookUiState(
                preparing = false,
                fileName = "George Eliot - Middlemarch.m4b",
                kind = SharedFileKind.M4b,
                title = "Middlemarch",
                author = "George Eliot",
                existing = SampleData.summaries.first(),
            )
        var state by mutableStateOf(audio)
        composeRule.setContent {
            TestScreenshotSurface(themeMode = theme) {
                AddFileBookScreen(state = state, screenTitle = stringResource(R.string.add_file_title), onBack = {})
            }
        }
        val states =
            mapOf(
                "edition" to audio,
                "ebook" to
                    audio.copy(
                        fileName = "middlemarch.epub",
                        kind = SharedFileKind.Epub,
                        title = "",
                        titleMissing = true,
                        isbn = "123",
                        isbnInvalid = true,
                        existing = null,
                    ),
                "unreadable" to AddFileBookUiState(preparing = false, unreadable = true),
            )
        for ((name, shown) in states) {
            for ((suffix, mode) in listOf("light" to ThemeMode.Light, "dark" to ThemeMode.Dark)) {
                composeRule.runOnIdle {
                    state = shown
                    theme = mode
                }
                composeRule.waitForIdle()
                composeRule.onRoot().captureRoboImage("screenshots/add-file-$name-$suffix.png")
            }
        }
    }
}
