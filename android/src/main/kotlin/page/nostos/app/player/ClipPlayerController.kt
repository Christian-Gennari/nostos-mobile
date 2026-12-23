package page.nostos.app.player

import android.content.Context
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
import page.nostos.shared.repository.Annotation
import page.nostos.shared.repository.AudioPlaybackMath
import page.nostos.shared.repository.AudioRepository
import page.nostos.shared.repository.AudioTrack
import page.nostos.shared.repository.Book
import page.nostos.shared.repository.LibraryRepository
import page.nostos.shared.repository.TrackSource
import page.nostos.shared.repository.parseAudioSeconds

/** State of a standalone clip playing on its own, from clip start to clip end. */
data class ClipPlaybackState(
    val active: Boolean = false,
    val loading: Boolean = false,
    val error: Boolean = false,
    val bookId: String? = null,
    val annotationId: String? = null,
    val clipStartSeconds: Double = 0.0,
    val clipEndSeconds: Double = 0.0,
    val positionSeconds: Double = 0.0,
    val isPlaying: Boolean = false,
)

/**
 * Plays one audio clip on its own: seeks to the clip start, stops exactly at
 * the clip end and exposes progress for the clip bar on any screen.
 */
@androidx.annotation.OptIn(UnstableApi::class)
class ClipPlayerController(
    context: Context,
    private val scope: CoroutineScope,
    private val library: LibraryRepository,
    private val audio: AudioRepository,
    private val tokenProvider: suspend () -> String?,
    private val originProvider: () -> String?,
    private val okHttpClient: OkHttpClient,
    private val createPlayer: (Context) -> ExoPlayer = { ctx -> defaultPlayer(ctx, okHttpClient) },
) {
    private val appContext = context.applicationContext
    private val mutableState = MutableStateFlow(ClipPlaybackState())
    val state: StateFlow<ClipPlaybackState> = mutableState.asStateFlow()

    private var player: ExoPlayer? = null
    private var ticker: Job? = null
    private var playJob: Job? = null
    private var trackOffsetSeconds: Double = 0.0
    private var clipStartSeconds: Double = 0.0
    private var clipEndSeconds: Double = 0.0

    private val listener =
        object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                mutableState.update { it.copy(isPlaying = isPlaying) }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) {
                    stopPlayback()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                mutableState.update { it.copy(error = true, isPlaying = false, loading = false) }
            }
        }

    /** Starts playing the clip of [annotation] in [bookId] on its own. */
    fun play(
        bookId: String,
        annotation: Annotation,
    ) {
        val start = annotation.clipStartSeconds ?: parseAudioSeconds(annotation.sourceAnchorValue) ?: return
        val end = annotation.clipEndSeconds ?: parseAudioSeconds(annotation.passageEnd) ?: return
        if (end <= start) return
        playJob?.cancel()
        playJob =
            scope.launch {
                try {
                    val book = library.book(bookId) ?: error("Book missing")
                    val tracks = book.playableTracks
                    if (tracks.isEmpty()) error("No tracks")
                    val location = AudioPlaybackMath.locate(tracks, start) ?: error("Position missing")
                    val source =
                        audio.resolveSource(
                            origin = originProvider().orEmpty(),
                            token = tokenProvider(),
                            book = book,
                            track = location.track,
                        )
                    val item =
                        AudioPlayerMedia
                            .buildItems(book, listOf(TrackSource(location.track, source)))
                            .single()
                    val exo = ensurePlayer()
                    trackOffsetSeconds = location.track.startOffsetSeconds
                    clipStartSeconds = start
                    clipEndSeconds = end
                    exo.setMediaItem(item)
                    exo.prepare()
                    mutableState.value =
                        ClipPlaybackState(
                            active = true,
                            loading = true,
                            bookId = bookId,
                            annotationId = annotation.id,
                            clipStartSeconds = start,
                            clipEndSeconds = end,
                            positionSeconds = start,
                            isPlaying = false,
                        )
                    startTicker()
                    awaitPreparedAndSeek(exo, location.positionInTrackSeconds)
                    mutableState.update { it.copy(loading = false) }
                    exo.playWhenReady = true
                    exo.play()
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    mutableState.update { it.copy(loading = false, error = true, isPlaying = false) }
                }
            }
    }

    private suspend fun awaitPreparedAndSeek(
        exo: ExoPlayer,
        positionInTrackSeconds: Double,
    ) {
        repeat(40) {
            if (exo.playbackState == Player.STATE_READY || exo.playbackState == Player.STATE_ENDED) {
                exo.seekTo((positionInTrackSeconds * 1000.0).toLong().coerceAtLeast(0L))
                return
            }
            delay(50)
        }
        exo.seekTo((positionInTrackSeconds * 1000.0).toLong().coerceAtLeast(0L))
    }

    /** Pauses or resumes the clip; at the end it starts again from the clip start. */
    fun toggle() {
        val exo = player ?: return
        if (exo.isPlaying) {
            exo.pause()
            return
        }
        if (currentAbsolute() >= clipEndSeconds - 0.1) {
            exo.seekTo(((clipStartSeconds - trackOffsetSeconds).coerceAtLeast(0.0) * 1000.0).toLong())
        }
        exo.playWhenReady = true
        exo.play()
    }

    /** Stops clip playback and clears the bar. */
    fun stop() {
        playJob?.cancel()
        stopPlayback()
        mutableState.value = ClipPlaybackState()
    }

    private fun stopPlayback() {
        ticker?.cancel()
        ticker = null
        player?.pause()
    }

    /** Releases the clip player, for unpair or local data replacement. */
    fun release() {
        stop()
        player?.removeListener(listener)
        runCatching { player?.release() }
        player = null
    }

    private fun ensurePlayer(): ExoPlayer {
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
        player = created
        return created
    }

    private fun startTicker() {
        ticker?.cancel()
        ticker =
            scope.launch {
                while (isActive) {
                    delay(TICK_MILLIS)
                    val exo = player ?: continue
                    val position = currentAbsolute()
                    mutableState.update {
                        it.copy(
                            positionSeconds = position,
                            isPlaying = exo.isPlaying,
                        )
                    }
                    if (mutableState.value.active && position >= clipEndSeconds - 0.05) {
                        exo.pause()
                        mutableState.update {
                            it.copy(
                                positionSeconds = clipEndSeconds,
                                isPlaying = false,
                            )
                        }
                    }
                }
            }
    }

    private fun currentAbsolute(): Double {
        val exo = player ?: return mutableState.value.positionSeconds
        val ms = exo.currentPosition
        val seconds = if (ms > 0 && ms != C.TIME_UNSET) ms / 1000.0 else 0.0
        return trackOffsetSeconds + seconds
    }

    companion object {
        const val TICK_MILLIS = 200L

        private fun defaultPlayer(
            context: Context,
            okHttpClient: OkHttpClient,
        ): ExoPlayer {
            val dataSourceFactory =
                DefaultDataSource.Factory(
                    context,
                    OkHttpDataSource.Factory(okHttpClient),
                )
            return ExoPlayer
                .Builder(context)
                .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
                .build()
        }
    }
}
