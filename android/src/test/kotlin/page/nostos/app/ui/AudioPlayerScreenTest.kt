package page.nostos.app.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import org.junit.Assert.assertEquals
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
import page.nostos.app.ui.reader.SwitchEditionOutcome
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
    fun playerShowsBookChaptersControlsAndOpensNoteAndNotesSheet() {
        var toggles = 0
        var openedNotes = 0
        var handoffs = 0
        var playedClips = 0
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Sepia) {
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
                    onPlayClip = { playedClips += 1 },
                    onEditClip = { _, _, _, _, _ -> },
                    onContinueReading = { handoffs += 1 },
                    onOpenNote = { openedNotes += 1 },
                )
            }
        }
        composeRule.onNodeWithText(strings.getString(R.string.player_title)).assertDoesNotExist()
        composeRule.onNodeWithText("Meditations").assertIsDisplayed()
        composeRule.onAllNodesWithText("Book one").onFirst().assertIsDisplayed()
        composeRule
            .onAllNodesWithText("Book one")
            .onLast()
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Book two").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithContentDescription(strings.getString(R.string.player_pause)).performClick()
        assertEquals(1, toggles)

        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.player_add_note_at, "6:40"))
            .performScrollTo()
            .performClick()
        assertEquals(1, openedNotes)

        composeRule
            .onNodeWithTag("player-read-book")
            .performClick()
        composeRule
            .onNodeWithTag("player-switch-ebook")
            .performClick()
        assertEquals(1, handoffs)

        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.player_clips_title))
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(strings.getString(R.string.player_clip_play)).performClick()
        assertEquals(1, playedClips)
    }

    @Test
    fun playerTopBarReadButtonOpensReadChooserSheetWithNoDuplicateInMoreMenu() {
        var readAlong = 0
        var switchedTo: String? = null
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                AudioPlayerScreen(
                    state = state().copy(editions = listOf(ebookEdition), ebookEdition = ebookEdition),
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
                    onPlayClip = {},
                    onEditClip = { _, _, _, _, _ -> },
                    onContinueReading = { switchedTo = it },
                    onOpenPairedEbook = { readAlong++ },
                )
            }
        }
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.player_more_actions))
            .assertDoesNotExist()
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.player_open_paired_ebook))
            .assertIsDisplayed()
            .performClick()
        composeRule.onNodeWithTag("player-read-sheet").assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.player_read_sheet_title)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.player_read_along_title)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.player_switch_ebook_title)).assertIsDisplayed()
        composeRule.onNodeWithTag("player-read-along").performClick()
        assertEquals(1, readAlong)

        composeRule.onNodeWithTag("player-read-book").performClick()
        composeRule.onNodeWithTag("player-switch-ebook").performClick()
        assertEquals(SampleData.MIDDLEMARCH_ID, switchedTo)
    }

    @Test
    fun playerMenuOffersContinueInAnotherAudiobookEditionAndItsDeclineOpensWhereLeft() {
        val otherAudio =
            BookSummary(
                id = "audio-edition-2",
                workId = SampleData.meditationsDetail.book.workId,
                type = BookType.Audiobook,
                title = "Meditations",
                author = "Marcus Aurelius",
                series = null,
                coverVersion = null,
                hasFile = true,
                downloaded = false,
                readingStatus = ReadingStatus.Unread,
                progressPercent = 20.0,
                location = null,
                lastReadAtMillis = null,
                favourite = false,
                rating = 0,
                format = "audiobook",
                edition = "Abridged",
            )
        var chosen: String? = null
        var openedWhereLeft: String? = null
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                AudioPlayerScreen(
                    state = state().copy(editions = listOf(ebookEdition, otherAudio)),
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
                    onPlayClip = {},
                    onEditClip = { _, _, _, _, _ -> },
                    onContinueReading = {},
                    onChooseEdition = { targetId ->
                        chosen = targetId
                        SwitchEditionOutcome.PlaceNotFound
                    },
                    onOpenEditionWhereLeft = { targetId -> openedWhereLeft = targetId },
                )
            }
        }
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.player_more_actions))
            .performClick()
        composeRule.onNodeWithText(strings.getString(R.string.reader_more_switch_audio_hint)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.switch_edition_title)).performClick()
        composeRule.onNodeWithText(strings.getString(R.string.switch_edition_title)).assertIsDisplayed()
        composeRule.onNodeWithTag("switch-edition-audiobook").performClick()
        composeRule.waitUntil(timeoutMillis = 2_000) {
            composeRule
                .onAllNodesWithText(strings.getString(R.string.switch_edition_declined_exact))
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        assertEquals("audio-edition-2", chosen)
        composeRule.onNodeWithText(strings.getString(R.string.switch_edition_open_where_left)).performClick()
        composeRule.waitForIdle()
        assertEquals("audio-edition-2", openedWhereLeft)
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
        composeRule
            .onNodeWithContentDescription(
                strings.getString(
                    R.string.player_clip_actions,
                    strings.getString(R.string.player_clip_range, "6:30", "7:00"),
                ),
            ).performClick()
        composeRule.onNodeWithText(strings.getString(R.string.player_clip_edit)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(strings.getString(R.string.action_save)).performClick()
        assertEquals(390.0, editedStart, 0.001)
        assertEquals(420.0, editedEnd, 0.001)
    }

    @Test
    fun tappingTheClockOpensTimeEditingAndShowsValidationError() {
        var started = 0
        var changed = ""
        var confirmed = 0
        var cancelled = 0
        var state by
            mutableStateOf(
                state().copy(
                    timeEdit = AudioTimeEdit(text = "6:40"),
                ),
            )
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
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
                    onPlayClip = {},
                    onEditClip = { _, _, _, _, _ -> },
                    onContinueReading = {},
                    onStartTimeEdit = { started += 1 },
                    onTimeEditChange = {
                        changed = it
                        state = state.copy(timeEdit = state.timeEdit?.copy(text = it, error = false))
                    },
                    onConfirmTimeEdit = { confirmed += 1 },
                    onCancelTimeEdit = { cancelled += 1 },
                )
            }
        }
        composeRule
            .onNodeWithText(strings.getString(R.string.player_time_edit_label))
            .assertIsDisplayed()
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.player_time_jump, "6:40"))
            .assertDoesNotExist()
        composeRule.onNode(hasSetTextAction()).performTextReplacement("1:30")
        assertEquals("1:30", changed)
        composeRule.onNodeWithText(strings.getString(R.string.player_time_go)).performClick()
        composeRule.onNodeWithText(strings.getString(R.string.action_cancel)).performClick()
        assertEquals(1, confirmed)
        assertEquals(1, cancelled)
        assertEquals(0, started)

        state =
            state.copy(
                timeEdit = AudioTimeEdit(text = "nope", error = true),
            )
        composeRule.waitForIdle()
        composeRule
            .onNodeWithText(strings.getString(R.string.player_time_edit_error))
            .assertIsDisplayed()
    }

    @Test
    fun tappingThePlaybackTimeStartsTheClockEditor() {
        var started = 0
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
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
                    onSpeedSelect = {},
                    onSkipBackwardSecondsSelect = {},
                    onSkipForwardSecondsSelect = {},
                    onSleepTimerSelect = {},
                    onSleepAtChapterEnd = {},
                    onPlayClip = {},
                    onEditClip = { _, _, _, _, _ -> },
                    onContinueReading = {},
                    onStartTimeEdit = { started += 1 },
                )
            }
        }
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.player_time_jump, "6:40"))
            .assertIsDisplayed()
            .performClick()
        assertEquals(1, started)
    }

    @Test
    fun addNoteActionOpensTheNoteEditorWithTopicsAndSaves() {
        var opened = 0
        var content = ""
        var toggled = ""
        var saved = 0
        var dismissed = 0
        var state by
            mutableStateOf(
                state().copy(
                    noteDraft =
                        AudioNoteDraft(
                            timeSeconds = 400.0,
                            content = "Remember this",
                            selectedTopicIds = setOf(SampleData.TOPIC_MEMORY),
                        ),
                ),
            )
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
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
                    onPlayClip = {},
                    onEditClip = { _, _, _, _, _ -> },
                    onContinueReading = {},
                    onOpenNote = { opened += 1 },
                    onNoteContentChange = { content = it },
                    onToggleNoteTopic = { toggled = it },
                    onSaveNote = { saved += 1 },
                    onDismissNote = { dismissed += 1 },
                )
            }
        }
        composeRule
            .onNodeWithText(strings.getString(R.string.player_note_new_title, "6:40"))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Memory").assertIsDisplayed()
        composeRule.onNodeWithText("Attention").performClick()
        assertEquals(SampleData.TOPIC_ATTENTION, toggled)
        composeRule.onNode(hasSetTextAction()).performTextReplacement("A new thought")
        assertEquals("A new thought", content)
        composeRule.onNodeWithText(strings.getString(R.string.action_save)).performClick()
        composeRule.onNodeWithContentDescription(strings.getString(R.string.reader_close)).performClick()
        assertEquals(1, saved)
        assertEquals(1, dismissed)

        state = state.copy(noteDraft = state.noteDraft?.copy(failed = true))
        composeRule.waitForIdle()
        composeRule
            .onNodeWithText(strings.getString(R.string.player_note_save_failed))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(strings.getString(R.string.reader_close)).performClick()
        assertEquals(2, dismissed)
        assertEquals(0, opened)
    }

    @Test
    fun staleClipInTheListOffersRepinAtTheCurrentTime() {
        val stale =
            clip.copy(
                id = "stale-audio",
                kind = AnnotationKind.Note,
                placedState = page.nostos.shared.repository.PlacedState.NotPlaced,
                content = "Old note",
                selectedText = null,
                sourceAnchorKind = "unknown",
                sourceAnchorValue = null,
                passageEnd = null,
                clipStartSeconds = null,
                clipEndSeconds = null,
            )
        var repinned: Annotation? = null
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                AudioPlayerScreen(
                    state = state().copy(annotations = listOf(stale)),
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
                    onPlayClip = {},
                    onEditClip = { _, _, _, _, _ -> },
                    onContinueReading = {},
                    onRepin = { repinned = it },
                )
            }
        }
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.player_clips_title))
            .performClick()
        composeRule.waitForIdle()
        composeRule
            .onNodeWithText(strings.getString(R.string.reader_not_placed_description))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Old note").assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.reader_repin_action)).performClick()
        assertEquals("stale-audio", repinned?.id)
    }

    @Test
    fun addNoteActionIsShownWithTheCurrentTimestamp() {
        var opened = 0
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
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
                    onSpeedSelect = {},
                    onSkipBackwardSecondsSelect = {},
                    onSkipForwardSecondsSelect = {},
                    onSleepTimerSelect = {},
                    onSleepAtChapterEnd = {},
                    onPlayClip = {},
                    onEditClip = { _, _, _, _, _ -> },
                    onContinueReading = {},
                    onOpenNote = { opened += 1 },
                )
            }
        }
        composeRule
            .onNodeWithContentDescription(strings.getString(R.string.player_add_note_at, "6:40"))
            .performScrollTo()
            .performClick()
        assertEquals(1, opened)
    }
}
