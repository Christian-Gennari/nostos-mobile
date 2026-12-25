package page.nostos.app.ui.screens.documents

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
import page.nostos.app.testing.SampleData
import page.nostos.app.testing.TestScreenshotSurface
import page.nostos.app.ui.screens.notes.NoteDetailPane
import page.nostos.app.ui.screens.notes.NoteEntry
import page.nostos.app.ui.screens.notes.NoteRow
import page.nostos.app.ui.screens.notes.NoteSelectionActions
import page.nostos.app.ui.screens.notes.NoteSelectionBar
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.app.ui.util.topicIdsByName
import page.nostos.shared.repository.Writing
import page.nostos.shared.repository.WritingType

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class DocumentPickerSemanticsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val strings = RuntimeEnvironment.getApplication()

    private fun doc(
        id: String,
        name: String,
    ) = Writing(
        id = id,
        name = name,
        type = WritingType.Document,
        parentId = null,
        updatedAt = "2026-12-25T10:00:00Z",
        updatedAtMillis = 1_790_000_000_000L,
        content = null,
        contentUpdatedAt = null,
    )

    private fun state(
        documents: List<Writing> = listOf(doc("doc-alpha", "Alpha draft"), doc("doc-beta", "Beta notes")),
        filtered: List<Writing> = documents,
        noteCount: Int = 2,
        selectedId: String? = null,
        newDocument: Boolean = false,
        newTitle: String = "",
        missingTitle: Boolean = false,
        query: String = "",
        openAfter: Boolean = false,
        busy: Boolean = false,
        loading: Boolean = false,
        loadError: Boolean = false,
        supported: Boolean = true,
        error: DocumentPickerError? = null,
        done: DocumentPickerDone? = null,
    ) = DocumentPickerUiState(
        supported = supported,
        loading = loading,
        loadError = loadError,
        noteCount = noteCount,
        documents = documents,
        query = query,
        filtered = filtered,
        selectedId = selectedId,
        newDocument = newDocument,
        newTitle = newTitle,
        missingTitle = missingTitle,
        openAfter = openAfter,
        busy = busy,
        error = error,
        done = done,
    )

    private fun renderPicker(
        initial: DocumentPickerUiState,
        onQueryChange: (String) -> Unit = {},
        onChooseNew: () -> Unit = {},
        onChooseExisting: (String) -> Unit = {},
        onNewTitleChange: (String) -> Unit = {},
        onOpenAfterChange: (Boolean) -> Unit = {},
        onConfirm: () -> Unit = {},
        onCancel: () -> Unit = {},
        onRetryLoad: () -> Unit = {},
        onDone: () -> Unit = {},
    ) {
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                Box(modifier = Modifier.fillMaxSize().background(NostosTheme.colors.surface)) {
                    DocumentPickerSheetContent(
                        state = initial,
                        onQueryChange = onQueryChange,
                        onChooseNew = onChooseNew,
                        onChooseExisting = onChooseExisting,
                        onNewTitleChange = onNewTitleChange,
                        onOpenAfterChange = onOpenAfterChange,
                        onConfirm = onConfirm,
                        onCancel = onCancel,
                        onRetryLoad = onRetryLoad,
                        onDone = onDone,
                    )
                }
            }
        }
    }

    @Test
    fun pickerShowsWebWordingAndCallsActions() {
        val selected = mutableListOf<String>()
        var newClicks = 0
        var cancelled = 0
        var confirmed = 0
        var openAfterChanges = mutableListOf<Boolean>()
        renderPicker(
            initial = state(selectedId = "doc-alpha"),
            onChooseExisting = { selected += it },
            onChooseNew = { newClicks += 1 },
            onCancel = { cancelled += 1 },
            onConfirm = { confirmed += 1 },
            onOpenAfterChange = { openAfterChanges += it },
        )
        composeRule.onNodeWithTag("document-picker-heading").assertIsDisplayed()
        composeRule
            .onNodeWithText(
                strings.resources.getQuantityString(R.plurals.documents_picker_description, 2, 2),
            ).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.documents_picker_new)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.documents_picker_new_subtitle)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.documents_picker_existing_heading)).assertIsDisplayed()
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.documents_picker_filter_placeholder))
            .assertIsDisplayed()
        composeRule.onNodeWithTag("document-picker-option-doc-alpha").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("document-picker-option-doc-beta").performClick()
        composeRule.onNodeWithTag("document-picker-new").performClick()
        composeRule.onNodeWithTag("document-picker-open-after").performClick()
        composeRule.onNodeWithTag("document-picker-confirm").performClick()
        composeRule.onNodeWithTag("document-picker-cancel").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("doc-alpha", "doc-beta"), selected)
        assertEquals(1, newClicks)
        assertEquals(listOf(true), openAfterChanges)
        assertEquals(1, confirmed)
        assertEquals(1, cancelled)
    }

    @Test
    fun pickerSearchAndNewTitleTypingCallCallbacks() {
        var query by mutableStateOf("")
        var title by mutableStateOf("")
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                Box(modifier = Modifier.fillMaxSize().background(NostosTheme.colors.surface)) {
                    DocumentPickerSheetContent(
                        state =
                            state(
                                newDocument = true,
                                newTitle = title,
                                query = query,
                                filtered =
                                    if (query.isBlank()) {
                                        listOf(doc("doc-alpha", "Alpha draft"))
                                    } else {
                                        emptyList()
                                    },
                            ),
                        onQueryChange = { query = it },
                        onChooseNew = {},
                        onChooseExisting = {},
                        onNewTitleChange = { title = it },
                        onOpenAfterChange = {},
                        onConfirm = {},
                        onCancel = {},
                        onRetryLoad = {},
                        onDone = {},
                    )
                }
            }
        }
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.documents_picker_filter_placeholder))
            .performTextInput("zzz")
        composeRule.waitForIdle()
        assertEquals("zzz", query)
        composeRule.onNodeWithTag("document-picker-filter-empty").assertIsDisplayed()
        composeRule
            .onNodeWithText(strings.getString(R.string.documents_picker_filter_empty))
            .assertIsDisplayed()
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.documents_picker_title_label))
            .performTextInput("My essay")
        composeRule.waitForIdle()
        assertEquals("My essay", title)
    }

    @Test
    fun emptyNewBusyAndLoadingStatesUseTheWebWording() {
        var state by mutableStateOf(state(documents = emptyList(), filtered = emptyList(), newDocument = true))
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                Box(modifier = Modifier.fillMaxSize().background(NostosTheme.colors.surface)) {
                    DocumentPickerSheetContent(
                        state = state,
                        onQueryChange = {},
                        onChooseNew = {},
                        onChooseExisting = {},
                        onNewTitleChange = {},
                        onOpenAfterChange = {},
                        onConfirm = {},
                        onCancel = {},
                        onRetryLoad = {},
                        onDone = {},
                    )
                }
            }
        }
        composeRule.onNodeWithTag("document-picker-empty").assertIsDisplayed()
        composeRule
            .onNodeWithText(strings.getString(R.string.documents_picker_empty))
            .assertIsDisplayed()
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.documents_picker_title_label))
            .performTextInput("My essay")
        composeRule.onNodeWithTag("document-picker-confirm").assertIsDisplayed()

        state = state(newDocument = true, newTitle = "My essay", busy = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(strings.getString(R.string.documents_picker_keeping)).assertIsDisplayed()
        composeRule.onNodeWithTag("document-picker-confirm").assertIsNotEnabled()

        state = state(loading = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("document-picker-loading").assertIsDisplayed()
        composeRule.onNodeWithTag("document-picker-load-error").assertDoesNotExist()
    }

    @Test
    fun loadErrorUnsupportedAndActionErrorsShowMessages() {
        var retried = 0
        var state by mutableStateOf(state(loadError = true))
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                Box(modifier = Modifier.fillMaxSize().background(NostosTheme.colors.surface)) {
                    DocumentPickerSheetContent(
                        state = state,
                        onQueryChange = {},
                        onChooseNew = {},
                        onChooseExisting = {},
                        onNewTitleChange = {},
                        onOpenAfterChange = {},
                        onConfirm = {},
                        onCancel = {},
                        onRetryLoad = { retried += 1 },
                        onDone = {},
                    )
                }
            }
        }
        composeRule.onNodeWithTag("document-picker-load-error").assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.documents_picker_load_error)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.action_try_again)).performClick()
        assertEquals(1, retried)

        state = state(supported = false)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(strings.getString(R.string.documents_unavailable)).assertIsDisplayed()
        composeRule.onNodeWithTag("document-picker-confirm").assertDoesNotExist()

        state = state(error = DocumentPickerError.CreateFailed)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(strings.getString(R.string.documents_picker_create_failed)).assertIsDisplayed()
        state = state(error = DocumentPickerError.KeepFailed)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(strings.getString(R.string.documents_picker_keep_failed)).assertIsDisplayed()
        state = state(error = DocumentPickerError.Unsupported)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(strings.getString(R.string.documents_unavailable)).assertIsDisplayed()
    }

    @Test
    fun doneStateShowsEveryWebMessageVariantAndDoneButton() {
        var doneClicks = 0
        var done by
            mutableStateOf(
                DocumentPickerDone(
                    writingId = "doc-alpha",
                    writingName = "Alpha draft",
                    addedCount = 1,
                    alreadyCount = 0,
                    failedCount = 0,
                ),
            )
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                Box(modifier = Modifier.fillMaxSize().background(NostosTheme.colors.surface)) {
                    DocumentPickerSheetContent(
                        state = state(done = done),
                        onQueryChange = {},
                        onChooseNew = {},
                        onChooseExisting = {},
                        onNewTitleChange = {},
                        onOpenAfterChange = {},
                        onConfirm = {},
                        onCancel = {},
                        onRetryLoad = {},
                        onDone = { doneClicks += 1 },
                    )
                }
            }
        }
        composeRule.onNodeWithText("Kept 1 source with “Alpha draft”").assertIsDisplayed()
        composeRule.onNodeWithTag("document-picker-confirm").assertDoesNotExist()

        done = done.copy(addedCount = 2, alreadyCount = 1)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Kept 3 sources with “Alpha draft” · 1 already there").assertExists()

        done = done.copy(addedCount = 0, alreadyCount = 1)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("This source is already kept with “Alpha draft”").assertExists()

        done = done.copy(addedCount = 0, alreadyCount = 2)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("These sources are already kept with “Alpha draft”").assertExists()

        done = done.copy(addedCount = 1, alreadyCount = 1, failedCount = 1)
        composeRule.waitForIdle()
        composeRule
            .onNodeWithText("Kept 2 sources with “Alpha draft”; 1 source could not be added · 1 already there")
            .assertExists()

        composeRule.onNodeWithTag("document-picker-done-button").performClick()
        assertEquals(1, doneClicks)
    }

    private fun noteEntry(): NoteEntry {
        val annotation = SampleData.annotations.first { it.id == SampleData.ANNOTATION_SILENCE }
        val book = SampleData.summaries.firstOrNull { it.id == annotation.bookId }
        return NoteEntry(
            annotation = annotation,
            bookTitle = book?.title,
            author = book?.author,
            topics = emptyList(),
        )
    }

    @Test
    fun noteMenuOffersKeepInDocumentOnlyWithTheFeature() {
        val recorded = mutableListOf<List<String>>()
        val entry = noteEntry()
        var showing by mutableStateOf(true)
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                val actions =
                    if (showing) {
                        DocumentActions(onKeepNotes = { ids -> recorded += ids })
                    } else {
                        DocumentActions()
                    }
                CompositionLocalProvider(LocalDocumentActions provides actions) {
                    NoteRow(
                        entry = entry,
                        topicIdsByName = topicIdsByName(SampleData.topics),
                        selected = false,
                        onOpen = {},
                        onOpenTopic = {},
                        onPlayClip = {},
                        onEdit = {},
                        onDelete = {},
                    )
                }
            }
        }
        composeRule.onNodeWithContentDescription(strings.getString(R.string.notes_more_actions)).performClick()
        composeRule
            .onNodeWithTag("note-keep-in-document-${entry.annotation.id}")
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(listOf(entry.annotation.id)), recorded)

        showing = false
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(strings.getString(R.string.notes_more_actions)).performClick()
        composeRule.onNodeWithTag("note-keep-in-document-${entry.annotation.id}").assertDoesNotExist()
        composeRule.onNodeWithText(strings.getString(R.string.documents_keep_action)).assertDoesNotExist()
    }

    @Test
    fun notePageOffersKeepInDocumentOnlyWithTheFeature() {
        val recorded = mutableListOf<List<String>>()
        val entry = noteEntry()
        var showing by mutableStateOf(true)
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                val actions =
                    if (showing) {
                        DocumentActions(onKeepNotes = { ids -> recorded += ids })
                    } else {
                        DocumentActions()
                    }
                CompositionLocalProvider(LocalDocumentActions provides actions) {
                    NoteDetailPane(
                        entry = entry,
                        topicIdsByName = topicIdsByName(SampleData.topics),
                        onOpenNote = { _, _ -> },
                        onOpenTopic = {},
                        onPlayClip = {},
                        onEdit = {},
                    )
                }
            }
        }
        composeRule
            .onNodeWithTag("note-keep-in-document")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(listOf(entry.annotation.id)), recorded)

        showing = false
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("note-keep-in-document").assertDoesNotExist()
    }

    @Test
    fun selectionBarOffersKeepInDocumentOnlyWithTheFeature() {
        var kept = 0
        var showing by mutableStateOf(true)
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                NoteSelectionBar(
                    count = 2,
                    totalCount = 5,
                    topics = emptyList(),
                    actions =
                        if (showing) {
                            NoteSelectionActions(onKeepInDocument = { kept += 1 })
                        } else {
                            NoteSelectionActions()
                        },
                )
            }
        }
        composeRule.onNodeWithTag("notes-keep-in-document").assertIsDisplayed().performClick()
        assertEquals(1, kept)
        showing = false
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("notes-keep-in-document").assertDoesNotExist()
    }
}
