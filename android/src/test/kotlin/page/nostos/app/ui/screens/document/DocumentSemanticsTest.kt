package page.nostos.app.ui.screens.document

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.shared.repository.AnnotationKind
import page.nostos.shared.repository.LibraryWriteFailure
import page.nostos.shared.repository.LibraryWriteKind
import page.nostos.shared.repository.Writing
import page.nostos.shared.repository.WritingCitation
import page.nostos.shared.repository.WritingKeptNote
import page.nostos.shared.repository.WritingType

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class DocumentSemanticsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val strings = RuntimeEnvironment.getApplication()
    private val bookId = "019b6f3e-4444-7000-8000-000000000001"
    private val noteId = "019b6f3e-4444-7000-8000-0000000000aa"
    private val writingId = "019b6f3e-4444-7000-8000-000000000071"

    private val html =
        """
        <h1>Section one</h1>
        <p>Intro with <strong>bold</strong> words.</p>
        <h2>List</h2>
        <ul><li>One</li><li>Two</li></ul>
        <blockquote><p>Quoted words</p></blockquote>
        <table>
          <tr><th>Name</th><th>Value</th></tr>
          <tr><td>A</td><td>B</td></tr>
        </table>
        <p><a href="nostos:cite/$bookId?p=4&amp;as=quote&amp;src=$noteId">(Plato, p. 4)</a></p>
        <p><a href="https://nostos.test/link">Regular link</a></p>
        <img src="https://nostos.test/diagram.png" alt="Diagram">
        """.trimIndent()

    private fun writing(content: String? = html) =
        Writing(
            id = writingId,
            name = "Essay title",
            type = WritingType.Document,
            parentId = null,
            updatedAt = "2026-12-25T10:00:00Z",
            updatedAtMillis = 1_790_000_000_000L,
            content = content,
            contentUpdatedAt = if (content != null) "2026-12-25T10:00:00Z" else null,
        )

    private fun keptNote() =
        WritingKeptNote(
            writingId = writingId,
            noteId = noteId,
            bookId = bookId,
            bookTitle = "Phaedrus",
            bookAuthor = "Plato",
            content = "The soul is immortal.",
            selectedText = "ever in motion is immortal",
            cfiRange = "epubcfi(/6/12)",
            sourceAnchorKind = "epub_cfi",
            sourceAnchorValue = "epubcfi(/6/12)",
            anchorVerified = true,
            anchorNeedsRepin = false,
            kind = AnnotationKind.Note,
            passageTitle = null,
            passageEnd = null,
            passageWordCount = null,
            createdAtMillis = 10,
            addedAtMillis = 20,
        )

    @Test
    fun readingPageShowsTitleBodyKeptNotesAndContinueAction() {
        var continued = 0
        var openedNote: WritingKeptNote? = null
        var removedNote: String? = null
        var openedCitation: WritingCitation? = null
        var openedLink: String? = null
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                DocumentScreen(
                    state =
                        DocumentUiState(
                            loaded = true,
                            writing = writing(),
                            notes = listOf(keptNote()),
                        ),
                    onBack = {},
                    onRetry = {},
                    onRemoveNote = { removedNote = it },
                    onDismissFailure = {},
                    onOpenNote = { openedNote = it },
                    onOpenCitation = { openedCitation = it },
                    onOpenLink = { openedLink = it },
                    onContinueInWeb = { continued += 1 },
                )
            }
        }
        composeRule.onNodeWithTag("document-title").assertIsDisplayed()
        composeRule
            .onNodeWithContentDescription(
                strings.getString(R.string.documents_continue_in_nostos),
            ).assertIsDisplayed()
            .performClick()
        assertEquals(1, continued)

        composeRule.onNodeWithText("Section one").assertIsDisplayed()
        composeRule.onNodeWithText("Intro with bold words.").assertIsDisplayed()
        composeRule.onNodeWithText("One").assertIsDisplayed()
        composeRule.onNodeWithText("Two").assertIsDisplayed()
        composeRule.onNodeWithText("Quoted words").assertIsDisplayed()
        composeRule.onNodeWithText("Name").assertIsDisplayed()
        composeRule.onNodeWithText("B").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Diagram").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithText("(Plato, p. 4)").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(4, openedCitation?.page)
        assertEquals(noteId, openedCitation?.noteId)

        composeRule.onNodeWithText("Regular link").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals("https://nostos.test/link", openedLink)

        composeRule.onNodeWithTag("document-notes-heading").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("The soul is immortal.").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("document-note-open-$noteId").performScrollTo().performClick()
        composeRule.onNodeWithTag("document-note-menu-$noteId").performScrollTo().performClick()
        composeRule.onNodeWithTag("document-note-remove-$noteId").performClick()
        composeRule.waitForIdle()
        assertEquals(noteId, openedNote?.noteId)
        assertEquals(noteId, removedNote)
    }

    @Test
    fun readingPageStatesShowLoadingUnavailableNotFoundEmptyAndFailures() {
        var state by
            mutableStateOf(
                DocumentUiState(
                    loaded = true,
                    writing = writing(content = null),
                    contentUnavailable = true,
                ),
            )
        var retried = 0
        var dismissed: LibraryWriteFailure? = null
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                DocumentScreen(
                    state = state,
                    onBack = {},
                    onRetry = { retried += 1 },
                    onRemoveNote = {},
                    onDismissFailure = { dismissed = it },
                    onOpenNote = {},
                    onOpenCitation = {},
                    onOpenLink = {},
                    onContinueInWeb = null,
                )
            }
        }
        composeRule.onNodeWithTag("document-unavailable").assertIsDisplayed()
        composeRule.onNodeWithTag("document-retry").performClick()
        assertEquals(1, retried)
        composeRule.onNodeWithTag("document-continue-web").assertDoesNotExist()

        val failure =
            LibraryWriteFailure(
                kind = LibraryWriteKind.Writing,
                entityId = writingId,
                status = 404,
                message = "writing not found",
                failedAtMillis = 10,
            )
        state =
            DocumentUiState(
                loaded = true,
                writing = writing(content = ""),
                failures = listOf(failure),
            )
        composeRule.waitForIdle()
        composeRule.onNodeWithText("writing not found").assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.action_dismiss)).performClick()
        composeRule.onNodeWithTag("document-empty").assertIsDisplayed()
        composeRule.onNodeWithTag("document-notes-empty").assertIsDisplayed()
        composeRule.waitForIdle()
        assertEquals(failure, dismissed)

        state = DocumentUiState(loaded = true, writing = null)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("document-not-found").assertIsDisplayed()

        state = DocumentUiState(loaded = false)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("document-loading").assertIsDisplayed()

        state = DocumentUiState(supported = false, loaded = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("document-title").assertDoesNotExist()
    }
}
