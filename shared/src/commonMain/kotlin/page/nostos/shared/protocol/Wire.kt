package page.nostos.shared.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Wire types of the paired phone protocol (`/mobile/v1`), shaped after
 * `Nostos.Product/Endpoints/MobileProtocolEndpoints.cs`,
 * `CompanionProtocolEndpoints.cs` and `Services/Ruelle/RuelleWire.cs`.
 *
 * Every field the server can leave out has a default, so a new server field
 * or an omitted null never breaks an older app.
 */

@Serializable
data class CapabilitiesResponse(
    val protocol: String = "",
    @SerialName("server_version")
    val serverVersion: String = "",
    val features: List<String> = emptyList(),
)

@Serializable
data class PairStartRequest(
    @SerialName("device_name")
    val deviceName: String,
    @SerialName("device_pubkey")
    val devicePublicKey: String,
)

@Serializable
data class PairStartResponse(
    @SerialName("pair_id")
    val pairId: String = "",
    val code: String = "",
    @SerialName("expires_at")
    val expiresAt: String = "",
)

@Serializable
data class PairPollResponse(
    val status: String = "",
    val token: String? = null,
    @SerialName("server_cert_sha256")
    val serverCertSha256: String? = null,
)

@Serializable
data class LibraryRevisionResponse(
    val revision: String = "",
)

@Serializable
data class AccountResponse(
    val account: String = "",
    /** The person's name; only a server with accounts sends the profile parts. */
    val name: String? = null,
    val email: String? = null,
    /** The plan name as the person reads it, for example "Pro". */
    val plan: String? = null,
)

@Serializable
data class LibraryPageResponse(
    val revision: String = "",
    val books: List<LibraryBookDto> = emptyList(),
    val next: String? = null,
)

@Serializable
data class LibraryBookDto(
    val id: String = "",
    @SerialName("work_id")
    val workId: String = "",
    val type: String = "ebook",
    val title: String = "",
    val author: String? = null,
    val subtitle: String? = null,
    val series: String? = null,
    val volume: String? = null,
    val language: String? = null,
    val published: String? = null,
    val description: String? = null,
    val format: String? = null,
    @SerialName("has_file")
    val hasFile: Boolean = false,
    @SerialName("cover_version")
    val coverVersion: String? = null,
    @SerialName("collection_ids")
    val collectionIds: List<String> = emptyList(),
    val rating: Int = 0,
    val favourite: Boolean = false,
    @SerialName("reading_status")
    val readingStatus: String = "unread",
    @SerialName("progress_percent")
    val progressPercent: Int = 0,
    val location: String? = null,
    @SerialName("last_read_at")
    val lastReadAt: String? = null,
    @SerialName("finished_at")
    val finishedAt: String? = null,
    val duration: String? = null,
    val narrator: String? = null,
    @SerialName("file_etag")
    val fileEtag: String? = null,
    @SerialName("file_size")
    val fileSize: Long? = null,
    @SerialName("file_hash")
    val fileHash: String? = null,
    @SerialName("file_updated_at")
    val fileUpdatedAt: String? = null,
    @SerialName("media_type")
    val mediaType: String? = null,
    @SerialName("duration_seconds")
    val durationSeconds: Double? = null,
    val tracks: List<AudioTrackDto>? = null,
    val chapters: List<AudioChapterDto>? = null,
    @SerialName("page_count")
    val pageCount: Int? = null,
    @SerialName("personal_review")
    val personalReview: String? = null,
    @SerialName("edition_rating")
    val editionRating: Int = 0,
    @SerialName("edition_review")
    val editionReview: String? = null,
    val publisher: String? = null,
    @SerialName("place_of_publication")
    val placeOfPublication: String? = null,
    val isbn: String? = null,
    val asin: String? = null,
    val edition: String? = null,
    val editor: String? = null,
    val translator: String? = null,
    val categories: String? = null,
    @SerialName("first_published")
    val firstPublished: String? = null,
    @SerialName("edition_description")
    val editionDescription: String? = null,
    @SerialName("edition_subtitle")
    val editionSubtitle: String? = null,
)

@Serializable
data class BookEditRequest(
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
    @SerialName("finished_at")
    val finishedAt: String? = null,
    @SerialName("is_finished")
    val isFinished: Boolean? = null,
    @SerialName("collection_ids")
    val collectionIds: List<String>? = null,
)

@Serializable
data class CreateCollectionRequest(
    val id: String? = null,
    val name: String = "",
    @SerialName("parent_id")
    val parentId: String? = null,
)

@Serializable
data class UpdateCollectionRequest(
    val name: String = "",
    @SerialName("parent_id")
    val parentId: String? = null,
)

@Serializable
data class LinkWorkRequest(
    @SerialName("target_book_id")
    val targetBookId: String = "",
)

@Serializable
data class WorkSuggestionsResponse(
    val books: List<LibraryBookDto> = emptyList(),
)

@Serializable
data class AudioTrackDto(
    val index: Int = 0,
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
)

@Serializable
data class AudioChapterDto(
    val title: String = "",
    @SerialName("start_seconds")
    val startSeconds: Double = 0.0,
    @SerialName("end_seconds")
    val endSeconds: Double? = null,
)

@Serializable
data class CollectionsResponse(
    val revision: String = "",
    val collections: List<CollectionDto> = emptyList(),
)

@Serializable
data class CollectionDto(
    val id: String = "",
    val name: String = "",
    @SerialName("parent_id")
    val parentId: String? = null,
)

@Serializable
data class TopicKindDto(
    @SerialName("kind_id")
    val kindId: String = "",
    val name: String = "",
    @SerialName("normalized_name")
    val normalizedName: String = "",
    @SerialName("color_key")
    val colorKey: String = "",
    @SerialName("sort_order")
    val sortOrder: Int = 0,
)

@Serializable
data class TopicDto(
    @SerialName("topic_id")
    val topicId: String = "",
    val name: String = "",
    @SerialName("normalized_name")
    val normalizedName: String = "",
    val description: String? = null,
    @SerialName("kind_id")
    val kindId: String? = null,
    @SerialName("kind_source")
    val kindSource: String? = null,
    @SerialName("updated_at")
    val updatedAt: String? = null,
    val deleted: Boolean = false,
)

@Serializable
data class TopicsSyncRequest(
    val since: String? = null,
    @SerialName("kinds_cursor")
    val kindsCursor: String? = null,
    @SerialName("topics_upserted")
    val topicsUpserted: List<TopicDto>? = null,
)

@Serializable
data class TopicsSyncResponse(
    @SerialName("topic_kinds")
    val topicKinds: List<TopicKindDto> = emptyList(),
    val topics: List<TopicDto> = emptyList(),
    @SerialName("remapped_ids")
    val remappedIds: Map<String, String> = emptyMap(),
    val cursor: String = "",
    @SerialName("kinds_cursor")
    val kindsCursor: String? = null,
)

@Serializable
data class TopicRenameRequest(
    val name: String? = null,
)

@Serializable
data class TopicMergeRequest(
    @SerialName("target_id")
    val targetId: String? = null,
)

@Serializable
data class TopicDescriptionRequest(
    val description: String? = null,
)

@Serializable
data class SetTopicsKindRequest(
    @SerialName("topic_ids")
    val topicIds: List<String> = emptyList(),
    @SerialName("kind_id")
    val kindId: String? = null,
)

@Serializable
data class TopicMutationResponse(
    val topic: TopicDto = TopicDto(),
    @SerialName("merged_into")
    val mergedInto: String? = null,
)

@Serializable
data class TopicsResponse(
    val topics: List<TopicDto> = emptyList(),
)

@Serializable
data class CreateTopicKindRequest(
    val name: String = "",
    @SerialName("color_key")
    val colorKey: String = "",
)

@Serializable
data class UpdateTopicKindRequest(
    val name: String? = null,
    @SerialName("color_key")
    val colorKey: String? = null,
    @SerialName("sort_order")
    val sortOrder: Int? = null,
    @SerialName("swap_color")
    val swapColor: Boolean = false,
)

@Serializable
data class ReorderTopicKindsRequest(
    val ids: List<String> = emptyList(),
)

@Serializable
data class TopicKindsResponse(
    @SerialName("topic_kinds")
    val topicKinds: List<TopicKindDto> = emptyList(),
)

@Serializable
data class AnnotationDto(
    @SerialName("note_id")
    val noteId: String = "",
    @SerialName("book_id")
    val bookId: String = "",
    val kind: String? = null,
    @SerialName("selected_text")
    val selectedText: String? = null,
    val content: String? = null,
    @SerialName("highlight_colour")
    val highlightColour: String? = null,
    @SerialName("cfi_range")
    val cfiRange: String? = null,
    @SerialName("source_anchor_kind")
    val sourceAnchorKind: String? = null,
    @SerialName("source_anchor_value")
    val sourceAnchorValue: String? = null,
    @SerialName("context_before")
    val contextBefore: String? = null,
    @SerialName("context_after")
    val contextAfter: String? = null,
    @SerialName("passage_title")
    val passageTitle: String? = null,
    @SerialName("passage_end")
    val passageEnd: String? = null,
    @SerialName("clip_start_seconds")
    val clipStartSeconds: Double? = null,
    @SerialName("clip_end_seconds")
    val clipEndSeconds: Double? = null,
    @SerialName("start_seconds")
    val startSeconds: Double? = null,
    @SerialName("end_seconds")
    val endSeconds: Double? = null,
    @SerialName("topic_ids")
    val topicIds: List<String>? = null,
    @SerialName("created_at")
    val createdAt: String? = null,
    @SerialName("updated_at")
    val updatedAt: String? = null,
    @SerialName("base_updated_at")
    val baseUpdatedAt: String? = null,
    @SerialName("deleted_at")
    val deletedAt: String? = null,
    @SerialName("capture_source")
    val captureSource: String? = null,
)

@Serializable
data class AnnotationsSyncRequest(
    val since: String? = null,
    val annotations: List<AnnotationDto>? = null,
)

@Serializable
data class AnnotationsSyncResponse(
    val annotations: List<AnnotationDto> = emptyList(),
    val cursor: String = "",
)

@Serializable
data class ProgressEntryDto(
    @SerialName("book_id")
    val bookId: String = "",
    val locator: String = "",
    val percent: Double = 0.0,
    @SerialName("reading_status")
    val readingStatus: String? = null,
    @SerialName("updated_at")
    val updatedAt: String = "",
    @SerialName("position_seconds")
    val positionSeconds: Double? = null,
    @SerialName("audio_seconds")
    val audioSeconds: Double? = null,
    @SerialName("playback_rate")
    val playbackRate: Double? = null,
    /** Explicit "Read again" on a finished book; null when absent. */
    val reopen: Boolean? = null,
)

@Serializable
data class ProgressSyncRequest(
    val since: String? = null,
    val entries: List<ProgressEntryDto>? = null,
)

@Serializable
data class ProgressSyncResponse(
    val entries: List<ProgressEntryDto> = emptyList(),
    val cursor: String = "",
)

@Serializable
data class ErrorResponse(
    val error: String? = null,
    /** Stable machine code on routes whose envelope carries one, such as read-aloud. */
    val code: String? = null,
)

/** What the server can read a book in one language with (`GET /mobile/v1/read-aloud/status`). */
@Serializable
data class ReadAloudStatusDto(
    val available: Boolean = false,
    /** True when the host supplies and meters the voice (Cloud). */
    val managed: Boolean = false,
    @SerialName("default_voice")
    val defaultVoice: String? = null,
    /** Voices for the asked language, best match first. */
    val voices: List<ReadAloudVoiceDto> = emptyList(),
    @SerialName("max_characters")
    val maxCharacters: Int = 0,
    /** Why the natural voice is not available, as the server's stable code; null when it is. */
    val reason: String? = null,
)

/** One natural voice the server can read with. [language] is a BCP 47 tag such as "en-GB". */
@Serializable
data class ReadAloudVoiceDto(
    val id: String = "",
    val name: String = "",
    val language: String = "",
)

/** One sentence to render as audio (`POST /mobile/v1/read-aloud/speech`). */
@Serializable
data class ReadAloudSpeechRequest(
    val text: String = "",
    val voice: String? = null,
    val language: String? = null,
)
