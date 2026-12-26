package page.nostos.app.ui.util

import page.nostos.shared.repository.WritingCitations

/** One inline run of a document paragraph, with its display styles and optional link. */
data class DocumentInline(
    val text: String,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strike: Boolean = false,
    val code: Boolean = false,
    val link: String? = null,
)

/** One table row; [header] marks a heading row and each cell holds blocks. */
data class DocumentTableRow(
    val header: Boolean,
    val cells: List<List<DocumentBlock>>,
)

/** A sanitised block of a Studio document: Markdown or TipTap HTML is read into these. */
sealed interface DocumentBlock {
    data class Heading(
        val level: Int,
        val content: List<DocumentInline>,
    ) : DocumentBlock

    data class Paragraph(
        val content: List<DocumentInline>,
    ) : DocumentBlock

    data class Quote(
        val blocks: List<DocumentBlock>,
    ) : DocumentBlock

    data class ListBlock(
        val ordered: Boolean,
        val start: Int,
        val items: List<List<DocumentBlock>>,
    ) : DocumentBlock

    data class Code(
        val text: String,
    ) : DocumentBlock

    data class Table(
        val rows: List<DocumentTableRow>,
    ) : DocumentBlock

    data class Image(
        val src: String,
        val alt: String,
    ) : DocumentBlock

    data object Rule : DocumentBlock
}

/**
 * Reads a document body into safe blocks for the native reading page. The
 * Studio stores Markdown, while older or pasted content may be TipTap HTML;
 * both arrive here. Scripts, styles, event attributes and unsafe link or
 * image schemes never survive parsing.
 */
fun parseDocument(content: String?): List<DocumentBlock> {
    val text =
        content
            ?.replace("\r\n", "\n")
            ?.replace('\r', '\n')
            ?.trim()
            .orEmpty()
    if (text.isEmpty()) return emptyList()
    return if (looksLikeHtml(text)) parseDocumentHtml(text) else parseDocumentMarkdown(text)
}

internal fun looksLikeHtml(text: String): Boolean {
    val trimmed = text.trimStart()
    if (!trimmed.startsWith("<")) return false
    return htmlStartTagRegex.containsMatchIn(trimmed)
}

private val htmlStartTagRegex =
    Regex(
        "(?is)<(?:p|div|h[1-6]|ul|ol|li|blockquote|pre|table|thead|tbody|tr|td|th|figure|img|hr|br|a|strong|em|em|code|span)\\b",
    )

internal fun sanitizeDocumentHref(raw: String?): String? {
    val href = decodeHtmlEntities(raw.orEmpty()).trim()
    if (href.isEmpty() || href.any { it.isWhitespace() }) return null
    val lower = href.lowercase()
    return when {
        WritingCitations.parseHref(href) != null -> href
        lower.startsWith("https://") || lower.startsWith("http://") || lower.startsWith("mailto:") -> href
        else -> null
    }
}

internal fun sanitizeDocumentImageSrc(raw: String?): String? {
    val src = decodeHtmlEntities(raw.orEmpty()).trim()
    if (src.isEmpty() || src.any { it.isWhitespace() }) return null
    val lower = src.lowercase()
    return when {
        lower.startsWith("https://") || lower.startsWith("http://") -> src
        dataImageRegex.matches(src) -> src
        else -> null
    }
}

private val dataImageRegex =
    Regex("^data:image/(?:png|jpeg|jpg|gif|webp);base64,[A-Za-z0-9+/=]+$", RegexOption.IGNORE_CASE)

// ---- HTML ---------------------------------------------------------------

private sealed interface HtmlToken {
    data class Text(
        val text: String,
    ) : HtmlToken

    data class Start(
        val name: String,
        val attrs: Map<String, String>,
        val selfClosing: Boolean,
    ) : HtmlToken

    data class End(
        val name: String,
    ) : HtmlToken
}

private class HtmlNode(
    val tag: String,
    val attrs: Map<String, String> = emptyMap(),
) {
    val children = mutableListOf<Any>()
}

private const val MAX_NESTING_DEPTH = 64

private val htmlVoidTags = setOf("br", "img", "hr", "input", "meta", "link", "col", "area", "base", "source", "wbr")
private val htmlDropContentTags =
    setOf("script", "style", "iframe", "object", "embed", "svg", "math", "template", "noscript", "title", "head")
private val htmlInlineTags =
    setOf(
        "a",
        "abbr",
        "b",
        "bdi",
        "bdo",
        "cite",
        "code",
        "data",
        "del",
        "dfn",
        "em",
        "i",
        "ins",
        "kbd",
        "label",
        "mark",
        "q",
        "s",
        "samp",
        "small",
        "span",
        "strike",
        "strong",
        "sub",
        "sup",
        "time",
        "u",
        "var",
    )
private val htmlHeadingTags = mapOf("h1" to 1, "h2" to 2, "h3" to 3, "h4" to 4, "h5" to 5, "h6" to 6)
private val htmlContainerTags =
    setOf(
        "div",
        "section",
        "article",
        "header",
        "footer",
        "main",
        "aside",
        "body",
        "html",
        "figure",
        "figcaption",
        "center",
        "li",
        "dl",
        "dt",
        "dd",
    )

private fun parseDocumentHtml(html: String): List<DocumentBlock> {
    val root = HtmlNode("#root")
    val stack = ArrayDeque<HtmlNode>()
    stack.addLast(root)
    val tokens = tokenizeHtml(html)
    for (token in tokens) {
        when (token) {
            is HtmlToken.Text -> {
                if (token.text.isNotEmpty()) stack.last().children += token.text
            }

            is HtmlToken.Start -> {
                if (token.name in htmlVoidTags) {
                    if (token.name == "br" || token.name == "img" || token.name == "hr") {
                        stack.last().children += HtmlNode(token.name, token.attrs)
                    }
                    continue
                }
                while (stack.size > 1 && shouldAutoCloseHtml(stack.last().tag, token.name)) {
                    stack.removeLast()
                }
                val node = HtmlNode(token.name, token.attrs)
                stack.last().children += node
                if (!token.selfClosing && stack.size < MAX_NESTING_DEPTH) {
                    stack.addLast(node)
                }
            }

            is HtmlToken.End -> {
                val index = stack.indexOfLast { it.tag == token.name }
                if (index > 0) {
                    while (stack.size - 1 >= index) stack.removeLast()
                }
            }
        }
    }
    return blocksFromHtml(root.children)
}

private fun shouldAutoCloseHtml(
    open: String,
    next: String,
): Boolean =
    when (open) {
        "p" -> next in htmlContainerTags || next in htmlHeadingTags || next in setOf("p", "ul", "ol", "blockquote", "pre", "table", "hr")
        "li" -> next == "li"
        "td", "th" -> next == "td" || next == "th" || next == "tr"
        "tr" -> next == "tr"
        "thead", "tbody", "tfoot" -> next == "tr" || next in setOf("thead", "tbody", "tfoot")
        else -> false
    }

private fun tokenizeHtml(html: String): List<HtmlToken> {
    val tokens = mutableListOf<HtmlToken>()
    var index = 0
    val length = html.length

    fun flushText(
        start: Int,
        end: Int,
    ) {
        if (end > start) tokens += HtmlToken.Text(decodeHtmlEntities(html.substring(start, end)))
    }
    while (index < length) {
        val lt = html.indexOf('<', index)
        if (lt < 0) {
            flushText(index, length)
            break
        }
        if (lt > index) flushText(index, lt)
        if (html.startsWith("<!--", lt)) {
            val close = html.indexOf("-->", lt + 4)
            index = if (close < 0) length else close + 3
            continue
        }
        if (html.startsWith("<!", lt) || html.startsWith("<?", lt)) {
            val close = html.indexOf('>', lt + 2)
            index = if (close < 0) length else close + 1
            continue
        }
        if (lt + 1 >= length) {
            tokens += HtmlToken.Text("<")
            break
        }
        val next = html[lt + 1]
        if (next == '/') {
            val close = html.indexOf('>', lt + 2)
            if (close < 0) {
                tokens += HtmlToken.Text(html.substring(lt))
                break
            }
            val name =
                html
                    .substring(lt + 2, close)
                    .trim()
                    .substringBefore(' ')
                    .lowercase()
            if (name.isNotEmpty()) tokens += HtmlToken.End(name)
            index = close + 1
            continue
        }
        if (!next.isLetter()) {
            tokens += HtmlToken.Text("<")
            index = lt + 1
            continue
        }
        val close = findTagEnd(html, lt + 1)
        if (close < 0) {
            tokens += HtmlToken.Text(html.substring(lt))
            break
        }
        val inside = html.substring(lt + 1, close)
        val selfClosing = inside.trimEnd().endsWith("/")
        val body = inside.trimEnd().removeSuffix("/")
        val nameEnd = body.indexOfFirst { it.isWhitespace() }.let { if (it < 0) body.length else it }
        val name = body.substring(0, nameEnd).lowercase()
        val attrs = parseHtmlAttributes(body.substring(nameEnd))
        val tagEnd = close + 1
        if (name in htmlDropContentTags) {
            val closing = findClosingTag(html, name, tagEnd)
            index = closing
            continue
        }
        tokens += HtmlToken.Start(name, attrs, selfClosing)
        index = tagEnd
    }
    return tokens
}

private fun findTagEnd(
    html: String,
    start: Int,
): Int {
    var quote: Char? = null
    var index = start
    while (index < html.length) {
        val ch = html[index]
        if (quote != null) {
            if (ch == quote) quote = null
        } else if (ch == '"' || ch == '\'') {
            quote = ch
        } else if (ch == '>') {
            return index
        }
        index += 1
    }
    return -1
}

private fun findClosingTag(
    html: String,
    name: String,
    from: Int,
): Int {
    val regex = Regex("(?i)</$name\\s*>")
    val match = regex.find(html, from) ?: return html.length
    return match.range.last + 1
}

private fun parseHtmlAttributes(raw: String): Map<String, String> {
    val attrs = linkedMapOf<String, String>()
    var index = 0
    val length = raw.length
    while (index < length) {
        while (index < length && raw[index].isWhitespace()) index += 1
        if (index >= length) break
        val nameStart = index
        while (index < length && !raw[index].isWhitespace() && raw[index] != '=' && raw[index] != '/') index += 1
        val name = raw.substring(nameStart, index).lowercase()
        if (name.isEmpty()) {
            index += 1
            continue
        }
        while (index < length && raw[index].isWhitespace()) index += 1
        if (index < length && raw[index] == '=') {
            index += 1
            while (index < length && raw[index].isWhitespace()) index += 1
            val value: String
            if (index < length && (raw[index] == '"' || raw[index] == '\'')) {
                val quote = raw[index]
                index += 1
                val valueStart = index
                while (index < length && raw[index] != quote) index += 1
                value = raw.substring(valueStart, index)
                if (index < length) index += 1
            } else {
                val valueStart = index
                while (index < length && !raw[index].isWhitespace() && raw[index] != '>') index += 1
                value = raw.substring(valueStart, index)
            }
            attrs[name] = decodeHtmlEntities(value)
        } else {
            attrs[name] = ""
        }
    }
    return attrs
}

private data class InlineStyle(
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strike: Boolean = false,
    val code: Boolean = false,
)

private fun blocksFromHtml(nodes: List<Any>): List<DocumentBlock> {
    val blocks = mutableListOf<DocumentBlock>()
    val inlineBuffer = mutableListOf<DocumentInline>()

    fun flushInline() {
        val normalized = normalizeInline(inlineBuffer)
        if (normalized.isNotEmpty()) blocks += DocumentBlock.Paragraph(normalized)
        inlineBuffer.clear()
    }
    for (node in nodes) {
        if (node is String) {
            appendHtmlText(inlineBuffer, node, InlineStyle(), null)
            continue
        }
        val element = node as HtmlNode
        val tag = element.tag
        when {
            tag in htmlHeadingTags -> {
                flushInline()
                val runs = inlineRunsFromHtml(element.children, InlineStyle(), null)
                val normalized = normalizeInline(runs)
                if (normalized.isNotEmpty()) blocks += DocumentBlock.Heading(htmlHeadingTags.getValue(tag), normalized)
            }

            tag == "p" -> {
                flushInline()
                blocks += paragraphBlocksFromHtml(element.children)
            }

            tag == "blockquote" -> {
                flushInline()
                val inner = blocksFromHtml(element.children)
                if (inner.isNotEmpty()) blocks += DocumentBlock.Quote(inner)
            }

            tag == "ul" || tag == "ol" -> {
                flushInline()
                val items =
                    element.children
                        .filterIsInstance<HtmlNode>()
                        .filter { it.tag == "li" }
                        .map { li -> blocksFromHtml(li.children) }
                blocks +=
                    DocumentBlock.ListBlock(
                        ordered = tag == "ol",
                        start =
                            element.attrs["start"]
                                ?.trim()
                                ?.toIntOrNull()
                                ?.coerceAtLeast(1) ?: 1,
                        items = items,
                    )
            }

            tag == "pre" -> {
                flushInline()
                blocks += DocumentBlock.Code(rawText(element).trim('\n'))
            }

            tag == "table" -> {
                flushInline()
                val rows = tableRowsFromHtml(element)
                if (rows.isNotEmpty()) blocks += DocumentBlock.Table(rows)
            }

            tag == "hr" -> {
                flushInline()
                blocks += DocumentBlock.Rule
            }

            tag == "img" -> {
                flushInline()
                val src = sanitizeDocumentImageSrc(element.attrs["src"])
                if (src != null) {
                    blocks += DocumentBlock.Image(src, element.attrs["alt"].orEmpty().trim())
                }
            }

            tag == "br" -> {
                inlineBuffer += DocumentInline("\n")
            }

            tag in htmlInlineTags -> {
                inlineBuffer += inlineRunsFromHtml(listOf(element), InlineStyle(), null)
            }

            tag in htmlContainerTags -> {
                flushInline()
                blocks += blocksFromHtml(element.children)
            }

            else -> {
                // Unknown block wrapper: keep its children in order.
                flushInline()
                blocks += blocksFromHtml(element.children)
            }
        }
    }
    flushInline()
    return blocks
}

private fun paragraphBlocksFromHtml(children: List<Any>): List<DocumentBlock> {
    val blocks = mutableListOf<DocumentBlock>()
    val inlineBuffer = mutableListOf<DocumentInline>()

    fun flushInline() {
        val normalized = normalizeInline(inlineBuffer)
        if (normalized.isNotEmpty()) blocks += DocumentBlock.Paragraph(normalized)
        inlineBuffer.clear()
    }
    for (child in children) {
        if (child is HtmlNode && child.tag == "img") {
            flushInline()
            val src = sanitizeDocumentImageSrc(child.attrs["src"])
            if (src != null) {
                blocks += DocumentBlock.Image(src, child.attrs["alt"].orEmpty().trim())
            }
            continue
        }
        if (child is HtmlNode && child.tag in htmlContainerTags) {
            flushInline()
            blocks += blocksFromHtml(child.children)
            continue
        }
        inlineBuffer += inlineRunsFromHtml(listOf(child), InlineStyle(), null)
    }
    flushInline()
    return blocks
}

private fun inlineRunsFromHtml(
    nodes: List<Any>,
    style: InlineStyle,
    link: String?,
): List<DocumentInline> {
    val result = mutableListOf<DocumentInline>()
    for (node in nodes) {
        if (node is String) {
            appendHtmlText(result, node, style, link)
            continue
        }
        val element = node as HtmlNode
        when (element.tag) {
            "br" -> {
                result += DocumentInline("\n", style.bold, style.italic, style.underline, style.strike, style.code, link)
            }

            "img" -> {
                val alt = element.attrs["alt"].orEmpty().trim()
                if (alt.isNotEmpty()) {
                    result += DocumentInline(alt, style.bold, style.italic, style.underline, style.strike, style.code, link)
                }
            }

            "a" -> {
                val href = sanitizeDocumentHref(element.attrs["href"]) ?: link
                result += inlineRunsFromHtml(element.children, style, href)
            }

            "strong", "b" -> {
                result += inlineRunsFromHtml(element.children, style.copy(bold = true), link)
            }

            "em", "i" -> {
                result += inlineRunsFromHtml(element.children, style.copy(italic = true), link)
            }

            "u", "ins" -> {
                result += inlineRunsFromHtml(element.children, style.copy(underline = true), link)
            }

            "s", "strike", "del" -> {
                result += inlineRunsFromHtml(element.children, style.copy(strike = true), link)
            }

            "code", "kbd", "samp" -> {
                result += inlineRunsFromHtml(element.children, style.copy(code = true), link)
            }

            else -> {
                result += inlineRunsFromHtml(element.children, style, link)
            }
        }
    }
    return result
}

private fun appendHtmlText(
    out: MutableList<DocumentInline>,
    raw: String,
    style: InlineStyle,
    link: String?,
) {
    if (raw.isEmpty()) return
    val text =
        if (style.code) {
            raw.replace(Regex("\\s+"), " ")
        } else {
            raw.replace(Regex("[\\t\\n\\r\\u000C ]+"), " ").replace('\u00A0', ' ')
        }
    if (text.isEmpty()) return
    out += DocumentInline(text, style.bold, style.italic, style.underline, style.strike, style.code, link)
}

private fun rawText(node: HtmlNode): String =
    buildString {
        for (child in node.children) {
            if (child is String) {
                append(child)
            } else {
                val element = child as HtmlNode
                if (element.tag == "br") append('\n') else append(rawText(element))
            }
        }
    }

private fun tableRowsFromHtml(table: HtmlNode): List<DocumentTableRow> {
    val rows = mutableListOf<DocumentTableRow>()

    fun collect(
        node: HtmlNode,
        inHeader: Boolean,
    ) {
        for (child in node.children.filterIsInstance<HtmlNode>()) {
            when (child.tag) {
                "thead" -> {
                    collect(child, true)
                }

                "tbody", "tfoot" -> {
                    collect(child, inHeader)
                }

                "tr" -> {
                    val cells =
                        child.children
                            .filterIsInstance<HtmlNode>()
                            .filter { it.tag == "td" || it.tag == "th" }
                    if (cells.isEmpty()) continue
                    val header = inHeader || cells.all { it.tag == "th" }
                    rows +=
                        DocumentTableRow(
                            header = header,
                            cells = cells.map { cell -> blocksFromHtml(cell.children) },
                        )
                }
            }
        }
    }
    collect(table, false)
    return rows
}

// ---- Markdown -----------------------------------------------------------

private val markdownHeadingRegex = Regex("^\\s{0,3}(#{1,6})\\s+(.*?)\\s*#*\\s*$")
private val markdownFenceRegex = Regex("^\\s{0,3}(```+|~~~+)(.*)$")
private val markdownQuoteRegex = Regex("^\\s{0,3}>\\s?(.*)$")
private val markdownItemRegex = Regex("^(\\s*)([-+*]|\\d+[.)])\\s+(.*)$")
private val markdownImageLineRegex = Regex("^\\s*!\\[([^\\]]*)\\]\\(([^)\\s]+)(?:\\s+\"[^\"]*\")?\\)\\s*$")

private fun isMarkdownRule(line: String): Boolean {
    var index = 0
    while (index < line.length && index < 3 && line[index].isWhitespace()) index += 1
    if (index >= line.length) return false
    val marker = line[index]
    if (marker != '-' && marker != '*' && marker != '_') return false
    var count = 0
    while (index < line.length) {
        val ch = line[index]
        when {
            ch == marker -> count += 1
            ch.isWhitespace() -> Unit
            else -> return false
        }
        index += 1
    }
    return count >= 3
}

private fun isMarkdownTableDelimiter(line: String): Boolean {
    val trimmed = line.trim()
    if (trimmed.isEmpty()) return false
    val inner = trimmed.removePrefix("|").removeSuffix("|")
    if (inner.isEmpty()) return false
    return inner.split('|').all { rawCell ->
        val cell = rawCell.trim()
        val body = cell.removePrefix(":").removeSuffix(":")
        body.length >= 2 && body.all { it == '-' }
    }
}

private fun parseDocumentMarkdown(markdown: String): List<DocumentBlock> =
    parseMarkdownBlocks(markdown.replace("\r\n", "\n").replace('\r', '\n').split('\n'))

private fun parseMarkdownBlocks(
    lines: List<String>,
    depth: Int = 0,
): List<DocumentBlock> {
    if (depth >= MAX_NESTING_DEPTH) {
        val joined = joinMarkdownParagraph(lines.map { it.trim() }.filter { it.isNotEmpty() })
        val inline = normalizeInline(parseMarkdownInline(joined))
        return if (inline.isEmpty()) emptyList() else listOf(DocumentBlock.Paragraph(inline))
    }
    val blocks = mutableListOf<DocumentBlock>()
    var index = 0
    while (index < lines.size) {
        val line = lines[index]
        val trimmed = line.trim()
        if (trimmed.isEmpty()) {
            index += 1
            continue
        }
        val fence = markdownFenceRegex.matchEntire(line)
        if (fence != null) {
            val marker = fence.groupValues[1]
            val codeLines = mutableListOf<String>()
            index += 1
            while (index < lines.size) {
                val closing = markdownFenceRegex.matchEntire(lines[index])?.groupValues?.get(1)
                if (closing != null && closing.first() == marker.first() && closing.length >= marker.length) {
                    index += 1
                    break
                }
                codeLines += lines[index]
                index += 1
            }
            blocks += DocumentBlock.Code(codeLines.joinToString("\n"))
            continue
        }
        val heading = markdownHeadingRegex.matchEntire(line)
        if (heading != null) {
            blocks +=
                DocumentBlock.Heading(
                    level = heading.groupValues[1].length,
                    content = normalizeInline(parseMarkdownInline(heading.groupValues[2])),
                )
            index += 1
            continue
        }
        if (isMarkdownRule(line)) {
            blocks += DocumentBlock.Rule
            index += 1
            continue
        }
        if (markdownQuoteRegex.matches(line)) {
            val quoteLines = mutableListOf<String>()
            while (index < lines.size) {
                val match = markdownQuoteRegex.matchEntire(lines[index])
                if (match != null) {
                    quoteLines += match.groupValues[1]
                    index += 1
                } else if (lines[index].trim().isEmpty() && index + 1 < lines.size && markdownQuoteRegex.matches(lines[index + 1])) {
                    quoteLines += ""
                    index += 1
                } else {
                    break
                }
            }
            val inner = parseMarkdownBlocks(quoteLines, depth + 1)
            if (inner.isNotEmpty()) blocks += DocumentBlock.Quote(inner)
            continue
        }
        val listStart = markdownItemRegex.matchEntire(line)
        if (listStart != null) {
            val parsed = parseMarkdownList(lines, index, depth)
            blocks += parsed.first
            index = parsed.second
            continue
        }
        if (isMarkdownTableStart(lines, index)) {
            val parsed = parseMarkdownTable(lines, index)
            blocks += parsed.first
            index = parsed.second
            continue
        }
        val image = markdownImageLineRegex.matchEntire(line)
        if (image != null) {
            val src = sanitizeDocumentImageSrc(image.groupValues[2])
            if (src != null) {
                blocks += DocumentBlock.Image(src, image.groupValues[1].trim())
                index += 1
                continue
            }
        }
        // Paragraph until a blank line or the start of another block.
        val paragraph = mutableListOf<String>()
        while (index < lines.size) {
            val current = lines[index]
            val currentTrimmed = current.trim()
            if (currentTrimmed.isEmpty()) break
            if (paragraph.isNotEmpty() && startsMarkdownBlock(lines, index)) break
            paragraph += current.trim()
            index += 1
        }
        val joined = joinMarkdownParagraph(paragraph)
        val inline = normalizeInline(parseMarkdownInline(joined))
        if (inline.isNotEmpty()) blocks += DocumentBlock.Paragraph(inline)
    }
    return blocks
}

private fun startsMarkdownBlock(
    lines: List<String>,
    index: Int,
): Boolean {
    val line = lines[index]
    val trimmed = line.trim()
    if (trimmed.isEmpty()) return true
    if (markdownFenceRegex.matches(line)) return true
    if (markdownHeadingRegex.matches(line)) return true
    if (isMarkdownRule(line)) return true
    if (markdownQuoteRegex.matches(line)) return true
    if (markdownItemRegex.matches(line)) return true
    if (markdownImageLineRegex.matches(line) &&
        sanitizeDocumentImageSrc(markdownImageLineRegex.matchEntire(line)?.groupValues?.get(2)) != null
    ) {
        return true
    }
    return isMarkdownTableStart(lines, index)
}

private fun joinMarkdownParagraph(lines: List<String>): String =
    buildString {
        lines.forEachIndexed { position, raw ->
            val hardBreak = raw.endsWith("  ")
            if (position > 0) append(if (lines[position - 1].endsWith("  ")) "\n" else " ")
            append(raw.trim())
            if (hardBreak && position == lines.lastIndex) append('\n')
        }
    }

private fun parseMarkdownList(
    lines: List<String>,
    start: Int,
    depth: Int = 0,
): Pair<DocumentBlock, Int> {
    val first = markdownItemRegex.matchEntire(lines[start]) ?: return DocumentBlock.Paragraph(emptyList<DocumentInline>()) to start + 1
    val baseIndent = first.groupValues[1].length
    val ordered = first.groupValues[2].first().isDigit()
    val startNumber = if (ordered) first.groupValues[2].dropLast(1).toIntOrNull() ?: 1 else 1
    val items = mutableListOf<MutableList<String>>()
    var index = start
    while (index < lines.size) {
        val line = lines[index]
        val match = markdownItemRegex.matchEntire(line)
        if (match != null) {
            val indent = match.groupValues[1].length
            val marker = match.groupValues[2].first().isDigit()
            if (indent == baseIndent && marker == ordered) {
                items += mutableListOf(match.groupValues[3])
                index += 1
                continue
            }
            if (indent > baseIndent && items.isNotEmpty()) {
                val strip = (baseIndent + 2).coerceAtMost(indent)
                items.last() += line.drop(strip)
                index += 1
                continue
            }
            if (indent < baseIndent || (indent == baseIndent && marker != ordered)) break
        }
        if (line.trim().isEmpty()) {
            // A blank line continues the list only when an indented or list line follows.
            var look = index + 1
            while (look < lines.size && lines[look].trim().isEmpty()) look += 1
            if (look < lines.size && items.isNotEmpty()) {
                val next = lines[look]
                val nextMatch = markdownItemRegex.matchEntire(next)
                val nextIndent = nextMatch?.groupValues?.get(1)?.length ?: next.indexOfFirst { !it.isWhitespace() }
                if (nextIndent > baseIndent || (nextMatch != null && nextIndent == baseIndent)) {
                    items.last() += ""
                    index += 1
                    continue
                }
            }
            if (look >= lines.size) {
                index = look
                break
            }
            break
        }
        val indent = line.indexOfFirst { !it.isWhitespace() }
        if (indent > baseIndent && items.isNotEmpty()) {
            val strip = (baseIndent + 2).coerceAtMost(indent)
            items.last() += line.drop(strip)
            index += 1
            continue
        }
        break
    }
    val parsedItems = items.map { itemLines -> parseMarkdownBlocks(itemLines, depth + 1) }
    return DocumentBlock.ListBlock(ordered, startNumber, parsedItems) to index
}

private fun isMarkdownTableStart(
    lines: List<String>,
    index: Int,
): Boolean {
    if (index + 1 >= lines.size) return false
    val header = lines[index]
    if ('|' !in header) return false
    val delimiter = lines[index + 1]
    if (!isMarkdownTableDelimiter(delimiter)) return false
    return splitTableRow(header).size == splitTableRow(delimiter).size
}

private fun parseMarkdownTable(
    lines: List<String>,
    start: Int,
): Pair<DocumentBlock, Int> {
    val headerCells = splitTableRow(lines[start])
    val rows = mutableListOf<DocumentTableRow>()
    rows +=
        DocumentTableRow(
            header = true,
            cells = headerCells.map { cell -> listOf(DocumentBlock.Paragraph(normalizeInline(parseMarkdownInline(cell)))) },
        )
    var index = start + 2
    while (index < lines.size) {
        val line = lines[index]
        if (line.trim().isEmpty() || '|' !in line) break
        val cells = splitTableRow(line)
        rows +=
            DocumentTableRow(
                header = false,
                cells = cells.map { cell -> listOf(DocumentBlock.Paragraph(normalizeInline(parseMarkdownInline(cell)))) },
            )
        index += 1
    }
    return DocumentBlock.Table(rows) to index
}

private fun splitTableRow(line: String): List<String> {
    var text = line.trim()
    if (text.startsWith("|")) text = text.substring(1)
    if (text.endsWith("|") && !text.endsWith("\\|")) text = text.dropLast(1)
    val cells = mutableListOf<String>()
    val current = StringBuilder()
    var index = 0
    while (index < text.length) {
        val ch = text[index]
        if (ch == '\\' && index + 1 < text.length && text[index + 1] == '|') {
            current.append('|')
            index += 2
            continue
        }
        if (ch == '|') {
            cells += current.toString().trim()
            current.clear()
            index += 1
            continue
        }
        current.append(ch)
        index += 1
    }
    cells += current.toString().trim()
    return cells
}

private fun parseMarkdownInline(text: String): List<DocumentInline> {
    val out = mutableListOf<DocumentInline>()
    parseMarkdownInlineInto(text, InlineStyle(), null, out)
    return out
}

private fun parseMarkdownInlineInto(
    text: String,
    style: InlineStyle,
    link: String?,
    out: MutableList<DocumentInline>,
    depth: Int = 0,
) {
    if (depth >= MAX_NESTING_DEPTH) {
        if (text.isNotEmpty()) {
            out += DocumentInline(text, style.bold, style.italic, style.underline, style.strike, style.code, link)
        }
        return
    }
    val buffer = StringBuilder()

    fun flushBuffer() {
        if (buffer.isEmpty()) return
        out += DocumentInline(buffer.toString(), style.bold, style.italic, style.underline, style.strike, style.code, link)
        buffer.clear()
    }
    var index = 0
    while (index < text.length) {
        val ch = text[index]
        if (ch == '\\' && index + 1 < text.length) {
            buffer.append(text[index + 1])
            index += 2
            continue
        }
        if (ch == '`') {
            val end = text.indexOf('`', index + 1)
            if (end > index + 1) {
                flushBuffer()
                val code = text.substring(index + 1, end).replace(Regex("\\s+"), " ")
                out += DocumentInline(code, style.bold, style.italic, style.underline, style.strike, true, link)
                index = end + 1
                continue
            }
        }
        if (text.startsWith("![", index)) {
            val closeLabel = findClosingBracket(text, index + 1)
            if (closeLabel > 0 && closeLabel + 1 < text.length && text[closeLabel + 1] == '(') {
                val closeParen = findClosingParen(text, closeLabel + 2)
                if (closeParen > 0) {
                    val alt = text.substring(index + 2, closeLabel)
                    val src = text.substring(closeLabel + 2, closeParen)
                    if (sanitizeDocumentImageSrc(src) != null && alt.isNotEmpty()) buffer.append(alt)
                    index = closeParen + 1
                    continue
                }
            }
        }
        if (ch == '[') {
            val closeLabel = findClosingBracket(text, index)
            if (closeLabel > 0 && closeLabel + 1 < text.length && text[closeLabel + 1] == '(') {
                val closeParen = findClosingParen(text, closeLabel + 2)
                if (closeParen > 0) {
                    flushBuffer()
                    val label = text.substring(index + 1, closeLabel)
                    val href = sanitizeDocumentHref(text.substring(closeLabel + 2, closeParen))
                    if (href != null) {
                        parseMarkdownInlineInto(label, style, href, out, depth + 1)
                    } else {
                        parseMarkdownInlineInto(label, style, link, out, depth + 1)
                    }
                    index = closeParen + 1
                    continue
                }
            }
        }
        if (text.startsWith("**", index) || text.startsWith("__", index)) {
            val marker = text.substring(index, index + 2)
            val end = findClosingMarker(text, marker, index + 2)
            if (end > index + 2) {
                flushBuffer()
                parseMarkdownInlineInto(text.substring(index + 2, end), style.copy(bold = true), link, out, depth + 1)
                index = end + 2
                continue
            }
        }
        if (text.startsWith("~~", index)) {
            val end = findClosingMarker(text, "~~", index + 2)
            if (end > index + 2) {
                flushBuffer()
                parseMarkdownInlineInto(text.substring(index + 2, end), style.copy(strike = true), link, out, depth + 1)
                index = end + 2
                continue
            }
        }
        if (ch == '*' || ch == '_') {
            val previousIsWord = index > 0 && text[index - 1].isLetterOrDigit()
            val nextChar = text.getOrNull(index + 1)
            val validStart =
                nextChar != null && !nextChar.isWhitespace() &&
                    if (ch == '_') !previousIsWord else true
            if (validStart) {
                val end = findClosingSingleMarker(text, ch, index + 1)
                if (end > index + 1) {
                    flushBuffer()
                    parseMarkdownInlineInto(text.substring(index + 1, end), style.copy(italic = true), link, out, depth + 1)
                    index = end + 1
                    continue
                }
            }
        }
        buffer.append(ch)
        index += 1
    }
    flushBuffer()
}

private fun findClosingBracket(
    text: String,
    openIndex: Int,
): Int {
    var depth = 0
    var index = openIndex
    while (index < text.length) {
        val ch = text[index]
        if (ch == '\\') {
            index += 2
            continue
        }
        if (ch == '[') {
            depth += 1
        } else if (ch == ']') {
            depth -= 1
            if (depth == 0) return index
        }
        index += 1
    }
    return -1
}

private fun findClosingParen(
    text: String,
    start: Int,
): Int {
    var depth = 1
    var index = start
    while (index < text.length) {
        val ch = text[index]
        if (ch == '\\') {
            index += 2
            continue
        }
        if (ch == '(') {
            depth += 1
        } else if (ch == ')') {
            depth -= 1
            if (depth == 0) return index
        }
        index += 1
    }
    return -1
}

private fun findClosingMarker(
    text: String,
    marker: String,
    from: Int,
): Int {
    var index = from
    while (index <= text.length - marker.length) {
        if (text[index] == '\\') {
            index += 2
            continue
        }
        if (text.startsWith(marker, index)) return index
        index += 1
    }
    return -1
}

private fun findClosingSingleMarker(
    text: String,
    marker: Char,
    from: Int,
): Int {
    var index = from
    while (index < text.length) {
        val ch = text[index]
        if (ch == '\\') {
            index += 2
            continue
        }
        if (ch == marker) {
            if (marker == '_' && index + 1 < text.length && text[index + 1].isLetterOrDigit()) {
                index += 1
                continue
            }
            if (index > from && !text[index - 1].isWhitespace()) return index
        }
        index += 1
    }
    return -1
}

// ---- Shared text helpers ------------------------------------------------

private fun normalizeInline(runs: List<DocumentInline>): List<DocumentInline> {
    if (runs.isEmpty()) return emptyList()
    val merged = mutableListOf<DocumentInline>()
    for (run in runs) {
        if (run.text.isEmpty()) continue
        val text =
            when {
                run.text == "\n" -> "\n"
                run.code -> run.text.replace('\u00A0', ' ').replace(Regex("\\s+"), " ")
                else -> run.text.replace('\u00A0', ' ').replace(Regex("[\\t\\n\\r\\u000C ]+"), " ")
            }
        if (text.isEmpty()) continue
        val styled = run.copy(text = text)
        val previous = merged.lastOrNull()
        if (previous != null && previous.sameStyle(styled)) {
            merged[merged.lastIndex] = previous.copy(text = previous.text + styled.text)
        } else {
            merged += styled
        }
    }
    if (merged.isEmpty()) return emptyList()
    // Trim outer spaces without losing explicit line breaks between runs.
    var first = 0
    var last = merged.lastIndex
    while (first <= last) {
        val text = merged[first].text.trimStart(' ')
        if (text.isEmpty()) {
            first += 1
        } else {
            merged[first] = merged[first].copy(text = text)
            break
        }
    }
    while (last >= first) {
        val text = merged[last].text.trimEnd(' ')
        if (text.isEmpty()) {
            last -= 1
        } else {
            merged[last] = merged[last].copy(text = text)
            break
        }
    }
    if (first > last) return emptyList()
    val result = mutableListOf<DocumentInline>()
    for (index in first..last) {
        val run = merged[index]
        var text = run.text
        if ('\n' in text) text = text.replace(Regex(" *\\n *"), "\n")
        if (index == first) text = text.trimStart('\n')
        if (index == last) text = text.trimEnd('\n')
        if (text.isEmpty()) continue
        val styled = run.copy(text = text)
        val previous = result.lastOrNull()
        if (previous != null && previous.sameStyle(styled)) {
            result[result.lastIndex] = previous.copy(text = previous.text + styled.text)
        } else {
            result += styled
        }
    }
    return result
}

private fun DocumentInline.sameStyle(other: DocumentInline): Boolean =
    bold == other.bold &&
        italic == other.italic &&
        underline == other.underline &&
        strike == other.strike &&
        code == other.code &&
        link == other.link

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

private val htmlEntityRegex = Regex("&(#[xX][0-9a-fA-F]+|#[0-9]+|[a-zA-Z][a-zA-Z0-9]+);")

internal fun decodeHtmlEntities(input: String): String {
    if ('&' !in input) return input
    return htmlEntityRegex.replace(input) { match ->
        val body = match.groupValues[1]
        when {
            body.startsWith("#x", ignoreCase = true) -> {
                body.substring(2).toIntOrNull(16)?.let(::codePointText) ?: match.value
            }

            body.startsWith("#") -> {
                body.substring(1).toIntOrNull()?.let(::codePointText) ?: match.value
            }

            else -> {
                namedEntities[body.lowercase()] ?: match.value
            }
        }
    }
}

private fun codePointText(code: Int): String {
    if (code !in 1..0x10FFFF || code in 0xD800..0xDFFF) return ""
    return if (code <= 0xFFFF) {
        code.toChar().toString()
    } else {
        val offset = code - 0x10000
        charArrayOf((0xD800 + (offset shr 10)).toChar(), (0xDC00 + (offset and 0x3FF)).toChar()).concatToString()
    }
}
