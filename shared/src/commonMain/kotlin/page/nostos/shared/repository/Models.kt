package page.nostos.shared.repository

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
)

/** The home desk: the book to continue and the other open books. */
data class HomeDesk(
    val current: BookSummary?,
    val open: List<BookSummary>,
)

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
) {
    /** The server file fingerprint this book row was synced with, if any. */
    val fileFingerprint: String?
        get() = fileFingerprintOf(fileEtag, fileSize, fileHash, fileUpdatedAt)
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
    val topicIds: List<String>,
    val placedState: PlacedState,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
    val deletedAtMillis: Long?,
)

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
