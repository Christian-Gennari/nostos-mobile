package page.nostos.app.screenshots

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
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
import page.nostos.app.ui.screens.library.LibraryDialogState
import page.nostos.app.ui.screens.library.LibraryFailureNotice
import page.nostos.app.ui.screens.library.LibraryFilterSheetContent
import page.nostos.app.ui.screens.library.LibraryScreen
import page.nostos.app.ui.screens.library.LibraryUiState
import page.nostos.app.ui.screens.library.QuickActionsState
import page.nostos.app.ui.screens.library.flattenCollections
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.shared.repository.LibraryCounts
import page.nostos.shared.repository.LibraryFilter
import page.nostos.shared.repository.LibrarySort
import page.nostos.shared.repository.LibraryWriteKind

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class LibraryActionsScreenshotsTest {
    @get:Rule
    val composeRule = createComposeRule()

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
            collections =
                mapOf(
                    SampleData.COLLECTION_CLASSICS to 2,
                    SampleData.COLLECTION_VICTORIAN to 1,
                    SampleData.COLLECTION_PHILOSOPHY to 2,
                    SampleData.COLLECTION_STOICISM to 1,
                ),
        )

    private var theme by mutableStateOf(ThemeMode.Light)
    private var fontScale by mutableFloatStateOf(1f)
    private var state by mutableStateOf(sampleState())

    private fun sampleState(): LibraryUiState =
        LibraryUiState(
            loaded = true,
            books = books,
            totalCount = books.size,
            collections = flattenCollections(SampleData.collections),
            view = LibraryView.Grid,
            sort = LibrarySort.Recent,
            filter = LibraryFilter(),
            counts = counts,
        )

    private fun setLibraryContent() {
        composeRule.setContent {
            TestScreenshotSurface(themeMode = theme, fontScale = fontScale) {
                val current = state
                LibraryScreen(
                    state = current,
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
    }

    private fun captureRoot(
        name: String,
        themeMode: ThemeMode,
        scale: Float = 1f,
    ) {
        composeRule.runOnIdle {
            theme = themeMode
            fontScale = scale
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("screenshots/$name.png")
    }

    private fun captureNode(
        tag: String,
        name: String,
        themeMode: ThemeMode,
        scale: Float = 1f,
    ) {
        composeRule.runOnIdle {
            theme = themeMode
            fontScale = scale
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(tag).captureRoboImage("screenshots/$name.png")
    }

    @Test
    @Config(sdk = [35], qualifiers = "w360dp-h1250dp-mdpi", application = Application::class)
    fun sortAndFilterSheetScreenshots() {
        val sortState = sampleState().copy(sort = LibrarySort.RecentlyFinished)
        val filterState =
            sampleState().copy(
                filter =
                    LibraryFilter(
                        favourites = true,
                        status = null,
                        collectionId = SampleData.COLLECTION_CLASSICS,
                    ),
            )
        var shown by mutableStateOf(sortState)
        composeRule.setContent {
            TestScreenshotSurface(themeMode = theme, fontScale = fontScale) {
                Box(modifier = Modifier.fillMaxSize().background(NostosTheme.colors.surface)) {
                    LibraryFilterSheetContent(
                        state = shown,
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
        composeRule.waitForIdle()
        captureRoot("library-actions-sort-light", ThemeMode.Light)
        captureRoot("library-actions-sort-dark", ThemeMode.Dark)
        composeRule.runOnIdle { shown = filterState }
        composeRule.waitForIdle()
        captureRoot("library-actions-filters-light", ThemeMode.Light)
        captureRoot("library-actions-filters-dark", ThemeMode.Dark)
    }

    @Test
    fun quickActionsScreenshots() {
        state =
            sampleState().copy(
                quickActions =
                    QuickActionsState(
                        book = books.first { it.id == SampleData.MOBY_ID },
                        collectionIds = setOf(SampleData.COLLECTION_CLASSICS),
                    ),
            )
        setLibraryContent()
        captureNode("library-quick-actions", "library-actions-quick-actions-light", ThemeMode.Light)
        captureNode("library-quick-actions", "library-actions-quick-actions-dark", ThemeMode.Dark)
    }

    @Test
    fun selectionPhoneLightDarkAndLargeTextScreenshots() {
        state =
            sampleState().copy(
                selecting = true,
                selectedIds = setOf(SampleData.MIDDLEMARCH_ID, SampleData.WALDEN_ID),
            )
        setLibraryContent()
        captureRoot("library-actions-selection-phone-light", ThemeMode.Light)
        captureRoot("library-actions-selection-phone-dark", ThemeMode.Dark)
        captureRoot("library-actions-selection-phone-200-light", ThemeMode.Light, scale = 2f)
        captureRoot("library-actions-selection-phone-200-dark", ThemeMode.Dark, scale = 2f)
    }

    @Test
    @Config(sdk = [35], qualifiers = "w900dp-h1200dp-mdpi", application = Application::class)
    fun selectionTabletScreenshots() {
        state =
            sampleState().copy(
                view = LibraryView.List,
                selecting = true,
                selectedIds = setOf(SampleData.MIDDLEMARCH_ID, SampleData.WALDEN_ID),
            )
        setLibraryContent()
        captureRoot("library-actions-selection-tablet-light", ThemeMode.Light)
        captureRoot("library-actions-selection-tablet-dark", ThemeMode.Dark)
    }

    @Test
    fun collectionManagementScreenshots() {
        state = sampleState().copy(collectionsSheetOpen = true)
        setLibraryContent()
        captureNode("library-collections-sheet", "library-actions-collections-light", ThemeMode.Light)
        captureNode("library-collections-sheet", "library-actions-collections-dark", ThemeMode.Dark)
    }

    @Test
    fun deleteSelectionDialogScreenshots() {
        state =
            sampleState().copy(
                selecting = true,
                selectedIds = setOf(SampleData.MIDDLEMARCH_ID, SampleData.WALDEN_ID),
                dialog =
                    LibraryDialogState.DeleteSelection(
                        listOf(SampleData.MIDDLEMARCH_ID, SampleData.WALDEN_ID),
                    ),
            )
        setLibraryContent()
        captureNode("library-delete-selection-dialog", "library-actions-delete-dialog-light", ThemeMode.Light)
        captureNode("library-delete-selection-dialog", "library-actions-delete-dialog-dark", ThemeMode.Dark)
    }

    @Test
    fun addBookMenuScreenshots() {
        state = sampleState()
        setLibraryContent()
        composeRule.onNodeWithTag("library-add-book").performClick()
        composeRule.waitForIdle()
        composeRule.runOnIdle { theme = ThemeMode.Light }
        composeRule.waitForIdle()
        composeRule.onNode(isPopup()).captureRoboImage("screenshots/library-actions-add-menu-light.png")
        composeRule.runOnIdle { theme = ThemeMode.Dark }
        composeRule.waitForIdle()
        composeRule.onNode(isPopup()).captureRoboImage("screenshots/library-actions-add-menu-dark.png")
    }

    @Test
    fun failureNoticeScreenshots() {
        state =
            sampleState().copy(
                failures =
                    listOf(
                        LibraryFailureNotice(
                            kind = LibraryWriteKind.BookEdit,
                            entityId = SampleData.MIDDLEMARCH_ID,
                            name = "Middlemarch",
                            message = "Title cannot be blank.",
                            failedAtMillis = 1L,
                        ),
                        LibraryFailureNotice(
                            kind = LibraryWriteKind.Collection,
                            entityId = SampleData.COLLECTION_CLASSICS,
                            name = "Classics",
                            message = "A sibling collection named “Favorites” already exists.",
                            failedAtMillis = 2L,
                        ),
                    ),
            )
        setLibraryContent()
        captureRoot("library-actions-failure-light", ThemeMode.Light)
        captureRoot("library-actions-failure-dark", ThemeMode.Dark)
    }

    @Test
    fun fileFailureNoticeScreenshots() {
        state = sampleState().copy(fileAddFailed = true)
        setLibraryContent()
        captureRoot("library-actions-file-failed-light", ThemeMode.Light)
        captureRoot("library-actions-file-failed-dark", ThemeMode.Dark)
    }
}
