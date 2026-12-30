package page.nostos.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import page.nostos.app.R
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType

/** One action in a sheet: a quiet icon, plain words and an optional trailing value. */
@Composable
fun NostosListAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    painter: Painter? = null,
    value: String? = null,
    danger: Boolean = false,
    enabled: Boolean = true,
    trailing: Painter? = null,
) {
    val colors = NostosTheme.colors
    val content =
        when {
            !enabled -> colors.lightText
            danger -> colors.error
            else -> colors.text
        }
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = NostosSizes.touchTarget)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .padding(vertical = NostosSpacing.small),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(NostosSpacing.large),
    ) {
        if (painter != null) {
            Icon(
                painter = painter,
                contentDescription = null,
                modifier = Modifier.size(NostosSizes.navIconSize),
                tint = if (danger) colors.error else colors.muted,
            )
        }
        // With very large text the value moves under its name instead of squeezing it.
        val stacked = value != null && LocalDensity.current.fontScale >= NostosSizes.LARGE_TEXT_SCALE
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyLarge,
                color = content,
            )
            if (stacked) {
                Text(
                    text = value.orEmpty(),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.lightText,
                )
            }
        }
        if (value != null && !stacked) {
            Text(
                text = value,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.lightText,
                textAlign = TextAlign.End,
            )
        }
        if (trailing != null) {
            Icon(
                painter = trailing,
                contentDescription = null,
                modifier = Modifier.size(NostosSizes.choiceTrailSize),
                tint = colors.lightText,
            )
        }
    }
}

/**
 * The one row of the Settings screen: a quiet icon, what the setting is, one
 * supporting line and what sits at the end. With very large text a [trailing]
 * button moves under the words when [stackTrailing] is set.
 */
@Composable
fun NostosSettingRow(
    title: String,
    painter: Painter,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    danger: Boolean = false,
    stackTrailing: Boolean = false,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = NostosTheme.colors
    val stacked = stackTrailing && LocalDensity.current.fontScale >= NostosSizes.LARGE_TEXT_SCALE
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = NostosSizes.settingRowHeight)
                .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
                .padding(vertical = NostosSpacing.small),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(NostosSpacing.large),
    ) {
        Icon(
            painter = painter,
            contentDescription = null,
            modifier = Modifier.size(NostosSizes.navIconSize),
            tint = if (danger) colors.error else colors.muted,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (danger) colors.error else colors.text,
            )
            if (supporting != null) {
                Text(
                    text = supporting,
                    modifier = Modifier.padding(top = NostosSizes.choiceTextGap),
                    style = NostosType.detailMuted,
                    color = colors.muted,
                )
            }
            if (stacked && trailing != null) {
                Spacer(Modifier.height(NostosSpacing.small))
                trailing()
            }
        }
        if (!stacked) trailing?.invoke()
    }
}

/** The small mark at the end of a setting row that opens something. */
@Composable
fun SettingRowMark(painter: Painter) {
    Icon(
        painter = painter,
        contentDescription = null,
        modifier = Modifier.size(NostosSizes.choiceTrailSize),
        tint = NostosTheme.colors.lightText,
    )
}

/** A setting on one line: its name, what it is now, and a menu to change it. */
@Composable
fun NostosValueRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    painter: Painter? = null,
    menu: @Composable ColumnScope.(close: () -> Unit) -> Unit,
) {
    val colors = NostosTheme.colors
    var open by remember { mutableStateOf(false) }
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = NostosSizes.touchTarget)
                .clickable(role = Role.DropdownList, onClick = { open = true }),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (painter != null) {
            Icon(
                painter = painter,
                contentDescription = null,
                modifier = Modifier.size(NostosSizes.navIconSize),
                tint = colors.muted,
            )
            Spacer(Modifier.width(NostosSpacing.large))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = colors.text,
        )
        Spacer(Modifier.width(NostosSpacing.large))
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
            ) {
                Text(
                    text = value,
                    modifier = Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.muted,
                    textAlign = TextAlign.End,
                )
                Icon(
                    painter = painterResource(R.drawable.ic_caret_down),
                    contentDescription = null,
                    modifier = Modifier.size(NostosSizes.choiceTrailSize),
                    tint = colors.lightText,
                )
            }
            NostosMenu(expanded = open, onDismissRequest = { open = false }) {
                menu { open = false }
            }
        }
    }
}

/** Two choices on one line; with very large text they stack instead of squeezing. */
@Composable
fun NostosActionPair(
    first: @Composable () -> Unit,
    second: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (LocalDensity.current.fontScale >= NostosSizes.LARGE_TEXT_SCALE) {
        Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(NostosSpacing.small)) {
            first()
            second()
        }
    } else {
        Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(NostosSpacing.medium)) {
            Box(modifier = Modifier.weight(1f)) { first() }
            Box(modifier = Modifier.weight(1f)) { second() }
        }
    }
}

/** Lets a scrolling row run to the screen edge instead of stopping at the margin. */
internal fun Modifier.bleedEnd(margin: Dp): Modifier =
    layout { measurable, constraints ->
        val width = constraints.maxWidth + margin.roundToPx()
        val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
        layout(constraints.maxWidth, placeable.height) { placeable.placeRelative(0, 0) }
    }
