package page.nostos.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hierarchy
import page.nostos.app.R
import page.nostos.app.navigation.TopLevelDestination
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.app.ui.theme.topicKindColor
import page.nostos.shared.repository.TopicKind

/** A scrolling, width-capped screen with the design's 24 dp side margin. */
@Composable
fun NostosScreen(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = NostosTheme.colors
    Box(
        modifier = modifier.fillMaxSize().background(colors.background),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier =
                Modifier
                    .widthIn(max = adaptiveContentMaxWidth())
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = NostosSpacing.screen)
                    .padding(top = NostosSpacing.xLarge, bottom = NostosSpacing.xScreen),
            content = content,
        )
    }
}

/** The one main heading of a screen. */
@Composable
fun ScreenTitle(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        modifier = modifier.semantics { heading() },
        style = MaterialTheme.typography.headlineLarge,
        color = NostosTheme.colors.text,
    )
}

/** A section label inside a screen; it is not a second screen heading. */
@Composable
fun SectionHeading(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        modifier =
            modifier
                .padding(top = NostosSpacing.xLarge, bottom = NostosSpacing.small)
                .semantics { heading() },
        style = MaterialTheme.typography.titleMedium,
        color = NostosTheme.colors.text,
    )
}

@Composable
fun LineDivider(
    modifier: Modifier = Modifier,
    color: androidx.compose.ui.graphics.Color = NostosTheme.colors.border,
) {
    HorizontalDivider(
        modifier = modifier,
        thickness = NostosSpacing.hairline,
        color = color,
    )
}

@Composable
fun DetailRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = label,
            modifier = Modifier.padding(top = NostosSpacing.medium),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.muted,
        )
        Spacer(Modifier.padding(top = NostosSpacing.xSmall))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge,
            color = colors.text,
        )
        LineDivider(modifier = Modifier.padding(top = NostosSpacing.medium))
    }
}

@Composable
fun SelectableRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    val state = stringResource(if (selected) R.string.settings_selected else R.string.state_not_selected)
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .selectable(
                        selected = selected,
                        onClick = onClick,
                        role = Role.RadioButton,
                    ).heightIn(min = NostosSizes.touchTarget)
                    .semantics { stateDescription = state }
                    .padding(vertical = NostosSpacing.medium),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.text,
            )
            if (selected) {
                Icon(
                    painter = painterResource(R.drawable.ic_check),
                    contentDescription = stringResource(R.string.settings_selected),
                    tint = colors.text,
                )
            }
        }
        LineDivider()
    }
}

/** A capsule pill for a topic name under a note, matching the web app's topic chip. */
@Composable
fun TopicLabel(
    name: String,
    modifier: Modifier = Modifier,
    kind: TopicKind? = null,
) {
    val colors = NostosTheme.colors
    val shape = RoundedCornerShape(percent = 50)
    Box(
        modifier =
            modifier
                .background(colors.surfaceAlt, shape)
                .border(NostosSpacing.hairline, colors.border, shape)
                .padding(
                    horizontal = NostosSizes.topicLabelPaddingHorizontal,
                    vertical = NostosSizes.topicLabelPaddingVertical,
                ),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
        ) {
            if (kind != null) {
                Box(
                    modifier =
                        Modifier
                            .size(NostosSizes.badgeSize)
                            .background(topicKindColor(kind.colorKey), RoundedCornerShape(percent = 50)),
                )
            }
            Text(
                text = name,
                style = NostosType.detailMuted,
                color = colors.muted,
            )
            if (kind != null && kind.name.isNotBlank()) {
                Text(
                    text = kind.name,
                    style = NostosType.detailMuted,
                    color = colors.lightText,
                )
            }
        }
    }
}

/** A calm empty state: what is missing and the next step. */
@Composable
fun EmptyState(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    val colors = NostosTheme.colors
    Column(
        modifier = modifier.fillMaxWidth().padding(top = NostosSpacing.xScreen),
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_nostos_mark),
            contentDescription = null,
            modifier =
                Modifier
                    .offset(x = -NostosSizes.emptyMarkInset)
                    .size(NostosSizes.emptyMarkSize),
            tint = colors.lightText,
        )
        Spacer(Modifier.padding(top = NostosSpacing.large))
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = colors.text,
        )
        Text(
            text = body,
            modifier = Modifier.padding(top = NostosSpacing.small),
            style = MaterialTheme.typography.bodyLarge,
            color = colors.muted,
        )
        if (action != null) {
            Spacer(Modifier.padding(top = NostosSpacing.xLarge))
            action()
        }
    }
}

/** The calm typographic rail for tablets and unfolded foldables. */
@Composable
fun NostosNavigationRail(
    currentDestination: NavDestination?,
    onSelect: (TopLevelDestination) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    Row(modifier = modifier.fillMaxHeight().testTag("nostos-navigation-rail")) {
        Column(
            modifier =
                Modifier
                    .width(NostosSizes.navRailWidth)
                    .fillMaxHeight()
                    .background(colors.dockSurface)
                    .padding(vertical = NostosSpacing.medium),
            verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            TopLevelDestination.entries.forEach { destination ->
                val selected = currentDestination.isIn(destination)
                val label = stringResource(destination.label)
                val state = stringResource(if (selected) R.string.settings_selected else R.string.state_not_selected)
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = NostosSizes.touchTarget)
                            .selectable(
                                selected = selected,
                                role = Role.Tab,
                                onClick = { onSelect(destination) },
                            ).semantics(mergeDescendants = true) {
                                contentDescription = label
                                stateDescription = state
                            }.padding(vertical = NostosSpacing.small),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(
                        modifier =
                            Modifier
                                .size(width = 56.dp, height = 32.dp)
                                .background(
                                    if (selected) colors.dockPill else androidx.compose.ui.graphics.Color.Transparent,
                                    RoundedCornerShape(percent = 50),
                                ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter =
                                painterResource(
                                    if (selected) destination.selectedIcon else destination.icon,
                                ),
                            contentDescription = null,
                            modifier = Modifier.size(NostosSizes.iconMedium),
                            tint = if (selected) colors.text else colors.muted,
                        )
                    }
                    Spacer(Modifier.padding(top = NostosSpacing.xSmall))
                    Text(
                        text = label,
                        style = if (selected) NostosType.navLabelSelected else MaterialTheme.typography.labelMedium,
                        color = if (selected) colors.text else colors.muted,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
        Box(
            modifier =
                Modifier
                    .width(NostosSpacing.hairline)
                    .fillMaxHeight()
                    .background(colors.border),
        )
    }
}

/** The phone bottom navigation bar with four places. */
@Composable
fun NostosNavigationBar(
    currentDestination: NavDestination?,
    onSelect: (TopLevelDestination) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    Column(modifier = modifier) {
        HorizontalDivider(thickness = NostosSpacing.hairline, color = colors.border)
        NavigationBar(
            modifier = Modifier.testTag("nostos-navigation-bar"),
            containerColor = colors.dockSurface,
            contentColor = colors.text,
        ) {
            TopLevelDestination.entries.forEach { destination ->
                val selected = currentDestination.isIn(destination)
                val label = stringResource(destination.label)
                NavigationBarItem(
                    selected = selected,
                    onClick = { onSelect(destination) },
                    icon = {
                        Icon(
                            painter = painterResource(if (selected) destination.selectedIcon else destination.icon),
                            contentDescription = null,
                        )
                    },
                    label = {
                        Text(
                            text = label,
                            style = if (selected) NostosType.navLabelSelected else MaterialTheme.typography.labelMedium,
                        )
                    },
                    colors =
                        NavigationBarItemDefaults.colors(
                            selectedIconColor = colors.text,
                            selectedTextColor = colors.text,
                            indicatorColor = colors.dockPill,
                            unselectedIconColor = colors.muted,
                            unselectedTextColor = colors.muted,
                        ),
                )
            }
        }
    }
}

private fun NavDestination?.isIn(destination: TopLevelDestination): Boolean = this?.hierarchy?.any(destination.matches) == true
