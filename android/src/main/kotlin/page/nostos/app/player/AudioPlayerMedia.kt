package page.nostos.app.player

import android.os.Bundle
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import page.nostos.shared.repository.AudioPlaybackSource
import page.nostos.shared.repository.Book
import page.nostos.shared.repository.TrackSource
import java.io.File

/** Builds Media3 media items for resolved audiobook tracks. */
object AudioPlayerMedia {
    const val EXTRA_BOOK_ID = "page.nostos.app.player.BOOK_ID"
    const val EXTRA_TRACK_INDEX = "page.nostos.app.player.TRACK_INDEX"
    const val EXTRA_TRACK_START_SECONDS = "page.nostos.app.player.TRACK_START_SECONDS"
    const val EXTRA_TRACK_DURATION_SECONDS = "page.nostos.app.player.TRACK_DURATION_SECONDS"

    fun buildItems(
        book: Book,
        playlist: List<TrackSource>,
    ): List<MediaItem> =
        playlist.map { entry ->
            val track = entry.track
            val uri =
                when (val source = entry.source) {
                    is AudioPlaybackSource.Local -> File(source.path).toUri()
                    is AudioPlaybackSource.Remote -> source.url.toUri()
                }
            val extras =
                Bundle().apply {
                    putString(EXTRA_BOOK_ID, book.id)
                    putInt(EXTRA_TRACK_INDEX, track.index)
                    putDouble(EXTRA_TRACK_START_SECONDS, track.startOffsetSeconds)
                    putDouble(EXTRA_TRACK_DURATION_SECONDS, track.durationSeconds)
                }
            val metadata =
                MediaMetadata
                    .Builder()
                    .setTitle(track.title.ifBlank { book.title })
                    .setArtist(book.author)
                    .setAlbumTitle(book.title)
                    .setAlbumArtist(book.author)
                    .setIsBrowsable(false)
                    .setIsPlayable(true)
                    .setExtras(extras)
                    .build()
            MediaItem
                .Builder()
                .setMediaId("nostos:track:${book.id}:${track.index}")
                .setUri(uri)
                .setMediaMetadata(metadata)
                .build()
        }

    fun browseItem(
        mediaId: String,
        title: String,
        subtitle: String? = null,
        browsable: Boolean = true,
        playable: Boolean = false,
    ): MediaItem {
        val metadata =
            MediaMetadata
                .Builder()
                .setTitle(title)
                .setSubtitle(subtitle)
                .setIsBrowsable(browsable)
                .setIsPlayable(playable)
                .build()
        return MediaItem
            .Builder()
            .setMediaId(mediaId)
            .setMediaMetadata(metadata)
            .build()
    }

    fun universe(): String = AudioCommands.ROOT_ID
}
