package page.nostos.app.screenshots

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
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
import page.nostos.app.testing.TestScreenshotSurface
import page.nostos.app.ui.capture.CaptureMode
import page.nostos.app.ui.capture.CaptureSavedNotice
import page.nostos.app.ui.capture.CaptureScreen
import page.nostos.app.ui.capture.CaptureUiState
import page.nostos.app.ui.capture.PageCaptureCheck
import page.nostos.app.ui.capture.PageCaptureProblem
import page.nostos.app.ui.capture.PageCaptureState
import page.nostos.app.ui.capture.PageCaptureVoice
import page.nostos.app.ui.screens.settings.SettingsScreen
import page.nostos.app.ui.screens.settings.SettingsUiState
import page.nostos.app.ui.theme.ThemeMode

/** Keeping a quote from a paper page by saying what to keep (Nostos#2080). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class PageCaptureScreenshotsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var theme by mutableStateOf(ThemeMode.Light)
    private var fontScale by mutableFloatStateOf(1f)
    private var capture by mutableStateOf(asking)

    private val words = "The golden dreams at the start of chapter 7. I think he is right: we choose against our own interests."

    private fun showCapture() {
        composeRule.setContent {
            TestScreenshotSurface(themeMode = theme, fontScale = fontScale) {
                CaptureScreen(
                    state =
                        CaptureUiState(
                            mode = CaptureMode.Photo,
                            books = SampleData.summaries,
                            photoBookId = SampleData.summaries.first().id,
                            photoPage = "21",
                            photoHasImage = capture.hasPhoto,
                            pageCapture = capture,
                            savedNotice = CaptureSavedNotice.PageQuote.takeIf { capture.savedQuote != null && capture.check == null },
                        ),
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
                    onToggleOcrWord = { _, _ -> },
                    onToggleOcrLine = {},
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
        state: PageCaptureState,
        scale: Float = 1f,
        themes: List<ThemeMode> = listOf(ThemeMode.Light, ThemeMode.Dark),
    ) {
        themes.forEach { mode ->
            composeRule.runOnIdle {
                capture = state
                theme = mode
                fontScale = scale
            }
            composeRule.waitForIdle()
            composeRule.onRoot().captureRoboImage("screenshots/page-capture-$name-${mode.name.lowercase()}.png")
        }
    }

    @Test
    fun pageCaptureScreenshots() {
        showCapture()
        val typed = asking.copy(words = words)
        shoot("ask", asking)
        shoot("ask-200", typed, scale = 2f, themes = listOf(ThemeMode.Light))
        shoot("speaking", asking.copy(voice = PageCaptureVoice.Recording, voiceSeconds = 7))
        shoot("working", typed.copy(working = true))
        shoot("no-ebook", typed.copy(problem = PageCaptureProblem.NoEbook, photoCouldHelp = true))
        shoot(
            "check",
            asking.copy(savedQuote = QUOTE, check = PageCaptureCheck("n1", page(), QUOTE)),
        )
        shoot("saved", asking.copy(hasPhoto = false, savedQuote = QUOTE))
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

    private fun page(): Bitmap {
        val bitmap = Bitmap.createBitmap(600, 760, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.rgb(240, 232, 214))
        val paint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(50, 44, 38)
                textSize = 24f
            }
        PAGE.lines().forEachIndexed { index, line -> canvas.drawText(line, 40f, 80f + index * 40f, paint) }
        return bitmap
    }

    private companion object {
        val asking = PageCaptureState(available = true, voiceAvailable = true, hasPhoto = true)
        const val QUOTE = "But these are all golden dreams."
        const val PAGE =
            "VII\n\nBut these are all golden dreams. Oh, tell me,\nwho was it first announced, who was it first\n" +
                "proclaimed, that man only does nasty things\nbecause he does not know his own interests"
    }
}
