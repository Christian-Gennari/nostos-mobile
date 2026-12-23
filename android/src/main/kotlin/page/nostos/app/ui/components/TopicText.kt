package page.nostos.app.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import page.nostos.app.ui.theme.NostosPens
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.util.matchedWordRanges
import page.nostos.app.ui.util.parseTopicMentions

/**
 * Builds [text] for display with `[[topic]]` mentions shown as underlined
 * accent links (no brackets) and optional search matches marked in the soft
 * amber search pen.
 */
fun buildTopicLinkedString(
    text: String,
    linkColor: Color,
    pens: NostosPens,
    query: String = "",
    onOpenTopic: ((String) -> Unit)? = null,
): AnnotatedString =
    buildAnnotatedString {
        val linkStyle =
            SpanStyle(
                color = linkColor,
                fontWeight = FontWeight.Medium,
                textDecoration = TextDecoration.Underline,
            )
        for (part in parseTopicMentions(text)) {
            val name = part.topicName
            if (name == null) {
                appendSearchMarked(part.text, query, pens)
            } else {
                val start = length
                appendSearchMarked(name, query, pens)
                val end = length
                if (onOpenTopic != null) {
                    addLink(
                        LinkAnnotation.Clickable(
                            tag = name,
                            styles = TextLinkStyles(style = linkStyle),
                            linkInteractionListener =
                                object : LinkInteractionListener {
                                    override fun onClick(link: LinkAnnotation) {
                                        onOpenTopic(name)
                                    }
                                },
                        ),
                        start,
                        end,
                    )
                } else {
                    addStyle(linkStyle, start, end)
                }
            }
        }
    }

private fun AnnotatedString.Builder.appendSearchMarked(
    text: String,
    query: String,
    pens: NostosPens,
) {
    val ranges = matchedWordRanges(text, query)
    if (ranges.isEmpty()) {
        append(text)
        return
    }
    var cursor = 0
    for (range in ranges) {
        if (range.first > cursor) append(text.substring(cursor, range.first))
        val start = length
        append(text.substring(range.first, range.last + 1))
        addStyle(
            SpanStyle(background = pens.searchMark, color = pens.ink, fontWeight = FontWeight.Medium),
            start,
            length,
        )
        cursor = range.last + 1
    }
    if (cursor < text.length) append(text.substring(cursor))
}

@Composable
fun TopicLinkedText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodyLarge,
    color: Color = NostosTheme.colors.text,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    query: String = "",
    onOpenTopic: ((String) -> Unit)? = null,
) {
    val colors = NostosTheme.colors
    val linkColor = colors.accent
    val annotated =
        remember(text, query, linkColor, colors.pens, onOpenTopic) {
            buildTopicLinkedString(
                text = text,
                linkColor = linkColor,
                pens = colors.pens,
                query = query,
                onOpenTopic = onOpenTopic,
            )
        }
    Text(
        text = annotated,
        modifier = modifier,
        style = style,
        color = color,
        maxLines = maxLines,
        overflow = overflow,
    )
}
