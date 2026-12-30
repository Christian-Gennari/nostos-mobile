package page.nostos.app.ui

import android.app.Application
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
import page.nostos.app.ui.screens.book.BookPrimaryAction
import page.nostos.app.ui.screens.book.BookScreen
import page.nostos.app.ui.screens.book.BookUiState
import page.nostos.app.ui.screens.notes.NoteEntry
import page.nostos.app.ui.screens.notes.NoteGroup
import page.nostos.app.ui.screens.notes.NoteTopic
import page.nostos.app.ui.screens.notes.NotesGrouping
import page.nostos.app.ui.screens.notes.NotesPlace
import page.nostos.app.ui.screens.notes.NotesUiState
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.app.ui.util.simpleHtmlToText
import page.nostos.shared.repository.Annotation
import page.nostos.shared.repository.AnnotationKind
import page.nostos.shared.repository.PlacedState
import page.nostos.shared.repository.ReadingStatus

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class ListenSurfacesTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val strings = RuntimeEnvironment.getApplication()

    private val clip =
        Annotation(
            id = "019b6f3e-7777-7000-8000-000000000098",
            bookId = SampleData.MEDITATIONS_ID,
            kind = AnnotationKind.Passage,
            selectedText = null,
            content = "A kept audio note",
            highlightColour = null,
            cfiRange = null,
            sourceAnchorKind = "audio_clip",
            sourceAnchorValue = "30",
            contextBefore = null,
            contextAfter = null,
            passageTitle = "Clip at 0:30–1:00",
            passageEnd = "60",
            clipStartSeconds = 30.0,
            clipEndSeconds = 60.0,
            topicIds = emptyList(),
            placedState = PlacedState.Placed,
            createdAtMillis = SampleData.NOVEMBER_3,
            updatedAtMillis = SampleData.NOVEMBER_3,
            deletedAtMillis = null,
        )

    @Test
    fun audiobookPageWithAnEbookEditionOnlyOffersListen() {
        var listened: String? = null
        var opened: String? = null
        val ebookEdition = SampleData.summaries.first { it.id == SampleData.MIDDLEMARCH_ID }
        val detail =
            SampleData.meditationsDetail.copy(
                editions = listOf(ebookEdition),
                book =
                    SampleData.meditationsBook.copy(
                        readingStatus = ReadingStatus.Unread,
                        progressPercent = 0.0,
                        location = null,
                        lastReadAtMillis = null,
                        finishedAtMillis = null,
                    ),
            )
        val state =
            BookUiState(
                loaded = true,
                detail = detail,
                annotations = listOf(clip),
                description = simpleHtmlToText(detail.book.description),
                primaryAction = BookPrimaryAction.Listen,
            )
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                BookScreen(
                    state = state,
                    onBack = {},
                    onRetry = {},
                    onDownload = {},
                    onRead = {},
                    onOpenBook = { opened = it },
                    onListen = { listened = it },
                    onPlayClip = { played -> assertNotNull(played.clipStartSeconds) },
                )
            }
        }
        composeRule.onAllNodesWithText(strings.getString(R.string.book_action_read)).assertCountEquals(0)

        // No chooser in between: Listen opens this audiobook's player.
        composeRule.onNodeWithText(strings.getString(R.string.book_action_listen)).performClick()
        assertEquals(SampleData.MEDITATIONS_ID, listened)

        composeRule
            .onNodeWithText(strings.getString(R.string.book_type_ebook))
            .performScrollTo()
            .performClick()
        assertEquals(SampleData.MIDDLEMARCH_ID, opened)

        composeRule
            .onNodeWithText(strings.getString(R.string.player_clip_play))
            .performScrollTo()
            .performClick()
    }

    @Test
    fun ebookPageWithAnAudiobookEditionOnlyOffersRead() {
        var reads = 0
        var opened: String? = null
        val detail = SampleData.middlemarchDetail
        val state =
            BookUiState(
                loaded = true,
                detail = detail,
                annotations = emptyList(),
                description = simpleHtmlToText(detail.book.description),
                primaryAction = BookPrimaryAction.Read,
            )
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                BookScreen(
                    state = state,
                    onBack = {},
                    onRetry = {},
                    onDownload = {},
                    onRead = { reads++ },
                    onOpenBook = { opened = it },
                )
            }
        }
        composeRule.onAllNodesWithText(strings.getString(R.string.book_action_listen)).assertCountEquals(0)
        composeRule.onAllNodesWithText(strings.getString(R.string.book_action_continue_listening)).assertCountEquals(0)

        composeRule.onNodeWithText(strings.getString(R.string.book_action_read)).performClick()
        assertEquals(1, reads)

        composeRule
            .onNodeWithText(strings.getString(R.string.book_type_audiobook))
            .performScrollTo()
            .performClick()
        assertEquals(SampleData.MIDDLEMARCH_AUDIO_ID, opened)
    }

    @Test
    fun notesPagePlaysClipOnItsOwn() {
        var played: Annotation? = null
        val entry =
            NoteEntry(
                annotation = clip,
                bookTitle = "Meditations",
                author = "Marcus Aurelius",
                topics = listOf(NoteTopic(SampleData.TOPIC_MEMORY, "Memory")),
            )
        val state =
            NotesUiState(
                loaded = true,
                grouping = NotesGrouping.ByBook,
                groups = listOf(NoteGroup(key = SampleData.MEDITATIONS_ID, title = "Meditations", subtitle = null, notes = listOf(entry))),
                totalNotes = 1,
            )
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                NotesPlace(
                    state = state,
                    onQueryChange = {},
                    onGroupingSelect = {},
                    onOpenNote = { _, _ -> },
                    onEditNote = {},
                    onDeleteNote = {},
                    onUndoDelete = {},
                    onEditTextChange = {},
                    onSaveEdit = {},
                    onCancelEdit = {},
                    onClearListFilters = {},
                    onOpenLibrary = {},
                    onRetry = {},
                    onPlayClip = { played = it },
                )
            }
        }
        composeRule.onNodeWithText(strings.getString(R.string.player_clip_play)).performClick()
        assertEquals(clip.id, played?.id)
    }
}
