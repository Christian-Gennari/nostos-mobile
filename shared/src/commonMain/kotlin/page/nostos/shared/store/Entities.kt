package page.nostos.shared.store

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.FtsOptions
import androidx.room.Index
import androidx.room.PrimaryKey

/** The server account row. It never stores a token. */
@Entity(tableName = "server_account")
internal data class ServerAccountEntity(
    @PrimaryKey val id: Int = 1,
    val origin: String,
    val deviceName: String?,
    val serverVersion: String,
    val protocol: String,
    /** Comma-separated sorted feature names. */
    val features: String,
    /** [AccountStates] value. */
    val state: String,
    /** Server time minus device time, in milliseconds. */
    val clockOffsetMillis: Long,
    val pairedAtMillis: Long,
    val lastSyncAtMillis: Long? = null,
    /** Who the account belongs to and its plan; null on a server without accounts. */
    val profileName: String? = null,
    val profileEmail: String? = null,
    val planName: String? = null,
)

@Entity(
    tableName = "books",
    indices = [
        Index("workId"),
        Index("lastReadAtMillis"),
        Index("type"),
        Index("readingStatus"),
        Index("favourite"),
        Index("title"),
    ],
)
internal data class BookEntity(
    @PrimaryKey val id: String,
    val workId: String,
    val type: String = "ebook",
    val title: String,
    val author: String? = null,
    val subtitle: String? = null,
    val series: String? = null,
    val volume: String? = null,
    val language: String? = null,
    val published: String? = null,
    val description: String? = null,
    val format: String? = null,
    val hasFile: Boolean = false,
    val coverVersion: String? = null,
    val rating: Int = 0,
    val favourite: Boolean = false,
    val readingStatus: String = "unread",
    val progressPercent: Double = 0.0,
    val location: String? = null,
    val lastReadAtMillis: Long? = null,
    val finishedAtMillis: Long? = null,
    val duration: String? = null,
    val narrator: String? = null,
    /** When this phone first wrote the book to its local library. */
    @ColumnInfo(defaultValue = "0")
    val addedAtMillis: Long = 0,
    /** The server file entity tag attached to the last download, if any. */
    val fileEtag: String? = null,
    /** The server file size in bytes, if any. */
    val fileSize: Long? = null,
    /** The server file hash, if any. */
    val fileHash: String? = null,
    /** The server file updated time, if any. */
    val fileUpdatedAt: String? = null,
    /** Optional audio metadata from the library feed. */
    val mediaType: String? = null,
    val durationSeconds: Double? = null,
    /** JSON array of audio tracks, persisted as received. */
    val tracksJson: String? = null,
    /** JSON array of audio chapters, persisted as received. */
    val chaptersJson: String? = null,
    /** Paper and PDF page count, when the server knows one. */
    val pageCount: Int? = null,
    /** The work's personal review. */
    val personalReview: String? = null,
    /** This edition's own rating exception, 0 when none. */
    @ColumnInfo(defaultValue = "0")
    val editionRating: Int = 0,
    /** This edition's own review exception. */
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
)

@Entity(
    tableName = "collections",
    indices = [Index("parentId")],
)
internal data class CollectionEntity(
    @PrimaryKey val id: String,
    val name: String,
    val parentId: String? = null,
)

@Entity(
    tableName = "book_collections",
    primaryKeys = ["bookId", "collectionId"],
    indices = [Index("collectionId")],
)
internal data class BookCollectionEntity(
    val bookId: String,
    val collectionId: String,
)

@Entity(tableName = "topic_kinds")
internal data class TopicKindEntity(
    @PrimaryKey val id: String,
    val name: String,
    val normalizedName: String,
    val colorKey: String,
    val sortOrder: Int,
)

@Entity(
    tableName = "topics",
    indices = [Index(value = ["normalizedName"], unique = true), Index("updatedAtMillis")],
)
internal data class TopicEntity(
    @PrimaryKey val id: String,
    val name: String,
    val normalizedName: String,
    val description: String? = null,
    val kindId: String? = null,
    val kindSource: String? = null,
    val updatedAtMillis: Long,
    /** The last server `updated_at` this row was synced to; null until first sent. */
    val serverUpdatedAtMillis: Long? = null,
    /** Set while a local delete waits to be sent; lists hide the row. */
    val deletedAtMillis: Long? = null,
)

@Entity(
    tableName = "annotations",
    indices = [
        Index("bookId"),
        Index("deletedAtMillis"),
        Index("updatedAtMillis"),
        Index("bookId", "deletedAtMillis", "createdAtMillis"),
        Index("sourceAnchorKind"),
    ],
)
internal data class AnnotationEntity(
    @PrimaryKey val id: String,
    val bookId: String,
    val kind: String = "note",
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
    /** Audio clip bounds in whole-book seconds, when this annotation is a clip. */
    val clipStartSeconds: Double? = null,
    val clipEndSeconds: Double? = null,
    /** [PlacedStates] value. */
    val placedState: String = PlacedStates.UNKNOWN,
    val createdAtMillis: Long,
    /** The local edit time, in server-adjusted milliseconds. */
    val updatedAtMillis: Long,
    /** Set while a local delete waits to be sent; lists hide the row. */
    val deletedAtMillis: Long? = null,
    /** The last server `updated_at` this row was based on; null until first sent. */
    val serverUpdatedAtMillis: Long? = null,
)

@Entity(
    tableName = "annotation_topics",
    primaryKeys = ["annotationId", "topicId"],
    indices = [Index("topicId")],
)
internal data class AnnotationTopicEntity(
    val annotationId: String,
    val topicId: String,
)

@Entity(tableName = "progress", indices = [Index("updatedAtMillis"), Index("remoteUpdatedAtMillis")])
internal data class ProgressEntity(
    @PrimaryKey val bookId: String,
    val locator: String = "",
    val percent: Double = 0.0,
    val readingStatus: String = "unread",
    /** Local position time, in server-adjusted milliseconds. */
    val updatedAtMillis: Long,
    val serverUpdatedAtMillis: Long? = null,
    /** A newer position seen on the server; offered to the reader, never applied alone. */
    val remoteLocator: String? = null,
    val remotePercent: Double? = null,
    val remoteReadingStatus: String? = null,
    val remoteUpdatedAtMillis: Long? = null,
    /** Audiobook playhead in whole-book seconds, when the row is an audio book. */
    val positionSeconds: Double? = null,
    /** Per-book playback speed, 0.5x to 3.0x. */
    val playbackRate: Double? = null,
    /** True while an explicit "Read again" waits for the server to confirm it. */
    @ColumnInfo(defaultValue = "0")
    val reopenPending: Boolean = false,
)

@Entity(tableName = "local_files", indices = [Index("state")])
internal data class LocalFileEntity(
    @PrimaryKey val bookId: String,
    /** [LocalFileStates] value. */
    val state: String = LocalFileStates.NONE,
    val bytes: Long = 0,
    val totalBytes: Long? = null,
    val version: String? = null,
    val etag: String? = null,
    val localPath: String? = null,
    val failureReason: String? = null,
    val updatedAtMillis: Long = 0,
    val partialPath: String? = null,
    val needsRefresh: Boolean = false,
)

/** Local download state of one audio track of a multi-track audiobook. */
@Entity(
    tableName = "local_tracks",
    primaryKeys = ["bookId", "trackIndex"],
    indices = [Index("bookId"), Index("state")],
)
internal data class LocalTrackEntity(
    val bookId: String,
    val trackIndex: Int,
    /** [LocalFileStates] value. */
    val state: String = LocalFileStates.NONE,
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
)

@Entity(
    tableName = "outbox",
    primaryKeys = ["kind", "entityId"],
    indices = [Index("kind")],
)
internal data class OutboxEntity(
    /** [OutboxKinds] value. */
    val kind: String,
    val entityId: String,
    /** Incremented by every edit so a response never clears a newer edit. */
    val generation: Long,
    val queuedAtMillis: Long,
    /** Small JSON payload for the library write kinds; null for the older kinds. */
    val payload: String? = null,
)

/** The last definite server refusal of a queued library write, until dismissed. */
@Entity(
    tableName = "write_failures",
    primaryKeys = ["kind", "entityId"],
    indices = [Index("entityId")],
)
internal data class WriteFailureEntity(
    /** [OutboxKinds] value. */
    val kind: String,
    val entityId: String,
    val status: Int,
    val message: String? = null,
    val failedAtMillis: Long,
)

@Entity(tableName = "sync_cursors")
internal data class SyncCursorEntity(
    @PrimaryKey val name: String,
    val value: String,
    val updatedAtMillis: Long,
)

/**
 * The entity tag and book ids of one library feed page. The key is the
 * page's `after` cursor (empty for the first page) and the limit; the tag is
 * sent back as `If-None-Match` so an unchanged page answers 304.
 */
@Entity(tableName = "library_pages", primaryKeys = ["afterKey", "pageLimit"])
internal data class LibraryPageEntity(
    val afterKey: String,
    val pageLimit: Int,
    val etag: String,
    val next: String?,
    /** Comma-separated book ids on this page, in order. */
    val bookIdsCsv: String,
)

@Entity(tableName = "books_fts")
@Fts4(
    tokenizer = FtsOptions.TOKENIZER_UNICODE61,
    tokenizerArgs = ["remove_diacritics=0"],
    notIndexed = ["bookId"],
)
internal data class BookFtsEntity(
    @ColumnInfo(name = "bookId") val bookId: String,
    val text: String,
)

@Entity(tableName = "annotations_fts")
@Fts4(
    tokenizer = FtsOptions.TOKENIZER_UNICODE61,
    tokenizerArgs = ["remove_diacritics=0"],
    notIndexed = ["annotationId"],
)
internal data class AnnotationFtsEntity(
    @ColumnInfo(name = "annotationId") val annotationId: String,
    val text: String,
)

@Entity(tableName = "topics_fts")
@Fts4(
    tokenizer = FtsOptions.TOKENIZER_UNICODE61,
    tokenizerArgs = ["remove_diacritics=0"],
    notIndexed = ["topicId"],
)
internal data class TopicFtsEntity(
    @ColumnInfo(name = "topicId") val topicId: String,
    val text: String,
)

internal object AccountStates {
    const val SIGNED_IN = "SIGNED_IN"
    const val SIGNED_OUT_BY_SERVER = "SIGNED_OUT_BY_SERVER"
}

internal object OutboxKinds {
    const val TOPIC = "TOPIC"
    const val TOPIC_RENAME = "TOPIC_RENAME"
    const val TOPIC_MERGE = "TOPIC_MERGE"
    const val TOPIC_DESCRIPTION = "TOPIC_DESCRIPTION"
    const val TOPIC_KIND = "TOPIC_KIND"
    const val TOPIC_DELETE = "TOPIC_DELETE"
    const val TOPIC_KIND_CREATE = "TOPIC_KIND_CREATE"
    const val TOPIC_KIND_UPDATE = "TOPIC_KIND_UPDATE"
    const val TOPIC_KIND_DELETE = "TOPIC_KIND_DELETE"
    const val TOPIC_KIND_ORDER = "TOPIC_KIND_ORDER"
    const val ANNOTATION = "ANNOTATION"
    const val PROGRESS = "PROGRESS"
    const val COLLECTION = "COLLECTION"
    const val BOOK_EDIT = "BOOK_EDIT"
    const val COVER = "COVER"
    const val BOOK_DELETE = "BOOK_DELETE"

    /** Failure wire for topic kind writes, kept apart from the topic assignment outbox kind. */
    const val TOPIC_KIND_WRITE = "TOPIC_KIND_WRITE"

    /** Failure wire for To read link and acquired writes. */
    const val READING_LIST_WRITE = "READING_LIST_WRITE"

    val TOPIC_WRITE_KINDS: Set<String> =
        setOf(
            TOPIC_RENAME,
            TOPIC_MERGE,
            TOPIC_DESCRIPTION,
            TOPIC_KIND,
            TOPIC_DELETE,
        )

    val TOPIC_KIND_WRITE_KINDS: Set<String> =
        setOf(
            TOPIC_KIND_CREATE,
            TOPIC_KIND_UPDATE,
            TOPIC_KIND_DELETE,
            TOPIC_KIND_ORDER,
        )
}

internal object LocalFileStates {
    const val NONE = "NONE"
    const val QUEUED = "QUEUED"
    const val RUNNING = "RUNNING"
    const val PAUSED = "PAUSED"
    const val WAITING_WIFI = "WAITING_WIFI"
    const val FAILED = "FAILED"
    const val DONE = "DONE"
}

internal object PlacedStates {
    const val UNKNOWN = "UNKNOWN"
    const val PLACED = "PLACED"
    const val NOT_PLACED = "NOT_PLACED"
}
