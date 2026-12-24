package page.nostos.app.screenshots

import android.app.Application
import androidx.compose.runtime.getValue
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
import page.nostos.app.player.AudioPlayerScreen
import page.nostos.app.player.AudioPlayerUiState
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
                        onSkipBackwardSecondsSelect = {},
                        onSkipForwardSecondsSelect = {},
                        onSleepTimerSelect = {},
                        onSleepAtChapterEnd = {},
                        onSaveClip = {},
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
                        onHandoff = {},
                        onPlayClip = {},
                    )
                }
            }
        }
        capture("player-light.png", ThemeMode.Light, true)
        capture("player-paper.png", ThemeMode.Sepia, true)
        capture("player-dark.png", ThemeMode.Dark, true)
        capture("book-listen-light.png", ThemeMode.Light, false)
        capture("book-listen-dark.png", ThemeMode.Dark, false)
    }
}
