package page.nostos.app.screenshots

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import com.github.takahirom.roborazzi.captureRoboImage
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
import page.nostos.shared.repository.LibraryWriteFailure
import page.nostos.shared.repository.LibraryWriteKind
import page.nostos.shared.repository.LibraryWriteResult
import page.nostos.shared.repository.TopicKind

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class BrainTopicsScreenshotsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val app: Application = RuntimeEnvironment.getApplication()
    private var theme by mutableStateOf(ThemeMode.Light)
    private var fontScale by mutableFloatStateOf(1f)
    private var state by mutableStateOf(sampleState())

    private val personKind =
        TopicKind(
            id = "kind-1",
            name = "Person",
            normalizedName = "PERSON",
            colorKey = "kind-1",
            sortOrder = 1,
        )

    private val placeKind =
        TopicKind(
            id = "kind-2",
            name = "Place",
            normalizedName = "PLACE",
            colorKey = "kind-2",
            sortOrder = 2,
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

    private fun sampleState(): NotesUiState {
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
            allTopics = summaries,
            topicKinds = listOf(personKind),
            topics = summaries,
            allEntries = entries,
            topicIdsByName = topicIdsByName(SampleData.topics),
            canWriteTopics = true,
            canWriteKinds = true,
        )
    }

    private fun topicDetailState(): NotesUiState {
        val base = sampleState()
        val summary = base.allTopics.first { it.topic.id == SampleData.TOPIC_ATTENTION }
        val notes = base.allEntries.filter { it.annotation.topicIds.contains(SampleData.TOPIC_ATTENTION) }
        val memory = base.allTopics.first { it.topic.id == SampleData.TOPIC_MEMORY }
        return base.copy(
            place = BrainPlace.Topics,
            selectedTopicId = SampleData.TOPIC_ATTENTION,
            topicDetail =
                BrainTopicDetail(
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
                ),
        )
    }

    private fun kindsState(): NotesUiState {
        val base = sampleState()
        val kinds = listOf(personKind, placeKind)
        val topics =
            SampleData.topics.map { topic ->
                when (topic.id) {
                    SampleData.TOPIC_ATTENTION -> topic.copy(kindId = personKind.id, kindSource = "reader")
                    SampleData.TOPIC_MEMORY -> topic.copy(kindId = placeKind.id, kindSource = "reader")
                    else -> topic
                }
            }
        val summaries =
            base.allTopics.map { summary ->
                val topic = topics.first { it.id == summary.topic.id }
                summary.copy(topic = topic, kind = kinds.firstOrNull { it.id == topic.kindId })
            }
        return base.copy(
            place = BrainPlace.Kinds,
            topicKinds = kinds,
            allTopics = summaries,
            topics = summaries,
        )
    }

    private fun setContent(
        onCreateKind: (String, String, (LibraryWriteResult) -> Unit) -> Unit = { _, _, onResult ->
            onResult(LibraryWriteResult.Queued("new-kind"))
        },
        onUpdateKind: (String, String?, String?, Boolean, (LibraryWriteResult) -> Unit) -> Unit =
            { id, _, _, _, onResult -> onResult(LibraryWriteResult.Queued(id)) },
        onReorderKinds: (List<String>, (LibraryWriteResult) -> Unit) -> Unit = { _, onResult ->
            onResult(LibraryWriteResult.Queued())
        },
        onDeleteKind: (String, (LibraryWriteResult) -> Unit) -> Unit = { id, onResult ->
            onResult(LibraryWriteResult.Queued(id))
        },
        onSetTopicKinds: (List<String>, String?, (LibraryWriteResult) -> Unit) -> Unit = { _, _, onResult ->
            onResult(LibraryWriteResult.Queued())
        },
    ) {
        composeRule.setContent {
            TestScreenshotSurface(themeMode = theme, fontScale = fontScale) {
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
                    onRenameTopic = { _, _, onResult ->
                        onResult(LibraryWriteResult.Queued(""))
                    },
                    onMergeTopic = { _, targetId, onResult ->
                        onResult(LibraryWriteResult.Queued(targetId))
                    },
                    onDeleteTopic = { _, onResult -> onResult(true) },
                    onClearTopicFailure = { _, _ -> },
                    onCreateKind = onCreateKind,
                    onUpdateKind = onUpdateKind,
                    onReorderKinds = onReorderKinds,
                    onDeleteKind = onDeleteKind,
                    onSetTopicKinds = onSetTopicKinds,
                )
            }
        }
    }

    private fun capture(
        name: String,
        themeMode: ThemeMode,
        scale: Float = 1f,
    ) {
        composeRule.runOnIdle {
            theme = themeMode
            fontScale = scale
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("screenshots/$name")
    }

    private fun captureNode(
        tag: String,
        name: String,
        themeMode: ThemeMode,
    ) {
        composeRule.runOnIdle { theme = themeMode }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(tag).captureRoboImage("screenshots/$name")
    }

    private fun openMenuAction(tag: String) {
        composeRule.onNodeWithTag("brain-topic-menu-button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(tag).performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun topicDetailWithActionsScreenshots() {
        state = topicDetailState()
        setContent()
        capture("brain-topic-actions-light.png", ThemeMode.Light)
        capture("brain-topic-actions-dark.png", ThemeMode.Dark)
        capture("brain-topic-actions-200-light.png", ThemeMode.Light, scale = 2f)
    }

    @Test
    fun renameDialogScreenshots() {
        state = topicDetailState()
        setContent()
        openMenuAction("brain-topic-menu-rename")
        captureNode("brain-topic-rename-dialog", "brain-topic-rename-light.png", ThemeMode.Light)
        captureNode("brain-topic-rename-dialog", "brain-topic-rename-dark.png", ThemeMode.Dark)
    }

    @Test
    fun mergePickerScreenshots() {
        state = topicDetailState()
        setContent()
        openMenuAction("brain-topic-menu-merge")
        composeRule.onNodeWithTag("brain-topic-merge-option-${SampleData.TOPIC_MEMORY}").performClick()
        composeRule.waitForIdle()
        captureNode("brain-topic-merge-picker", "brain-topic-merge-picker-light.png", ThemeMode.Light)
        captureNode("brain-topic-merge-picker", "brain-topic-merge-picker-dark.png", ThemeMode.Dark)
    }

    @Test
    fun mergeConfirmScreenshots() {
        state = topicDetailState()
        setContent()
        openMenuAction("brain-topic-menu-rename")
        composeRule
            .onNodeWithContentDescription(app.getString(R.string.brain_topic_rename_label))
            .performTextReplacement("Memory")
        composeRule.onNodeWithTag("brain-topic-rename-dialog").assertExists()
        composeRule
            .onNodeWithText(app.getString(R.string.brain_topic_rename_confirm))
            .performClick()
        composeRule.waitForIdle()
        captureNode("brain-topic-merge-confirm-dialog", "brain-topic-merge-confirm-light.png", ThemeMode.Light)
        captureNode("brain-topic-merge-confirm-dialog", "brain-topic-merge-confirm-dark.png", ThemeMode.Dark)
    }

    @Test
    fun deleteConfirmScreenshots() {
        state = topicDetailState()
        setContent()
        openMenuAction("brain-topic-menu-delete")
        captureNode("brain-topic-delete-dialog", "brain-topic-delete-light.png", ThemeMode.Light)
        captureNode("brain-topic-delete-dialog", "brain-topic-delete-dark.png", ThemeMode.Dark)
    }

    @Test
    fun failureNoticeScreenshots() {
        state =
            topicDetailState().copy(
                topicFailures =
                    listOf(
                        LibraryWriteFailure(
                            kind = LibraryWriteKind.Topic,
                            entityId = SampleData.TOPIC_ATTENTION,
                            status = 409,
                            message = "A topic with this name already exists.",
                            failedAtMillis = SampleData.DECEMBER_10,
                        ),
                    ),
            )
        setContent()
        capture("brain-topic-failure-light.png", ThemeMode.Light)
        capture("brain-topic-failure-dark.png", ThemeMode.Dark)
        capture("brain-topic-failure-200-light.png", ThemeMode.Light, scale = 2f)
    }

    @Test
    fun topicsListWithRowActionsScreenshots() {
        state = sampleState().copy(place = BrainPlace.Topics)
        setContent()
        capture("brain-topics-actions-light.png", ThemeMode.Light)
        capture("brain-topics-actions-dark.png", ThemeMode.Dark)
    }

    @Test
    fun kindsPageScreenshots() {
        state = kindsState()
        setContent()
        capture("brain-kinds-light.png", ThemeMode.Light)
        capture("brain-kinds-dark.png", ThemeMode.Dark)
        capture("brain-kinds-200-light.png", ThemeMode.Light, scale = 2f)
    }

    @Test
    @Config(sdk = [35], qualifiers = "w900dp-h1200dp-mdpi", application = Application::class)
    fun kindsTabletScreenshots() {
        state = kindsState()
        setContent()
        capture("brain-kinds-tablet-light.png", ThemeMode.Light)
        capture("brain-kinds-tablet-dark.png", ThemeMode.Dark)
        scrollKindsTo("brain-kinds-sorter")
        capture("brain-kinds-sorter-tablet-light.png", ThemeMode.Light)
        capture("brain-kinds-sorter-tablet-dark.png", ThemeMode.Dark)
    }

    private fun scrollKindsTo(tag: String) {
        composeRule.onNodeWithTag("brain-kinds-list").performScrollToNode(hasTestTag(tag))
        composeRule.waitForIdle()
    }

    @Test
    fun kindsSorterScreenshots() {
        state = kindsState()
        setContent()
        scrollKindsTo("brain-kinds-sorter")
        capture("brain-kinds-sorter-light.png", ThemeMode.Light)
        capture("brain-kinds-sorter-dark.png", ThemeMode.Dark)
        composeRule.runOnIdle {
            theme = ThemeMode.Light
            fontScale = 2f
        }
        composeRule.waitForIdle()
        scrollKindsTo("brain-kinds-sorter")
        composeRule.onRoot().captureRoboImage("screenshots/brain-kinds-sorter-200-light.png")
    }

    @Test
    fun kindsSorterSelectionAndKindSheetScreenshots() {
        state = kindsState()
        setContent()
        scrollKindsTo("brain-kinds-sorter")
        composeRule.onNodeWithTag("brain-sorter-check-${SampleData.TOPIC_ATTENTION}").performClick()
        composeRule.waitForIdle()
        scrollKindsTo("brain-sorter-row-${SampleData.TOPIC_FREEDOM}")
        composeRule.onNodeWithTag("brain-sorter-check-${SampleData.TOPIC_FREEDOM}").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("brain-kinds-selection-bar").assertExists()
        capture("brain-kinds-selection-light.png", ThemeMode.Light)
        capture("brain-kinds-selection-dark.png", ThemeMode.Dark)
        composeRule.onNodeWithTag("brain-kinds-set-kind").performClick()
        composeRule.waitForIdle()
        captureNode("brain-kinds-bulk-sheet", "brain-kinds-bulk-sheet-light.png", ThemeMode.Light)
        captureNode("brain-kinds-bulk-sheet", "brain-kinds-bulk-sheet-dark.png", ThemeMode.Dark)
    }

    @Test
    fun newKindDialogScreenshots() {
        state = kindsState()
        setContent()
        composeRule.onNodeWithTag("brain-kinds-new").performClick()
        composeRule.waitForIdle()
        captureNode("brain-kind-new-dialog", "brain-kind-new-light.png", ThemeMode.Light)
        captureNode("brain-kind-new-dialog", "brain-kind-new-dark.png", ThemeMode.Dark)
    }

    @Test
    fun renameKindDialogScreenshots() {
        state = kindsState()
        setContent()
        composeRule.onNodeWithTag("brain-kind-menu-kind-1").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("brain-kind-name-kind-1").performClick()
        composeRule.waitForIdle()
        captureNode("brain-kind-rename-dialog", "brain-kind-rename-light.png", ThemeMode.Light)
        captureNode("brain-kind-rename-dialog", "brain-kind-rename-dark.png", ThemeMode.Dark)
    }

    @Test
    fun colourSheetScreenshots() {
        state = kindsState()
        setContent()
        composeRule.onNodeWithTag("brain-kind-menu-kind-1").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("brain-kind-colour-kind-1").performClick()
        composeRule.waitForIdle()
        captureNode("brain-kind-colour-sheet", "brain-kind-colour-light.png", ThemeMode.Light)
        captureNode("brain-kind-colour-sheet", "brain-kind-colour-dark.png", ThemeMode.Dark)
    }

    @Test
    fun swapConfirmScreenshots() {
        state = kindsState()
        setContent()
        composeRule.onNodeWithTag("brain-kind-menu-kind-1").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("brain-kind-colour-kind-1").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("brain-kind-colour-option-kind-2").performClick()
        composeRule.waitForIdle()
        captureNode("brain-kind-swap-dialog", "brain-kind-swap-light.png", ThemeMode.Light)
        captureNode("brain-kind-swap-dialog", "brain-kind-swap-dark.png", ThemeMode.Dark)
    }

    @Test
    fun deleteKindDialogScreenshots() {
        state = kindsState()
        setContent()
        composeRule.onNodeWithTag("brain-kind-menu-kind-1").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("brain-kind-delete-kind-1").performClick()
        composeRule.waitForIdle()
        captureNode("brain-kind-delete-dialog", "brain-kind-delete-light.png", ThemeMode.Light)
        captureNode("brain-kind-delete-dialog", "brain-kind-delete-dark.png", ThemeMode.Dark)
    }
}
