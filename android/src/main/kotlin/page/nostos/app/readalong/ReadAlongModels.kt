package page.nostos.app.readalong

import kotlinx.coroutines.flow.StateFlow
import page.nostos.app.player.AudioPlayerController
import page.nostos.app.player.PlayerUiState
import page.nostos.shared.lookup.LookupIntent
import page.nostos.shared.protocol.BookSyncStatus
import page.nostos.shared.protocol.BookSyncStatusDto
import page.nostos.shared.protocol.SyncMapCueDto

/** The speeds the companion bar offers, as the web player lists them. */
val READ_ALONG_RATES: List<Double> = listOf(0.75, 1.0, 1.25, 1.5, 2.0)

/** How far the companion bar's skip buttons move the audio. */
const val READ_ALONG_SKIP_SECONDS = 15.0

/** The first sync-map status poll delay while Queued, Processing or Partial. */
const val READ_ALONG_SYNC_POLL_MS = 2_500L

/** The longest poll delay; a long transcription is asked about less and less often. */
const val READ_ALONG_SYNC_POLL_MAX_MS = 30_000L

/** Whether the text viewport follows the spoken cue or the person browses freely. */
enum class ReadAlongFollowState {
    Following,
    Detached,
}

/** Outcome of presenting one cue on the attached reader. */
enum class ReadAlongPresentResult {
    /** The cue is painted and visible in the current viewport. */
    PresentedVisible,

    /** The cue was painted or resolved, but lies off-screen (e.g., while detached). */
    PresentedOffScreen,

    /** No cue was painted (cue was null or outside the active chapter while detached). */
    Cleared,

    /** Presentation failed transiently (e.g., script/page not ready yet); caller may retry. */
    Failed,
}

/** The progress label a syncing pair shows, for the bar's status pill and menu. */
sealed interface ReadAlongSyncProgress {
    data object Syncing : ReadAlongSyncProgress

    data class Chunks(
        val completed: Int,
        val total: Int,
    ) : ReadAlongSyncProgress
}

/** A status line or refusal shown above the companion bar. */
sealed interface ReadAlongNotice {
    /** "Could not find this audio moment in the book." */
    data object AudioMomentNotFound : ReadAlongNotice

    /** "Could not read text on this page to match." */
    data object PageTextNotFound : ReadAlongNotice

    /** "Moved audio to 2:15." */
    data class MovedAudio(
        val seconds: Double,
        val withHours: Boolean,
    ) : ReadAlongNotice

    /** "Audiobook is ahead at 12:30." Offers a quiet jump to where audio left off. */
    data class AudioAhead(
        val seconds: Double,
        val withHours: Boolean,
    ) : ReadAlongNotice

    /** "Could not find this page in the audiobook." */
    data object PageNotFound : ReadAlongNotice

    /** "Text synced with partial coverage. Some passages may not highlight." */
    data object PartialCoverage : ReadAlongNotice

    /** "Preparing the text. Highlighting starts when it is ready." Shown once and goes away by itself. */
    data object TextPreparing : ReadAlongNotice

    /** The person asked for a sync, but the service is busy; the session tries again by itself. */
    data object SyncWaiting : ReadAlongNotice

    /** "Could not sync text for this edition." */
    data object SyncFailed : ReadAlongNotice

    /** The server refused the sync request. */
    data object SyncRefused : ReadAlongNotice

    /** "Live text sync needs speech-to-text configured in Settings." */
    data object SyncTranscriptionUnavailable : ReadAlongNotice
}

/** One immutable snapshot of the companion audiobook session. */
data class ReadAlongUiState(
    /** True while a text reader is attached and can offer the companion bar. */
    val available: Boolean = false,
    val active: Boolean = false,
    val audioBookId: String? = null,
    val playing: Boolean = false,
    val loading: Boolean = false,
    val loadError: Boolean = false,
    val currentTime: Double = 0.0,
    val duration: Double = 0.0,
    val rate: Double = 1.0,
    val currentChapter: String? = null,
    val notice: ReadAlongNotice? = null,
    val matching: Boolean = false,
    val followState: ReadAlongFollowState = ReadAlongFollowState.Following,
    val syncStatus: BookSyncStatusDto? = null,
    val hasSyncCues: Boolean = false,
    val syncPreparing: Boolean = false,
    /** True while a sync that could not run now waits for its next automatic try. */
    val syncWaiting: Boolean = false,
    /** True when the person moved away while sync cues are active. */
    val detached: Boolean = false,
    /** False when the person browses freely with the audio playing in the background. */
    val followTextEnabled: Boolean = true,
) {
    val buffering: Boolean
        get() = loading

    val syncInProgress: Boolean
        get() = syncStatus?.inProgress == true

    val syncProgress: ReadAlongSyncProgress?
        get() {
            val status = syncStatus ?: return null
            return when (status.status) {
                BookSyncStatus.QUEUED -> {
                    ReadAlongSyncProgress.Syncing
                }

                BookSyncStatus.PROCESSING, BookSyncStatus.PARTIAL -> {
                    if (status.totalChunks > 0) {
                        ReadAlongSyncProgress.Chunks(status.completedChunks, status.totalChunks)
                    } else {
                        ReadAlongSyncProgress.Syncing
                    }
                }

                else -> {
                    null
                }
            }
        }
}

/** The part of the process-wide audiobook player the companion uses. */
interface ReadAlongAudio {
    val state: StateFlow<PlayerUiState>

    fun playBook(
        bookId: String,
        startSeconds: Double? = null,
        lookupIntent: LookupIntent = LookupIntent.Continue,
    )

    fun togglePlayPause()

    fun pause()

    fun seekTo(
        seconds: Double,
        persist: Boolean = true,
    )

    fun setSpeed(speed: Float)

    fun stop()
}

/** Wraps the one [AudioPlayerController]; no second player is created. */
class ControllerReadAlongAudio(
    private val controller: AudioPlayerController,
) : ReadAlongAudio {
    override val state: StateFlow<PlayerUiState>
        get() = controller.state

    override fun playBook(
        bookId: String,
        startSeconds: Double?,
        lookupIntent: LookupIntent,
    ) = controller.openBook(bookId, startSeconds, lookupIntent)

    override fun togglePlayPause() = controller.togglePlayPause()

    override fun pause() = controller.pause()

    override fun seekTo(
        seconds: Double,
        persist: Boolean,
    ) = controller.seekTo(seconds, persist)

    override fun setSpeed(speed: Float) = controller.setSpeed(speed)

    override fun stop() = controller.stop()
}

/**
 * What the companion bar needs from one EPUB or PDF reader: where the person
 * is, how to paint or clear the spoken sentence, and how to find the cue on
 * the visible page.
 */
interface ReadAlongReader {
    fun textBookId(): String

    /** Whether this reader supports dense sentence sync. */
    fun canSyncText(): Boolean

    /** Reading-order index of the chapter (EPUB), for the prepare priority. */
    fun currentSpineIndex(): Int? = null

    fun setActive(active: Boolean)

    /** Clears the mark and forgets the presented cue. */
    fun end()

    suspend fun presentCue(
        cue: SyncMapCueDto?,
        followPage: Boolean,
        force: Boolean = false,
    ): ReadAlongPresentResult

    suspend fun cueAtVisiblePage(cues: List<SyncMapCueDto>): SyncMapCueDto?

    /** Whether there is readable text on the visible page. */
    suspend fun hasReadableText(): Boolean = true

    /**
     * Current visible prose, trimmed and cut cleanly to at most 800 characters,
     * for the on-demand alignment lookup. Never logged.
     */
    suspend fun visibleExcerpt(): String? = null

    /** Whole-book reading progress percent (0..100) when the reader knows it. */
    fun progressPercent(): Double? = null
}
