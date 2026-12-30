package page.nostos.app.player

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import page.nostos.app.testing.MainDispatcherRule
import page.nostos.app.testing.SampleData
import page.nostos.shared.lookup.LookupEntryStatus
import page.nostos.shared.lookup.LookupIntent
import page.nostos.shared.lookup.LookupMedia
import page.nostos.shared.lookup.LookupOpenRequest
import page.nostos.shared.lookup.LookupPlace
import page.nostos.shared.lookup.LookupSession
import page.nostos.shared.repository.Annotation
import page.nostos.shared.repository.AnnotationDraft
import page.nostos.shared.repository.AnnotationKind
import page.nostos.shared.repository.AudioAnchorKind
import page.nostos.shared.repository.BookDetail
import page.nostos.shared.repository.Topic

@OptIn(ExperimentalCoroutinesApi::class)
class AudioPlayerViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private class FakeAudioPlayer(
        initial: PlayerUiState,
    ) : AudioPlayer {
        override val state: MutableStateFlow<PlayerUiState> = MutableStateFlow(initial)
        val seeks = mutableListOf<Double>()
        var pauses = 0
        var plays = 0
        var finishedOnOpen = false
        val opened = mutableListOf<Triple<String, Double?, LookupIntent>>()
        val lookupCalls = mutableListOf<String>()
        val reopened = mutableListOf<LookupPlace>()
        private val session = LookupSession()

        override fun playBook(
            bookId: String,
            startSeconds: Double?,
        ) {
            plays += 1
        }

        override fun openBook(
            bookId: String,
            startSeconds: Double?,
            lookupIntent: LookupIntent,
        ) {
            plays += 1
            opened += Triple(bookId, startSeconds, lookupIntent)
            val current = state.value
            val place =
                LookupPlace(
                    locator = "audio:${current.positionSeconds}",
                    percent = 11.0,
                    positionSeconds = current.positionSeconds,
                )
            session.open(
                LookupOpenRequest(
                    media = LookupMedia.Audiobook,
                    intent = lookupIntent,
                    savedPlace = place,
                    editionFinished = finishedOnOpen,
                ),
            )
            state.value = state.value.copy(lookup = session.state)
        }

        override fun refreshLookup() {
            val bookId = state.value.bookId ?: return
            openBook(bookId, null, LookupIntent.Continue)
        }

        private fun currentPlace(): LookupPlace {
            val current = state.value
            val position = current.positionSeconds
            return LookupPlace(
                locator = "audio:$position",
                percent =
                    if (current.durationSeconds > 0.0) {
                        (position / current.durationSeconds * 100.0).coerceIn(0.0, 100.0)
                    } else {
                        0.0
                    },
                positionSeconds = position,
            )
        }

        override fun lookupGoBack() {
            lookupCalls += "goBack"
            session.goBack()
            state.value = state.value.copy(lookup = session.state)
        }

        override fun lookupReadFromHere() {
            lookupCalls += "readFromHere"
            session.readFromHere(currentPlace())
            state.value = state.value.copy(lookup = session.state)
        }

        override fun lookupUndo() {
            lookupCalls += "undo"
            session.undoMove()
            state.value = state.value.copy(lookup = session.state)
        }

        override fun lookupDismissUndo() {
            lookupCalls += "dismissUndo"
            session.dismissMoveUndo()
            state.value = state.value.copy(lookup = session.state)
        }

        override fun lookupRequestReadAgain() {
            lookupCalls += "requestReadAgain"
            session.requestReadAgain()
            state.value = state.value.copy(lookup = session.state)
        }

        override fun lookupCancelReadAgain() {
            lookupCalls += "cancelReadAgain"
            session.cancelReadAgain()
            state.value = state.value.copy(lookup = session.state)
        }

        override fun lookupConfirmReadAgain() {
            lookupCalls += "confirmReadAgain"
            val place = currentPlace()
            val effect = session.confirmReadAgain(place)
            if (effect is page.nostos.shared.lookup.LookupEffect.CommitPlace && effect.reopen) {
                reopened += place
            }
            state.value = state.value.copy(lookup = session.state)
        }

        override fun lookupContinueResumeOffer() {
            lookupCalls += "continueResume"
            session.chooseContinue()
            state.value = state.value.copy(lookup = session.state)
        }

        override fun lookupDismissResumeOffer() {
            lookupCalls += "dismissResume"
            session.dismissResumeOffer()
            state.value = state.value.copy(lookup = session.state)
        }

        override fun togglePlayPause() = Unit

        override fun seekTo(seconds: Double) {
            seeks += seconds
            state.value = state.value.copy(positionSeconds = seconds)
        }

        override fun skipBackward() = Unit

        override fun skipForward() = Unit

        override fun previousChapter() = Unit

        override fun nextChapter() = Unit

        override fun skipToChapter(index: Int) = Unit

        override fun setSpeed(speed: Float) = Unit

        override fun setSkipBackwardSeconds(seconds: Int) = Unit

        override fun setSkipForwardSeconds(seconds: Int) = Unit

        override fun setSleepTimerMinutes(minutes: Int?) = Unit

        override fun setSleepAtChapterEnd() = Unit

        override fun cancelSleepTimer() = Unit
    }

    private fun playerState(
        position: Double = 400.2,
        duration: Double = 3600.0,
        playing: Boolean = true,
    ): PlayerUiState =
        PlayerUiState(
            loaded = true,
            bookId = SampleData.MEDITATIONS_ID,
            title = "Meditations",
            durationSeconds = duration,
            positionSeconds = position,
            isPlaying = playing,
        )

    private inner class Harness(
        initial: PlayerUiState = playerState(),
        private val failSaves: Boolean = false,
        private val repinResult: Boolean = true,
        annotations: List<Annotation> = emptyList(),
        topics: List<Topic> = SampleData.topics,
    ) {
        val player = FakeAudioPlayer(initial)
        val annotationsFlow = MutableStateFlow(annotations)
        val topicsFlow = MutableStateFlow(topics)
        val savedDrafts = mutableListOf<AnnotationDraft>()
        val repinCalls = mutableListOf<List<String?>>()
        var syncs = 0
        val viewModel =
            AudioPlayerViewModel(
                player = player,
                observeAnnotations = { annotationsFlow },
                observeTopics = { topicsFlow },
                observeBookDetail = { MutableStateFlow<BookDetail?>(null) },
                updateClip = { _, _, _, _, _ -> true },
                deleteClip = { true },
                saveAnnotation = { draft ->
                    if (failSaves) error("save failed")
                    savedDrafts += draft
                    "saved-${savedDrafts.size}"
                },
                scheduleSync = { syncs += 1 },
                repinAnnotation = {
                    id,
                    sourceAnchorKind,
                    sourceAnchorValue,
                    cfiRange,
                    passageEnd,
                    selectedText,
                    contextBefore,
                    contextAfter,
                    passageTitle,
                    ->
                    repinCalls +=
                        listOf(
                            id,
                            sourceAnchorKind,
                            sourceAnchorValue,
                            cfiRange,
                            passageEnd,
                            selectedText,
                            contextBefore,
                            contextAfter,
                            passageTitle,
                        )
                    repinResult
                },
            )
    }

    private fun kotlinx.coroutines.test.TestScope.collect(harness: Harness) {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { harness.viewModel.state.collect {} }
    }

    @Test
    fun aBookClosedFromTheMiniPlayerIsReportedOnlyAfterItWasOpened() =
        runTest(mainDispatcherRule.dispatcher) {
            val harness = Harness()
            assertFalse(harness.viewModel.wasClosed())
            harness.viewModel.open(SampleData.MEDITATIONS_ID)
            assertFalse(harness.viewModel.wasClosed())
            harness.player.state.value = PlayerUiState()
            assertTrue(harness.viewModel.wasClosed())
        }

    @Test
    fun addNotePinsThePlayheadSavesAPlainTimestampNoteAndKeepsPlaying() =
        runTest(mainDispatcherRule.dispatcher) {
            val harness = Harness()
            collect(harness)
            runCurrent()
            assertEquals(400.2, harness.viewModel.state.value.player.positionSeconds, 0.0001)
            assertTrue(harness.viewModel.state.value.player.isPlaying)

            harness.viewModel.openNoteEditor()
            runCurrent()
            val opened = harness.viewModel.state.value.noteDraft
            assertNotNull(opened)
            assertEquals(400.2, opened!!.timeSeconds, 0.0001)
            assertTrue(harness.player.state.value.isPlaying)

            // The pinned time does not follow playback while the editor is open.
            harness.player.state.value =
                harness.player.state.value
                    .copy(positionSeconds = 405.0)
            harness.viewModel.updateNoteDraftContent("  Keep this about [[Attention]] ")
            harness.viewModel.toggleNoteDraftTopic(SampleData.TOPIC_MEMORY)
            runCurrent()
            assertEquals(
                400.2,
                harness.viewModel.state.value.noteDraft!!
                    .timeSeconds,
                0.0001,
            )
            assertEquals(
                setOf(SampleData.TOPIC_MEMORY),
                harness.viewModel.state.value.noteDraft!!
                    .selectedTopicIds,
            )

            harness.viewModel.saveNoteDraft()
            runCurrent()
            val draft = harness.savedDrafts.single()
            assertEquals(SampleData.MEDITATIONS_ID, draft.bookId)
            assertEquals(AnnotationKind.Note, draft.kind)
            assertEquals("Keep this about [[Attention]]", draft.content)
            assertEquals("400.2", draft.sourceAnchorValue)
            assertEquals("400.2", draft.cfiRange)
            assertEquals(AudioAnchorKind.TIMESTAMP, draft.sourceAnchorKind)
            assertNull(draft.selectedText)
            assertNull(draft.passageEnd)
            assertNull(draft.clipStartSeconds)
            assertNull(draft.clipEndSeconds)
            assertEquals(
                setOf(SampleData.TOPIC_ATTENTION, SampleData.TOPIC_MEMORY),
                draft.topicIds.toSet(),
            )
            assertNull(harness.viewModel.state.value.noteDraft)
            assertEquals(1, harness.viewModel.state.value.noteSavedCount)
            assertEquals(1, harness.syncs)
            assertTrue(harness.player.state.value.isPlaying)
            assertEquals(0, harness.player.pauses)

            // An empty draft is not saved.
            harness.viewModel.openNoteEditor()
            runCurrent()
            harness.viewModel.updateNoteDraftContent("   ")
            harness.viewModel.saveNoteDraft()
            runCurrent()
            assertEquals(1, harness.savedDrafts.size)
            assertNotNull(harness.viewModel.state.value.noteDraft)
            harness.viewModel.dismissNoteEditor()
            runCurrent()
            assertNull(harness.viewModel.state.value.noteDraft)
        }

    @Test
    fun addNoteIgnoresDuplicatesAndReportsSaveFailure() =
        runTest(mainDispatcherRule.dispatcher) {
            val harness = Harness(failSaves = true)
            collect(harness)
            runCurrent()
            harness.viewModel.openNoteEditor()
            harness.player.state.value =
                harness.player.state.value
                    .copy(positionSeconds = 900.0)
            harness.viewModel.openNoteEditor()
            runCurrent()
            assertEquals(
                400.2,
                harness.viewModel.state.value.noteDraft!!
                    .timeSeconds,
                0.0001,
            )

            harness.viewModel.updateNoteDraftContent("A note")
            harness.viewModel.saveNoteDraft()
            runCurrent()
            val failed = harness.viewModel.state.value.noteDraft
            assertNotNull(failed)
            assertFalse(failed!!.saving)
            assertTrue(failed.failed)
            assertEquals("A note", failed.content)
            assertEquals(0, harness.viewModel.state.value.noteSavedCount)
            assertEquals(0, harness.syncs)
        }

    @Test
    fun parseAudioTimeInputAcceptsWebClockAndSeconds() {
        assertEquals(90.0, parseAudioTimeInput("1:30") ?: 0.0, 0.0001)
        assertEquals(90.0, parseAudioTimeInput(" 01:30 ") ?: 0.0, 0.0001)
        assertEquals(3723.0, parseAudioTimeInput("1:02:03") ?: 0.0, 0.0001)
        assertEquals(62.0, parseAudioTimeInput("1:2") ?: 0.0, 0.0001)
        assertEquals(90.0, parseAudioTimeInput("90") ?: 0.0, 0.0001)
        assertEquals(90.5, parseAudioTimeInput("90.5") ?: 0.0, 0.0001)
        assertEquals(0.0, parseAudioTimeInput("0") ?: 0.0, 0.0001)
        assertNull(parseAudioTimeInput(""))
        assertNull(parseAudioTimeInput("   "))
        assertNull(parseAudioTimeInput("nope"))
        assertNull(parseAudioTimeInput("-5"))
        assertNull(parseAudioTimeInput("1:2:3:4"))
        assertNull(parseAudioTimeInput("123:45"))
        assertNull(parseAudioTimeInput("1:234"))
    }

    @Test
    fun clockEditJumpsClampsToDurationAndShowsAnErrorOnInvalidInput() =
        runTest(mainDispatcherRule.dispatcher) {
            val harness = Harness(initial = playerState(position = 400.0, duration = 500.0))
            collect(harness)
            runCurrent()

            harness.viewModel.startTimeEdit()
            runCurrent()
            assertEquals(
                "6:40",
                harness.viewModel.state.value.timeEdit
                    ?.text,
            )
            assertFalse(
                harness.viewModel.state.value.timeEdit!!
                    .error,
            )

            harness.viewModel.updateTimeEdit("2:00")
            harness.viewModel.confirmTimeEdit()
            runCurrent()
            assertEquals(listOf(120.0), harness.player.seeks)
            assertNull(harness.viewModel.state.value.timeEdit)

            // Values past the book length clamp to the end.
            harness.viewModel.startTimeEdit()
            harness.viewModel.updateTimeEdit("10:00")
            harness.viewModel.confirmTimeEdit()
            runCurrent()
            assertEquals(500.0, harness.player.seeks.last(), 0.0001)

            harness.viewModel.startTimeEdit()
            harness.viewModel.updateTimeEdit("90")
            harness.viewModel.confirmTimeEdit()
            runCurrent()
            assertEquals(90.0, harness.player.seeks.last(), 0.0001)

            // Invalid text keeps the editor open with an error and does not seek.
            val seeksBefore = harness.player.seeks.size
            harness.viewModel.startTimeEdit()
            harness.viewModel.updateTimeEdit("not a time")
            harness.viewModel.confirmTimeEdit()
            runCurrent()
            val editing = harness.viewModel.state.value.timeEdit
            assertNotNull(editing)
            assertTrue(editing!!.error)
            assertEquals("not a time", editing.text)
            assertEquals(seeksBefore, harness.player.seeks.size)

            harness.viewModel.updateTimeEdit("1:00")
            runCurrent()
            assertFalse(
                harness.viewModel.state.value.timeEdit!!
                    .error,
            )
            harness.viewModel.cancelTimeEdit()
            runCurrent()
            assertNull(harness.viewModel.state.value.timeEdit)
            assertEquals(seeksBefore, harness.player.seeks.size)
            assertTrue(harness.player.state.value.isPlaying)
        }

    private fun annotation(
        id: String,
        kind: AnnotationKind,
        sourceAnchorValue: String? = null,
        passageEnd: String? = null,
    ): Annotation =
        Annotation(
            id = id,
            bookId = SampleData.MEDITATIONS_ID,
            kind = kind,
            selectedText = if (kind == AnnotationKind.Passage) "Saved quote" else null,
            content = "Old note",
            highlightColour = null,
            cfiRange = null,
            sourceAnchorKind = "unknown",
            sourceAnchorValue = sourceAnchorValue,
            contextBefore = null,
            contextAfter = null,
            passageTitle = null,
            passageEnd = passageEnd,
            clipStartSeconds = null,
            clipEndSeconds = null,
            topicIds = listOf(SampleData.TOPIC_MEMORY),
            placedState = page.nostos.shared.repository.PlacedState.NotPlaced,
            createdAtMillis = 1L,
            updatedAtMillis = 1L,
            deletedAtMillis = null,
        )

    @Test
    fun repinAtTheCurrentTimeMovesNotesAndPassagesFromThePlayhead() =
        runTest(mainDispatcherRule.dispatcher) {
            val note = annotation("note-1", AnnotationKind.Note)
            val passage =
                annotation(
                    id = "clip-1",
                    kind = AnnotationKind.Passage,
                    sourceAnchorValue = "100",
                    passageEnd = "160",
                )
            val harness =
                Harness(
                    initial = playerState(position = 123.46, duration = 3600.0),
                    annotations = listOf(note, passage),
                )
            collect(harness)
            runCurrent()

            harness.viewModel.repinAtCurrentTime(note)
            runCurrent()
            assertEquals(
                listOf(
                    "note-1",
                    AudioAnchorKind.TIMESTAMP,
                    "123.5",
                    "123.5",
                    null,
                    null,
                    null,
                    null,
                    null,
                ),
                harness.repinCalls.single(),
            )
            assertEquals(1, harness.syncs)

            // A passage keeps its old length, clamped to the book length.
            harness.player.state.value =
                harness.player.state.value
                    .copy(positionSeconds = 500.04)
            harness.viewModel.repinAtCurrentTime(passage)
            runCurrent()
            assertEquals(
                listOf(
                    "clip-1",
                    AudioAnchorKind.TIMESTAMP,
                    "500",
                    null,
                    "560",
                    null,
                    null,
                    null,
                    null,
                ),
                harness.repinCalls.last(),
            )
            assertEquals(2, harness.syncs)

            harness.player.state.value =
                harness.player.state.value
                    .copy(positionSeconds = 590.0, durationSeconds = 600.0)
            harness.viewModel.repinAtCurrentTime(passage)
            runCurrent()
            assertEquals("600", harness.repinCalls.last()[4])

            // At the very end a passage has no room left, so nothing is sent.
            val callsBefore = harness.repinCalls.size
            harness.player.state.value =
                harness.player.state.value
                    .copy(positionSeconds = 600.0)
            harness.viewModel.repinAtCurrentTime(passage)
            runCurrent()
            assertEquals(callsBefore, harness.repinCalls.size)
        }

    @Test
    fun repinAtCurrentTimeRespectsAFailedSaveAndAnUnloadedPlayer() =
        runTest(mainDispatcherRule.dispatcher) {
            val note = annotation("note-1", AnnotationKind.Note)
            val failing =
                Harness(
                    initial = playerState(position = 10.0),
                    repinResult = false,
                    annotations = listOf(note),
                )
            collect(failing)
            runCurrent()
            failing.viewModel.repinAtCurrentTime(note)
            runCurrent()
            assertEquals(1, failing.repinCalls.size)
            assertEquals(0, failing.syncs)

            val unloaded = Harness(initial = PlayerUiState(loaded = false), annotations = listOf(note))
            collect(unloaded)
            runCurrent()
            unloaded.viewModel.repinAtCurrentTime(note)
            runCurrent()
            assertTrue(unloaded.repinCalls.isEmpty())
        }

    @Test
    fun clockEditIsUnavailableWithoutALoadedDuration() =
        runTest(mainDispatcherRule.dispatcher) {
            val harness = Harness(initial = PlayerUiState(loaded = false))
            collect(harness)
            runCurrent()
            harness.viewModel.startTimeEdit()
            harness.viewModel.openNoteEditor()
            runCurrent()
            assertNull(harness.viewModel.state.value.timeEdit)
            assertNull(harness.viewModel.state.value.noteDraft)
        }

    @Test
    fun openingFromANoteUsesLookupIntentAndScrubSkipAndChaptersStayNormalListening() =
        runTest(mainDispatcherRule.dispatcher) {
            val harness = Harness()
            collect(harness)
            runCurrent()
            harness.viewModel.open(SampleData.MEDITATIONS_ID, null, LookupIntent.Lookup)
            runCurrent()
            assertEquals(
                Triple(SampleData.MEDITATIONS_ID, null, LookupIntent.Lookup),
                harness.player.opened.single(),
            )
            val lookup = harness.viewModel.state.value.player.lookup
            assertTrue(lookup.isActive)
            assertEquals(LookupEntryStatus.Started, lookup.active?.status)

            // Scrubbing, skips and the chapter list remain ordinary listening.
            harness.viewModel.seekTo(500.0)
            harness.viewModel.skipForward()
            harness.viewModel.skipBackward()
            harness.viewModel.selectChapter(0)
            runCurrent()
            assertTrue(harness.viewModel.state.value.player.lookup.isActive)

            harness.viewModel.lookupReadFromHere()
            runCurrent()
            assertEquals(listOf("readFromHere"), harness.player.lookupCalls)
            assertFalse(harness.viewModel.state.value.player.lookup.isActive)
            assertNotNull(harness.viewModel.state.value.player.lookup.moveUndo)

            harness.viewModel.lookupUndo()
            harness.viewModel.lookupDismissUndo()
            harness.viewModel.lookupGoBack()
            runCurrent()
            assertEquals(
                listOf("readFromHere", "undo", "dismissUndo", "goBack"),
                harness.player.lookupCalls,
            )
        }

    @Test
    fun finishedAudiobookLooksUpAndReadAgainNeedsConfirmationThenReopens() =
        runTest(mainDispatcherRule.dispatcher) {
            val harness = Harness()
            harness.player.finishedOnOpen = true
            collect(harness)
            runCurrent()
            harness.viewModel.open(SampleData.MEDITATIONS_ID, null, LookupIntent.Continue)
            runCurrent()
            assertEquals(
                LookupEntryStatus.Finished,
                harness.viewModel.state.value.player.lookup.active
                    ?.status,
            )

            harness.viewModel.lookupReadFromHere()
            runCurrent()
            assertTrue(harness.player.reopened.isEmpty())
            harness.viewModel.lookupRequestReadAgain()
            runCurrent()
            assertTrue(harness.viewModel.state.value.player.lookup.readAgainConfirmPending)
            harness.viewModel.lookupCancelReadAgain()
            runCurrent()
            assertFalse(harness.viewModel.state.value.player.lookup.readAgainConfirmPending)
            harness.viewModel.lookupRequestReadAgain()
            harness.viewModel.lookupConfirmReadAgain()
            runCurrent()
            assertEquals(1, harness.player.reopened.size)
            assertFalse(harness.viewModel.state.value.player.lookup.isActive)
        }

    @Test
    fun openingTheSameBookNormallyRefreshesLookupAndClearsIt() =
        runTest(mainDispatcherRule.dispatcher) {
            val harness = Harness()
            collect(harness)
            runCurrent()
            harness.viewModel.open(SampleData.MEDITATIONS_ID, null, LookupIntent.Lookup)
            runCurrent()
            assertTrue(harness.viewModel.state.value.player.lookup.isActive)

            harness.viewModel.open(SampleData.MEDITATIONS_ID, null, LookupIntent.Continue)
            runCurrent()
            assertFalse(harness.viewModel.state.value.player.lookup.isActive)
        }

    @Test
    fun sustainedAudiobookLookupShowsEmphasisAndResumeOfferActionsDelegate() =
        runTest(mainDispatcherRule.dispatcher) {
            val harness = Harness()
            collect(harness)
            runCurrent()
            harness.viewModel.open(SampleData.MEDITATIONS_ID, null, LookupIntent.Lookup)
            runCurrent()
            val active = harness.viewModel.state.value.player.lookup.active!!
            harness.player.state.value =
                harness.player.state.value.copy(
                    lookup =
                        harness.player.state.value.lookup.copy(
                            active = active.copy(emphasized = true, activePlaybackMillis = 120_000L),
                            resumeOfferVisible = false,
                        ),
                )
            runCurrent()
            assertTrue(harness.viewModel.state.value.player.lookup.emphasizesReadFromHere)
            harness.viewModel.lookupContinueResumeOffer()
            harness.viewModel.lookupDismissResumeOffer()
            runCurrent()
            assertEquals(
                listOf("continueResume", "dismissResume"),
                harness.player.lookupCalls,
            )
        }
}
