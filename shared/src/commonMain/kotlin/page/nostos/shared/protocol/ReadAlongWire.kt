package page.nostos.shared.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Wire types for the paired-phone read-along routes
 * (`/mobile/v1/books/{textId}/sync/{audioId}/status|prepare|map`).
 *
 * The status and map payloads keep the web reader's camelCase shape so both
 * clients understand one contract.
 */
@Serializable
data class BookSyncStatusDto(
    val status: String = BookSyncStatus.NOT_STARTED,
    val stale: Boolean = false,
    val sttAvailable: Boolean = false,
    val completedChunks: Int = 0,
    val totalChunks: Int = 0,
    val cueCount: Int = 0,
    val coverageRatio: Double = 0.0,
    val etag: String? = null,
    val errorCode: String? = null,
    val errorMessage: String? = null,
    val updatedAtUtc: String? = null,
    val completedAtUtc: String? = null,
) {
    val inProgress: Boolean
        get() = status == BookSyncStatus.QUEUED || status == BookSyncStatus.PROCESSING || status == BookSyncStatus.PARTIAL
}

/** The status values the server returns. */
object BookSyncStatus {
    const val NOT_STARTED = "NotStarted"
    const val QUEUED = "Queued"
    const val PROCESSING = "Processing"
    const val PARTIAL = "Partial"
    const val READY = "Ready"
    const val FAILED = "Failed"
}

/** The snake_case body of `POST /mobile/v1/books/{textId}/sync/{audioId}/prepare`. */
@Serializable
data class PrepareBookSyncRequest(
    @SerialName("priority_audio_seconds")
    val priorityAudioSeconds: Double? = null,
    @SerialName("priority_spine_index")
    val prioritySpineIndex: Int? = null,
    val force: Boolean = false,
)

/** One aligned sentence: audio time to a normalized resource span. */
@Serializable
data class SyncMapCueDto(
    val startMs: Long = 0,
    val endMs: Long = 0,
    val spineIndex: Int = 0,
    val resourceHref: String = "",
    val startOffset: Int = 0,
    val endOffset: Int = 0,
    val globalStartOffset: Int = 0,
    val globalEndOffset: Int = 0,
    val confidence: Double = 0.0,
    /** PDF read-along anchoring: zero-based physical page. */
    val pageIndex: Int? = null,
    /** Normalized offset in the PDF page's text layer. */
    val normalizedOffset: Int? = null,
    /** Extracted sentence text, to re-anchor against local page text. */
    val anchorText: String? = null,
)

/** An audio interval without aligned text. */
@Serializable
data class SyncMapGapDto(
    val startMs: Long = 0,
    val endMs: Long = 0,
    val reason: String = "",
)

/** A dense audiobook-to-text sync map. */
@Serializable
data class SyncMapDocumentDto(
    val version: Int = 0,
    val textBookId: String = "",
    val audioBookId: String = "",
    val textRevision: String = "",
    val audioRevision: String = "",
    val generatorVersion: String = "",
    val isPartial: Boolean = false,
    val totalAudioSeconds: Double = 0.0,
    val coverageRatio: Double = 0.0,
    val cues: List<SyncMapCueDto> = emptyList(),
    val gaps: List<SyncMapGapDto> = emptyList(),
)

/** The answer to one map fetch; a matching ETag answers [NotModified]. */
sealed interface SyncMapFetchResult {
    data object NotModified : SyncMapFetchResult

    data class Modified(
        val map: SyncMapDocumentDto,
        val etag: String?,
    ) : SyncMapFetchResult
}

/** The snake_case body of `POST /mobile/v1/books/{textId}/alignment/locate-audio`. */
@Serializable
data class LocateAudioRequest(
    @SerialName("target_book_id")
    val targetBookId: String,
    val excerpt: String,
)

/** The answer to `locate-audio`: the audio moment for a visible text excerpt. */
@Serializable
data class LocateAudioResponse(
    val located: Boolean = false,
    val reason: String? = null,
    val positionSeconds: Double = 0.0,
    val approximatePositionSeconds: Double? = null,
    val probes: Int = 0,
    val score: Double = 0.0,
    val anchorStored: Boolean = false,
)

/** The snake_case body of `POST /mobile/v1/books/{audioId}/alignment/locate-text`. */
@Serializable
data class LocateTextRequest(
    @SerialName("target_book_id")
    val targetBookId: String,
    @SerialName("position_seconds")
    val positionSeconds: Double,
)

/** An EPUB locator returned by `locate-text`. */
@Serializable
data class AlignmentLocatorDto(
    val spineIndex: Int = 0,
    val resourceHref: String = "",
    val cfi: String? = null,
    val textOffset: Int = 0,
)

/** A PDF locator returned by `locate-text`. */
@Serializable
data class AlignmentPdfLocatorDto(
    val pageIndex: Int = 0,
    val pageNumber: Int = 1,
    val pageLabel: String? = null,
    val normalizedOffset: Int = 0,
)

/** The answer to `locate-text`: the ebook place for an audio moment. */
@Serializable
data class LocateTextResponse(
    val located: Boolean = false,
    val reason: String? = null,
    val score: Double = 0.0,
    val excerpt: String? = null,
    val locator: AlignmentLocatorDto? = null,
    val pdf: AlignmentPdfLocatorDto? = null,
    val sourceText: String? = null,
    val anchorStored: Boolean = false,
)
