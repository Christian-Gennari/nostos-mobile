package page.nostos.app.ui.screens.library

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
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
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.shared.repository.LibraryCounts
import page.nostos.shared.repository.LibraryFilter
import page.nostos.shared.repository.LibrarySort
import page.nostos.shared.repository.LibraryWriteKind
import page.nostos.shared.repository.ReadingStatus

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class LibraryActionsUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Application = RuntimeEnvironment.getApplication()
    private val strings = context
    private val books = SampleData.summaries.filter { it.id != SampleData.MIDDLEMARCH_AUDIO_ID }
    private val counts =
        LibraryCounts(
            all = books.size,
            notStarted = 2,
            reading = 4,
            favourites = 3,
            finished = 3,
            unsorted = 4,
            audiobooks = 2,
            ebooks = 6,
            pdfs = 1,
            physical = 1,
            collections = mapOf(SampleData.COLLECTION_CLASSICS to 2, SampleData.COLLECTION_VICTORIAN to 1),
        )

    private fun libraryState(
        view: LibraryView = LibraryView.Grid,
        filter: LibraryFilter = LibraryFilter(),
    ): LibraryUiState =
        LibraryUiState(
            loaded = true,
            books = books,
            totalCount = books.size,
            collections = flattenCollections(SampleData.collections),
            view = view,
            sort = LibrarySort.Recent,
            filter = filter,
            counts = counts,
        )

    private fun buttonRole() = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)

    @Test
    fun longPressOverflowAndQuickActionsInvokeCallbacksAndCustomAction() {
        var state by mutableStateOf(libraryState())
        val quickActions = mutableListOf<String>()
        val opened = mutableListOf<String>()
        val status = mutableListOf<Pair<String, ReadingStatus>>()
        val favourite = mutableListOf<Pair<String, Boolean>>()
        val rating = mutableListOf<Pair<String, Int>>()
        val collections = mutableListOf<String>()
        val selected = mutableListOf<String>()
        val deleted = mutableListOf<String>()
        var dismissed = 0
        var dismissedCollections = 0
        val view =
            viewModelCallbacks(
                onOpenBook = { opened += it },
                onQuickActions = { quickActions += it },
                onDismissQuickActions = { dismissed += 1 },
                onOpenQuickActionsCollections = { collections += it },
                onStatusSelect = { id, value -> status += id to value },
                onFavouriteChange = { id, value -> favourite += id to value },
                onRatingChange = { id, value -> rating += id to value },
                onSelectBook = { selected += it },
                onDeleteBook = { deleted += it },
                onDismissBookCollections = { dismissedCollections += 1 },
            )
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                LibraryScreen(
                    state = state,
                    modifier = androidx.compose.ui.Modifier,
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
                    onOpenBook = view.onOpenBook,
                    onQuickActions = view.onQuickActions,
                    onDismissQuickActions = view.onDismissQuickActions,
                    onOpenQuickActionsCollections = view.onOpenQuickActionsCollections,
                    onStatusSelect = view.onStatusSelect,
                    onFavouriteChange = view.onFavouriteChange,
                    onRatingChange = view.onRatingChange,
                    onSelectBook = view.onSelectBook,
                    onDeleteBook = view.onDeleteBook,
                    onDismissBookCollections = view.onDismissBookCollections,
                )
            }
        }

        composeRule.onNode(hasText("Moby-Dick") and hasClickAction()).performTouchInput { longClick() }
        composeRule.waitForIdle()
        assertEquals(listOf(SampleData.MOBY_ID), quickActions)
        assertTrue(opened.isEmpty())

        val tile = composeRule.onNode(hasText("Middlemarch") and buttonRole()).fetchSemanticsNode()
        val customActions = tile.config[SemanticsActions.CustomActions]
        val action = customActions.first { it.label == strings.getString(R.string.library_book_actions, "Middlemarch") }
        composeRule.runOnIdle { action.action() }
        assertEquals(listOf(SampleData.MOBY_ID, SampleData.MIDDLEMARCH_ID), quickActions)

        composeRule.runOnIdle { state = libraryState(view = LibraryView.List) }
        composeRule.waitForIdle()
        composeRule.onNode(hasText("Middlemarch") and hasClickAction()).performTouchInput { longClick() }
        assertEquals(listOf(SampleData.MOBY_ID, SampleData.MIDDLEMARCH_ID, SampleData.MIDDLEMARCH_ID), quickActions)

        composeRule.runOnIdle {
            state =
                state.copy(
                    quickActions =
                        QuickActionsState(
                            book = books.first { it.id == SampleData.MOBY_ID },
                            collectionIds = setOf(SampleData.COLLECTION_CLASSICS),
                        ),
                )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("library-quick-actions").assertIsDisplayed()
        composeRule
            .onNode(
                hasText(strings.getString(R.string.library_status_finished)) and hasAnyAncestor(hasTestTag("quick-status")),
            ).performClick()
        composeRule.onNodeWithTag("quick-favourite").performClick()
        composeRule.onNodeWithContentDescription(strings.resources.getQuantityString(R.plurals.library_rate_stars, 4, 4)).performClick()
        composeRule.onNodeWithTag("quick-collections").performClick()
        composeRule.onNodeWithTag("quick-select").performClick()
        composeRule.onNodeWithTag("quick-delete").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(SampleData.MOBY_ID to ReadingStatus.Finished), status)
        assertEquals(listOf(SampleData.MOBY_ID to true), favourite)
        assertEquals(listOf(SampleData.MOBY_ID to 4), rating)
        assertEquals(listOf(SampleData.MOBY_ID), collections)
        assertEquals(listOf(SampleData.MOBY_ID), selected)
        assertEquals(listOf(SampleData.MOBY_ID), deleted)
        assertTrue(opened.isEmpty())
        assertEquals(0, dismissed)

        composeRule.runOnIdle {
            state =
                state.copy(
                    canEditBooks = false,
                    canDeleteBooks = false,
                    quickActions =
                        QuickActionsState(
                            book = books.first { it.id == SampleData.MOBY_ID },
                        ),
                )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("quick-favourite").assertDoesNotExist()
        composeRule.onNodeWithTag("quick-collections").assertDoesNotExist()
        composeRule.onNodeWithTag("quick-delete").assertDoesNotExist()
        composeRule.onNodeWithTag("quick-select").assertExists()
        composeRule.onNodeWithTag("quick-status").assertExists()
        assertEquals(0, dismissedCollections)
    }

    private data class ViewCallbacks(
        val onOpenBook: (String) -> Unit,
        val onQuickActions: (String) -> Unit,
        val onDismissQuickActions: () -> Unit,
        val onOpenQuickActionsCollections: (String) -> Unit,
        val onStatusSelect: (String, ReadingStatus) -> Unit,
        val onFavouriteChange: (String, Boolean) -> Unit,
        val onRatingChange: (String, Int) -> Unit,
        val onSelectBook: (String) -> Unit,
        val onDeleteBook: (String) -> Unit,
        val onDismissBookCollections: () -> Unit,
    )

    private fun viewModelCallbacks(
        onOpenBook: (String) -> Unit = {},
        onQuickActions: (String) -> Unit = {},
        onDismissQuickActions: () -> Unit = {},
        onOpenQuickActionsCollections: (String) -> Unit = {},
        onStatusSelect: (String, ReadingStatus) -> Unit = { _, _ -> },
        onFavouriteChange: (String, Boolean) -> Unit = { _, _ -> },
        onRatingChange: (String, Int) -> Unit = { _, _ -> },
        onSelectBook: (String) -> Unit = {},
        onDeleteBook: (String) -> Unit = {},
        onDismissBookCollections: () -> Unit = {},
    ): ViewCallbacks =
        ViewCallbacks(
            onOpenBook = onOpenBook,
            onQuickActions = onQuickActions,
            onDismissQuickActions = onDismissQuickActions,
            onOpenQuickActionsCollections = onOpenQuickActionsCollections,
            onStatusSelect = onStatusSelect,
            onFavouriteChange = onFavouriteChange,
            onRatingChange = onRatingChange,
            onSelectBook = onSelectBook,
            onDeleteBook = onDeleteBook,
            onDismissBookCollections = onDismissBookCollections,
        )

    @Test
    fun filterSheetShowsNewSortsCountsFiltersAndManageEntry() {
        var state by mutableStateOf(libraryState().copy(optionsOpen = true))
        val sorts = mutableListOf<LibrarySort>()
        val favourites = mutableListOf<Int>()
        val unsorted = mutableListOf<Int>()
        val formats = mutableListOf<String>()
        var managed = 0
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                LibraryScreen(
                    state = state,
                    onQueryChange = {},
                    onToggleView = {},
                    onToggleOptions = {},
                    onSortSelect = { sorts += it },
                    onTypeToggle = {},
                    onStatusToggle = {},
                    onDownloadedToggle = {},
                    onCollectionToggle = {},
                    onClearFilters = {},
                    onClearSearchAndFilters = {},
                    onSync = {},
                    onRetry = {},
                    onOpenBook = {},
                    onFavouritesToggle = { favourites += 1 },
                    onUnsortedToggle = { unsorted += 1 },
                    onFormatToggle = { formats += it },
                    onManageCollections = { managed += 1 },
                )
            }
        }
        composeRule.waitForIdle()
        val counted = { labelRes: Int, count: Int ->
            strings.getString(R.string.library_filter_counted, strings.getString(labelRes), count)
        }
        composeRule.onNodeWithTag("library-sort").performClick()
        composeRule.onNodeWithText(strings.getString(R.string.library_sort_author)).assertExists()
        composeRule.onNodeWithText(strings.getString(R.string.library_sort_recently_finished)).performClick()
        composeRule.onNodeWithTag("library-sort").performClick()
        composeRule.onNodeWithText(strings.getString(R.string.library_sort_highest_rated)).performClick()
        assertEquals(listOf(LibrarySort.RecentlyFinished, LibrarySort.HighestRated), sorts)

        composeRule
            .onNodeWithText(counted(R.string.library_filter_favourites, 3))
            .performClick()
        composeRule
            .onNodeWithText(counted(R.string.library_filter_unsorted, 4))
            .performClick()
        composeRule
            .onNodeWithText(counted(R.string.library_filter_pdfs, 1))
            .performClick()
        composeRule.waitForIdle()
        assertEquals(1, favourites.size)
        assertEquals(1, unsorted.size)
        assertEquals(listOf(LibraryFilter.FORMAT_PDF), formats)
        composeRule.onNodeWithTag("library-collections-manage").performClick()
        assertEquals(1, managed)

        // Active chips cover the new filters and clear them.
        composeRule.runOnIdle {
            state =
                libraryState(
                    filter =
                        LibraryFilter(
                            favourites = true,
                            unsorted = true,
                            format = LibraryFilter.FORMAT_PDF,
                        ),
                )
        }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText(strings.getString(R.string.library_filter_favourites)).assertCountEquals(1)
        composeRule.onNodeWithText(strings.getString(R.string.library_filter_unsorted)).performClick()
        composeRule.onNodeWithText(strings.getString(R.string.library_filter_pdfs)).performClick()
        composeRule.waitForIdle()
        assertEquals(2, unsorted.size)
        assertEquals(listOf(LibraryFilter.FORMAT_PDF, LibraryFilter.FORMAT_PDF), formats)
    }

    @Test
    fun selectionModeShowsTicksToggleableActionsDialogAndHidesRemoveWithoutCollection() {
        var state by mutableStateOf(
            libraryState(view = LibraryView.List).copy(selecting = true, selectedIds = setOf(SampleData.MIDDLEMARCH_ID)),
        )
        val toggled = mutableListOf<String>()
        val selectedAll = mutableListOf<Int>()
        val added = mutableListOf<String>()
        val removed = mutableListOf<Int>()
        val finished = mutableListOf<Int>()
        val deleted = mutableListOf<Int>()
        val left = mutableListOf<Int>()
        val confirmed = mutableListOf<Int>()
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
                    onToggleSelection = { toggled += it },
                    onLeaveSelection = { left += 1 },
                    onSelectAll = { selectedAll += 1 },
                    onAddSelectionToCollection = { added += it },
                    onRemoveSelectionFromCollection = { removed += 1 },
                    onMarkSelectionFinished = { finished += 1 },
                    onDeleteSelection = { deleted += 1 },
                    onConfirmDialog = { confirmed += 1 },
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("library-tick-${SampleData.MIDDLEMARCH_ID}", useUnmergedTree = true).assertExists()
        composeRule
            .onNodeWithTag("library-tick-${SampleData.MIDDLEMARCH_ID}", useUnmergedTree = true)
            .assertExists()
        composeRule
            .onNode(
                hasText("Middlemarch") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox),
            ).assert(SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, ToggleableState.On))
            .performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(SampleData.MIDDLEMARCH_ID), toggled)

        composeRule.onNodeWithTag("library-selection-bar").assertIsDisplayed()
        composeRule
            .onNodeWithText(
                strings.resources.getQuantityString(R.plurals.library_selection_count, 1, 1),
            ).assertExists()
        composeRule.onNodeWithTag("selection-remove-collection").assertDoesNotExist()
        composeRule.onNodeWithTag("selection-select-all").performClick()
        composeRule.onNodeWithTag("selection-add-collection").performClick()
        composeRule.onNodeWithTag("selection-collection-${SampleData.COLLECTION_CLASSICS}").performClick()
        composeRule.onNodeWithTag("selection-mark-finished").performClick()
        composeRule.onNodeWithTag("selection-delete").performClick()
        composeRule.onNodeWithTag("selection-close").performClick()
        composeRule.waitForIdle()
        assertEquals(1, selectedAll.size)
        assertEquals(listOf(SampleData.COLLECTION_CLASSICS), added)
        assertEquals(1, finished.size)
        assertEquals(1, deleted.size)
        assertEquals(1, left.size)

        composeRule.runOnIdle {
            state =
                libraryState(filter = LibraryFilter(collectionId = SampleData.COLLECTION_CLASSICS))
                    .copy(selecting = true, selectedIds = setOf(SampleData.MIDDLEMARCH_ID, SampleData.MOBY_ID))
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("selection-add-collection").performClick()
        composeRule.onNodeWithTag("selection-remove-collection").performClick()
        assertEquals(1, removed.size)

        composeRule.runOnIdle {
            state =
                state.copy(
                    dialog =
                        LibraryDialogState.DeleteSelection(
                            listOf(SampleData.MIDDLEMARCH_ID, SampleData.MOBY_ID),
                        ),
                )
        }
        composeRule.waitForIdle()
        composeRule
            .onNodeWithText(
                strings.resources.getQuantityString(R.plurals.library_delete_selection_title, 2, 2),
            ).assertIsDisplayed()
        composeRule.onNodeWithTag("library-delete-selection-dialog").assertExists()
        composeRule.onNodeWithText(strings.getString(R.string.library_delete_book_confirm)).performClick()
        composeRule.waitForIdle()
        assertEquals(1, confirmed.size)
    }

    @Test
    fun collectionsSheetEditorMoveDeleteAndErrorCallbacks() {
        var state by mutableStateOf(libraryState().copy(collectionsSheetOpen = true))
        val calls = mutableListOf<String>()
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
                    onCloseCollectionsSheet = { calls += "close" },
                    onNewCollection = { calls += "new" },
                    onAddCollectionInside = { calls += "inside:$it" },
                    onRenameCollection = { calls += "rename:$it" },
                    onMoveCollection = { calls += "move:$it" },
                    onDeleteCollection = { calls += "delete:$it" },
                    onCollectionEditorNameChange = { calls += "name:$it" },
                    onConfirmCollectionEditor = { calls += "confirmEditor" },
                    onDismissCollectionEditor = { calls += "dismissEditor" },
                    onDismissCollectionMove = { calls += "dismissMove" },
                    onSelectCollectionMove = { calls += "moveTo:$it" },
                    onDismissCollectionError = { calls += "dismissError" },
                    onConfirmDialog = { calls += "confirmDialog" },
                    onDismissDialog = { calls += "dismissDialog" },
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("library-collections-sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("collections-new-root").performClick()
        composeRule.onNodeWithTag("collections-done").performClick()
        composeRule.waitForIdle()
        assertTrue("new" in calls)
        assertTrue("close" in calls)

        composeRule.onNodeWithTag("collection-actions-${SampleData.COLLECTION_CLASSICS}").performClick()
        composeRule.onNodeWithTag("collection-add-inside-${SampleData.COLLECTION_CLASSICS}").performClick()
        composeRule.onNodeWithTag("collection-actions-${SampleData.COLLECTION_CLASSICS}").performClick()
        composeRule.onNodeWithTag("collection-rename-${SampleData.COLLECTION_CLASSICS}").performClick()
        composeRule.onNodeWithTag("collection-actions-${SampleData.COLLECTION_CLASSICS}").performClick()
        composeRule.onNodeWithTag("collection-move-${SampleData.COLLECTION_CLASSICS}").performClick()
        composeRule.onNodeWithTag("collection-actions-${SampleData.COLLECTION_CLASSICS}").performClick()
        composeRule.onNodeWithTag("collection-delete-${SampleData.COLLECTION_CLASSICS}").performClick()
        composeRule.waitForIdle()
        assertTrue("inside:${SampleData.COLLECTION_CLASSICS}" in calls)
        assertTrue("rename:${SampleData.COLLECTION_CLASSICS}" in calls)
        assertTrue("move:${SampleData.COLLECTION_CLASSICS}" in calls)
        assertTrue("delete:${SampleData.COLLECTION_CLASSICS}" in calls)

        composeRule.runOnIdle {
            state =
                state.copy(
                    collectionError = CollectionError.HasChildren,
                    collectionEditor =
                        CollectionEditorState(
                            mode = CollectionEditorMode.Create(parentId = null, parentName = null),
                            name = "",
                            error = CollectionFormError.NameRequired,
                        ),
                )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(strings.getString(R.string.library_collection_has_children)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.library_collection_required)).assertIsDisplayed()
        composeRule.onNodeWithTag("collection-name-field").assertExists()
        composeRule.onNodeWithText(strings.getString(R.string.library_collection_create)).performClick()
        composeRule.waitForIdle()
        assertTrue("confirmEditor" in calls)

        composeRule.runOnIdle {
            state =
                state.copy(
                    collectionEditor = null,
                    collectionError = null,
                    collectionMove =
                        CollectionMoveState(
                            collectionId = SampleData.COLLECTION_PHILOSOPHY,
                            name = "Philosophy",
                            currentParentId = null,
                            destinations =
                                listOf(
                                    CollectionMoveDestination(null, "", 0),
                                    CollectionMoveDestination(SampleData.COLLECTION_CLASSICS, "Classics", 0),
                                ),
                        ),
                    dialog =
                        LibraryDialogState.DeleteCollection(
                            collectionId = SampleData.COLLECTION_CLASSICS,
                            name = "Classics",
                            bookCount = 2,
                        ),
                )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("move-destination-root").performClick()
        composeRule.onNodeWithTag("collection-move-cancel").performClick()
        composeRule.onNodeWithText(strings.getString(R.string.library_collection_delete_title, "Classics")).assertIsDisplayed()
        composeRule.onNodeWithTag("library-delete-collection-dialog").assertExists()
        composeRule.onNodeWithText(strings.getString(R.string.library_collection_delete)).performClick()
        composeRule.waitForIdle()
        assertTrue("moveTo:null" in calls)
        assertTrue("dismissMove" in calls)
        assertTrue("confirmDialog" in calls)
    }

    @Test
    fun addMenuShowsThreeWaysToAddABookAndKeepsUploadTypes() {
        val state = libraryState()
        val calls = mutableListOf<String>()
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
                    onCreatePaperBook = { calls += "paper" },
                    onScanIsbn = { calls += "scan" },
                )
            }
        }
        composeRule.onNodeWithContentDescription(strings.getString(R.string.library_add_book)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(strings.getString(R.string.library_add_choose_file)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.library_add_paper_book)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(strings.getString(R.string.library_add_book)).performClick()
        composeRule.onNodeWithText(strings.getString(R.string.library_add_scan_isbn)).performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("paper", "scan"), calls)
        assertTrue("application/epub+zip" in LIBRARY_OPEN_DOCUMENT_TYPES)
        assertTrue("application/pdf" in LIBRARY_OPEN_DOCUMENT_TYPES)
        assertTrue("audio/mpeg" in LIBRARY_OPEN_DOCUMENT_TYPES)
        assertTrue("audio/mp4" in LIBRARY_OPEN_DOCUMENT_TYPES)
        assertTrue("audio/m4b" in LIBRARY_OPEN_DOCUMENT_TYPES)
    }

    @Test
    fun failureNoticeShowsMessageNameAndDismiss() {
        val dismissed = mutableListOf<LibraryFailureNotice>()
        val notice =
            LibraryFailureNotice(
                kind = LibraryWriteKind.BookEdit,
                entityId = SampleData.MIDDLEMARCH_ID,
                name = "Middlemarch",
                message = "Title cannot be blank.",
                failedAtMillis = 10L,
            )
        val collectionNotice =
            LibraryFailureNotice(
                kind = LibraryWriteKind.Collection,
                entityId = SampleData.COLLECTION_CLASSICS,
                name = "Classics",
                message = null,
                failedAtMillis = 20L,
            )
        val state = libraryState().copy(failures = listOf(notice, collectionNotice))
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
                    onDismissFailure = { dismissed += it },
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Title cannot be blank.", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.library_failure_book, "Middlemarch"), substring = true).assertIsDisplayed()
        composeRule.onAllNodesWithText(strings.getString(R.string.library_write_failed_title)).assertCountEquals(2)
        composeRule.onNodeWithText(strings.getString(R.string.library_failure_collection, "Classics")).assertIsDisplayed()
        composeRule.onAllNodesWithTag("library-failure-notice").assertCountEquals(2)
        composeRule.onAllNodesWithTag("library-failure-dismiss")[0].performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(notice), dismissed)
    }
}
