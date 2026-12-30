package page.nostos.app.player

import android.content.Context
import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import page.nostos.app.data.LookupResumeOfferStore
import page.nostos.app.data.PlaybackPreferencesStore
import page.nostos.shared.lookup.LookupEffect
import page.nostos.shared.lookup.LookupIntent
import page.nostos.shared.lookup.LookupMedia
import page.nostos.shared.lookup.LookupOpenRequest
import page.nostos.shared.lookup.LookupPlace
import page.nostos.shared.lookup.LookupSession
import page.nostos.shared.lookup.LookupState
import page.nostos.shared.repository.AudioChapter
import page.nostos.shared.repository.AudioPlaybackMath
import page.nostos.shared.repository.AudioRepository
import page.nostos.shared.repository.AudioTrack
import page.nostos.shared.repository.Book
import page.nostos.shared.repository.LibraryRepository
import page.nostos.shared.repository.ProgressRepository
import page.nostos.shared.repository.ReadingStatus
import page.nostos.shared.repository.formatAudioSeconds
import page.nostos.shared.repository.parseAudioSeconds

/** A saved place this close to the end means the book was heard to its end. */
private const val BOOK_END_SECONDS = 2.0

/** The full state of the audiobook player, read by the player screen and mini player. */
data class PlayerUiState(
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val error: Boolean = false,
    val bookId: String? = null,
    val title: String = "",
    val author: String? = null,
    val coverVersion: String? = null,
    val durationSeconds: Double = 0.0,
    val positionSeconds: Double = 0.0,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val playbackRate: Float = 1.0f,
    val chapters: List<AudioChapter> = emptyList(),
    val currentChapterIndex: Int = -1,
    val tracks: List<AudioTrack> = emptyList(),
    val currentTrackIndex: Int = 0,
    val skipBackwardSeconds: Int = 30,
    val skipForwardSeconds: Int = 30,
    val sleepTimerMinutes: Int? = null,
    val sleepAtChapterEnd: Boolean = false,
    val sleepRemainingMillis: Long? = null,
    val lookup: LookupState = LookupState(),
)

/**
 * The process-wide audiobook player: one ExoPlayer playlist, smart rewind,
 * sleep timer, periodic position saving and speed persistence.
 * The foreground [NostosAudioService] attaches its MediaLibrarySession to the
 * same player, so lock-screen, headset and car controls drive it too.
 */
@androidx.annotation.OptIn(UnstableApi::class)
class AudioPlayerController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val library: LibraryRepository,
    private val audio: AudioRepository,
    private val progress: ProgressRepository,
    private val preferences: PlaybackPreferencesStore,
    private val tokenProvider: suspend () -> String?,
    private val originProvider: () -> String?,
    private val okHttpClient: OkHttpClient,
    private val onSyncNeeded: () -> Unit,
    private val nowMillis: () -> Long = { System.currentTimeMillis() },
    private val createPlayer: (Context) -> ExoPlayer = { ctx -> defaultPlayer(ctx, okHttpClient) },
    private val resumeOfferStore: LookupResumeOfferStore = LookupResumeOfferStore.None,
) : AudioPlayer {
    private val appContext = context.applicationContext
    private val mutableState = MutableStateFlow(PlayerUiState())
    override val state: StateFlow<PlayerUiState> = mutableState.asStateFlow()

    private var player: ExoPlayer? = null
    private var currentBook: Book? = null
    private var currentTracks: List<AudioTrack> = emptyList()
    private var loadJob: Job? = null
    private var adoptJob: Job? = null
    private var tickerJob: Job? = null
    private var pausedAtMillis: Long? = null
    private var lastSavedAtMillis: Long = 0L
    private var sleepDeadlineMillis: Long? = null
    private var sleepChapterEndSeconds: Double? = null
    private var lastTickAtMillis: Long = 0L
    private var stoppingFromLookup = false
    private var savedReadingStatus: ReadingStatus = ReadingStatus.Unread
    private var savedFinishedAtMillis: Long? = null
    private var savedReopenPending: Boolean = false
    private val lookupSession = LookupSession()

    private val listener =
        object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) {
                    applySmartRewindOnResume()
                } else {
                    val previous = mutableState.value
                    if (previous.isPlaying) {
                        pausedAtMillis = nowMillis()
                        if (!stoppingFromLookup) persistPositionAsync()
                        lastSavedAtMillis = nowMillis()
                    }
                }
                mutableState.update { it.copy(isPlaying = isPlaying) }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                val buffering = playbackState == Player.STATE_BUFFERING
                mutableState.update { it.copy(isBuffering = buffering) }
                if (playbackState == Player.STATE_READY) {
                    player?.let(::backfillDurationIfNeeded)
                }
                if (playbackState == Player.STATE_ENDED) {
                    lastSavedAtMillis = nowMillis()
                    persistPositionAsync(ReadingStatus.Finished)
                    clearSleepTimer()
                    pausedAtMillis = null
                    mutableState.update { it.copy(isPlaying = false) }
                } else if (playbackState == Player.STATE_IDLE && currentBook != null && mutableState.value.isPlaying) {
                    lastSavedAtMillis = nowMillis()
                    persistPositionAsync()
                    mutableState.update { it.copy(isPlaying = false) }
                }
            }

            override fun onMediaItemTransition(
                mediaItem: MediaItem?,
                reason: Int,
            ) {
                updatePositionInState()
                val bookId = mediaItem?.mediaMetadata?.extras?.getString(AudioPlayerMedia.EXTRA_BOOK_ID)
                if (bookId != null && currentBook?.id != bookId) {
                    adoptExternalBook(bookId)
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                mutableState.update { it.copy(error = true, isPlaying = false, isBuffering = false) }
            }
        }

    init {
        mutableState.update {
            it.copy(
                skipBackwardSeconds = preferences.skipBackwardSeconds.value,
                skipForwardSeconds = preferences.skipForwardSeconds.value,
            )
        }
        // The lengths are chosen in Settings, also while a book is playing.
        scope.launch {
            preferences.skipBackwardSeconds.collect { seconds -> mutableState.update { it.copy(skipBackwardSeconds = seconds) } }
        }
        scope.launch {
            preferences.skipForwardSeconds.collect { seconds -> mutableState.update { it.copy(skipForwardSeconds = seconds) } }
        }
        startTicker()
    }

    /** Creates the one ExoPlayer used by this controller and the media service. */
    fun ensurePlayer(): ExoPlayer {
        val existing = player
        if (existing != null) return existing
        val created = createPlayer(appContext)
        created.addListener(listener)
        created.setAudioAttributes(
            AudioAttributes
                .Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                .build(),
            true,
        )
        created.setHandleAudioBecomingNoisy(true)
        runCatching { created.setWakeMode(C.WAKE_MODE_NETWORK) }
        if (currentTracks.isNotEmpty()) {
            created.setPlaybackSpeed(mutableState.value.playbackRate)
        }
        player = created
        return created
    }

    /** Loads [bookId] and starts (or prepares) playback at [startSeconds] or the saved playhead. */
    override fun playBook(
        bookId: String,
        startSeconds: Double?,
    ) = playBookWithIntent(bookId, startSeconds, LookupIntent.Continue)

    override fun openBook(
        bookId: String,
        startSeconds: Double?,
        lookupIntent: LookupIntent,
    ) = playBookWithIntent(bookId, startSeconds, lookupIntent)

    override fun refreshLookup() {
        val book = currentBook ?: return
        stoppingFromLookup = false
        scope.launch {
            val progressState = progress.get(book.id)
            val fresh = library.book(book.id) ?: book
            openLookupForBook(fresh, progressState, LookupIntent.Continue)
            publishLookup()
        }
    }

    private fun playBookWithIntent(
        bookId: String,
        startSeconds: Double?,
        lookupIntent: LookupIntent,
    ) {
        val current = mutableState.value
        val active = player
        if (current.bookId == bookId && current.loaded && active != null && active.mediaItemCount > 0) {
            if (lookupIntent == LookupIntent.Lookup) {
                scope.launch {
                    val book = library.book(bookId)
                    val progressState = progress.get(bookId)
                    if (book != null) openLookupForBook(book, progressState, LookupIntent.Lookup)
                    publishLookup()
                    if (startSeconds != null) seekToInternal(startSeconds, persist = false)
                    mutableState.update { it.copy(error = false) }
                    resumePlayback()
                }
                return
            }
            if (lookupSession.state.isActive || startSeconds != null) {
                scope.launch {
                    val book = library.book(bookId)
                    val progressState = progress.get(bookId)
                    if (book != null) openLookupForBook(book, progressState, LookupIntent.Continue)
                    publishLookup()
                    if (startSeconds != null) seekToInternal(startSeconds, persist = true)
                    mutableState.update { it.copy(error = false) }
                    resumePlayback()
                }
                return
            }
            mutableState.update { it.copy(error = false) }
            resumePlayback()
            return
        }
        loadJob?.cancel()
        loadJob =
            scope.launch {
                try {
                    loadAndPlay(bookId, startSeconds, lookupIntent)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    mutableState.update { it.copy(loading = false, loaded = false, error = true, isPlaying = false) }
                }
            }
    }

    private suspend fun loadAndPlay(
        bookId: String,
        startSeconds: Double?,
        lookupIntent: LookupIntent,
    ) {
        stoppingFromLookup = false
        mutableState.value =
            PlayerUiState(
                loading = true,
                bookId = bookId,
                skipBackwardSeconds = preferences.skipBackwardSeconds.value,
                skipForwardSeconds = preferences.skipForwardSeconds.value,
            )
        val book = library.book(bookId) ?: error("Unknown book $bookId")
        val tracks = book.playableTracks
        if (tracks.isEmpty()) error("Book has no audio tracks")
        val origin = originProvider().orEmpty()
        val token = tokenProvider()
        val playlist = audio.resolvePlaylist(origin, token, book)
        if (playlist.isEmpty()) error("No audio sources")
        val progressState = progress.get(bookId)
        openLookupForBook(book, progressState, lookupIntent)
        val savedSpeed = startSpeed(bookId, progressState?.playbackRate)
        preferences.setSpeed(bookId, savedSpeed)
        val duration = durationOf(book, tracks)
        val savedPosition =
            startSeconds
                ?: (progressState?.positionSeconds ?: parseAudioSeconds(progressState?.locator))
                    // Heard to its end: pressing play begins the book again instead of ending at once.
                    ?.takeUnless { duration > 0.0 && it >= duration - BOOK_END_SECONDS }
                ?: 0.0
        val target = if (duration > 0.0) savedPosition.coerceIn(0.0, duration) else savedPosition.coerceAtLeast(0.0)
        val location = AudioPlaybackMath.locate(tracks, target) ?: error("No audio track for position")
        val items = AudioPlayerMedia.buildItems(book, playlist)
        val exo = ensurePlayer()
        currentBook = book
        currentTracks = tracks
        pausedAtMillis = null
        lastSavedAtMillis = nowMillis()
        clearSleepTimer()
        exo.setPlaybackSpeed(savedSpeed)
        exo.setMediaItems(items, location.listIndex, (location.positionInTrackSeconds * 1000.0).toLong().coerceAtLeast(0L))
        exo.prepare()
        progress.openBook(bookId)
        val chapterIndex = AudioPlaybackMath.chapterIndexAt(book.chapters, target)
        mutableState.value =
            PlayerUiState(
                loaded = true,
                bookId = book.id,
                title = book.title,
                author = book.author,
                coverVersion = book.coverVersion,
                durationSeconds = duration,
                positionSeconds = target,
                isPlaying = true,
                playbackRate = savedSpeed,
                chapters = book.chapters,
                currentChapterIndex = chapterIndex,
                tracks = tracks,
                currentTrackIndex = exo.currentMediaItemIndex.coerceAtLeast(location.listIndex),
                skipBackwardSeconds = preferences.skipBackwardSeconds.value,
                skipForwardSeconds = preferences.skipForwardSeconds.value,
                lookup = lookupSession.state,
            )
        exo.playWhenReady = true
        exo.play()
        ensureServiceStarted()
    }

    /** Toggles play and pause. */
    override fun togglePlayPause() {
        val exo = player ?: return
        if (exo.isPlaying) {
            pause()
        } else {
            resumePlayback()
        }
    }

    /** Starts or resumes playback, applying smart rewind when resuming after a pause. */
    fun play() {
        resumePlayback()
    }

    private fun resumePlayback() {
        val exo = ensurePlayer()
        if (currentBook == null) return
        stoppingFromLookup = false
        if (exo.playbackState == Player.STATE_ENDED) seekToInternal(0.0, persist = false)
        if (exo.playbackState == Player.STATE_IDLE) {
            // An error, such as a lost connection, leaves the player idle until it is prepared again.
            exo.prepare()
            mutableState.update { it.copy(error = false) }
        }
        exo.playWhenReady = true
        exo.play()
        ensureServiceStarted()
    }

    /** Pauses playback and saves the playhead at once. */
    fun pause() {
        val exo = player ?: return
        exo.pause()
        if (currentBook != null) {
            persistedAtPause()
        }
    }

    private fun persistedAtPause() {
        pausedAtMillis = nowMillis()
        lastSavedAtMillis = nowMillis()
        persistPositionAsync()
    }

    /** Seeks to whole-book [seconds] and saves the position at once. */
    override fun seekTo(seconds: Double) {
        seekToInternal(seconds, persist = true)
    }

    /** Seeks to whole-book [seconds]; [persist] false never writes progress. */
    fun seekTo(
        seconds: Double,
        persist: Boolean,
    ) {
        seekToInternal(seconds, persist)
    }

    private fun seekToInternal(
        seconds: Double,
        persist: Boolean,
    ) {
        val exo = player ?: return
        val tracks = currentTracks
        if (tracks.isEmpty()) return
        val duration = mutableState.value.durationSeconds
        val target =
            when {
                !seconds.isFinite() -> 0.0
                duration > 0.0 -> seconds.coerceIn(0.0, duration)
                else -> seconds.coerceAtLeast(0.0)
            }
        val location = AudioPlaybackMath.locate(tracks, target) ?: return
        pausedAtMillis = null
        exo.seekTo(
            location.listIndex,
            (location.positionInTrackSeconds * 1000.0).toLong().coerceAtLeast(0L),
        )
        mutableState.update { current ->
            val chapters = current.chapters
            current.copy(
                positionSeconds = target,
                currentChapterIndex = AudioPlaybackMath.chapterIndexAt(chapters, target),
                currentTrackIndex = location.listIndex,
            )
        }
        if (persist && !lookupSession.state.isActive && !stoppingFromLookup) {
            lastSavedAtMillis = nowMillis()
            persistPositionAsync()
        }
    }

    /** Detects the chapter for the current playhead. */
    fun currentChapterIndex(): Int = AudioPlaybackMath.chapterIndexAt(mutableState.value.chapters, currentPositionSeconds())

    /** Skips backward by the configured number of seconds. */
    override fun skipBackward() {
        skipBy(-preferences.skipBackwardSeconds.value.toDouble())
    }

    /** Skips forward by the configured number of seconds. */
    override fun skipForward() {
        skipBy(preferences.skipForwardSeconds.value.toDouble())
    }

    private fun skipBy(deltaSeconds: Double) {
        val duration = mutableState.value.durationSeconds
        val target =
            (currentPositionSeconds() + deltaSeconds).let {
                if (duration >
                    0.0
                ) {
                    it.coerceIn(0.0, duration)
                } else {
                    it.coerceAtLeast(0.0)
                }
            }
        seekTo(target)
    }

    /** Jumps to a chapter by list index. */
    override fun skipToChapter(index: Int) {
        val chapter = mutableState.value.chapters.getOrNull(index) ?: return
        seekTo(chapter.startSeconds)
    }

    /** Jumps to the previous chapter, or the start of this one. */
    override fun previousChapter() {
        val chapters = mutableState.value.chapters
        if (chapters.isEmpty()) return
        val currentIndex = currentChapterIndex().coerceAtLeast(0)
        val current = chapters[currentIndex]
        val position = currentPositionSeconds()
        val targetIndex = if (position > current.startSeconds + 3.0) currentIndex else (currentIndex - 1).coerceAtLeast(0)
        skipToChapter(targetIndex)
    }

    /** Jumps to the next chapter when one follows. */
    override fun nextChapter() {
        val chapters = mutableState.value.chapters
        if (chapters.isEmpty()) return
        val next = currentChapterIndex() + 1
        if (next in chapters.indices) skipToChapter(next)
    }

    /**
     * The speed a book opens at. The synced one comes first: it carries this
     * phone's own choice and any newer one made on the web.
     */
    private fun startSpeed(
        bookId: String,
        syncedRate: Double?,
    ): Float =
        AudioPlaybackMath.clampSpeed(
            syncedRate?.toFloat()
                ?: preferences.speedFor(bookId)
                ?: preferences.lastChosenSpeed()
                ?: 1.0f,
        )

    /** Saves the per-book playback speed, applies it and queues the progress sync. */
    override fun setSpeed(speed: Float) {
        val clamped = AudioPlaybackMath.clampSpeed(speed)
        val book = currentBook
        if (book != null) preferences.setSpeed(book.id, clamped)
        preferences.setLastChosenSpeed(clamped)
        player?.setPlaybackSpeed(clamped)
        mutableState.update { it.copy(playbackRate = clamped) }
        if (book != null && lookupSession.canSaveProgress()) {
            persistPositionAsync()
        }
    }

    /** Sets a wall-clock sleep timer of [minutes] minutes; null cancels it. */
    override fun setSleepTimerMinutes(minutes: Int?) {
        if (minutes == null || minutes <= 0) {
            clearSleepTimer()
            return
        }
        sleepChapterEndSeconds = null
        sleepDeadlineMillis = nowMillis() + minutes * 60_000L
        mutableState.update {
            it.copy(
                sleepTimerMinutes = minutes,
                sleepAtChapterEnd = false,
                sleepRemainingMillis = sleepDeadlineMillis?.let { deadline -> (deadline - nowMillis()).coerceAtLeast(0L) },
            )
        }
    }

    /** Stops playback when the current chapter ends. */
    override fun setSleepAtChapterEnd() {
        val stateNow = mutableState.value
        val duration = stateNow.durationSeconds.takeIf { it > 0.0 }
        val chapterIndex = AudioPlaybackMath.chapterIndexAt(stateNow.chapters, currentPositionSeconds())
        val end =
            if (stateNow.chapters.isNotEmpty() && chapterIndex >= 0) {
                AudioPlaybackMath.chapterEndSeconds(stateNow.chapters, chapterIndex, duration)
            } else {
                val position = currentPositionSeconds()
                AudioPlaybackMath.chapterEndSeconds(emptyList(), 0, duration).takeIf { it > position + 0.5 }
                    ?: (
                        stateNow.tracks.getOrNull(stateNow.currentTrackIndex)?.let { track ->
                            track.startOffsetSeconds + track.durationSeconds
                        } ?: position
                    )
            }
        sleepDeadlineMillis = null
        sleepChapterEndSeconds = end
        mutableState.update {
            it.copy(
                sleepTimerMinutes = null,
                sleepAtChapterEnd = true,
                sleepRemainingMillis = null,
            )
        }
    }

    /** Cancels any active sleep timer. */
    override fun cancelSleepTimer() {
        clearSleepTimer()
    }

    private fun clearSleepTimer() {
        sleepDeadlineMillis = null
        sleepChapterEndSeconds = null
        mutableState.update {
            it.copy(
                sleepTimerMinutes = null,
                sleepAtChapterEnd = false,
                sleepRemainingMillis = null,
            )
        }
    }

    /** Stops playback, saves the playhead and stops the foreground service. */
    fun stop() {
        loadJob?.cancel()
        loadJob = null
        val wasLookup = lookupSession.state.isActive
        if (wasLookup) {
            stoppingFromLookup = true
        } else if (lookupSession.closeWithoutActing()) {
            currentBook?.let { resumeOfferStore.markOffer(it.id) }
        }
        if (!wasLookup) publishLookup()
        val exo = player
        if (exo != null) {
            exo.pause()
            clearSleepTimer()
            if (!wasLookup) persistPositionAsync()
        }
        if (wasLookup) {
            if (lookupSession.closeWithoutActing()) {
                currentBook?.let { resumeOfferStore.markOffer(it.id) }
            }
            publishLookup()
        }
        // A cancelled load never reaches its own end state.
        if (mutableState.value.loading) mutableState.value = PlayerUiState()
        runCatching { appContext.stopService(Intent(appContext, NostosAudioService::class.java)) }
    }

    /**
     * Ends listening from the mini player: saves the place, stops playback and
     * unloads the book, so no player bar or notification stays behind.
     */
    fun close() {
        stop()
        adoptJob?.cancel()
        adoptJob = null
        currentBook?.let { progress.closeBook(it.id) }
        // Forget the book before the playlist: an emptied playlist reports its
        // end, which must not mark the book as finished.
        currentBook = null
        currentTracks = emptyList()
        pausedAtMillis = null
        mutableState.value =
            PlayerUiState(
                skipBackwardSeconds = preferences.skipBackwardSeconds.value,
                skipForwardSeconds = preferences.skipForwardSeconds.value,
            )
        player?.stop()
        player?.clearMediaItems()
    }

    /** Stops playback and releases the player, for unpairing or replacing local data. */
    fun release() {
        if (lookupSession.closeWithoutActing()) {
            currentBook?.let { resumeOfferStore.markOffer(it.id) }
        }
        loadJob?.cancel()
        adoptJob?.cancel()
        tickerJob?.cancel()
        player?.removeListener(listener)
        runCatching { player?.release() }
        player = null
        currentBook = null
        currentTracks = emptyList()
        stoppingFromLookup = false
        runCatching { appContext.stopService(Intent(appContext, NostosAudioService::class.java)) }
        mutableState.value = PlayerUiState()
    }

    internal fun currentBookId(): String? = currentBook?.id

    // Lookup mode

    private suspend fun openLookupForBook(
        book: Book,
        progressState: page.nostos.shared.repository.ProgressState?,
        intent: LookupIntent,
    ) {
        if (intent == LookupIntent.Continue) {
            stoppingFromLookup = false
        }
        savedReadingStatus = progressState?.readingStatus ?: book.readingStatus
        savedFinishedAtMillis = book.finishedAtMillis
        savedReopenPending = progressState?.reopenPending ?: false
        val savedSeconds =
            progressState?.positionSeconds
                ?: parseAudioSeconds(progressState?.locator)
        val savedPlace =
            progressState
                ?.takeIf {
                    it.readingStatus != ReadingStatus.Unread &&
                        (it.locator.isNotBlank() || it.percent > 0.0 || (savedSeconds ?: 0.0) > 0.0)
                }?.let {
                    LookupPlace(
                        locator = it.locator,
                        percent = it.percent,
                        positionSeconds = savedSeconds,
                    )
                }
        val editions = library.editions(book.id)
        val editionFinished =
            book.readingStatus == ReadingStatus.Finished ||
                progressState?.readingStatus == ReadingStatus.Finished
        val workFinished = editions.any { it.readingStatus == ReadingStatus.Finished }
        lookupSession.open(
            LookupOpenRequest(
                media = LookupMedia.Audiobook,
                intent = intent,
                savedPlace = savedPlace,
                editionFinished = editionFinished,
                workFinished = workFinished,
            ),
        )
        if (!lookupSession.state.isActive && savedPlace != null) {
            lookupSession.showResumeOffer(resumeOfferStore.hasOffer(book.id))
        }
    }

    private fun publishLookup() {
        mutableState.update { it.copy(lookup = lookupSession.state) }
    }

    private fun audioPlace(
        positionSeconds: Double,
        durationSeconds: Double,
    ): LookupPlace {
        val seconds = if (positionSeconds.isFinite()) positionSeconds.coerceAtLeast(0.0) else 0.0
        val percent =
            if (durationSeconds.isFinite() && durationSeconds > 0.0) {
                (seconds / durationSeconds * 100.0).coerceIn(0.0, 100.0)
            } else {
                0.0
            }
        return LookupPlace(
            locator = "audio:${formatAudioSeconds(seconds)}",
            percent = percent,
            positionSeconds = seconds,
        )
    }

    private fun secondsOf(place: LookupPlace): Double? =
        place.positionSeconds?.takeIf { it.isFinite() && it >= 0.0 }
            ?: parseAudioSeconds(place.locator)

    private fun writeAudioPlace(
        place: LookupPlace,
        readingStatus: ReadingStatus = ReadingStatus.Reading,
    ) {
        val book = currentBook ?: return
        val seconds = secondsOf(place) ?: return
        val duration = mutableState.value.durationSeconds.takeIf { it > 0.0 }
        val rate = mutableState.value.playbackRate.toDouble()
        mutableState.update { it.copy(positionSeconds = seconds) }
        scope.launch {
            runCatching {
                progress.saveAudio(
                    bookId = book.id,
                    positionSeconds = seconds,
                    durationSeconds = duration,
                    readingStatus = readingStatus,
                    playbackRate = rate,
                )
                onSyncNeeded()
            }
        }
    }

    override fun lookupGoBack() {
        val effect = lookupSession.goBack()
        if (effect is LookupEffect.Closed) {
            if (effect.recordResumeOffer) currentBook?.let { resumeOfferStore.markOffer(it.id) }
            publishLookup()
            val seconds = effect.restore?.let(::secondsOf) ?: return
            lastSavedAtMillis = nowMillis()
            seekToInternal(seconds, persist = false)
        }
    }

    override fun lookupReadFromHere() {
        if (currentBook == null) return
        val stateNow = mutableState.value
        val place = audioPlace(currentPositionSeconds(), stateNow.durationSeconds)
        val effect =
            lookupSession.readFromHere(
                currentPlace = place,
                previousReadingStatus = savedReadingStatus,
                previousFinishedAtMillis = savedFinishedAtMillis,
                previousReopenPending = savedReopenPending,
            )
        if (effect is LookupEffect.CommitPlace) {
            if (savedReadingStatus == ReadingStatus.Unread) {
                savedReadingStatus = ReadingStatus.Reading
            }
            publishLookup()
            writeAudioPlace(place)
            lastSavedAtMillis = nowMillis()
        }
    }

    override fun lookupUndo() {
        val effect = lookupSession.undoMove()
        if (effect is LookupEffect.RestorePlace) {
            publishLookup()
            restoreAudioPlace(effect)
        }
    }

    private fun restoreAudioPlace(effect: LookupEffect.RestorePlace) {
        val book = currentBook ?: return
        val place = effect.place
        val seconds = place?.let(::secondsOf)
        val locator = place?.locator.orEmpty()
        val percent = place?.percent ?: 0.0
        val status =
            effect.readingStatus
                ?: if (place == null) ReadingStatus.Unread else ReadingStatus.Reading
        val finishedAt = effect.finishedAtMillis
        val reopen = effect.reopenPending
        savedReadingStatus = status
        savedFinishedAtMillis = finishedAt
        savedReopenPending = reopen
        if (place == null) {
            mutableState.update { it.copy(positionSeconds = 0.0) }
            lastSavedAtMillis = nowMillis()
            seekToInternal(0.0, persist = false)
        } else if (seconds != null) {
            mutableState.update { it.copy(positionSeconds = seconds) }
            lastSavedAtMillis = nowMillis()
            seekToInternal(seconds, persist = false)
        }
        scope.launch {
            runCatching {
                progress.restoreProgress(
                    bookId = book.id,
                    locator = locator,
                    percent = percent,
                    readingStatus = status,
                    finishedAtMillis = finishedAt,
                    reopenPending = reopen,
                    positionSeconds = seconds,
                )
                onSyncNeeded()
            }
        }
    }

    override fun lookupDismissUndo() {
        lookupSession.dismissMoveUndo()
        publishLookup()
    }

    override fun lookupRequestReadAgain() {
        lookupSession.requestReadAgain()
        publishLookup()
    }

    override fun lookupCancelReadAgain() {
        lookupSession.cancelReadAgain()
        publishLookup()
    }

    override fun lookupConfirmReadAgain() {
        val book = currentBook ?: return
        val stateNow = mutableState.value
        val place = audioPlace(currentPositionSeconds(), stateNow.durationSeconds)
        val effect = lookupSession.confirmReadAgain(place)
        if (effect is LookupEffect.CommitPlace && effect.reopen) {
            savedReadingStatus = ReadingStatus.Reading
            savedFinishedAtMillis = null
            savedReopenPending = true
            publishLookup()
            lastSavedAtMillis = nowMillis()
            val seconds = secondsOf(place) ?: return
            val rate = stateNow.playbackRate.toDouble()
            scope.launch {
                runCatching {
                    progress.reopen(
                        bookId = book.id,
                        locator = place.locator,
                        percent = place.percent,
                        positionSeconds = seconds,
                        playbackRate = rate,
                    )
                    onSyncNeeded()
                }
            }
            mutableState.update { it.copy(positionSeconds = seconds) }
        }
    }

    override fun lookupContinueResumeOffer() {
        if (lookupSession.chooseContinue()) {
            currentBook?.let { resumeOfferStore.clearOffer(it.id) }
        }
        publishLookup()
    }

    override fun lookupDismissResumeOffer() {
        if (lookupSession.dismissResumeOffer()) {
            currentBook?.let { resumeOfferStore.clearOffer(it.id) }
        }
        publishLookup()
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob =
            scope.launch {
                lastTickAtMillis = nowMillis()
                while (isActive) {
                    delay(TICK_MILLIS)
                    tick()
                }
            }
    }

    private fun tick() {
        val exo = player ?: return
        val now = nowMillis()
        val elapsed = (now - lastTickAtMillis).coerceAtLeast(0L)
        lastTickAtMillis = now
        updatePositionInState()
        if (currentBook == null) return
        if (exo.isPlaying && lookupSession.state.isActive) {
            lookupSession.onPlaybackAdvanced(elapsed)
            if (lookupSession.state != mutableState.value.lookup) publishLookup()
        }
        if (exo.isPlaying) {
            val deadline = sleepDeadlineMillis
            if (deadline != null) {
                val remaining = (deadline - now).coerceAtLeast(0L)
                if (remaining <= 0L) {
                    exo.pause()
                    clearSleepTimer()
                    persistPositionAsync()
                    return
                }
                mutableState.update { it.copy(sleepRemainingMillis = remaining) }
            }
            val chapterEnd = sleepChapterEndSeconds
            if (chapterEnd != null && currentPositionSeconds() >= chapterEnd - 0.05) {
                exo.pause()
                clearSleepTimer()
                persistPositionAsync()
                return
            }
            if (now - lastSavedAtMillis >= POSITION_SAVE_INTERVAL_MILLIS) {
                lastSavedAtMillis = now
                persistPositionAsync()
            }
        } else if (sleepDeadlineMillis != null) {
            // Keep the displayed remaining time honest when paused briefly.
            mutableState.update {
                it.copy(sleepRemainingMillis = (sleepDeadlineMillis ?: now).let { d -> (d - now).coerceAtLeast(0L) })
            }
            if (elapsed <= 0L) return
        }
    }

    private fun updatePositionInState() {
        val exo = player ?: return
        val current = mutableState.value
        if (!current.loaded) return
        backfillDurationIfNeeded(exo)
        val position = currentPositionSeconds()
        val chapters = current.chapters
        val chapterIndex = AudioPlaybackMath.chapterIndexAt(chapters, position)
        val trackIndex = exo.currentMediaItemIndex.coerceAtLeast(0)
        mutableState.update {
            it.copy(
                positionSeconds = position,
                currentChapterIndex = chapterIndex,
                currentTrackIndex = trackIndex,
            )
        }
    }

    private fun backfillDurationIfNeeded(exo: ExoPlayer) {
        val current = mutableState.value
        if (!current.loaded || current.durationSeconds > 0.0) return
        val ms = exo.duration
        if (ms <= 0L || ms == C.TIME_UNSET) return
        val trackSeconds = ms / 1000.0
        val trackIndex = exo.currentMediaItemIndex.coerceAtLeast(0)
        val track = currentTracks.getOrNull(trackIndex)
        val estimated =
            if (currentTracks.size <= 1) {
                trackSeconds
            } else {
                (track?.startOffsetSeconds ?: 0.0) + trackSeconds
            }
        if (estimated > 0.0) {
            mutableState.update { it.copy(durationSeconds = estimated) }
        }
    }

    private fun currentPositionSeconds(): Double {
        val exo = player ?: return mutableState.value.positionSeconds
        val tracks = currentTracks
        if (tracks.isEmpty()) {
            val ms = exo.currentPosition
            return if (ms > 0 && ms != C.TIME_UNSET) ms / 1000.0 else 0.0
        }
        val index = exo.currentMediaItemIndex.coerceIn(0, tracks.lastIndex)
        val ms = exo.currentPosition
        val seconds = if (ms > 0 && ms != C.TIME_UNSET) ms / 1000.0 else 0.0
        return AudioPlaybackMath.absoluteSeconds(tracks, index, seconds)
    }

    private fun durationOf(
        book: Book,
        tracks: List<AudioTrack>,
    ): Double {
        val fromBook = book.totalDurationSeconds ?: 0.0
        if (fromBook > 0.0) return fromBook
        val fromTracks =
            tracks
                .filter { it.durationSeconds > 0.0 }
                .maxOfOrNull { it.startOffsetSeconds + it.durationSeconds }
                ?: 0.0
        if (fromTracks > 0.0) return fromTracks
        val ms = player?.duration ?: C.TIME_UNSET
        return if (ms > 0 && ms != C.TIME_UNSET) ms / 1000.0 else 0.0
    }

    private fun applySmartRewindOnResume() {
        val paused = pausedAtMillis ?: return
        pausedAtMillis = null
        val pauseDuration = (nowMillis() - paused).coerceAtLeast(0L)
        val rewind = AudioPlaybackMath.smartRewindSeconds(pauseDuration)
        if (rewind <= 0.0 || currentBook == null) return
        val target = (currentPositionSeconds() - rewind).coerceAtLeast(0.0)
        seekToInternal(target, persist = false)
    }

    private fun persistPositionAsync(readingStatus: ReadingStatus? = null) {
        if (stoppingFromLookup || !lookupSession.canSaveProgress()) return
        val book = currentBook ?: return
        val position = currentPositionSeconds()
        val duration = mutableState.value.durationSeconds.takeIf { it > 0.0 }
        val status =
            readingStatus
                ?: if (duration != null && position >= duration - 0.5) ReadingStatus.Finished else ReadingStatus.Reading
        val rate = mutableState.value.playbackRate.toDouble()
        if (savedReadingStatus == ReadingStatus.Unread || status == ReadingStatus.Finished) {
            savedReadingStatus = status
        }
        mutableState.update { it.copy(positionSeconds = position) }
        scope.launch {
            runCatching {
                progress.saveAudio(
                    bookId = book.id,
                    positionSeconds = position,
                    durationSeconds = duration,
                    readingStatus = status,
                    playbackRate = rate,
                )
                onSyncNeeded()
            }
        }
    }

    private fun adoptExternalBook(bookId: String) {
        if (currentBook?.id == bookId) return
        adoptJob?.cancel()
        adoptJob =
            scope.launch {
                stoppingFromLookup = false
                val book = library.book(bookId) ?: return@launch
                val progressState = progress.get(bookId)
                openLookupForBook(book, progressState, LookupIntent.Continue)
                val tracks = book.playableTracks
                val speed = startSpeed(bookId, progressState?.playbackRate)
                preferences.setSpeed(bookId, speed)
                player?.setPlaybackSpeed(speed)
                currentBook = book
                currentTracks = tracks
                lastSavedAtMillis = nowMillis()
                progress.openBook(bookId)
                val position = currentPositionSeconds()
                mutableState.update {
                    it.copy(
                        loading = false,
                        loaded = true,
                        error = false,
                        bookId = book.id,
                        title = book.title,
                        author = book.author,
                        coverVersion = book.coverVersion,
                        durationSeconds = durationOf(book, tracks),
                        positionSeconds = position,
                        isPlaying = player?.isPlaying == true,
                        playbackRate = speed,
                        chapters = book.chapters,
                        currentChapterIndex = AudioPlaybackMath.chapterIndexAt(book.chapters, position),
                        tracks = tracks,
                        currentTrackIndex = player?.currentMediaItemIndex?.coerceAtLeast(0) ?: 0,
                        skipBackwardSeconds = preferences.skipBackwardSeconds.value,
                        skipForwardSeconds = preferences.skipForwardSeconds.value,
                        lookup = lookupSession.state,
                    )
                }
            }
    }

    /**
     * Starts the service plainly: Media3 moves it to the foreground itself when
     * the sound starts. A foreground start would end the app when a book that
     * cannot load never starts to play.
     */
    private fun ensureServiceStarted() {
        runCatching { appContext.startService(Intent(appContext, NostosAudioService::class.java)) }
    }

    companion object {
        const val TICK_MILLIS = 125L
        const val POSITION_SAVE_INTERVAL_MILLIS = 10_000L

        private fun defaultPlayer(
            context: Context,
            okHttpClient: OkHttpClient,
        ): ExoPlayer {
            val dataSourceFactory =
                DefaultDataSource.Factory(
                    context,
                    OkHttpDataSource.Factory(okHttpClient),
                )
            val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)
            return ExoPlayer
                .Builder(context)
                .setMediaSourceFactory(mediaSourceFactory)
                .build()
        }
    }
}
