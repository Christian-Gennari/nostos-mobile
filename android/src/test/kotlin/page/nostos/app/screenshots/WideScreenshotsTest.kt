package page.nostos.app.screenshots

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import page.nostos.app.data.LibraryView
import page.nostos.app.testing.SampleData
import page.nostos.app.testing.TestScreenshotSurface
import page.nostos.app.ui.screens.book.BookPrimaryAction
import page.nostos.app.ui.screens.book.BookScreen
import page.nostos.app.ui.screens.book.BookUiState
import page.nostos.app.ui.screens.home.HomeHighlight
import page.nostos.app.ui.screens.home.HomeScreen
import page.nostos.app.ui.screens.home.HomeUiState
import page.nostos.app.ui.screens.library.LibraryScreen
import page.nostos.app.ui.screens.library.LibraryUiState
import page.nostos.app.ui.screens.library.flattenCollections
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.app.ui.util.DayPart
import page.nostos.app.ui.util.simpleHtmlToText
import page.nostos.shared.repository.LibraryFilter
import page.nostos.shared.repository.LibrarySort
import page.nostos.shared.repository.ReadingStatus

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-mdpi", application = Application::class)
class WideScreenshotsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private enum class Screen {
        Home,
        Library,
        Book,
    }

    private var screen by mutableStateOf(Screen.Home)
    private var theme by mutableStateOf(ThemeMode.Light)
    private var fontScale by mutableFloatStateOf(1f)

    private val homeState: HomeUiState
        get() {
            val silence = SampleData.annotations.first { it.id == SampleData.ANNOTATION_SILENCE }
            return HomeUiState(
                loaded = true,
                greetingDay = "Tuesday",
                greetingPart = DayPart.Evening,
                current = SampleData.summaries.first { it.id == SampleData.MOBY_ID },
                openBooks =
                    listOf(
                        SampleData.summaries.first { it.id == SampleData.MIDDLEMARCH_ID },
                        SampleData.summaries.first { it.id == SampleData.MEDITATIONS_ID },
                        SampleData.summaries.first { it.id == SampleData.ODYSSEY_ID },
                        SampleData.summaries
                            .first { it.id == SampleData.WALDEN_ID }
                            .copy(readingStatus = ReadingStatus.Reading, progressPercent = 12.0),
                    ),
                hasAnyBooks = true,
                highlight =
                    HomeHighlight(
                        annotationId = silence.id,
                        bookId = silence.bookId,
                        bookTitle = "Middlemarch",
                        author = "George Eliot",
                        quote = silence.selectedText.orEmpty(),
                        pen = silence.highlightColour,
                        passage = silence.passageTitle,
                        monthName = "October",
                    ),
            )
        }

    private val libraryState: LibraryUiState
        get() {
            val books = SampleData.summaries.filter { it.id != SampleData.MIDDLEMARCH_AUDIO_ID }
            return LibraryUiState(
                loaded = true,
                books = books,
                totalCount = books.size,
                collections = flattenCollections(SampleData.collections),
                view = LibraryView.Grid,
                sort = LibrarySort.Recent,
                filter =
                    LibraryFilter(
                        status = ReadingStatus.Reading,
                        collectionId = SampleData.COLLECTION_CLASSICS,
                    ),
            )
        }

    private val bookState: BookUiState
        get() =
            BookUiState(
                loaded = true,
                detail = SampleData.middlemarchDetail,
                annotations = SampleData.annotations.filter { it.bookId == SampleData.MIDDLEMARCH_ID },
                topicNames = SampleData.topics.associate { it.id to it.name },
                description = simpleHtmlToText(SampleData.middlemarchDetail.book.description),
                primaryAction = BookPrimaryAction.Download,
            )

    private fun capture(
        name: String,
        screenValue: Screen,
        themeValue: ThemeMode,
    ) {
        composeRule.runOnIdle {
            screen = screenValue
            theme = themeValue
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("screenshots/$name")
    }

    @Test
    fun wideScreenshots() {
        composeRule.setContent {
            TestScreenshotSurface(themeMode = theme, fontScale = fontScale) {
                when (screen) {
                    Screen.Home -> {
                        HomeScreen(
                            state = homeState,
                            onOpenSettings = {},
                            onConnectAgain = {},
                            onRefresh = {},
                            onOpenLibrary = {},
                            onOpenBook = { _, _ -> },
                        )
                    }

                    Screen.Library -> {
                        LibraryScreen(
                            state = libraryState,
                            onQueryChange = {},
                            onToggleView = {},
                            onToggleOptions = {},
                            onSortSelect = {},
                            onTypeToggle = {},
                            onStatusToggle = {},
                            onDownloadedToggle = {},
                            onCollectionToggle = {},
                            onClearFilters = {},
                            onClearSearchAndFilters = {},
                            onSync = {},
                            onRetry = {},
                            onOpenBook = {},
                        )
                    }

                    Screen.Book -> {
                        BookScreen(
                            state = bookState,
                            onBack = {},
                            onRetry = {},
                            onDownload = {},
                            onRead = {},
                            onOpenBook = {},
                        )
                    }
                }
            }
        }
        capture("home-412-light.png", Screen.Home, ThemeMode.Light)
        capture("home-412-dark.png", Screen.Home, ThemeMode.Dark)
        capture("library-412-light.png", Screen.Library, ThemeMode.Light)
        capture("library-412-dark.png", Screen.Library, ThemeMode.Dark)
        capture("book-412-light.png", Screen.Book, ThemeMode.Light)
        capture("book-412-dark.png", Screen.Book, ThemeMode.Dark)
        composeRule.runOnIdle {
            fontScale = 2f
            screen = Screen.Home
            theme = ThemeMode.Light
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("screenshots/home-412-200-light.png")
        composeRule.runOnIdle {
            screen = Screen.Library
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("screenshots/library-412-200-light.png")
        composeRule.runOnIdle {
            screen = Screen.Book
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("screenshots/book-412-200-light.png")
    }
}
