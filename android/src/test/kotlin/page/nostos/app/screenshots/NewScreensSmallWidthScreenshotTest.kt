package page.nostos.app.screenshots

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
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
import page.nostos.app.ui.screens.home.HomeScreen
import page.nostos.app.ui.screens.home.HomeUiState
import page.nostos.app.ui.screens.library.LibraryFilterSheetContent
import page.nostos.app.ui.screens.library.LibraryScreen
import page.nostos.app.ui.screens.library.LibraryUiState
import page.nostos.app.ui.screens.library.flattenCollections
import page.nostos.app.ui.screens.notes.NoteEntry
import page.nostos.app.ui.screens.notes.NoteGroup
import page.nostos.app.ui.screens.notes.NoteTopic
import page.nostos.app.ui.screens.notes.NotesGrouping
import page.nostos.app.ui.screens.notes.NotesScreen
import page.nostos.app.ui.screens.notes.NotesUiState
import page.nostos.app.ui.screens.search.SearchNoteResult
import page.nostos.app.ui.screens.search.SearchScreen
import page.nostos.app.ui.screens.search.SearchUiState
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.app.ui.util.DayPart
import page.nostos.app.ui.util.simpleHtmlToText
import page.nostos.shared.repository.AnnotationSearchHit
import page.nostos.shared.repository.BookType
import page.nostos.shared.repository.LibraryFilter
import page.nostos.shared.repository.LibrarySort

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w320dp-h780dp-mdpi", application = Application::class)
class NewScreensSmallWidthScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    private enum class Screen {
        Home,
        Library,
        Book,
        Notes,
        Search,
    }

    private var screen by mutableStateOf(Screen.Home)
    private var filterSheetOpen by mutableStateOf(false)

    private val homeState: HomeUiState
        get() {
            val silence = SampleData.annotations.first { it.id == SampleData.ANNOTATION_SILENCE }
            return HomeUiState(
                loaded = true,
                greetingDay = "Tuesday",
                greetingPart = DayPart.Evening,
                current = SampleData.summaries.first { it.id == SampleData.MOBY_ID },
                openBooks = listOf(SampleData.summaries.first { it.id == SampleData.MIDDLEMARCH_ID }),
                hasAnyBooks = true,
                highlight =
                    page.nostos.app.ui.screens.home.HomeHighlight(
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
                filter = LibraryFilter(),
            )
        }

    private val bookState: BookUiState
        get() =
            BookUiState(
                loaded = true,
                detail = SampleData.middlemarchDetail.copy(localFile = SampleData.mobyDetail.localFile),
                annotations = SampleData.annotations.filter { it.bookId == SampleData.MIDDLEMARCH_ID },
                topicNames = SampleData.topics.associate { it.id to it.name },
                description = simpleHtmlToText(SampleData.middlemarchDetail.book.description),
                primaryAction = BookPrimaryAction.Download,
            )

    private val notesState: NotesUiState
        get() {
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
            return NotesUiState(
                loaded = true,
                grouping = NotesGrouping.ByBook,
                groups =
                    listOf(
                        NoteGroup(
                            key = SampleData.MIDDLEMARCH_ID,
                            title = "Middlemarch",
                            subtitle = "George Eliot",
                            notes = entries.filter { it.annotation.bookId == SampleData.MIDDLEMARCH_ID },
                        ),
                        NoteGroup(
                            key = SampleData.MOBY_ID,
                            title = "Moby-Dick",
                            subtitle = "Herman Melville",
                            notes = entries.filter { it.annotation.bookId == SampleData.MOBY_ID },
                        ),
                    ),
                totalNotes = entries.size,
            )
        }

    private val searchState: SearchUiState
        get() {
            val noteHit =
                AnnotationSearchHit(
                    id = SampleData.ANNOTATION_SILENCE,
                    bookId = SampleData.MIDDLEMARCH_ID,
                    kind = SampleData.annotations.first().kind,
                    selectedText = SampleData.annotations.first { it.id == SampleData.ANNOTATION_SILENCE }.selectedText,
                    content = "The whole book in one sentence.",
                    passageTitle = "Chapter 20",
                    updatedAtMillis = SampleData.DECEMBER_10,
                    highlightColour = "sage",
                )
            return SearchUiState(
                query = "m",
                searched = true,
                books = SampleData.summaries.filter { it.id != SampleData.MIDDLEMARCH_AUDIO_ID }.take(3),
                notes = listOf(SearchNoteResult(noteHit, "Middlemarch")),
                topics = SampleData.topics.filter { it.name.contains("m", ignoreCase = true) },
            )
        }

    private fun capture(
        name: String,
        value: Screen,
    ) {
        composeRule.runOnIdle { screen = value }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("screenshots/$name")
    }

    @Test
    fun newScreensAt320dpAnd200Percent() {
        composeRule.setContent {
            TestScreenshotSurface(themeMode = ThemeMode.Light, fontScale = 2f) {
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
                        if (filterSheetOpen) {
                            Box(modifier = Modifier.fillMaxSize().background(NostosTheme.colors.surface)) {
                                LibraryFilterSheetContent(
                                    state = libraryState.copy(optionsOpen = true),
                                    onDismiss = {},
                                    onSortSelect = {},
                                    onTypeToggle = {},
                                    onStatusToggle = {},
                                    onCollectionToggle = {},
                                    onClearFilters = {},
                                )
                            }
                        } else {
                            LibraryScreen(
                                state = libraryState,
                                onQueryChange = {},
                                onToggleView = {},
                                onToggleOptions = { filterSheetOpen = !filterSheetOpen },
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

                    Screen.Notes -> {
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

                    Screen.Search -> {
                        SearchScreen(
                            state = searchState,
                            onQueryChange = {},
                            onSubmitSearch = {},
                            onRecordSearch = {},
                            onClearRecent = {},
                            onRetry = {},
                            onOpenBook = {},
                            onOpenNote = { _, _ -> },
                            onOpenTopic = {},
                        )
                    }
                }
            }
        }
        capture("home-320-200-light.png", Screen.Home)
        capture("library-320-200-light.png", Screen.Library)
        composeRule.runOnIdle {
            filterSheetOpen = true
            screen = Screen.Library
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("screenshots/library-sheet-320-200-light.png")
        composeRule.runOnIdle {
            filterSheetOpen = false
            screen = Screen.Book
        }
        composeRule.waitForIdle()
        capture("book-320-200-light.png", Screen.Book)
        capture("notes-320-200-light.png", Screen.Notes)
        capture("search-320-200-light.png", Screen.Search)
    }
}
