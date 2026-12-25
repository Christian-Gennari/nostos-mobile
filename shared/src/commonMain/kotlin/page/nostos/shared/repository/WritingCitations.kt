package page.nostos.shared.repository

/**
 * One `nostos:cite/` address: [bookId] is the cited book, [noteId] the source
 * note it was written from, [page] an optional page and [role] one of
 * `quote`, `note`, `reference` or `bib`.
 */
data class WritingCitation(
    val bookId: String,
    val page: Int? = null,
    val role: String? = null,
    val noteId: String? = null,
    /** The original href, after HTML entity decoding. */
    val href: String,
)

/**
 * Reads the `nostos:cite/<book>?p=..&as=..&src=<note>` links a document
 * carries, matching the server's `WritingCitationIndex`: Markdown links and
 * TipTap HTML anchors, never links inside code, never a bibliography entry
 * or a missing source note.
 */
object WritingCitations {
    const val SCHEME = "nostos:cite/"

    private val idRegex = Regex("^[A-Za-z0-9_-]{1,64}$")
    private val uuidRegex =
        Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")
    private val markdownLinkRegex = Regex("\\[((?:\\\\.|[^\\\\\\]])*)\\]\\((nostos:cite/[^)\\s]+)\\)")
    private val fencedCodeRegex = Regex("(?m)^[ \\t]{0,3}(```|~~~)[\\s\\S]*?(^[ \\t]{0,3}\\1|\\z)")
    private val inlineCodeRegex = Regex("`[^`\\n]*`")
    private val htmlAnchorRegex = Regex("(?is)<a\\b[^>]*?\\bhref\\s*=\\s*(\"([^\"]*)\"|'([^']*)'|([^\\s>]+))[^>]*>")
    private val htmlCodeRegex = Regex("(?is)<(pre|code)\\b[^>]*>.*?</\\1\\s*>")

    /**
     * Parses one href, or returns null for anything that is not a valid
     * `nostos:cite/` address. Mirrors the server's tolerant parser.
     */
    fun parseHref(href: String?): WritingCitation? {
        val value = decodeEntities(href.orEmpty()).trim()
        if (!value.startsWith(SCHEME, ignoreCase = false)) return null
        val rest = value.substring(SCHEME.length)
        val queryAt = rest.indexOf('?')
        val path = if (queryAt < 0) rest else rest.substring(0, queryAt)
        val query = if (queryAt < 0) "" else rest.substring(queryAt + 1)
        val book = cleanId(path) ?: return null
        val parameters = linkedMapOf<String, String>()
        for (pair in query.replace("&amp;", "&").split('&')) {
            if (pair.isEmpty()) continue
            val equals = pair.indexOf('=')
            val key = decodeQueryValue(if (equals < 0) pair else pair.substring(0, equals))
            val raw = if (equals < 0) "" else pair.substring(equals + 1)
            if (key !in parameters) parameters[key] = raw
        }
        val page = parameters["p"]?.let { decodeQueryValue(it) }?.toIntOrNull()?.takeIf { it > 0 }
        val role =
            parameters["as"]?.let { decodeQueryValue(it) }?.takeIf {
                it == "quote" || it == "note" || it == "reference" || it == "bib"
            }
        val src = parameters["src"]?.let { cleanId(decodeQueryValue(it)) }
        return WritingCitation(
            bookId = book,
            page = page,
            role = role,
            noteId = src,
            href = value,
        )
    }

    /** Every live citation in [content], in order, from Markdown or HTML. */
    fun citations(content: String?): List<WritingCitation> {
        val text = content.orEmpty()
        if (!text.contains(SCHEME)) return emptyList()
        val result = mutableListOf<WritingCitation>()
        val prose = inlineCodeRegex.replace(fencedCodeRegex.replace(text, ""), "")
        for (match in markdownLinkRegex.findAll(prose)) {
            parseHref(match.groupValues[2])?.let(result::add)
        }
        val htmlProse = htmlCodeRegex.replace(text, "")
        for (anchor in htmlAnchorRegex.findAll(htmlProse)) {
            val href = anchor.groupValues[2].ifEmpty { anchor.groupValues[3].ifEmpty { anchor.groupValues[4] } }
            parseHref(href)?.let(result::add)
        }
        // A Markdown link inside HTML prose was already seen; dedupe exact hrefs in order.
        return result.distinctBy { it.href }
    }

    /**
     * The notes [content] cites, once each, lowercased canonical ids. A
     * citation with no `src`, a bibliography entry and a non-UUID source are
     * skipped, as on the server.
     */
    fun citedNoteIds(content: String?): Set<String> {
        val ids = linkedSetOf<String>()
        for (citation in citations(content)) {
            if (citation.role == "bib") continue
            val src = citation.noteId ?: continue
            if (!uuidRegex.matches(src)) continue
            ids += src.lowercase()
        }
        return ids
    }

    /** All `href` values of HTML anchors in [content], decoded, for the native renderer. */
    fun htmlHref(href: String?): String = decodeEntities(href.orEmpty()).trim()

    private fun cleanId(value: String?): String? {
        val id = value.orEmpty().trim()
        return if (idRegex.matches(id)) id else null
    }

    private fun decodeQueryValue(value: String): String = decodePercent(value.replace('+', ' '))

    private fun decodePercent(value: String): String {
        if ('%' !in value) return value
        val bytes = mutableListOf<Byte>()
        var index = 0
        while (index < value.length) {
            val ch = value[index]
            if (ch == '%' && index + 2 < value.length) {
                val byte = value.substring(index + 1, index + 3).toIntOrNull(16)
                if (byte != null) {
                    bytes += byte.toByte()
                    index += 3
                    continue
                }
            }
            val encoded = ch.toString().encodeToByteArray()
            bytes += encoded.asList()
            index += 1
        }
        return bytes.toByteArray().decodeToString()
    }

    private fun decodeEntities(value: String): String {
        if ('&' !in value) return value
        return entityRegex.replace(value) { match ->
            when (match.groupValues[1].lowercase()) {
                "amp" -> {
                    "&"
                }

                "lt" -> {
                    "<"
                }

                "gt" -> {
                    ">"
                }

                "quot" -> {
                    "\""
                }

                "apos", "#39" -> {
                    "'"
                }

                "nbsp" -> {
                    " "
                }

                else -> {
                    val body = match.groupValues[1]
                    val code =
                        when {
                            body.startsWith("#x", ignoreCase = true) -> body.substring(2).toIntOrNull(16)
                            body.startsWith("#") -> body.substring(1).toIntOrNull()
                            else -> null
                        }
                    if (code != null && code in 1..0x10FFFF && code !in 0xD800..0xDFFF) {
                        codePointText(code)
                    } else {
                        match.value
                    }
                }
            }
        }
    }

    private fun codePointText(code: Int): String =
        if (code <= 0xFFFF) {
            code.toChar().toString()
        } else {
            val offset = code - 0x10000
            charArrayOf((0xD800 + (offset shr 10)).toChar(), (0xDC00 + (offset and 0x3FF)).toChar()).concatToString()
        }

    private val entityRegex = Regex("&(#x[0-9a-fA-F]+|#[0-9]+|[a-zA-Z][a-zA-Z0-9]+);")
}
