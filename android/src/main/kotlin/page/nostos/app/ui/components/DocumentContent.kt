package page.nostos.app.ui.components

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import page.nostos.app.R
import page.nostos.app.ui.theme.NostosColors
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.app.ui.util.DocumentBlock
import page.nostos.app.ui.util.DocumentInline
import page.nostos.app.ui.util.DocumentTableRow
import page.nostos.shared.repository.WritingCitation
import page.nostos.shared.repository.WritingCitations

/**
 * Renders a parsed document body natively: headings, paragraphs, lists,
 * quotes, code, tables, images, links and citations. Every colour and text
 * style comes from the current theme, so all themes and 200% text work.
 */
@Composable
fun DocumentContent(
    blocks: List<DocumentBlock>,
    onOpenCitation: (WritingCitation) -> Unit,
    onOpenLink: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val onLink: (String) -> Unit =
        remember(onOpenCitation, onOpenLink) {
            { href ->
                val citation = WritingCitations.parseHref(href)
                if (citation != null) {
                    onOpenCitation(citation)
                } else if (
                    href.startsWith("http://", ignoreCase = true) ||
                    href.startsWith("https://", ignoreCase = true) ||
                    href.startsWith("mailto:", ignoreCase = true)
                ) {
                    onOpenLink(href)
                }
            }
        }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(NostosSpacing.medium),
    ) {
        blocks.forEach { block ->
            RenderDocumentBlock(
                block = block,
                onLink = onLink,
                paragraphStyle = NostosType.readingBody,
                paragraphColor = NostosTheme.colors.text,
            )
        }
    }
}

@Composable
private fun RenderDocumentBlock(
    block: DocumentBlock,
    onLink: (String) -> Unit,
    paragraphStyle: TextStyle,
    paragraphColor: Color,
) {
    val colors = NostosTheme.colors
    when (block) {
        is DocumentBlock.Heading -> {
            val style =
                when (block.level) {
                    1 -> MaterialTheme.typography.headlineMedium
                    2 -> MaterialTheme.typography.headlineSmall
                    3 -> MaterialTheme.typography.titleLarge
                    else -> MaterialTheme.typography.titleMedium
                }
            Text(
                text = rememberInlineText(block.content, colors, onLink),
                modifier = Modifier.semantics { heading() },
                style = style,
                color = colors.text,
            )
        }

        is DocumentBlock.Paragraph -> {
            Text(
                text = rememberInlineText(block.content, colors, onLink),
                style = paragraphStyle,
                color = paragraphColor,
            )
        }

        is DocumentBlock.Quote -> {
            Row(modifier = Modifier.fillMaxWidth().heightIn(min = NostosSizes.quoteRailWidth).height(IntrinsicSize.Min)) {
                Box(
                    modifier =
                        Modifier
                            .width(NostosSizes.quoteRailWidth)
                            .fillMaxHeight()
                            .background(colors.border),
                )
                Spacer(Modifier.width(NostosSpacing.medium))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(NostosSpacing.small),
                ) {
                    block.blocks.forEach { inner ->
                        RenderDocumentBlock(
                            block = inner,
                            onLink = onLink,
                            paragraphStyle = paragraphStyle,
                            paragraphColor = colors.muted,
                        )
                    }
                }
            }
        }

        is DocumentBlock.ListBlock -> {
            Column(verticalArrangement = Arrangement.spacedBy(NostosSpacing.small)) {
                block.items.forEachIndexed { index, item ->
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Box(modifier = Modifier.width(NostosSizes.documentListMarkerWidth)) {
                            Text(
                                text = if (block.ordered) "${block.start + index}." else "•",
                                style = paragraphStyle,
                                color = colors.muted,
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(NostosSpacing.small),
                        ) {
                            item.forEach { child ->
                                RenderDocumentBlock(
                                    block = child,
                                    onLink = onLink,
                                    paragraphStyle = paragraphStyle,
                                    paragraphColor = paragraphColor,
                                )
                            }
                        }
                    }
                }
            }
        }

        is DocumentBlock.Code -> {
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .background(colors.surfaceAlt, RoundedCornerShape(NostosSizes.corner))
                        .horizontalScroll(rememberScrollState())
                        .padding(NostosSizes.documentCodePadding),
            ) {
                Text(
                    text = block.text.ifEmpty { " " },
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    color = colors.text,
                    softWrap = false,
                )
            }
        }

        is DocumentBlock.Table -> {
            Box(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                Column {
                    block.rows.forEach { row ->
                        RenderDocumentTableRow(row = row, onLink = onLink)
                    }
                }
            }
        }

        is DocumentBlock.Image -> {
            val context = LocalContext.current
            val request =
                remember(block.src) {
                    ImageRequest
                        .Builder(context)
                        .data(block.src)
                        .crossfade(true)
                        .build()
                }
            AsyncImage(
                model = request,
                contentDescription = block.alt.ifBlank { stringResource(R.string.documents_image) },
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(
                            min = NostosSizes.documentImageMinHeight,
                            max = NostosSizes.documentImageMaxHeight,
                        ).background(colors.surfaceAlt, RoundedCornerShape(NostosSizes.corner)),
                contentScale = ContentScale.Fit,
            )
        }

        DocumentBlock.Rule -> {
            LineDivider()
        }
    }
}

@Composable
private fun RenderDocumentTableRow(
    row: DocumentTableRow,
    onLink: (String) -> Unit,
) {
    val colors = NostosTheme.colors
    Row(modifier = Modifier.fillMaxWidth()) {
        row.cells.forEach { cell ->
            Box(
                modifier =
                    Modifier
                        .width(NostosSizes.documentTableCellWidth)
                        .border(NostosSpacing.hairline, colors.border)
                        .padding(NostosSpacing.small),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall)) {
                    cell.forEach { block ->
                        RenderDocumentBlock(
                            block = block,
                            onLink = onLink,
                            paragraphStyle =
                                if (row.header) {
                                    MaterialTheme.typography.titleSmall
                                } else {
                                    MaterialTheme.typography.bodyLarge
                                },
                            paragraphColor = colors.text,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun rememberInlineText(
    runs: List<DocumentInline>,
    colors: NostosColors,
    onLink: (String) -> Unit,
): AnnotatedString =
    remember(runs, colors, onLink) {
        buildDocumentInline(runs, colors, onLink)
    }

internal fun buildDocumentInline(
    runs: List<DocumentInline>,
    colors: NostosColors,
    onLink: (String) -> Unit,
): AnnotatedString =
    buildAnnotatedString {
        var index = 0
        while (index < runs.size) {
            val link = runs[index].link
            if (link != null) {
                var end = index
                while (end < runs.size && runs[end].link == link) end += 1
                withLink(
                    LinkAnnotation.Clickable(
                        tag = link,
                        styles =
                            TextLinkStyles(
                                style =
                                    SpanStyle(
                                        color = colors.accent,
                                        fontWeight = FontWeight.Medium,
                                        textDecoration = TextDecoration.Underline,
                                    ),
                            ),
                        linkInteractionListener = { onLink(link) },
                    ),
                ) {
                    for (position in index until end) {
                        appendDocumentRun(runs[position], colors)
                    }
                }
                index = end
            } else {
                appendDocumentRun(runs[index], colors)
                index += 1
            }
        }
    }

private fun AnnotatedString.Builder.appendDocumentRun(
    run: DocumentInline,
    colors: NostosColors,
) {
    val decorations =
        buildList {
            if (run.underline) add(TextDecoration.Underline)
            if (run.strike) add(TextDecoration.LineThrough)
        }
    val decoration =
        when (decorations.size) {
            0 -> null
            1 -> decorations[0]
            else -> TextDecoration.combine(decorations)
        }
    val span =
        SpanStyle(
            color = if (run.link != null) colors.accent else Color.Unspecified,
            fontWeight = if (run.bold) FontWeight.Bold else null,
            fontStyle = if (run.italic) FontStyle.Italic else null,
            textDecoration = decoration,
            fontFamily = if (run.code) FontFamily.Monospace else null,
            background = if (run.code) colors.surfaceAlt else Color.Unspecified,
        )
    withStyle(span) {
        append(run.text)
    }
}
