package page.nostos.app.ui.capture

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import page.nostos.app.testing.SampleData
import page.nostos.app.testing.TestScreenshotSurface
import page.nostos.app.ui.screens.toread.ToReadEditState
import page.nostos.app.ui.screens.toread.ToReadEntry
import page.nostos.app.ui.screens.toread.ToReadScreen
import page.nostos.app.ui.screens.toread.ToReadUiState
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.shared.repository.PendingBook
import page.nostos.shared.repository.PendingBookState
import page.nostos.shared.repository.ReadingListEntry

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class CaptureAndToReadScreensTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun toReadScreenShowsSectionsAndEditForm() {
        var addClicks = 0
        val state =
            ToReadUiState(
                loaded = true,
                nextUp =
                    listOf(
                        ToReadEntry(
                            entry =
                                ReadingListEntry(
                                    id = "1",
                                    title = "Next Book",
                                    author = "Writer",
                                    notes = "Why not",
                                    isNextUp = true,
                                    nextPosition = 0,
                                ),
                            book = null,
                        ),
                    ),
                someday =
                    listOf(
                        ToReadEntry(
                            entry = ReadingListEntry(id = "2", title = "Later Book"),
                            book = null,
                        ),
                    ),
                books = SampleData.summaries,
            )
        composeRule.setContent {
            TestScreenshotSurface(themeMode = ThemeMode.Light) {
                ToReadScreen(
                    state = state,
                    onBack = {},
                    onRetry = {},
                    onAdd = { addClicks += 1 },
                    onEdit = {},
                    onSaveEdit = {},
                    onCancelEdit = {},
                    onTitleChange = {},
                    onAuthorChange = {},
                    onNotesChange = {},
                    onRecommendedByChange = {},
                    onIsbnChange = {},
                    onNextUpChange = {},
                    onSelectBook = {},
                    onToggleNextUp = { _, _ -> },
                    onMoveUp = {},
                    onMoveDown = {},
                    onOpenEntry = {},
                    onDelete = {},
                    onUndoDelete = {},
                )
            }
        }
        assertTrue(
            composeRule.onAllNodesWithText("To read").fetchSemanticsNodes().isNotEmpty(),
        )
        assertTrue(
            composeRule.onAllNodesWithText("Next up").fetchSemanticsNodes().isNotEmpty(),
        )
        composeRule.onNodeWithText("Next Book").assertIsDisplayed()
        composeRule.onNodeWithText("Later Book").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Add book").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Add to To read").assertIsDisplayed()
        composeRule.onNodeWithText("Add manually").assertIsDisplayed()
        composeRule.onNodeWithText("Enter a title, author, or scan an ISBN").assertIsDisplayed()
        composeRule.onNodeWithText("From your library").assertIsDisplayed()
        composeRule.onNodeWithText("Pick a book you already have").assertIsDisplayed()
        composeRule.onNodeWithText("Add manually").performClick()
        composeRule.waitForIdle()
        assertEquals(1, addClicks)
        composeRule
            .onNodeWithContentDescription("Actions for Next Book")
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Edit").assertIsDisplayed()
        composeRule.onNodeWithText("Delete").assertIsDisplayed()
        composeRule.onNodeWithText("Edit").performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun toReadEditSheetShowsFieldsAndSave() {
        var state by mutableStateOf(
            ToReadUiState(
                loaded = true,
                editing = ToReadEditState(title = "Draft Title", author = "Draft Author", nextUp = true),
            ),
        )
        composeRule.setContent {
            TestScreenshotSurface(themeMode = ThemeMode.Dark) {
                ToReadScreen(
                    state = state,
                    onBack = {},
                    onRetry = {},
                    onAdd = {},
                    onEdit = {},
                    onSaveEdit = { state = state.copy(editing = null) },
                    onCancelEdit = {},
                    onTitleChange = {},
                    onAuthorChange = {},
                    onNotesChange = {},
                    onRecommendedByChange = {},
                    onIsbnChange = {},
                    onNextUpChange = {},
                    onSelectBook = {},
                    onToggleNextUp = { _, _ -> },
                    onMoveUp = {},
                    onMoveDown = {},
                    onOpenEntry = {},
                    onDelete = {},
                    onUndoDelete = {},
                )
            }
        }
        composeRule.onNodeWithText("Add to To read").assertIsDisplayed()
        composeRule.onNodeWithText("Why I want to read it").assertIsDisplayed()
    }

    @Test
    fun captureScreenSwitchesModesAndShowsPendingStatus() {
        var mode by mutableStateOf(CaptureMode.Note)
        val state =
            CaptureUiState(
                mode = mode,
                books = SampleData.summaries,
                topics = SampleData.topics,
                noteText = "A note",
                pendingBooks =
                    listOf(
                        PendingBook(
                            localId = "p1",
                            title = "Waiting Book",
                            state = PendingBookState.Uploading,
                            totalBytes = 100,
                            bytesSent = 50,
                        ),
                    ),
            )
        composeRule.setContent {
            TestScreenshotSurface(themeMode = ThemeMode.Light) {
                CaptureScreen(
                    state = state.copy(mode = mode),
                    onBack = {},
                    onModeSelect = { mode = it },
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
            }
        }
        composeRule.onNodeWithText("Note or quote").assertIsDisplayed()
        composeRule.onNodeWithText("Save note").assertIsDisplayed()
        composeRule.onNodeWithText("Add book").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Choose an EPUB or PDF file").assertIsDisplayed()
        // The page takes the whole screen, and closing it goes back to the other tools.
        composeRule.onNodeWithText("Photo quote").performClick()
        composeRule.onNodeWithText("Photograph the page").assertIsDisplayed()
        composeRule.onNodeWithText("Add book").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Close").performClick()
        composeRule.onNodeWithText("Save note").assertIsDisplayed()
        composeRule.onNodeWithText("Add book").performClick()
        composeRule.onNodeWithText("Waiting Book").assertIsDisplayed()
    }
}
