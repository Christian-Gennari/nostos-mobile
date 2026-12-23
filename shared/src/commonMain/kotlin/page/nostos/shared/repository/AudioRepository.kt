package page.nostos.shared.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import page.nostos.shared.store.LocalFileStates
import page.nostos.shared.store.NostosDatabase
import page.nostos.shared.store.toEntity
import page.nostos.shared.store.toInfo
import page.nostos.shared.store.writeTransaction
import page.nostos.shared.util.LocalClock

/**
 * Reads and writes audio playback state: downloaded track rows and the source
 * of each track for streaming with bearer auth when it is not downloaded.
 */
class AudioRepository(
    private val db: NostosDatabase,
    private val clock: LocalClock = LocalClock.System,
) {
    /** Local download rows of one audiobook's tracks, track order. */
    fun observeTracks(bookId: String): Flow<List<LocalTrackInfo>> =
        db.localTrackDao().observeForBook(bookId).map { rows -> rows.map { it.toInfo() } }

    /** One track's local state, or null when it was never queued. */
    suspend fun track(
        bookId: String,
        trackIndex: Int,
    ): LocalTrackInfo? = db.localTrackDao().get(bookId, trackIndex)?.toInfo()

    /** All local track rows of one book, read once. */
    suspend fun tracks(bookId: String): List<LocalTrackInfo> = db.localTrackDao().getForBook(bookId).map { it.toInfo() }

    /** Every local track row, for recovery and cleanup. */
    suspend fun allTracks(): List<LocalTrackInfo> = db.localTrackDao().getAll().map { it.toInfo() }

    /** Saves one track's download state. Not part of the server outbox. */
    suspend fun saveTrack(info: LocalTrackInfo) {
        db.writeTransaction {
            db.localTrackDao().upsert(info.toEntity())
        }
    }

    /** Removes one track row. */
    suspend fun deleteTrack(
        bookId: String,
        trackIndex: Int,
    ) {
        db.writeTransaction {
            db.localTrackDao().delete(bookId, trackIndex)
        }
    }

    /** Removes every track row of a book. */
    suspend fun deleteTracks(bookId: String) {
        db.writeTransaction {
            db.localTrackDao().deleteForBook(bookId)
        }
    }

    /**
     * Resolves where to read one track from: its downloaded local file when
     * present, otherwise the authenticated `/mobile/v1` stream URL with the
     * bearer token in the request headers.
     */
    suspend fun resolveSource(
        origin: String,
        token: String?,
        book: Book,
        track: AudioTrack,
    ): AudioPlaybackSource {
        val base = origin.trimEnd('/')
        val url =
            if (track.singleFile) {
                "$base/mobile/v1/books/${book.id}/file"
            } else {
                "$base/mobile/v1/books/${book.id}/tracks/${track.index}"
            }
        if (track.singleFile) {
            val local = db.localFileDao().get(book.id)?.toInfo()
            if (local?.state == LocalFileState.Done && !local.localPath.isNullOrBlank()) {
                val exists = local.localPath
                return AudioPlaybackSource.Local(exists)
            }
        } else {
            val local = db.localTrackDao().get(book.id, track.index)?.toInfo()
            if (local?.isDownloaded == true) {
                return AudioPlaybackSource.Local(local.localPath.orEmpty())
            }
        }
        val headers =
            if (token.isNullOrBlank()) {
                emptyMap()
            } else {
                mapOf("Authorization" to "Bearer $token")
            }
        return AudioPlaybackSource.Remote(url = url, headers = headers)
    }

    /** Resolves all playable tracks of a book in order. */
    suspend fun resolvePlaylist(
        origin: String,
        token: String?,
        book: Book,
    ): List<TrackSource> =
        book.playableTracks.map { track ->
            TrackSource(track = track, source = resolveSource(origin, token, book, track))
        }

    /** Re-queues running track rows after an app restart. */
    suspend fun requeueInterrupted(nowMillis: Long = clock.nowMillis()) {
        db.writeTransaction {
            for (entity in db.localTrackDao().getAll()) {
                if (entity.state == LocalFileStates.RUNNING || entity.state == LocalFileStates.QUEUED) {
                    db.localTrackDao().upsert(entity.copy(state = LocalFileStates.QUEUED, updatedAtMillis = nowMillis))
                }
            }
        }
    }
}

/** One track paired with the source the player should read it from. */
data class TrackSource(
    val track: AudioTrack,
    val source: AudioPlaybackSource,
)
