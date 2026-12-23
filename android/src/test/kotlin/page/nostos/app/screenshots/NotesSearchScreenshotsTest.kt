package page.nostos.app.screenshots

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createComposeRule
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
import page.nostos.app.ui.screens.notes.DeletedNote
import page.nostos.app.ui.screens.notes.NoteEditState
import page.nostos.app.ui.screens.notes.NoteEntry
import page.nostos.app.ui.screens.notes.NoteGroup
import page.nostos.app.ui.screens.notes.NoteTopic
import page.nostos.app.ui.screens.notes.NotesGrouping
import page.nostos.app.ui.screens.notes.NotesScreen
import page.nostos.app.ui.screens.notes.NotesUiState
import page.nostos.app.ui.screens.search.SearchNoteResult
import page.nostos.app.ui.screens.search.SearchScreen
import page.nostos.app.ui.screens.search.SearchUiState
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.app.ui.util.topicIdsByName
import page.nostos.shared.repository.Annotation
import page.nostos.shared.repository.AnnotationKind
import page.nostos.shared.repository.AnnotationSearchHit

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class NotesSearchScreenshotsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val topicIdMap = topicIdsByName(SampleData.topics)

    private var showNotes by mutableStateOf(true)
    private var notesState by mutableStateOf(sampleNotesState())
    private var searchState by mutableStateOf(sampleSearchState())
    private var theme by mutableStateOf(ThemeMode.Light)
    private var fontScale by mutableFloatStateOf(1f)
    private var scrollBottom by mutableStateOf(false)

    private fun shown(annotation: Annotation): Annotation =
        if (annotation.id == SampleData.ANNOTATION_SILENCE) {
            annotation.copy(content = annotation.content + " See [[Attention]].")
        } else {
            annotation
        }

    private fun entry(annotation: Annotation): NoteEntry {
        val shown = shown(annotation)
        val book = SampleData.summaries.firstOrNull { it.id == shown.bookId }
        val topics =
            shown.topicIds.mapNotNull { id ->
                SampleData.topics.firstOrNull { it.id == id }?.let { NoteTopic(it.id, it.name) }
            }
        return NoteEntry(
            annotation = shown,
            bookTitle = book?.title,
            author = book?.author,
            topics = topics,
        )
    }

    private fun sampleNotesState(): NotesUiState {
        val entries =
            SampleData.annotations
                .sortedWith(compareByDescending<Annotation> { it.updatedAtMillis }.thenBy { it.id })
                .map(::entry)
        val byBook =
            listOf(
                NoteGroup(
                    key = SampleData.MIDDLEMARCH_ID,
                    title = "Middlemarch",
                    subtitle = "George Eliot",
                    notes = entries.filter { it.annotation.bookId == SampleData.MIDDLEMARCH_ID },
                ),
                NoteGroup(
                    key = SampleData.FRANKENSTEIN_ID,
                    title = "Frankenstein",
                    subtitle = "Mary Shelley",
                    notes = entries.filter { it.annotation.bookId == SampleData.FRANKENSTEIN_ID },
                ),
                NoteGroup(
                    key = SampleData.MOBY_ID,
                    title = "Moby-Dick",
                    subtitle = "Herman Melville",
                    notes = entries.filter { it.annotation.bookId == SampleData.MOBY_ID },
                ),
                NoteGroup(
                    key = SampleData.MEDITATIONS_ID,
                    title = "Meditations",
                    subtitle = "Marcus Aurelius",
                    notes = entries.filter { it.annotation.bookId == SampleData.MEDITATIONS_ID },
                ),
            )
        return NotesUiState(
            loaded = true,
            grouping = NotesGrouping.ByBook,
            groups = byBook,
            totalNotes = entries.size,
            topicIdsByName = topicIdMap,
        )
    }

    private fun sampleSearchState(): SearchUiState {
        val query = "m"
        val books = SampleData.summaries.filter { it.id != SampleData.MIDDLEMARCH_AUDIO_ID }.take(6)
        val hits =
            SampleData.annotations.take(4).map { annotation ->
                SearchNoteResult(
                    hit =
                        AnnotationSearchHit(
                            id = annotation.id,
                            bookId = annotation.bookId,
                            kind = annotation.kind,
                            selectedText = annotation.selectedText,
                            content = shown(annotation).content,
                            passageTitle = annotation.passageTitle,
                            updatedAtMillis = annotation.updatedAtMillis,
                            highlightColour = annotation.highlightColour,
                        ),
                    bookTitle = SampleData.summaries.firstOrNull { it.id == annotation.bookId }?.title,
                )
            }
        val topics = SampleData.topics.filter { it.name.contains("m", ignoreCase = true) }
        return SearchUiState(
            query = query,
            searched = true,
            books = books,
            notes = hits,
            topics = topics,
            allTopicIdsByName = topicIdMap,
            recentSearches = listOf("Middlemarch", "attention", "Meditations"),
        )
    }

    private fun capture(
        name: String,
        themeMode: ThemeMode = theme,
        scale: Float = 1f,
        bottom: Boolean = false,
    ) {
        composeRule.runOnIdle {
            theme = themeMode
            fontScale = scale
            scrollBottom = bottom
        }
        composeRule.waitForIdle()
        if (bottom) {
            composeRule.onNode(hasScrollAction()).performSemanticsAction(SemanticsActions.ScrollBy) { action ->
                action(0f, 10_000f)
            }
            composeRule.waitForIdle()
        } else {
            composeRule.onNode(hasScrollAction()).performSemanticsAction(SemanticsActions.ScrollBy) { action ->
                action(0f, -10_000f)
            }
            composeRule.waitForIdle()
        }
        composeRule.onRoot().captureRoboImage("screenshots/$name")
    }

    private fun setContent() {
        composeRule.setContent {
            TestScreenshotSurface(themeMode = theme, fontScale = fontScale) {
                if (showNotes) {
                    NotesScreen(
                        state = notesState,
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
                    )
                } else {
                    SearchScreen(
                        state = searchState,
                        onQueryChange = {},
                        onSubmitSearch = {},
                        onRecordSearch = {},
                        onClearRecent = {},
                        onRetry = {},
                        onOpenBook = {},
                        onOpenNote = { _, _ -> },
                        onOpenTopic = {},
                    )
                }
            }
        }
    }

    @Test
    fun notesScreenshots() {
        showNotes = true
        setContent()
        composeRule.runOnIdle { notesState = sampleNotesState() }
        capture("notes-light.png", ThemeMode.Light)
        capture("notes-dark.png", ThemeMode.Dark)
        capture("notes-200-light.png", ThemeMode.Light, 2f)
        capture("notes-bottom-light.png", ThemeMode.Light, bottom = true)
        capture("notes-bottom-dark.png", ThemeMode.Dark, bottom = true)

        composeRule.runOnIdle {
            val memory =
                SampleData.annotations.filter { it.topicIds.contains(SampleData.TOPIC_MEMORY) }.map(::entry)
            val attention =
                SampleData.annotations.filter { it.topicIds.contains(SampleData.TOPIC_ATTENTION) }.map(::entry)
            notesState =
                sampleNotesState().copy(
                    grouping = NotesGrouping.ByTopic,
                    groups =
                        listOf(
                            NoteGroup("topic:attention", "Attention", null, attention),
                            NoteGroup("topic:memory", "Memory", null, memory),
                            NoteGroup(
                                "topic:luck",
                                "Moral luck",
                                null,
                                SampleData.annotations
                                    .drop(1)
                                    .take(1)
                                    .map(::entry),
                            ),
                        ),
                )
        }
        capture("notes-by-topic-light.png", ThemeMode.Light)
        capture("notes-by-topic-dark.png", ThemeMode.Dark)

        composeRule.runOnIdle {
            notesState =
                sampleNotesState().copy(
                    grouping = NotesGrouping.ByTopic,
                    focusTopicId = SampleData.TOPIC_MEMORY,
                    focusTopicName = "Memory",
                    groups =
                        listOf(
                            NoteGroup(
                                "topic:memory",
                                "Memory",
                                null,
                                SampleData.annotations.filter { it.topicIds.contains(SampleData.TOPIC_MEMORY) }.map(::entry),
                            ),
                        ),
                )
        }
        capture("notes-topic-focus-light.png", ThemeMode.Light)

        composeRule.runOnIdle {
            val silence = SampleData.annotations.first { it.id == SampleData.ANNOTATION_SILENCE }
            notesState =
                sampleNotesState().copy(
                    editing =
                        NoteEditState(
                            id = silence.id,
                            quote = silence.selectedText,
                            text = silence.content,
                            bookTitle = "Middlemarch",
                            highlightColour = silence.highlightColour,
                        ),
                )
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("screenshots/notes-edit-light.png")
        composeRule.runOnIdle {
            theme = ThemeMode.Dark
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("screenshots/notes-edit-dark.png")

        composeRule.runOnIdle {
            theme = ThemeMode.Light
            notesState =
                sampleNotesState().copy(
                    undo = DeletedNote(SampleData.ANNOTATION_ISHMAEL),
                )
        }
        capture("notes-undo-light.png", ThemeMode.Light)
        capture("notes-undo-dark.png", ThemeMode.Dark)

        composeRule.runOnIdle {
            notesState =
                NotesUiState(
                    loaded = true,
                    query = "",
                    grouping = NotesGrouping.ByBook,
                    groups = emptyList(),
                    totalNotes = 0,
                )
        }
        capture("notes-empty-light.png", ThemeMode.Light)
        capture("notes-empty-dark.png", ThemeMode.Dark)

        composeRule.runOnIdle {
            notesState =
                sampleNotesState().copy(
                    query = "zzzz",
                    groups = emptyList(),
                )
        }
        capture("notes-no-matches-light.png", ThemeMode.Light)
        capture("notes-no-matches-dark.png", ThemeMode.Dark)
    }

    @Test
    fun searchScreenshots() {
        showNotes = false
        setContent()
        composeRule.runOnIdle {
            searchState =
                SearchUiState(
                    query = "",
                    recentSearches = listOf("Middlemarch", "attention", "Meditations"),
                )
        }
        capture("search-recent-light.png", ThemeMode.Light)
        capture("search-recent-dark.png", ThemeMode.Dark)

        composeRule.runOnIdle { searchState = SearchUiState(query = "", recentSearches = emptyList()) }
        capture("search-prompt-light.png", ThemeMode.Light)
        capture("search-prompt-dark.png", ThemeMode.Dark)
        capture("search-prompt-200-light.png", ThemeMode.Light, 2f)

        composeRule.runOnIdle { searchState = sampleSearchState().copy(recentSearches = emptyList()) }
        capture("search-results-light.png", ThemeMode.Light)
        capture("search-results-dark.png", ThemeMode.Dark)
        capture("search-results-200-light.png", ThemeMode.Light, 2f)
        capture("search-results-bottom-light.png", ThemeMode.Light, bottom = true)
        capture("search-results-bottom-dark.png", ThemeMode.Dark, bottom = true)

        composeRule.runOnIdle {
            searchState =
                SearchUiState(
                    query = "zzzz",
                    searched = true,
                    books = emptyList(),
                    notes = emptyList(),
                    topics = emptyList(),
                )
        }
        capture("search-no-matches-light.png", ThemeMode.Light)
        capture("search-no-matches-dark.png", ThemeMode.Dark)

        composeRule.runOnIdle {
            searchState =
                SearchUiState(
                    query = "med",
                    searching = true,
                    loading = true,
                )
        }
        capture("search-loading-light.png", ThemeMode.Light)

        composeRule.runOnIdle {
            searchState =
                SearchUiState(
                    query = "med",
                    error = true,
                )
        }
        capture("search-error-light.png", ThemeMode.Light)
        capture("search-error-dark.png", ThemeMode.Dark)
    }
}
