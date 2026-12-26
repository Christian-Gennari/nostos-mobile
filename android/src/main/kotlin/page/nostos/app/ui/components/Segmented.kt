package page.nostos.app.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import page.nostos.app.R
import page.nostos.app.navigation.BooksRootView
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType

/** A full-width segmented control with equal-width radio options in a 3 dp tray. */
@Composable
fun <T> NostosSegmented(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    val trayShape = RoundedCornerShape(NostosSizes.corner)
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .background(colors.hover, trayShape)
                .padding(NostosSizes.segmentInset)
                .selectableGroup(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEach { (value, label) ->
            val isSelected = value == selected
            val optionShape = RoundedCornerShape(NostosSizes.segmentOptionCorner)
            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .widthIn(min = NostosSizes.touchTarget)
                        .heightIn(min = NostosSizes.segmentOptionMinHeight)
                        .clip(optionShape)
                        .background(
                            if (isSelected) colors.controlActive else Color.Transparent,
                            optionShape,
                        ).then(
                            if (isSelected) {
                                Modifier.border(NostosSpacing.hairline, colors.border, optionShape)
                            } else {
                                Modifier
                            },
                        ).selectable(
                            selected = isSelected,
                            role = Role.RadioButton,
                            onClick = { onSelect(value) },
                        ).padding(
                            horizontal = NostosSizes.segmentPaddingHorizontal,
                            vertical = NostosSpacing.small,
                        ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = NostosType.segmentLabel,
                    color = if (isSelected) colors.text else colors.muted,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * In-page segmented switcher between Home (reading desk) and Library (full catalogue)
 * inside the unified Books destination, matching the web app's `BooksViewSwitch`.
 */
@Composable
fun BooksViewSwitch(
    active: BooksRootView,
    onSelect: (BooksRootView) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    val trayShape = RoundedCornerShape(NostosSizes.corner)
    val a11yLabel = stringResource(R.string.books_views_a11y)
    Box(
        modifier =
            modifier
                .testTag("books-view-switch")
                .semantics { contentDescription = a11yLabel },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier =
                Modifier
                    .matchParentSize()
                    .padding(vertical = NostosSizes.booksSwitchOuterInsetVertical)
                    .background(colors.hover, trayShape)
                    .border(NostosSpacing.hairline, colors.border, trayShape),
        )
        Row(
            modifier =
                Modifier
                    .selectableGroup()
                    .padding(horizontal = NostosSizes.segmentInset),
            horizontalArrangement = Arrangement.spacedBy(NostosSizes.booksSwitchGap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BooksViewSwitchOption(
                label = stringResource(R.string.nav_home),
                iconRes = R.drawable.ic_home,
                selectedIconRes = R.drawable.ic_home_filled,
                selected = active == BooksRootView.Home,
                onClick = { onSelect(BooksRootView.Home) },
                testTag = "books-view-home",
                modifier = Modifier.weight(1f, fill = false),
            )
            BooksViewSwitchOption(
                label = stringResource(R.string.nav_library),
                iconRes = R.drawable.ic_library,
                selectedIconRes = R.drawable.ic_library_filled,
                selected = active == BooksRootView.Library,
                onClick = { onSelect(BooksRootView.Library) },
                testTag = "books-view-library",
                modifier = Modifier.weight(1f, fill = false),
            )
        }
    }
}

@Composable
private fun BooksViewSwitchOption(
    label: String,
    @DrawableRes iconRes: Int,
    @DrawableRes selectedIconRes: Int,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    val optionShape = RoundedCornerShape(NostosSizes.segmentOptionCorner)
    val touchShape = RoundedCornerShape(NostosSizes.corner)
    val state = stringResource(if (selected) R.string.settings_selected else R.string.state_not_selected)
    Box(
        modifier =
            modifier
                .heightIn(min = NostosSizes.touchTarget)
                .widthIn(min = NostosSizes.touchTarget)
                .clip(touchShape)
                .selectable(
                    selected = selected,
                    role = Role.Tab,
                    onClick = onClick,
                ).semantics(mergeDescendants = true) {
                    stateDescription = state
                }.testTag(testTag)
                .padding(vertical = NostosSizes.booksSwitchOuterInsetVertical + NostosSizes.segmentInset),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier =
                Modifier
                    .heightIn(min = NostosSizes.booksSwitchPillMinHeight)
                    .then(
                        if (selected) {
                            Modifier
                                .shadow(NostosSizes.buttonShadow, optionShape, clip = false)
                                .background(colors.controlActive, optionShape)
                                .border(NostosSpacing.hairline, colors.border, optionShape)
                        } else {
                            Modifier
                        },
                    ).padding(
                        horizontal = NostosSizes.booksSwitchPaddingHorizontal,
                        vertical = NostosSpacing.xSmall,
                    ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(NostosSizes.booksSwitchIconGap),
        ) {
            Icon(
                painter = painterResource(if (selected) selectedIconRes else iconRes),
                contentDescription = null,
                modifier = Modifier.size(NostosSizes.booksSwitchIconSize),
                tint = if (selected) colors.text else colors.muted,
            )
            Text(
                text = label,
                style = if (selected) NostosType.segmentLabelSelected else NostosType.segmentLabel,
                color = if (selected) colors.text else colors.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** A settings section pill tab. */
@Composable
fun NostosTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    painter: Painter? = null,
) {
    val colors = NostosTheme.colors
    val shape = RoundedCornerShape(percent = 50)
    val state = stringResource(if (selected) R.string.settings_selected else R.string.state_not_selected)
    Box(
        modifier =
            modifier
                .heightIn(min = NostosSizes.touchTarget)
                .widthIn(min = NostosSizes.touchTarget)
                .clip(shape)
                .selectable(
                    selected = selected,
                    role = Role.Tab,
                    onClick = onClick,
                ).semantics { stateDescription = state },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier =
                Modifier
                    .heightIn(min = NostosSizes.tabPillHeight)
                    .background(if (selected) colors.surface else Color.Transparent, shape)
                    .then(
                        if (selected) {
                            Modifier.border(NostosSpacing.hairline, colors.text, shape)
                        } else {
                            Modifier
                        },
                    ).padding(
                        horizontal = NostosSpacing.large,
                        vertical = NostosSpacing.xSmall,
                    ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
        ) {
            if (painter != null) {
                Icon(
                    painter = painter,
                    contentDescription = null,
                    modifier = Modifier.size(NostosSizes.iconSmall),
                    tint = if (selected) colors.text else colors.muted,
                )
            }
            Text(
                text = label,
                style = NostosType.segmentLabel,
                color = if (selected) colors.text else colors.muted,
            )
        }
    }
}
