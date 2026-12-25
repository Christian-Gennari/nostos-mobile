package page.nostos.shared.repository

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import page.nostos.shared.protocol.NostosJson

@Serializable
internal data class TopicRenamePayload(
    val name: String = "",
)

@Serializable
internal data class TopicMergePayload(
    val targetId: String = "",
)

@Serializable
internal data class TopicDescriptionPayload(
    val description: String? = null,
)

@Serializable
internal data class TopicKindPayload(
    val kindId: String? = null,
)

@Serializable
internal data class TopicKindUpdatePayload(
    /** True when the server should swap the colour with the kind that currently holds it. */
    val swapColor: Boolean = false,
)

internal fun encodeRenamePayload(payload: TopicRenamePayload): String = NostosJson.encodeToString(TopicRenamePayload.serializer(), payload)

internal fun decodeRenamePayload(payload: String?): TopicRenamePayload? = decodeTopicPayload(payload, TopicRenamePayload.serializer())

internal fun encodeMergePayload(payload: TopicMergePayload): String = NostosJson.encodeToString(TopicMergePayload.serializer(), payload)

internal fun decodeMergePayload(payload: String?): TopicMergePayload? = decodeTopicPayload(payload, TopicMergePayload.serializer())

internal fun encodeDescriptionPayload(payload: TopicDescriptionPayload): String =
    NostosJson.encodeToString(TopicDescriptionPayload.serializer(), payload)

internal fun decodeDescriptionPayload(payload: String?): TopicDescriptionPayload? =
    decodeTopicPayload(payload, TopicDescriptionPayload.serializer())

internal fun encodeTopicKindPayload(payload: TopicKindPayload): String = NostosJson.encodeToString(TopicKindPayload.serializer(), payload)

internal fun decodeTopicKindPayload(payload: String?): TopicKindPayload? = decodeTopicPayload(payload, TopicKindPayload.serializer())

internal fun encodeKindUpdatePayload(payload: TopicKindUpdatePayload): String =
    NostosJson.encodeToString(TopicKindUpdatePayload.serializer(), payload)

internal fun decodeKindUpdatePayload(payload: String?): TopicKindUpdatePayload? =
    decodeTopicPayload(payload, TopicKindUpdatePayload.serializer())

private fun <T> decodeTopicPayload(
    payload: String?,
    serializer: kotlinx.serialization.KSerializer<T>,
): T? {
    val text = payload?.takeIf { it.isNotBlank() } ?: return null
    return runCatching { NostosJson.decodeFromString(serializer, text) }.getOrNull()
}

internal const val TOPIC_KIND_ORDER_ENTITY_ID: String = "topic_kinds_order"

/** Topic kind colours accepted by the server, `kind-1` through `kind-12`. */
internal val TOPIC_KIND_COLOR_KEYS: Set<String> = (1..12).map { "kind-$it" }.toSet()
