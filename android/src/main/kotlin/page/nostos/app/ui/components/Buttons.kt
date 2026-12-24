package page.nostos.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import page.nostos.app.R
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme

enum class NostosButtonStyle {
    Primary,
    Outline,
    Quiet,
}

@Composable
fun NostosButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    style: NostosButtonStyle = NostosButtonStyle.Primary,
    leadingIcon: Painter? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = NostosSpacing.large, vertical = NostosSpacing.medium),
    leadingIconSpacing: Dp = NostosSpacing.small,
    maxLines: Int = Int.MAX_VALUE,
    softWrap: Boolean = true,
) {
    val colors = NostosTheme.colors
    val shape = RoundedCornerShape(NostosSizes.corner)
    val label: @Composable () -> Unit = {
        if (leadingIcon == null) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                textAlign = TextAlign.Center,
                maxLines = maxLines,
                softWrap = softWrap,
                overflow = if (maxLines == 1) TextOverflow.Ellipsis else TextOverflow.Clip,
            )
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = leadingIcon,
                    contentDescription = null,
                    modifier = Modifier.size(NostosSizes.iconSmall),
                )
                Spacer(Modifier.widthIn(min = leadingIconSpacing))
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelLarge,
                    textAlign = TextAlign.Center,
                    maxLines = maxLines,
                    softWrap = softWrap,
                    overflow = if (maxLines == 1) TextOverflow.Ellipsis else TextOverflow.Clip,
                )
            }
        }
    }
    when (style) {
        NostosButtonStyle.Primary -> {
            Button(
                onClick = onClick,
                enabled = enabled,
                modifier =
                    modifier
                        .fillMaxWidth()
                        .heightIn(min = NostosSizes.buttonHeight)
                        .semantics { role = Role.Button },
                shape = shape,
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = colors.primary,
                        contentColor = colors.onPrimary,
                        disabledContainerColor = colors.surfaceAlt,
                        disabledContentColor = colors.lightText,
                    ),
                contentPadding = contentPadding,
            ) {
                label()
            }
        }

        NostosButtonStyle.Outline -> {
            Button(
                onClick = onClick,
                enabled = enabled,
                modifier =
                    modifier
                        .fillMaxWidth()
                        .heightIn(min = NostosSizes.buttonHeight)
                        .border(NostosSpacing.hairline, colors.controlBorder, shape)
                        .semantics { role = Role.Button },
                shape = shape,
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = colors.surface,
                        contentColor = colors.text,
                        disabledContainerColor = colors.surfaceAlt,
                        disabledContentColor = colors.lightText,
                    ),
                elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp),
                contentPadding = contentPadding,
            ) {
                label()
            }
        }

        NostosButtonStyle.Quiet -> {
            TextButton(
                onClick = onClick,
                enabled = enabled,
                modifier =
                    modifier
                        .fillMaxWidth()
                        .heightIn(min = NostosSizes.buttonHeight)
                        .semantics { role = Role.Button },
                colors =
                    ButtonDefaults.textButtonColors(
                        contentColor = colors.text,
                        disabledContentColor = colors.lightText,
                    ),
                contentPadding = contentPadding,
            ) {
                label()
            }
        }
    }
}

/** One primary action at the design's compact width, for a desk or row. */
@Composable
fun NostosCompactButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    style: NostosButtonStyle = NostosButtonStyle.Primary,
) {
    val colors = NostosTheme.colors
    val shape = RoundedCornerShape(NostosSizes.corner)
    val contentPadding = PaddingValues(horizontal = NostosSpacing.large, vertical = NostosSpacing.small)
    val buttonModifier =
        modifier
            .widthIn(min = NostosSizes.buttonCompactWidth)
            .heightIn(min = NostosSizes.buttonCompactHeight)
            .semantics { role = Role.Button }
    val textStyle = MaterialTheme.typography.titleMedium
    when (style) {
        NostosButtonStyle.Outline -> {
            Button(
                onClick = onClick,
                enabled = enabled,
                modifier = buttonModifier.border(NostosSpacing.hairline, colors.controlBorder, shape),
                shape = shape,
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = colors.surface,
                        contentColor = colors.text,
                        disabledContainerColor = colors.surfaceAlt,
                        disabledContentColor = colors.lightText,
                    ),
                elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp),
                contentPadding = contentPadding,
            ) {
                Text(text = text, style = textStyle, textAlign = TextAlign.Center)
            }
        }

        NostosButtonStyle.Quiet -> {
            TextButton(
                onClick = onClick,
                enabled = enabled,
                modifier = buttonModifier,
                colors =
                    ButtonDefaults.textButtonColors(
                        contentColor = colors.text,
                        disabledContentColor = colors.lightText,
                    ),
                contentPadding = contentPadding,
            ) {
                Text(text = text, style = textStyle, textAlign = TextAlign.Center)
            }
        }

        NostosButtonStyle.Primary -> {
            Button(
                onClick = onClick,
                enabled = enabled,
                modifier = buttonModifier,
                shape = shape,
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = colors.primary,
                        contentColor = colors.onPrimary,
                        disabledContainerColor = colors.surfaceAlt,
                        disabledContentColor = colors.lightText,
                    ),
                contentPadding = contentPadding,
            ) {
                Text(text = text, style = textStyle, textAlign = TextAlign.Center)
            }
        }
    }
}

/**
 * A compact row of secondary actions. On normal text it stays a horizontal
 * row; at large text or narrow widths it wraps through a FlowRow.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NostosActionRow(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val largeText = LocalDensity.current.fontScale >= NostosSizes.LARGE_TEXT_SCALE
        val wrap = largeText || maxWidth < NostosSizes.minThreeColumnWidth
        if (wrap) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
                verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                content()
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                content()
            }
        }
    }
}

@Composable
fun BackButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    val label = stringResource(R.string.action_back)
    // The 48 dp target starts at the screen margin so the icon lines up with
    // the title below, as in docs/design.
    Box(
        modifier =
            modifier
                .size(NostosSizes.touchTarget)
                .clickable(
                    onClickLabel = label,
                    role = Role.Button,
                    onClick = onClick,
                ).semantics { contentDescription = label },
        contentAlignment = Alignment.CenterStart,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_arrow_left),
            contentDescription = null,
            tint = colors.text,
        )
    }
}

/** A text-only action with a 48 dp touch target and a button role. */
@Composable
fun NostosTextAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: Painter? = null,
) {
    val colors = NostosTheme.colors
    val contentColor = if (enabled) colors.text else colors.lightText
    Box(
        modifier =
            modifier
                .heightIn(min = NostosSizes.touchTarget)
                .widthIn(min = NostosSizes.touchTarget)
                .clickable(
                    enabled = enabled,
                    role = Role.Button,
                    onClick = onClick,
                ).padding(horizontal = NostosSpacing.medium),
        contentAlignment = Alignment.Center,
    ) {
        if (leadingIcon != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
            ) {
                Icon(
                    painter = leadingIcon,
                    contentDescription = null,
                    modifier = Modifier.size(NostosSizes.iconSmall),
                    tint = contentColor,
                )
                Text(
                    text = text,
                    style = MaterialTheme.typography.titleMedium,
                    color = contentColor,
                )
            }
        } else {
            Text(
                text = text,
                style = MaterialTheme.typography.titleMedium,
                color = contentColor,
            )
        }
    }
}

/** A 48 dp icon action with a role and a content description. */
@Composable
fun NostosIconButton(
    painter: Painter,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = NostosTheme.colors.text,
    showBadge: Boolean = false,
    stateDescription: String? = null,
) {
    Box(
        modifier =
            modifier
                .size(NostosSizes.touchTarget)
                .clickable(
                    enabled = enabled,
                    onClickLabel = contentDescription,
                    role = Role.Button,
                    onClick = onClick,
                ).semantics {
                    role = Role.Button
                    this.contentDescription = contentDescription
                    if (stateDescription != null) this.stateDescription = stateDescription
                },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier.size(NostosSizes.badgeContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painter,
                contentDescription = null,
                modifier = Modifier.size(NostosSizes.iconMedium),
                tint = if (enabled) tint else NostosTheme.colors.lightText,
            )
            if (showBadge) {
                Box(
                    modifier =
                        Modifier
                            .align(Alignment.TopEnd)
                            .size(NostosSizes.badgeSize)
                            .background(NostosTheme.colors.accent, RoundedCornerShape(percent = 50)),
                )
            }
        }
    }
}

/** A trailing top-bar icon whose glyph, not its touch target, ends at the content margin. */
@Composable
fun NostosTopBarIconButton(
    painter: Painter,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = NostosTheme.colors.text,
    showBadge: Boolean = false,
    stateDescription: String? = null,
) {
    NostosIconButton(
        painter = painter,
        contentDescription = contentDescription,
        onClick = onClick,
        modifier = modifier.offset(x = NostosSizes.topBarIconInset),
        enabled = enabled,
        tint = tint,
        showBadge = showBadge,
        stateDescription = stateDescription,
    )
}
