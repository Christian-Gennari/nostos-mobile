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
import page.nostos.app.ui.theme.AmberPen
import page.nostos.app.ui.theme.BluePen
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.PenInk
import page.nostos.app.ui.theme.RosePen
import page.nostos.app.ui.theme.SagePen
import page.nostos.app.ui.util.matchedWordRanges

/** The pen colour for a stored highlight name; sage is the calm default. */
fun highlightPen(name: String?): Color =
    when (name?.trim()?.lowercase()) {
        "amber", "yellow" -> AmberPen
        "blue" -> BluePen
        "rose", "pink", "red" -> RosePen
        "sage", "green" -> SagePen
        else -> SagePen
    }

/** Text drawn as marked with a highlight pen, never as a bar at the side. */
@Composable
fun MarkedText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.titleLarge,
    pen: Color = SagePen,
) {
    Text(
        text =
            buildAnnotatedString {
                withStyle(SpanStyle(background = pen, color = PenInk)) {
                    append(text)
                }
            },
        modifier = modifier,
        style = style,
        color = NostosTheme.colors.text,
    )
}

/** Renders [text] with words that start with a search token marked in amber. */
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
    return buildAnnotatedString {
        var cursor = 0
        for (range in ranges) {
            if (range.first > cursor) append(text.substring(cursor, range.first))
            withStyle(SpanStyle(background = AmberPen, color = PenInk)) {
                append(text.substring(range.first, range.last + 1))
            }
            cursor = range.last + 1
        }
        if (cursor < text.length) append(text.substring(cursor))
    }
}
