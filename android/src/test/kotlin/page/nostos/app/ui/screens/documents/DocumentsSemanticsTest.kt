package page.nostos.app.ui.screens.documents

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import page.nostos.app.R
import page.nostos.app.testing.TestScreenshotSurface
import page.nostos.app.ui.screens.brain.BrainScreen
import page.nostos.app.ui.screens.notes.NotesUiState
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.shared.repository.LibraryWriteFailure
import page.nostos.shared.repository.LibraryWriteKind
import page.nostos.shared.repository.Writing
import page.nostos.shared.repository.WritingType

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class DocumentsSemanticsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val strings = RuntimeEnvironment.getApplication()

    private fun folder(
        id: String,
        name: String,
        parentId: String? = null,
    ) = Writing(
        id = id,
        name = name,
        type = WritingType.Folder,
        parentId = parentId,
        updatedAt = "2026-12-20T10:00:00Z",
        updatedAtMillis = 1_790_000_000_000L,
        content = null,
        contentUpdatedAt = null,
    )

    private fun document(
        id: String,
        name: String,
        parentId: String? = null,
        millis: Long = 1_790_000_000_000L,
    ) = Writing(
        id = id,
        name = name,
        type = WritingType.Document,
        parentId = parentId,
        updatedAt = "2026-12-20T10:00:00Z",
        updatedAtMillis = millis,
        content = null,
        contentUpdatedAt = null,
    )

    private fun listState(
        folders: List<Writing> = listOf(folder("folder-1", "Essays")),
        documents: List<Writing> = listOf(document("doc-1", "First Draft")),
        query: String = "",
        folderId: String? = null,
        folderName: String? = null,
        searching: Boolean = false,
        offline: Boolean = false,
        pendingCount: Int = 0,
        failures: List<LibraryWriteFailure> = emptyList(),
        hasAny: Boolean = true,
        loaded: Boolean = true,
    ) = DocumentsUiState(
        loaded = loaded,
        offline = offline,
        query = query,
        folderId = folderId,
        folderName = folderName,
        folders = folders,
        documents = documents,
        searching = searching,
        hasAny = hasAny,
        pendingCount = pendingCount,
        failures = failures,
    )

    @Test
    fun listShowsFoldersDocumentsAndHandlesClicks() {
        var back = 0
        var openedFolder: String? = null
        var openedDocument: String? = null
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                DocumentsScreen(
                    state = listState(),
                    onBack = { back += 1 },
                    onRetry = {},
                    onQueryChange = {},
                    onClearQuery = {},
                    onOpenFolder = { openedFolder = it },
                    onOpenDocument = { openedDocument = it },
                    onFolderUp = {},
                    onDismissFailure = {},
                )
            }
        }
        composeRule.onNodeWithText(strings.getString(R.string.documents_title)).assertIsDisplayed()
        composeRule.onNodeWithTag("documents-folder-folder-1").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("documents-document-doc-1").assertIsDisplayed().performClick()
        assertEquals("folder-1", openedFolder)
        assertEquals("doc-1", openedDocument)
        composeRule
            .onNodeWithText(strings.getString(R.string.documents_last_changed, ""), substring = true)
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(strings.getString(R.string.action_back)).performClick()
        assertEquals(1, back)
    }

    @Test
    fun folderViewBackMovesUpInsteadOfLeaving() {
        var back = 0
        var up = 0
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                DocumentsScreen(
                    state =
                        listState(
                            folders = emptyList(),
                            documents = listOf(document("doc-2", "Inside", parentId = "folder-1")),
                            folderId = "folder-1",
                            folderName = "Essays",
                        ),
                    onBack = { back += 1 },
                    onRetry = {},
                    onQueryChange = {},
                    onClearQuery = {},
                    onOpenFolder = {},
                    onOpenDocument = {},
                    onFolderUp = { up += 1 },
                    onDismissFailure = {},
                )
            }
        }
        composeRule.onNodeWithText("Essays").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(strings.getString(R.string.action_back)).performClick()
        composeRule.onNodeWithTag("documents-document-doc-2").assertIsDisplayed()
        assertEquals(1, up)
        assertEquals(0, back)
    }

    @Test
    fun searchChangesQueryClearAndNoMatchesStateWork() {
        var query by mutableStateOf("")
        var cleared = 0
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                DocumentsScreen(
                    state = listState(query = query, searching = query.isNotBlank(), folders = emptyList(), documents = emptyList()),
                    onBack = {},
                    onRetry = {},
                    onQueryChange = { query = it },
                    onClearQuery = { cleared += 1 },
                    onOpenFolder = {},
                    onOpenDocument = {},
                    onFolderUp = {},
                    onDismissFailure = {},
                )
            }
        }
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.documents_search_placeholder))
            .performTextInput("draft")
        composeRule.onNodeWithTag("documents-no-matches").assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.action_clear_search)).performClick()
        assertEquals(1, cleared)
    }

    @Test
    fun emptyOfflinePendingAndFailureStatesAreVisible() {
        var retried = 0
        var dismissed: LibraryWriteFailure? = null
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                DocumentsScreen(
                    state =
                        listState(
                            folders = emptyList(),
                            documents = emptyList(),
                            offline = true,
                            hasAny = false,
                            pendingCount = 1,
                            failures =
                                listOf(
                                    LibraryWriteFailure(
                                        kind = LibraryWriteKind.Writing,
                                        entityId = "w/note",
                                        status = 404,
                                        message = "writing not found",
                                        failedAtMillis = 10,
                                    ),
                                ),
                        ),
                    onBack = {},
                    onRetry = { retried += 1 },
                    onQueryChange = {},
                    onClearQuery = {},
                    onOpenFolder = {},
                    onOpenDocument = {},
                    onFolderUp = {},
                    onDismissFailure = { dismissed = it },
                )
            }
        }
        composeRule.onNodeWithTag("documents-offline-empty").assertIsDisplayed()
        composeRule.onNodeWithText("writing not found").assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.action_dismiss)).performClick()
        composeRule.onNodeWithTag("documents-retry").performClick()
        assertEquals("w/note", dismissed?.entityId)
        assertEquals(1, retried)
    }

    @Test
    fun offlineWithCachedDocumentsShowsQuietNoticeAndNoConnectionWhenEmpty() {
        var state by mutableStateOf(listState(offline = true))
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                DocumentsScreen(
                    state = state,
                    onBack = {},
                    onRetry = {},
                    onQueryChange = {},
                    onClearQuery = {},
                    onOpenFolder = {},
                    onOpenDocument = {},
                    onFolderUp = {},
                    onDismissFailure = {},
                )
            }
        }
        composeRule.onNodeWithTag("documents-offline").assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.documents_offline_notice)).assertIsDisplayed()
        state = listState(folders = emptyList(), documents = emptyList(), offline = true, hasAny = false)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("documents-offline-empty").assertIsDisplayed()
    }

    @Test
    fun emptyFolderNoticeIsShown() {
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                DocumentsScreen(
                    state = listState(folders = emptyList(), documents = emptyList(), folderId = "f", folderName = "Empty"),
                    onBack = {},
                    onRetry = {},
                    onQueryChange = {},
                    onClearQuery = {},
                    onOpenFolder = {},
                    onOpenDocument = {},
                    onFolderUp = {},
                    onDismissFailure = {},
                )
            }
        }
        composeRule.onNodeWithTag("documents-folder-empty").assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.documents_folder_empty_title)).assertIsDisplayed()
    }

    private fun brain(local: DocumentActions) {
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                CompositionLocalProvider(LocalDocumentActions provides local) {
                    BrainScreen(
                        state = NotesUiState(loaded = true),
                        onPlaceSelect = {},
                        onOrderSelect = {},
                        onGroupingSelect = {},
                        onBookFilterSelect = {},
                        onClearListFilters = {},
                        onQueryChange = {},
                        onOpenNote = { _, _ -> },
                        onEditNote = {},
                        onDeleteNote = {},
                        onUndoDelete = {},
                        onEditTextChange = {},
                        onUpdateEditColour = {},
                        onApplyEditTopicSuggestion = {},
                        onAddEditTopic = {},
                        onRemoveEditTopic = {},
                        onSaveEdit = {},
                        onCancelEdit = {},
                        onOpenTopic = {},
                        onCloseTopic = {},
                        onPlayClip = {},
                        onOpenCapture = {},
                        onOpenLibrary = {},
                        onRetry = {},
                        onTopicQueryChange = {},
                        onTopicSortSelect = {},
                        onTopicKindFilterSelect = {},
                        onClearTopicFilters = {},
                        onSaveTopicDescription = { _, _ -> },
                        onSetTopicKind = { _, _ -> },
                        onSelectTopicWith = {},
                        onStartTriage = {},
                        onTriageToggleTopic = {},
                        onTriageAddTopic = {},
                        onTriageSaveAndNext = {},
                        onTriageSkip = {},
                        onTriagePrevious = {},
                        onTriageExit = {},
                    )
                }
            }
        }
    }

    @Test
    fun brainHeaderHidesDocumentsWithoutTheFeature() {
        var opened = 0
        brain(DocumentActions(showDocuments = false, onOpenDocuments = { opened += 1 }))
        composeRule.onNodeWithTag("brain-menu").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("brain-documents").assertDoesNotExist()
        assertEquals(0, opened)
    }

    @Test
    fun brainHeaderShowsDocumentsEntryWhenTheFeatureIsOn() {
        var opened = 0
        brain(
            DocumentActions(
                showDocuments = true,
                onOpenDocuments = { opened += 1 },
            ),
        )
        composeRule.onNodeWithTag("brain-menu").performClick()
        composeRule.waitForIdle()
        composeRule
            .onNodeWithTag("brain-documents")
            .assertIsDisplayed()
            .assert(hasClickAction())
            .performClick()
        assertEquals(1, opened)
    }
}
