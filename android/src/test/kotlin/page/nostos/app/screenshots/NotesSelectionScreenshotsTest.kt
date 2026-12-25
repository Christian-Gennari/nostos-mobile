package page.nostos.app.screenshots

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import page.nostos.app.testing.SampleData
import page.nostos.app.testing.TestScreenshotSurface
import page.nostos.app.ui.screens.brain.BrainScreen
import page.nostos.app.ui.screens.notes.BrainTopicSummary
import page.nostos.app.ui.screens.notes.NoteDetailPane
import page.nostos.app.ui.screens.notes.NoteEntry
import page.nostos.app.ui.screens.notes.NoteGroup
import page.nostos.app.ui.screens.notes.NoteSelectionActions
import page.nostos.app.ui.screens.notes.NoteTopic
import page.nostos.app.ui.screens.notes.NotesGrouping
import page.nostos.app.ui.screens.notes.NotesUiState
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.app.ui.util.topicIdsByName
import page.nostos.shared.repository.Annotation
import page.nostos.shared.repository.RelatedNote

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class NotesSelectionScreenshotsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var theme by mutableStateOf(ThemeMode.Light)
    private var fontScale by mutableFloatStateOf(1f)
    private var state by mutableStateOf(sampleSelectionState())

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

    private fun sampleSelectionState(): NotesUiState {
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
            selecting = true,
            selectedIds = setOf(SampleData.ANNOTATION_SILENCE, SampleData.ANNOTATION_ISHMAEL),
        )
    }

    private val related =
        listOf(
            RelatedNote(
                id = SampleData.ANNOTATION_CREATURE,
                bookId = SampleData.FRANKENSTEIN_ID,
                bookTitle = "Frankenstein",
                createdAtMillis = SampleData.DECEMBER_10,
                excerpt = "A shared thought about what holds our attention.",
                isQuote = false,
                sharedTopics = listOf("Attention", "Memory"),
            ),
            RelatedNote(
                id = SampleData.ANNOTATION_MIND,
                bookId = SampleData.WALDEN_ID,
                bookTitle = "Walden",
                createdAtMillis = SampleData.NOVEMBER_20,
                excerpt = "The cost of a thing is the amount of life which is required to be exchanged for it.",
                isQuote = true,
                sharedTopics = listOf("Attention"),
            ),
        )

    private val bookPeers =
        listOf(
            RelatedNote(
                id = SampleData.ANNOTATION_UNHISTORIC,
                bookId = SampleData.MIDDLEMARCH_ID,
                bookTitle = "Middlemarch",
                createdAtMillis = SampleData.NOVEMBER_3,
                excerpt = "Another thought from the same book.",
                isQuote = false,
                sharedTopics = emptyList(),
            ),
        )

    private fun selectionActions(): NoteSelectionActions =
        NoteSelectionActions(
            onToggleSelecting = { state = state.copy(selecting = !state.selecting) },
            onStartSelecting = { id -> state = state.copy(selecting = true, selectedIds = setOf(id)) },
            onSetSelected = { id, on ->
                state =
                    state.copy(
                        selectedIds = if (on) state.selectedIds + id else state.selectedIds - id,
                    )
            },
            onSelectAll = {
                state =
                    state.copy(
                        selectedIds = state.groups.flatMap { group -> group.notes.map { it.annotation.id } }.toSet(),
                    )
            },
            onAddTopic = {},
            onCreateTopic = {},
            onDeleteSelected = { state = state.copy(selecting = false, selectedIds = emptySet()) },
            onLeaveSelection = { state = state.copy(selecting = false, selectedIds = emptySet()) },
        )

    private fun setSelectionContent() {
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
                    selection = selectionActions(),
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

    @Test
    fun selectionBarScreenshots() {
        state = sampleSelectionState()
        setSelectionContent()
        capture("notes-selection-light.png", ThemeMode.Light)
        capture("notes-selection-dark.png", ThemeMode.Dark)
        capture("notes-selection-200-light.png", ThemeMode.Light, scale = 2f)
    }

    @Test
    @Config(sdk = [35], qualifiers = "w900dp-h1200dp-mdpi", application = Application::class)
    fun tabletTwoPaneSelectionScreenshots() {
        state = sampleSelectionState()
        setSelectionContent()
        capture("notes-selection-tablet-light.png", ThemeMode.Light)
        capture("notes-selection-tablet-dark.png", ThemeMode.Dark)
    }

    @Test
    fun relatedSectionsScreenshots() {
        val entry = entry(SampleData.annotations.first { it.id == SampleData.ANNOTATION_SILENCE })
        composeRule.setContent {
            TestScreenshotSurface(themeMode = theme, fontScale = fontScale) {
                NoteDetailPane(
                    entry = entry,
                    topicIdsByName = topicIdsByName(SampleData.topics),
                    onOpenNote = { _, _ -> },
                    onOpenTopic = {},
                    onPlayClip = {},
                    onEdit = {},
                    relatedNotes = related,
                    moreFromBook = bookPeers,
                    onOpenRelated = {},
                    onSeeAllFromBook = {},
                )
            }
        }

        fun captureRelated(
            name: String,
            themeMode: ThemeMode,
            scale: Float = 1f,
        ) {
            composeRule.runOnIdle {
                theme = themeMode
                fontScale = scale
            }
            composeRule.waitForIdle()
            composeRule
                .onAllNodes(hasScrollAction())
                .onFirst()
                .performSemanticsAction(SemanticsActions.ScrollBy) { action -> action(0f, 10_000f) }
            composeRule.waitForIdle()
            composeRule.onRoot().captureRoboImage("screenshots/$name")
        }
        captureRelated("notes-related-light.png", ThemeMode.Light)
        captureRelated("notes-related-dark.png", ThemeMode.Dark)
        captureRelated("notes-related-200-light.png", ThemeMode.Light, scale = 2f)
    }
}
