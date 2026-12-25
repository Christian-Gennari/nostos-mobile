package page.nostos.app.readalong

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import page.nostos.app.player.PlayerUiState
import page.nostos.shared.protocol.BookSyncStatus
import page.nostos.shared.protocol.BookSyncStatusDto
import page.nostos.shared.protocol.NostosError
import page.nostos.shared.protocol.PrepareBookSyncRequest
import page.nostos.shared.protocol.SyncMapCueDto
import page.nostos.shared.protocol.SyncMapDocumentDto
import page.nostos.shared.protocol.SyncMapFetchResult
import page.nostos.shared.readaloud.lookupByAudioMs
import page.nostos.shared.readaloud.lookupSyncCueAtMs
import kotlin.math.roundToLong

/**
 * Drives the paired companion audiobook inside an EPUB or PDF reader.
 *
 * Ported from the web reader's `ReadAlongController` and reader-shell wiring:
 * the one process-wide audiobook player is the sound source, so downloaded
 * audio plays from the phone and other books stream as before; starting stops
 * read aloud and the other way round. Sync status is checked without cost on
 * start, a map is loaded when ready and a user-started prepare is polled every
 * 2.5 s until it finishes or the reader closes.
 */
class ReadAlongSession(
    private val scope: CoroutineScope,
    private val audio: ReadAlongAudio,
    private val featureEnabled: suspend () -> Boolean,
    private val readStatus: suspend (textBookId: String, audioBookId: String) -> BookSyncStatusDto,
    private val prepareSync: suspend (textBookId: String, audioBookId: String, request: PrepareBookSyncRequest) -> BookSyncStatusDto,
    private val fetchMap: suspend (textBookId: String, audioBookId: String, ifNoneMatch: String?) -> SyncMapFetchResult,
    private val stopReadAloud: () -> Unit = {},
    private val pollIntervalMillis: Long = READ_ALONG_SYNC_POLL_MS,
) {
    private val sessionJob = SupervisorJob(scope.coroutineContext[Job])
    private val sessionScope = CoroutineScope(scope.coroutineContext + sessionJob)

    private var attachedReader: ReadAlongReader? = null

    private val activeBookId = MutableStateFlow<String?>(null)
    private val followState = MutableStateFlow(ReadAlongFollowState.Following)
    private val returnTrigger = MutableStateFlow(0)
    private val attachment = MutableStateFlow(0)
    private val attached = MutableStateFlow(false)

    private val syncStatus = MutableStateFlow<BookSyncStatusDto?>(null)
    private val syncMap = MutableStateFlow<SyncMapDocumentDto?>(null)
    private val syncPreparing = MutableStateFlow(false)
    private val notice = MutableStateFlow<ReadAlongNotice?>(null)
    private val matching = MutableStateFlow(false)

    private var syncEtag: String? = null
    private var syncGeneration = 0
    private var pollJob: Job? = null
    private var syncUserInitiated = false
    private var waitingForLoad = false
    private var lastPresentedTrigger = 0

    private data class LocalState(
        val player: PlayerUiState,
        val bookId: String?,
        val follow: ReadAlongFollowState,
        val matching: Boolean,
        val preparing: Boolean,
    )

    private val localState =
        combine(audio.state, activeBookId, followState, matching, syncPreparing) { player, bookId, follow, isMatching, preparing ->
            LocalState(player, bookId, follow, isMatching, preparing)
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
                detached = active && hasCues && local.follow == ReadAlongFollowState.Detached,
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
        // If the person starts another audiobook from the library or player,
        // the companion session ends without stopping that other book.
        sessionScope.launch {
            audio.state.collect { player ->
                val bookId = activeBookId.value ?: return@collect
                if (waitingForLoad) {
                    if (player.bookId == bookId) waitingForLoad = false
                    return@collect
                }
                if (player.loaded && player.bookId != null && player.bookId != bookId) {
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
                followState,
                returnTrigger,
            ) { player, bookId, map, follow, trigger ->
                val cues = map?.cues.orEmpty()
                val running =
                    bookId != null &&
                        player.bookId == bookId &&
                        player.loaded &&
                        !player.error &&
                        cues.isNotEmpty()
                val cue = if (running) lookupSyncCueAtMs(cues, player.positionSeconds * 1000.0) else null
                ActivePresentation(
                    run = running,
                    cue = cue,
                    followPage = follow == ReadAlongFollowState.Following,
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
                if (!presentation.run) {
                    reader.end()
                    return@collect
                }
                val force = presentation.trigger != lastPresentedTrigger
                if (force) lastPresentedTrigger = presentation.trigger
                reader.setActive(true)
                sessionScope.launch {
                    reader.presentCue(presentation.cue, presentation.followPage, force)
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
        attachedReader?.end()
        attachedReader = source
        attached.value = source != null
        attachment.value += 1
        resetSyncState()
        followState.value = ReadAlongFollowState.Following
        notice.value = null
        matching.value = false
        if (activeBookId.value != null && source != null && source.canSyncText()) {
            refreshSyncStatus()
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
    fun start(audioBookId: String) {
        if (audioBookId.isBlank()) return
        val reader = attachedReader ?: return
        if (activeBookId.value == audioBookId) {
            stopReadAloud()
            waitingForLoad = true
            audio.playBook(audioBookId)
            return
        }
        // Save the previous companion at once before loading another edition.
        if (activeBookId.value != null) audio.pause()
        stopReadAloud()
        reader.end()
        resetSyncState()
        followState.value = ReadAlongFollowState.Following
        returnTrigger.value = 0
        lastPresentedTrigger = 0
        notice.value = null
        matching.value = false
        activeBookId.value = audioBookId
        waitingForLoad = true
        audio.playBook(audioBookId)
        if (reader.canSyncText()) refreshSyncStatus()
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
        syncGeneration++
        clearSyncPoll()
        attachedReader?.end()
        if (stopAudio && bookId != null && audio.state.value.bookId == bookId) {
            audio.stop()
        }
        activeBookId.value = null
        followState.value = ReadAlongFollowState.Following
        returnTrigger.value = 0
        lastPresentedTrigger = 0
        syncStatus.value = null
        syncMap.value = null
        syncEtag = null
        syncPreparing.value = false
        syncUserInitiated = false
        notice.value = null
        matching.value = false
        waitingForLoad = false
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
        val player = audio.state.value
        val duration = if (player.bookId == activeBookId.value) player.durationSeconds else 0.0
        val target =
            when {
                !seconds.isFinite() -> 0.0
                duration > 0.0 -> seconds.coerceIn(0.0, duration)
                else -> seconds.coerceAtLeast(0.0)
            }
        audio.seekTo(target)
    }

    fun setRate(rate: Double) {
        if (activeBookId.value == null) return
        audio.setSpeed(rate.toFloat())
    }

    fun retryLoad() {
        val bookId = activeBookId.value ?: return
        notice.value = null
        waitingForLoad = true
        audio.playBook(bookId)
    }

    fun dismissNotice() {
        notice.value = null
    }

    /**
     * From the bar's options menu: saves this place, ends the companion and
     * returns the audiobook id for the host to open in the full player.
     */
    fun handoffToPlayer(): String? {
        val audioBookId = activeBookId.value ?: return null
        audio.pause()
        stopInternal(stopAudio = false)
        return audioBookId
    }

    /** Cancels the session's own collectors when the app graph is replaced. */
    fun close() {
        stopInternal(stopAudio = false)
        sessionJob.cancel()
    }

    fun detachFollow() {
        if (activeBookId.value == null || !hasSyncCues()) return
        followState.value = ReadAlongFollowState.Detached
    }

    /** Called by the reader when the person moved it themselves while following. */
    fun onReaderMoved() {
        detachFollow()
    }

    fun returnToAudio() {
        if (activeBookId.value == null) return
        followState.value = ReadAlongFollowState.Following
        returnTrigger.value += 1
    }

    /** Seeks the audiobook to a synced cue and re-attaches auto-following. */
    fun seekToSyncedCue(cue: SyncMapCueDto) {
        if (activeBookId.value == null) return
        seekTo(cue.startMs / 1000.0)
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

    /** From the detached pill: jump the audio to the visible page, or match it. */
    fun playFromHere() {
        if (activeBookId.value == null) return
        val audioId = activeBookId.value
        sessionScope.launch {
            val reader = attachedReader ?: return@launch
            val cue = reader.cueAtVisiblePage(syncMap.value?.cues.orEmpty())
            if (activeBookId.value != audioId) return@launch
            if (cue != null) {
                seekToSyncedCue(cue)
                return@launch
            }
            if (!matching.value) matchAudioToPageNow()
            if (activeBookId.value == audioId) returnToAudio()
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
     * Opt-in action from the options menu: generates or regenerates the sync
     * map, starting around the current audio position.
     */
    fun prepareSync(prioritySpineIndex: Int? = null) {
        val reader = attachedReader ?: return
        val audioId = activeBookId.value ?: return
        if (!reader.canSyncText() || syncPreparing.value) return
        val textId = reader.textBookId().takeIf { it.isNotBlank() } ?: return
        val current = syncStatus.value
        val force =
            current?.stale == true ||
                current?.status == BookSyncStatus.FAILED ||
                current?.status == BookSyncStatus.READY
        val position = currentPositionSeconds()
        val generation = ++syncGeneration
        clearSyncPoll()
        syncPreparing.value = true
        syncUserInitiated = true
        notice.value = null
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
                notice.value = syncErrorNotice(error)
            } finally {
                if (generation == syncGeneration) syncPreparing.value = false
            }
        }
    }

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
        sessionScope.launch {
            if (!featureOn()) return@launch
            val status =
                try {
                    readStatus(textId, audioId)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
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
        syncStatus.value = status
        val hasArtifact =
            (status.status == BookSyncStatus.PARTIAL || status.status == BookSyncStatus.READY) &&
                !status.stale &&
                status.cueCount > 0
        if (hasArtifact && (syncMap.value == null || (status.etag != null && status.etag != syncEtag))) {
            fetchSyncMap(textId, audioId, generation)
        } else if (status.status == BookSyncStatus.NOT_STARTED || status.stale) {
            syncMap.value = null
            syncEtag = null
        }
        if (status.inProgress) {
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
        if (status.status == BookSyncStatus.FAILED && syncUserInitiated) {
            syncUserInitiated = false
            notice.value = ReadAlongNotice.SyncFailed(status.errorMessage?.takeIf { it.isNotBlank() })
        }
    }

    private fun fetchSyncMap(
        textId: String,
        audioId: String,
        generation: Int,
    ) {
        sessionScope.launch {
            val result =
                try {
                    fetchMap(textId, audioId, syncEtag)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    return@launch
                }
            if (generation != syncGeneration || activeBookId.value != audioId) return@launch
            if (result !is SyncMapFetchResult.Modified) return@launch
            syncMap.value = result.map
            syncEtag = result.etag ?: syncStatus.value?.etag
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
                delay(pollIntervalMillis)
                pollJob = null
                if (generation != syncGeneration || activeBookId.value != audioId) return@launch
                val status =
                    try {
                        readStatus(textId, audioId)
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (_: Throwable) {
                        if (generation == syncGeneration && activeBookId.value == audioId) {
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
        syncStatus.value = null
        syncMap.value = null
        syncEtag = null
        syncPreparing.value = false
        syncUserInitiated = false
    }

    private fun hasSyncCues(): Boolean = syncMap.value?.cues?.isNotEmpty() == true

    private fun currentPositionSeconds(): Double {
        val player = audio.state.value
        return if (player.bookId == activeBookId.value && player.loaded) player.positionSeconds else 0.0
    }

    private fun withHours(): Boolean {
        val player = audio.state.value
        return player.bookId == activeBookId.value && player.durationSeconds >= 3600.0
    }

    private fun syncErrorNotice(error: Throwable): ReadAlongNotice =
        when (error) {
            is NostosError.ServerError -> {
                when {
                    error.status == 503 -> ReadAlongNotice.SyncTranscriptionUnavailable
                    !error.detail.isNullOrBlank() -> ReadAlongNotice.SyncRefused(error.detail)
                    else -> ReadAlongNotice.SyncRefused(null)
                }
            }

            else -> {
                ReadAlongNotice.SyncRefused(null)
            }
        }
}
