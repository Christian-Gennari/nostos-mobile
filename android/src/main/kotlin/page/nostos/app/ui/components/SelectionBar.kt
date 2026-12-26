package page.nostos.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import page.nostos.app.R
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType

private const val DISABLED_ACTION_ALPHA = 0.5f
private const val ACTIONS_PER_LINE = 4
private const val ACTIONS_PER_LINE_LARGE_TEXT = 2

/**
 * The one bar for working on several things at once: leave, how many are
 * ticked, select all, and one line of icon actions. Library, notes and topics
 * share it so selecting always looks and works the same.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NostosSelectionBar(
    countText: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    closeModifier: Modifier = Modifier,
    countModifier: Modifier = Modifier,
    selectAll: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit,
) {
    val colors = NostosTheme.colors
    val largeText = LocalDensity.current.fontScale >= NostosSizes.LARGE_TEXT_SCALE
    Column(modifier = modifier.fillMaxWidth().background(colors.surface)) {
        LineDivider()
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = NostosSpacing.screen)
                    .padding(bottom = NostosSpacing.small),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NostosIconButton(
                    painter = painterResource(R.drawable.ic_close),
                    contentDescription = stringResource(R.string.library_selection_close),
                    onClick = onClose,
                    modifier = closeModifier.offset(x = -NostosSizes.topBarIconInset),
                )
                Text(
                    text = countText,
                    modifier =
                        countModifier.weight(1f).semantics {
                            heading()
                            liveRegion = LiveRegionMode.Polite
                        },
                    style = NostosType.sectionLabel,
                    color = colors.text,
                )
                if (selectAll != null) selectAll()
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
                maxItemsInEachRow = if (largeText) ACTIONS_PER_LINE_LARGE_TEXT else ACTIONS_PER_LINE,
                content = { actions() },
            )
        }
    }
}

/** An icon over a short label: one choice in a selection bar or a reader panel. */
@Composable
fun NostosIconAction(
    label: String,
    painter: Painter,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    description: String = label,
    enabled: Boolean = true,
    danger: Boolean = false,
) {
    val colors = NostosTheme.colors
    val content = if (danger) colors.error else colors.text
    Column(
        modifier =
            modifier
                .heightIn(min = NostosSizes.touchTarget)
                .clip(RoundedCornerShape(NostosSizes.corner))
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .semantics(mergeDescendants = true) { contentDescription = description }
                .alpha(if (enabled) 1f else DISABLED_ACTION_ALPHA)
                .padding(vertical = NostosSpacing.xSmall),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall, Alignment.CenterVertically),
    ) {
        Icon(
            painter = painter,
            contentDescription = null,
            modifier = Modifier.size(NostosSizes.navIconSize),
            tint = content,
        )
        Text(
            text = label,
            style = NostosType.detailMuted,
            color = if (danger) colors.error else colors.muted,
            textAlign = TextAlign.Center,
        )
    }
}
