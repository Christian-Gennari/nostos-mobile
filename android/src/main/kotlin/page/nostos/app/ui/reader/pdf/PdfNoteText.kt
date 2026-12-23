package page.nostos.app.ui.reader.pdf

import page.nostos.app.ui.util.parseTopicMentions
import page.nostos.app.ui.util.topicNameKey
import page.nostos.shared.repository.Topic

/** An open `[[topic` mention ending at the text cursor. */
data class ActiveTopicMention(
    val start: Int,
    val query: String,
)

/** Finds an unclosed `[[` mention before [cursor], or null when there is none. */
fun activeTopicMention(
    text: String,
    cursor: Int,
): ActiveTopicMention? {
    val end = cursor.coerceIn(0, text.length)
    val open = text.substring(0, end).lastIndexOf("[[")
    if (open < 0) return null
    val query = text.substring(open + 2, end)
    if (query.length > 200) return null
    if (query.contains("]]") || query.contains('\n') || query.contains('\r') || query.contains('|')) {
        return null
    }
    return ActiveTopicMention(open, query)
}

/** Known topic names matching the open mention at [cursor], at most six. */
fun topicSuggestionsFor(
    text: String,
    cursor: Int,
    topicNames: List<String>,
): List<String> {
    val mention = activeTopicMention(text, cursor) ?: return emptyList()
    val needle = mention.query.trim()
    return topicNames
        .asSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinctBy { topicNameKey(it) }
        .filter { needle.isEmpty() || it.contains(needle, ignoreCase = true) }
        .sortedWith(String.CASE_INSENSITIVE_ORDER)
        .take(MAX_SUGGESTIONS)
        .toList()
}

/** Replaces the open mention at [cursor] with `[[name]] `, or returns null when none is open. */
fun replaceActiveTopicMention(
    text: String,
    cursor: Int,
    topicName: String,
): Pair<String, Int>? {
    val mention = activeTopicMention(text, cursor) ?: return null
    val end = cursor.coerceIn(0, text.length)
    val replacement = "[[${topicName.trim()}]] "
    val updated = text.substring(0, mention.start) + replacement + text.substring(end)
    return updated to (mention.start + replacement.length)
}

/**
 * Topic ids linked by [content]'s `[[topic]]` mentions, keeping explicit links
 * of [existingTopicIds] unless their mention was removed from [existingContent].
 */
fun mentionedTopicIds(
    content: String,
    topics: List<Topic>,
    existingTopicIds: List<String> = emptyList(),
    existingContent: String = "",
): List<String> {
    val byKey = topics.associateBy { topicNameKey(it.name) }
    val byId = topics.associateBy { it.id }
    val newKeys = parseTopicMentions(content).mapNotNull { it.topicName }.map(::topicNameKey).toSet()
    val oldKeys = parseTopicMentions(existingContent).mapNotNull { it.topicName }.map(::topicNameKey).toSet()
    val result = LinkedHashSet<String>()
    for (key in newKeys) {
        byKey[key]?.let { result += it.id }
    }
    for (id in existingTopicIds) {
        if (id in result) continue
        val topic = byId[id]
        if (topic == null) {
            result += id
            continue
        }
        val key = topicNameKey(topic.name)
        if (key in oldKeys && key !in newKeys) continue
        result += id
    }
    return result.toList()
}

private const val MAX_SUGGESTIONS = 6
