package page.nostos.app.screenshots

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.awaitCancellation
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import page.nostos.app.player.AudioPlayerScreen
import page.nostos.app.player.AudioPlayerUiState
import page.nostos.app.player.MiniPlayerBar
import page.nostos.app.player.PlaybackSpeedSheet
import page.nostos.app.player.PlayerUiState
import page.nostos.app.testing.SampleData
import page.nostos.app.testing.TestScreenshotSurface
import page.nostos.app.ui.screens.book.BookPrimaryAction
import page.nostos.app.ui.screens.book.BookScreen
import page.nostos.app.ui.screens.book.BookUiState
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.app.ui.util.simpleHtmlToText
import page.nostos.shared.repository.Annotation
import page.nostos.shared.repository.AnnotationKind
import page.nostos.shared.repository.AudioChapter
import page.nostos.shared.repository.BookSummary
import page.nostos.shared.repository.BookType
import page.nostos.shared.repository.PlacedState
import page.nostos.shared.repository.ReadingStatus

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class ListenScreensScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var theme by mutableStateOf(ThemeMode.Light)
    private var showPlayer by mutableStateOf(true)

    private val clip =
        Annotation(
            id = "019b6f3e-7777-7000-8000-000000000097",
            bookId = SampleData.MEDITATIONS_ID,
            kind = AnnotationKind.Passage,
            selectedText = null,
            content = "Remember this on the morning train.",
            highlightColour = null,
            cfiRange = null,
            sourceAnchorKind = "audio_clip",
            sourceAnchorValue = "390",
            contextBefore = null,
            contextAfter = null,
            passageTitle = "Clip at 6:30–7:00",
            passageEnd = "420",
            clipStartSeconds = 390.0,
            clipEndSeconds = 420.0,
            topicIds = listOf(SampleData.TOPIC_MEMORY),
            placedState = PlacedState.Placed,
            createdAtMillis = SampleData.NOVEMBER_3,
            updatedAtMillis = SampleData.NOVEMBER_3,
            deletedAtMillis = null,
        )

    private val playerState =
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
                            AudioChapter("Book three", 1200.0, 1800.0),
                        ),
                    currentChapterIndex = 0,
                    skipBackwardSeconds = 30,
                    skipForwardSeconds = 30,
                ),
            annotations = listOf(clip),
            topics = SampleData.topics,
            ebookEdition = null,
        )

    private val bookState: BookUiState
        get() {
            val detail = SampleData.meditationsDetail
            return BookUiState(
                loaded = true,
                detail = detail,
                annotations = listOf(clip),
                topicNames = SampleData.topics.associate { it.id to it.name },
                topicIdsByName = emptyMap(),
                description = simpleHtmlToText(detail.book.description),
                primaryAction = BookPrimaryAction.Listen,
            )
        }

    private fun capture(
        name: String,
        themeMode: ThemeMode,
        player: Boolean,
    ) {
        composeRule.runOnIdle {
            theme = themeMode
            showPlayer = player
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("screenshots/$name")
    }

    @Test
    fun captureListenScreens() {
        composeRule.setContent {
            TestScreenshotSurface(themeMode = theme) {
                if (showPlayer) {
                    AudioPlayerScreen(
                        state = playerState,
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
                        onSleepTimerSelect = {},
                        onSleepAtChapterEnd = {},
                        onPlayClip = {},
                        onEditClip = { _, _, _, _, _ -> },
                        onContinueReading = {},
                    )
                } else {
                    BookScreen(
                        state = bookState,
                        onBack = {},
                        onRetry = {},
                        onDownload = {},
                        onRead = {},
                        onOpenBook = {},
                        onListen = {},
                        onPlayClip = {},
                    )
                }
            }
        }
        capture("player-light.png", ThemeMode.Light, true)
        capture("player-paper.png", ThemeMode.Sepia, true)
        capture("player-dark.png", ThemeMode.Dark, true)
        composeRule.onNodeWithTag("player-scrubber").performTouchInput {
            down(Offset(width * 0.11f, centerY))
            moveTo(Offset(width * 0.3f, centerY))
            moveTo(Offset(width * 0.42f, centerY))
        }
        capture("player-scrub-dark.png", ThemeMode.Dark, true)
        capture("player-scrub-light.png", ThemeMode.Light, true)
        composeRule.onNodeWithTag("player-scrubber").performTouchInput { up() }
        capture("book-listen-light.png", ThemeMode.Light, false)
        capture("book-listen-dark.png", ThemeMode.Dark, false)
    }

    @Test
    fun captureMiniPlayer() {
        var fontScale by mutableStateOf(1f)
        composeRule.setContent {
            TestScreenshotSurface(themeMode = theme, fontScale = fontScale) {
                MiniPlayerBar(state = playerState.player, onOpen = {}, onTogglePlay = {}, onClose = {})
            }
        }
        capture("mini-player-light.png", ThemeMode.Light, true)
        capture("mini-player-dark.png", ThemeMode.Dark, true)
        composeRule.runOnIdle { fontScale = 2f }
        capture("mini-player-200-light.png", ThemeMode.Light, true)
    }

    private val pairedEbook =
        BookSummary(
            id = SampleData.MIDDLEMARCH_ID,
            workId = SampleData.meditationsDetail.book.workId,
            type = BookType.Ebook,
            title = "Meditations",
            author = "Marcus Aurelius",
            series = null,
            coverVersion = null,
            hasFile = true,
            downloaded = true,
            readingStatus = ReadingStatus.Reading,
            progressPercent = 24.0,
            location = null,
            lastReadAtMillis = SampleData.NOVEMBER_3,
            favourite = false,
            rating = 0,
            format = "epub",
        )

    @Test
    fun capturePairedEditionPages() {
        val ebookState =
            BookUiState(
                loaded = true,
                detail = SampleData.middlemarchDetail,
                description = simpleHtmlToText(SampleData.middlemarchDetail.book.description),
                primaryAction = BookPrimaryAction.Read,
                downloaded = true,
            )
        val audioState =
            bookState.copy(detail = SampleData.meditationsDetail.copy(editions = listOf(pairedEbook)))
        var state by mutableStateOf(ebookState)
        composeRule.setContent {
            TestScreenshotSurface(themeMode = theme) {
                BookScreen(state = state, onBack = {}, onRetry = {}, onDownload = {}, onRead = {}, onOpenBook = {})
            }
        }
        for ((name, pageState) in listOf("ebook" to ebookState, "audiobook" to audioState)) {
            composeRule.runOnIdle { state = pageState }
            capture("book-paired-$name-light.png", ThemeMode.Light, false)
            capture("book-paired-$name-dark.png", ThemeMode.Dark, false)
        }
    }

    @Test
    fun captureAudioReadBookSheet() {
        val withEbook = playerState.copy(ebookEdition = pairedEbook, editions = listOf(pairedEbook))
        theme = ThemeMode.Light
        composeRule.setContent {
            TestScreenshotSurface(themeMode = theme) {
                AudioPlayerScreen(
                    state = withEbook,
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
                    onSleepTimerSelect = {},
                    onSleepAtChapterEnd = {},
                    onPlayClip = {},
                    onEditClip = { _, _, _, _, _ -> },
                    onContinueReading = { awaitCancellation() },
                )
            }
        }
        composeRule.onNodeWithTag("player-read-book").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("screenshots/player-read-sheet-light.png")
        composeRule.runOnIdle { theme = ThemeMode.Dark }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("screenshots/player-read-sheet-dark.png")

        composeRule.onNodeWithTag("player-switch-ebook").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("screenshots/player-read-sheet-finding-dark.png")
        composeRule.runOnIdle { theme = ThemeMode.Light }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("screenshots/player-read-sheet-finding-light.png")
    }

    @Test
    @Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", fontScale = 2f, application = Application::class)
    fun captureAudioReadBookSheet200() {
        val withEbook = playerState.copy(ebookEdition = pairedEbook, editions = listOf(pairedEbook))
        theme = ThemeMode.Light
        composeRule.setContent {
            TestScreenshotSurface(themeMode = theme, fontScale = 2f) {
                AudioPlayerScreen(
                    state = withEbook,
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
                    onSleepTimerSelect = {},
                    onSleepAtChapterEnd = {},
                    onPlayClip = {},
                    onEditClip = { _, _, _, _, _ -> },
                    onContinueReading = {},
                )
            }
        }
        composeRule.onNodeWithTag("player-read-book").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("screenshots/player-read-sheet-200-light.png")
    }

    private fun showSpeedSheet(speed: Float) {
        composeRule.setContent {
            TestScreenshotSurface(themeMode = theme) {
                PlaybackSpeedSheet(speed = speed, onSpeedSelect = {}, onDismiss = {})
            }
        }
    }

    private fun captureSpeedSheet(
        name: String,
        themeMode: ThemeMode,
    ) {
        composeRule.runOnIdle { theme = themeMode }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("playback-speed-sheet").captureRoboImage("screenshots/$name")
    }

    @Test
    fun capturePlaybackSpeedSheet() {
        showSpeedSheet(speed = 1.15f)
        captureSpeedSheet("player-speed-sheet-light.png", ThemeMode.Light)
        captureSpeedSheet("player-speed-sheet-dark.png", ThemeMode.Dark)
    }

    @Test
    fun capturePlaybackSpeedSheetLargeText() {
        // The sheet is its own window, so it takes the text size from the system.
        RuntimeEnvironment.setFontScale(2f)
        try {
            showSpeedSheet(speed = 1.25f)
            captureSpeedSheet("player-speed-sheet-200-light.png", ThemeMode.Light)
        } finally {
            RuntimeEnvironment.setFontScale(1f)
        }
    }

    @Test
    @Config(qualifiers = "sv-w320dp-h640dp-mdpi")
    fun capturePlaybackSpeedSheetSmallSwedish() {
        showSpeedSheet(speed = 1.25f)
        captureSpeedSheet("player-speed-sheet-sv-320-dark.png", ThemeMode.Dark)
    }
}
