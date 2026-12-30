package page.nostos.app.screenshots

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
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
import page.nostos.app.ui.components.LocalBorrowedCovers
import page.nostos.app.ui.components.LocalCoverImageProvider
import page.nostos.app.ui.screens.book.BookPrimaryAction
import page.nostos.app.ui.screens.book.BookScreen
import page.nostos.app.ui.screens.book.BookUiState
import page.nostos.app.ui.screens.book.DownloadFailure
import page.nostos.app.ui.screens.library.LibraryFilterSheetContent
import page.nostos.app.ui.screens.library.LibraryScreen
import page.nostos.app.ui.screens.library.LibraryUiState
import page.nostos.app.ui.screens.library.flattenCollections
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.app.ui.util.simpleHtmlToText
import page.nostos.app.ui.util.topicIdsByName
import page.nostos.shared.repository.BookDetail
import page.nostos.shared.repository.BookType
import page.nostos.shared.repository.CoverSource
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

    private val shownMention =
        SampleData.annotations
            .filter { it.bookId == SampleData.MIDDLEMARCH_ID }
            .map { annotation ->
                if (annotation.id == SampleData.ANNOTATION_SILENCE) {
                    annotation.copy(content = annotation.content + " See [[Attention]].")
                } else {
                    annotation
                }
            }

    private var borrowedCovers by mutableStateOf(emptyMap<String, CoverSource>())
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
        annotations: List<page.nostos.shared.repository.Annotation> = shownMention,
        action: BookPrimaryAction = BookPrimaryAction.Download,
        highlightId: String? = null,
    ): BookUiState =
        BookUiState(
            loaded = true,
            detail = detail,
            annotations = annotations,
            topicNames = SampleData.topics.associate { it.id to it.name },
            topicIdsByName = topicIdsByName(SampleData.topics),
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

    private fun captureSheet(
        name: String,
        themeMode: ThemeMode = ThemeMode.Light,
        scale: Float = 1f,
    ) {
        composeRule.runOnIdle { libraryState = libraryState.copy(optionsOpen = false) }
        composeRule.waitForIdle()
        composeRule.runOnIdle {
            theme = themeMode
            fontScale = scale
            scrollToBottom = false
            libraryState = libraryState.copy(optionsOpen = true)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("library-filter-sheet").captureRoboImage("screenshots/$name")
    }

    private fun setContent() {
        composeRule.setContent {
            TestScreenshotSurface(themeMode = theme, fontScale = fontScale) {
                CompositionLocalProvider(LocalBorrowedCovers provides borrowedCovers) {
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
    }

    @Test
    fun libraryScreenshots() {
        showLibrary = true
        setContent()
        composeRule.runOnIdle { libraryState = sampleLibraryState() }
        capture("library-light.png", ThemeMode.Light)
        capture("library-dark.png", ThemeMode.Dark)
        capture("library-150-light.png", ThemeMode.Light, 1.5f)
        capture("library-200-light.png", ThemeMode.Light, 2f)

        composeRule.runOnIdle { libraryState = sampleLibraryState().copy(view = LibraryView.List) }
        capture("library-list-light.png", ThemeMode.Light)
        capture("library-list-dark.png", ThemeMode.Dark)

        composeRule.runOnIdle {
            libraryState =
                sampleLibraryState().copy(
                    sort = LibrarySort.Added,
                    filter = LibraryFilter(status = ReadingStatus.Reading, collectionId = SampleData.COLLECTION_CLASSICS),
                )
        }
        capture("library-filters-active-light.png", ThemeMode.Light)
        capture("library-filters-active-dark.png", ThemeMode.Dark)

        composeRule.runOnIdle {
            libraryState =
                sampleLibraryState().copy(
                    optionsOpen = true,
                    sort = LibrarySort.Added,
                    filter = LibraryFilter(status = ReadingStatus.Reading, collectionId = SampleData.COLLECTION_CLASSICS),
                )
        }
        captureSheet("library-sheet-light.png", ThemeMode.Light)
        captureSheet("library-sheet-dark.png", ThemeMode.Dark)
        composeRule.runOnIdle { libraryState = sampleLibraryState() }
        composeRule.waitForIdle()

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
    fun editionIndicatorScreenshots() {
        showLibrary = true
        setContent()
        val grouped =
            SampleData.summaries
                .filter { it.id != SampleData.MIDDLEMARCH_AUDIO_ID }
                .map { book ->
                    if (book.id == SampleData.MIDDLEMARCH_ID) {
                        book.copy(
                            editionCount = 2,
                            editionTypes = listOf(BookType.Ebook, BookType.Audiobook),
                        )
                    } else {
                        book
                    }
                }
        composeRule.runOnIdle {
            libraryState = sampleLibraryState().copy(books = grouped, totalCount = grouped.size)
        }
        capture("library-editions-light.png", ThemeMode.Light)
        capture("library-editions-dark.png", ThemeMode.Dark)
        composeRule.runOnIdle {
            libraryState = libraryState.copy(view = LibraryView.List)
        }
        capture("library-editions-list-light.png", ThemeMode.Light)
        capture("library-editions-list-dark.png", ThemeMode.Dark)
    }

    /** Every other book has no cover of its own, and Middlemarch borrows its audiobook's. */
    @Test
    fun generatedCoverScreenshots() {
        val bare =
            SampleData.summaries
                .filter { it.id != SampleData.MIDDLEMARCH_AUDIO_ID }
                .mapIndexed { index, book ->
                    if (index % 2 == 0) book.copy(coverVersion = null) else book
                }
        borrowedCovers =
            mapOf(SampleData.MIDDLEMARCH_ID to CoverSource(SampleData.MIDDLEMARCH_AUDIO_ID, "c-e9588f92"))
        showLibrary = true
        setContent()
        composeRule.runOnIdle { libraryState = sampleLibraryState().copy(books = bare, totalCount = bare.size) }
        capture("library-generated-covers-light.png", ThemeMode.Light)
        capture("library-generated-covers-dark.png", ThemeMode.Dark)
        capture("library-generated-covers-200-light.png", ThemeMode.Light, 2f)
        composeRule.runOnIdle { libraryState = libraryState.copy(view = LibraryView.List) }
        capture("library-generated-covers-list-light.png", ThemeMode.Light)
        capture("library-generated-covers-list-dark.png", ThemeMode.Dark)

        borrowedCovers = emptyMap()
        val detail = SampleData.mobyDetail
        composeRule.runOnIdle {
            showLibrary = false
            bookState = sampleBookState(detail = detail.copy(book = detail.book.copy(coverVersion = null)))
        }
        capture("book-generated-cover-light.png", ThemeMode.Light)
        capture("book-generated-cover-dark.png", ThemeMode.Dark)
    }

    @Test
    fun filterSheetLargeTextScreenshots() {
        libraryState =
            sampleLibraryState().copy(
                optionsOpen = true,
                sort = LibrarySort.Added,
                filter = LibraryFilter(status = ReadingStatus.Reading, collectionId = SampleData.COLLECTION_CLASSICS),
            )
        composeRule.setContent {
            TestScreenshotSurface(themeMode = theme, fontScale = fontScale) {
                Box(modifier = Modifier.fillMaxSize().background(NostosTheme.colors.surface)) {
                    LibraryFilterSheetContent(
                        state = libraryState,
                        onDismiss = {},
                        onSortSelect = {},
                        onTypeToggle = {},
                        onStatusToggle = {},
                        onCollectionToggle = {},
                        onClearFilters = {},
                    )
                }
            }
        }
        capture("library-sheet-150-light.png", ThemeMode.Light, 1.5f)
        capture("library-sheet-200-light.png", ThemeMode.Light, 2f)
        capture("library-sheet-200-bottom-light.png", ThemeMode.Light, 2f, scrollBottom = true)
    }

    @Test
    fun bookPageScreenshots() {
        showLibrary = false
        setContent()
        composeRule.runOnIdle { bookState = sampleBookState() }
        capture("book-light.png", ThemeMode.Light)
        capture("book-dark.png", ThemeMode.Dark)
        capture("book-150-light.png", ThemeMode.Light, 1.5f)
        capture("book-200-light.png", ThemeMode.Light, 2f)
        capture("book-bottom-light.png", ThemeMode.Light, scrollBottom = true)
        capture("book-bottom-dark.png", ThemeMode.Dark, scrollBottom = true)
        capture("book-bottom-150-light.png", ThemeMode.Light, 1.5f, scrollBottom = true)
        capture("book-bottom-200-light.png", ThemeMode.Light, 2f, scrollBottom = true)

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
                                    bytes = 1_000_000,
                                    totalBytes = 2_400_000,
                                ),
                        ),
                ).copy(downloading = true, downloadPercent = 41)
        }
        capture("book-downloading-light.png", ThemeMode.Light)
        capture("book-downloading-dark.png", ThemeMode.Dark)

        composeRule.runOnIdle {
            bookState =
                sampleBookState(
                    detail =
                        SampleData.middlemarchDetail.copy(
                            localFile =
                                LocalFileInfo(
                                    bookId = SampleData.MIDDLEMARCH_ID,
                                    state = page.nostos.shared.repository.LocalFileState.Failed,
                                    failureReason = page.nostos.shared.repository.LocalFileFailureReasons.OFFLINE,
                                ),
                        ),
                ).copy(downloadFailure = DownloadFailure.Offline)
        }
        capture("book-download-failed-light.png", ThemeMode.Light)
        capture("book-download-failed-dark.png", ThemeMode.Dark)
    }
}
