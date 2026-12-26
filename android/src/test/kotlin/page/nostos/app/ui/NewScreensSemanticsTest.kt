package page.nostos.app.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import page.nostos.app.R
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
import page.nostos.app.ui.screens.notes.NoteEditState
import page.nostos.app.ui.screens.notes.NoteEntry
import page.nostos.app.ui.screens.notes.NoteGroup
import page.nostos.app.ui.screens.notes.NoteTopic
import page.nostos.app.ui.screens.notes.NotesGrouping
import page.nostos.app.ui.screens.notes.NotesScreen
import page.nostos.app.ui.screens.notes.NotesUiState
import page.nostos.app.ui.screens.search.SearchNoteResult
import page.nostos.app.ui.screens.search.SearchScreen
import page.nostos.app.ui.screens.search.SearchUiState
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.app.ui.util.DayPart
import page.nostos.app.ui.util.simpleHtmlToText
import page.nostos.shared.repository.AnnotationKind
import page.nostos.shared.repository.AnnotationSearchHit
import page.nostos.shared.repository.BookType
import page.nostos.shared.repository.LibraryFilter
import page.nostos.shared.repository.LibrarySort
import page.nostos.shared.repository.ReadingStatus
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class NewScreensSemanticsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val strings = RuntimeEnvironment.getApplication()

    private fun headingMatcher() = SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)

    private fun buttonMatcher() = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)

    private fun assertOneHeading() {
        assertTrue(
            "expected at least one heading",
            composeRule.onAllNodes(headingMatcher()).fetchSemanticsNodes().isNotEmpty(),
        )
    }

    private fun assertClickablesHaveRole() {
        composeRule
            .onAllNodes(
                hasClickAction() and
                    SemanticsMatcher.keyNotDefined(SemanticsProperties.Role) and
                    SemanticsMatcher.keyNotDefined(SemanticsProperties.EditableText),
            ).assertCountEquals(0)
    }

    private fun scrollToTop() {
        composeRule
            .onAllNodes(hasScrollAction())
            .onFirst()
            .performSemanticsAction(SemanticsActions.ScrollBy) { action -> action(0f, -10_000f) }
        composeRule.waitForIdle()
    }

    private fun homeState(): HomeUiState {
        val silence = SampleData.annotations.first { it.id == SampleData.ANNOTATION_SILENCE }
        return HomeUiState(
            loaded = true,
            greetingDay = "Tuesday",
            greetingPart = DayPart.Evening,
            current = SampleData.summaries.first { it.id == SampleData.MOBY_ID },
            openBooks = listOf(SampleData.summaries.first { it.id == SampleData.MIDDLEMARCH_ID }),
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

    private fun libraryState(): LibraryUiState {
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

    private fun bookState(): BookUiState =
        BookUiState(
            loaded = true,
            detail = SampleData.middlemarchDetail,
            annotations = SampleData.annotations.filter { it.bookId == SampleData.MIDDLEMARCH_ID },
            topicNames = SampleData.topics.associate { it.id to it.name },
            description = simpleHtmlToText(SampleData.middlemarchDetail.book.description),
            primaryAction = BookPrimaryAction.Download,
        )

    private fun notesState(): NotesUiState {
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
                ),
            totalNotes = entries.size,
        )
    }

    private fun searchState(): SearchUiState {
        val hit =
            AnnotationSearchHit(
                id = SampleData.ANNOTATION_SILENCE,
                bookId = SampleData.MIDDLEMARCH_ID,
                kind = AnnotationKind.Note,
                selectedText = "…we should die of that roar which lies on the other side of silence.",
                content = "The whole book in one sentence.",
                passageTitle = "Chapter 20",
                updatedAtMillis = SampleData.DECEMBER_10,
            )
        return SearchUiState(
            query = "m",
            searched = true,
            books = listOf(SampleData.summaries.first { it.id == SampleData.MOBY_ID }),
            notes = listOf(SearchNoteResult(hit, "Middlemarch")),
            topics = listOf(SampleData.topics.first { it.name == "Memory" }),
        )
    }

    @Test
    fun homeDeskHasOneHeadingButtonRolesAndOpenActions() {
        var openedBook: String? = null
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                HomeScreen(
                    state = homeState(),
                    onOpenSettings = {},
                    onConnectAgain = {},
                    onRefresh = {},
                    onOpenLibrary = {},
                    onOpenBook = { id, _ -> openedBook = id },
                )
            }
        }
        assertOneHeading()
        composeRule.onNodeWithText("Tuesday evening").assert(headingMatcher())
        composeRule.onNodeWithText(strings.getString(R.string.home_continue)).assert(buttonMatcher())
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.home_to_read))
            .assert(buttonMatcher())
        composeRule
            .onNode(hasText("Middlemarch") and hasClickAction())
            .assert(buttonMatcher())
            .performClick()
        assertEquals(SampleData.MIDDLEMARCH_ID, openedBook)
        composeRule
            .onNodeWithText("we should die of that roar", substring = true)
            .assertExists()
        assertClickablesHaveRole()
    }

    @Test
    fun homeFirstRunAndNothingOpenOfferOpenLibrary() {
        var openedLibrary = 0
        var state by
            mutableStateOf(
                HomeUiState(
                    loaded = true,
                    greetingDay = "Tuesday",
                    greetingPart = DayPart.Evening,
                    hasAnyBooks = false,
                ),
            )
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                HomeScreen(
                    state = state,
                    onOpenSettings = {},
                    onConnectAgain = {},
                    onRefresh = {},
                    onOpenLibrary = { openedLibrary += 1 },
                    onOpenBook = { _, _ -> },
                )
            }
        }
        assertOneHeading()
        composeRule.onNodeWithText(strings.getString(R.string.home_first_run_title)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.action_open_library)).performClick()
        assertEquals(1, openedLibrary)

        composeRule.runOnIdle { state = state.copy(hasAnyBooks = true) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(strings.getString(R.string.home_nothing_open_title)).assertIsDisplayed()
        assertClickablesHaveRole()
    }

    @Test
    fun libraryAnnouncesOneHeadingRolesChipsOptionsAndNestedCollections() {
        var state by mutableStateOf(libraryState())
        var opened: String? = null
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                LibraryScreen(
                    state = state,
                    onQueryChange = {},
                    onToggleView = { state = state.copy(view = LibraryView.List) },
                    onToggleOptions = { state = state.copy(optionsOpen = !state.optionsOpen) },
                    onSortSelect = {},
                    onTypeToggle = {},
                    onStatusToggle = {},
                    onDownloadedToggle = {},
                    onCollectionToggle = {},
                    onClearFilters = {},
                    onClearSearchAndFilters = {},
                    onSync = {},
                    onRetry = {},
                    onOpenBook = { opened = it },
                )
            }
        }
        assertOneHeading()
        composeRule.onNodeWithContentDescription(strings.getString(R.string.nav_library)).assert(headingMatcher())
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.library_show_list))
            .assert(buttonMatcher())
            .performClick()
        composeRule.runOnIdle { state = state.copy(view = LibraryView.Grid) }
        composeRule.waitForIdle()
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.library_filters_and_sort))
            .assert(buttonMatcher())
            .performClick()
        composeRule.waitForIdle()
        composeRule
            .onNodeWithText(strings.getString(R.string.library_filters_title))
            .assertIsDisplayed()
        composeRule
            .onNodeWithText("Stoicism")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
        composeRule
            .onNodeWithText(strings.resources.getQuantityString(R.plurals.library_show_books, 9, 9))
            .assert(buttonMatcher())
            .performClick()
        composeRule.waitForIdle()
        composeRule
            .onNode(hasText("Moby-Dick") and hasClickAction())
            .assert(buttonMatcher())
            .performClick()
        assertEquals(SampleData.MOBY_ID, opened)
        composeRule
            .onAllNodesWithText(strings.getString(R.string.library_filter_all))
            .onFirst()
            .assert(buttonMatcher())
        composeRule
            .onAllNodesWithText(strings.getString(R.string.library_filter_on_phone))
            .onFirst()
            .assert(buttonMatcher())
        assertClickablesHaveRole()
    }

    @Test
    fun bookPageHasOneHeadingReadOnlyRatingFavouriteAndRoleButtons() {
        var state by mutableStateOf(bookState())
        var downloads = 0
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                BookScreen(
                    state = state,
                    onBack = {},
                    onRetry = {},
                    onDownload = { downloads += 1 },
                    onRead = {},
                    onOpenBook = {},
                )
            }
        }
        assertOneHeading()
        composeRule.onNode(hasText("Middlemarch") and headingMatcher()).assertIsDisplayed()
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.action_back))
            .assert(buttonMatcher())
        composeRule
            .onNodeWithText(strings.getString(R.string.book_action_download))
            .assert(buttonMatcher())
            .performClick()
        assertEquals(1, downloads)
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.book_detail_rating))
            .performScrollTo()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, strings.getString(R.string.book_rating_value, 4)))
        composeRule.onNodeWithText(strings.getString(R.string.book_detail_language)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("English").assertExists()
        composeRule.onNodeWithText("EPUB").assertExists()
        composeRule.onNodeWithText("Favourite").assertDoesNotExist()
        composeRule.onNodeWithText("On this phone").assertDoesNotExist()
        composeRule.onNodeWithText("Published").assertDoesNotExist()
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.book_favourite_yes))
            .assertExists()
        composeRule.onNodeWithText("Other editions").performScrollTo().assertExists()
        composeRule.onNode(hasText("Audiobook") and hasClickAction()).performScrollTo().assert(buttonMatcher())
        assertClickablesHaveRole()

        composeRule.runOnIdle {
            state =
                state.copy(
                    primaryAction = BookPrimaryAction.Read,
                    detail = state.detail?.copy(book = state.detail!!.book.copy(rating = 0, favourite = false)),
                )
        }
        composeRule.waitForIdle()
        scrollToTop()
        composeRule.onNodeWithText(strings.getString(R.string.book_action_read)).assert(buttonMatcher())
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.book_detail_rating))
            .performScrollTo()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, strings.getString(R.string.book_rating_none)))
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.book_favourite_yes))
            .assertDoesNotExist()
        assertOneHeading()
    }

    @Test
    fun libraryShowsQuietEditionIndicatorOnGridAndListForMultiEditionWorks() {
        val base = libraryState()
        val grouped =
            base.books.map { book ->
                if (book.id == SampleData.MIDDLEMARCH_ID) {
                    book.copy(
                        editionCount = 2,
                        editionTypes = listOf(BookType.Ebook, BookType.Audiobook),
                    )
                } else {
                    book
                }
            }
        var state by mutableStateOf(base.copy(books = grouped))
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                LibraryScreen(
                    state = state,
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
        }
        val editionsLabel = strings.resources.getQuantityString(R.plurals.book_editions_count, 2, 2)
        composeRule
            .onAllNodesWithText(editionsLabel, useUnmergedTree = true)
            .assertCountEquals(1)
        composeRule
            .onAllNodesWithContentDescription(strings.getString(R.string.book_type_audiobook), useUnmergedTree = true)
            .assertCountEquals(1)

        composeRule.runOnIdle { state = state.copy(view = LibraryView.List) }
        composeRule.waitForIdle()
        composeRule
            .onAllNodesWithText(editionsLabel, useUnmergedTree = true)
            .assertCountEquals(1)
        composeRule
            .onAllNodesWithContentDescription(strings.getString(R.string.book_type_audiobook), useUnmergedTree = true)
            .assertCountEquals(1)
    }

    @Test
    fun bookPageOpensAtTheHighlightItWasOpenedFrom() {
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                BookScreen(
                    state = bookState().copy(highlightId = SampleData.ANNOTATION_SILENCE),
                    onBack = {},
                    onRetry = {},
                    onDownload = {},
                    onRead = {},
                    onOpenBook = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule
            .onNodeWithText("we should die of that roar", substring = true)
            .assertIsDisplayed()
        assertOneHeading()
    }

    @Test
    fun notesHasOneHeadingRolesEditDialogAndUndoBar() {
        var state by
            mutableStateOf(
                notesState().copy(
                    undo =
                        page.nostos.app.ui.screens.notes
                            .DeletedNote(SampleData.ANNOTATION_ISHMAEL),
                ),
            )
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                NotesScreen(
                    state = state,
                    onQueryChange = {},
                    onGroupingSelect = {},
                    onClearTopicFocus = {},
                    onOpenNote = { _, _ -> },
                    onEditNote = { id ->
                        state = state.copy(editing = NoteEditState(id, "Quote", "Draft text", "Middlemarch"))
                    },
                    onDeleteNote = {},
                    onUndoDelete = { state = state.copy(undo = null) },
                    onEditTextChange = {},
                    onSaveEdit = {},
                    onCancelEdit = { state = state.copy(editing = null) },
                    onClearSearchAndTopic = {},
                    onOpenLibrary = {},
                    onRetry = {},
                )
            }
        }
        assertOneHeading()
        composeRule.onNodeWithText(strings.getString(R.string.nav_notes)).assert(headingMatcher())
        composeRule.onNodeWithText(strings.getString(R.string.notes_group_by_book)).assert(buttonMatcher())
        composeRule
            .onAllNodesWithContentDescription(strings.getString(R.string.notes_more_actions))
            .onFirst()
            .assert(buttonMatcher())
        composeRule.onNodeWithText(strings.getString(R.string.notes_undo)).assert(buttonMatcher())
        assertClickablesHaveRole()

        composeRule
            .onAllNodesWithContentDescription(strings.getString(R.string.notes_more_actions))
            .onFirst()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(strings.getString(R.string.notes_copy)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.notes_share)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.notes_delete_action)).assertIsDisplayed()
        composeRule
            .onNodeWithText(strings.getString(R.string.notes_edit_action))
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()
        assertOneHeading()
        composeRule.onNodeWithText(strings.getString(R.string.notes_edit_title)).assert(headingMatcher())
        composeRule.onNodeWithText(strings.getString(R.string.action_save)).assert(buttonMatcher())
        composeRule.onNodeWithText(strings.getString(R.string.action_cancel)).assert(buttonMatcher())
        composeRule.onNodeWithText(strings.getString(R.string.notes_edit_label)).assertIsDisplayed()
        assertClickablesHaveRole()
    }

    @Test
    fun notesOverflowMenuOpensFromTheRowAction() {
        var deleted: String? = null
        var edited: String? = null
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                NotesScreen(
                    state = notesState(),
                    onQueryChange = {},
                    onGroupingSelect = {},
                    onClearTopicFocus = {},
                    onOpenNote = { _, _ -> },
                    onEditNote = { edited = it },
                    onDeleteNote = { deleted = it },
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
        composeRule
            .onAllNodesWithContentDescription(strings.getString(R.string.notes_more_actions))
            .onFirst()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(strings.getString(R.string.notes_edit_action)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.notes_copy)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.notes_share)).assertIsDisplayed()
        composeRule.onAllNodesWithText(strings.getString(R.string.notes_select_action)).onLast().assertIsDisplayed()
        composeRule
            .onNodeWithText(strings.getString(R.string.notes_delete_action))
            .performClick()
        assertEquals(SampleData.ANNOTATION_UNHISTORIC, deleted)
        assertEquals(null, edited)
        assertClickablesHaveRole()
    }

    @Test
    fun searchHasOneHeadingRolesGroupsAndRecentSearches() {
        var state by mutableStateOf(searchState())
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                SearchScreen(
                    state = state,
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
        assertOneHeading()
        composeRule.onNodeWithText(strings.getString(R.string.nav_search)).assert(headingMatcher())
        composeRule.onNodeWithText(strings.getString(R.string.search_group_books)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.search_group_notes)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.search_group_topics)).assertIsDisplayed()
        composeRule.onNode(hasText("Moby-Dick") and hasClickAction()).assert(buttonMatcher())
        composeRule.onNode(hasText("Memory") and hasClickAction()).assert(buttonMatcher())
        assertClickablesHaveRole()

        composeRule.runOnIdle {
            state = SearchUiState(query = "", recentSearches = listOf("Middlemarch", "Meditations"))
        }
        composeRule.waitForIdle()
        assertOneHeading()
        composeRule.onNodeWithText("Middlemarch").assert(buttonMatcher())
        composeRule.onNodeWithText(strings.getString(R.string.search_recent_clear)).assert(buttonMatcher())
        assertClickablesHaveRole()

        composeRule.runOnIdle {
            state = SearchUiState(query = "zzzz", searched = true)
        }
        composeRule.waitForIdle()
        assertOneHeading()
        composeRule.onNodeWithText(strings.getString(R.string.search_no_matches_title)).assertIsDisplayed()
        assertClickablesHaveRole()
    }
}
