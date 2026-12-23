package page.nostos.app.screenshots

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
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
import page.nostos.app.ui.capture.CaptureMode
import page.nostos.app.ui.capture.CaptureScreen
import page.nostos.app.ui.capture.CaptureUiState
import page.nostos.app.ui.screens.book.BookPrimaryAction
import page.nostos.app.ui.screens.book.BookScreen
import page.nostos.app.ui.screens.book.BookUiState
import page.nostos.app.ui.screens.home.HomeHighlight
import page.nostos.app.ui.screens.home.HomeScreen
import page.nostos.app.ui.screens.home.HomeUiState
import page.nostos.app.ui.screens.library.AdaptiveLibraryScreen
import page.nostos.app.ui.screens.library.LibraryScreen
import page.nostos.app.ui.screens.library.LibraryUiState
import page.nostos.app.ui.screens.library.flattenCollections
import page.nostos.app.ui.screens.notes.NoteEntry
import page.nostos.app.ui.screens.notes.NoteGroup
import page.nostos.app.ui.screens.notes.NoteTopic
import page.nostos.app.ui.screens.notes.NotesGrouping
import page.nostos.app.ui.screens.notes.NotesScreen
import page.nostos.app.ui.screens.notes.NotesUiState
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.app.ui.util.DayPart
import page.nostos.app.ui.util.simpleHtmlToText
import page.nostos.shared.repository.LibraryFilter
import page.nostos.shared.repository.LibrarySort
import page.nostos.shared.repository.ReadingStatus

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w900dp-h1200dp-mdpi", application = Application::class)
class TabletAndA11yScreenshotsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var homeState by mutableStateOf(sampleHomeState())
    private var libraryState by mutableStateOf(sampleLibraryState())
    private var notesState by mutableStateOf(sampleNotesState())

    private fun sampleHomeState(): HomeUiState {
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

    private fun sampleLibraryState(): LibraryUiState {
        val books = SampleData.summaries.filter { it.id != SampleData.MIDDLEMARCH_AUDIO_ID }
        return LibraryUiState(
            loaded = true,
            books = books,
            totalCount = books.size,
            collections = flattenCollections(SampleData.collections),
            view = LibraryView.Grid,
            sort = LibrarySort.Recent,
            filter = LibraryFilter(),
        )
    }

    private fun sampleBookState(): BookUiState =
        BookUiState(
            loaded = true,
            detail = SampleData.middlemarchDetail,
            annotations = SampleData.annotations.filter { it.bookId == SampleData.MIDDLEMARCH_ID },
            topicNames = SampleData.topics.associate { it.id to it.name },
            description = simpleHtmlToText(SampleData.middlemarchDetail.book.description),
            primaryAction = BookPrimaryAction.Download,
        )

    private fun sampleNotesState(): NotesUiState {
        val entries =
            SampleData.annotations.map { annotation ->
                val book = SampleData.summaries.firstOrNull { it.id == annotation.bookId }
                NoteEntry(
                    annotation = annotation,
                    bookTitle = book?.title,
                    author = book?.author,
                    topics =
                        annotation.topicIds.mapNotNull { id ->
                            SampleData.topics.firstOrNull { it.id == id }?.let { NoteTopic(it.id, it.name) }
                        },
                )
            }
        val groups =
            entries.groupBy { it.annotation.bookId }.map { (bookId, notes) ->
                val book = SampleData.summaries.firstOrNull { it.id == bookId }
                NoteGroup(
                    key = bookId,
                    title = book?.title,
                    subtitle = book?.author,
                    notes = notes,
                )
            }
        return NotesUiState(
            loaded = true,
            grouping = NotesGrouping.ByBook,
            groups = groups,
            totalNotes = entries.size,
        )
    }

    @Test
    fun tabletAndLargeTextScreenshots() {
        composeRule.setContent {
            TestScreenshotSurface(themeMode = ThemeMode.Light) {
                HomeScreen(
                    state = homeState,
                    onOpenSettings = {},
                    onConnectAgain = {},
                    onRefresh = {},
                    onOpenLibrary = {},
                    onOpenBook = { _, _ -> },
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("screenshots/home-tablet-light.png")
    }

    @Test
    fun libraryTwoPaneTabletScreenshot() {
        composeRule.setContent {
            TestScreenshotSurface(themeMode = ThemeMode.Light) {
                AdaptiveLibraryScreen(
                    onOpenBookCompact = {},
                    startPane = { paneModifier, openBook ->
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
                            onOpenBook = openBook,
                            modifier = paneModifier,
                        )
                    },
                    endPane = { _, onBack, _ ->
                        BookScreen(
                            state = sampleBookState(),
                            onBack = onBack,
                            onRetry = {},
                            onDownload = {},
                            onRead = {},
                            onOpenBook = {},
                            showBack = false,
                        )
                    },
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNode(hasText("Middlemarch") and hasClickAction()).performClick()
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("screenshots/library-tablet-light.png")
    }

    @Test
    fun notesTwoPaneTabletDarkScreenshot() {
        composeRule.setContent {
            TestScreenshotSurface(themeMode = ThemeMode.Dark) {
                NotesScreen(
                    state = notesState,
                    onQueryChange = {},
                    onGroupingSelect = {},
                    onClearTopicFocus = {},
                    onOpenNote = { _, _ -> },
                    onEditNote = {},
                    onDeleteNote = {},
                    onUndoDelete = {},
                    onEditTextChange = {},
                    onSaveEdit = {},
                    onCancelEdit = {},
                    onClearSearchAndTopic = {},
                    onOpenLibrary = {},
                    onRetry = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("screenshots/notes-tablet-dark.png")
    }

    @Test
    @Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
    fun phoneLargeTextScreenshots() {
        var showCapture by mutableStateOf(false)
        composeRule.setContent {
            TestScreenshotSurface(themeMode = ThemeMode.Light, fontScale = 2f) {
                if (showCapture) {
                    CaptureScreen(
                        state =
                            CaptureUiState(
                                mode = CaptureMode.Photo,
                                books = SampleData.summaries,
                                topics = SampleData.topics,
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
                } else {
                    HomeScreen(
                        state = homeState,
                        onOpenSettings = {},
                        onConnectAgain = {},
                        onRefresh = {},
                        onOpenLibrary = {},
                        onOpenBook = { _, _ -> },
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("screenshots/home-font200-light.png")
        composeRule.runOnIdle { showCapture = true }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("screenshots/capture-photo-font200-light.png")
    }
}
