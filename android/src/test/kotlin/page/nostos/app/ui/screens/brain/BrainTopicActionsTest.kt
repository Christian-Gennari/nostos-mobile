package page.nostos.app.ui.screens.brain

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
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
import page.nostos.app.testing.SampleData
import page.nostos.app.testing.TestScreenshotSurface
import page.nostos.app.ui.screens.notes.BrainCoTopic
import page.nostos.app.ui.screens.notes.BrainPlace
import page.nostos.app.ui.screens.notes.BrainTopicDetail
import page.nostos.app.ui.screens.notes.BrainTopicSummary
import page.nostos.app.ui.screens.notes.NoteEntry
import page.nostos.app.ui.screens.notes.NoteGroup
import page.nostos.app.ui.screens.notes.NoteTopic
import page.nostos.app.ui.screens.notes.NotesGrouping
import page.nostos.app.ui.screens.notes.NotesOrder
import page.nostos.app.ui.screens.notes.NotesUiState
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.app.ui.util.topicIdsByName
import page.nostos.shared.repository.AnnotationKind
import page.nostos.shared.repository.LibraryWriteFailure
import page.nostos.shared.repository.LibraryWriteKind
import page.nostos.shared.repository.LibraryWriteResult
import page.nostos.shared.repository.TopicKind

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class BrainTopicActionsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val app: Application = RuntimeEnvironment.getApplication()

    private val personKind =
        TopicKind(
            id = "kind-1",
            name = "Person",
            normalizedName = "PERSON",
            colorKey = "kind-1",
            sortOrder = 1,
        )

    private fun sampleEntry(annotation: page.nostos.shared.repository.Annotation): NoteEntry {
        val book = SampleData.summaries.firstOrNull { it.id == annotation.bookId }
        return NoteEntry(
            annotation = annotation,
            bookTitle = book?.title,
            author = book?.author,
            topics =
                annotation.topicIds.mapNotNull { id ->
                    SampleData.topics.firstOrNull { it.id == id }?.let { topic ->
                        val kind = if (topic.id == SampleData.TOPIC_ATTENTION) personKind else null
                        NoteTopic(topic.id, topic.name, kind)
                    }
                },
        )
    }

    private fun sampleState(canWriteTopics: Boolean = true): NotesUiState {
        val entries =
            SampleData.annotations
                .sortedWith(
                    compareByDescending<page.nostos.shared.repository.Annotation> { it.updatedAtMillis }
                        .thenBy { it.id },
                ).map(::sampleEntry)
        val summaries =
            SampleData.topics.map { topic ->
                val notes = entries.filter { it.annotation.topicIds.contains(topic.id) }
                BrainTopicSummary(
                    topic = topic,
                    kind = if (topic.id == SampleData.TOPIC_ATTENTION) personKind else null,
                    noteCount = notes.size,
                    bookCount = notes.map { it.annotation.bookId }.distinct().size,
                    updatedAtMillis = notes.maxOfOrNull { it.annotation.updatedAtMillis } ?: 0L,
                )
            }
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
        return NotesUiState(
            loaded = true,
            grouping = NotesGrouping.ByBook,
            order = NotesOrder.ByBook,
            place = BrainPlace.All,
            groups = groups,
            totalNotes = entries.size,
            passagesCount = entries.count { it.annotation.kind == AnnotationKind.Passage },
            unsortedCount = entries.count { it.topics.isEmpty() },
            allTopics = summaries,
            topicKinds = listOf(personKind),
            topics = summaries,
            allEntries = entries,
            topicIdsByName = topicIdsByName(SampleData.topics),
            canWriteTopics = canWriteTopics,
            canWriteKinds = true,
        )
    }

    private fun attentionDetail(state: NotesUiState): BrainTopicDetail {
        val summary = state.allTopics.first { it.topic.id == SampleData.TOPIC_ATTENTION }
        val notes = state.allEntries.filter { it.annotation.topicIds.contains(SampleData.TOPIC_ATTENTION) }
        val memory = state.allTopics.first { it.topic.id == SampleData.TOPIC_MEMORY }
        return BrainTopicDetail(
            topic = summary.topic,
            kind = summary.kind,
            noteCount = notes.size,
            bookCount = notes.map { it.annotation.bookId }.distinct().size,
            notes = notes,
            oftenWith =
                listOf(
                    BrainCoTopic(
                        topic = NoteTopic(memory.topic.id, memory.topic.name, memory.kind),
                        sharedNotes = 1,
                    ),
                ),
        )
    }

    private fun topicState(canWriteTopics: Boolean = true): NotesUiState {
        val base = sampleState(canWriteTopics)
        return base.copy(
            place = BrainPlace.Topics,
            selectedTopicId = SampleData.TOPIC_ATTENTION,
            topicDetail = attentionDetail(base),
        )
    }

    private fun setDetail(
        state: NotesUiState,
        onRenameTopic: (String, String, (LibraryWriteResult) -> Unit) -> Unit = { _, _, _ -> },
        onMergeTopic: (String, String, (LibraryWriteResult) -> Unit) -> Unit = { _, _, _ -> },
        onDeleteTopic: (String, (Boolean) -> Unit) -> Unit = { _, _ -> },
        onClearTopicFailure: (LibraryWriteKind, String) -> Unit = { _, _ -> },
    ) {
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
                    onRenameTopic = onRenameTopic,
                    onMergeTopic = onMergeTopic,
                    onDeleteTopic = onDeleteTopic,
                    onClearTopicFailure = onClearTopicFailure,
                )
            }
        }
    }

    @Test
    fun topicMenuRenameOnAnExistingFoldedNameAsksBeforeMerging() {
        val renamed = mutableListOf<Pair<String, String>>()
        val merged = mutableListOf<Pair<String, String>>()
        setDetail(
            topicState(),
            onRenameTopic = { id, name, onResult ->
                renamed += id to name
                onResult(LibraryWriteResult.Queued(id))
            },
            onMergeTopic = { id, targetId, onResult ->
                merged += id to targetId
                onResult(LibraryWriteResult.Queued(targetId))
            },
        )
        composeRule.onNodeWithTag("brain-topic-menu-button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(app.getString(R.string.brain_topic_action_rename)).assertIsDisplayed()
        composeRule.onNodeWithText(app.getString(R.string.brain_topic_action_merge)).assertIsDisplayed()
        composeRule.onNodeWithText(app.getString(R.string.brain_topic_action_kind)).assertIsDisplayed()
        composeRule.onNodeWithTag("brain-topic-menu-map").assertIsDisplayed()
        composeRule.onNodeWithText(app.getString(R.string.brain_topic_action_delete)).assertIsDisplayed()

        composeRule.onNodeWithTag("brain-topic-menu-rename").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("brain-topic-rename-dialog").assertExists()
        val field = composeRule.onNodeWithContentDescription(app.getString(R.string.brain_topic_rename_label))
        field.performTextReplacement("Memory")
        composeRule.onNodeWithText(app.getString(R.string.brain_topic_rename_confirm)).performClick()
        composeRule.waitForIdle()
        assertTrue(renamed.isEmpty())
        composeRule
            .onNodeWithText(
                app.getString(R.string.brain_topic_merge_confirm_title, "Attention", "Memory"),
            ).assertIsDisplayed()
        composeRule
            .onNodeWithText(
                app.resources.getQuantityString(
                    R.plurals.brain_topic_merge_confirm_body,
                    3,
                    3,
                    "Memory",
                    "Attention",
                    "Memory",
                ),
            ).assertIsDisplayed()
        composeRule.onNodeWithText(app.getString(R.string.brain_topic_merge_confirm)).performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(SampleData.TOPIC_ATTENTION to SampleData.TOPIC_MEMORY), merged)
    }

    @Test
    fun renameDialogNeedsANameAndClosesWhenQueued() {
        val renamed = mutableListOf<Pair<String, String>>()
        setDetail(
            topicState(),
            onRenameTopic = { id, name, onResult ->
                renamed += id to name
                onResult(LibraryWriteResult.Queued(id))
            },
        )
        composeRule.onNodeWithTag("brain-topic-menu-button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("brain-topic-menu-rename").performClick()
        composeRule.waitForIdle()
        val field = composeRule.onNodeWithContentDescription(app.getString(R.string.brain_topic_rename_label))
        field.performTextReplacement("")
        composeRule.onNodeWithText(app.getString(R.string.brain_topic_rename_confirm)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(app.getString(R.string.brain_topic_rename_required)).assertIsDisplayed()
        assertTrue(renamed.isEmpty())

        field.performTextReplacement("Focus")
        composeRule.onNodeWithText(app.getString(R.string.brain_topic_rename_confirm)).performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(SampleData.TOPIC_ATTENTION to "Focus"), renamed)
        composeRule.onNodeWithTag("brain-topic-rename-dialog").assertDoesNotExist()
    }

    @Test
    fun mergePickerSearchesThenNamesBothTopicsInTheConfirm() {
        val merged = mutableListOf<Pair<String, String>>()
        setDetail(
            topicState(),
            onMergeTopic = { id, targetId, onResult ->
                merged += id to targetId
                onResult(LibraryWriteResult.Queued(targetId))
            },
        )
        composeRule.onNodeWithTag("brain-topic-menu-button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("brain-topic-menu-merge").performClick()
        composeRule.waitForIdle()
        composeRule
            .onNodeWithText(app.getString(R.string.brain_topic_merge_picker_title, "Attention"))
            .assertIsDisplayed()
        composeRule.onNodeWithTag("brain-topic-merge-continue").assertIsNotEnabled()
        composeRule
            .onNodeWithContentDescription(app.getString(R.string.brain_topic_merge_search_placeholder))
            .performTextInput("Mem")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("brain-topic-merge-option-${SampleData.TOPIC_MEMORY}").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("brain-topic-merge-continue").performClick()
        composeRule.waitForIdle()
        composeRule
            .onNodeWithText(
                app.getString(R.string.brain_topic_merge_confirm_title, "Attention", "Memory"),
            ).assertIsDisplayed()
        composeRule.onNodeWithText(app.getString(R.string.brain_topic_merge_confirm)).performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(SampleData.TOPIC_ATTENTION to SampleData.TOPIC_MEMORY), merged)
    }

    @Test
    fun deleteConfirmIsDangerAndSaysNotesStay() {
        val deleted = mutableListOf<String>()
        setDetail(
            topicState(),
            onDeleteTopic = { id, onResult ->
                deleted += id
                onResult(true)
            },
        )
        composeRule.onNodeWithTag("brain-topic-menu-button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("brain-topic-menu-delete").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("brain-topic-delete-dialog").assertExists()
        composeRule.onNodeWithText(app.getString(R.string.brain_topic_delete_title, "Attention")).assertIsDisplayed()
        composeRule.onNodeWithText(app.getString(R.string.brain_topic_delete_body, "Attention")).assertIsDisplayed()
        composeRule.onNodeWithText(app.getString(R.string.brain_topic_delete_confirm)).performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(SampleData.TOPIC_ATTENTION), deleted)
        composeRule.onNodeWithTag("brain-topic-delete-dialog").assertDoesNotExist()
    }

    @Test
    fun topicRowMenuOffersTheSameActions() {
        var state by mutableStateOf(sampleState().copy(place = BrainPlace.Topics))
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                BrainScreen(
                    state = state,
                    onPlaceSelect = { state = state.copy(place = it, selectedTopicId = null, topicDetail = null) },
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
        composeRule.onNodeWithTag("brain-topic-row-${SampleData.TOPIC_ATTENTION}").performTouchInput { longClick() }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(app.getString(R.string.brain_topic_action_rename)).assertIsDisplayed()
        composeRule.onNodeWithText(app.getString(R.string.brain_topic_action_merge)).assertIsDisplayed()
        composeRule.onNodeWithText(app.getString(R.string.brain_topic_action_delete)).assertIsDisplayed()
        composeRule.onNodeWithTag("brain-topic-row-menu-${SampleData.TOPIC_ATTENTION}-rename").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("brain-topic-rename-dialog").assertExists()
    }

    @Test
    fun failureNoticeShowsTheServerMessageAndDismisses() {
        val failure =
            LibraryWriteFailure(
                kind = LibraryWriteKind.Topic,
                entityId = SampleData.TOPIC_ATTENTION,
                status = 409,
                message = "A topic with this name already exists.",
                failedAtMillis = SampleData.DECEMBER_10,
            )
        val cleared = mutableListOf<Pair<LibraryWriteKind, String>>()
        setDetail(
            topicState().copy(topicFailures = listOf(failure)),
            onClearTopicFailure = { kind, entityId -> cleared += kind to entityId },
        )
        composeRule.onNodeWithText("A topic with this name already exists.").assertIsDisplayed()
        composeRule
            .onNodeWithTag("brain-write-failure-dismiss-${LibraryWriteKind.Topic.wire}-${SampleData.TOPIC_ATTENTION}")
            .performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(LibraryWriteKind.Topic to SampleData.TOPIC_ATTENTION), cleared)
    }

    @Test
    fun writeActionsAreHiddenWithoutTheFeature() {
        setDetail(topicState(canWriteTopics = false))
        composeRule.onNodeWithTag("brain-topic-menu-button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(app.getString(R.string.brain_topic_action_rename)).assertDoesNotExist()
        composeRule.onNodeWithText(app.getString(R.string.brain_topic_action_merge)).assertDoesNotExist()
        composeRule.onNodeWithText(app.getString(R.string.brain_topic_action_kind)).assertDoesNotExist()
        composeRule.onNodeWithText(app.getString(R.string.brain_topic_action_delete)).assertDoesNotExist()
        composeRule.onNodeWithTag("brain-topic-menu-map").assertIsDisplayed()
        composeRule.onNodeWithTag("brain-topic-words").assertHasNoClickAction()
    }
}
