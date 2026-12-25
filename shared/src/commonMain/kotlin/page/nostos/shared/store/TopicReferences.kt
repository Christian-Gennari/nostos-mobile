package page.nostos.shared.store

/**
 * The text rules for `[[Topic]]` references in a note body, ported from the
 * server's `TopicReferences` so local rename, merge and delete rewrite notes
 * exactly as the server does.
 *
 * A reference is `[[name]]` with a valid name on one line. Anything else
 * (`[[` with no close, `[[]]`, `[[a|b]]`) is plain text. Names compare trimmed
 * and case-insensitively.
 */
internal object TopicReferences {
    private val referenceRegex = Regex("\\[\\[((?:(?!\\[\\[|\\]\\])[^\\r\\n|])*)\\]\\]")

    /** The references in [text]: candidates whose name is valid. */
    private fun matches(text: String): List<MatchResult> =
        referenceRegex.findAll(text).filter { isValidTopicName(it.groupValues[1]) }.toList()

    private fun replaceReferences(
        text: String,
        evaluator: (MatchResult) -> String,
    ): String =
        referenceRegex.replace(text) { match ->
            if (isValidTopicName(match.groupValues[1])) evaluator(match) else match.value
        }

    /** The topic names [content] declares, trimmed and distinct ignoring case. */
    fun names(content: String?): List<String> {
        val seen = mutableSetOf<String>()
        val result = mutableListOf<String>()
        for (match in matches(content.orEmpty())) {
            val name = match.groupValues[1].trim()
            if (name.isEmpty()) continue
            if (seen.add(name.lowercase())) result += name
        }
        return result
    }

    fun declares(
        content: String?,
        name: String,
    ): Boolean {
        val topic = name.trim()
        return matches(content.orEmpty()).any { isReferenceTo(it, topic) }
    }

    /** [text] with every valid `[[Name]]` replaced by its name, leaving the rest typed. */
    fun asPlainWords(text: String?): String? {
        if (text.isNullOrEmpty() || !text.contains("[[")) return text
        return replaceReferences(text) { it.groupValues[1].trim() }
    }

    /** [content] with its references to [oldName] pointing at [newName]. */
    fun rename(
        content: String?,
        oldName: String,
        newName: String,
    ): String {
        val body = content.orEmpty()
        val target = newName.trim()
        if (oldName.trim() == target) return body
        return rewrite(body, oldName, target)
    }

    /**
     * [content] without its references to [name]. A line holding only
     * references loses the reference (and the line, when nothing is left on
     * it); a reference in prose becomes its plain words.
     */
    fun remove(
        content: String?,
        name: String,
    ): String = rewrite(content.orEmpty(), name, replacement = null)

    /** Whether a line holds only references and the separators linking writes. */
    fun isReferenceLine(line: String): Boolean {
        if (matches(line).isEmpty()) return false
        val rest = replaceReferences(line) { "" }
        return rest.all { c -> c.isWhitespace() || c == ',' || c == ';' || c == '·' || c == '|' }
    }

    private fun rewrite(
        content: String,
        name: String,
        replacement: String?,
    ): String {
        val topic = name.trim()
        if (topic.isEmpty() || !declares(content, topic)) return content
        // A merge into a topic the note already declares must not leave the
        // same reference twice on a line of references.
        val dropOnReferenceLine =
            replacement == null ||
                (!topic.equals(replacement, ignoreCase = true) && declares(content, replacement))
        val inProse: (String) -> String =
            if (replacement == null) {
                { inner -> inner.trim() }
            } else {
                { _ -> "[[$replacement]]" }
            }
        val lines = content.split('\n').map { it as String? }.toMutableList()
        for (index in lines.indices) {
            val line = lines[index] ?: continue
            if (matches(line).none { isReferenceTo(it, topic) }) continue
            if (!isReferenceLine(line)) {
                lines[index] = replaceMatching(line, topic, inProse)
                continue
            }
            val rewritten =
                if (dropOnReferenceLine) {
                    removeFromReferenceLine(line, topic)
                } else {
                    replaceMatching(line, topic, inProse)
                }
            lines[index] = if (rewritten.isBlank()) null else rewritten
        }
        return joinWithoutRemovedLines(lines)
    }

    private fun isReferenceTo(
        reference: MatchResult,
        topic: String,
    ): Boolean = reference.groupValues[1].trim().equals(topic, ignoreCase = true)

    private fun replaceMatching(
        line: String,
        topic: String,
        replace: (String) -> String,
    ): String = replaceReferences(line) { match -> if (isReferenceTo(match, topic)) replace(match.groupValues[1]) else match.value }

    /**
     * Drops the matching references from a line of references, with the
     * separator that followed each, keeping the others and their spacing.
     */
    private fun removeFromReferenceLine(
        line: String,
        topic: String,
    ): String {
        val found = matches(line)

        data class Token(
            val value: String,
            val separator: String,
            val drop: Boolean,
        )
        val tokens =
            found.mapIndexed { index, match ->
                val end = match.range.last + 1
                val next = if (index + 1 < found.size) found[index + 1].range.first else line.length
                Token(
                    value = match.value,
                    separator = line.substring(end, next),
                    drop = isReferenceTo(match, topic),
                )
            }
        val kept = tokens.filter { !it.drop }
        if (kept.isEmpty()) return ""
        val builder = StringBuilder(line.substring(0, found.first().range.first))
        val lastSeparator = tokens.last().separator
        for (index in kept.indices) {
            val token = kept[index]
            builder.append(token.value)
            // The last kept reference ends the line the way the line ended.
            if (index == kept.lastIndex) {
                builder.append(lastSeparator.substring(lastSeparator.trimEnd().length))
            } else {
                builder.append(token.separator)
            }
        }
        return builder.toString()
    }

    /**
     * Rejoins the lines that remain. A removed line takes one neighbouring
     * blank line with it, so appending and then removing gives back the text.
     */
    private fun joinWithoutRemovedLines(lines: List<String?>): String {
        val result = mutableListOf<String>()
        for (index in lines.indices) {
            val kept = lines[index]
            if (kept == null) {
                val next = nextKept(lines, index)
                val nextIsBlankOrEnd = next == null || next.isBlank()
                if (result.isNotEmpty() && result.last().isBlank() && nextIsBlankOrEnd) {
                    result.removeAt(result.lastIndex)
                }
                continue
            }
            if (result.isEmpty() && kept.isBlank() && index > 0 && lines[index - 1] == null) continue
            result += kept
        }
        while (result.isNotEmpty() && result.last().isBlank() && lines.last() == null) {
            result.removeAt(result.lastIndex)
        }
        return result.joinToString("\n")
    }

    private fun nextKept(
        lines: List<String?>,
        index: Int,
    ): String? {
        for (j in index + 1 until lines.size) {
            val line = lines[j] ?: continue
            return line
        }
        return null
    }
}
