package page.nostos.shared.repository

/**
 * One note connected to the open note: either a related note (shares at least
 * one topic) or another note from the same book ("More from this book").
 */
data class RelatedNote(
    val id: String,
    val bookId: String,
    val bookTitle: String,
    val createdAtMillis: Long,
    val excerpt: String,
    val isQuote: Boolean,
    /** Shared topic names, in the open note's topic order. Empty for book peers. */
    val sharedTopics: List<String>,
)

private val referenceRegex = Regex("\\[\\[(.*?)\\]\\]")
private val wikilinkRegex = Regex("\\[\\[((?:(?!\\[\\[|\\]\\]|\\r|\\n|\\|)[^\\r\\n|])*)\\]\\]")

private fun isReferenceLine(line: String): Boolean {
    if (!referenceRegex.containsMatchIn(line)) return false
    val rest = referenceRegex.replace(line, "")
    return rest.all { it.isWhitespace() || it == ',' || it == ';' || it == '·' || it == '|' }
}

private fun splitTopicWords(content: String): String =
    content
        .split('\n')
        .filterNot(::isReferenceLine)
        .joinToString("\n")
        .replace(Regex("\\n{3,}"), "\n\n")
        .trim()

/**
 * The reader-facing words of a note: lines that hold only `[[Topic]]`
 * references are dropped (the card shows those as chips), inline references
 * keep their name without brackets, and runs of spaces collapse.
 */
fun plainNoteText(content: String?): String {
    val words = splitTopicWords(content.orEmpty())
    val plain =
        wikilinkRegex.replace(words) { match ->
            val name = match.groupValues[1].trim()
            if (isValidTopicName(name)) name else match.value
        }
    return plain
        .replace(Regex("[ \\t]{2,}"), " ")
        .replace(Regex("[ \\t]+\\n"), "\n")
        .trim()
}

private fun isValidTopicName(name: String): Boolean {
    val text = name.trim()
    return text.length in 1..200 &&
        !text.contains("[[") &&
        !text.contains("]]") &&
        !text.startsWith("[") &&
        !text.endsWith("]") &&
        !text.contains('|') &&
        !text.contains('\n') &&
        !text.contains('\r')
}
