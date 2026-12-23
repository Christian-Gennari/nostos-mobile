package page.nostos.app.screenshots

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import page.nostos.app.testing.TestScreenshotSurface
import page.nostos.app.ui.screens.downloads.DownloadCollectionSummary
import page.nostos.app.ui.screens.downloads.DownloadsScreen
import page.nostos.app.ui.screens.downloads.DownloadsUiState
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.shared.repository.BookType
import page.nostos.shared.repository.DownloadedBook
import page.nostos.shared.repository.LocalFileInfo
import page.nostos.shared.repository.LocalFileState

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class DownloadsScreenshotsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var theme by mutableStateOf(ThemeMode.Light)
    private var fontScale by mutableFloatStateOf(1f)

    private fun book(
        id: String,
        title: String,
        state: LocalFileState,
        bytes: Long = 0,
        total: Long? = null,
        needsRefresh: Boolean = false,
    ): DownloadedBook =
        DownloadedBook(
            bookId = id,
            title = title,
            author = "Author",
            coverVersion = null,
            type = BookType.Ebook,
            format = "epub",
            file =
                LocalFileInfo(
                    bookId = id,
                    state = state,
                    bytes = bytes,
                    totalBytes = total,
                    needsRefresh = needsRefresh,
                ),
        )

    private val sampleState =
        DownloadsUiState(
            loaded = true,
            active =
                listOf(
                    book("a1", "Middlemarch", LocalFileState.Running, bytes = 1_000_000, total = 2_400_000),
                    book("a2", "Moby-Dick", LocalFileState.Paused, bytes = 500_000, total = 2_000_000),
                    book("a3", "Walden", LocalFileState.WaitingWifi, bytes = 0, total = 1_200_000),
                ),
            downloaded =
                listOf(
                    book("d1", "Meditations", LocalFileState.Done, bytes = 1_200_000, total = 1_200_000),
                    book("d2", "Frankenstein", LocalFileState.Done, bytes = 980_000, total = 980_000, needsRefresh = true),
                ),
            collections = listOf(DownloadCollectionSummary("c1", "Classics", 2)),
            totalBytesUsed = 2_180_000,
            downloadedCount = 2,
            freeBytes = 8_400_000,
            wifiOnly = true,
        )

    private fun capture(
        name: String,
        themeMode: ThemeMode,
    ) {
        composeRule.runOnIdle { theme = themeMode }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("screenshots/$name")
    }

    @Test
    fun downloadsScreenScreenshots() {
        composeRule.setContent {
            TestScreenshotSurface(themeMode = theme, fontScale = fontScale) {
                DownloadsScreen(state = sampleState, onBack = {})
            }
        }
        capture("downloads-light.png", ThemeMode.Light)
        capture("downloads-dark.png", ThemeMode.Dark)
    }
}
