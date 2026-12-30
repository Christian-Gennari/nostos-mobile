package page.nostos.shared.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Wire types for the additive paired-phone capture and To read list routes:
 * reading list, book creation, resumable book-file uploads. Every field the
 * server may omit has a default so an older server still answers cleanly.
 */

@Serializable
data class ReadingListResponse(
    val entries: List<ReadingListEntryDto> = emptyList(),
)

@Serializable
data class ReadingListEntryDto(
    val id: String = "",
    val title: String = "",
    val author: String? = null,
    val isbn: String? = null,
    val notes: String? = null,
    val why: String? = null,
    @SerialName("recommended_by")
    val recommendedBy: String? = null,
    @SerialName("published_date")
    val publishedDate: String? = null,
    @SerialName("next_position")
    val nextPosition: Int? = null,
    @SerialName("is_next_up")
    val isNextUp: Boolean = false,
    @SerialName("created_at")
    val createdAt: String? = null,
    @SerialName("book_id")
    val bookId: String? = null,
    @SerialName("linked_book_id")
    val linkedBookId: String? = null,
    @SerialName("cover_url")
    val coverUrl: String? = null,
    @SerialName("cover_version")
    val coverVersion: String? = null,
    @SerialName("suggested_books")
    val suggestedBooks: List<ReadingListSuggestedBookDto> = emptyList(),
)

@Serializable
data class ReadingListSuggestedBookDto(
    val id: String = "",
    val title: String = "",
    val author: String? = null,
    @SerialName("cover_url")
    val coverUrl: String? = null,
    @SerialName("cover_version")
    val coverVersion: String? = null,
)

@Serializable
data class SaveReadingListRequest(
    val title: String? = null,
    val author: String? = null,
    val isbn: String? = null,
    val notes: String? = null,
    val why: String? = null,
    @SerialName("recommended_by")
    val recommendedBy: String? = null,
    @SerialName("published_date")
    val publishedDate: String? = null,
    @SerialName("book_id")
    val bookId: String? = null,
    @SerialName("is_next_up")
    val isNextUp: Boolean? = null,
    @SerialName("read_next")
    val readNext: Boolean? = null,
)

@Serializable
data class ReadingListOrderRequest(
    val ids: List<String> = emptyList(),
    val order: List<String> = emptyList(),
)

@Serializable
data class ReadingListLinkRequest(
    @SerialName("book_id")
    val bookId: String? = null,
)

@Serializable
data class ReadingListAcquiredRequest(
    @SerialName("book_id")
    val bookId: String = "",
)

@Serializable
data class CreateBookRequest(
    val title: String? = null,
    val author: String? = null,
    val isbn: String? = null,
    val format: String? = null,
    @SerialName("media_type")
    val mediaType: String? = null,
    val type: String? = null,
    val subtitle: String? = null,
    val description: String? = null,
    val publisher: String? = null,
    @SerialName("published_date")
    val publishedDate: String? = null,
    val language: String? = null,
    val series: String? = null,
    val volume: String? = null,
    val narrator: String? = null,
    @SerialName("page_count")
    val pageCount: Int? = null,
    /** True when a file follows, so the server never answers with a copy that already has one. */
    @SerialName("file_attached")
    val fileAttached: Boolean? = null,
    /** The book this one is another edition of; the server puts both in one work. */
    @SerialName("edition_of")
    val editionOf: String? = null,
    /** This phone's id for the book, so a repeated request creates it only once. */
    @SerialName("client_id")
    val clientId: String? = null,
)

@Serializable
data class CreateBookResponse(
    val matched: Boolean = false,
    val id: String = "",
    val book: LibraryBookDto = LibraryBookDto(),
)

@Serializable
data class UploadCreateRequest(
    @SerialName("file_name")
    val fileName: String,
    @SerialName("total_bytes")
    val totalBytes: Long,
    @SerialName("content_type")
    val contentType: String? = null,
    val sha256: String? = null,
)

@Serializable
data class UploadStatusResponse(
    @SerialName("upload_id")
    val uploadId: String = "",
    @SerialName("book_id")
    val bookId: String = "",
    @SerialName("file_name")
    val fileName: String = "",
    @SerialName("total_bytes")
    val totalBytes: Long = 0,
    val offset: Long = 0,
    val complete: Boolean = false,
    val sha256: String? = null,
)

@Serializable
data class UploadCompleteResponse(
    @SerialName("upload_id")
    val uploadId: String = "",
    @SerialName("book_id")
    val bookId: String = "",
    @SerialName("file_name")
    val fileName: String = "",
    val bytes: Long = 0,
    val sha256: String = "",
    val completed: Boolean = false,
)
