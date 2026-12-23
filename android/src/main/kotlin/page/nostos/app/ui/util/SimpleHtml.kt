package page.nostos.app.ui.util

/**
 * Renders simple book description HTML as plain text: no tags, no scripts and
 * no styling survive. Only the words and paragraph breaks remain.
 */
fun simpleHtmlToText(html: String?): String {
    if (html.isNullOrBlank()) return ""
    var text = html.replace("\r\n", "\n").replace('\r', '\n')
    text = Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL).replace(text, "")
    text = Regex("<(script|style)\\b[^>]*>.*?</\\1\\s*>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)).replace(text, "")
    text = Regex("<br\\s*/?>", RegexOption.IGNORE_CASE).replace(text, "\n")
    text =
        Regex(
            "</?(p|div|section|article|header|footer|h[1-6]|blockquote|pre|table|tr|ul|ol|dl|figure|figcaption)\\b[^>]*>",
            RegexOption.IGNORE_CASE,
        ).replace(text, "\n")
    text = Regex("<li\\b[^>]*>", RegexOption.IGNORE_CASE).replace(text, "\n• ")
    text = Regex("</li\\s*>", RegexOption.IGNORE_CASE).replace(text, "")
    text = Regex("<hr\\b[^>]*>", RegexOption.IGNORE_CASE).replace(text, "\n")
    text = Regex("<[^>]*>").replace(text, "")
    text = decodeEntities(text)
    text = text.replace('\u00A0', ' ').replace("\u200B", "")
    val lines =
        text
            .split('\n')
            .map { line -> line.replace(Regex("[ \\t\\u000C]+"), " ").trim() }
    val builder = StringBuilder()
    var blank = 0
    for (line in lines) {
        if (line.isEmpty()) {
            blank += 1
            continue
        }
        if (builder.isNotEmpty()) {
            builder.append(if (blank > 0) "\n\n" else "\n")
        }
        builder.append(line)
        blank = 0
    }
    return builder.toString().trim()
}

private val namedEntities =
    mapOf(
        "amp" to "&",
        "lt" to "<",
        "gt" to ">",
        "quot" to "\"",
        "apos" to "'",
        "nbsp" to " ",
        "ndash" to "–",
        "mdash" to "—",
        "hellip" to "…",
        "lsquo" to "‘",
        "rsquo" to "’",
        "ldquo" to "“",
        "rdquo" to "”",
        "copy" to "©",
        "reg" to "®",
        "trade" to "™",
        "eacute" to "é",
        "egrave" to "è",
        "aring" to "å",
        "auml" to "ä",
        "ouml" to "ö",
    )

private fun decodeEntities(input: String): String =
    Regex("&(#x[0-9a-fA-F]+|#[0-9]+|[a-zA-Z][a-zA-Z0-9]+);").replace(input) { match ->
        val body = match.groupValues[1]
        when {
            body.startsWith("#x", ignoreCase = true) -> {
                body.substring(2).toIntOrNull(16)?.let { code -> codePointText(code) } ?: match.value
            }

            body.startsWith("#") -> {
                body.substring(1).toIntOrNull()?.let { code -> codePointText(code) } ?: match.value
            }

            else -> {
                namedEntities[body.lowercase()] ?: match.value
            }
        }
    }

private fun codePointText(code: Int): String =
    if (code in 1..0x10FFFF && code !in 0xD800..0xDFFF) {
        String(Character.toChars(code))
    } else {
        ""
    }
