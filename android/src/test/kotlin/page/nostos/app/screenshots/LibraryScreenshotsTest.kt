package page.nostos.app.screenshots

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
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
import page.nostos.app.ui.components.LocalCoverImageProvider
import page.nostos.app.ui.screens.book.BookPrimaryAction
import page.nostos.app.ui.screens.book.BookScreen
import page.nostos.app.ui.screens.book.BookUiState
import page.nostos.app.ui.screens.library.LibraryScreen
import page.nostos.app.ui.screens.library.LibraryUiState
import page.nostos.app.ui.screens.library.flattenCollections
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.app.ui.util.simpleHtmlToText
import page.nostos.shared.repository.BookDetail
import page.nostos.shared.repository.LibraryFilter
import page.nostos.shared.repository.LibrarySort
import page.nostos.shared.repository.LocalFileInfo
import page.nostos.shared.repository.ReadingStatus

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class LibraryScreenshotsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var showLibrary by mutableStateOf(true)
    private var libraryState by mutableStateOf(sampleLibraryState())
    private var bookState by mutableStateOf(sampleBookState())
    private var theme by mutableStateOf(ThemeMode.Light)
    private var fontScale by mutableFloatStateOf(1f)
    private var scrollToBottom by mutableStateOf(false)

    private fun sampleLibraryState(): LibraryUiState {
        val all = SampleData.summaries.filter { it.id != SampleData.MIDDLEMARCH_AUDIO_ID }
        return LibraryUiState(
            loaded = true,
            books = all,
            totalCount = all.size,
            collections = flattenCollections(SampleData.collections),
            view = LibraryView.Grid,
            sort = LibrarySort.Recent,
            filter = LibraryFilter(),
        )
    }

    private fun sampleBookState(
        detail: BookDetail = SampleData.middlemarchDetail,
        annotations: List<page.nostos.shared.repository.Annotation> =
            SampleData.annotations.filter { it.bookId == SampleData.MIDDLEMARCH_ID },
        action: BookPrimaryAction = BookPrimaryAction.Download,
        highlightId: String? = null,
    ): BookUiState =
        BookUiState(
            loaded = true,
            detail = detail,
            annotations = annotations,
            topicNames = SampleData.topics.associate { it.id to it.name },
            description = simpleHtmlToText(detail.book.description),
            highlightId = highlightId,
            primaryAction = action,
        )

    private fun capture(
        name: String,
        themeMode: ThemeMode = theme,
        scale: Float = 1f,
        scrollBottom: Boolean = false,
    ) {
        composeRule.runOnIdle {
            theme = themeMode
            fontScale = scale
            scrollToBottom = scrollBottom
        }
        composeRule.waitForIdle()
        if (composeRule.onAllNodes(hasScrollAction()).fetchSemanticsNodes().isNotEmpty()) {
            composeRule
                .onAllNodes(hasScrollAction())
                .onFirst()
                .performSemanticsAction(SemanticsActions.ScrollBy) { action ->
                    action(0f, if (scrollBottom) 10_000f else -10_000f)
                }
            composeRule.waitForIdle()
        }
        composeRule.onRoot().captureRoboImage("screenshots/$name")
    }

    private fun setContent() {
        composeRule.setContent {
            TestScreenshotSurface(themeMode = theme, fontScale = fontScale) {
                if (showLibrary) {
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
                } else {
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

    @Test
    fun libraryScreenshots() {
        showLibrary = true
        setContent()
        composeRule.runOnIdle { libraryState = sampleLibraryState() }
        capture("library-light.png", ThemeMode.Light)
        capture("library-dark.png", ThemeMode.Dark)
        capture("library-200-light.png", ThemeMode.Light, 2f)

        composeRule.runOnIdle { libraryState = sampleLibraryState().copy(view = LibraryView.List) }
        capture("library-list-light.png", ThemeMode.Light)
        capture("library-list-dark.png", ThemeMode.Dark)

        composeRule.runOnIdle {
            libraryState =
                sampleLibraryState().copy(
                    optionsOpen = true,
                    sort = LibrarySort.Added,
                    filter = LibraryFilter(status = ReadingStatus.Reading, collectionId = SampleData.COLLECTION_CLASSICS),
                )
        }
        capture("library-filters-light.png", ThemeMode.Light)
        capture("library-filters-dark.png", ThemeMode.Dark)

        composeRule.runOnIdle {
            libraryState =
                sampleLibraryState().copy(
                    query = "zzzz",
                    books = emptyList(),
                )
        }
        capture("library-no-matches-light.png", ThemeMode.Light)
        capture("library-no-matches-dark.png", ThemeMode.Dark)

        composeRule.runOnIdle {
            libraryState =
                sampleLibraryState().copy(
                    books = emptyList(),
                    totalCount = 0,
                )
        }
        capture("library-empty-light.png", ThemeMode.Light)
        capture("library-empty-dark.png", ThemeMode.Dark)

        composeRule.runOnIdle {
            libraryState =
                sampleLibraryState().copy(
                    books =
                        SampleData.summaries.take(6).mapIndexed { index, book ->
                            if (index % 3 == 1) book.copy(coverVersion = null) else book
                        },
                )
        }
        capture("library-placeholders-light.png", ThemeMode.Light)
        capture("library-placeholders-dark.png", ThemeMode.Dark)
    }

    @Test
    fun bookPageScreenshots() {
        showLibrary = false
        setContent()
        composeRule.runOnIdle { bookState = sampleBookState() }
        capture("book-light.png", ThemeMode.Light)
        capture("book-dark.png", ThemeMode.Dark)
        capture("book-200-light.png", ThemeMode.Light, 2f)
        capture("book-bottom-light.png", ThemeMode.Light, scrollBottom = true)
        capture("book-bottom-dark.png", ThemeMode.Dark, scrollBottom = true)

        composeRule.runOnIdle {
            bookState =
                sampleBookState(
                    detail = SampleData.mobyDetail,
                    annotations = SampleData.annotations.filter { it.bookId == SampleData.MOBY_ID },
                    action = BookPrimaryAction.Read,
                ).copy(readNotice = true)
        }
        capture("book-read-light.png", ThemeMode.Light)
        capture("book-read-dark.png", ThemeMode.Dark)

        composeRule.runOnIdle { bookState = sampleBookState(detail = SampleData.meditationsDetail, annotations = emptyList()) }
        capture("book-empty-notes-light.png", ThemeMode.Light)
        capture("book-empty-notes-dark.png", ThemeMode.Dark)

        composeRule.runOnIdle {
            bookState =
                BookUiState(
                    loaded = true,
                    missing = true,
                    primaryAction = BookPrimaryAction.None,
                )
        }
        capture("book-missing-light.png", ThemeMode.Light)
        capture("book-missing-dark.png", ThemeMode.Dark)

        composeRule.runOnIdle {
            bookState =
                BookUiState(
                    loaded = false,
                    error = true,
                )
        }
        capture("book-error-light.png", ThemeMode.Light)
        capture("book-error-dark.png", ThemeMode.Dark)

        composeRule.runOnIdle {
            bookState =
                sampleBookState(
                    detail =
                        SampleData.middlemarchDetail.copy(
                            localFile =
                                LocalFileInfo(
                                    bookId = SampleData.MIDDLEMARCH_ID,
                                    state = page.nostos.shared.repository.LocalFileState.Running,
                                    bytes = 120_000,
                                    totalBytes = 2_400_000,
                                ),
                        ),
                ).copy(downloading = true)
        }
        capture("book-downloading-light.png", ThemeMode.Light)
    }
}
