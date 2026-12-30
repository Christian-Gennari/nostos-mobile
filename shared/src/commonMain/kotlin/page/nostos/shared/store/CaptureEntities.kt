package page.nostos.shared.store

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * One entry of the To read list. The local id is stable on this phone; the
 * server id is null until the server created the entry.
 */
@Entity(
    tableName = "reading_list_items",
    indices = [Index("deletedAtMillis"), Index("nextPosition"), Index("serverId")],
)
internal data class ReadingListItemEntity(
    @PrimaryKey val id: String,
    val serverId: String? = null,
    val title: String,
    val author: String? = null,
    val isbn: String? = null,
    val notes: String? = null,
    val recommendedBy: String? = null,
    val publishedDate: String? = null,
    val bookId: String? = null,
    val linkedBookId: String? = null,
    val coverUrl: String? = null,
    val coverVersion: String? = null,
    val nextPosition: Int? = null,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
    /** Set while a local delete or acquire hides the row until the server confirms it. */
    val deletedAtMillis: Long? = null,
    /** JSON array of the server's `suggested_books` for this entry. */
    val suggestedBooksJson: String? = null,
)

/** One suggestion a person dismissed on this phone; kept until suggestions change. */
@Entity(
    tableName = "reading_list_dismissed_suggestions",
    primaryKeys = ["entryId", "bookId"],
    indices = [Index("entryId")],
)
internal data class ReadingListDismissedSuggestionEntity(
    val entryId: String,
    val bookId: String,
    val dismissedAtMillis: Long,
)

/** The last definite refusal of one queued To read link or acquire write. */
@Entity(
    tableName = "reading_list_failures",
    primaryKeys = ["kind", "entityId"],
    indices = [Index("entityId")],
)
internal data class ReadingListFailureEntity(
    val kind: String,
    val entityId: String,
    val status: Int,
    val message: String? = null,
    val failedAtMillis: Long,
)

@Entity(
    tableName = "reading_list_outbox",
    primaryKeys = ["kind", "entityId"],
    indices = [Index("kind")],
)
internal data class ReadingListOutboxEntity(
    /** [ReadingListOutboxKinds] value. */
    val kind: String,
    val entityId: String,
    /** Incremented by every edit so a response never clears a newer edit. */
    val generation: Long,
    val queuedAtMillis: Long,
    /** Small JSON payload for link and acquired writes; null for older kinds. */
    val payload: String? = null,
)

/**
 * A book created offline plus, for a shared file, its resumable upload state.
 * The row also owns the optimistic local book id until the server creates the
 * book and the annotations are moved to the server id.
 */
@Entity(
    tableName = "pending_book_uploads",
    indices = [Index("state"), Index("serverBookId")],
)
internal data class PendingBookUploadEntity(
    @PrimaryKey val localId: String,
    val serverBookId: String? = null,
    val title: String,
    val author: String? = null,
    val isbn: String? = null,
    /** [page.nostos.shared.repository.BookType] wire value. */
    val type: String = "physical",
    val format: String? = null,
    val mediaType: String? = null,
    val subtitle: String? = null,
    val description: String? = null,
    val publisher: String? = null,
    val publishedDate: String? = null,
    val language: String? = null,
    val series: String? = null,
    val volume: String? = null,
    val narrator: String? = null,
    val pageCount: Int? = null,
    /** App-private staged copy of a shared file, while it uploads. */
    val localFilePath: String? = null,
    val fileName: String? = null,
    val contentType: String? = null,
    val totalBytes: Long = 0,
    val sha256: String? = null,
    /** True when the upload replaces an existing server book file with `?replace=true`. */
    @ColumnInfo(defaultValue = "0")
    val replaceExisting: Boolean = false,
    val uploadId: String? = null,
    val offset: Long = 0,
    /** [PendingBookStates] value. */
    val state: String = PendingBookStates.BOOK_QUEUED,
    val error: String? = null,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
    /** The book this one is another edition of: a server id, or a local id until that book is created. */
    val editionOfBookId: String? = null,
)

/** The capture source of one locally created annotation, sent with its sync. */
@Entity(tableName = "capture_annotation_meta")
internal data class CaptureAnnotationMetaEntity(
    @PrimaryKey val annotationId: String,
    val captureSource: String,
    @ColumnInfo(defaultValue = "0")
    val createdAtMillis: Long = 0,
)

/** Small local key/value state of the capture features, such as the notebook book id. */
@Entity(tableName = "capture_state")
internal data class CaptureStateEntity(
    @PrimaryKey val key: String,
    val value: String,
)

internal object ReadingListOutboxKinds {
    const val ITEM = "ITEM"
    const val DELETE = "DELETE"
    const val ORDER = "ORDER"
    const val LINK = "LINK"
    const val ACQUIRED = "ACQUIRED"

    const val ORDER_ENTITY_ID = "next_up"
}

internal object PendingBookStates {
    /** The server book does not exist yet. */
    const val BOOK_QUEUED = "BOOK_QUEUED"

    /** The book exists on the server; a file upload still waits to start. */
    const val UPLOAD_QUEUED = "UPLOAD_QUEUED"

    /** Chunks are being sent to the server. */
    const val UPLOADING = "UPLOADING"

    /** Everything finished. */
    const val DONE = "DONE"

    /** The server refused the book or the file; the row shows the reason. */
    const val FAILED = "FAILED"
}

internal object WritingOutboxKinds {
    /** Creates the local document on the server (idempotent with the local UUID). */
    const val CREATE = "CREATE"

    /** Keeps a note in a document (idempotent on the server). */
    const val ATTACH = "ATTACH"

    /** Removes a kept note from a document (idempotent on the server). */
    const val DETACH = "DETACH"
}

/**
 * One queued Writing Studio write. Creates carry the local document id in
 * [entityId]; attach and detach carry `"<writingId>/<noteId>"` so each pair
 * has its own row and generation.
 */
@Entity(
    tableName = "writing_outbox",
    primaryKeys = ["kind", "entityId"],
    indices = [Index("writingId"), Index("kind")],
)
internal data class WritingOutboxEntity(
    val kind: String,
    val entityId: String,
    val writingId: String,
    val noteId: String? = null,
    val name: String? = null,
    val generation: Long,
    val queuedAtMillis: Long,
)

/** The last definite refusal of one queued document create, attach or detach. */
@Entity(
    tableName = "writing_failures",
    primaryKeys = ["kind", "entityId"],
    indices = [Index("writingId"), Index("failedAtMillis")],
)
internal data class WritingFailureEntity(
    val kind: String,
    val entityId: String,
    val writingId: String,
    val noteId: String? = null,
    val status: Int,
    val message: String? = null,
    val failedAtMillis: Long,
)
