package page.nostos.shared.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Wire types for the additive `/mobile/v1/discover` routes, all `snake_case`
 * JSON. Every field the server may omit has a default so an older or newer
 * server still answers cleanly.
 */

@Serializable
data class DiscoverPreferencesDto(
    @SerialName("use_library")
    val useLibrary: Boolean = true,
    @SerialName("use_notes")
    val useNotes: Boolean = true,
    @SerialName("include_shelves")
    val includeShelves: Boolean = true,
    @SerialName("instant_only")
    val instantOnly: Boolean = false,
    @SerialName("include_audio")
    val includeAudio: Boolean = true,
    @SerialName("excluded_collection_ids")
    val excludedCollectionIds: List<String> = emptyList(),
    @SerialName("dismissed_count")
    val dismissedCount: Int = 0,
)

@Serializable
data class UpdateDiscoverPreferencesRequest(
    @SerialName("use_library")
    val useLibrary: Boolean? = null,
    @SerialName("use_notes")
    val useNotes: Boolean? = null,
    @SerialName("include_shelves")
    val includeShelves: Boolean? = null,
    @SerialName("instant_only")
    val instantOnly: Boolean? = null,
    @SerialName("include_audio")
    val includeAudio: Boolean? = null,
    @SerialName("excluded_collection_ids")
    val excludedCollectionIds: List<String>? = null,
)

@Serializable
data class DiscoverPickDto(
    val key: String = "",
    val title: String = "",
    val author: String = "",
    val isbn: String? = null,
    @SerialName("published_date")
    val publishedDate: String? = null,
    @SerialName("length_label")
    val lengthLabel: String? = null,
    @SerialName("format_label")
    val formatLabel: String = "",
    @SerialName("media_kind")
    val mediaKind: String = "",
    @SerialName("source_label")
    val sourceLabel: String = "",
    val why: String = "",
    val signal: String = "",
    @SerialName("recommended_by")
    val recommendedBy: String = "",
    @SerialName("is_instant_download")
    val isInstantDownload: Boolean = false,
    @SerialName("provider_id")
    val providerId: String? = null,
    @SerialName("external_id")
    val externalId: String? = null,
    @SerialName("cover_url")
    val coverUrl: String? = null,
    @SerialName("reading_list_entry_id")
    val readingListEntryId: String? = null,
    @SerialName("reading_list_tier")
    val readingListTier: String? = null,
    @SerialName("owned_book_id")
    val ownedBookId: String? = null,
    val description: String? = null,
    val quote: String? = null,
    @SerialName("quote_from")
    val quoteFrom: String? = null,
)

/** Picks that share one reason, such as the books the reader's own books cite. */
@Serializable
data class DiscoverSectionDto(
    val id: String = "",
    val title: String = "",
    val picks: List<DiscoverPickDto> = emptyList(),
)

/** How far a first visit has read the library; ask again until it is done. */
@Serializable
data class DiscoverProgressDto(
    @SerialName("books_read")
    val booksRead: Int = 0,
    @SerialName("books_total")
    val booksTotal: Int = 0,
    @SerialName("details_pending")
    val detailsPending: Boolean = false,
)

@Serializable
data class DiscoverCollectionOptionDto(
    val id: String = "",
    val name: String = "",
    @SerialName("book_count")
    val bookCount: Int = 0,
)

@Serializable
data class DiscoverResponseDto(
    val preferences: DiscoverPreferencesDto = DiscoverPreferencesDto(),
    val mood: String = "",
    @SerialName("library_book_count")
    val libraryBookCount: Int = 0,
    @SerialName("using_library_signals")
    val usingLibrarySignals: Boolean = false,
    val spotlight: DiscoverPickDto? = null,
    val table: List<DiscoverPickDto> = emptyList(),
    val collections: List<DiscoverCollectionOptionDto> = emptyList(),
    val sections: List<DiscoverSectionDto> = emptyList(),
    val progress: DiscoverProgressDto? = null,
)

@Serializable
data class DiscoverNoteDto(
    @SerialName("note_id")
    val noteId: String = "",
    @SerialName("book_id")
    val bookId: String = "",
    @SerialName("book_title")
    val bookTitle: String = "",
    val kind: String = "",
    val text: String = "",
)

@Serializable
data class DiscoverPassageDto(
    @SerialName("book_id")
    val bookId: String = "",
    @SerialName("book_title")
    val bookTitle: String = "",
    @SerialName("book_author")
    val bookAuthor: String? = null,
    val text: String = "",
    val location: String? = null,
    @SerialName("is_reference")
    val isReference: Boolean = false,
)

@Serializable
data class DiscoverOwnedBookDto(
    @SerialName("book_id")
    val bookId: String = "",
    val title: String = "",
)

/** One suggested book, from `GET /mobile/v1/discover/book`. */
@Serializable
data class DiscoverBookDto(
    val book: DiscoverPickDto = DiscoverPickDto(),
    val description: String? = null,
    @SerialName("description_source")
    val descriptionSource: String? = null,
    @SerialName("description_url")
    val descriptionUrl: String? = null,
    @SerialName("catalog_url")
    val catalogUrl: String? = null,
    val notes: List<DiscoverNoteDto> = emptyList(),
    val passages: List<DiscoverPassageDto> = emptyList(),
    @SerialName("same_author")
    val sameAuthor: List<DiscoverOwnedBookDto> = emptyList(),
)

/** A free edition the server can import. */
@Serializable
data class DiscoverCopyDto(
    @SerialName("provider_id")
    val providerId: String = "",
    @SerialName("provider_name")
    val providerName: String = "",
    @SerialName("external_id")
    val externalId: String = "",
    val title: String = "",
    val author: String? = null,
    @SerialName("media_kind")
    val mediaKind: String = "",
    val detail: String? = null,
)

@Serializable
data class DiscoverCopiesDto(
    val copies: List<DiscoverCopyDto> = emptyList(),
)

@Serializable
data class DiscoverImportRequest(
    @SerialName("provider_id")
    val providerId: String,
    @SerialName("external_id")
    val externalId: String,
)

@Serializable
data class DiscoverDismissRequest(
    val key: String = "",
)
