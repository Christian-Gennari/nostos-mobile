package page.nostos.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import page.nostos.app.R
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType

/** The web app's menu panel with a 12 dp corner, hairline border and soft shadow. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NostosMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = NostosTheme.colors
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        shape = RoundedCornerShape(NostosSizes.menuCorner),
        containerColor = colors.surface,
        tonalElevation = 0.dp,
        shadowElevation = NostosSizes.menuShadow,
        border = BorderStroke(NostosSpacing.hairline, colors.border),
    ) {
        Column(modifier = Modifier.padding(vertical = NostosSizes.menuInset)) {
            content()
        }
    }
}

/** A small section label at the top of a menu group. */
@Composable
fun NostosMenuLabel(
    text: String,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    Text(
        text = text,
        modifier =
            modifier.padding(
                start = NostosSpacing.medium,
                end = NostosSpacing.medium,
                top = NostosSpacing.small,
                bottom = NostosSpacing.xSmall,
            ),
        style = NostosType.menuLabel,
        color = colors.lightText,
    )
}

/** A quiet explanatory line inside a menu, such as an allowance or availability note. */
@Composable
fun NostosMenuNote(
    text: String,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    Text(
        text = text,
        modifier =
            modifier
                .widthIn(max = NostosSizes.menuNoteMaxWidth)
                .padding(
                    horizontal = NostosSpacing.medium,
                    vertical = NostosSpacing.xSmall,
                ),
        style = NostosType.detailMuted,
        color = colors.muted,
    )
}

/** A hairline between groups in a menu. */
@Composable
fun NostosMenuSeparator(modifier: Modifier = Modifier) {
    val colors = NostosTheme.colors
    Box(
        modifier =
            modifier
                .padding(vertical = NostosSpacing.xSmall)
                .fillMaxWidth()
                .height(NostosSpacing.hairline)
                .background(colors.border),
    )
}

/** A 48 dp menu row with 14 sp text and optional hint, check, icon and danger states. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NostosMenuItem(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    hint: String? = null,
    painter: Painter? = null,
    selected: Boolean? = null,
    danger: Boolean = false,
    enabled: Boolean = true,
) {
    val colors = NostosTheme.colors
    val itemColor = if (danger) colors.error else colors.text
    val disabledColor = colors.lightText
    val selectedState =
        if (selected != null) {
            stringResource(if (selected) R.string.settings_selected else R.string.state_not_selected)
        } else {
            null
        }
    DropdownMenuItem(
        text = {
            Column {
                Text(
                    text = text,
                    style = NostosType.menuItem,
                    color = if (enabled) itemColor else disabledColor,
                )
                if (hint != null) {
                    Text(
                        text = hint,
                        style = NostosType.detailMuted,
                        color = if (enabled) colors.muted else disabledColor,
                    )
                }
            }
        },
        onClick = onClick,
        modifier =
            modifier
                .heightIn(min = NostosSizes.menuItemHeight)
                .clip(RoundedCornerShape(NostosSizes.menuItemCorner))
                .semantics {
                    if (selected != null) {
                        this.selected = selected
                        if (selectedState != null) stateDescription = selectedState
                    }
                },
        leadingIcon =
            if (painter != null) {
                {
                    Icon(
                        painter = painter,
                        contentDescription = null,
                        modifier = Modifier.size(NostosSizes.iconSmall),
                        tint = if (enabled) itemColor else disabledColor,
                    )
                }
            } else {
                null
            },
        trailingIcon =
            if (selected == true) {
                {
                    Icon(
                        painter = painterResource(R.drawable.ic_check),
                        contentDescription = null,
                        modifier = Modifier.size(NostosSizes.iconSmall),
                        tint = if (enabled) itemColor else disabledColor,
                    )
                }
            } else {
                null
            },
        enabled = enabled,
        colors =
            MenuDefaults.itemColors(
                textColor = itemColor,
                leadingIconColor = itemColor,
                trailingIconColor = itemColor,
                disabledTextColor = disabledColor,
                disabledLeadingIconColor = disabledColor,
                disabledTrailingIconColor = disabledColor,
            ),
    )
}
