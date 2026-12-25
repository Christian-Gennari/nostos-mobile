package page.nostos.app.screenshots

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import page.nostos.app.R
import page.nostos.app.readaloud.ReadAloudNotice
import page.nostos.app.readaloud.ReadAloudStatus
import page.nostos.app.readaloud.ReadAloudUiState
import page.nostos.app.readaloud.ReadAloudVoiceInfo
import page.nostos.app.testing.SampleData
import page.nostos.app.testing.TestScreenshotSurface
import page.nostos.app.ui.reader.EpubReaderActions
import page.nostos.app.ui.reader.EpubReaderOverlay
import page.nostos.app.ui.reader.ListenWhileReadingSheet
import page.nostos.app.ui.reader.ReadAloudActions
import page.nostos.app.ui.reader.ReadAloudBar
import page.nostos.app.ui.reader.ReaderPreferences
import page.nostos.app.ui.reader.epub.EpubReaderUiState
import page.nostos.app.ui.reader.epub.EpubStartPosition
import page.nostos.app.ui.theme.ThemeMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class ReadAloudScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var theme by mutableStateOf(ThemeMode.Light)
    private val app: Application = RuntimeEnvironment.getApplication()

    private fun capture(name: String) {
        composeRule.onRoot().captureRoboImage("screenshots/read-aloud-$name.png")
    }

    private fun captureLightAndDark(
        name: String,
        interact: (() -> Unit)? = null,
        content: @Composable () -> Unit,
    ) {
        theme = ThemeMode.Light
        composeRule.setContent {
            TestScreenshotSurface(themeMode = theme) {
                content()
            }
        }
        composeRule.waitForIdle()
        interact?.invoke()
        composeRule.waitForIdle()
        capture(name)
        composeRule.runOnIdle { theme = ThemeMode.Dark }
        composeRule.waitForIdle()
        capture("$name-dark")
    }

    private fun epubState(): EpubReaderUiState =
        EpubReaderUiState(
            bookId = SampleData.MOBY_ID,
            loading = false,
            error = false,
            bookTitle = "Moby-Dick",
            bookAuthor = "Herman Melville",
            localPath = "/books/moby.epub",
            startPosition = EpubStartPosition.Ready("epubcfi(/6/2!/4/2,/1:0)", 8.0),
            preferences = ReaderPreferences(),
            currentHref = "ch1.xhtml",
            percent = 8.0,
            chromeVisible = true,
            topics = SampleData.topics,
        )

    private val heart = ReadAloudVoiceInfo("af_heart", "Heart", "en-US")
    private val emma = ReadAloudVoiceInfo("bf_emma", "Emma", "en-GB")

    private fun playing(notice: ReadAloudNotice? = null): ReadAloudUiState =
        ReadAloudUiState(
            available = true,
            status = ReadAloudStatus.Playing,
            activeVoiceId = ReadAloudUiState.DEVICE_VOICE,
            selectedVoice = ReadAloudUiState.DEVICE_VOICE,
            notice = notice,
        )

    private fun serverVoices(): ReadAloudUiState =
        playing().copy(
            activeVoiceId = "server",
            voices = listOf(heart, emma),
            managed = true,
            selectedVoice = "bf_emma",
        )

    @Test
    fun readAloudBar() {
        captureLightAndDark("bar") {
            EpubReaderOverlay(
                state = epubState(),
                actions = EpubReaderActions(),
                readAloudState = playing(),
            )
        }
    }

    @Test
    fun readAloudBarAt200PercentText() {
        theme = ThemeMode.Light
        composeRule.setContent {
            TestScreenshotSurface(themeMode = theme, fontScale = 2f) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                    ReadAloudBar(state = playing(), actions = ReadAloudActions())
                }
            }
        }
        composeRule.waitForIdle()
        capture("bar-200")
    }

    @Test
    fun readAloudVoiceMenu() {
        captureLightAndDark(
            "voice-menu",
            interact = {
                composeRule.onNodeWithTag("read-aloud-voice").performClick()
            },
        ) {
            EpubReaderOverlay(
                state = epubState(),
                actions = EpubReaderActions(),
                readAloudState = serverVoices(),
            )
        }
    }

    @Test
    fun readAloudNoticeLine() {
        captureLightAndDark("notice") {
            EpubReaderOverlay(
                state = epubState(),
                actions = EpubReaderActions(),
                readAloudState = playing(notice = ReadAloudNotice.UsingDeviceVoice("ai_usage_limit_reached")),
            )
        }
    }

    @Test
    fun listenWhileReadingSheet() {
        captureLightAndDark("listen-sheet") {
            ListenWhileReadingSheet(
                bookTitle = "Moby-Dick",
                readAloudOffered = true,
                onReadAloud = {},
                onDismiss = {},
            )
        }
    }

    @Test
    fun readerMenuWithListenWhileReading() {
        captureLightAndDark(
            "reader-menu",
            interact = {
                composeRule
                    .onNodeWithContentDescription(app.getString(R.string.reader_more_actions))
                    .performClick()
            },
        ) {
            EpubReaderOverlay(
                state = epubState(),
                actions = EpubReaderActions(),
                readAloudState = ReadAloudUiState(available = true),
                readAloudActions = ReadAloudActions(),
            )
        }
    }
}
