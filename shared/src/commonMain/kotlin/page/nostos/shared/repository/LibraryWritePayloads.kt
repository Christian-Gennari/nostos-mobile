package page.nostos.shared.repository

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import page.nostos.shared.protocol.BookEditRequest
import page.nostos.shared.protocol.NostosError
import page.nostos.shared.protocol.NostosJson
import page.nostos.shared.util.IsoTime

internal object CollectionPayloadOps {
    const val CREATE = "create"
    const val UPDATE = "update"
    const val DELETE = "delete"
}

@Serializable
internal data class CollectionOutboxPayload(
    val op: String = CollectionPayloadOps.CREATE,
)

internal object CoverPayloadActions {
    const val UPLOAD = "upload"
    const val REMOVE = "remove"
}

@Serializable
internal data class CoverOutboxPayload(
    val action: String = CoverPayloadActions.UPLOAD,
    val path: String? = null,
    val contentType: String? = null,
)

internal fun encodeCollectionPayload(op: String): String =
    NostosJson.encodeToString(CollectionOutboxPayload.serializer(), CollectionOutboxPayload(op))

internal fun decodeCollectionPayload(payload: String?): CollectionOutboxPayload? =
    decodePayload(payload, CollectionOutboxPayload.serializer())

internal fun encodeCoverPayload(payload: CoverOutboxPayload): String = NostosJson.encodeToString(CoverOutboxPayload.serializer(), payload)

internal fun decodeCoverPayload(payload: String?): CoverOutboxPayload? = decodePayload(payload, CoverOutboxPayload.serializer())

internal fun encodeBookPatch(patch: BookPatch): String = NostosJson.encodeToString(BookPatch.serializer(), patch)

internal fun decodeBookPatch(payload: String?): BookPatch? = decodePayload(payload, BookPatch.serializer())

private fun <T> decodePayload(
    payload: String?,
    serializer: kotlinx.serialization.KSerializer<T>,
): T? {
    val text = payload?.takeIf { it.isNotBlank() } ?: return null
    return runCatching { NostosJson.decodeFromString(serializer, text) }.getOrNull()
}

/** The PATCH body for a merged pending patch; null fields are left out. */
internal fun BookPatch.toEditRequest(): BookEditRequest =
    BookEditRequest(
        title = title,
        subtitle = subtitle,
        author = author,
        editor = editor,
        translator = translator,
        narrator = narrator,
        description = description,
        isbn = isbn,
        asin = asin,
        publisher = publisher,
        placeOfPublication = placeOfPublication,
        publishedDate = publishedDate,
        edition = edition,
        pageCount = pageCount,
        language = language,
        categories = categories,
        series = series,
        volume = volume,
        firstPublished = firstPublished,
        editionDescription = editionDescription,
        editionSubtitle = editionSubtitle,
        rating = rating,
        favourite = favourite,
        personalReview = personalReview,
        editionRating = editionRating,
        editionReview = editionReview,
        finishedAt = finishedAtMillis?.let { IsoTime.formatUtc(it) },
        isFinished = isFinished,
        collectionIds = collectionIds,
    )

/** The raw cover content type from an optional explicit value or the file extension. */
internal fun inferCoverContentType(
    path: String,
    explicit: String? = null,
): String? {
    val given = explicit?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
    if (given != null) {
        return given.takeIf { it in COVER_CONTENT_TYPES }
    }
    val extension = path.substringAfterLast('.', "").lowercase()
    return when (extension) {
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "webp" -> "image/webp"
        else -> null
    }
}

private val COVER_CONTENT_TYPES = setOf("image/jpeg", "image/png", "image/webp")

/** True for the 4xx answers that mean retrying the same row can never succeed. */
internal fun NostosError.definiteWriteRejectionStatus(): Int? =
    when (this) {
        is NostosError.ServerError -> {
            if (status in 400..499 && status != 401 && status != 408 && status != 429) status else null
        }

        is NostosError.Forbidden -> {
            403
        }

        else -> {
            null
        }
    }

internal fun NostosError.writeRejectionMessage(): String? = (this as? NostosError.ServerError)?.detail
