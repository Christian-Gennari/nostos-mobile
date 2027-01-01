package page.nostos.app.screenshots

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import page.nostos.app.testing.SamplePage
import page.nostos.app.testing.TestScreenshotSurface
import page.nostos.app.ui.capture.CaptureMode
import page.nostos.app.ui.capture.CaptureScreen
import page.nostos.app.ui.capture.CaptureUiState
import page.nostos.app.ui.capture.KeptQuote
import page.nostos.app.ui.capture.PageCaptureCheck
import page.nostos.app.ui.capture.PageCaptureProblem
import page.nostos.app.ui.capture.PageCaptureState
import page.nostos.app.ui.capture.PageCaptureVoice
import page.nostos.app.ui.screens.settings.SettingsScreen
import page.nostos.app.ui.screens.settings.SettingsUiState
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.shared.repository.findOnPage

/** Keeping a quote from a paper page by saying what to keep (Nostos#2080). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class PageCaptureScreenshotsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var theme by mutableStateOf(ThemeMode.Light)
    private var fontScale by mutableFloatStateOf(1f)
    private var state by mutableStateOf(CaptureUiState())

    private val words = "The golden dreams at the start of chapter 7. I think he is right: we choose against our own interests."

    private fun showCapture() {
        composeRule.setContent {
            TestScreenshotSurface(themeMode = theme, fontScale = fontScale) {
                CaptureScreen(
                    state = state,
                    onBack = {},
                    onModeSelect = {},
                    onNoteTextChange = {},
                    onNoteBookChange = {},
                    onNotePageChange = {},
                    onSaveNote = {},
                    onPhotoBookChange = {},
                    onPhotoPageChange = {},
                    onPhotoNoteChange = {},
                    onOcrQuoteChange = {},
                    onPhotoBitmap = {},
                    onPhotoFailed = {},
                    onClearPhoto = {},
                    onSavePhotoQuote = {},
                    onBookTitleChange = {},
                    onBookAuthorChange = {},
                    onBookIsbnChange = {},
                    onLookupBook = {},
                    onOpenScanner = {},
                    onCloseScanner = {},
                    onBarcodeScanned = {},
                    onSaveBook = {},
                    onRetryPending = {},
                )
            }
        }
    }

    private fun shoot(
        name: String,
        shown: CaptureUiState,
        scale: Float = 1f,
        themes: List<ThemeMode> = listOf(ThemeMode.Light, ThemeMode.Dark),
    ) {
        themes.forEach { mode ->
            composeRule.runOnIdle {
                state = shown
                theme = mode
                fontScale = scale
            }
            composeRule.waitForIdle()
            composeRule.onRoot().captureRoboImage("screenshots/page-capture-$name-${mode.name.lowercase()}.png")
        }
    }

    private val page by lazy { SamplePage.photo() }
    private val base by lazy {
        CaptureUiState(
            mode = CaptureMode.Photo,
            books = SampleData.summaries,
            photoBookId = SampleData.summaries.first().id,
            photoPage = "21",
            photo = page.bitmap,
            pageWords = page.words,
        )
    }

    private fun saying(capture: PageCaptureState) = base.copy(pageCapture = capture)

    private val byHand = PageCaptureState(available = true, voiceAvailable = true, hasPhoto = true, byHand = true)
    private val kept by lazy {
        base.copy(
            photoPage = "",
            marked = findOnPage(page.words, QUOTE),
            kept = KeptQuote(QUOTE, "I think he is right: we choose against our own interests."),
            pageCapture = asking.copy(hasPhoto = false, savedQuote = QUOTE),
        )
    }

    @Test
    fun pageCaptureScreenshots() {
        showCapture()
        shoot("ask", saying(asking))
        shoot("speaking", saying(asking.copy(voice = PageCaptureVoice.Recording, voiceSeconds = 7)))
        shoot("write", saying(asking.copy(words = words)))
        shoot("working", saying(asking.copy(words = words, working = true)))
        shoot("no-ebook", saying(asking.copy(words = words, problem = PageCaptureProblem.NoEbook, photoCouldHelp = true)))
        shoot("unclear", saying(asking.copy(words = words, problem = PageCaptureProblem.Unclear)), themes = light)
        shoot("kept", kept)
        shoot("check", kept.copy(pageCapture = kept.pageCapture?.copy(check = PageCaptureCheck("n1", QUOTE))))
    }

    @Test
    fun markingScreenshots() {
        showCapture()
        shoot("aim", base.copy(photo = null, pageWords = emptyList()))
        shoot("mark", base.copy(pageCapture = byHand))
        shoot("marked", base.copy(pageCapture = byHand, marked = findOnPage(page.words, QUOTE), ocrQuoteText = QUOTE))
        shoot("unread", base.copy(pageWords = emptyList(), photoError = true), themes = light)
    }

    @Test
    @Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", fontScale = 2f, application = Application::class)
    fun largeTextScreenshots() {
        showCapture()
        shoot("ask-200", saying(asking), scale = 2f, themes = light)
        shoot("kept-200", kept, scale = 2f, themes = light)
    }

    @Test
    @Config(sdk = [35], qualifiers = "w1100dp-h800dp-mdpi", application = Application::class)
    fun tabletScreenshots() {
        showCapture()
        shoot("ask-tablet", saying(asking), themes = light)
        shoot("kept-tablet", kept, themes = light)
    }

    @Test
    fun pagePhotoSettingScreenshots() {
        composeRule.setContent {
            TestScreenshotSurface(themeMode = theme) {
                SettingsScreen(
                    state = SettingsUiState(pagePhotosToAi = true),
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
        listOf(ThemeMode.Light, ThemeMode.Dark).forEach { mode ->
            composeRule.runOnIdle { theme = mode }
            composeRule.onNodeWithTag("settings-page-photos").performScrollTo()
            composeRule.waitForIdle()
            composeRule.onRoot().captureRoboImage("screenshots/settings-page-photos-${mode.name.lowercase()}.png")
        }
    }

    private companion object {
        val asking = PageCaptureState(available = true, voiceAvailable = true, hasPhoto = true)
        val light = listOf(ThemeMode.Light)
        const val QUOTE =
            "But these are all golden dreams. Oh, tell me, who was it first announced, who was it first proclaimed, " +
                "that man only does nasty things because he does not know his own interests;"
    }
}
