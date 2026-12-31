package page.nostos.shared.protocol

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

/**
 * Wire types for the paired mobile assistant routes (`/mobile/v1/assistant`).
 *
 * The server exposes the exact camelCase JSON DTOs from
 * `Nostos.Shared/Dtos/AssistantDtos.cs` (ASP.NET web defaults), unlike the
 * snake_case routes in [Wire.kt]. Every field the server may omit has a safe
 * default and unknown fields are ignored, so a newer server never breaks an
 * older app.
 */
val AssistantJson: Json =
    Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
        coerceInputValues = true
        isLenient = false
    }

@Serializable
data class AssistantStatusWire(
    val available: Boolean = false,
    val voiceAvailable: Boolean = false,
)

@Serializable
data class AssistantTranscriptionResponseWire(
    val text: String = "",
    val language: String? = null,
    val durationSeconds: Double? = null,
)

@Serializable
data class AssistantTurnRequestWire(
    val clientId: String = "",
    val idempotencyKey: String = "",
    val message: String = "",
    val context: AssistantContextWire = AssistantContextWire(),
    val processingMode: String? = null,
    val history: List<AssistantHistoryMessageWire>? = null,
    val conversationId: String? = null,
    val turnId: String? = null,
    val continuationId: String? = null,
    val continuationSkipped: Boolean = false,
)

@Serializable
data class AssistantContextWire(
    val surface: String = "",
    val route: String = "",
    val bookId: String? = null,
    val bookTitle: String? = null,
    val bookFormat: String? = null,
    val readerType: String? = null,
    val epubCfi: String? = null,
    val pdfPage: Int? = null,
    val audioTimestamp: Double? = null,
    val audioChapter: String? = null,
    val selectedText: String? = null,
    val brainReviewNoteId: String? = null,
    val topic: String? = null,
    val collectionId: String? = null,
    val anchor: AssistantAnchorWire? = null,
    val captureBookTitle: String? = null,
)

@Serializable
data class AssistantAnchorWire(
    val kind: String = "",
    val value: String? = null,
    val verified: Boolean = false,
)

@Serializable
data class AssistantHistoryMessageWire(
    val role: String = "",
    val text: String = "",
    val context: AssistantHistoricalContextWire? = null,
    val evidence: List<AssistantHistoricalEvidenceWire>? = null,
    val actions: List<String>? = null,
    val capturedNoteId: String? = null,
    val evidenceHandles: List<AssistantEvidenceHandleWire>? = null,
)

@Serializable
data class AssistantHistoricalContextWire(
    val surface: String? = null,
    val bookId: String? = null,
    val bookTitle: String? = null,
    val brainReviewNoteId: String? = null,
    val topic: String? = null,
    val collectionId: String? = null,
)

@Serializable
data class AssistantHistoricalEvidenceWire(
    val bookId: String = "",
    val bookTitle: String = "",
    val sourceSha256: String = "",
    val locators: List<AssistantSourceLocatorWire>? = null,
)

@Serializable
data class AssistantTurnResponseWire(
    val reply: String = "",
    val acknowledgement: String? = null,
    val anchorPrompt: AssistantAnchorPromptWire? = null,
    val suggestions: List<AssistantSuggestionWire> = emptyList(),
    val changeset: AssistantChangesetWire? = null,
    val capturedNoteId: String? = null,
    val executedCapabilities: List<String>? = null,
    val sources: List<AssistantSourceReferenceWire>? = null,
    val error: AssistantTurnErrorWire? = null,
    val evidence: List<AssistantEvidenceReferenceWire>? = null,
    val resolvedBook: AssistantResolvedBookWire? = null,
)

@Serializable
data class AssistantResolvedBookWire(
    val bookId: String = "",
    val bookTitle: String = "",
)

@Serializable
data class AssistantEvidenceHandleWire(
    val kind: String = "",
    val noteId: String? = null,
    val topicId: String? = null,
    val bookId: String? = null,
    val sourceSha256: String? = null,
    val extractorVersion: String? = null,
    val ordinal: Int? = null,
)

@Serializable
data class AssistantEvidenceReferenceWire(
    val handle: AssistantEvidenceHandleWire = AssistantEvidenceHandleWire(),
    val label: String = "",
    val excerpt: String? = null,
    val bookTitle: String? = null,
    val bookAuthor: String? = null,
    val format: String? = null,
    val locators: List<AssistantSourceLocatorWire>? = null,
)

@Serializable
data class AssistantSourceReferenceWire(
    val bookId: String = "",
    val bookTitle: String = "",
    val bookAuthor: String? = null,
    val format: String = "",
    val sourceSha256: String = "",
    val excerpt: String = "",
    val locators: List<AssistantSourceLocatorWire> = emptyList(),
)

@Serializable
data class AssistantSourceLocatorWire(
    val type: String = "",
    val pdfPageIndex: Int? = null,
    val pdfPageLabel: String? = null,
    val epubSpineIndex: Int? = null,
    val epubResourceHref: String? = null,
    val epubCfi: String? = null,
    val startTextOffset: Int? = null,
    val endTextOffset: Int? = null,
)

@Serializable
data class AssistantAnchorPromptWire(
    val kind: String = "",
    val question: String = "",
    val continuationId: String? = null,
)

@Serializable
data class AssistantTurnErrorWire(
    val code: String = "",
    val message: String = "",
)

@Serializable
data class AssistantTurnActivityWire(
    val code: String = "",
    val message: String = "",
)

@Serializable
data class AssistantTurnFailureWire(
    val code: String = "",
    val message: String = "",
    val retryable: Boolean = false,
)

@Serializable
data class AssistantTurnEventWire(
    val turnId: String = "",
    val sequence: Long = 0,
    val kind: String = "",
    val activity: AssistantTurnActivityWire? = null,
    val failure: AssistantTurnFailureWire? = null,
    val response: AssistantTurnResponseWire? = null,
) {
    companion object {
        const val KIND_STARTED = "started"
        const val KIND_ACTIVITY = "activity"
        const val KIND_COMPLETED = "completed"
        const val KIND_FAILED = "failed"
        const val KIND_CANCELLED = "cancelled"
    }
}

@Serializable
data class AssistantTurnCancelRequestWire(
    val conversationId: String = "",
    val turnId: String = "",
)

@Serializable
data class AssistantTurnCancelWire(
    val accepted: Boolean = false,
    val state: String = "",
)

@Serializable
data class AssistantSuggestionWire(
    val kind: String = "",
    val label: String = "",
    val reason: String = "",
    val value: String? = null,
    val noteId: String? = null,
)

@Serializable
data class AssistantChangesetWire(
    val changesetId: String = "",
    val status: String = "",
    val steps: List<AssistantChangeStepWire> = emptyList(),
    val diff: JsonElement? = null,
    val diffHash: String = "",
    val actionToken: String = "",
    val reviewReasons: List<String> = emptyList(),
    val canUndo: Boolean = false,
)

@Serializable
data class AssistantChangeStepWire(
    val index: Int = 0,
    val summary: String = "",
    val included: Boolean = true,
    val dependsOn: List<Int> = emptyList(),
    val topicKind: AssistantStepTopicKindWire? = null,
    val skippedReason: String? = null,
)

@Serializable
data class AssistantStepTopicKindWire(
    val kindKey: String = "",
    val kindName: String = "",
    val colorKey: String? = null,
    val createsKind: Boolean = false,
    val isNewKind: Boolean = false,
    val topicId: String? = null,
    val topicName: String? = null,
    val previousKindName: String? = null,
)

@Serializable
data class AssistantChangesetPreviewRequestWire(
    val actionToken: String? = null,
    val excluded: List<Int>? = null,
)

@Serializable
data class AssistantChangesetApplyRequestWire(
    val actionToken: String? = null,
    val excluded: List<Int>? = null,
    val diffHash: String? = null,
)

@Serializable
data class AssistantChangesetTokenRequestWire(
    val actionToken: String? = null,
)

@Serializable
data class AssistantChangesetActionResponseWire(
    val success: Boolean = false,
    val errorCode: String? = null,
    val errorMessage: String? = null,
    val changeset: AssistantChangesetWire? = null,
    val conflicts: List<String> = emptyList(),
)

/** A photographed page and what the reader said about it. */
@Serializable
data class PageCaptureRequestWire(
    val pageText: String = "",
    val words: String = "",
    val page: Int? = null,
    val spoken: Boolean = false,
    val clientId: String = "",
    val idempotencyKey: String = "",
    /** The photo as base64 JPEG, only when the reader allowed it and no edition holds the page. */
    val photo: String? = null,
)

@Serializable
data class PageCaptureResponseWire(
    val outcome: String = "",
    val note: PageCaptureNoteWire? = null,
    val readFromPhoto: Boolean = false,
)

@Serializable
data class PageCaptureNoteWire(
    val id: String = "",
    val content: String = "",
    val selectedText: String? = null,
)
