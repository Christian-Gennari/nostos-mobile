package page.nostos.app.ui.screens.brain

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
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
import page.nostos.app.ui.screens.notes.BrainPlace
import page.nostos.app.ui.screens.notes.BrainTopicSummary
import page.nostos.app.ui.screens.notes.NoteEntry
import page.nostos.app.ui.screens.notes.NoteGroup
import page.nostos.app.ui.screens.notes.NoteTopic
import page.nostos.app.ui.screens.notes.NotesGrouping
import page.nostos.app.ui.screens.notes.NotesOrder
import page.nostos.app.ui.screens.notes.NotesUiState
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.app.ui.util.topicIdsByName
import page.nostos.shared.repository.LibraryWriteResult
import page.nostos.shared.repository.TopicKind

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class BrainKindsTest {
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
    private val placeKind =
        TopicKind(
            id = "kind-2",
            name = "Place",
            normalizedName = "PLACE",
            colorKey = "kind-2",
            sortOrder = 2,
        )

    private fun kindsState(
        canWriteKinds: Boolean = true,
        canWriteTopics: Boolean = true,
        kinds: List<TopicKind> = listOf(personKind, placeKind),
    ): NotesUiState {
        val topics =
            SampleData.topics.map { topic ->
                when (topic.id) {
                    SampleData.TOPIC_ATTENTION -> topic.copy(kindId = personKind.id, kindSource = "reader")
                    SampleData.TOPIC_MEMORY -> topic.copy(kindId = placeKind.id, kindSource = "reader")
                    else -> topic
                }
            }
        val entries =
            SampleData.annotations
                .sortedWith(
                    compareByDescending<page.nostos.shared.repository.Annotation> { it.updatedAtMillis }
                        .thenBy { it.id },
                ).map { annotation ->
                    val book = SampleData.summaries.firstOrNull { it.id == annotation.bookId }
                    NoteEntry(
                        annotation = annotation,
                        bookTitle = book?.title,
                        author = book?.author,
                        topics =
                            annotation.topicIds.mapNotNull { id ->
                                topics.firstOrNull { it.id == id }?.let { topic ->
                                    val kind =
                                        kinds.firstOrNull { it.id == topic.kindId }
                                    NoteTopic(topic.id, topic.name, kind)
                                }
                            },
                    )
                }
        val summaries =
            topics.map { topic ->
                val notes = entries.filter { it.annotation.topicIds.contains(topic.id) }
                BrainTopicSummary(
                    topic = topic,
                    kind = kinds.firstOrNull { it.id == topic.kindId },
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
            place = BrainPlace.Kinds,
            groups = groups,
            totalNotes = entries.size,
            allTopics = summaries,
            topicKinds = kinds,
            topics = summaries,
            allEntries = entries,
            topicIdsByName = topicIdsByName(topics),
            canWriteTopics = canWriteTopics,
            canWriteKinds = canWriteKinds,
        )
    }

    private var state by mutableStateOf(kindsState())

    private fun setKindsContent(
        onCreateKind: (String, String, (LibraryWriteResult) -> Unit) -> Unit = { _, _, _ -> },
        onUpdateKind: (String, String?, String?, Boolean, (LibraryWriteResult) -> Unit) -> Unit = { _, _, _, _, _ -> },
        onReorderKinds: (List<String>, (LibraryWriteResult) -> Unit) -> Unit = { _, _ -> },
        onDeleteKind: (String, (LibraryWriteResult) -> Unit) -> Unit = { _, _ -> },
        onSetTopicKinds: (List<String>, String?, (LibraryWriteResult) -> Unit) -> Unit = { _, _, _ -> },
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
                    onCreateKind = onCreateKind,
                    onUpdateKind = onUpdateKind,
                    onReorderKinds = onReorderKinds,
                    onDeleteKind = onDeleteKind,
                    onSetTopicKinds = onSetTopicKinds,
                )
            }
        }
    }

    private fun scrollToSorter() {
        composeRule.onNodeWithTag("brain-kinds-list").performScrollToNode(hasTestTag("brain-kinds-sorter"))
        composeRule.waitForIdle()
    }

    @Test
    fun kindsPageShowsColoursNamesCountsAndCreatesAKind() {
        val created = mutableListOf<Pair<String, String>>()
        state = kindsState()
        setKindsContent(
            onCreateKind = { name, colorKey, onResult ->
                created += name to colorKey
                onResult(LibraryWriteResult.Queued("new-kind"))
            },
        )
        composeRule.onNodeWithTag("brain-kinds-screen").assertIsDisplayed()
        composeRule.onNodeWithText(app.getString(R.string.brain_kinds_title)).assertIsDisplayed()
        composeRule.onNodeWithTag("brain-kind-menu-kind-1").assertIsDisplayed()
        composeRule.onNodeWithTag("brain-kind-menu-kind-2").assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithContentDescription("1 topic").fetchSemanticsNodes().isNotEmpty())

        composeRule.onNodeWithTag("brain-kinds-new").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("brain-kind-new-dialog").assertExists()
        val field = composeRule.onNodeWithContentDescription(app.getString(R.string.brain_kinds_name_label))
        composeRule.onNodeWithText(app.getString(R.string.brain_kinds_add)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(app.getString(R.string.brain_kinds_name_required)).assertIsDisplayed()
        assertTrue(created.isEmpty())

        field.performTextReplacement("Idea")
        composeRule.onNodeWithText(app.getString(R.string.brain_kinds_add)).performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("Idea" to "kind-3"), created)
        composeRule.onNodeWithTag("brain-kind-new-dialog").assertDoesNotExist()
    }

    @Test
    fun renameKindRefusesADuplicateNameAndSavesTheNewOne() {
        val updates = mutableListOf<List<Any?>>()
        state = kindsState()
        setKindsContent(
            onUpdateKind = { id, name, colorKey, swapColor, onResult ->
                updates += listOf(id, name, colorKey, swapColor)
                onResult(LibraryWriteResult.Queued(id))
            },
        )
        composeRule.onNodeWithTag("brain-kind-menu-kind-1").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("brain-kind-name-kind-1").performClick()
        composeRule.waitForIdle()
        val field = composeRule.onNodeWithContentDescription(app.getString(R.string.brain_kinds_name_label))
        field.performTextReplacement("Place")
        composeRule.onNodeWithText(app.getString(R.string.brain_kinds_rename_confirm)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(app.getString(R.string.brain_kinds_name_exists)).assertIsDisplayed()
        assertTrue(updates.isEmpty())

        field.performTextReplacement("People")
        composeRule.onNodeWithText(app.getString(R.string.brain_kinds_rename_confirm)).performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(listOf("kind-1", "People", null, false)), updates)
        composeRule.onNodeWithTag("brain-kind-rename-dialog").assertDoesNotExist()
    }

    @Test
    fun colourSheetShowsTwelveColoursAndSwappingAsksFirst() {
        val updates = mutableListOf<List<Any?>>()
        state = kindsState()
        setKindsContent(
            onUpdateKind = { id, name, colorKey, swapColor, onResult ->
                updates += listOf(id, name, colorKey, swapColor)
                onResult(LibraryWriteResult.Queued(id))
            },
        )
        composeRule.onNodeWithTag("brain-kind-menu-kind-1").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("brain-kind-colour-kind-1").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("brain-kind-colour-sheet").assertExists()
        for (index in 1..12) {
            composeRule.onNodeWithTag("brain-kind-colour-option-kind-$index").assertExists()
        }
        composeRule.onNodeWithContentDescription(app.getString(R.string.brain_kinds_colour_current)).assertExists()
        composeRule
            .onNodeWithContentDescription(app.getString(R.string.brain_kinds_colour_taken, "Place"))
            .assertExists()
        composeRule.onNodeWithTag("brain-kind-colour-option-kind-3").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(listOf("kind-1", null, "kind-3", false)), updates)
        composeRule.onNodeWithTag("brain-kind-colour-sheet").assertDoesNotExist()

        composeRule.onNodeWithTag("brain-kind-menu-kind-1").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("brain-kind-colour-kind-1").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("brain-kind-colour-option-kind-2").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("brain-kind-swap-dialog").assertExists()
        composeRule.onNodeWithText(app.getString(R.string.brain_kinds_swap_title)).assertIsDisplayed()
        composeRule
            .onNodeWithText(app.getString(R.string.brain_kinds_swap_body, "Place", "Person"))
            .assertIsDisplayed()
        composeRule.onNodeWithText(app.getString(R.string.brain_kinds_swap_confirm)).performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("kind-1", null, "kind-2", true), updates.last())
        composeRule.onNodeWithTag("brain-kind-swap-dialog").assertDoesNotExist()
    }

    @Test
    fun draggingTheHandleReordersKinds() {
        val reorders = mutableListOf<List<String>>()
        state = kindsState()
        setKindsContent(
            onReorderKinds = { ids, onResult ->
                reorders += ids
                onResult(LibraryWriteResult.Queued())
            },
        )
        composeRule.onNodeWithTag("brain-kind-drag-kind-1").performTouchInput {
            swipe(
                start = center,
                end = center + Offset(0f, 100f),
                durationMillis = 300,
            )
        }
        composeRule.waitForIdle()
        assertEquals(listOf(listOf("kind-2", "kind-1")), reorders)
    }

    @Test
    fun moveActionsReorderAndDeleteConfirmsWithTheTopicCount() {
        val reorders = mutableListOf<List<String>>()
        val deletes = mutableListOf<String>()
        state = kindsState()
        setKindsContent(
            onReorderKinds = { ids, onResult ->
                reorders += ids
                onResult(LibraryWriteResult.Queued())
            },
            onDeleteKind = { id, onResult ->
                deletes += id
                onResult(LibraryWriteResult.Queued(id))
            },
        )
        composeRule.onNodeWithTag("brain-kind-menu-kind-1").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("brain-kind-down-kind-1").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(listOf("kind-2", "kind-1")), reorders)

        composeRule.onNodeWithTag("brain-kind-menu-kind-1").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("brain-kind-delete-kind-1").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("brain-kind-delete-dialog").assertExists()
        composeRule.onNodeWithText(app.getString(R.string.brain_kinds_delete_title, "Person")).assertIsDisplayed()
        composeRule
            .onNodeWithText(app.resources.getQuantityString(R.plurals.brain_kinds_delete_body, 1, 1))
            .assertIsDisplayed()
        composeRule.onNodeWithText(app.getString(R.string.brain_kinds_delete_confirm)).performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("kind-1"), deletes)
        composeRule.onNodeWithTag("brain-kind-delete-dialog").assertDoesNotExist()
    }

    @Test
    fun sorterFiltersSearchesSelectsTopicsAndSetsOrClearsAKind() {
        val updates = mutableListOf<Pair<List<String>, String?>>()
        state = kindsState()
        setKindsContent(
            onSetTopicKinds = { ids, kindId, onResult ->
                updates += ids to kindId
                onResult(LibraryWriteResult.Queued())
            },
        )
        scrollToSorter()
        composeRule.onNodeWithTag("brain-kinds-filter-all").assertIsDisplayed()
        composeRule.onNodeWithTag("brain-kinds-filter-none").assertIsDisplayed()
        composeRule.onNodeWithTag("brain-kinds-filter-kind-1").assertIsDisplayed()
        composeRule.onNodeWithTag("brain-sorter-row-${SampleData.TOPIC_ATTENTION}").assertExists()

        // A tick on a row the filter hides is pruned.
        composeRule.onNodeWithTag("brain-sorter-check-${SampleData.TOPIC_ATTENTION}").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("brain-kinds-selection-bar").assertExists()
        composeRule.onNodeWithTag("brain-kinds-filter-none").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("brain-kinds-selection-bar").assertDoesNotExist()
        composeRule.onNodeWithTag("brain-sorter-row-${SampleData.TOPIC_ATTENTION}").assertDoesNotExist()
        composeRule.onNodeWithTag("brain-sorter-row-${SampleData.TOPIC_FREEDOM}").assertExists()
        composeRule
            .onNodeWithTag("brain-kinds-list")
            .performScrollToNode(hasTestTag("brain-sorter-row-${SampleData.TOPIC_MORAL_LUCK}"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("brain-sorter-row-${SampleData.TOPIC_MORAL_LUCK}").assertExists()

        // Select all visible, then give both a kind.
        composeRule.onNodeWithTag("brain-kinds-select-all").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("brain-kinds-selection-count").assertIsDisplayed()
        composeRule.onNodeWithTag("brain-kinds-set-kind").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("brain-kinds-bulk-sheet").assertExists()
        composeRule.onNodeWithTag("brain-kind-option-kind-1").performClick()
        composeRule.waitForIdle()
        assertEquals(
            listOf(listOf(SampleData.TOPIC_FREEDOM, SampleData.TOPIC_MORAL_LUCK) to personKind.id),
            updates.map { it.first to it.second },
        )
        composeRule.onNodeWithTag("brain-kinds-selection-bar").assertDoesNotExist()
        composeRule.onNodeWithTag("brain-kinds-bulk-sheet").assertDoesNotExist()

        // Filter back to all, search, tick one and clear its kind.
        composeRule.onNodeWithTag("brain-kinds-filter-all").performClick()
        composeRule.waitForIdle()
        composeRule
            .onNodeWithContentDescription(app.getString(R.string.brain_topics_search_placeholder))
            .performTextInput("mem")
        composeRule.waitForIdle()
        composeRule
            .onNodeWithTag("brain-kinds-list")
            .performScrollToNode(hasTestTag("brain-sorter-row-${SampleData.TOPIC_MEMORY}"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("brain-sorter-row-${SampleData.TOPIC_MEMORY}").assertExists()
        composeRule.onNodeWithTag("brain-sorter-row-${SampleData.TOPIC_ATTENTION}").assertDoesNotExist()
        composeRule.onNodeWithTag("brain-sorter-check-${SampleData.TOPIC_MEMORY}").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("brain-kinds-clear-kind").performClick()
        composeRule.waitForIdle()
        assertEquals(
            listOf(SampleData.TOPIC_MEMORY) to null,
            updates.last(),
        )
        composeRule.onNodeWithTag("brain-kinds-selection-bar").assertDoesNotExist()
    }

    @Test
    fun sorterShowsAnEmptyStateAndClearsTheFilters() {
        state = kindsState()
        setKindsContent()
        scrollToSorter()
        composeRule
            .onNodeWithContentDescription(app.getString(R.string.brain_topics_search_placeholder))
            .performTextInput("no such topic")
        composeRule.waitForIdle()
        composeRule
            .onNodeWithTag("brain-kinds-list")
            .performScrollToNode(hasTestTag("brain-kinds-sorter-empty"))
        composeRule.waitForIdle()
        composeRule.onNodeWithText(app.getString(R.string.brain_topics_no_matches_title)).assertIsDisplayed()
        composeRule.onNodeWithText(app.getString(R.string.brain_topics_clear_filters)).performClick()
        composeRule.waitForIdle()
        composeRule
            .onNodeWithTag("brain-kinds-list")
            .performScrollToNode(hasTestTag("brain-sorter-row-${SampleData.TOPIC_ATTENTION}"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("brain-sorter-row-${SampleData.TOPIC_ATTENTION}").assertExists()
    }

    @Test
    fun sorterBulkControlsAreHiddenWithoutTopicsWrite() {
        state = kindsState(canWriteTopics = false, canWriteKinds = true)
        setKindsContent()
        scrollToSorter()
        composeRule.onNodeWithTag("brain-kinds-select-all").assertDoesNotExist()
        composeRule.onNodeWithTag("brain-sorter-check-${SampleData.TOPIC_ATTENTION}").assertDoesNotExist()
        composeRule.onNodeWithTag("brain-sorter-row-${SampleData.TOPIC_ATTENTION}").assertExists()
        composeRule.onNodeWithTag("brain-kinds-filter-all").assertIsDisplayed()
    }

    @Test
    fun kindsWriteControlsAreHiddenWithoutTheFeature() {
        state = kindsState(canWriteKinds = false)
        setKindsContent()
        composeRule.onNodeWithTag("brain-kinds-screen").assertIsDisplayed()
        composeRule.onNodeWithTag("brain-kinds-new").assertDoesNotExist()
        composeRule.onNodeWithTag("brain-kind-menu-kind-1").assertDoesNotExist()
        assertTrue(composeRule.onAllNodesWithText("Person").fetchSemanticsNodes().isNotEmpty())
        assertTrue(composeRule.onAllNodesWithText("Place").fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun twelveKindsShowTheLimitAndHideNewKind() {
        val kinds =
            (1..12).map { index ->
                TopicKind(
                    id = "kind-$index",
                    name = "Kind $index",
                    normalizedName = "KIND $index",
                    colorKey = "kind-$index",
                    sortOrder = index,
                )
            }
        state = kindsState(kinds = kinds)
        setKindsContent()
        composeRule.onNodeWithTag("brain-kinds-limit").assertIsDisplayed()
        composeRule.onNodeWithText(app.getString(R.string.brain_kinds_at_limit)).assertIsDisplayed()
        composeRule.onNodeWithTag("brain-kinds-new").assertDoesNotExist()
    }
}
