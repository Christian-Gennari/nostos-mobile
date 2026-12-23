package page.nostos.app.ui.util

/** Tokens that the local search looks for (letters and digits), as in `buildFtsQuery`. */
fun searchTokens(query: String): List<String> =
    Regex("[\\p{L}\\p{N}]+")
        .findAll(query)
        .map { it.value.lowercase() }
        .distinct()
        .take(12)
        .toList()

/**
 * Character ranges of words in [text] that start with any token of [query].
 * The words stay whole, so a Swedish prefix marks the whole matched word.
 */
fun matchedWordRanges(
    text: String,
    query: String,
): List<IntRange> {
    val tokens = searchTokens(query)
    if (tokens.isEmpty() || text.isEmpty()) return emptyList()
    val ranges = mutableListOf<IntRange>()
    for (match in Regex("[\\p{L}\\p{N}]+").findAll(text)) {
        val word = match.value.lowercase()
        if (tokens.any { word.startsWith(it) }) {
            ranges += match.range
        }
    }
    return ranges
}
