package page.nostos.app.readalong

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import page.nostos.app.player.PlayerUiState
import page.nostos.shared.lookup.LookupIntent
import page.nostos.shared.protocol.BookSyncStatus
import page.nostos.shared.protocol.BookSyncStatusDto
import page.nostos.shared.protocol.LocateAudioResponse
import page.nostos.shared.protocol.LocateTextResponse
import page.nostos.shared.protocol.NostosError
import page.nostos.shared.protocol.PrepareBookSyncRequest
import page.nostos.shared.protocol.SyncMapCueDto
import page.nostos.shared.protocol.SyncMapDocumentDto
import page.nostos.shared.protocol.SyncMapFetchResult
import page.nostos.shared.repository.AudioChapter

private class FakeReadAlongAudio : ReadAlongAudio {
    override val state = MutableStateFlow(PlayerUiState())
    val played = mutableListOf<String>()
    val playStarts = mutableListOf<Double?>()
    val playLookupIntents = mutableListOf<LookupIntent>()
    val seeks = mutableListOf<Double>()
    val seekPersistFlags = mutableListOf<Boolean>()
    val speeds = mutableListOf<Float>()
    var pauses = 0
    var stops = 0
    var toggles = 0

    override fun playBook(
        bookId: String,
        startSeconds: Double?,
        lookupIntent: LookupIntent,
    ) {
        played += bookId
        playStarts += startSeconds
        playLookupIntents += lookupIntent
        state.value =
            state.value.copy(
                loading = true,
                loaded = false,
                error = false,
                bookId = bookId,
            )
    }

    override fun togglePlayPause() {
        toggles++
    }

    override fun pause() {
        pauses++
        if (state.value.loaded) state.value = state.value.copy(isPlaying = false)
    }

    override fun seekTo(
        seconds: Double,
        persist: Boolean,
    ) {
        seeks += seconds
        seekPersistFlags += persist
        state.value = state.value.copy(positionSeconds = seconds)
    }

    override fun setSpeed(speed: Float) {
        speeds += speed
        state.value = state.value.copy(playbackRate = speed)
    }

    override fun stop() {
        stops++
        state.value = state.value.copy(isPlaying = false)
    }

    fun finishLoad(
        bookId: String,
        position: Double = 120.0,
        duration: Double = 600.0,
        rate: Float = 1.0f,
        chapters: List<AudioChapter> = listOf(AudioChapter("Chapter 1", 0.0), AudioChapter("Chapter 2", 300.0)),
        chapterIndex: Int = 0,
    ) {
        state.value =
            state.value.copy(
                loading = false,
                loaded = true,
                error = false,
                bookId = bookId,
                positionSeconds = position,
                durationSeconds = duration,
                isPlaying = true,
                playbackRate = rate,
                chapters = chapters,
                currentChapterIndex = chapterIndex,
            )
    }
}

private data class PresentedCue(
    val cue: SyncMapCueDto?,
    val followPage: Boolean,
    val force: Boolean,
)

private class FakeReadAlongReader(
    var bookId: String = "epub-1",
    var canSync: Boolean = true,
    var visibleCue: SyncMapCueDto? = null,
    var readable: Boolean = true,
    var spine: Int = 0,
    var excerpt: String? = null,
    var percent: Double? = null,
) : ReadAlongReader {
    val presented = mutableListOf<PresentedCue>()
    var syncActive = false
    var ends = 0
    var activated = 0

    override fun textBookId(): String = bookId

    override fun canSyncText(): Boolean = canSync

    override fun currentSpineIndex(): Int = spine

    override fun setActive(active: Boolean) {
        if (this.syncActive == active) return
        this.syncActive = active
        if (active) activated++
    }

    override fun end() {
        ends++
    }

    var nextPresentResult: ReadAlongPresentResult = ReadAlongPresentResult.PresentedOffScreen
    var presentResults: ArrayDeque<ReadAlongPresentResult> = ArrayDeque()

    override suspend fun presentCue(
        cue: SyncMapCueDto?,
        followPage: Boolean,
        force: Boolean,
    ): ReadAlongPresentResult {
        presented += PresentedCue(cue, followPage, force)
        return if (presentResults.isNotEmpty()) presentResults.removeFirst() else nextPresentResult
    }

    override suspend fun cueAtVisiblePage(cues: List<SyncMapCueDto>): SyncMapCueDto? = visibleCue

    override suspend fun hasReadableText(): Boolean = readable

    override suspend fun visibleExcerpt(): String? = excerpt

    override fun progressPercent(): Double? = percent
}

private fun cue(
    startMs: Long,
    endMs: Long,
    spine: Int = 0,
    startOffset: Int = (startMs / 1000).toInt(),
    endOffset: Int = (endMs / 1000).toInt(),
) = SyncMapCueDto(
    startMs = startMs,
    endMs = endMs,
    spineIndex = spine,
    resourceHref = "ch1.xhtml",
    startOffset = startOffset,
    endOffset = endOffset,
    globalStartOffset = startOffset,
    globalEndOffset = endOffset,
    confidence = 0.96,
)

private fun readyMap(cues: List<SyncMapCueDto> = listOf(cue(118_000, 124_000), cue(125_000, 130_000))) =
    SyncMapDocumentDto(
        version = 1,
        textBookId = "epub-1",
        audioBookId = "audio-1",
        textRevision = "t1",
        audioRevision = "a1",
        generatorVersion = "nostos-sync-v1",
        isPartial = false,
        totalAudioSeconds = 600.0,
        coverageRatio = 0.96,
        cues = cues,
    )

private fun syncStatus(
    value: String,
    stale: Boolean = false,
    sttAvailable: Boolean = true,
    completedChunks: Int = 0,
    totalChunks: Int = 0,
    cueCount: Int = 0,
    coverageRatio: Double = 0.0,
    etag: String? = null,
    errorCode: String? = null,
    errorMessage: String? = null,
) = BookSyncStatusDto(
    status = value,
    stale = stale,
    sttAvailable = sttAvailable,
    completedChunks = completedChunks,
    totalChunks = totalChunks,
    cueCount = cueCount,
    coverageRatio = coverageRatio,
    etag = etag,
    errorCode = errorCode,
    errorMessage = errorMessage,
)

@OptIn(ExperimentalCoroutinesApi::class)
class ReadAlongSessionTest {
    private class Harness(
        val session: ReadAlongSession,
        val audio: FakeReadAlongAudio,
        val reader: FakeReadAlongReader,
        val statusCalls: MutableList<Pair<String, String>>,
        val prepareCalls: MutableList<Triple<String, String, PrepareBookSyncRequest>>,
        val mapCalls: MutableList<Triple<String, String, String?>>,
        val stopReadAloudCounter: IntArray,
        val locateAudioCalls: MutableList<Triple<String, String, String>>,
        val locateTextCalls: MutableList<Triple<String, String, Double>>,
    )

    private fun TestScope.harness(
        featureOn: Boolean = true,
        readStatus: (String, String) -> BookSyncStatusDto = { _, _ ->
            syncStatus(BookSyncStatus.NOT_STARTED, sttAvailable = false)
        },
        prepare: suspend (String, String, PrepareBookSyncRequest) -> BookSyncStatusDto = { _, _, _ ->
            syncStatus(BookSyncStatus.QUEUED, totalChunks = 4)
        },
        fetchMap: suspend (String, String, String?) -> SyncMapFetchResult = { _, _, _ ->
            SyncMapFetchResult.NotModified
        },
        locateAudio: suspend (String, String, String) -> LocateAudioResponse = { _, _, _ ->
            LocateAudioResponse(located = false)
        },
        locateText: suspend (String, String, Double) -> LocateTextResponse = { _, _, _ ->
            LocateTextResponse(located = false)
        },
        savedAudioPosition: suspend (String) -> Double? = { null },
        audioDuration: suspend (String) -> Double? = { null },
        pollIntervalMillis: Long = READ_ALONG_SYNC_POLL_MS,
    ): Harness {
        val audio = FakeReadAlongAudio()
        val reader = FakeReadAlongReader()
        val statusCalls = mutableListOf<Pair<String, String>>()
        val prepareCalls = mutableListOf<Triple<String, String, PrepareBookSyncRequest>>()
        val mapCalls = mutableListOf<Triple<String, String, String?>>()
        val locateAudioCalls = mutableListOf<Triple<String, String, String>>()
        val locateTextCalls = mutableListOf<Triple<String, String, Double>>()
        val stopReadAloud = intArrayOf(0)
        val session =
            ReadAlongSession(
                scope = backgroundScope,
                audio = audio,
                featureEnabled = { featureOn },
                readStatus = { textId, audioId ->
                    statusCalls += textId to audioId
                    readStatus(textId, audioId)
                },
                prepareSync = { textId, audioId, request ->
                    prepareCalls += Triple(textId, audioId, request)
                    prepare(textId, audioId, request)
                },
                fetchMap = { textId, audioId, etag ->
                    mapCalls += Triple(textId, audioId, etag)
                    fetchMap(textId, audioId, etag)
                },
                locateAudio = { textId, audioId, excerpt ->
                    locateAudioCalls += Triple(textId, audioId, excerpt)
                    locateAudio(textId, audioId, excerpt)
                },
                locateText = { audioId, textId, position ->
                    locateTextCalls += Triple(audioId, textId, position)
                    locateText(audioId, textId, position)
                },
                savedAudioPosition = savedAudioPosition,
                audioDuration = audioDuration,
                stopReadAloud = { stopReadAloud[0]++ },
                pollIntervalMillis = pollIntervalMillis,
            )
        return Harness(
            session,
            audio,
            reader,
            statusCalls,
            prepareCalls,
            mapCalls,
            stopReadAloud,
            locateAudioCalls,
            locateTextCalls,
        )
    }

    private suspend fun TestScope.settle() {
        repeat(6) { runCurrent() }
    }

    @Test
    fun startingReadAlongFromLookupPassesLookupIntentAndSeeksWithoutPersist() =
        runTest {
            val h = harness()
            h.reader.percent = 50.0
            h.session.attach(h.reader)
            h.session.start("audio-1", LookupIntent.Lookup)
            settle()
            assertEquals(listOf(LookupIntent.Lookup), h.audio.playLookupIntents)

            h.audio.finishLoad("audio-1", position = 0.0, duration = 600.0)
            settle()
            assertTrue(h.audio.seeks.isNotEmpty())
            assertTrue("matching the page in lookup never persists", h.audio.seekPersistFlags.all { !it })

            h.session.seekTo(100.0)
            settle()
            assertEquals(100.0, h.audio.seeks.last(), 0.001)
            assertFalse(h.audio.seekPersistFlags.last())
        }

    @Test
    fun startStopsReadAloudStartsAudioAndLoadsAReadyMapWithoutPrepare() =
        runTest {
            val h =
                harness(
                    readStatus = { _, _ ->
                        syncStatus(BookSyncStatus.READY, cueCount = 2, coverageRatio = 0.96, etag = "etag-ready")
                    },
                    fetchMap = { _, _, _ -> SyncMapFetchResult.Modified(readyMap(), "etag-ready") },
                )
            h.session.attach(h.reader)
            settle()
            h.session.start("audio-1")
            settle()
            assertEquals(listOf("audio-1"), h.audio.played)
            assertEquals(1, h.stopReadAloudCounter[0])
            assertTrue(h.session.state.value.active)
            assertTrue(h.session.state.value.loading)
            assertFalse(h.session.state.value.playing)

            h.audio.finishLoad("audio-1", position = 120.0, rate = 1.25f, chapterIndex = 0)
            settle()

            val state = h.session.state.value
            assertTrue(state.playing)
            assertFalse(state.loading)
            assertEquals(120.0, state.currentTime, 0.001)
            assertEquals(600.0, state.duration, 0.001)
            assertEquals(1.25, state.rate, 0.001)
            assertEquals("Chapter 1", state.currentChapter)
            assertTrue(state.hasSyncCues)
            assertEquals(listOf("epub-1" to "audio-1"), h.statusCalls)
            assertEquals(listOf(Triple("epub-1", "audio-1", null)), h.mapCalls)
            assertTrue(h.prepareCalls.isEmpty())
            val presented = h.reader.presented.last()
            assertEquals(118_000L, presented.cue?.startMs)
            assertTrue(presented.followPage)
        }

    @Test
    fun detachingDoesNotPauseAudioAndReturnToAudioForcesTheCue() =
        runTest {
            val h =
                harness(
                    readStatus = { _, _ ->
                        syncStatus(BookSyncStatus.READY, cueCount = 2, coverageRatio = 0.96, etag = "etag-ready")
                    },
                    fetchMap = { _, _, _ -> SyncMapFetchResult.Modified(readyMap(), "etag-ready") },
                )
            h.session.attach(h.reader)
            h.session.start("audio-1")
            settle()
            h.audio.finishLoad("audio-1", position = 120.0)
            settle()
            val before = h.reader.presented.size
            assertEquals(0, h.audio.pauses)

            h.session.onReaderMoved()
            settle()
            assertTrue(h.session.state.value.detached)
            assertEquals(ReadAlongFollowState.Detached, h.session.state.value.followState)
            assertEquals(0, h.audio.pauses)
            assertEquals(before + 1, h.reader.presented.size)
            assertFalse(
                h.reader.presented
                    .last()
                    .followPage,
            )

            h.session.returnToAudio()
            settle()
            assertFalse(h.session.state.value.detached)
            assertEquals(ReadAlongFollowState.Following, h.session.state.value.followState)
            assertTrue(
                h.reader.presented
                    .last()
                    .followPage,
            )
            assertTrue(
                h.reader.presented
                    .last()
                    .force,
            )

            h.session.onReaderMoved()
            settle()
            h.session.seekToSyncedCue(readyMap().cues[1])
            settle()
            assertEquals(125.0, h.audio.seeks.last(), 0.001)
            assertFalse(h.session.state.value.detached)
        }

    @Test
    fun playFromHereUsesTheVisibleCueOrMatchesThePage() =
        runTest {
            val cues = listOf(cue(1_000, 3_000), cue(5_000, 7_000))
            val h =
                harness(
                    readStatus = { _, _ ->
                        syncStatus(BookSyncStatus.READY, cueCount = 2, coverageRatio = 0.9, etag = "e1")
                    },
                    fetchMap = { _, _, _ -> SyncMapFetchResult.Modified(readyMap(cues), "e1") },
                )
            h.session.attach(h.reader)
            h.session.start("audio-1")
            settle()
            h.audio.finishLoad("audio-1", position = 1.5)
            settle()
            h.session.onReaderMoved()
            settle()

            h.reader.visibleCue = cues[1]
            h.session.playFromHere()
            settle()
            assertEquals(5.0, h.audio.seeks.last(), 0.001)
            assertFalse(h.session.state.value.detached)
            assertNull(h.session.state.value.notice)

            h.session.onReaderMoved()
            settle()
            h.reader.visibleCue = null
            h.reader.readable = true
            h.session.matchAudioToPage()
            settle()
            assertEquals(ReadAlongNotice.PageNotFound, h.session.state.value.notice)

            h.reader.readable = false
            h.session.matchAudioToPage()
            settle()
            assertEquals(ReadAlongNotice.PageTextNotFound, h.session.state.value.notice)
        }

    @Test
    fun matchAudioToPageMovesAudioWithATimeNoticeAndMatchPageToAudioShowsTheCue() =
        runTest {
            val cues = listOf(cue(1_000, 3_000), cue(5_000, 7_000))
            val h =
                harness(
                    readStatus = { _, _ ->
                        syncStatus(BookSyncStatus.READY, cueCount = 2, coverageRatio = 0.9, etag = "e1")
                    },
                    fetchMap = { _, _, _ -> SyncMapFetchResult.Modified(readyMap(cues), "e1") },
                )
            h.session.attach(h.reader)
            h.session.start("audio-1")
            settle()
            h.audio.finishLoad("audio-1", position = 1.5)
            settle()

            h.session.matchPageToAudio()
            settle()
            val presented = h.reader.presented.last()
            assertEquals(1000L, presented.cue?.startMs)
            assertTrue(presented.followPage)
            assertTrue(presented.force)
            assertFalse(h.session.state.value.matching)

            h.reader.visibleCue = cues[1]
            h.session.matchAudioToPage()
            settle()
            assertEquals(5.0, h.audio.seeks.last(), 0.001)
            assertEquals(ReadAlongNotice.MovedAudio(5.0, withHours = false), h.session.state.value.notice)

            h.session.seekTo(20.0)
            settle()
            h.session.matchPageToAudio()
            settle()
            assertEquals(ReadAlongNotice.AudioMomentNotFound, h.session.state.value.notice)
        }

    @Test
    fun prepareSyncPollsPartialToReadyAndHotSwapsCues() =
        runTest {
            val partialMap =
                readyMap(listOf(cue(1000, 4000))).copy(isPartial = true, coverageRatio = 0.5)
            val fullMap = readyMap().copy(isPartial = false, coverageRatio = 0.62)
            var statusIndex = 0
            val statuses =
                listOf(
                    syncStatus(BookSyncStatus.NOT_STARTED, sttAvailable = false),
                    syncStatus(BookSyncStatus.PARTIAL, completedChunks = 2, totalChunks = 4, cueCount = 1, etag = "etag-p1"),
                    syncStatus(
                        BookSyncStatus.READY,
                        completedChunks = 4,
                        totalChunks = 4,
                        cueCount = 2,
                        coverageRatio = 0.62,
                        etag = "etag-r1",
                    ),
                )
            val h =
                harness(
                    readStatus = { _, _ -> statuses[minOf(statusIndex++, statuses.lastIndex)] },
                    prepare = { _, _, _ -> syncStatus(BookSyncStatus.QUEUED, totalChunks = 4) },
                    fetchMap = { _, _, etag ->
                        if (etag == "etag-p1") {
                            SyncMapFetchResult.Modified(fullMap, "etag-r1")
                        } else {
                            SyncMapFetchResult.Modified(partialMap, "etag-p1")
                        }
                    },
                )
            h.session.attach(h.reader)
            h.session.start("audio-1")
            settle()
            h.audio.finishLoad("audio-1", position = 120.0)
            settle()
            assertEquals(1, h.statusCalls.size)

            h.session.prepareSync()
            settle()
            val prepared = h.prepareCalls.single()
            assertEquals("epub-1", prepared.first)
            assertEquals("audio-1", prepared.second)
            assertEquals(120.0, prepared.third.priorityAudioSeconds ?: 0.0, 0.001)
            assertEquals(0, prepared.third.prioritySpineIndex)
            assertFalse(prepared.third.force)
            assertEquals(ReadAlongSyncProgress.Syncing, h.session.state.value.syncProgress)
            assertTrue(h.session.state.value.syncInProgress)

            advanceTimeBy(READ_ALONG_SYNC_POLL_MS)
            settle()
            assertEquals(2, h.statusCalls.size)
            assertEquals(ReadAlongSyncProgress.Chunks(2, 4), h.session.state.value.syncProgress)
            assertTrue(h.session.state.value.hasSyncCues)
            assertEquals(listOf(null), h.mapCalls.map { it.third })

            advanceTimeBy(READ_ALONG_SYNC_POLL_MS)
            settle()
            assertEquals(3, h.statusCalls.size)
            assertFalse(h.session.state.value.syncInProgress)
            assertEquals(ReadAlongNotice.PartialCoverage, h.session.state.value.notice)
            assertEquals(listOf(null, "etag-p1"), h.mapCalls.map { it.third })

            val callsAfterReady = h.statusCalls.size
            advanceTimeBy(READ_ALONG_SYNC_POLL_MS * 3)
            settle()
            assertEquals(callsAfterReady, h.statusCalls.size)
        }

    @Test
    fun prepareRefusalShowsItsOwnNoticeAndUnavailableSpeechHasItsOwnNotice() =
        runTest {
            var error: Throwable = NostosError.ServerError(409, "The sync map changed. Try again.")
            val h =
                harness(
                    prepare = { _, _, _ -> throw error },
                )
            h.session.attach(h.reader)
            h.session.start("audio-1")
            settle()
            h.audio.finishLoad("audio-1")
            settle()

            h.session.prepareSync()
            settle()
            assertEquals(ReadAlongNotice.SyncRefused, h.session.state.value.notice)
            assertFalse(h.session.state.value.syncPreparing)
            assertTrue(
                h.session.state.value.syncStatus
                    ?.status == BookSyncStatus.NOT_STARTED,
            )

            h.session.dismissNotice()
            settle()
            assertNull(h.session.state.value.notice)
            error =
                NostosError.ServerError(
                    503,
                    "Speech-to-text is not configured for read-along sync.",
                )
            h.session.prepareSync()
            settle()
            assertEquals(
                ReadAlongNotice.SyncTranscriptionUnavailable,
                h.session.state.value.notice,
            )
        }

    @Test
    fun aFailedSyncStatusShowsAPlainNoticeAndA404StatusIsQuiet() =
        runTest {
            val h =
                harness(
                    readStatus = { _, _ ->
                        syncStatus(BookSyncStatus.FAILED, errorMessage = "The audio file could not be read.")
                    },
                    prepare = { _, _, _ ->
                        syncStatus(BookSyncStatus.FAILED, errorMessage = "The audio file could not be read.")
                    },
                )
            h.session.attach(h.reader)
            h.session.start("audio-1")
            settle()
            h.audio.finishLoad("audio-1")
            settle()
            assertNull(h.session.state.value.notice)

            h.session.prepareSync()
            settle()
            assertEquals(ReadAlongNotice.SyncFailed, h.session.state.value.notice)

            val quiet =
                harness(
                    readStatus = { _, _ -> throw NostosError.ServerError(404, "The text edition was not found.") },
                )
            quiet.session.attach(quiet.reader)
            quiet.session.start("audio-1")
            settle()
            quiet.audio.finishLoad("audio-1")
            settle()
            assertTrue(quiet.session.state.value.active)
            assertNull(quiet.session.state.value.notice)
            assertFalse(quiet.session.state.value.hasSyncCues)
            quiet.session.onReaderMoved()
            settle()
            assertEquals(ReadAlongFollowState.Detached, quiet.session.state.value.followState)
            assertTrue(quiet.session.state.value.detached)
        }

    @Test
    fun stopAndDetachStopPollingAndOnlyTheLastReaderStopsAudio() =
        runTest {
            val h =
                harness(
                    prepare = { _, _, _ -> syncStatus(BookSyncStatus.QUEUED, totalChunks = 4) },
                )
            h.session.attach(h.reader)
            h.session.start("audio-1")
            settle()
            h.audio.finishLoad("audio-1")
            settle()
            h.session.prepareSync()
            settle()
            assertEquals(1, h.statusCalls.size)

            h.session.stop()
            settle()
            assertFalse(h.session.state.value.active)
            assertEquals(1, h.audio.stops)
            advanceTimeBy(READ_ALONG_SYNC_POLL_MS * 2)
            settle()
            assertEquals(1, h.statusCalls.size)

            // A new reader opens before the old one is destroyed.
            val next = FakeReadAlongReader(bookId = "epub-2")
            h.session.start("audio-1")
            settle()
            h.audio.finishLoad("audio-1")
            settle()
            h.session.attach(next)
            settle()
            h.session.detach(h.reader)
            settle()
            assertTrue(h.session.state.value.active)
            assertEquals(1, h.audio.stops)
            assertTrue(h.session.state.value.available)

            h.session.detach(next)
            settle()
            assertFalse(h.session.state.value.active)
            assertEquals(2, h.audio.stops)
            assertFalse(h.session.state.value.available)
        }

    @Test
    fun anotherBookInThePlayerEndsTheSessionWithoutStoppingItAndLoadErrorRetries() =
        runTest {
            val h = harness()
            h.session.attach(h.reader)
            h.session.start("audio-1")
            settle()
            h.audio.finishLoad("audio-1")
            settle()
            h.audio.state.value =
                h.audio.state.value.copy(
                    bookId = "audio-2",
                    loaded = true,
                    isPlaying = true,
                )
            settle()
            assertFalse(h.session.state.value.active)
            assertEquals(0, h.audio.stops)

            h.session.start("audio-1")
            settle()
            h.audio.state.value =
                h.audio.state.value.copy(
                    bookId = "audio-1",
                    loaded = false,
                    error = true,
                    isPlaying = false,
                )
            settle()
            assertTrue(h.session.state.value.loadError)
            h.session.retryLoad()
            settle()
            assertEquals(listOf("audio-1", "audio-1", "audio-1"), h.audio.played)
        }

    @Test
    fun featureOffStillPlaysCompanionAudioWithoutAskingForSyncStatus() =
        runTest {
            val h = harness(featureOn = false)
            h.session.attach(h.reader)
            h.session.start("audio-1")
            settle()
            h.audio.finishLoad("audio-1")
            settle()
            assertTrue(h.session.state.value.active)
            assertTrue(h.statusCalls.isEmpty())
        }

    @Test
    fun handoffToPlayerKeepsAudioPlayingAndEndsTheCompanion() =
        runTest {
            val h = harness()
            h.session.attach(h.reader)
            h.session.start("audio-1")
            settle()
            h.audio.finishLoad("audio-1")
            settle()
            assertEquals("audio-1", h.session.handoffToPlayer())
            settle()
            assertEquals(0, h.audio.pauses)
            assertEquals(0, h.audio.stops)
            assertTrue(h.audio.state.value.isPlaying)
            assertFalse(h.session.state.value.active)
        }

    @Test
    fun detachFollowWorksBeforeSyncCuesExistAndChunkOneDoesNotYankThePage() =
        runTest {
            val partialMap = readyMap(listOf(cue(118_000, 124_000))).copy(isPartial = true, coverageRatio = 0.3)
            var statusCalls = 0
            val h =
                harness(
                    readStatus = { _, _ ->
                        statusCalls += 1
                        if (statusCalls == 1) {
                            syncStatus(BookSyncStatus.QUEUED, sttAvailable = true, totalChunks = 4)
                        } else {
                            syncStatus(
                                BookSyncStatus.PARTIAL,
                                completedChunks = 1,
                                totalChunks = 4,
                                cueCount = 1,
                                etag = "e1",
                            )
                        }
                    },
                    prepare = { _, _, _ -> syncStatus(BookSyncStatus.QUEUED, totalChunks = 4) },
                    fetchMap = { _, _, _ -> SyncMapFetchResult.Modified(partialMap, "e1") },
                )
            h.session.attach(h.reader)
            h.session.start("audio-1")
            settle()
            h.audio.finishLoad("audio-1", position = 120.0)
            settle()
            assertEquals(ReadAlongFollowState.Following, h.session.state.value.followState)
            h.session.onReaderMoved()
            settle()
            assertEquals(ReadAlongFollowState.Detached, h.session.state.value.followState)
            assertTrue(h.session.state.value.detached)

            advanceTimeBy(READ_ALONG_SYNC_POLL_MS)
            settle()
            assertTrue(h.session.state.value.hasSyncCues)
            assertEquals(ReadAlongFollowState.Detached, h.session.state.value.followState)
            assertTrue(h.session.state.value.detached)
            // Chunk 1 arriving must not turn the page or switch to following.
            val presented = h.reader.presented.lastOrNull()
            assertTrue(presented != null)
            assertFalse(presented!!.followPage)
        }

    @Test
    fun playFromHereLocatesByExcerptSeeksAndNudgesInProgressSync() =
        runTest {
            val h =
                harness(
                    readStatus = { _, _ ->
                        syncStatus(BookSyncStatus.PARTIAL, completedChunks = 1, totalChunks = 4, cueCount = 1, etag = "e1")
                    },
                    fetchMap = { _, _, _ -> SyncMapFetchResult.NotModified },
                    locateAudio = { _, _, _ ->
                        LocateAudioResponse(located = true, positionSeconds = 222.0, probes = 2, score = 0.9)
                    },
                    prepare = { _, _, _ -> syncStatus(BookSyncStatus.QUEUED, totalChunks = 4) },
                )
            h.session.attach(h.reader)
            h.session.start("audio-1")
            settle()
            h.audio.finishLoad("audio-1", position = 120.0)
            settle()
            h.session.onReaderMoved()
            settle()
            assertEquals(ReadAlongFollowState.Detached, h.session.state.value.followState)

            h.reader.excerpt = "Call me Ishmael. Some years ago."
            h.session.playFromHere()
            settle()

            val call = h.locateAudioCalls.single()
            assertEquals("epub-1", call.first)
            assertEquals("audio-1", call.second)
            assertEquals("Call me Ishmael. Some years ago.", call.third)
            assertEquals(222.0, h.audio.seeks.last(), 0.001)
            assertEquals(ReadAlongFollowState.Following, h.session.state.value.followState)
            assertFalse(h.session.state.value.detached)
            assertEquals(ReadAlongNotice.TextPreparing, h.session.state.value.notice)
            val nudge = h.prepareCalls.last()
            assertEquals(222.0, nudge.third.priorityAudioSeconds ?: 0.0, 0.001)
            assertFalse(nudge.third.force)
            assertTrue(
                h.session.state.value.matching
                    .not(),
            )
        }

    @Test
    fun playFromHereUsesApproximatePositionWithAQuietNotice() =
        runTest {
            val h =
                harness(
                    locateAudio = { _, _, _ ->
                        LocateAudioResponse(located = false, approximatePositionSeconds = 310.0)
                    },
                )
            h.reader.excerpt = "Visible page prose"
            h.session.attach(h.reader)
            h.session.start("audio-1")
            settle()
            h.audio.finishLoad("audio-1", position = 120.0)
            settle()
            h.session.onReaderMoved()
            settle()
            h.session.playFromHere()
            settle()
            assertEquals(310.0, h.audio.seeks.last(), 0.001)
            assertEquals(ReadAlongNotice.MovedAudio(310.0, withHours = false), h.session.state.value.notice)
            assertEquals(ReadAlongFollowState.Detached, h.session.state.value.followState)
        }

    @Test
    fun playFromHereFallsBackToProportionalSeekAndNeverReturnsToAudioOnFailure() =
        runTest {
            val h =
                harness(
                    locateAudio = { _, _, _ -> throw NostosError.Offline() },
                )
            h.reader.excerpt = "Visible page prose"
            h.reader.percent = 25.0
            h.session.attach(h.reader)
            h.session.start("audio-1")
            settle()
            h.audio.finishLoad("audio-1", position = 120.0, duration = 600.0)
            settle()
            h.session.onReaderMoved()
            settle()
            h.session.playFromHere()
            settle()
            assertEquals(150.0, h.audio.seeks.last(), 0.001)
            assertEquals(ReadAlongNotice.MovedAudio(150.0, withHours = false), h.session.state.value.notice)
            assertEquals(ReadAlongFollowState.Detached, h.session.state.value.followState)
            assertTrue(h.session.state.value.detached)
            assertTrue(h.audio.pauses == 0)
            assertTrue(h.audio.stops == 0)
        }

    @Test
    fun playFromHereStaysOnThePageWithoutProgressOrDuration() =
        runTest {
            val h =
                harness(
                    locateAudio = { _, _, _ -> throw NostosError.ServerError(503, "Unavailable") },
                )
            h.reader.excerpt = "Visible page prose"
            h.session.attach(h.reader)
            h.session.start("audio-1")
            settle()
            h.audio.finishLoad("audio-1", position = 120.0, duration = 0.0)
            settle()
            h.session.onReaderMoved()
            settle()
            val seeksBefore = h.audio.seeks.size
            h.session.playFromHere()
            settle()
            assertEquals(seeksBefore, h.audio.seeks.size)
            assertEquals(ReadAlongNotice.PageNotFound, h.session.state.value.notice)
            assertEquals(ReadAlongFollowState.Detached, h.session.state.value.followState)
        }

    @Test
    fun startFromCurrentPageUsesTheVisibleSyncCue() =
        runTest {
            val cues = listOf(cue(180_000, 188_000), cue(200_000, 208_000))
            val h =
                harness(
                    readStatus = { _, _ ->
                        syncStatus(BookSyncStatus.READY, cueCount = 2, coverageRatio = 0.95, etag = "e1")
                    },
                    fetchMap = { _, _, _ -> SyncMapFetchResult.Modified(readyMap(cues), "e1") },
                )
            h.reader.visibleCue = cues[1]
            h.session.attach(h.reader)
            h.session.start("audio-1")
            settle()
            h.audio.finishLoad("audio-1", position = 120.0)
            settle()
            assertEquals(200.0, h.audio.seeks.last(), 0.001)
        }

    @Test
    fun startFromCurrentPageLocatesByExcerptAndProportionalWhenNeverStarted() =
        runTest {
            val h =
                harness(
                    locateAudio = { _, _, _ ->
                        LocateAudioResponse(located = true, positionSeconds = 95.0)
                    },
                )
            h.reader.excerpt = "Current page excerpt"
            h.session.attach(h.reader)
            h.session.start("audio-1")
            settle()
            h.audio.finishLoad("audio-1", position = 12.0)
            settle()
            assertEquals(95.0, h.audio.seeks.last(), 0.001)

            val proportional =
                harness(
                    locateAudio = { _, _, _ -> throw NostosError.Offline() },
                    audioDuration = { 1000.0 },
                )
            proportional.reader.excerpt = "Current page excerpt"
            proportional.reader.percent = 30.0
            proportional.session.attach(proportional.reader)
            proportional.session.start("audio-1")
            settle()
            proportional.audio.finishLoad("audio-1", position = 12.0)
            settle()
            assertEquals(300.0, proportional.audio.seeks.last(), 0.001)
        }

    @Test
    fun startKeepsTheCurrentPageWhenSavedAudioIsMeaningfullyAheadAndOffersJump() =
        runTest {
            val h =
                harness(
                    locateAudio = { _, _, _ ->
                        LocateAudioResponse(located = true, positionSeconds = 100.0)
                    },
                    savedAudioPosition = { 500.0 },
                    audioDuration = { 1000.0 },
                )
            h.reader.excerpt = "Current page excerpt"
            h.session.attach(h.reader)
            h.session.start("audio-1")
            settle()
            h.audio.finishLoad("audio-1", position = 500.0, duration = 1000.0)
            settle()
            assertEquals(100.0, h.audio.seeks.last(), 0.001)
            val notice = h.session.state.value.notice
            assertTrue(notice is ReadAlongNotice.AudioAhead)
            assertEquals(500.0, (notice as ReadAlongNotice.AudioAhead).seconds, 0.001)

            h.session.jumpToAheadAudio()
            settle()
            assertEquals(500.0, h.audio.seeks.last(), 0.001)
            assertNull(h.session.state.value.notice)
        }

    @Test
    fun theOfferToJumpAheadGoesAwayByItselfAndIsNotMadeForABookHeardToItsEnd() =
        runTest {
            var saved = 500.0
            val h =
                harness(
                    locateAudio = { _, _, _ -> LocateAudioResponse(located = true, positionSeconds = 100.0) },
                    savedAudioPosition = { saved },
                    audioDuration = { 1000.0 },
                )
            h.reader.excerpt = "Current page excerpt"
            h.session.attach(h.reader)
            h.session.start("audio-1")
            settle()
            h.audio.finishLoad("audio-1", position = 500.0, duration = 1000.0)
            settle()
            assertTrue(h.session.state.value.notice is ReadAlongNotice.AudioAhead)
            advanceTimeBy(16_000)
            settle()
            assertNull(h.session.state.value.notice)

            h.session.stop()
            settle()
            saved = 1000.0
            h.session.start("audio-1")
            settle()
            assertFalse(h.session.state.value.notice is ReadAlongNotice.AudioAhead)
        }

    @Test
    fun startOfflineFallsBackToProportionalAndKeepsPageWhenSavedAudioIsAhead() =
        runTest {
            val h =
                harness(
                    locateAudio = { _, _, _ -> throw NostosError.Offline() },
                    savedAudioPosition = { 500.0 },
                    audioDuration = { 1000.0 },
                )
            h.reader.excerpt = "Current page excerpt"
            h.reader.percent = 30.0
            h.session.attach(h.reader)
            h.session.start("audio-1")
            settle()
            h.audio.finishLoad("audio-1", position = 500.0, duration = 1000.0)
            settle()
            assertEquals(300.0, h.audio.seeks.last(), 0.001)
            val notice = h.session.state.value.notice
            assertTrue(notice is ReadAlongNotice.AudioAhead)
            assertEquals(500.0, (notice as ReadAlongNotice.AudioAhead).seconds, 0.001)
        }

    @Test
    fun refreshStatusAutoStartsSilentBackgroundPrepareWhenSttIsAvailable() =
        runTest {
            var first = true
            val h =
                harness(
                    readStatus = { _, _ ->
                        if (first) {
                            first = false
                            syncStatus(BookSyncStatus.NOT_STARTED, sttAvailable = true)
                        } else {
                            syncStatus(BookSyncStatus.READY, sttAvailable = true, cueCount = 1, coverageRatio = 0.9)
                        }
                    },
                    prepare = { _, _, _ -> syncStatus(BookSyncStatus.QUEUED, sttAvailable = true, totalChunks = 4) },
                    locateAudio = { _, _, _ -> LocateAudioResponse(located = true, positionSeconds = 77.0) },
                )
            h.reader.excerpt = "Page excerpt"
            h.reader.spine = 2
            h.session.attach(h.reader)
            h.session.start("audio-1")
            settle()
            h.audio.finishLoad("audio-1", position = 120.0)
            settle()
            val prepare = h.prepareCalls.single()
            assertEquals("epub-1", prepare.first)
            assertEquals("audio-1", prepare.second)
            assertEquals(2, prepare.third.prioritySpineIndex)
            assertFalse(prepare.third.force)
            assertEquals(ReadAlongNotice.TextPreparing, h.session.state.value.notice)
            assertTrue(h.session.state.value.syncInProgress)
            advanceTimeBy(8_000)
            settle()
            assertNull("the quiet line goes away by itself", h.session.state.value.notice)
        }

    @Test
    fun aBusyTranscriptionServiceIsRetriedWithoutThePersonAndKeepsTheMap() =
        runTest {
            val busy =
                syncStatus(
                    BookSyncStatus.FAILED,
                    cueCount = 2,
                    etag = "etag-1",
                    errorCode = "stt_rate_limited",
                    errorMessage = "Voice transcription is temporarily busy. Try again shortly.",
                )
            var prepares = 0
            val h =
                harness(
                    readStatus = { _, _ -> busy },
                    prepare = { _, _, _ ->
                        prepares++
                        if (prepares < 2) {
                            busy
                        } else {
                            syncStatus(BookSyncStatus.READY, cueCount = 2, coverageRatio = 0.9, etag = "etag-1")
                        }
                    },
                    fetchMap = { _, _, _ -> SyncMapFetchResult.Modified(readyMap(), "etag-1") },
                )
            h.session.attach(h.reader)
            h.session.start("audio-1")
            settle()
            h.audio.finishLoad("audio-1", position = 120.0)
            settle()
            assertEquals("an old failure is retried at once", 1, prepares)
            assertTrue(h.session.state.value.syncWaiting)
            assertNull(h.session.state.value.notice)

            advanceTimeBy(2 * 60_000L + 1)
            settle()
            assertEquals(2, prepares)
            assertFalse(h.session.state.value.syncWaiting)
            assertTrue(h.session.state.value.hasSyncCues)
            assertNull(h.session.state.value.notice)
        }

    @Test
    fun automaticSyncRetriesStopAfterAFewTries() =
        runTest {
            val busy = syncStatus(BookSyncStatus.FAILED, errorCode = "stt_provider_timeout")
            val h = harness(readStatus = { _, _ -> busy }, prepare = { _, _, _ -> busy })
            h.session.attach(h.reader)
            h.session.start("audio-1")
            settle()
            h.audio.finishLoad("audio-1")
            advanceTimeBy(4 * 60 * 60_000L)
            settle()
            assertEquals(5, h.prepareCalls.size)
            assertFalse(h.session.state.value.syncWaiting)
        }

    @Test
    fun aRequestedSyncThatIsRateLimitedSaysItWaitsAndTriesAgain() =
        runTest {
            var limited = true
            val h =
                harness(
                    prepare = { _, _, _ ->
                        if (limited) throw NostosError.RateLimited(retryAfterSeconds = 300)
                        syncStatus(BookSyncStatus.QUEUED, totalChunks = 4)
                    },
                )
            h.session.attach(h.reader)
            h.session.start("audio-1")
            settle()
            h.audio.finishLoad("audio-1")
            settle()
            h.session.prepareSync()
            settle()
            assertEquals(ReadAlongNotice.SyncWaiting, h.session.state.value.notice)
            assertTrue(h.session.state.value.syncWaiting)

            limited = false
            advanceTimeBy(200_000)
            settle()
            assertEquals("the server's wait is respected", 1, h.prepareCalls.size)
            advanceTimeBy(101_000)
            settle()
            assertEquals(2, h.prepareCalls.size)
            assertFalse(h.session.state.value.syncWaiting)
            assertTrue(h.session.state.value.syncInProgress)
        }

    @Test
    fun aLostConnectionDoesNotEndTheStatusCheckOrTheMapDownload() =
        runTest {
            var statusReads = 0
            var mapReads = 0
            val h =
                harness(
                    readStatus = { _, _ ->
                        if (statusReads++ == 0) throw NostosError.Offline()
                        syncStatus(BookSyncStatus.READY, cueCount = 2, coverageRatio = 0.9, etag = "etag-1")
                    },
                    fetchMap = { _, _, _ ->
                        if (mapReads++ == 0) throw NostosError.Timeout()
                        SyncMapFetchResult.Modified(readyMap(), "etag-1")
                    },
                )
            h.session.attach(h.reader)
            h.session.start("audio-1")
            settle()
            h.audio.finishLoad("audio-1")
            settle()
            assertFalse(h.session.state.value.hasSyncCues)

            advanceTimeBy(READ_ALONG_SYNC_POLL_MS + 1)
            settle()
            assertEquals(1, mapReads)
            advanceTimeBy(2_001)
            settle()
            assertTrue(h.session.state.value.hasSyncCues)
        }

    @Test
    fun anEstimatedStartMovesTheAudioToTheOpenPageWhenTheMapArrives() =
        runTest {
            var ready = false
            val h =
                harness(
                    readStatus = { _, _ ->
                        if (ready) {
                            syncStatus(BookSyncStatus.READY, cueCount = 2, coverageRatio = 0.9, etag = "etag-1")
                        } else {
                            syncStatus(BookSyncStatus.PROCESSING, totalChunks = 4)
                        }
                    },
                    fetchMap = { _, _, _ -> SyncMapFetchResult.Modified(readyMap(), "etag-1") },
                )
            h.reader.percent = 50.0
            h.session.attach(h.reader)
            h.session.start("audio-1")
            settle()
            h.audio.finishLoad("audio-1", position = 0.0, duration = 600.0)
            settle()
            assertEquals("half of the book", 300.0, h.audio.seeks.last(), 0.001)

            h.reader.visibleCue = cue(118_000, 124_000)
            ready = true
            advanceTimeBy(READ_ALONG_SYNC_POLL_MS + 1)
            settle()
            assertEquals("the open page wins over the estimate", 118.0, h.audio.seeks.last(), 0.001)
        }

    @Test
    fun aPlaceThePersonChoseIsNotMovedWhenTheMapArrives() =
        runTest {
            var ready = false
            val h =
                harness(
                    readStatus = { _, _ ->
                        if (ready) {
                            syncStatus(BookSyncStatus.READY, cueCount = 2, coverageRatio = 0.9, etag = "etag-1")
                        } else {
                            syncStatus(BookSyncStatus.PROCESSING, totalChunks = 4)
                        }
                    },
                    fetchMap = { _, _, _ -> SyncMapFetchResult.Modified(readyMap(), "etag-1") },
                )
            h.reader.percent = 50.0
            h.session.attach(h.reader)
            h.session.start("audio-1")
            settle()
            h.audio.finishLoad("audio-1", position = 0.0, duration = 600.0)
            settle()
            h.session.skip(-15.0)
            h.reader.visibleCue = cue(118_000, 124_000)
            ready = true
            advanceTimeBy(READ_ALONG_SYNC_POLL_MS + 1)
            settle()
            assertEquals(285.0, h.audio.seeks.last(), 0.001)
        }

    @Test
    fun aLongPreparationIsPolledLessAndLessOften() =
        runTest {
            val h =
                harness(
                    readStatus = { _, _ ->
                        syncStatus(BookSyncStatus.PROCESSING, completedChunks = 1, totalChunks = 90)
                    },
                )
            h.session.attach(h.reader)
            h.session.start("audio-1")
            settle()
            h.audio.finishLoad("audio-1")
            advanceTimeBy(10 * 60_000L)
            settle()
            val calls = h.statusCalls.size
            assertTrue("polled $calls times in ten minutes", calls in 20..30)
            assertEquals(ReadAlongSyncProgress.Chunks(1, 90), h.session.state.value.syncProgress)
        }

    @Test
    fun refreshStatusDoesNotAutoPrepareWithoutStt() =
        runTest {
            val h =
                harness(
                    readStatus = { _, _ ->
                        syncStatus(BookSyncStatus.NOT_STARTED, sttAvailable = false)
                    },
                )
            h.session.attach(h.reader)
            h.session.start("audio-1")
            settle()
            h.audio.finishLoad("audio-1")
            settle()
            assertTrue(h.prepareCalls.isEmpty())
        }

    @Test
    fun followTextToggleStopsHighlightsAndRestoresFollowing() =
        runTest {
            val cues = listOf(cue(118_000, 124_000))
            val h =
                harness(
                    readStatus = { _, _ ->
                        syncStatus(BookSyncStatus.READY, cueCount = 1, coverageRatio = 0.9, etag = "e1")
                    },
                    fetchMap = { _, _, _ -> SyncMapFetchResult.Modified(readyMap(cues), "e1") },
                )
            h.session.attach(h.reader)
            h.session.start("audio-1")
            settle()
            h.audio.finishLoad("audio-1", position = 120.0)
            settle()
            val presentedBefore = h.reader.presented.size
            assertTrue(h.session.state.value.followTextEnabled)

            h.session.setFollowTextEnabled(false)
            settle()
            assertFalse(h.session.state.value.followTextEnabled)
            assertEquals(presentedBefore, h.reader.presented.size)
            assertTrue(h.session.state.value.playing)

            h.session.setFollowTextEnabled(true)
            settle()
            assertTrue(h.session.state.value.followTextEnabled)
            val restored = h.reader.presented.last()
            assertTrue(restored.followPage)
            assertTrue(restored.force)
        }

    @Test
    fun attachToPlayingReattachesWithoutPlayPauseAndCachesMapForHandoff() =
        runTest {
            val cues = listOf(cue(118_000, 124_000))
            val h =
                harness(
                    readStatus = { _, _ ->
                        syncStatus(BookSyncStatus.READY, cueCount = 1, coverageRatio = 0.9, etag = "e1")
                    },
                    fetchMap = { _, _, _ -> SyncMapFetchResult.Modified(readyMap(cues), "e1") },
                )
            h.session.attach(h.reader)
            h.session.start("audio-1")
            settle()
            h.audio.finishLoad("audio-1", position = 120.0)
            settle()
            assertEquals("audio-1", h.session.handoffToPlayer())
            settle()
            val pausedBefore = h.audio.pauses
            val playedBefore = h.audio.played.size
            assertNotNull(h.session.cachedCueFor("audio-1", "epub-1", 120.0))

            h.session.attachToPlaying("audio-1")
            settle()
            assertTrue(h.session.state.value.active)
            assertEquals(pausedBefore, h.audio.pauses)
            assertEquals(playedBefore, h.audio.played.size)
            assertTrue(h.audio.state.value.isPlaying)
            assertTrue(h.reader.presented.isNotEmpty())
        }

    @Test
    fun attachToPlayingStartsTheBookWhenItIsNotLoadedYet() =
        runTest {
            val h = harness()
            h.session.attach(h.reader)
            h.session.attachToPlaying("audio-1")
            settle()
            assertEquals(listOf("audio-1"), h.audio.played)
            assertTrue(h.session.state.value.active)
        }

    @Test
    fun detachedAutoReattachesWhenActiveCueIsVisibleOnScreen() =
        runTest {
            val cues = listOf(cue(10_000, 15_000), cue(15_000, 20_000))
            val h =
                harness(
                    readStatus = { _, _ ->
                        syncStatus(BookSyncStatus.READY, cueCount = 2, coverageRatio = 1.0, etag = "e1")
                    },
                    fetchMap = { _, _, _ -> SyncMapFetchResult.Modified(readyMap(cues), "e1") },
                )
            h.session.attach(h.reader)
            h.session.start("audio-1")
            settle()
            h.audio.finishLoad("audio-1", position = 12.0)
            settle()

            h.reader.nextPresentResult = ReadAlongPresentResult.PresentedOffScreen
            h.session.onReaderMoved()
            settle()
            assertTrue(h.session.state.value.detached)

            // Active cue advances onto the screen the reader is already viewing:
            // auto-reattach clears the detached pill so highlight + pill never collide.
            h.reader.nextPresentResult = ReadAlongPresentResult.PresentedVisible
            h.audio.state.value =
                h.audio.state.value
                    .copy(positionSeconds = 16.0)
            settle()
            assertFalse(h.session.state.value.detached)
            assertEquals(ReadAlongFollowState.Following, h.session.state.value.followState)
        }

    @Test
    fun returnToAudioInCueGapJumpsToNearestCue() =
        runTest {
            val cues = listOf(cue(10_000, 12_000), cue(30_000, 35_000))
            val h =
                harness(
                    readStatus = { _, _ ->
                        syncStatus(BookSyncStatus.READY, cueCount = 2, coverageRatio = 1.0, etag = "e1")
                    },
                    fetchMap = { _, _, _ -> SyncMapFetchResult.Modified(readyMap(cues), "e1") },
                )
            h.session.attach(h.reader)
            h.session.start("audio-1")
            settle()
            // Position 20.0s is inside the long gap between 12s and 30s where lookupSyncCueAtMs returns null.
            h.audio.finishLoad("audio-1", position = 20.0)
            settle()
            h.session.onReaderMoved()
            settle()
            assertTrue(h.session.state.value.detached)

            h.session.returnToAudio()
            settle()
            assertFalse(h.session.state.value.detached)
            val returned = h.reader.presented.last()
            assertTrue(returned.followPage)
            assertTrue(returned.force)
            assertNotNull(returned.cue)
            assertEquals(10_000L, returned.cue?.startMs)
        }

    @Test
    fun failedCuePresentationRetriesAutomatically() =
        runTest {
            val cues = listOf(cue(10_000, 15_000))
            val h =
                harness(
                    readStatus = { _, _ ->
                        syncStatus(BookSyncStatus.READY, cueCount = 1, coverageRatio = 1.0, etag = "e1")
                    },
                    fetchMap = { _, _, _ -> SyncMapFetchResult.Modified(readyMap(cues), "e1") },
                )
            h.reader.presentResults.addLast(ReadAlongPresentResult.Failed)
            h.reader.presentResults.addLast(ReadAlongPresentResult.PresentedVisible)
            h.session.attach(h.reader)
            h.session.start("audio-1")
            settle()
            h.audio.finishLoad("audio-1", position = 12.0)
            settle()
            assertEquals(1, h.reader.presented.size)

            advanceTimeBy(200L)
            runCurrent()
            assertEquals(2, h.reader.presented.size)
            assertTrue(
                h.reader.presented
                    .last()
                    .force,
            )
        }

    @Test
    fun cachedSyncMapSeedsWarmReopenBeforeNetworkResponds() =
        runTest {
            val cues = listOf(cue(118_000, 124_000))
            var offline = false
            val h =
                harness(
                    readStatus = { _, _ ->
                        if (offline) throw NostosError.Offline()
                        syncStatus(BookSyncStatus.READY, cueCount = 1, coverageRatio = 1.0, etag = "e1")
                    },
                    fetchMap = { _, _, _ -> SyncMapFetchResult.Modified(readyMap(cues), "e1") },
                )
            h.session.attach(h.reader)
            h.session.start("audio-1")
            settle()
            h.audio.finishLoad("audio-1", position = 120.0)
            settle()
            assertEquals("audio-1", h.session.handoffToPlayer())
            settle()

            // Even if network is offline on reopen, warm cache immediately highlights.
            offline = true
            val presentedBefore = h.reader.presented.size
            h.session.attachToPlaying("audio-1")
            settle()
            assertTrue(h.session.state.value.hasSyncCues)
            assertTrue(h.reader.presented.size > presentedBefore)
        }

    @Test
    fun startSameAudioIdWhileDetachedReattachesAndClearsNotice() =
        runTest {
            val cues = listOf(cue(10_000, 15_000))
            val h =
                harness(
                    readStatus = { _, _ ->
                        syncStatus(BookSyncStatus.READY, cueCount = 1, coverageRatio = 1.0, etag = "e1")
                    },
                    fetchMap = { _, _, _ -> SyncMapFetchResult.Modified(readyMap(cues), "e1") },
                )
            h.session.attach(h.reader)
            h.session.start("audio-1")
            settle()
            h.audio.finishLoad("audio-1", position = 12.0)
            settle()
            h.session.onReaderMoved()
            settle()
            assertTrue(h.session.state.value.detached)

            h.session.start("audio-1")
            settle()
            assertFalse(h.session.state.value.detached)
            assertEquals(ReadAlongFollowState.Following, h.session.state.value.followState)
        }
}
