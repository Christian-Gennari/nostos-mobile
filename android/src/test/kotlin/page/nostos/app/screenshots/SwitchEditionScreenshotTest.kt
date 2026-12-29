package page.nostos.app.screenshots

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.CompletableDeferred
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import page.nostos.app.R
import page.nostos.app.testing.SampleData
import page.nostos.app.testing.TestScreenshotSurface
import page.nostos.app.ui.reader.EpubReaderActions
import page.nostos.app.ui.reader.EpubReaderOverlay
import page.nostos.app.ui.reader.ReaderPreferences
import page.nostos.app.ui.reader.SwitchEditionDialog
import page.nostos.app.ui.reader.SwitchEditionOutcome
import page.nostos.app.ui.reader.epub.EpubReaderUiState
import page.nostos.app.ui.reader.epub.EpubStartPosition
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.shared.repository.BookSummary
import page.nostos.shared.repository.BookType
import page.nostos.shared.repository.ReadingStatus

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class SwitchEditionScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var theme by mutableStateOf(ThemeMode.Light)
    private val app: Application = RuntimeEnvironment.getApplication()

    private fun capture(name: String) {
        composeRule.onRoot().captureRoboImage("screenshots/switch-edition-$name.png")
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

    private fun edition(
        id: String,
        type: BookType = BookType.Ebook,
        format: String? = "epub",
        edition: String? = null,
        progress: Double = 0.0,
    ): BookSummary =
        BookSummary(
            id = id,
            workId = SampleData.MOBY_WORK,
            type = type,
            title = "Moby-Dick",
            author = "Herman Melville",
            series = null,
            coverVersion = null,
            hasFile = true,
            readingStatus = ReadingStatus.Unread,
            progressPercent = progress,
            location = null,
            lastReadAtMillis = null,
            favourite = false,
            rating = 0,
            format = format,
            edition = edition,
        )

    private val editions =
        listOf(
            edition(
                id = "audio-1",
                type = BookType.Audiobook,
                format = "audiobook",
                edition = "Naxos AudioBooks",
                progress = 31.0,
            ),
            edition(id = "pdf-1", format = "pdf"),
            edition(id = "epub-1", format = "epub", edition = "Penguin Classics", progress = 42.0),
        )

    private fun epubState(editions: List<BookSummary> = this.editions): EpubReaderUiState =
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
            editions = editions,
            topics = SampleData.topics,
        )

    private fun dialogScene(onChoose: suspend (String) -> SwitchEditionOutcome): @Composable () -> Unit =
        {
            var visible by remember { mutableStateOf(true) }
            Box(modifier = Modifier.fillMaxSize()) {
                EpubReaderOverlay(
                    state = epubState(),
                    actions = EpubReaderActions(),
                )
                if (visible) {
                    SwitchEditionDialog(
                        bookTitle = "Moby-Dick",
                        editions = editions,
                        sourceBookId = SampleData.MOBY_ID,
                        onChoose = onChoose,
                        onOpenWhereLeft = { visible = false },
                        onDismiss = { visible = false },
                    )
                }
            }
        }

    @Test
    fun dialog() {
        captureLightAndDark("dialog", content = dialogScene { SwitchEditionOutcome.Opened })
    }

    @Test
    fun busyRow() {
        val gate = CompletableDeferred<SwitchEditionOutcome>()
        captureLightAndDark(
            "busy",
            interact = {
                composeRule.onNodeWithTag("switch-edition-audiobook").performSemanticsAction(SemanticsActions.OnClick)
            },
            content = dialogScene { gate.await() },
        )
    }

    @Test
    fun declinedPlace() {
        captureLightAndDark(
            "declined",
            interact = {
                composeRule.onNodeWithTag("switch-edition-audiobook").performSemanticsAction(SemanticsActions.OnClick)
            },
            content = dialogScene { SwitchEditionOutcome.PlaceNotFound },
        )
    }

    @Test
    fun dialogAt200PercentText() {
        theme = ThemeMode.Light
        RuntimeEnvironment.setFontScale(2f)
        try {
            composeRule.setContent {
                TestScreenshotSurface(themeMode = theme) {
                    var visible by remember { mutableStateOf(true) }
                    Box(modifier = Modifier.fillMaxSize().background(NostosTheme.colors.background)) {
                        if (visible) {
                            SwitchEditionDialog(
                                bookTitle = "Moby-Dick",
                                editions = editions,
                                sourceBookId = SampleData.MOBY_ID,
                                onChoose = { SwitchEditionOutcome.Opened },
                                onOpenWhereLeft = { visible = false },
                                onDismiss = { visible = false },
                            )
                        }
                    }
                }
            }
            composeRule.waitForIdle()
            capture("dialog-200")
        } finally {
            RuntimeEnvironment.setFontScale(1f)
        }
    }

    @Test
    fun readerMenuShowsSwitchEdition() {
        captureLightAndDark(
            "reader-menu",
            interact = {
                composeRule
                    .onNodeWithContentDescription(app.getString(R.string.reader_more_actions))
                    .performSemanticsAction(SemanticsActions.OnClick)
            },
        ) {
            EpubReaderOverlay(
                state = epubState(),
                actions = EpubReaderActions(),
            )
        }
    }
}
