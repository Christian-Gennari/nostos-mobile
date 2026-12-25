package page.nostos.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType

/**
 * The web app's choice row (`appChoiceRow`): one bordered row a person picks
 * from, with an icon tile, title, optional subtitle and a quiet meta line.
 */
@Composable
fun NostosChoiceRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    meta: String? = null,
    leadingIcon: Painter? = null,
    trailing: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    busy: Boolean = false,
) {
    val colors = NostosTheme.colors
    val shape = RoundedCornerShape(NostosSizes.surfaceCorner)
    val dimmed = !enabled && !busy
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = NostosSizes.touchTarget)
                .alpha(if (dimmed) 0.55f else 1f)
                .background(colors.surface, shape)
                .border(NostosSpacing.hairline, colors.border, shape)
                .clickable(
                    enabled = enabled,
                    role = Role.Button,
                    onClickLabel = title,
                    onClick = onClick,
                ).semantics(mergeDescendants = true) { role = Role.Button }
                .padding(
                    horizontal = NostosSizes.choiceRowPaddingHorizontal,
                    vertical = NostosSizes.choiceRowPaddingVertical,
                ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(NostosSizes.choiceGap),
    ) {
        if (leadingIcon != null) {
            Box(
                modifier =
                    Modifier
                        .size(NostosSizes.choiceTileSize)
                        .background(colors.surfaceAlt, RoundedCornerShape(NostosSizes.choiceTileCorner)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = leadingIcon,
                    contentDescription = null,
                    modifier = Modifier.size(NostosSizes.choiceIconSize),
                    tint = colors.muted,
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = colors.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    modifier = Modifier.padding(top = NostosSizes.choiceTextGap),
                    style = NostosType.detailMuted,
                    color = colors.muted,
                )
            }
            if (!meta.isNullOrBlank()) {
                Text(
                    text = meta,
                    modifier = Modifier.padding(top = NostosSizes.choiceTextGap),
                    style = NostosType.detailMuted,
                    color = colors.muted,
                )
            }
        }
        if (trailing != null) {
            trailing()
        }
    }
}
