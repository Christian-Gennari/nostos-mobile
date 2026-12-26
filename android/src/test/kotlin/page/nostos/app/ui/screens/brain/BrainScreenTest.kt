package page.nostos.app.ui.screens.brain

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
import page.nostos.app.ui.screens.notes.BrainTriageState
import page.nostos.app.ui.screens.notes.NoteEntry
import page.nostos.app.ui.screens.notes.NoteGroup
import page.nostos.app.ui.screens.notes.NoteTopic
import page.nostos.app.ui.screens.notes.NotesGrouping
import page.nostos.app.ui.screens.notes.NotesOrder
import page.nostos.app.ui.screens.notes.NotesUiState
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.app.ui.util.topicIdsByName
import page.nostos.shared.repository.AnnotationKind
import page.nostos.shared.repository.TopicKind

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class BrainScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val app: Application = RuntimeEnvironment.getApplication()
    private val strings: Application get() = app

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
                    val first = notes.first()
                    NoteGroup(
                        key = bookId,
                        title = first.bookTitle,
                        subtitle = first.author,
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

    @Test
    fun showsPlacesCountsAndSwitchesPlaces() {
        var selected: BrainPlace? = null
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                BrainScreen(
                    state = sampleState(),
                    onPlaceSelect = { selected = it },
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
        composeRule.onNodeWithText(strings.getString(R.string.nav_notes)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.brain_place_notes)).assertIsDisplayed()
        composeRule.onNodeWithTag("brain-place-unsorted").assertDoesNotExist()
        composeRule.onNodeWithTag("brain-place-passages").performClick()
        composeRule.waitForIdle()
        assertEquals(BrainPlace.Passages, selected)
        composeRule.onNodeWithTag("brain-place-topics").assertExists()
    }

    @Test
    fun topicDetailShowsWordsOftenWithAndOpensMapAroundTopic() {
        val base = sampleState()
        val detail = attentionDetail(base)
        var state by
            mutableStateOf(
                base.copy(
                    place = BrainPlace.Topics,
                    selectedTopicId = SampleData.TOPIC_ATTENTION,
                    topicDetail = detail,
                ),
            )
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                BrainScreen(
                    state = state,
                    onPlaceSelect = { place ->
                        state = state.copy(place = place, selectedTopicId = null, topicDetail = null)
                    },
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
                    onCloseTopic = { state = state.copy(selectedTopicId = null, topicDetail = null) },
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
        composeRule.onNodeWithText(strings.getString(R.string.brain_topic_often_with)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.brain_topic_notes_heading)).assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText("Memory").fetchSemanticsNodes().isNotEmpty())
        composeRule.onNodeWithTag("brain-topic-kind-pill").assertIsDisplayed()
        composeRule.onNodeWithTag("brain-topic-menu-button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("brain-topic-menu-map").performClick()
        composeRule.waitForIdle()
        assertEquals(BrainPlace.Map, state.place)
        composeRule.onNodeWithTag("brain-map-scope-chip").assertIsDisplayed()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("brain-map-canvas").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("brain-map-canvas").assertIsDisplayed()
        composeRule.onNodeWithTag("brain-map-scope-chip").performClick()
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodesWithTag("brain-map-scope-chip").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun topicsListAndSortScreenRender() {
        val base = sampleState()
        var state by mutableStateOf(base.copy(place = BrainPlace.Topics))
        val unsortedEntry =
            base.allEntries.first().let { entry ->
                entry.copy(
                    annotation = entry.annotation.copy(topicIds = emptyList()),
                    topics = emptyList(),
                )
            }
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
                )
            }
        }
        composeRule.onNodeWithContentDescription(strings.getString(R.string.brain_topics_search_placeholder)).assertIsDisplayed()
        composeRule.onNodeWithText("Paying attention to what matters.", substring = true).assertExists()
        composeRule.waitForIdle()

        val triage =
            BrainTriageState(
                index = 0,
                total = 2,
                note = unsortedEntry,
                selectedTopicIds = listOf(SampleData.TOPIC_ATTENTION),
                topics = SampleData.topics.map { NoteTopic(it.id, it.name) },
            )
        composeRule.runOnIdle { state = base.copy(triage = triage) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("1 of 2").assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.brain_sort_save_next)).assertIsDisplayed()
        composeRule.onNodeWithTag("brain-sort-topic-field").assertExists()
        assertTrue(composeRule.onAllNodesWithText(strings.getString(R.string.brain_sort_title)).fetchSemanticsNodes().isNotEmpty())
    }
}
