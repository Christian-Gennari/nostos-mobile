package page.nostos.app.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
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
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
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
import page.nostos.app.player.chapterMarks
import page.nostos.app.testing.SampleData
import page.nostos.app.testing.TestScreenshotSurface
import page.nostos.app.ui.reader.SwitchEditionOutcome
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.shared.repository.Annotation
import page.nostos.shared.repository.AnnotationKind
import page.nostos.shared.repository.AudioChapter
import page.nostos.shared.repository.AudioPlaybackMath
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
    fun switchingToTheEbookSaysItIsFindingThePlaceUntilTheBookOpens() {
        val opened = CompletableDeferred<Unit>()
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
                    onSleepTimerSelect = {},
                    onSleepAtChapterEnd = {},
                    onPlayClip = {},
                    onEditClip = { _, _, _, _, _ -> },
                    onContinueReading = { opened.await() },
                )
            }
        }
        composeRule.onNodeWithTag("player-read-book").performClick()
        composeRule.onNodeWithTag("player-switch-ebook").performClick()
        composeRule.onNodeWithText(strings.getString(R.string.switch_edition_finding_place)).assertIsDisplayed()

        opened.complete(Unit)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("player-read-sheet").assertDoesNotExist()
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
        composeRule.onNodeWithTag("playback-speed-faster").performClick()
        assertEquals(1.3f, speed)
        composeRule.onNodeWithTag("playback-speed-slower").performClick()
        assertEquals(1.2f, speed)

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

    private fun showPlayer(
        onSeek: (Double) -> Unit,
        current: () -> AudioPlayerUiState,
    ) = composeRule.setContent {
        TestScreenshotSurface(ThemeMode.Dark) {
            AudioPlayerScreen(
                state = current(),
                onBack = {},
                onRetry = {},
                onTogglePlay = {},
                onSeek = onSeek,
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

    private fun clock(time: String) = composeRule.onNodeWithContentDescription(strings.getString(R.string.player_time_jump, time))

    @Test
    fun draggingTheProgressBarSeeksToWhereTheFingerLetsGo() {
        val seeks = mutableListOf<Double>()
        var state by mutableStateOf(state())
        showPlayer(onSeek = { seeks += it }) { state }
        val bar = composeRule.onNodeWithTag("player-scrubber")

        fun shown() =
            bar
                .fetchSemanticsNode()
                .config[SemanticsProperties.ProgressBarRangeInfo]
                .current
                .toDouble()

        bar.performTouchInput {
            down(Offset(width * 0.11f, centerY))
            moveTo(Offset(width * 0.3f, centerY))
            moveTo(Offset(width * 0.5f, centerY))
        }
        composeRule.onNodeWithTag("player-scrub-bubble").assertExists()
        val forward = shown()
        // The bar starts to follow after the system's touch slop, so it trails the finger a little.
        assertTrue("dragged to $forward", forward in 1500.0..1800.0)
        clock(AudioPlaybackMath.formatTime(forward)).assertExists()
        // The book plays on under the finger without pulling the bar back.
        state = state.copy(player = state.player.copy(positionSeconds = 401.0))
        composeRule.waitForIdle()
        assertEquals(forward, shown(), 0.001)
        assertEquals(emptyList<Double>(), seeks)

        bar.performTouchInput { up() }
        composeRule.onNodeWithTag("player-scrub-bubble").assertDoesNotExist()
        assertEquals(1, seeks.size)
        assertEquals(forward, seeks.single(), 0.001)
        // Until the player answers, the bar stays where it was let go.
        assertEquals(forward, shown(), 0.001)

        state = state.copy(player = state.player.copy(positionSeconds = 1801.0))
        composeRule.waitForIdle()
        clock("30:01").assertExists()

        bar.performTouchInput {
            down(Offset(width * 0.5f, centerY))
            moveTo(Offset(width * 0.4f, centerY))
            moveTo(Offset(width * 0.25f, centerY))
            up()
        }
        assertEquals(2, seeks.size)
        assertTrue("dragged back to ${seeks.last()}", seeks.last() in 800.0..1200.0)
    }

    @Test
    fun tappingTheProgressBarSeeksThere() {
        val seeks = mutableListOf<Double>()
        showPlayer(onSeek = { seeks += it }) { state() }
        composeRule.onNodeWithTag("player-scrubber").performTouchInput { click(center) }
        assertEquals(1, seeks.size)
        assertEquals(1800.0, seeks.single(), 5.0)
    }

    @Test
    fun screenReadersHearTheTimeAndCanMoveTheProgressBar() {
        val seeks = mutableListOf<Double>()
        showPlayer(onSeek = { seeks += it }) { state() }
        composeRule
            .onNodeWithTag("player-scrubber")
            .assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.StateDescription,
                    strings.getString(R.string.player_progress_state, "6:40", "1:00:00") + ", Book one",
                ),
            ).performSemanticsAction(SemanticsActions.SetProgress) { it(900f) }
        assertEquals(listOf(900.0), seeks)
    }

    @Test
    fun chapterMarksSkipTheStartAndLeaveACrowdedBarPlain() {
        val chapters = state().player.chapters
        assertEquals(listOf(600f / 3600f), chapterMarks(chapters, 3600.0, maxMarks = 40))
        assertEquals(emptyList<Float>(), chapterMarks(chapters, 3600.0, maxMarks = 1))
        assertEquals(emptyList<Float>(), chapterMarks(chapters, 0.0, maxMarks = 40))
    }
}
