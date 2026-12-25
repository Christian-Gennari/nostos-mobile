package page.nostos.shared.repository

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import page.nostos.shared.protocol.NostosJson

@Serializable
internal data class ReadingListLinkPayload(
    /** Null unlinks and suppresses the server's automatic match. */
    val bookId: String? = null,
)

@Serializable
internal data class ReadingListAcquiredPayload(
    val bookId: String = "",
)

internal fun encodeReadingListLinkPayload(payload: ReadingListLinkPayload): String =
    NostosJson.encodeToString(ReadingListLinkPayload.serializer(), payload)

internal fun decodeReadingListLinkPayload(payload: String?): ReadingListLinkPayload? {
    val text = payload?.takeIf { it.isNotBlank() } ?: return null
    return runCatching { NostosJson.decodeFromString(ReadingListLinkPayload.serializer(), text) }.getOrNull()
}

internal fun encodeReadingListAcquiredPayload(payload: ReadingListAcquiredPayload): String =
    NostosJson.encodeToString(ReadingListAcquiredPayload.serializer(), payload)

internal fun decodeReadingListAcquiredPayload(payload: String?): ReadingListAcquiredPayload? {
    val text = payload?.takeIf { it.isNotBlank() } ?: return null
    return runCatching { NostosJson.decodeFromString(ReadingListAcquiredPayload.serializer(), text) }.getOrNull()
}
