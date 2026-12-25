package page.nostos.app.screenshots

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.github.takahirom.roborazzi.captureRoboImage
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
import page.nostos.app.ui.reader.EpubReaderActions
import page.nostos.app.ui.reader.EpubReaderOverlay
import page.nostos.app.ui.reader.HighlightPen
import page.nostos.app.ui.reader.PassageDraftState
import page.nostos.app.ui.reader.PassageMark
import page.nostos.app.ui.reader.PixelBounds
import page.nostos.app.ui.reader.ReaderPreferences
import page.nostos.app.ui.reader.RepinUiState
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
class ReaderParityScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var theme by mutableStateOf(ThemeMode.Light)
    private val app: Application = RuntimeEnvironment.getApplication()

    private fun captureBoth(
        name: String,
        interact: (() -> Unit)? = null,
        content: @Composable () -> Unit,
    ) {
        composeRule.setContent {
            TestScreenshotSurface(themeMode = theme) {
                content()
            }
        }
        composeRule.waitForIdle()
        interact?.invoke()
        composeRule.waitForIdle()
        capture(name)
        composeRule.runOnIdle { theme = ThemeMode.Dark }
        composeRule.waitForIdle()
        capture("$name-dark")
    }

    private fun capture(name: String) {
        composeRule.onRoot().captureRoboImage("screenshots/reader-parity-$name.png")
    }

    private fun pdfState(showNotes: Boolean = false): PdfReaderUiState =
        PdfReaderUiState(
            bookId = "019b6f3e-4444-7000-8000-000000000099",
            title = "Report 911",
            author = "Author",
            pdfPath = "/tmp/report.pdf",
            contentReady = true,
            webReady = true,
            numPages = 10,
            initialPage = 3,
            currentPage = 3,
            showNotes = showNotes,
        )

    private fun epubState(): EpubReaderUiState =
        EpubReaderUiState(
            bookId = SampleData.MOBY_ID,
            loading = false,
            error = false,
            bookTitle = "Moby-Dick",
            bookAuthor = "Herman Melville",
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
                    coverVersion = "c-41082fb4",
                    durationSeconds = 3600.0,
                    positionSeconds = 400.0,
                    isPlaying = true,
                    playbackRate = 1.25f,
                    chapters =
                        listOf(
                            AudioChapter("Book one", 0.0, 600.0),
                            AudioChapter("Book two", 600.0, 1200.0),
                        ),
                    currentChapterIndex = 0,
                    skipBackwardSeconds = 30,
                    skipForwardSeconds = 30,
                ),
            topics = SampleData.topics,
        )

    @Test
    fun pdfViewSettingsSheet() {
        theme = ThemeMode.Light
        captureBoth("pdf-view-settings") {
            PdfReaderScreen(
                state =
                    pdfState().copy(
                        showViewSettings = true,
                        darkReading = true,
                        zoom = PdfZoom.Percent(125),
                        rotation = 90,
                        pageInverted = true,
                    ),
                webViewSupported = true,
                actions = PdfReaderActions(),
            )
        }
    }

    @Test
    fun pdfPassageSheet() {
        theme = ThemeMode.Light
        val draft =
            PassageDraftState(
                format = PassageMark.FORMAT_PDF,
                anchorKind = "pdf_page",
                start = "3",
                end = "7",
                title = "Pages 3–7",
                opening = "Opening words of the marked passage.",
                closing = "Pages 3–7",
                selectedText = "Opening words of the marked passage.",
                note = "Why keep this passage",
                selectedTopicIds = setOf(SampleData.TOPIC_ATTENTION),
            )
        captureBoth("pdf-passage-sheet") {
            PdfReaderScreen(
                state =
                    pdfState().copy(
                        passageMark = PassageMark(PassageMark.FORMAT_PDF, "3", "3"),
                        passageDraft = draft,
                    ),
                webViewSupported = true,
                actions = PdfReaderActions(),
            )
        }
    }

    @Test
    fun pdfRepinPill() {
        theme = ThemeMode.Light
        captureBoth("pdf-repin-pill") {
            PdfReaderScreen(
                state =
                    pdfState().copy(
                        repin = RepinUiState(annotationId = "stale", isPassage = true),
                    ),
                webViewSupported = true,
                actions = PdfReaderActions(),
            )
        }
    }

    @Test
    fun epubPassagePill() {
        theme = ThemeMode.Light
        captureBoth("epub-passage-pill") {
            EpubReaderOverlay(
                state =
                    epubState().copy(
                        passageMark =
                            PassageMark(
                                format = PassageMark.FORMAT_EPUB,
                                start = "epubcfi(/6/2!/4/2/1:0)",
                                end = "epubcfi(/6/2!/4/2/1:14)",
                                excerpt = "Call me Ishmael. Some years ago, never mind how long precisely.",
                                label = "Loomings",
                            ),
                    ),
                actions = EpubReaderActions(),
            )
        }
    }

    @Test
    fun epubSelectionPassageBar() {
        theme = ThemeMode.Light
        val selection =
            ReaderSelection(
                cfi = "epubcfi(/6/2!/4/2,/1:0,/1:14)",
                text = "Call me Ishmael.",
                before = "Chapter 1. Loomings. ",
                after = " Some years ago",
                rect = PixelBounds(left = 28f, top = 220f, right = 332f, bottom = 420f),
                chapterHref = "ch1.xhtml",
                chapterTitle = "Loomings",
                passageTitle = "Chapter 1",
            )
        captureBoth("epub-selection-passage") {
            EpubReaderOverlay(
                state =
                    epubState().copy(
                        selection = selection,
                        selectionPen = HighlightPen.Amber,
                        passageMark = PassageMark(PassageMark.FORMAT_EPUB, "epubcfi(/6/2!/4/2/1:0)", "epubcfi(/6/2!/4/2/1:14)"),
                    ),
                actions = EpubReaderActions(),
            )
        }
    }

    @Test
    fun audioNoteEditor() {
        theme = ThemeMode.Light
        captureBoth("audio-note-editor") {
            AudioPlayerScreen(
                state =
                    playerState().copy(
                        noteDraft =
                            AudioNoteDraft(
                                timeSeconds = 400.0,
                                content = "Remember this on the morning train.",
                                selectedTopicIds = setOf(SampleData.TOPIC_MEMORY),
                            ),
                    ),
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

    @Test
    fun audioTimeEdit() {
        theme = ThemeMode.Light
        captureBoth("audio-time-edit") {
            AudioPlayerScreen(
                state = playerState().copy(timeEdit = AudioTimeEdit(text = "1:30")),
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

    private fun audioNote(
        id: String,
        content: String,
        timestamp: String,
        placed: PlacedState = PlacedState.Placed,
    ): Annotation =
        Annotation(
            id = id,
            bookId = SampleData.MEDITATIONS_ID,
            kind = AnnotationKind.Note,
            selectedText = null,
            content = content,
            highlightColour = null,
            cfiRange = timestamp,
            sourceAnchorKind = if (placed == PlacedState.Placed) "audio_timestamp" else "unknown",
            sourceAnchorValue = timestamp,
            contextBefore = null,
            contextAfter = null,
            passageTitle = null,
            passageEnd = null,
            topicIds = listOf(SampleData.TOPIC_MEMORY),
            placedState = placed,
            createdAtMillis = SampleData.NOVEMBER_3,
            updatedAtMillis = SampleData.NOVEMBER_3,
            deletedAtMillis = null,
        )

    @Test
    fun audioClipsAndNotesList() {
        theme = ThemeMode.Light
        val notes =
            listOf(
                audioNote("note-1", "Remember this on the morning train.", "400"),
                audioNote("note-2", "A stale note that needs a new place.", "900", PlacedState.NotPlaced),
            )
        captureBoth(
            "audio-clips-notes",
            interact = {
                composeRule
                    .onNodeWithContentDescription(app.getString(R.string.player_clips_title))
                    .performScrollTo()
                    .performClick()
            },
        ) {
            AudioPlayerScreen(
                state = playerState().copy(annotations = notes),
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
}
