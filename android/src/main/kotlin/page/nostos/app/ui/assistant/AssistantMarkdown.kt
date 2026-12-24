package page.nostos.app.ui.assistant

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.sp
import page.nostos.app.ui.theme.NostosColors
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme

internal sealed interface AssistantMarkdownBlock {
    data class Heading(
        val level: Int,
        val text: String,
    ) : AssistantMarkdownBlock

    data class Paragraph(
        val text: String,
    ) : AssistantMarkdownBlock

    data class Bullets(
        val items: List<String>,
    ) : AssistantMarkdownBlock

    data class Numbered(
        val items: List<String>,
    ) : AssistantMarkdownBlock

    data class Quote(
        val text: String,
    ) : AssistantMarkdownBlock

    data class CodeBlock(
        val code: String,
    ) : AssistantMarkdownBlock
}

private val headingPattern = Regex("^(#{1,6})\\s+(.*)$")
private val bulletPattern = Regex("^[-*•]\\s+(.*)$")
private val numberedPattern = Regex("^\\d+[.)]\\s+(.*)$")
private val citationPattern = Regex("^\\[\\^(\\d+)]")
private val markdownLinkPattern = Regex("^\\[([^\\]]+)]\\((https?://[^)\\s]+)\\)")

internal fun parseAssistantMarkdown(text: String): List<AssistantMarkdownBlock> {
    val blocks = mutableListOf<AssistantMarkdownBlock>()
    val paragraph = mutableListOf<String>()
    val bullets = mutableListOf<String>()
    val numbered = mutableListOf<String>()
    val quote = mutableListOf<String>()
    val codeLines = mutableListOf<String>()
    var inCodeBlock = false

    fun flushAll() {
        if (paragraph.isNotEmpty()) {
            blocks += AssistantMarkdownBlock.Paragraph(paragraph.joinToString(" "))
            paragraph.clear()
        }
        if (bullets.isNotEmpty()) {
            blocks += AssistantMarkdownBlock.Bullets(bullets.toList())
            bullets.clear()
        }
        if (numbered.isNotEmpty()) {
            blocks += AssistantMarkdownBlock.Numbered(numbered.toList())
            numbered.clear()
        }
        if (quote.isNotEmpty()) {
            blocks += AssistantMarkdownBlock.Quote(quote.joinToString(" "))
            quote.clear()
        }
    }

    fun flushText() {
        if (paragraph.isNotEmpty()) {
            blocks += AssistantMarkdownBlock.Paragraph(paragraph.joinToString(" "))
            paragraph.clear()
        }
        if (bullets.isNotEmpty()) {
            blocks += AssistantMarkdownBlock.Bullets(bullets.toList())
            bullets.clear()
        }
        if (numbered.isNotEmpty()) {
            blocks += AssistantMarkdownBlock.Numbered(numbered.toList())
            numbered.clear()
        }
    }

    for (rawLine in text.replace("\r\n", "\n").split('\n')) {
        val line = rawLine.trimEnd()
        val trimmed = line.trimStart()
        if (trimmed.startsWith("```")) {
            if (inCodeBlock) {
                blocks += AssistantMarkdownBlock.CodeBlock(codeLines.joinToString("\n"))
                codeLines.clear()
                inCodeBlock = false
            } else {
                flushAll()
                inCodeBlock = true
            }
            continue
        }
        if (inCodeBlock) {
            codeLines += line
            continue
        }
        if (trimmed.isEmpty()) {
            flushAll()
            continue
        }
        val heading = headingPattern.matchEntire(trimmed)
        if (heading != null) {
            flushAll()
            blocks += AssistantMarkdownBlock.Heading(heading.groupValues[1].length, heading.groupValues[2].trim())
            continue
        }
        if (trimmed.startsWith(">")) {
            flushText()
            quote += trimmed.removePrefix(">").trimStart()
            continue
        }
        if (quote.isNotEmpty()) {
            flushAll()
        }
        val bullet = bulletPattern.matchEntire(trimmed)
        if (bullet != null) {
            if (paragraph.isNotEmpty()) {
                blocks += AssistantMarkdownBlock.Paragraph(paragraph.joinToString(" "))
                paragraph.clear()
            }
            if (numbered.isNotEmpty()) {
                blocks += AssistantMarkdownBlock.Numbered(numbered.toList())
                numbered.clear()
            }
            bullets += bullet.groupValues[1]
            continue
        }
        val numberedItem = numberedPattern.matchEntire(trimmed)
        if (numberedItem != null) {
            if (paragraph.isNotEmpty()) {
                blocks += AssistantMarkdownBlock.Paragraph(paragraph.joinToString(" "))
                paragraph.clear()
            }
            if (bullets.isNotEmpty()) {
                blocks += AssistantMarkdownBlock.Bullets(bullets.toList())
                bullets.clear()
            }
            numbered += numberedItem.groupValues[1]
            continue
        }
        if (bullets.isNotEmpty() || numbered.isNotEmpty()) {
            if (bullets.isNotEmpty()) {
                blocks += AssistantMarkdownBlock.Bullets(bullets.toList())
                bullets.clear()
            }
            if (numbered.isNotEmpty()) {
                blocks += AssistantMarkdownBlock.Numbered(numbered.toList())
                numbered.clear()
            }
        }
        paragraph += trimmed
    }
    if (inCodeBlock && codeLines.isNotEmpty()) {
        blocks += AssistantMarkdownBlock.CodeBlock(codeLines.joinToString("\n"))
        codeLines.clear()
    }
    flushAll()
    return blocks
}

private fun isWordChar(ch: Char): Boolean = ch.isLetterOrDigit()

internal fun buildAssistantInline(
    text: String,
    colors: NostosColors,
    onCitationClick: ((Int) -> Unit)? = null,
): AnnotatedString =
    buildAnnotatedString {
        var index = 0
        while (index < text.length) {
            if (text[index] == '[') {
                val citation = citationPattern.find(text.substring(index))
                if (citation != null) {
                    val number = citation.groupValues[1].toIntOrNull()
                    if (number != null && number > 0) {
                        val citationStyle =
                            SpanStyle(
                                color = colors.accent,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp,
                                baselineShift = BaselineShift.Superscript,
                            )
                        if (onCitationClick != null) {
                            withLink(
                                LinkAnnotation.Clickable(
                                    tag = "citation-$number",
                                    styles = TextLinkStyles(style = citationStyle),
                                    linkInteractionListener = { onCitationClick(number) },
                                ),
                            ) {
                                append("[$number]")
                            }
                        } else {
                            withStyle(citationStyle) {
                                append("[$number]")
                            }
                        }
                        index += citation.value.length
                        continue
                    }
                }
                val link = markdownLinkPattern.find(text.substring(index))
                if (link != null) {
                    val label = link.groupValues[1]
                    val url = link.groupValues[2]
                    withLink(
                        LinkAnnotation.Url(
                            url = url,
                            styles =
                                TextLinkStyles(
                                    style =
                                        SpanStyle(
                                            color = colors.accent,
                                            textDecoration = TextDecoration.Underline,
                                        ),
                                ),
                        ),
                    ) {
                        append(label)
                    }
                    index += link.value.length
                    continue
                }
            }
            if (text.startsWith("**", index) || text.startsWith("__", index)) {
                val marker = text.substring(index, index + 2)
                val end = text.indexOf(marker, index + 2)
                if (end > index + 2) {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                        append(text.substring(index + 2, end))
                    }
                    index = end + 2
                    continue
                }
            }
            if (text[index] == '`') {
                val end = text.indexOf('`', index + 1)
                if (end > index + 1) {
                    withStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            background = colors.surfaceAlt,
                            color = colors.text,
                        ),
                    ) {
                        append(text.substring(index + 1, end))
                    }
                    index = end + 1
                    continue
                }
            }
            if (text[index] == '*' || text[index] == '_') {
                val marker = text[index]
                val validStart =
                    marker == '*' || index == 0 || !isWordChar(text[index - 1])
                if (validStart) {
                    var searchFrom = index + 1
                    var matchedEnd = -1
                    while (searchFrom < text.length) {
                        val candidate = text.indexOf(marker, searchFrom)
                        if (candidate <= index + 1) break
                        val validEnd =
                            marker == '*' || candidate + 1 >= text.length || !isWordChar(text[candidate + 1])
                        if (validEnd) {
                            matchedEnd = candidate
                            break
                        }
                        searchFrom = candidate + 1
                    }
                    if (matchedEnd > index + 1) {
                        withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                            append(text.substring(index + 1, matchedEnd))
                        }
                        index = matchedEnd + 1
                        continue
                    }
                }
            }
            append(text[index])
            index += 1
        }
    }

/** Lightweight Markdown for assistant prose: headings, lists, quotes, code blocks, links and inline emphasis. */
@Composable
fun AssistantMarkdown(
    text: String,
    modifier: Modifier = Modifier,
    onCitationClick: ((Int) -> Unit)? = null,
) {
    val colors = NostosTheme.colors
    val blocks = remember(text) { parseAssistantMarkdown(text) }
    val blockGap = NostosSpacing.small
    SelectionContainer {
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(blockGap),
        ) {
            for (block in blocks) {
                when (block) {
                    is AssistantMarkdownBlock.Heading -> {
                        Text(
                            text = buildAssistantInline(block.text, colors, onCitationClick),
                            style =
                                if (block.level <= 2) {
                                    MaterialTheme.typography.titleMedium
                                } else {
                                    MaterialTheme.typography.titleSmall
                                },
                            color = colors.text,
                        )
                    }

                    is AssistantMarkdownBlock.Paragraph -> {
                        Text(
                            text = buildAssistantInline(block.text, colors, onCitationClick),
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.text,
                        )
                    }

                    is AssistantMarkdownBlock.Bullets -> {
                        Column(verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall)) {
                            for (item in block.items) {
                                AssistantListItem(
                                    marker = "•",
                                    text = buildAssistantInline(item, colors, onCitationClick),
                                    colors = colors,
                                )
                            }
                        }
                    }

                    is AssistantMarkdownBlock.Numbered -> {
                        Column(verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall)) {
                            block.items.forEachIndexed { itemIndex, item ->
                                AssistantListItem(
                                    marker = "${itemIndex + 1}.",
                                    text = buildAssistantInline(item, colors, onCitationClick),
                                    colors = colors,
                                )
                            }
                        }
                    }

                    is AssistantMarkdownBlock.Quote -> {
                        Row(
                            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                        ) {
                            Box(
                                modifier =
                                    Modifier
                                        .width(NostosSizes.quoteRailWidth)
                                        .fillMaxHeight()
                                        .background(colors.border),
                            )
                            Spacer(Modifier.width(NostosSpacing.medium))
                            Text(
                                text = buildAssistantInline(block.text, colors, onCitationClick),
                                modifier = Modifier.padding(vertical = NostosSpacing.xSmall),
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.muted,
                            )
                        }
                    }

                    is AssistantMarkdownBlock.CodeBlock -> {
                        val shape = RoundedCornerShape(NostosSizes.corner)
                        Box(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .background(colors.surfaceAlt, shape)
                                    .border(NostosSpacing.hairline, colors.border, shape)
                                    .horizontalScroll(rememberScrollState())
                                    .padding(NostosSpacing.medium),
                        ) {
                            Text(
                                text = block.code,
                                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                                color = colors.text,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AssistantListItem(
    marker: String,
    text: AnnotatedString,
    colors: NostosColors,
) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = marker,
            modifier = Modifier.width(NostosSizes.askListMarkerWidth),
            style = MaterialTheme.typography.bodyLarge,
            color = colors.muted,
        )
        Text(
            text = text,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
            color = colors.text,
        )
    }
}
