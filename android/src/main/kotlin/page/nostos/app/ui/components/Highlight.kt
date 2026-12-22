package page.nostos.app.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.util.matchedWordRanges

/** The pen colour for a stored highlight name; sage is the calm default. */
@Composable
fun highlightPen(name: String?): Color {
    val pens = NostosTheme.colors.pens
    return when (name?.trim()?.lowercase()) {
        "amber", "yellow" -> pens.amber
        "blue" -> pens.blue
        "rose", "pink", "red" -> pens.rose
        "sage", "green" -> pens.sage
        else -> pens.sage
    }
}

/** Text drawn as marked with a highlight pen, never as a bar at the side. */
@Composable
fun MarkedText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.titleLarge,
    pen: Color = Color.Unspecified,
) {
    val colors = NostosTheme.colors
    val penColor = if (pen == Color.Unspecified) colors.pens.sage else pen
    Text(
        text =
            buildAnnotatedString {
                withStyle(SpanStyle(background = penColor, color = colors.pens.ink)) {
                    append(text)
                }
            },
        modifier = modifier,
        style = style,
        color = colors.text,
    )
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
            withStyle(SpanStyle(background = pens.amber, color = pens.ink)) {
                append(text.substring(range.first, range.last + 1))
            }
            cursor = range.last + 1
        }
        if (cursor < text.length) append(text.substring(cursor))
    }
}
