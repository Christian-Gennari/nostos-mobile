package page.nostos.app.ui.screens.notes

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
import page.nostos.app.ui.screens.brain.BrainScreen
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.app.ui.util.topicIdsByName
import page.nostos.shared.repository.Annotation
import page.nostos.shared.repository.AnnotationKind
import page.nostos.shared.repository.RelatedNote

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class NoteSelectionSemanticsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val app: Application = RuntimeEnvironment.getApplication()

    private fun entry(annotation: Annotation): NoteEntry {
        val book = SampleData.summaries.firstOrNull { it.id == annotation.bookId }
        return NoteEntry(
            annotation = annotation,
            bookTitle = book?.title,
            author = book?.author,
            topics =
                annotation.topicIds.mapNotNull { id ->
                    SampleData.topics.firstOrNull { it.id == id }?.let { NoteTopic(it.id, it.name) }
                },
        )
    }

    private fun sampleState(): NotesUiState {
        val entries =
            SampleData.annotations
                .sortedWith(compareByDescending<Annotation> { it.updatedAtMillis }.thenBy { it.id })
                .map(::entry)
        val groups =
            entries
                .groupBy { it.annotation.bookId }
                .map { (bookId, notes) ->
                    NoteGroup(
                        key = bookId,
                        title = notes.first().bookTitle,
                        subtitle = notes.first().author,
                        notes = notes,
                    )
                }.sortedByDescending { group -> group.notes.maxOf { it.annotation.updatedAtMillis } }
        val topics =
            SampleData.topics.map { topic ->
                val notes = entries.filter { it.annotation.topicIds.contains(topic.id) }
                BrainTopicSummary(
                    topic = topic,
                    kind = null,
                    noteCount = notes.size,
                    bookCount = notes.map { it.annotation.bookId }.distinct().size,
                    updatedAtMillis = notes.maxOfOrNull { it.annotation.updatedAtMillis } ?: 0L,
                )
            }
        return NotesUiState(
            loaded = true,
            grouping = NotesGrouping.ByBook,
            groups = groups,
            totalNotes = entries.size,
            allTopics = topics,
            allEntries = entries,
            topicIdsByName = topicIdsByName(SampleData.topics),
        )
    }

    private class Recorder {
        var addedTopic: String? = null
        var createdTopic: String? = null
        var deleted = false
        var selections = mutableListOf<Pair<String, Boolean>>()
    }

    private fun selectionActions(
        state: () -> NotesUiState,
        update: (NotesUiState) -> Unit,
        recorder: Recorder,
    ): NoteSelectionActions =
        NoteSelectionActions(
            onToggleSelecting = {
                val current = state()
                update(
                    if (current.selecting) {
                        current.copy(selecting = false, selectedIds = emptySet())
                    } else {
                        current.copy(selecting = true, selectedIds = emptySet())
                    },
                )
            },
            onStartSelecting = { id -> update(state().copy(selecting = true, selectedIds = setOf(id))) },
            onSetSelected = { id, on ->
                recorder.selections += id to on
                val current = state()
                update(
                    current.copy(
                        selectedIds = if (on) current.selectedIds + id else current.selectedIds - id,
                    ),
                )
            },
            onSelectAll = {
                val current = state()
                update(
                    current.copy(
                        selectedIds = current.groups.flatMap { group -> group.notes.map { it.annotation.id } }.toSet(),
                    ),
                )
            },
            onAddTopic = { id -> recorder.addedTopic = id },
            onCreateTopic = { name -> recorder.createdTopic = name },
            onDeleteSelected = {
                recorder.deleted = true
                update(state().copy(selecting = false, selectedIds = emptySet()))
            },
            onLeaveSelection = { update(state().copy(selecting = false, selectedIds = emptySet())) },
        )

    private fun setBrain(
        initial: NotesUiState,
        recorder: Recorder,
    ) {
        var state by mutableStateOf(initial)
        stateByRef = { state }
        updateState = { state = it }
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                BrainScreen(
                    state = state,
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
                    selection = selectionActions(stateByRef, updateState, recorder),
                )
            }
        }
    }

    private var stateByRef: () -> NotesUiState = { sampleState() }
    private var updateState: (NotesUiState) -> Unit = {}

    private fun assertTouchTarget(tag: String) {
        val bounds = composeRule.onNodeWithTag(tag).getUnclippedBoundsInRoot()
        val width = (bounds.right - bounds.left).value
        val height = (bounds.bottom - bounds.top).value
        assertTrue("$tag width < 48 dp", width >= 47.5f)
        assertTrue("$tag height < 48 dp", height >= 47.5f)
    }

    @Test
    fun brainListLongPressStartsSelectionAndBarDrivesBatchActions() {
        val recorder = Recorder()
        setBrain(sampleState(), recorder)
        val silenceQuote =
            SampleData.annotations
                .first { it.id == SampleData.ANNOTATION_SILENCE }
                .selectedText
                .orEmpty()

        composeRule.onNodeWithText(silenceQuote, substring = true).performTouchInput { longClick() }
        composeRule.waitForIdle()
        assertTrue(stateByRef().selecting)
        assertEquals(setOf(SampleData.ANNOTATION_SILENCE), stateByRef().selectedIds)
        composeRule.onNodeWithTag("notes-selection-bar").assertIsDisplayed()
        composeRule.onNodeWithText("1 selected").assertIsDisplayed()
        composeRule.onNodeWithTag("notes-selection-count").assert(
            SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite),
        )
        assertTouchTarget("notes-selection-close")
        assertTouchTarget("notes-select-all")
        assertTouchTarget("notes-add-topic")
        assertTouchTarget("notes-delete-selected")
        assertTouchTarget("brain-select-toggle")

        val selectedRow =
            composeRule.onNode(
                hasText(silenceQuote, substring = true) and
                    SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox),
            )
        selectedRow.assert(SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, ToggleableState.On))

        // Tapping a row toggles the check, and Select all ticks every listed note.
        selectedRow.performClick()
        composeRule.waitForIdle()
        assertTrue(stateByRef().selectedIds.isEmpty())
        composeRule.onNodeWithText("0 selected").assertIsDisplayed()
        composeRule.onNodeWithTag("notes-select-all").performClick()
        composeRule.waitForIdle()
        assertEquals(5, stateByRef().selectedIds.size)
        composeRule.onNodeWithText("5 selected").assertIsDisplayed()

        // Add topic: search an existing topic, then create a new one.
        composeRule.onNodeWithTag("notes-add-topic").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(app.getString(R.string.notes_selection_add_topic_title)).assertIsDisplayed()
        composeRule.onNodeWithTag("topic-picker-option-${SampleData.TOPIC_MEMORY}").assertExists()
        composeRule
            .onNodeWithContentDescription(app.getString(R.string.topic_picker_placeholder))
            .performTextInput("Mem")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("topic-picker-option-${SampleData.TOPIC_MEMORY}").performClick()
        composeRule.waitForIdle()
        assertEquals(SampleData.TOPIC_MEMORY, recorder.addedTopic)
        assertTrue(stateByRef().selecting)

        composeRule.onNodeWithTag("notes-add-topic").performClick()
        composeRule.waitForIdle()
        val search =
            composeRule.onNodeWithContentDescription(app.getString(R.string.topic_picker_placeholder))
        search.performTextClearance()
        search.performTextInput("Fresh idea")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("topic-picker-create").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals("Fresh idea", recorder.createdTopic)

        // Delete asks first with the count and danger action, then deletes the batch.
        composeRule.onNodeWithTag("notes-delete-selected").performClick()
        composeRule.waitForIdle()
        composeRule
            .onNodeWithText(app.resources.getQuantityString(R.plurals.notes_selection_delete_title, 5, 5))
            .assertIsDisplayed()
        composeRule
            .onNodeWithText(app.resources.getQuantityString(R.plurals.notes_selection_delete_confirm, 5, 5))
            .performClick()
        composeRule.waitForIdle()
        assertTrue(recorder.deleted)
        assertFalse(stateByRef().selecting)
        assertTrue(composeRule.onAllNodesWithTag("notes-selection-bar").fetchSemanticsNodes().isEmpty())

        // Toolbar Select starts an empty selection and close leaves it.
        composeRule.onNodeWithTag("brain-select-toggle").performClick()
        composeRule.waitForIdle()
        assertTrue(stateByRef().selecting)
        composeRule.onNodeWithText("0 selected").assertIsDisplayed()
        composeRule.onNodeWithTag("notes-selection-close").performClick()
        composeRule.waitForIdle()
        assertFalse(stateByRef().selecting)
    }

    @Test
    fun notesListLongPressStartsSelectionAndRowOverflowHasSelect() {
        val recorder = Recorder()
        var state by mutableStateOf(sampleState())
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                NotesScreen(
                    state = state,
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
                    selection =
                        selectionActions(
                            state = { state },
                            update = { state = it },
                            recorder = recorder,
                        ),
                )
            }
        }
        val silenceQuote =
            SampleData.annotations
                .first { it.id == SampleData.ANNOTATION_SILENCE }
                .selectedText
                .orEmpty()
        composeRule.onNodeWithText(silenceQuote, substring = true).performTouchInput { longClick() }
        composeRule.waitForIdle()
        assertTrue(state.selecting)
        assertEquals(setOf(SampleData.ANNOTATION_SILENCE), state.selectedIds)
        composeRule.onNodeWithText("1 selected").assertIsDisplayed()

        composeRule.onNodeWithTag("notes-selection-close").performClick()
        composeRule.waitForIdle()
        assertFalse(state.selecting)

        composeRule.onNodeWithTag("notes-select-toggle").performClick()
        composeRule.waitForIdle()
        assertTrue(state.selecting)
        composeRule.onNodeWithText("0 selected").assertIsDisplayed()
        composeRule.onNodeWithTag("notes-selection-close").performClick()
        composeRule.waitForIdle()

        composeRule
            .onAllNodesWithContentDescription(app.getString(R.string.notes_more_actions))
            .onFirst()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText(app.getString(R.string.notes_select_action)).onLast().performClick()
        composeRule.waitForIdle()
        assertTrue(state.selecting)
        assertEquals(1, state.selectedIds.size)
    }

    @Test
    fun openNoteShowsRelatedNotesAndMoreFromThisBookAndHidesEmptySections() {
        val entry = entry(SampleData.annotations.first { it.id == SampleData.ANNOTATION_SILENCE })
        val related =
            listOf(
                RelatedNote(
                    id = SampleData.ANNOTATION_CREATURE,
                    bookId = SampleData.FRANKENSTEIN_ID,
                    bookTitle = "Frankenstein",
                    createdAtMillis = SampleData.DECEMBER_10,
                    excerpt = "A shared note about attention",
                    isQuote = false,
                    sharedTopics = listOf("Attention", "Memory"),
                ),
                RelatedNote(
                    id = SampleData.ANNOTATION_MIND,
                    bookId = SampleData.WALDEN_ID,
                    bookTitle = "Walden",
                    createdAtMillis = SampleData.NOVEMBER_20,
                    excerpt = "A quoted related line",
                    isQuote = true,
                    sharedTopics = listOf("Attention"),
                ),
            )
        val peers =
            listOf(
                RelatedNote(
                    id = SampleData.ANNOTATION_UNHISTORIC,
                    bookId = SampleData.MIDDLEMARCH_ID,
                    bookTitle = "Middlemarch",
                    createdAtMillis = SampleData.NOVEMBER_3,
                    excerpt = "Another thought in this book",
                    isQuote = false,
                    sharedTopics = emptyList(),
                ),
            )
        val opened = mutableListOf<String>()
        var seeAllBook: String? = null
        var showConnections by mutableStateOf(true)
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                NoteDetailPane(
                    entry = entry,
                    topicIdsByName = topicIdsByName(SampleData.topics),
                    onOpenNote = { _, _ -> },
                    onOpenTopic = {},
                    onPlayClip = {},
                    onEdit = {},
                    relatedNotes = if (showConnections) related else emptyList(),
                    moreFromBook = if (showConnections) peers else emptyList(),
                    onOpenRelated = { opened += it.id },
                    onSeeAllFromBook = { seeAllBook = it },
                )
            }
        }
        composeRule.onNodeWithText(app.getString(R.string.notes_related_title)).assertIsDisplayed()
        composeRule.onNodeWithText("· 2").assertIsDisplayed()
        composeRule.onNodeWithText("sharing Attention, Memory").assertIsDisplayed()
        composeRule.onNodeWithText("A shared note about attention").assertIsDisplayed()
        composeRule.onNodeWithText("A quoted related line").assertIsDisplayed()
        composeRule.onNodeWithText(app.getString(R.string.notes_more_from_book)).assertIsDisplayed()
        composeRule.onNodeWithText("Another thought in this book").assertIsDisplayed()
        composeRule.onNodeWithText("Frankenstein", substring = true).assertIsDisplayed()

        composeRule.onAllNodesWithTag("note-connection-row").onFirst().performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(SampleData.ANNOTATION_CREATURE), opened)
        composeRule.onNodeWithTag("note-more-from-book-see-all").performClick()
        composeRule.waitForIdle()
        assertEquals(SampleData.MIDDLEMARCH_ID, seeAllBook)

        composeRule.runOnIdle { showConnections = false }
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodesWithTag("note-related-section").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithTag("note-more-from-book-section").fetchSemanticsNodes().isEmpty())
        assertTrue(
            composeRule
                .onAllNodesWithText(app.getString(R.string.notes_related_title))
                .fetchSemanticsNodes()
                .isEmpty(),
        )
    }

    @Test
    fun selectionBarAndRelatedSectionsRenderAtDoubleTextScale() {
        val recorder = Recorder()
        var state by mutableStateOf(sampleState().copy(selecting = true, selectedIds = setOf(SampleData.ANNOTATION_SILENCE)))
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light, fontScale = 2f) {
                BrainScreen(
                    state = state,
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
                    selection = selectionActions({ state }, { state = it }, recorder),
                )
            }
        }
        composeRule.onNodeWithText("1 selected").assertIsDisplayed()
        composeRule.onNodeWithTag("notes-select-all").assertIsDisplayed()
        composeRule.onNodeWithTag("notes-add-topic").assertIsDisplayed()
        composeRule.onNodeWithTag("notes-delete-selected").assertIsDisplayed()
        assertTouchTarget("notes-selection-close")
    }
}
