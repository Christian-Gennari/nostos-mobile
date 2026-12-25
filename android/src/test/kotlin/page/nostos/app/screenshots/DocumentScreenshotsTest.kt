package page.nostos.app.screenshots

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import page.nostos.app.testing.TestScreenshotSurface
import page.nostos.app.ui.screens.document.DocumentScreen
import page.nostos.app.ui.screens.document.DocumentUiState
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.shared.repository.AnnotationKind
import page.nostos.shared.repository.LibraryWriteFailure
import page.nostos.shared.repository.LibraryWriteKind
import page.nostos.shared.repository.Writing
import page.nostos.shared.repository.WritingKeptNote
import page.nostos.shared.repository.WritingType

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class DocumentScreenshotsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var theme by mutableStateOf(ThemeMode.Light)
    private var fontScale by mutableFloatStateOf(1f)
    private var state by mutableStateOf(DocumentUiState(loaded = true))

    private val bookId = "019b6f3e-4444-7000-8000-000000000001"
    private val noteId = "019b6f3e-4444-7000-8000-0000000000aa"
    private val writingId = "019b6f3e-4444-7000-8000-000000000071"

    private val html =
        """
        <h1>First Draft</h1>
        <p>An essay about attention with <strong>a bold phrase</strong> and a citation <a href="nostos:cite/$bookId?p=4&amp;as=quote&amp;src=$noteId">(Plato, p. 4)</a>.</p>
        <h2>Notes</h2>
        <ul><li>First point</li><li>Second point</li></ul>
        <blockquote><p>A quoted line from the book.</p></blockquote>
        <table><tr><th>Name</th><th>Note</th></tr><tr><td>Plato</td><td>Phaedrus</td></tr></table>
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

    private fun contentState() =
        DocumentUiState(
            loaded = true,
            writing = writing(),
            notes = listOf(keptNote()),
        )

    private fun setContent() {
        composeRule.setContent {
            TestScreenshotSurface(themeMode = theme, fontScale = fontScale) {
                DocumentScreen(
                    state = state,
                    onBack = {},
                    onRetry = {},
                    onRemoveNote = {},
                    onDismissFailure = {},
                    onOpenNote = {},
                    onOpenCitation = {},
                    onOpenLink = {},
                    onContinueInWeb = {},
                )
            }
        }
    }

    private fun capture(
        name: String,
        next: DocumentUiState,
        themeMode: ThemeMode,
        scale: Float = 1f,
    ) {
        composeRule.runOnIdle {
            state = next
            theme = themeMode
            fontScale = scale
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("screenshots/$name")
    }

    @Test
    fun documentReadingStates() {
        setContent()
        capture("document-reading-light.png", contentState(), ThemeMode.Light)
        capture("document-reading-dark.png", contentState(), ThemeMode.Dark)
        capture("document-reading-200-light.png", contentState(), ThemeMode.Light, scale = 2f)

        val unavailable =
            DocumentUiState(
                loaded = true,
                writing = writing(content = null),
                contentUnavailable = true,
            )
        capture("document-unavailable-dark.png", unavailable, ThemeMode.Dark)

        capture("document-not-found-light.png", DocumentUiState(loaded = true, writing = null), ThemeMode.Light)

        val failed =
            DocumentUiState(
                loaded = true,
                writing = writing(),
                failures =
                    listOf(
                        LibraryWriteFailure(
                            kind = LibraryWriteKind.Writing,
                            entityId = "$writingId/$noteId",
                            status = 404,
                            message = "writing not found",
                            failedAtMillis = 10,
                        ),
                    ),
                notes = emptyList(),
            )
        capture("document-failure-dark.png", failed, ThemeMode.Dark)
    }
}
