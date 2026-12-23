package page.nostos.app.ui

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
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
import page.nostos.app.player.AudioPlayerScreen
import page.nostos.app.player.AudioPlayerUiState
import page.nostos.app.player.PlayerUiState
import page.nostos.app.testing.SampleData
import page.nostos.app.testing.TestScreenshotSurface
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.shared.repository.Annotation
import page.nostos.shared.repository.AnnotationKind
import page.nostos.shared.repository.AudioChapter
import page.nostos.shared.repository.BookSummary
import page.nostos.shared.repository.BookType
import page.nostos.shared.repository.ReadingStatus

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class AudioPlayerScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val strings = RuntimeEnvironment.getApplication()

    private val clip =
        Annotation(
            id = "019b6f3e-7777-7000-8000-000000000099",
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
            placedState = page.nostos.shared.repository.PlacedState.Placed,
            createdAtMillis = SampleData.NOVEMBER_3,
            updatedAtMillis = SampleData.NOVEMBER_3,
            deletedAtMillis = null,
        )

    private val ebookEdition =
        BookSummary(
            id = SampleData.MIDDLEMARCH_ID,
            workId = SampleData.MIDDLEMARCH_WORK,
            type = BookType.Ebook,
            title = "Middlemarch",
            author = "George Eliot",
            series = null,
            coverVersion = null,
            hasFile = true,
            downloaded = false,
            readingStatus = ReadingStatus.Reading,
            progressPercent = 45.0,
            location = null,
            lastReadAtMillis = SampleData.NOVEMBER_3,
            favourite = false,
            rating = 4,
            format = "epub",
        )

    private fun state(): AudioPlayerUiState =
        AudioPlayerUiState(
            player =
                PlayerUiState(
                    loaded = true,
                    bookId = SampleData.MEDITATIONS_ID,
                    title = "Meditations",
                    author = "Marcus Aurelius",
                    coverVersion = null,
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
            annotations = listOf(clip),
            topics = SampleData.topics,
            ebookEdition = ebookEdition,
        )

    @Test
    fun playerShowsBookChaptersControlsAndSavesClip() {
        var toggles = 0
        var saves = 0
        var handoffs = 0
        var playedClips = 0
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Paper) {
                AudioPlayerScreen(
                    state = state(),
                    onBack = {},
                    onRetry = {},
                    onTogglePlay = { toggles += 1 },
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
                    onSaveClip = { saves += 1 },
                    onPlayClip = { playedClips += 1 },
                    onEditClip = { _, _, _, _, _ -> },
                    onContinueReading = { handoffs += 1 },
                )
            }
        }
        composeRule.onNodeWithText(strings.getString(R.string.player_title)).assertDoesNotExist()
        composeRule.onNodeWithText("Meditations").assertIsDisplayed()
        composeRule.onNodeWithText("Book one").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Book two").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithContentDescription(strings.getString(R.string.player_pause)).performClick()
        assertEquals(1, toggles)

        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.player_save_clip_30s))
            .performScrollTo()
            .performClick()
        assertEquals(1, saves)

        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.book_action_continue_reading))
            .performScrollTo()
            .performClick()
        assertEquals(1, handoffs)

        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.player_clips_title))
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(strings.getString(R.string.player_clip_play)).performClick()
        assertEquals(1, playedClips)
    }

    @Test
    fun playerSpeedSleepAndClipEditingSheetsWork() {
        var speed = 0f
        var sleepEndChapter = 0
        var editedStart = 0.0
        var editedEnd = 0.0
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Dark) {
                AudioPlayerScreen(
                    state = state(),
                    onBack = {},
                    onRetry = {},
                    onTogglePlay = {},
                    onSeek = {},
                    onSkipBackward = {},
                    onSkipForward = {},
                    onPreviousChapter = {},
                    onNextChapter = {},
                    onChapterSelect = {},
                    onSpeedSelect = { speed = it },
                    onSkipBackwardSecondsSelect = {},
                    onSkipForwardSecondsSelect = {},
                    onSleepTimerSelect = {},
                    onSleepAtChapterEnd = { sleepEndChapter += 1 },
                    onSaveClip = {},
                    onPlayClip = {},
                    onEditClip = { _, start, end, _, _ ->
                        editedStart = start
                        editedEnd = end
                    },
                    onContinueReading = {},
                )
            }
        }
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.player_speed_title))
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(strings.getString(R.string.player_speed_option, "1.5")).performClick()
        assertEquals(1.5f, speed)

        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.player_sleep_timer_title))
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(strings.getString(R.string.player_sleep_end_chapter)).performClick()
        assertEquals(1, sleepEndChapter)

        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.player_clips_title))
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(strings.getString(R.string.player_clip_edit)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(strings.getString(R.string.action_save)).performClick()
        assertEquals(390.0, editedStart, 0.001)
        assertEquals(420.0, editedEnd, 0.001)
    }
}
