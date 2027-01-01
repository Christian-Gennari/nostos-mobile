package page.nostos.app.readalong

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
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
import page.nostos.shared.readaloud.lookupByAudioMs
import page.nostos.shared.readaloud.lookupNearestSyncCueAtMs
import page.nostos.shared.readaloud.lookupSyncCueAtMs
import kotlin.math.abs
import kotlin.math.roundToLong

/** Seconds the saved audiobook spot must be ahead before start keeps the page. */
private const val START_AHEAD_MIN_SECONDS = 60.0

/** Fraction of the audiobook duration the saved spot must be ahead. */
private const val START_AHEAD_MIN_FRACTION = 0.02

/** Cap on-demand locate-audio waits so Play from here / Start never feels hung. */
private const val LOCATE_AUDIO_TIMEOUT_MS = 2_500L

/** Retry cadence when a cue presentation fails transiently (e.g. WebView script not ready). */
private const val PRESENT_RETRY_DELAY_MS = 140L
private const val PRESENT_MAX_RETRIES = 2

/** How much longer each poll waits when nothing changed on the server. */
private const val POLL_GROWTH = 1.5

/** Waits before a sync that failed for now is asked for again. */
private val SYNC_RETRY_DELAYS_MS = listOf(2 * 60_000L, 5 * 60_000L, 15 * 60_000L, 30 * 60_000L)

/** Waits before a map that could not be loaded is asked for again. */
private val MAP_RETRY_DELAYS_MS = listOf(2_000L, 6_000L, 20_000L, 60_000L)

/** While a start place is only an estimate, how long the audio may still move to the open page. */
private const val START_REALIGN_WINDOW_SECONDS = 180.0

/** A start this close to the open page is good enough to leave alone. */
private const val START_REALIGN_MIN_SECONDS = 5.0

/** How long a line that only informs stays before it goes away by itself. */
private const val PASSING_NOTICE_MS = 7_000L

/** A line that also offers a button stays longer. */
private const val OFFER_NOTICE_MS = 15_000L

/** A saved audio place this close to the end means the book was heard to its end. */
private const val AUDIO_END_SECONDS = 2.0

/** Failures of the transcription service that pass by themselves. */
private val PASSING_SYNC_ERRORS = setOf("stt_rate_limited", "stt_provider_timeout", "stt_provider_error")

/** True when the server has a map to load for this pair, even after a failed run. */
private val BookSyncStatusDto.hasMap: Boolean
    get() = status != BookSyncStatus.NOT_STARTED && !stale && cueCount > 0

private val BookSyncStatusDto.failedForNow: Boolean
    get() = status == BookSyncStatus.FAILED && sttAvailable && errorCode in PASSING_SYNC_ERRORS

/** True when the same request can work a moment later. */
private fun Throwable.passes(): Boolean =
    when (this) {
        is NostosError.Offline,
        is NostosError.NotFound,
        is NostosError.Timeout,
        is NostosError.RateLimited,
        -> true

        is NostosError.ServerError -> status >= 500

        else -> false
    }

/**
 * Drives the paired companion audiobook inside an EPUB or PDF reader.
 *
 * Ported from the web reader's `ReadAlongController` and reader-shell wiring:
 * the one process-wide audiobook player is the sound source, so downloaded
 * audio plays from the phone and other books stream as before; starting stops
 * read aloud and the other way round. Sync status is checked without cost on
 * start, a map is loaded when ready and a silent background prepare starts
 * around the current place when the server has speech-to-text. A busy
 * transcription service or a lost connection never needs the person: the
 * session keeps the map it has and tries again by itself.
 */
class ReadAlongSession(
    private val scope: CoroutineScope,
    private val audio: ReadAlongAudio,
    private val featureEnabled: suspend () -> Boolean,
    private val readStatus: suspend (textBookId: String, audioBookId: String) -> BookSyncStatusDto,
    private val prepareSync: suspend (textBookId: String, audioBookId: String, request: PrepareBookSyncRequest) -> BookSyncStatusDto,
    private val fetchMap: suspend (textBookId: String, audioBookId: String, ifNoneMatch: String?) -> SyncMapFetchResult,
    private val locateAudio: suspend (textBookId: String, targetBookId: String, excerpt: String) -> LocateAudioResponse = { _, _, _ ->
        throw NostosError.Offline()
    },
    private val locateText: suspend (
        audioBookId: String,
        targetBookId: String,
        positionSeconds: Double,
    ) -> LocateTextResponse = { _, _, _ ->
        throw NostosError.Offline()
    },
    private val savedAudioPosition: suspend (audioBookId: String) -> Double? = { null },
    private val audioDuration: suspend (audioBookId: String) -> Double? = { null },
    private val stopReadAloud: () -> Unit = {},
    private val pollIntervalMillis: Long = READ_ALONG_SYNC_POLL_MS,
) {
    private val sessionJob = SupervisorJob(scope.coroutineContext[Job])
    private val sessionScope = CoroutineScope(scope.coroutineContext + sessionJob)

    private var attachedReader: ReadAlongReader? = null

    private val activeBookId = MutableStateFlow<String?>(null)
    private val followState = MutableStateFlow(ReadAlongFollowState.Following)
    private val followTextEnabled = MutableStateFlow(true)
    private val returnTrigger = MutableStateFlow(0)
    private val attachment = MutableStateFlow(0)
    private val attached = MutableStateFlow(false)

    private val syncStatus = MutableStateFlow<BookSyncStatusDto?>(null)
    private val syncMap = MutableStateFlow<SyncMapDocumentDto?>(null)
    private val syncPreparing = MutableStateFlow(false)
    private val syncWaiting = MutableStateFlow(false)
    private val notice = MutableStateFlow<ReadAlongNotice?>(null)
    private val matching = MutableStateFlow(false)

    private var syncEtag: String? = null
    private var syncGeneration = 0
    private var startGeneration = 0
    private var pollJob: Job? = null
    private var pollDelayMillis = pollIntervalMillis
    private var mapJob: Job? = null
    private var mapJobEtag: String? = null
    private var syncRetries = 0
    private var preparingNoticeShown = false
    private var presentationJob: Job? = null
    private var prefetchJob: Job? = null
    private var syncUserInitiated = false
    private var autoPrepareRequested = false
    private var waitingForLoad = false
    private var lastPresentedTrigger = 0
    private var pendingStartSeekSeconds: Double? = null
    private var pendingProportionalPercent: Double? = null
    private var aheadAudioSeconds: Double? = null

    /** Where the audio started when that place was only estimated from the open page. */
    private var estimatedStartSeconds: Double? = null
    private var lookupIntent: LookupIntent = LookupIntent.Continue

    /** The last loaded map, kept for instant warm reopen and audio-to-text handoff. */
    private var cachedMap: SyncMapDocumentDto? = null
    private var cachedMapEtag: String? = null
    private var cachedMapTextBookId: String? = null
    private var cachedMapAudioBookId: String? = null

    private data class FollowSettings(
        val follow: ReadAlongFollowState,
        val enabled: Boolean,
    )

    private data class LocalState(
        val player: PlayerUiState,
        val bookId: String?,
        val follow: ReadAlongFollowState,
        val matching: Boolean,
        val preparing: Boolean,
        val waiting: Boolean,
        val followEnabled: Boolean,
    )

    private val followSettings =
        combine(followState, followTextEnabled) { follow, enabled ->
            FollowSettings(follow, enabled)
        }

    private data class SyncActivity(
        val preparing: Boolean,
        val waiting: Boolean,
    )

    private val syncActivity =
        combine(syncPreparing, syncWaiting) { preparing, waiting -> SyncActivity(preparing, waiting) }

    private val localState =
        combine(audio.state, activeBookId, followSettings, matching, syncActivity) { player, bookId, settings, isMatching, sync ->
            LocalState(
                player = player,
                bookId = bookId,
                follow = settings.follow,
                matching = isMatching,
                preparing = sync.preparing,
                waiting = sync.waiting,
                followEnabled = settings.enabled,
            )
        }

    /** What the companion bar draws. */
    val state: StateFlow<ReadAlongUiState> =
        combine(localState, syncStatus, syncMap, notice, attached) { local, status, map, currentNotice, isAttached ->
            val bookId = local.bookId
            val active = bookId != null
            val mine = active && local.player.bookId == bookId
            val loadError = mine && local.player.error
            val loaded = mine && local.player.loaded && !local.player.error
            val loading = active && !loaded && !loadError
            val cues = map?.cues.orEmpty()
            val hasCues = cues.isNotEmpty()
            ReadAlongUiState(
                available = isAttached,
                active = active,
                audioBookId = bookId,
                playing = loaded && local.player.isPlaying,
                loading = loading,
                loadError = loadError,
                currentTime = if (loaded) local.player.positionSeconds else 0.0,
                duration = if (loaded) local.player.durationSeconds else 0.0,
                rate = if (loaded) local.player.playbackRate.toDouble() else 1.0,
                currentChapter =
                    if (loaded) {
                        local.player.chapters
                            .getOrNull(local.player.currentChapterIndex)
                            ?.title
                            ?.takeIf { it.isNotBlank() }
                    } else {
                        null
                    },
                notice = currentNotice,
                matching = local.matching,
                followState = local.follow,
                syncStatus = status,
                hasSyncCues = hasCues,
                syncPreparing = local.preparing,
                syncWaiting = local.waiting,
                detached = active && local.followEnabled && local.follow == ReadAlongFollowState.Detached,
                followTextEnabled = local.followEnabled,
            )
        }.stateIn(sessionScope, SharingStarted.Eagerly, ReadAlongUiState())

    private data class ActivePresentation(
        val run: Boolean,
        val cue: SyncMapCueDto?,
        val followPage: Boolean,
        val trigger: Int,
    )

    private data class Presentation(
        val run: Boolean,
        val cue: SyncMapCueDto?,
        val followPage: Boolean,
        val trigger: Int,
        val attachment: Int,
    )

    init {
        sessionScope.launch { clearPassingNotices() }
        // If the person starts another audiobook from the library or player,
        // the companion session ends without stopping that other book.
        sessionScope.launch {
            audio.state.collect { player ->
                val bookId = activeBookId.value ?: return@collect
                if (waitingForLoad && player.bookId == bookId) {
                    waitingForLoad = false
                    if (!player.loaded) return@collect
                }
                if (player.bookId == bookId && player.loaded && !player.error) {
                    val pendingSeek = pendingStartSeekSeconds
                    if (pendingSeek != null) {
                        pendingStartSeekSeconds = null
                        seekPlayback(pendingSeek)
                    }
                    val proportional = pendingProportionalPercent
                    if (proportional != null && player.durationSeconds > 0.0) {
                        pendingProportionalPercent = null
                        val start = (proportional.coerceIn(0.0, 100.0) / 100.0) * player.durationSeconds
                        estimatedStartSeconds = start
                        seekPlayback(start)
                    }
                }
                if (!waitingForLoad &&
                    player.bookId != null &&
                    player.bookId != bookId &&
                    (player.loaded || player.loading || player.error)
                ) {
                    stopInternal(stopAudio = false)
                }
            }
        }
        // Drive the reader's sentence mark and page turns from the active cue.
        val activePresentation =
            combine(
                audio.state,
                activeBookId,
                syncMap,
                followSettings,
                returnTrigger,
            ) { player, bookId, map, settings, trigger ->
                val cues = map?.cues.orEmpty()
                val running =
                    settings.enabled &&
                        bookId != null &&
                        player.bookId == bookId &&
                        player.loaded &&
                        !player.error &&
                        cues.isNotEmpty()
                val audioMs = player.positionSeconds * 1000.0
                val forceTrigger = trigger != lastPresentedTrigger
                val cue =
                    if (running) {
                        lookupSyncCueAtMs(cues, audioMs)
                            ?: if (forceTrigger) lookupNearestSyncCueAtMs(cues, audioMs) else null
                    } else {
                        null
                    }
                ActivePresentation(
                    run = running,
                    cue = cue,
                    followPage = settings.enabled && settings.follow == ReadAlongFollowState.Following,
                    trigger = trigger,
                )
            }
        sessionScope.launch {
            combine(activePresentation, attachment) { active, attachedAt ->
                Presentation(
                    run = active.run,
                    cue = active.cue,
                    followPage = active.followPage,
                    trigger = active.trigger,
                    attachment = attachedAt,
                )
            }.distinctUntilChanged().collect { presentation ->
                val reader = attachedReader ?: return@collect
                presentationJob?.cancel()
                if (!presentation.run) {
                    reader.end()
                    return@collect
                }
                val force = presentation.trigger != lastPresentedTrigger
                if (force) lastPresentedTrigger = presentation.trigger
                reader.setActive(true)
                presentationJob =
                    sessionScope.launch {
                        var attempt = 0
                        var forceNow = force
                        while (true) {
                            val result =
                                reader.presentCue(
                                    presentation.cue,
                                    presentation.followPage,
                                    forceNow,
                                )
                            if (result == ReadAlongPresentResult.PresentedVisible &&
                                !presentation.followPage &&
                                followState.value == ReadAlongFollowState.Detached
                            ) {
                                // The spoken cue is already visible on screen; re-attach so the
                                // detached pill never lingers right over an active highlight.
                                followState.value = ReadAlongFollowState.Following
                                return@launch
                            }
                            if (result != ReadAlongPresentResult.Failed || attempt >= PRESENT_MAX_RETRIES) {
                                return@launch
                            }
                            attempt++
                            forceNow = true
                            delay(PRESENT_RETRY_DELAY_MS)
                        }
                    }
            }
        }
    }

    /**
     * Makes the open reader available to the companion bar. A new reader may
     * attach before the old one is destroyed; the new one wins and the
     * playing companion keeps playing.
     */
    fun attach(source: ReadAlongReader?) {
        if (source === attachedReader) return
        presentationJob?.cancel()
        attachedReader?.end()
        attachedReader = source
        attached.value = source != null
        attachment.value += 1
        resetSyncState()
        startGeneration++
        waitingForLoad = false
        followState.value = ReadAlongFollowState.Following
        followTextEnabled.value = true
        pendingStartSeekSeconds = null
        pendingProportionalPercent = null
        aheadAudioSeconds = null
        notice.value = null
        matching.value = false
        val currentAudio = activeBookId.value
        if (currentAudio != null && source != null && source.canSyncText()) {
            seedSyncMapFromCache(source.textBookId(), currentAudio)
            refreshSyncStatus()
        }
    }

    /**
     * Quietly warms the sync map in memory when a paired ebook opens, so
     * tapping Listen highlights the current sentence without waiting on two
     * sequential network calls.
     */
    fun prefetchSyncMap(
        textBookId: String,
        audioBookId: String,
    ) {
        if (textBookId.isBlank() || audioBookId.isBlank()) return
        if (cachedMap != null && cachedMapTextBookId == textBookId && cachedMapAudioBookId == audioBookId) return
        prefetchJob?.cancel()
        prefetchJob =
            sessionScope.launch {
                if (!featureOn()) return@launch
                val status = safely { readStatus(textBookId, audioBookId) } ?: return@launch
                if (!status.hasMap) return@launch
                val ifNoneMatch =
                    if (cachedMapTextBookId == textBookId && cachedMapAudioBookId == audioBookId) {
                        cachedMapEtag
                    } else {
                        null
                    }
                val result = safely { fetchMap(textBookId, audioBookId, ifNoneMatch) } ?: return@launch
                if (result is SyncMapFetchResult.Modified) {
                    cachedMap = result.map
                    cachedMapEtag = result.etag ?: status.etag
                    cachedMapTextBookId = textBookId
                    cachedMapAudioBookId = audioBookId
                    if (activeBookId.value == audioBookId &&
                        attachedReader?.textBookId() == textBookId &&
                        syncMap.value == null
                    ) {
                        syncMap.value = result.map
                        syncEtag = cachedMapEtag
                    }
                }
            }
    }

    /**
     * The reader of [source] closed. Another reader may have attached first;
     * that one stays. Closing the last reader ends the companion and stops
     * its playback.
     */
    fun detach(source: ReadAlongReader?) {
        if (source == null || source !== attachedReader) return
        stopInternal(stopAudio = true)
        attachedReader = null
        attached.value = false
        attachment.value += 1
    }

    /** From the Listen while reading sheet, inside the tap so the audio can start. */
    fun start(
        audioBookId: String,
        lookupIntent: LookupIntent = LookupIntent.Continue,
    ) {
        if (audioBookId.isBlank()) return
        val reader = attachedReader ?: return
        this.lookupIntent = lookupIntent
        if (activeBookId.value == audioBookId) {
            stopReadAloud()
            followState.value = ReadAlongFollowState.Following
            followTextEnabled.value = true
            aheadAudioSeconds = null
            notice.value = null
            returnTrigger.value += 1
            waitingForLoad = true
            audio.playBook(audioBookId, lookupIntent = lookupIntent)
            if (reader.canSyncText()) {
                seedSyncMapFromCache(reader.textBookId(), audioBookId)
                if (syncMap.value == null) refreshSyncStatus()
            }
            return
        }
        // Save the previous companion at once before loading another edition.
        if (activeBookId.value != null) audio.pause()
        stopReadAloud()
        presentationJob?.cancel()
        reader.end()
        resetSyncState()
        val generation = ++startGeneration
        followState.value = ReadAlongFollowState.Following
        followTextEnabled.value = true
        returnTrigger.value = 0
        lastPresentedTrigger = 0
        notice.value = null
        matching.value = false
        pendingStartSeekSeconds = null
        pendingProportionalPercent = null
        aheadAudioSeconds = null
        activeBookId.value = audioBookId
        waitingForLoad = true
        if (reader.canSyncText()) {
            seedSyncMapFromCache(reader.textBookId(), audioBookId)
        }
        audio.playBook(audioBookId, lookupIntent = lookupIntent)
        if (reader.canSyncText()) refreshSyncStatus()
        startFromCurrentPage(audioBookId, reader, generation)
    }

    /**
     * Re-attaches the companion to an audiobook that is already playing, used
     * when the player opens its paired ebook without pausing playback.
     */
    fun attachToPlaying(
        audioBookId: String,
        lookupIntent: LookupIntent = LookupIntent.Continue,
    ) {
        if (audioBookId.isBlank()) return
        val reader = attachedReader ?: return
        this.lookupIntent = lookupIntent
        val player = audio.state.value
        if (player.bookId != audioBookId || (!player.loaded && !player.loading)) {
            start(audioBookId, lookupIntent)
            return
        }
        if (activeBookId.value == audioBookId) {
            followState.value = ReadAlongFollowState.Following
            followTextEnabled.value = true
            aheadAudioSeconds = null
            notice.value = null
            returnTrigger.value += 1
            if (reader.canSyncText()) {
                seedSyncMapFromCache(reader.textBookId(), audioBookId)
                if (syncStatus.value == null) refreshSyncStatus()
            }
            return
        }
        stopReadAloud()
        presentationJob?.cancel()
        reader.end()
        resetSyncState()
        startGeneration++
        followState.value = ReadAlongFollowState.Following
        followTextEnabled.value = true
        returnTrigger.value += 1
        lastPresentedTrigger = 0
        notice.value = null
        matching.value = false
        pendingStartSeekSeconds = null
        pendingProportionalPercent = null
        aheadAudioSeconds = null
        activeBookId.value = audioBookId
        waitingForLoad = false
        if (reader.canSyncText()) {
            seedSyncMapFromCache(reader.textBookId(), audioBookId)
            refreshSyncStatus()
        }
    }

    /** Closes the companion from its bar: saves progress, clears the mark and stops audio. */
    fun stop() {
        stopInternal(stopAudio = true)
    }

    /** Starting read aloud calls this: the companion steps aside and saves. */
    fun stopForReadAloud() {
        if (activeBookId.value != null) stopInternal(stopAudio = true)
    }

    private fun stopInternal(stopAudio: Boolean) {
        val bookId = activeBookId.value
        startGeneration++
        resetSyncState()
        presentationJob?.cancel()
        presentationJob = null
        attachedReader?.end()
        if (stopAudio && bookId != null && audio.state.value.bookId == bookId) {
            audio.stop()
        }
        activeBookId.value = null
        followState.value = ReadAlongFollowState.Following
        followTextEnabled.value = true
        returnTrigger.value = 0
        lastPresentedTrigger = 0
        pendingStartSeekSeconds = null
        pendingProportionalPercent = null
        aheadAudioSeconds = null
        lookupIntent = LookupIntent.Continue
        waitingForLoad = false
        notice.value = null
        matching.value = false
    }

    fun togglePlay() {
        if (activeBookId.value == null) return
        if (audio.state.value.error) {
            retryLoad()
            return
        }
        audio.togglePlayPause()
    }

    fun skip(deltaSeconds: Double) {
        if (activeBookId.value == null) return
        seekTo(currentPositionSeconds() + deltaSeconds)
    }

    fun seekTo(seconds: Double) {
        if (activeBookId.value == null) return
        estimatedStartSeconds = null
        val player = audio.state.value
        val duration = if (player.bookId == activeBookId.value) player.durationSeconds else 0.0
        val target =
            when {
                !seconds.isFinite() -> 0.0
                duration > 0.0 -> seconds.coerceIn(0.0, duration)
                else -> seconds.coerceAtLeast(0.0)
            }
        seekPlayback(target)
    }

    private fun seekPlayback(seconds: Double) {
        val bookId = activeBookId.value ?: return
        val player = audio.state.value
        if (player.bookId != bookId || !player.loaded || player.error) {
            pendingStartSeekSeconds = seconds
            return
        }
        audio.seekTo(seconds, persist = lookupIntent != LookupIntent.Lookup)
    }

    fun setRate(rate: Double) {
        if (activeBookId.value == null) return
        audio.setSpeed(rate.toFloat())
    }

    fun retryLoad() {
        val bookId = activeBookId.value ?: return
        notice.value = null
        waitingForLoad = true
        audio.playBook(bookId, lookupIntent = lookupIntent)
    }

    fun dismissNotice() {
        notice.value = null
        aheadAudioSeconds = null
    }

    /** Jump to the saved audiobook place offered when start kept the current page. */
    fun jumpToAheadAudio() {
        val seconds = aheadAudioSeconds ?: return
        if (activeBookId.value == null) return
        aheadAudioSeconds = null
        notice.value = null
        seekTo(seconds)
        followState.value = ReadAlongFollowState.Following
        followTextEnabled.value = true
        returnTrigger.value += 1
    }

    /**
     * From the bar's options menu: ends the companion and returns the audiobook
     * id for the host to open in the full player. Playback continues without a
     * pause for a seamless handoff.
     */
    fun handoffToPlayer(): String? {
        val audioBookId = activeBookId.value ?: return null
        stopInternal(stopAudio = false)
        return audioBookId
    }

    /** Cancels the session's own collectors when the app graph is replaced. */
    fun close() {
        stopInternal(stopAudio = false)
        sessionJob.cancel()
    }

    fun detachFollow() {
        if (activeBookId.value == null) return
        if (!followTextEnabled.value) return
        followState.value = ReadAlongFollowState.Detached
    }

    /** Called by the reader when the person moved it themselves while following. */
    fun onReaderMoved() {
        detachFollow()
    }

    fun returnToAudio() {
        if (activeBookId.value == null) return
        followTextEnabled.value = true
        followState.value = ReadAlongFollowState.Following
        returnTrigger.value += 1
    }

    /** Turns live sentence highlighting and page turns on or off for this session. */
    fun setFollowTextEnabled(enabled: Boolean) {
        if (activeBookId.value == null) return
        if (followTextEnabled.value == enabled) return
        followTextEnabled.value = enabled
        followState.value = ReadAlongFollowState.Following
        if (enabled) returnTrigger.value += 1
    }

    fun toggleFollowText() {
        setFollowTextEnabled(!followTextEnabled.value)
    }

    /** Seeks the audiobook to a synced cue and re-attaches auto-following. */
    fun seekToSyncedCue(cue: SyncMapCueDto) {
        if (activeBookId.value == null) return
        seekTo(cue.startMs / 1000.0)
        followTextEnabled.value = true
        followState.value = ReadAlongFollowState.Following
        returnTrigger.value += 1
    }

    /**
     * One-tap "Match page to audio": finds the sentence at the audio playhead
     * in the prepared sync map and shows it in the open book.
     */
    fun matchPageToAudio() {
        val audioId = activeBookId.value ?: return
        val reader = attachedReader ?: return
        if (matching.value) return
        val cues = syncMap.value?.cues.orEmpty()
        val cue = lookupByAudioMs(cues, (currentPositionSeconds() * 1000.0).roundToLong())
        if (cue == null) {
            notice.value = ReadAlongNotice.AudioMomentNotFound
            return
        }
        notice.value = null
        matching.value = true
        sessionScope.launch {
            try {
                if (activeBookId.value != audioId) return@launch
                reader.setActive(true)
                reader.presentCue(cue, followPage = true, force = true)
            } finally {
                matching.value = false
            }
        }
    }

    /**
     * One-tap "Match audio to page": finds the cue on the visible page in the
     * prepared map and moves the audiobook there.
     */
    fun matchAudioToPage() {
        if (activeBookId.value == null || matching.value) return
        sessionScope.launch { matchAudioToPageNow() }
    }

    /**
     * From the detached pill: jump the audio to the visible page. Uses the
     * prepared map, then the server's on-demand locate-audio lookup, then a
     * proportional estimate. Never yanks the person back to the old audio spot.
     */
    fun playFromHere() {
        val audioId = activeBookId.value ?: return
        if (matching.value) return
        sessionScope.launch {
            val reader = attachedReader ?: return@launch
            val cue = safely { reader.cueAtVisiblePage(syncMap.value?.cues.orEmpty()) }
            if (activeBookId.value != audioId) return@launch
            if (cue != null) {
                seekToSyncedCue(cue)
                return@launch
            }
            matching.value = true
            try {
                val textId = reader.textBookId().takeIf { it.isNotBlank() }
                val excerpt = if (textId != null && reader.canSyncText()) safely { reader.visibleExcerpt() } else null
                var handled = false
                if (textId != null && !excerpt.isNullOrBlank()) {
                    val response = callLocateAudio(textId, audioId, excerpt)
                    if (activeBookId.value != audioId) return@launch
                    val exact =
                        response
                            ?.takeIf { it.located }
                            ?.positionSeconds
                            ?.takeIf { it.isFinite() && it >= 0.0 }
                    if (exact != null) {
                        seekTo(exact)
                        followTextEnabled.value = true
                        followState.value = ReadAlongFollowState.Following
                        returnTrigger.value += 1
                        nudgeSync(exact)
                        handled = true
                    } else {
                        val approximate =
                            response
                                ?.approximatePositionSeconds
                                ?.takeIf { it.isFinite() && it >= 0.0 }
                        if (approximate != null) {
                            seekTo(approximate)
                            notice.value = ReadAlongNotice.MovedAudio(approximate, withHours())
                            handled = true
                        }
                    }
                }
                if (!handled && activeBookId.value == audioId) {
                    val percent = safely { reader.progressPercent() }
                    val player = audio.state.value
                    val duration = if (player.bookId == audioId) player.durationSeconds else 0.0
                    if (percent != null && duration > 0.0) {
                        val target = (percent.coerceIn(0.0, 100.0) / 100.0) * duration
                        seekTo(target)
                        notice.value = ReadAlongNotice.MovedAudio(target, withHours())
                    } else {
                        notice.value = ReadAlongNotice.PageNotFound
                    }
                }
            } finally {
                matching.value = false
            }
        }
    }

    private suspend fun matchAudioToPageNow() {
        val audioId = activeBookId.value ?: return
        if (matching.value) return
        matching.value = true
        notice.value = null
        try {
            val reader = attachedReader ?: return
            if (!reader.hasReadableText()) {
                if (activeBookId.value == audioId) notice.value = ReadAlongNotice.PageTextNotFound
                return
            }
            val cue = reader.cueAtVisiblePage(syncMap.value?.cues.orEmpty())
            if (activeBookId.value != audioId) return
            if (cue != null) {
                val seconds = cue.startMs / 1000.0
                seekTo(seconds)
                notice.value = ReadAlongNotice.MovedAudio(seconds, withHours())
            } else {
                notice.value = ReadAlongNotice.PageNotFound
            }
        } finally {
            matching.value = false
        }
    }

    /**
     * Opt-in action: generates or regenerates the sync map, starting around
     * the current audio position. Silent background calls keep their refusals
     * quiet; a nudge updates the priority of an in-progress job.
     */
    fun prepareSync(
        prioritySpineIndex: Int? = null,
        priorityAudioSeconds: Double? = null,
        silent: Boolean = false,
        nudge: Boolean = false,
    ) {
        val reader = attachedReader ?: return
        val audioId = activeBookId.value ?: return
        if (!reader.canSyncText()) return
        if (syncPreparing.value && !nudge) return
        val textId = reader.textBookId().takeIf { it.isNotBlank() } ?: return
        val current = syncStatus.value
        if (nudge && current != null && !current.stale && current.status == BookSyncStatus.READY) return
        if (nudge && current != null && !current.sttAvailable && current.status == BookSyncStatus.NOT_STARTED) return
        val force =
            when {
                current?.stale == true -> true
                current?.status == BookSyncStatus.FAILED -> true
                nudge -> false
                current?.status == BookSyncStatus.READY -> true
                else -> false
            }
        val position =
            priorityAudioSeconds?.takeIf { it.isFinite() && it >= 0.0 }
                ?: currentPositionSeconds()
        val generation = ++syncGeneration
        clearSyncPoll()
        pollDelayMillis = pollIntervalMillis
        syncWaiting.value = false
        syncPreparing.value = true
        syncUserInitiated = !silent
        if (!silent) notice.value = null
        val spine = prioritySpineIndex ?: reader.currentSpineIndex()
        sessionScope.launch {
            try {
                val status =
                    prepareSync(
                        textId,
                        audioId,
                        PrepareBookSyncRequest(
                            priorityAudioSeconds = position.takeIf { it.isFinite() && it >= 0.0 },
                            prioritySpineIndex = spine?.takeIf { it >= 0 },
                            force = force,
                        ),
                    )
                if (generation != syncGeneration || activeBookId.value != audioId) return@launch
                applySyncStatus(status, textId, audioId, generation)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Throwable) {
                if (generation != syncGeneration || activeBookId.value != audioId) return@launch
                syncUserInitiated = false
                val serviceMissing = (error as? NostosError.ServerError)?.status == 503
                when {
                    // The job itself still runs; only this request failed.
                    current?.inProgress == true -> {
                        scheduleSyncPoll(textId, audioId, generation)
                    }

                    error.passes() && !serviceMissing -> {
                        if (!silent) notice.value = ReadAlongNotice.SyncWaiting
                        scheduleSyncRetry(generation, (error as? NostosError.RateLimited)?.retryAfterSeconds)
                    }

                    !silent -> {
                        notice.value =
                            if (serviceMissing) ReadAlongNotice.SyncTranscriptionUnavailable else ReadAlongNotice.SyncRefused
                    }
                }
            } finally {
                if (generation == syncGeneration) syncPreparing.value = false
            }
        }
    }

    private fun nudgeSync(priorityAudioSeconds: Double) {
        val current = syncStatus.value
        val shouldNudge =
            current == null ||
                current.inProgress ||
                current.stale ||
                current.status == BookSyncStatus.NOT_STARTED ||
                current.status == BookSyncStatus.FAILED
        if (!shouldNudge) return
        prepareSync(priorityAudioSeconds = priorityAudioSeconds, silent = true, nudge = true)
    }

    /** Visible prose excerpt of the attached reader for [textBookId], for edition handoff. */
    suspend fun visibleExcerptFor(textBookId: String): String? {
        val reader = attachedReader ?: return null
        if (reader.textBookId() != textBookId) return null
        return safely { reader.visibleExcerpt() }
    }

    /** How far the attached reader of [textBookId] is on the page shown now, also while looking something up. */
    fun progressPercentFor(textBookId: String): Double? =
        attachedReader
            ?.takeIf { it.textBookId() == textBookId }
            ?.progressPercent()
            ?.takeIf { it.isFinite() }

    /** A cue from the last loaded map for the audio-to-text handoff, if it covers the moment. */
    fun cachedCueFor(
        audioBookId: String,
        textBookId: String,
        positionSeconds: Double,
    ): SyncMapCueDto? {
        val map = cachedMap ?: return null
        if (cachedMapAudioBookId != audioBookId || cachedMapTextBookId != textBookId) return null
        if (!positionSeconds.isFinite() || positionSeconds < 0.0) return null
        return lookupByAudioMs(map.cues, (positionSeconds * 1000.0).roundToLong())
    }

    private fun startFromCurrentPage(
        audioId: String,
        reader: ReadAlongReader,
        generation: Int,
    ) {
        sessionScope.launch {
            val saved = safely { savedAudioPosition(audioId) }?.takeIf { it.isFinite() && it >= 0.0 }
            val duration = safely { audioDuration(audioId) }?.takeIf { it.isFinite() && it > 0.0 }
            val percent = safely { reader.progressPercent() }?.takeIf { it.isFinite() }?.coerceIn(0.0, 100.0)
            val cachedCues =
                cachedMap
                    ?.takeIf { cachedMapAudioBookId == audioId && cachedMapTextBookId == reader.textBookId() }
                    ?.cues
            val visibleCue = safely { reader.cueAtVisiblePage(syncMap.value?.cues ?: cachedCues.orEmpty()) }
            if (!startIsCurrent(generation, audioId)) return@launch
            var estimated = false
            var target = visibleCue?.startMs?.let { it / 1000.0 }?.takeIf { it.isFinite() && it >= 0.0 }
            if (target == null) {
                val textId = reader.textBookId().takeIf { it.isNotBlank() }
                val excerpt = if (textId != null && reader.canSyncText()) safely { reader.visibleExcerpt() } else null
                if (textId != null && !excerpt.isNullOrBlank()) {
                    val response = callLocateAudio(textId, audioId, excerpt)
                    if (!startIsCurrent(generation, audioId)) return@launch
                    val exact =
                        response
                            ?.takeIf { it.located }
                            ?.positionSeconds
                            ?.takeIf { it.isFinite() && it >= 0.0 }
                    if (exact != null) {
                        target = exact
                    } else {
                        estimated = true
                        target =
                            response
                                ?.approximatePositionSeconds
                                ?.takeIf { it.isFinite() && it >= 0.0 }
                    }
                }
            }
            if (target == null && percent != null) {
                estimated = true
                val knownDuration =
                    duration
                        ?: audio.state.value
                            .takeIf { it.bookId == audioId && it.loaded && it.durationSeconds > 0.0 }
                            ?.durationSeconds
                if (knownDuration != null) {
                    target = (percent / 100.0) * knownDuration
                } else if (saved == null && startIsCurrent(generation, audioId)) {
                    pendingProportionalPercent = percent
                }
            }
            if (!startIsCurrent(generation, audioId)) return@launch
            val chosen = target ?: return@launch
            if (saved != null && duration != null && saved < duration - AUDIO_END_SECONDS) {
                val aheadBy = saved - chosen
                if (aheadBy > START_AHEAD_MIN_SECONDS && aheadBy > duration * START_AHEAD_MIN_FRACTION) {
                    aheadAudioSeconds = saved
                    notice.value = ReadAlongNotice.AudioAhead(saved, withHours(duration))
                }
            }
            val player = audio.state.value
            if (player.bookId == audioId && player.loaded && !player.error) {
                pendingStartSeekSeconds = null
                seekTo(chosen)
            } else {
                pendingStartSeekSeconds = chosen
            }
            estimatedStartSeconds = chosen.takeIf { estimated }
        }
    }

    private fun startIsCurrent(
        generation: Int,
        audioId: String,
    ): Boolean = generation == startGeneration && activeBookId.value == audioId

    private suspend fun featureOn(): Boolean =
        try {
            featureEnabled()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Throwable) {
            false
        }

    private fun refreshSyncStatus() {
        val reader = attachedReader ?: return
        val audioId = activeBookId.value ?: return
        if (!reader.canSyncText()) return
        val textId = reader.textBookId().takeIf { it.isNotBlank() } ?: return
        val generation = ++syncGeneration
        clearSyncPoll()
        pollDelayMillis = pollIntervalMillis
        sessionScope.launch {
            if (!featureOn()) return@launch
            val status =
                try {
                    readStatus(textId, audioId)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Throwable) {
                    if (error.passes()) scheduleSyncPoll(textId, audioId, generation)
                    return@launch
                }
            if (generation != syncGeneration || activeBookId.value != audioId) return@launch
            applySyncStatus(status, textId, audioId, generation)
        }
    }

    private fun applySyncStatus(
        status: BookSyncStatusDto,
        textId: String,
        audioId: String,
        generation: Int,
    ) {
        if (generation != syncGeneration || activeBookId.value != audioId) return
        val previous = syncStatus.value
        syncStatus.value = status
        if (status.hasMap && (syncMap.value == null || (status.etag != null && status.etag != syncEtag))) {
            fetchSyncMap(textId, audioId, generation, status.etag)
        } else if (status.status == BookSyncStatus.NOT_STARTED || status.stale) {
            syncMap.value = null
            syncEtag = null
        }
        val needsAutoSync =
            status.sttAvailable &&
                (status.status == BookSyncStatus.NOT_STARTED || status.stale)
        if (needsAutoSync && !autoPrepareRequested && attachedReader?.canSyncText() == true) {
            autoPrepareRequested = true
            prepareSync(
                priorityAudioSeconds = pendingStartSeekSeconds ?: currentPositionSeconds(),
                silent = true,
            )
            return
        }
        if (status.inProgress) {
            pollDelayMillis =
                if (previous == null || previous.progressKey() != status.progressKey()) {
                    pollIntervalMillis
                } else {
                    grownPollDelay()
                }
            if (!status.hasMap && syncMap.value == null) showPreparingNotice()
            scheduleSyncPoll(textId, audioId, generation)
            return
        }
        if (status.status == BookSyncStatus.READY && !status.stale) {
            if (syncUserInitiated) {
                syncUserInitiated = false
                if (status.coverageRatio > 0.0 && status.coverageRatio < 0.7) {
                    notice.value = ReadAlongNotice.PartialCoverage
                }
            }
            return
        }
        if (status.failedForNow) {
            if (syncUserInitiated) notice.value = ReadAlongNotice.SyncWaiting
            syncUserInitiated = false
            if (autoPrepareRequested) {
                scheduleSyncRetry(generation)
            } else {
                // The failure is from an earlier visit; the service had time to recover.
                autoPrepareRequested = true
                prepareSync(
                    priorityAudioSeconds = pendingStartSeekSeconds ?: currentPositionSeconds(),
                    silent = true,
                )
            }
            return
        }
        if (status.status == BookSyncStatus.FAILED && syncUserInitiated) {
            syncUserInitiated = false
            notice.value = ReadAlongNotice.SyncFailed
        }
    }

    private fun BookSyncStatusDto.progressKey(): List<Any?> = listOf(status, completedChunks, totalChunks, cueCount, etag)

    private fun grownPollDelay(): Long =
        (pollDelayMillis * POLL_GROWTH).roundToLong().coerceAtMost(maxOf(READ_ALONG_SYNC_POLL_MAX_MS, pollIntervalMillis))

    /** Says once why no sentence is marked yet, then goes away by itself. */
    private fun showPreparingNotice() {
        if (preparingNoticeShown || notice.value != null || !followTextEnabled.value) return
        preparingNoticeShown = true
        notice.value = ReadAlongNotice.TextPreparing
    }

    /** Lines about something that already happened leave the page by themselves. */
    private suspend fun clearPassingNotices() {
        notice.collectLatest { shown ->
            val lifetime =
                when (shown) {
                    is ReadAlongNotice.AudioAhead -> OFFER_NOTICE_MS

                    is ReadAlongNotice.MovedAudio,
                    ReadAlongNotice.TextPreparing,
                    ReadAlongNotice.PartialCoverage,
                    -> PASSING_NOTICE_MS

                    else -> return@collectLatest
                }
            delay(lifetime)
            if (notice.compareAndSet(shown, null)) aheadAudioSeconds = null
        }
    }

    /** Asks for the sync again later, a few times and further and further apart. */
    private fun scheduleSyncRetry(
        generation: Int,
        retryAfterSeconds: Long? = null,
    ) {
        clearSyncPoll()
        val wait = SYNC_RETRY_DELAYS_MS.getOrNull(syncRetries)
        if (wait == null) {
            syncWaiting.value = false
            return
        }
        syncRetries++
        syncWaiting.value = true
        pollJob =
            sessionScope.launch {
                delay(maxOf(wait, (retryAfterSeconds ?: 0L) * 1_000L))
                pollJob = null
                if (generation == syncGeneration) prepareSync(silent = true)
            }
    }

    private fun fetchSyncMap(
        textId: String,
        audioId: String,
        generation: Int,
        etag: String?,
    ) {
        // A poll must not restart a slow download of the same map.
        if (mapJob?.isActive == true && mapJobEtag == etag) return
        mapJob?.cancel()
        mapJobEtag = etag
        mapJob =
            sessionScope.launch {
                var attempt = 0
                while (generation == syncGeneration && activeBookId.value == audioId) {
                    val result =
                        try {
                            fetchMap(textId, audioId, syncEtag)
                        } catch (cancellation: CancellationException) {
                            throw cancellation
                        } catch (error: Throwable) {
                            val wait = MAP_RETRY_DELAYS_MS.getOrNull(attempt++)
                            if (wait == null || !error.passes()) return@launch
                            delay(wait)
                            continue
                        }
                    if (generation != syncGeneration || activeBookId.value != audioId) return@launch
                    if (result !is SyncMapFetchResult.Modified) return@launch
                    realignEstimatedStart(result.map)
                    if (generation != syncGeneration || activeBookId.value != audioId) return@launch
                    syncMap.value = result.map
                    syncEtag = result.etag ?: etag
                    notice.compareAndSet(ReadAlongNotice.TextPreparing, null)
                    cachedMap = result.map
                    cachedMapEtag = syncEtag
                    cachedMapTextBookId = textId
                    cachedMapAudioBookId = audioId
                    return@launch
                }
            }
    }

    /**
     * The person asked to listen from the open page, but the start was only an
     * estimate. Now that the map is here, the audio goes to the page, so the
     * page does not jump away to the estimate.
     */
    private suspend fun realignEstimatedStart(map: SyncMapDocumentDto) {
        val started = estimatedStartSeconds ?: return
        estimatedStartSeconds = null
        if (followState.value != ReadAlongFollowState.Following) return
        val played = currentPositionSeconds() - started
        if (played < 0.0 || played > START_REALIGN_WINDOW_SECONDS) return
        val cue = attachedReader?.let { reader -> safely { reader.cueAtVisiblePage(map.cues) } } ?: return
        val target = cue.startMs / 1000.0
        if (abs(target - currentPositionSeconds()) < START_REALIGN_MIN_SECONDS) return
        seekPlayback(target)
    }

    private fun seedSyncMapFromCache(
        textBookId: String,
        audioBookId: String,
    ) {
        val map = cachedMap ?: return
        if (cachedMapTextBookId != textBookId || cachedMapAudioBookId != audioBookId) return
        if (syncMap.value == null) {
            syncMap.value = map
            syncEtag = cachedMapEtag
        }
    }

    private fun scheduleSyncPoll(
        textId: String,
        audioId: String,
        generation: Int,
    ) {
        clearSyncPoll()
        pollJob =
            sessionScope.launch {
                delay(pollDelayMillis)
                pollJob = null
                if (generation != syncGeneration || activeBookId.value != audioId) return@launch
                val status =
                    try {
                        readStatus(textId, audioId)
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (error: Throwable) {
                        if (error.passes() && generation == syncGeneration && activeBookId.value == audioId) {
                            pollDelayMillis = grownPollDelay()
                            scheduleSyncPoll(textId, audioId, generation)
                        }
                        return@launch
                    }
                if (generation != syncGeneration || activeBookId.value != audioId) return@launch
                applySyncStatus(status, textId, audioId, generation)
            }
    }

    private fun clearSyncPoll() {
        pollJob?.cancel()
        pollJob = null
    }

    private fun resetSyncState() {
        syncGeneration++
        clearSyncPoll()
        mapJob?.cancel()
        mapJob = null
        pollDelayMillis = pollIntervalMillis
        syncRetries = 0
        estimatedStartSeconds = null
        preparingNoticeShown = false
        syncWaiting.value = false
        syncStatus.value = null
        syncMap.value = null
        syncEtag = null
        syncPreparing.value = false
        syncUserInitiated = false
        autoPrepareRequested = false
    }

    private suspend fun callLocateAudio(
        textId: String,
        audioId: String,
        excerpt: String,
    ): LocateAudioResponse? =
        try {
            withTimeoutOrNull(LOCATE_AUDIO_TIMEOUT_MS) {
                locateAudio(textId, audioId, excerpt)
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Throwable) {
            null
        }

    private suspend fun <T> safely(work: suspend () -> T): T? =
        try {
            work()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Throwable) {
            null
        }

    private fun currentPositionSeconds(): Double {
        val player = audio.state.value
        return if (player.bookId == activeBookId.value && player.loaded) player.positionSeconds else 0.0
    }

    private fun withHours(durationOverride: Double? = null): Boolean {
        val duration =
            durationOverride
                ?: audio.state.value
                    .takeIf { it.bookId == activeBookId.value && it.loaded }
                    ?.durationSeconds
                ?: 0.0
        return duration >= 3600.0
    }
}
