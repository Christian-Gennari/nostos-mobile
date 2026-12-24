package page.nostos.shared.repository

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** A book type the library filter accepts. */
enum class BookType(
    val wire: String,
) {
    Ebook("ebook"),
    Audiobook("audiobook"),
    Physical("physical"),
    ;

    companion object {
        fun fromWire(value: String?): BookType = entries.firstOrNull { it.wire == value } ?: Ebook
    }
}

/** Reading status the server and library use. */
enum class ReadingStatus(
    val wire: String,
) {
    Unread("unread"),
    Reading("reading"),
    Finished("finished"),
    ;

    companion object {
        fun fromWire(value: String?): ReadingStatus = entries.firstOrNull { it.wire == value } ?: Unread
    }
}

/** How an annotation is shown. */
enum class AnnotationKind(
    val wire: String,
) {
    Note("note"),
    Passage("passage"),
    ;

    companion object {
        fun fromWire(value: String?): AnnotationKind = entries.firstOrNull { it.wire == value } ?: Note
    }
}

/** Whether an annotation anchor can be drawn in the book. */
enum class PlacedState {
    Unknown,
    Placed,
    NotPlaced,
}

/** Why a local book file download failed; stored in `local_files.failureReason`. */
object LocalFileFailureReasons {
    const val INTERRUPTED = "interrupted"
    const val OFFLINE = "offline"
    const val SERVER = "server"
    const val STORAGE = "storage"
    const val NO_SPACE = "no_space"
    const val OTHER = "other"
}

/** A stable fingerprint of the server book file, tracked on download. */
fun fileFingerprintOf(
    etag: String?,
    size: Long?,
    hash: String?,
    updatedAt: String?,
): String? {
    if (etag.isNullOrBlank() && size == null && hash.isNullOrBlank() && updatedAt.isNullOrBlank()) return null
    return listOf(
        "etag=${etag.orEmpty()}",
        "size=${size?.toString().orEmpty()}",
        "hash=${hash.orEmpty()}",
        "updated=${updatedAt.orEmpty()}",
    ).joinToString("|")
}

/** Download state of a book file on this device. */
enum class LocalFileState {
    None,
    Queued,
    Running,
    Paused,
    WaitingWifi,
    Failed,
    Done,
}

/** Sort order of the library grid. */
enum class LibrarySort {
    Title,
    Author,
    Recent,
    Added,
}

/** Filters of the library grid; null members do not filter. */
data class LibraryFilter(
    val collectionId: String? = null,
    val type: BookType? = null,
    val status: ReadingStatus? = null,
    val downloaded: Boolean? = null,
)

/** Light book data for a grid, desk or edition list; never note bodies. */
data class BookSummary(
    val id: String,
    val workId: String,
    val type: BookType,
    val title: String,
    val author: String?,
    val series: String?,
    val coverVersion: String?,
    /** Whether a book file exists on the server. */
    val hasFile: Boolean,
    /** Whether a book file is downloaded on this phone. */
    val downloaded: Boolean = false,
    val readingStatus: ReadingStatus,
    val progressPercent: Double,
    val location: String?,
    val lastReadAtMillis: Long?,
    val favourite: Boolean,
    val rating: Int,
    /** Book file format such as `epub` or `pdf`; null when unknown. */
    val format: String? = null,
    /** Number of editions of this work in the observed list; 1 for a single edition. */
    val editionCount: Int = 1,
    /** Distinct edition types of this work, in a stable order. */
    val editionTypes: List<BookType> = listOf(type),
)

/** The home desk: the book to continue and the other open books. */
data class HomeDesk(
    val current: BookSummary?,
    val open: List<BookSummary>,
)

/** One audio track of an audiobook; single-file books use one track with index 0. */
@Serializable
data class AudioTrack(
    val index: Int,
    val title: String = "",
    @SerialName("duration_seconds")
    val durationSeconds: Double = 0.0,
    @SerialName("start_offset_seconds")
    val startOffsetSeconds: Double = 0.0,
    @SerialName("size_bytes")
    val sizeBytes: Long = 0,
    @SerialName("mime_type")
    val mimeType: String = "",
    val etag: String = "",
    /** True for a one-file audiobook served by `/books/{id}/file`. */
    @SerialName("single_file")
    val singleFile: Boolean = false,
)

/** One chapter of an audiobook, in whole-book seconds. */
@Serializable
data class AudioChapter(
    val title: String = "",
    @SerialName("start_seconds")
    val startSeconds: Double = 0.0,
    @SerialName("end_seconds")
    val endSeconds: Double? = null,
)

/** Canonical audio anchor kinds stored on clips. */
object AudioAnchorKind {
    const val CLIP = "audio_clip"
    const val TIMESTAMP = "audio_timestamp"

    private val aliases = setOf(CLIP, TIMESTAMP, "audio", "audio_position")

    fun isAudio(value: String?): Boolean = value?.trim()?.lowercase() in aliases
}

/** Defaults for audio clips and playback controls. */
object AudioDefaults {
    const val CLIP_SECONDS = 30.0
    const val MIN_SPEED = 0.5f
    const val MAX_SPEED = 3.0f
    const val SPEED_STEP = 0.25f
    val SKIP_OPTIONS_SECONDS = listOf(10, 15, 30, 45, 60)
    val SLEEP_OPTIONS_MINUTES = listOf(5, 10, 15, 30, 45, 60)
    const val SMART_REWIND_SHORT_MILLIS = 15_000L
    const val SMART_REWIND_MEDIUM_MILLIS = 120_000L
    const val SMART_REWIND_LONG_MILLIS = 600_000L
    const val SMART_REWIND_SHORT_SECONDS = 3.0
    const val SMART_REWIND_MEDIUM_SECONDS = 10.0
    const val SMART_REWIND_LONG_SECONDS = 15.0
}

/** Formats whole seconds as a stable plain decimal string for wire anchors and locators. */
fun formatAudioSeconds(seconds: Double): String {
    val clamped = if (seconds.isFinite()) seconds.coerceAtLeast(0.0) else 0.0
    val rounded = (clamped * 1000.0).toLong() / 1000.0
    val text = rounded.toString()
    return if (text.endsWith(".0")) text.dropLast(2) else text
}

/** Reads audio seconds from a locator or anchor value such as `audio:123.4` or `123.4`. */
fun parseAudioSeconds(value: String?): Double? {
    val text = value?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val numeric = if (text.startsWith("audio:", ignoreCase = true)) text.substring(6) else text
    val parsed = numeric.trim().toDoubleOrNull() ?: return null
    return if (parsed.isFinite() && parsed >= 0.0) parsed else null
}

/** Parses a display duration such as `05:32:10` or `32:10` into seconds. */
fun parseClockDurationSeconds(value: String?): Double? {
    val parts = value?.trim()?.split(':')?.takeIf { it.size in 2..3 } ?: return null
    var total = 0.0
    for (part in parts) {
        val number = part.trim().toDoubleOrNull() ?: return null
        if (!number.isFinite() || number < 0.0) return null
        total = total * 60.0 + number
    }
    return total
}

/** Full book metadata for the book detail screen. */
data class Book(
    val id: String,
    val workId: String,
    val type: BookType,
    val title: String,
    val author: String?,
    val subtitle: String?,
    val series: String?,
    val volume: String?,
    val language: String?,
    val published: String?,
    val description: String?,
    val format: String?,
    val hasFile: Boolean,
    val coverVersion: String?,
    val rating: Int,
    val favourite: Boolean,
    val readingStatus: ReadingStatus,
    val progressPercent: Double,
    val location: String?,
    val lastReadAtMillis: Long?,
    val finishedAtMillis: Long?,
    val duration: String?,
    val narrator: String?,
    val fileEtag: String? = null,
    val fileSize: Long? = null,
    val fileHash: String? = null,
    val fileUpdatedAt: String? = null,
    /** The server media type, for example `audiobook`; null for ebooks. */
    val mediaType: String? = null,
    val durationSeconds: Double? = null,
    val tracks: List<AudioTrack> = emptyList(),
    val chapters: List<AudioChapter> = emptyList(),
) {
    /** The server file fingerprint this book row was synced with, if any. */
    val fileFingerprint: String?
        get() = fileFingerprintOf(fileEtag, fileSize, fileHash, fileUpdatedAt)

    /** The audiobook length in seconds, from the field or the display duration. */
    val totalDurationSeconds: Double?
        get() = durationSeconds?.takeIf { it > 0.0 } ?: parseClockDurationSeconds(duration)

    /** The tracks to play: the server tracks, or one synthetic file for a single-file book. */
    val playableTracks: List<AudioTrack>
        get() =
            when {
                tracks.isNotEmpty() -> {
                    tracks
                }

                type == BookType.Audiobook -> {
                    listOf(
                        AudioTrack(
                            index = 0,
                            title = title,
                            durationSeconds = totalDurationSeconds ?: 0.0,
                            startOffsetSeconds = 0.0,
                            sizeBytes = fileSize ?: 0,
                            mimeType = "",
                            etag = fileEtag.orEmpty(),
                            singleFile = true,
                        ),
                    )
                }

                else -> {
                    emptyList()
                }
            }

    /** Whether this book can be played by the audio player. */
    val isListenable: Boolean
        get() = type == BookType.Audiobook && (hasFile || tracks.isNotEmpty())
}

/** Book detail with its editions (same `workId`) and collections. */
data class BookDetail(
    val book: Book,
    val editions: List<BookSummary>,
    val collections: List<Collection>,
    val localFile: LocalFileInfo?,
)

/** A library collection. */
data class Collection(
    val id: String,
    val name: String,
    val parentId: String?,
)

/** A highlight, note or passage. */
data class Annotation(
    val id: String,
    val bookId: String,
    val kind: AnnotationKind,
    val selectedText: String?,
    val content: String,
    val highlightColour: String?,
    val cfiRange: String?,
    val sourceAnchorKind: String,
    val sourceAnchorValue: String?,
    val contextBefore: String?,
    val contextAfter: String?,
    val passageTitle: String?,
    val passageEnd: String?,
    val clipStartSeconds: Double? = null,
    val clipEndSeconds: Double? = null,
    val topicIds: List<String>,
    val placedState: PlacedState,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
    val deletedAtMillis: Long?,
) {
    /** Whether this annotation is an audio clip with start and end bounds. */
    val isAudioClip: Boolean
        get() =
            (AudioAnchorKind.isAudio(sourceAnchorKind) || clipStartSeconds != null) &&
                clipStartSeconds != null &&
                clipEndSeconds != null
}

/** A local annotation write; a null [id] makes a new UUIDv7. */
data class AnnotationDraft(
    val id: String? = null,
    val bookId: String,
    val kind: AnnotationKind = AnnotationKind.Note,
    val selectedText: String? = null,
    val content: String = "",
    val highlightColour: String? = null,
    val cfiRange: String? = null,
    val sourceAnchorKind: String = "unknown",
    val sourceAnchorValue: String? = null,
    val contextBefore: String? = null,
    val contextAfter: String? = null,
    val passageTitle: String? = null,
    val passageEnd: String? = null,
    val clipStartSeconds: Double? = null,
    val clipEndSeconds: Double? = null,
    val topicIds: List<String> = emptyList(),
)

/** A topic. */
data class Topic(
    val id: String,
    val name: String,
    val normalizedName: String,
    val description: String?,
    val kindId: String?,
    val kindSource: String?,
)

/** A topic kind with its web palette colour key (`kind-1`..`kind-12`). */
data class TopicKind(
    val id: String,
    val name: String,
    val normalizedName: String,
    val colorKey: String,
    val sortOrder: Int,
)

/** A local topic write; a null [id] makes a new UUIDv7 or reuses a name match. */
data class TopicDraft(
    val id: String? = null,
    val name: String,
    val description: String? = null,
    val kindId: String? = null,
    val kindSource: String? = null,
)

/** A position another device saved that is newer than the local one. */
data class RemotePosition(
    val locator: String,
    val percent: Double,
    val readingStatus: ReadingStatus,
    val updatedAtMillis: Long,
)

/** Local reading position and, when the server is ahead, the offered remote one. */
data class ProgressState(
    val bookId: String,
    val locator: String,
    val percent: Double,
    val readingStatus: ReadingStatus,
    val updatedAtMillis: Long,
    val remotePosition: RemotePosition?,
    /** Audiobook playhead in whole-book seconds, when the row has one. */
    val positionSeconds: Double? = null,
    /** Per-book audiobook playback speed, 0.5x to 3.0x. */
    val playbackRate: Double? = null,
)

/** State of the local book file. */
data class LocalFileInfo(
    val bookId: String,
    val state: LocalFileState,
    val bytes: Long = 0,
    val totalBytes: Long? = null,
    val version: String? = null,
    val etag: String? = null,
    val localPath: String? = null,
    val failureReason: String? = null,
    val updatedAtMillis: Long = 0,
    /** The in-progress `.part` file path while a download or refresh runs. */
    val partialPath: String? = null,
    /** A downloaded file that the server replaced and should be refreshed. */
    val needsRefresh: Boolean = false,
)

/** A local file row joined with the light book metadata for the downloads screen. */
data class DownloadedBook(
    val bookId: String,
    val title: String?,
    val author: String?,
    val coverVersion: String?,
    val type: BookType,
    val format: String?,
    val file: LocalFileInfo,
)

/** Local download state of one audio track. */
data class LocalTrackInfo(
    val bookId: String,
    val trackIndex: Int,
    val state: LocalFileState,
    val bytes: Long = 0,
    val totalBytes: Long? = null,
    val etag: String? = null,
    val localPath: String? = null,
    val failureReason: String? = null,
    val updatedAtMillis: Long = 0,
    val partialPath: String? = null,
    val mimeType: String? = null,
    val durationSeconds: Double? = null,
    val title: String? = null,
    val startOffsetSeconds: Double? = null,
) {
    val isDownloaded: Boolean
        get() = state == LocalFileState.Done && !localPath.isNullOrBlank()
}

/** Where the player can read one audio track from: a local file or an authenticated URL. */
sealed interface AudioPlaybackSource {
    data class Local(
        val path: String,
    ) : AudioPlaybackSource

    data class Remote(
        val url: String,
        val headers: Map<String, String> = emptyMap(),
    ) : AudioPlaybackSource
}

/** One downloaded book in one collection, for collection removal actions. */
data class DownloadedCollectionLink(
    val collectionId: String,
    val bookId: String,
)

/** One note or highlight found by FTS. */
data class AnnotationSearchHit(
    val id: String,
    val bookId: String,
    val kind: AnnotationKind,
    val selectedText: String?,
    val content: String,
    val passageTitle: String?,
    val updatedAtMillis: Long,
    val highlightColour: String? = null,
)

/** What the offline search found. */
data class SearchResults(
    val books: List<BookSummary>,
    val annotations: List<AnnotationSearchHit>,
    val topics: List<Topic>,
) {
    val isEmpty: Boolean
        get() = books.isEmpty() && annotations.isEmpty() && topics.isEmpty()
}
