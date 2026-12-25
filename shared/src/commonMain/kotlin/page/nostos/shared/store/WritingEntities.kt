package page.nostos.shared.store

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

internal object WritingTypeWire {
    const val FOLDER = "Folder"
    const val DOCUMENT = "Document"
}

/**
 * One writing in the local copy of the Studio tree. [content] is the cached
 * document body, filled when the document is opened or created on this phone;
 * null means it has not been read yet. [contentUpdatedAt] is the server
 * `updated_at` that content came with.
 */
@Entity(
    tableName = "writings",
    indices = [Index("parentId"), Index("updatedAtMillis"), Index("type")],
)
internal data class WritingEntity(
    @PrimaryKey val id: String,
    val name: String,
    val type: String,
    val parentId: String? = null,
    val updatedAt: String,
    val updatedAtMillis: Long,
    val content: String? = null,
    val contentUpdatedAt: String? = null,
)

/** One note kept in a document, as the document's reading page shows it. */
@Entity(
    tableName = "writing_notes",
    primaryKeys = ["writingId", "noteId"],
    indices = [Index("noteId"), Index("writingId", "addedAtMillis")],
)
internal data class WritingNoteEntity(
    val writingId: String,
    val noteId: String,
    val bookId: String,
    val bookTitle: String? = null,
    val bookAuthor: String? = null,
    val content: String,
    val selectedText: String? = null,
    val cfiRange: String? = null,
    val sourceAnchorKind: String = "unknown",
    val sourceAnchorValue: String? = null,
    val anchorVerified: Boolean = false,
    val anchorNeedsRepin: Boolean = false,
    val kind: String = "note",
    val passageTitle: String? = null,
    val passageEnd: String? = null,
    val passageWordCount: Int? = null,
    val createdAtMillis: Long = 0,
    val addedAtMillis: Long = 0,
)
