package page.nostos.app.ui.reader

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import page.nostos.app.R
import page.nostos.app.player.AudioNoteDraft
import page.nostos.app.player.AudioPlayerScreen
import page.nostos.app.player.AudioPlayerUiState
import page.nostos.app.player.AudioTimeEdit
import page.nostos.app.player.PlayerUiState
import page.nostos.app.testing.SampleData
import page.nostos.app.testing.TestScreenshotSurface
import page.nostos.app.ui.reader.epub.EpubReaderUiState
import page.nostos.app.ui.reader.epub.EpubStartPosition
import page.nostos.app.ui.reader.epub.ReaderSelection
import page.nostos.app.ui.reader.pdf.PdfReaderActions
import page.nostos.app.ui.reader.pdf.PdfReaderScreen
import page.nostos.app.ui.reader.pdf.PdfReaderUiState
import page.nostos.app.ui.reader.pdf.PdfZoom
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.shared.repository.Annotation
import page.nostos.shared.repository.AnnotationKind
import page.nostos.shared.repository.AudioChapter
import page.nostos.shared.repository.PlacedState

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class ReaderParityAccessibilityTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val strings: Application = RuntimeEnvironment.getApplication()

    private fun assertButtonRoles() {
        composeRule
            .onAllNodes(
                hasClickAction() and
                    SemanticsMatcher.keyNotDefined(SemanticsProperties.Role) and
                    SemanticsMatcher.keyNotDefined(SemanticsProperties.EditableText),
            ).assertCountEquals(0)
    }

    private fun assertLargeTargets(label: String) {
        val nodes =
            composeRule
                .onAllNodes(
                    hasClickAction() and
                        SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button) and
                        SemanticsMatcher.keyNotDefined(SemanticsProperties.EditableText),
                ).fetchSemanticsNodes()
        assertTrue("$label has clickable controls", nodes.isNotEmpty())
        for (node in nodes) {
            val desc =
                node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
                    ?: node.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }
                    ?: node.id.toString()
            assertTrue("$label '$desc' width ${node.size.width}dp is below 48dp", node.size.width >= 48)
            assertTrue("$label '$desc' height ${node.size.height}dp is below 48dp", node.size.height >= 48)
        }
    }

    private fun pdfState(): PdfReaderUiState =
        PdfReaderUiState(
            bookId = "019b6f3e-4444-7000-8000-000000000099",
            title = "Report 911",
            pdfPath = "/tmp/report.pdf",
            contentReady = true,
            webReady = true,
            numPages = 10,
            currentPage = 3,
            topics = SampleData.topics,
        )

    private fun epubState(): EpubReaderUiState =
        EpubReaderUiState(
            bookId = SampleData.MOBY_ID,
            loading = false,
            error = false,
            bookTitle = "Moby-Dick",
            localPath = "/books/moby.epub",
            startPosition = EpubStartPosition.Ready("epubcfi(/6/2!/4/2,/1:0)", 8.0),
            preferences = ReaderPreferences(),
            percent = 8.0,
            topics = SampleData.topics,
        )

    private fun playerState(): AudioPlayerUiState =
        AudioPlayerUiState(
            player =
                PlayerUiState(
                    loaded = true,
                    bookId = SampleData.MEDITATIONS_ID,
                    title = "Meditations",
                    author = "Marcus Aurelius",
                    durationSeconds = 3600.0,
                    positionSeconds = 400.0,
                    isPlaying = true,
                    playbackRate = 1.25f,
                    chapters = listOf(AudioChapter("Book one", 0.0, 600.0)),
                    currentChapterIndex = 0,
                    skipBackwardSeconds = 30,
                    skipForwardSeconds = 30,
                ),
            topics = SampleData.topics,
        )

    @Test
    fun pdfViewSettingsAndPassageSheetFitAt200PercentText() {
        var state by
            mutableStateOf(
                pdfState().copy(
                    showViewSettings = true,
                    darkReading = true,
                    zoom = PdfZoom.Percent(125),
                    rotation = 90,
                    pageInverted = true,
                ),
            )
        composeRule.setContent {
            TestScreenshotSurface(themeMode = ThemeMode.Light, fontScale = 2f) {
                PdfReaderScreen(
                    state = state,
                    webViewSupported = true,
                    actions = PdfReaderActions(),
                )
            }
        }
        composeRule.onNodeWithText(strings.getString(R.string.pdf_view_settings_title)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.pdf_settings_reading_mode)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.pdf_settings_rotation)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.pdf_rotate_reset)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.pdf_settings_page_fit)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.pdf_settings_page_colours)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.pdf_page_colour_printed)).performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithContentDescription(strings.getString(R.string.pdf_zoom_in))[1].assertIsDisplayed()
        assertLargeTargets("PDF view settings")

        val draft =
            PassageDraftState(
                format = PassageMark.FORMAT_PDF,
                anchorKind = "pdf_page",
                start = "3",
                end = "7",
                title = "Pages 3–7",
                opening = "Opening words.",
                closing = "Pages 3–7",
                selectedText = "Opening words.",
                note = "Why keep this",
                selectedTopicIds = setOf(SampleData.TOPIC_ATTENTION),
            )
        composeRule.runOnIdle {
            state =
                state.copy(
                    showViewSettings = false,
                    passageDraft = draft,
                )
        }
        composeRule.waitForIdle()
        composeRule
            .onNode(
                hasText(
                    strings.getString(R.string.reader_passage_sheet_title),
                ).and(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)),
            ).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.reader_passage_title_label)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.reader_passage_topics)).performScrollTo().assertIsDisplayed()
        composeRule
            .onNode(hasText(strings.getString(R.string.reader_passage_save)).and(hasClickAction()))
            .performScrollTo()
            .assertIsDisplayed()
        assertLargeTargets("PDF passage sheet")
    }

    @Test
    fun epubSelectionPassageAndRepinPillFitAt200PercentText() {
        val selection =
            ReaderSelection(
                cfi = "epubcfi(/6/2!/4/2,/1:0,/1:14)",
                text = "Call me Ishmael.",
                before = "Chapter 1. Loomings. ",
                after = " Some years ago",
                rect = PixelBounds(left = 40f, top = 300f, right = 320f, bottom = 340f),
                chapterHref = "ch1.xhtml",
                chapterTitle = "Loomings",
                passageTitle = "Chapter 1",
            )
        var state by
            mutableStateOf(
                epubState().copy(
                    selection = selection,
                    selectionPen = HighlightPen.Amber,
                    passageMark =
                        PassageMark(
                            PassageMark.FORMAT_EPUB,
                            "epubcfi(/6/2!/4/2/1:0)",
                            "epubcfi(/6/2!/4/2/1:14)",
                        ),
                ),
            )
        composeRule.setContent {
            TestScreenshotSurface(themeMode = ThemeMode.Dark, fontScale = 2f) {
                EpubReaderOverlay(state = state, actions = EpubReaderActions())
            }
        }
        composeRule.onNodeWithText(strings.getString(R.string.reader_action_save_passage)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.reader_action_complete_passage)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.reader_action_mark_passage)).assertDoesNotExist()
        composeRule.onNodeWithText(strings.getString(R.string.reader_action_add_note)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.reader_action_ask)).assertIsDisplayed()
        assertButtonRoles()
        assertLargeTargets("EPUB selection passage bar")

        composeRule.runOnIdle {
            state =
                state.copy(
                    selection = null,
                    passageMark = null,
                    repin = RepinUiState(annotationId = "stale", isPassage = true, failed = true),
                )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(strings.getString(R.string.reader_repin_passage)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.reader_repin_failed)).assertIsDisplayed()
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.reader_repin_cancel))
            .assertIsDisplayed()
        assertButtonRoles()
        assertLargeTargets("EPUB repin pill")
    }

    @Test
    fun audioNoteEditorClockAndClipsFitAt200PercentText() {
        var state by
            mutableStateOf(
                playerState().copy(
                    noteDraft =
                        AudioNoteDraft(
                            timeSeconds = 400.0,
                            content = "Remember this on the morning train.",
                            selectedTopicIds = setOf(SampleData.TOPIC_MEMORY),
                        ),
                ),
            )
        composeRule.setContent {
            TestScreenshotSurface(themeMode = ThemeMode.Dark, fontScale = 2f) {
                AudioPlayerScreen(
                    state = state,
                    onBack = {},
                    onRetry = {},
                    onTogglePlay = {},
                    onSeek = {},
                    onSkipBackward = {},
                    onSkipForward = {},
                    onPreviousChapter = {},
                    onNextChapter = {},
                    onChapterSelect = {},
                    onSpeedSelect = {},
                    onSkipBackwardSecondsSelect = {},
                    onSkipForwardSecondsSelect = {},
                    onSleepTimerSelect = {},
                    onSleepAtChapterEnd = {},
                    onSaveClip = {},
                    onPlayClip = {},
                    onEditClip = { _, _, _, _, _ -> },
                    onContinueReading = {},
                )
            }
        }
        composeRule
            .onNodeWithText(strings.getString(R.string.player_note_new_title, "6:40"))
            .assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.player_note_label)).assertIsDisplayed()
        composeRule.onNodeWithText("Memory").performScrollTo().assertIsDisplayed()
        composeRule
            .onNode(hasText(strings.getString(R.string.action_save)).and(hasClickAction()))
            .performScrollTo()
            .assertIsDisplayed()
        assertLargeTargets("Audio note editor")

        composeRule.runOnIdle {
            state =
                state.copy(
                    noteDraft = null,
                    timeEdit = AudioTimeEdit(text = "nope", error = true),
                )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(strings.getString(R.string.player_time_edit_error)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.player_time_go)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.action_cancel)).assertIsDisplayed()
        assertLargeTargets("Audio clock editor")

        val stale =
            Annotation(
                id = "stale-audio",
                bookId = SampleData.MEDITATIONS_ID,
                kind = AnnotationKind.Note,
                selectedText = null,
                content = "A stale note",
                highlightColour = null,
                cfiRange = null,
                sourceAnchorKind = "unknown",
                sourceAnchorValue = null,
                contextBefore = null,
                contextAfter = null,
                passageTitle = null,
                passageEnd = null,
                topicIds = listOf(SampleData.TOPIC_MEMORY),
                placedState = PlacedState.NotPlaced,
                createdAtMillis = 1L,
                updatedAtMillis = 1L,
                deletedAtMillis = null,
            )
        composeRule.runOnIdle {
            state =
                state.copy(
                    timeEdit = null,
                    annotations = listOf(stale),
                )
        }
        composeRule.waitForIdle()
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.player_clips_title))
            .performScrollTo()
            .assertIsDisplayed()
    }
}
