package page.nostos.app.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import page.nostos.app.R
import page.nostos.app.ui.components.NostosChip
import page.nostos.app.ui.components.NostosIconButton
import page.nostos.app.ui.reader.epub.TopicSuggestion
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType

internal fun HighlightPen.labelRes(): Int =
    when (this) {
        HighlightPen.Amber -> R.string.reader_pen_amber
        HighlightPen.Sage -> R.string.reader_pen_sage
        HighlightPen.Sky -> R.string.reader_pen_sky
        HighlightPen.Rose -> R.string.reader_pen_rose
    }

@Composable
fun PenSelectorRow(
    selected: HighlightPen,
    onSelect: (HighlightPen) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HighlightPen.entries.forEach { pen ->
            val label = stringResource(pen.labelRes())
            val description = stringResource(R.string.reader_pen_description, label)
            Box(
                modifier =
                    Modifier
                        .size(NostosSizes.touchTarget)
                        .selectable(
                            selected = selected == pen,
                            role = Role.RadioButton,
                            onClick = { onSelect(pen) },
                        ).semantics { contentDescription = description },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier =
                        Modifier
                            .size(ReaderSizes.penDot)
                            .background(pen.composeColor(), CircleShape)
                            .border(
                                width =
                                    if (selected == pen) {
                                        ReaderSizes.penBorderSelected
                                    } else {
                                        NostosSpacing.hairline
                                    },
                                color = if (selected == pen) colors.text else colors.border,
                                shape = CircleShape,
                            ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (selected == pen) {
                        Icon(
                            painter = painterResource(R.drawable.ic_check),
                            contentDescription = null,
                            modifier = Modifier.size(ReaderSizes.penCheck),
                            tint = page.nostos.app.ui.theme.PenInk,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ReaderScrim(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(colors.scrim)
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { onDismiss() })
                },
    )
}

@Composable
fun ReaderBottomSheet(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    scrollable: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = NostosTheme.colors
    val shape = RoundedCornerShape(topStart = ReaderSizes.sheetCorner, topEnd = ReaderSizes.sheetCorner)
    Box(modifier = modifier.fillMaxSize()) {
        ReaderScrim(onDismiss = onDismiss)
        Column(
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .widthIn(max = ReaderSizes.sheetMaxWidth)
                    .heightIn(max = ReaderSizes.sheetMaxHeight)
                    .background(colors.surface, shape)
                    .border(NostosSpacing.hairline, colors.border, shape)
                    .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                    .then(if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                    .padding(horizontal = NostosSpacing.screen)
                    .padding(
                        top = ReaderSizes.sheetPadding,
                        bottom = NostosSpacing.screen,
                    ),
            content = content,
        )
    }
}

@Composable
fun ReaderSheetHeader(
    title: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    closeDescription: String = stringResource(R.string.reader_close),
    closeEnabled: Boolean = true,
) {
    val colors = NostosTheme.colors
    Row(
        modifier = modifier.fillMaxWidth().padding(bottom = NostosSpacing.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            modifier = Modifier.weight(1f).semantics { heading() },
            style = MaterialTheme.typography.headlineSmall,
            color = colors.text,
        )
        NostosIconButton(
            painter = painterResource(R.drawable.ic_close),
            contentDescription = closeDescription,
            onClick = onClose,
            modifier = Modifier.offset(x = NostosSizes.topBarIconInset),
            enabled = closeEnabled,
            tint = colors.muted,
        )
    }
}

@Composable
fun ReaderIconAction(
    label: String,
    onClick: () -> Unit,
    painter: Painter,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    accent: Boolean = false,
    showBadge: Boolean = false,
    contentDescription: String? = null,
) {
    val colors = NostosTheme.colors
    val tint =
        when {
            accent -> colors.accent
            selected -> colors.text
            else -> colors.muted
        }
    val actionLabel = contentDescription ?: label
    Column(
        modifier =
            modifier
                .heightIn(min = ReaderSizes.footerActionHeight)
                .clip(RoundedCornerShape(NostosSizes.iconButtonCorner))
                .clickable(
                    role = Role.Button,
                    onClickLabel = actionLabel,
                    onClick = onClick,
                ).semantics(mergeDescendants = true) {
                    role = Role.Button
                    if (contentDescription != null) {
                        this.contentDescription = contentDescription
                    }
                }.padding(vertical = NostosSpacing.xSmall),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier.size(NostosSizes.badgeContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painter,
                contentDescription = null,
                modifier = Modifier.size(NostosSizes.iconMedium),
                tint = tint,
            )
            if (showBadge) {
                Box(
                    modifier =
                        Modifier
                            .align(Alignment.TopEnd)
                            .size(NostosSizes.badgeSize)
                            .background(colors.accent, CircleShape),
                )
            }
        }
        Text(
            text = label,
            modifier = Modifier.padding(top = NostosSpacing.xSmall),
            style = NostosType.navLabelSelected.takeIf { selected || accent } ?: MaterialTheme.typography.labelMedium,
            color = tint,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TopicSuggestionChips(
    suggestions: List<TopicSuggestion>,
    onSelect: (TopicSuggestion) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (suggestions.isEmpty()) return
    val colors = NostosTheme.colors
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.reader_topic_suggestions),
            modifier = Modifier.padding(bottom = NostosSpacing.xSmall),
            style = NostosType.detailMuted,
            color = colors.lightText,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
            verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
        ) {
            suggestions.forEach { suggestion ->
                val description = stringResource(R.string.reader_topic_suggestion, suggestion.name)
                Box(modifier = Modifier.semantics { contentDescription = description }) {
                    NostosChip(
                        label = suggestion.name,
                        selected = false,
                        onClick = { onSelect(suggestion) },
                    )
                }
            }
        }
    }
}

@Composable
fun ReaderStepper(
    title: String,
    value: String,
    decreaseDescription: String,
    increaseDescription: String,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    modifier: Modifier = Modifier,
    decreaseEnabled: Boolean = true,
    increaseEnabled: Boolean = true,
) {
    val colors = NostosTheme.colors
    Row(
        modifier = modifier.fillMaxWidth().heightIn(min = NostosSizes.touchTarget),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
            color = colors.text,
        )
        NostosIconButton(
            painter = painterResource(R.drawable.ic_minus),
            contentDescription = decreaseDescription,
            onClick = onDecrease,
            enabled = decreaseEnabled,
            tint = if (decreaseEnabled) colors.text else colors.lightText,
        )
        Text(
            text = value,
            modifier = Modifier.widthIn(min = NostosSizes.touchTarget).padding(horizontal = NostosSpacing.xSmall),
            style = MaterialTheme.typography.titleMedium,
            color = colors.text,
            textAlign = TextAlign.Center,
        )
        NostosIconButton(
            painter = painterResource(R.drawable.ic_plus),
            contentDescription = increaseDescription,
            onClick = onIncrease,
            enabled = increaseEnabled,
            tint = if (increaseEnabled) colors.text else colors.lightText,
        )
    }
}
