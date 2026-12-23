package page.nostos.app.ui.util

import page.nostos.shared.repository.Topic
import java.text.Normalizer
import java.util.Locale

/** One piece of note text: plain text, or a `[[Topic]]` mention without its brackets. */
data class TopicTextPart(
    val text: String,
    val topicName: String?,
)

private val topicMentionRegex = Regex("\\[\\[((?:(?!\\[\\[|\\]\\]|\\r|\\n|\\|)[^\\r\\n|])*)\\]\\]")

/** Folds a topic name the way the server does (NFC, trim, upper case). */
fun topicNameKey(name: String): String = Normalizer.normalize(name.trim(), Normalizer.Form.NFC).uppercase(Locale.ROOT)

private fun isValidMentionName(name: String): Boolean {
    val trimmed = name.trim()
    return trimmed.isNotEmpty() &&
        trimmed.length <= 200 &&
        !trimmed.contains("[[") &&
        !trimmed.contains("]]") &&
        !trimmed.startsWith("[") &&
        !trimmed.endsWith("]") &&
        !trimmed.contains('|')
}

/** Splits [text] into plain pieces and `[[topic]]` mentions with the brackets removed. */
fun parseTopicMentions(text: String): List<TopicTextPart> {
    if (text.isEmpty()) return emptyList()
    val parts = mutableListOf<TopicTextPart>()
    var cursor = 0
    for (match in topicMentionRegex.findAll(text)) {
        val name = match.groupValues[1].trim()
        if (!isValidMentionName(name)) continue
        if (match.range.first > cursor) {
            parts += TopicTextPart(text.substring(cursor, match.range.first), null)
        }
        parts += TopicTextPart(name, name)
        cursor = match.range.last + 1
    }
    if (cursor < text.length) parts += TopicTextPart(text.substring(cursor), null)
    return parts
}

/** Normalised names of every `[[topic]]` mention in [texts]. */
fun mentionedTopicKeys(vararg texts: String): Set<String> =
    texts
        .asSequence()
        .flatMap { parseTopicMentions(it).asSequence() }
        .mapNotNull { it.topicName }
        .map(::topicNameKey)
        .toSet()

/** Known topic ids grouped by folded name, for opening mentions from note text. */
fun topicIdsByName(topics: List<Topic>): Map<String, String> = topics.associate { topicNameKey(it.name) to it.id }
