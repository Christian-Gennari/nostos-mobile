package page.nostos.app.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.isSpecified
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.util.matchedWordRanges

// Proportions around each line's baseline so consecutive highlighted lines stay
// distinct ribbons with quiet breathing room between them, as in docs/design.
private const val HIGHLIGHT_ASCENT_FRACTION = 0.96f
private const val HIGHLIGHT_DESCENT_FRACTION = 0.28f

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
    val fallbackSize = MaterialTheme.typography.titleLarge.fontSize
    var textLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
    Text(
        text = text,
        modifier =
            modifier.drawBehind {
                val layout = textLayout ?: return@drawBehind
                val fontSizePx = (if (style.fontSize.isSpecified) style.fontSize else fallbackSize).toPx()
                val bleed = NostosSizes.highlightHorizontalBleed.toPx()
                val minGap = NostosSpacing.hairline.toPx()
                val corner = CornerRadius(NostosSizes.highlightCorner.toPx())
                var previousBottom = Float.NEGATIVE_INFINITY
                for (line in 0 until layout.lineCount) {
                    if (layout.getLineEnd(line, visibleEnd = true) <= layout.getLineStart(line)) continue
                    val left = layout.getLineLeft(line)
                    val right = layout.getLineRight(line)
                    if (right <= left) continue
                    val baseline = layout.getLineBaseline(line)
                    val rawTop = baseline - fontSizePx * HIGHLIGHT_ASCENT_FRACTION
                    val top =
                        if (previousBottom.isFinite()) {
                            rawTop.coerceAtLeast(previousBottom + minGap)
                        } else {
                            rawTop
                        }
                    val bottom =
                        (baseline + fontSizePx * HIGHLIGHT_DESCENT_FRACTION).coerceAtMost(layout.getLineBottom(line))
                    if (bottom <= top) continue
                    previousBottom = bottom
                    drawRoundRect(
                        color = penColor,
                        topLeft = Offset(left - bleed, top),
                        size = Size((right - left) + bleed * 2f, bottom - top),
                        cornerRadius = corner,
                    )
                }
            },
        style = style,
        color = colors.pens.ink,
        onTextLayout = { textLayout = it },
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
