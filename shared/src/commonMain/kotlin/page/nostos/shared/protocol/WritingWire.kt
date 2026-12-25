package page.nostos.shared.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Wire types of the paired-phone Writing Studio routes
 * (`/mobile/v1/writings`), shaped after
 * `Nostos.Product/Services/Mobile/MobileWritingsWire.cs`.
 *
 * Every optional field has a default, so a server that leaves a null field
 * out never breaks the app.
 */

@Serializable
data class WritingsResponse(
    val writings: List<WritingDto> = emptyList(),
)

@Serializable
data class WritingDto(
    val id: String = "",
    val name: String = "",
    val type: String = "",
    @SerialName("parent_id")
    val parentId: String? = null,
    @SerialName("updated_at")
    val updatedAt: String = "",
)

@Serializable
data class WritingContentDto(
    val id: String = "",
    val name: String = "",
    val type: String = "",
    @SerialName("parent_id")
    val parentId: String? = null,
    val content: String = "",
    @SerialName("updated_at")
    val updatedAt: String = "",
)

@Serializable
data class CreateWritingRequest(
    val id: String? = null,
    val name: String,
    val type: String,
    @SerialName("parent_id")
    val parentId: String? = null,
)

@Serializable
data class AddWritingNoteRequest(
    @SerialName("note_id")
    val noteId: String,
)

@Serializable
data class WritingNoteDto(
    val id: String = "",
    @SerialName("book_id")
    val bookId: String = "",
    @SerialName("book_title")
    val bookTitle: String? = null,
    val content: String = "",
    @SerialName("selected_text")
    val selectedText: String? = null,
    @SerialName("cfi_range")
    val cfiRange: String? = null,
    @SerialName("created_at")
    val createdAt: String = "",
    @SerialName("added_at")
    val addedAt: String = "",
    @SerialName("source_anchor_kind")
    val sourceAnchorKind: String = "unknown",
    @SerialName("source_anchor_value")
    val sourceAnchorValue: String? = null,
    @SerialName("anchor_verified")
    val anchorVerified: Boolean = false,
    val kind: String = "note",
    @SerialName("passage_title")
    val passageTitle: String? = null,
    @SerialName("passage_end")
    val passageEnd: String? = null,
    @SerialName("passage_word_count")
    val passageWordCount: Int? = null,
    @SerialName("book_author")
    val bookAuthor: String? = null,
    @SerialName("anchor_needs_repin")
    val anchorNeedsRepin: Boolean = false,
)
