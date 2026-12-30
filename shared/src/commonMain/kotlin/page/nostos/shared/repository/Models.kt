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
    RecentlyFinished,
    HighestRated,
}

/**
 * Filters of the library grid; null members do not filter. [type] `Ebook`
 * excludes PDF files; use [format] [FORMAT_PDF] for those.
 */
data class LibraryFilter(
    val collectionId: String? = null,
    val type: BookType? = null,
    val status: ReadingStatus? = null,
    val downloaded: Boolean? = null,
    val favourites: Boolean? = null,
    /** True keeps books in no collection; false keeps books in at least one. */
    val unsorted: Boolean? = null,
    /** Format such as `pdf`; see [FORMAT_PDF]. */
    val format: String? = null,
) {
    companion object {
        const val FORMAT_PDF = "pdf"
    }
}

/** Counts of distinct works for the library sidebar, matching the web status counts. */
data class LibraryCounts(
    val all: Int = 0,
    val notStarted: Int = 0,
    val reading: Int = 0,
    val favourites: Int = 0,
    val finished: Int = 0,
    val unsorted: Int = 0,
    val audiobooks: Int = 0,
    val ebooks: Int = 0,
    val pdfs: Int = 0,
    val physical: Int = 0,
    /** Distinct works directly in each collection, matching the collection filter. */
    val collections: Map<String, Int> = emptyMap(),
)

/** The edition whose cover image is shown, and that image's version. */
data class CoverSource(
    val bookId: String,
    val coverVersion: String,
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
    val finishedAtMillis: Long? = null,
    val pageCount: Int? = null,
    val personalReview: String? = null,
    val editionRating: Int = 0,
    val editionReview: String? = null,
    val publisher: String? = null,
    val placeOfPublication: String? = null,
    val isbn: String? = null,
    val asin: String? = null,
    val edition: String? = null,
    val editor: String? = null,
    val translator: String? = null,
    val categories: String? = null,
    val firstPublished: String? = null,
    val editionDescription: String? = null,
    val editionSubtitle: String? = null,
    /** Audiobook length as the server prints it, for example `08:12:00`. */
    val duration: String? = null,
    val narrator: String? = null,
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
    const val SPEED_STEPS_PER_UNIT = 20

    /** The speeds offered as one-tap choices; the fine step reaches everything between. */
    val SPEED_PRESETS = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f, 3.0f)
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
    val pageCount: Int? = null,
    val personalReview: String? = null,
    val editionRating: Int = 0,
    val editionReview: String? = null,
    val publisher: String? = null,
    val placeOfPublication: String? = null,
    val isbn: String? = null,
    val asin: String? = null,
    val edition: String? = null,
    val editor: String? = null,
    val translator: String? = null,
    val categories: String? = null,
    val firstPublished: String? = null,
    val editionDescription: String? = null,
    val editionSubtitle: String? = null,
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

/**
 * A patch for one book. Only fields that are not null change; a text field
 * clears with an empty string, [rating] and [editionRating] clear with 0 and
 * [collectionIds] replaces the whole set (an empty list clears it).
 */
@Serializable
data class BookPatch(
    val title: String? = null,
    val subtitle: String? = null,
    val author: String? = null,
    val editor: String? = null,
    val translator: String? = null,
    val narrator: String? = null,
    val description: String? = null,
    val isbn: String? = null,
    val asin: String? = null,
    val publisher: String? = null,
    @SerialName("place_of_publication")
    val placeOfPublication: String? = null,
    @SerialName("published_date")
    val publishedDate: String? = null,
    val edition: String? = null,
    @SerialName("page_count")
    val pageCount: Int? = null,
    val language: String? = null,
    val categories: String? = null,
    val series: String? = null,
    val volume: String? = null,
    @SerialName("first_published")
    val firstPublished: String? = null,
    @SerialName("edition_description")
    val editionDescription: String? = null,
    @SerialName("edition_subtitle")
    val editionSubtitle: String? = null,
    val rating: Int? = null,
    val favourite: Boolean? = null,
    @SerialName("personal_review")
    val personalReview: String? = null,
    @SerialName("edition_rating")
    val editionRating: Int? = null,
    @SerialName("edition_review")
    val editionReview: String? = null,
    val finishedAtMillis: Long? = null,
    val isFinished: Boolean? = null,
    @SerialName("collection_ids")
    val collectionIds: List<String>? = null,
) {
    /** True when at least one field is named. */
    val hasChanges: Boolean
        get() =
            listOf(
                title,
                subtitle,
                author,
                editor,
                translator,
                narrator,
                description,
                isbn,
                asin,
                publisher,
                placeOfPublication,
                publishedDate,
                edition,
                pageCount,
                language,
                categories,
                series,
                volume,
                firstPublished,
                editionDescription,
                editionSubtitle,
                rating,
                favourite,
                personalReview,
                editionRating,
                editionReview,
                finishedAtMillis,
                isFinished,
                collectionIds,
            ).any { it != null }

    /** Merges a newer edit over this one; named fields in [newer] win. */
    fun merge(newer: BookPatch): BookPatch =
        BookPatch(
            title = newer.title ?: title,
            subtitle = newer.subtitle ?: subtitle,
            author = newer.author ?: author,
            editor = newer.editor ?: editor,
            translator = newer.translator ?: translator,
            narrator = newer.narrator ?: narrator,
            description = newer.description ?: description,
            isbn = newer.isbn ?: isbn,
            asin = newer.asin ?: asin,
            publisher = newer.publisher ?: publisher,
            placeOfPublication = newer.placeOfPublication ?: placeOfPublication,
            publishedDate = newer.publishedDate ?: publishedDate,
            edition = newer.edition ?: edition,
            pageCount = newer.pageCount ?: pageCount,
            language = newer.language ?: language,
            categories = newer.categories ?: categories,
            series = newer.series ?: series,
            volume = newer.volume ?: volume,
            firstPublished = newer.firstPublished ?: firstPublished,
            editionDescription = newer.editionDescription ?: editionDescription,
            editionSubtitle = newer.editionSubtitle ?: editionSubtitle,
            rating = newer.rating ?: rating,
            favourite = newer.favourite ?: favourite,
            personalReview = newer.personalReview ?: personalReview,
            editionRating = newer.editionRating ?: editionRating,
            editionReview = newer.editionReview ?: editionReview,
            finishedAtMillis =
                when {
                    newer.finishedAtMillis != null -> newer.finishedAtMillis
                    newer.isFinished == false -> null
                    else -> finishedAtMillis
                },
            isFinished =
                when {
                    newer.finishedAtMillis != null -> null
                    newer.isFinished != null -> newer.isFinished
                    else -> isFinished
                },
            collectionIds = newer.collectionIds ?: collectionIds,
        )
}

/** The result of a library write. */
sealed interface LibraryWriteResult {
    /** Saved locally and queued in the outbox for sync. [id] is the book or collection id. */
    data class Queued(
        val id: String = "",
    ) : LibraryWriteResult

    /** Applied directly on the server and refreshed locally. */
    data class Applied(
        val id: String = "",
    ) : LibraryWriteResult

    /** The server does not advertise [feature]; nothing changed and nothing was queued. */
    data class Unsupported(
        val feature: String,
    ) : LibraryWriteResult

    /** The server refused a direct change with [status]. */
    data class Rejected(
        val status: Int,
        val message: String? = null,
    ) : LibraryWriteResult

    /** The request failed in a way that may succeed later. */
    data class Failed(
        val error: page.nostos.shared.protocol.NostosError,
    ) : LibraryWriteResult

    /** The input was not valid; nothing changed. */
    data class Invalid(
        val message: String,
    ) : LibraryWriteResult
}

/** The result of asking the server for edition suggestions. */
sealed interface EditionSuggestionsResult {
    data class Found(
        val books: List<BookSummary>,
    ) : EditionSuggestionsResult

    data class Unsupported(
        val feature: String,
    ) : EditionSuggestionsResult

    data class Failed(
        val error: page.nostos.shared.protocol.NostosError,
    ) : EditionSuggestionsResult
}

/** One kind of queued library write whose last send the server refused. */
enum class LibraryWriteKind(
    val wire: String,
) {
    BookEdit("BOOK_EDIT"),
    Cover("COVER"),
    BookDelete("BOOK_DELETE"),
    Collection("COLLECTION"),
    Topic("TOPIC"),
    TopicKind("TOPIC_KIND_WRITE"),
    ReadingList("READING_LIST_WRITE"),
    Writing("WRITING_WRITE"),
    ;

    companion object {
        fun fromWire(value: String?): LibraryWriteKind? = entries.firstOrNull { it.wire == value }
    }
}

/** A refused queued write, kept for the screen to show until dismissed. */
data class LibraryWriteFailure(
    val kind: LibraryWriteKind,
    val entityId: String,
    val status: Int,
    val message: String?,
    val failedAtMillis: Long,
)

/** The page in a paper book's locator `{"page":n}`, or null when it holds none. */
fun readPaperPage(location: String?): Int? {
    val text = location?.trim()?.takeIf { it.startsWith("{") } ?: return null
    val match = Regex("\"page\"\\s*:\\s*(\\d+)").find(text) ?: return null
    return match.groupValues[1].toIntOrNull()?.takeIf { it >= 1 }
}

/** The locator for a paper book's page, the same JSON shape as the web and PDF reader. */
fun writePaperPage(page: Int): String = "{\"page\":$page}"

/** A page kept inside the book: 1..pageCount, or 1.. without a page count. */
fun clampPaperPage(
    page: Int,
    pageCount: Int?,
): Int {
    val upper = if (pageCount != null && pageCount > 0) pageCount else Int.MAX_VALUE
    return page.coerceIn(1, upper)
}

/**
 * The percentage for a paper page: floor(page / pageCount * 100), clamped to
 * 1..100; without a positive page count there is no honest percentage (0).
 */
fun paperPagePercent(
    page: Int,
    pageCount: Int?,
): Double {
    if (pageCount == null || pageCount <= 0) return 0.0
    val bounded = page.coerceAtMost(pageCount)
    val percent = (bounded.toLong() * 100L) / pageCount.toLong()
    return percent.coerceIn(1L, 100L).toDouble()
}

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
    /** True while an explicit "Read again" waits for the server to confirm it. */
    val reopenPending: Boolean = false,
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
