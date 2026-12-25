package page.nostos.shared.repository

import page.nostos.shared.store.WritingEntity
import page.nostos.shared.store.WritingFailureEntity
import page.nostos.shared.store.WritingNoteEntity
import page.nostos.shared.store.WritingTypeWire

/** A Writing Studio item kind: a folder or a document. */
enum class WritingType(
    val wire: String,
) {
    Folder(WritingTypeWire.FOLDER),
    Document(WritingTypeWire.DOCUMENT),
    ;

    companion object {
        fun fromWire(value: String?): WritingType = entries.firstOrNull { it.wire == value?.trim() } ?: Document
    }
}

/**
 * One folder or document in the local copy of the Studio tree. [content] is
 * the cached document body, or null when it has not been read on this phone.
 */
data class Writing(
    val id: String,
    val name: String,
    val type: WritingType,
    val parentId: String?,
    val updatedAt: String,
    val updatedAtMillis: Long,
    val content: String?,
    val contentUpdatedAt: String?,
    val pendingSync: Boolean = false,
) {
    val isFolder: Boolean get() = type == WritingType.Folder

    val isDocument: Boolean get() = type == WritingType.Document

    /** True when the cached content came from an older server revision. */
    val contentStale: Boolean get() = content != null && contentUpdatedAt != updatedAt
}

/** One note kept in a document, with the fields the reading page shows. */
data class WritingKeptNote(
    val writingId: String,
    val noteId: String,
    val bookId: String,
    val bookTitle: String?,
    val bookAuthor: String?,
    val content: String,
    val selectedText: String?,
    val cfiRange: String?,
    val sourceAnchorKind: String,
    val sourceAnchorValue: String?,
    val anchorVerified: Boolean,
    val anchorNeedsRepin: Boolean,
    val kind: AnnotationKind,
    val passageTitle: String?,
    val passageEnd: String?,
    val passageWordCount: Int?,
    val createdAtMillis: Long,
    val addedAtMillis: Long,
    val pendingSync: Boolean = false,
)

/** One document that uses a topic, as the topic page's "Used in" row shows it. */
data class TopicWritingUsage(
    val id: String,
    val name: String,
    val updatedAtMillis: Long,
)

internal fun WritingEntity.toModel(pendingSync: Boolean = false): Writing =
    Writing(
        id = id,
        name = name,
        type = WritingType.fromWire(type),
        parentId = parentId,
        updatedAt = updatedAt,
        updatedAtMillis = updatedAtMillis,
        content = content,
        contentUpdatedAt = contentUpdatedAt,
        pendingSync = pendingSync,
    )

internal fun WritingNoteEntity.toModel(pendingSync: Boolean = false): WritingKeptNote =
    WritingKeptNote(
        writingId = writingId,
        noteId = noteId,
        bookId = bookId,
        bookTitle = bookTitle,
        bookAuthor = bookAuthor,
        content = content,
        selectedText = selectedText,
        cfiRange = cfiRange,
        sourceAnchorKind = sourceAnchorKind,
        sourceAnchorValue = sourceAnchorValue,
        anchorVerified = anchorVerified,
        anchorNeedsRepin = anchorNeedsRepin,
        kind = AnnotationKind.fromWire(kind),
        passageTitle = passageTitle,
        passageEnd = passageEnd,
        passageWordCount = passageWordCount,
        createdAtMillis = createdAtMillis,
        addedAtMillis = addedAtMillis,
        pendingSync = pendingSync,
    )

internal fun WritingFailureEntity.toModel(): LibraryWriteFailure =
    LibraryWriteFailure(
        kind = LibraryWriteKind.fromWire(kind) ?: LibraryWriteKind.Writing,
        entityId = entityId,
        status = status,
        message = message,
        failedAtMillis = failedAtMillis,
    )
