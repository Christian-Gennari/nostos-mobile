package page.nostos.app.ui.components

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.util.matchedWordRanges

/** The rail colour for a stored highlight pen; neutral hairline when none is stored. */
@Composable
fun highlightPen(name: String?): Color {
    val colors = NostosTheme.colors
    return when (name?.trim()?.lowercase()) {
        "amber", "yellow" -> colors.pens.amber
        "blue", "sky" -> colors.pens.blue
        "rose", "pink", "red" -> colors.pens.rose
        "sage", "green" -> colors.pens.sage
        else -> colors.border
    }
}

/**
 * A highlighted passage rendered as Newsreader prose beside a square vertical
 * rail in its highlight pen colour, matching the Nostos web app's quote block.
 */
@Composable
fun QuoteBlock(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.titleLarge,
    pen: Color = Color.Unspecified,
    query: String = "",
    maxLines: Int = Int.MAX_VALUE,
) {
    val colors = NostosTheme.colors
    val railColor = if (pen == Color.Unspecified) colors.border else pen
    val railModifier =
        modifier
            .drawBehind {
                drawRect(
                    color = railColor,
                    topLeft = Offset.Zero,
                    size = Size(NostosSizes.quoteRailWidth.toPx(), size.height),
                )
            }.padding(
                start = NostosSizes.quoteRailPaddingStart,
                top = NostosSizes.quoteRailPaddingVertical,
                bottom = NostosSizes.quoteRailPaddingVertical,
            )
    if (query.isEmpty()) {
        Text(
            text = text,
            modifier = railModifier,
            style = style,
            color = colors.text,
            overflow = TextOverflow.Ellipsis,
            maxLines = maxLines,
        )
    } else {
        Text(
            text = rememberMarkedString(text, query),
            modifier = railModifier,
            style = style,
            color = colors.text,
            overflow = TextOverflow.Ellipsis,
            maxLines = maxLines,
        )
    }
}

/** Renders [text] with words that start with a search token marked in the soft amber pen. */
@Composable
fun SearchMarkedText(
    text: String,
    query: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodyLarge,
    color: Color = NostosTheme.colors.text,
    maxLines: Int = Int.MAX_VALUE,
) {
    val marked = rememberMarkedString(text, query)
    Text(
        text = marked,
        modifier = modifier,
        style = style,
        color = color,
        maxLines = maxLines,
    )
}

@Composable
fun rememberMarkedString(
    text: String,
    query: String,
): AnnotatedString {
    val ranges = matchedWordRanges(text, query)
    if (ranges.isEmpty()) return AnnotatedString(text)
    val pens = NostosTheme.colors.pens
    return buildAnnotatedString {
        var cursor = 0
        for (range in ranges) {
            if (range.first > cursor) append(text.substring(cursor, range.first))
            withStyle(
                SpanStyle(
                    background = pens.searchMark,
                    color = pens.ink,
                    fontWeight = FontWeight.Medium,
                ),
            ) {
                append(text.substring(range.first, range.last + 1))
            }
            cursor = range.last + 1
        }
        if (cursor < text.length) append(text.substring(cursor))
    }
}
