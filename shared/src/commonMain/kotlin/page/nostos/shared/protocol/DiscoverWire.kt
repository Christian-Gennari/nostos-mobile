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
)

@Serializable
data class DiscoverShelfPickDto(
    val kind: String = "",
    val title: String = "",
    val author: String? = null,
    val why: String = "",
    @SerialName("origin_label")
    val originLabel: String = "",
    @SerialName("reading_list_entry_id")
    val readingListEntryId: String? = null,
    @SerialName("book_id")
    val bookId: String? = null,
    @SerialName("cover_url")
    val coverUrl: String? = null,
    @SerialName("cover_version")
    val coverVersion: String? = null,
    val format: String? = null,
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
    @SerialName("waiting_on_shelves")
    val waitingOnShelves: List<DiscoverShelfPickDto> = emptyList(),
    val collections: List<DiscoverCollectionOptionDto> = emptyList(),
)

@Serializable
data class DiscoverDismissRequest(
    val key: String = "",
)
