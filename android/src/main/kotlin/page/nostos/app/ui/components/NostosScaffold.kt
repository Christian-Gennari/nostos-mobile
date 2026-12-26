package page.nostos.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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
    color: Color = NostosTheme.colors.border,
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
                    contentDescription = null,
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
    onClick: (() -> Unit)? = null,
) {
    val colors = NostosTheme.colors
    val shape = RoundedCornerShape(percent = 50)
    val pill: @Composable (Modifier) -> Unit = { pillModifier ->
        Box(
            modifier =
                pillModifier
                    .clip(shape)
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
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (kind != null && kind.name.isNotBlank()) {
                    Text(
                        text = kind.name,
                        style = NostosType.detailMuted,
                        color = colors.lightText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
    if (onClick != null) {
        Box(
            modifier =
                modifier
                    .heightIn(min = NostosSizes.touchTarget)
                    .widthIn(min = NostosSizes.touchTarget)
                    .clickable(role = Role.Button, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            pill(Modifier)
        }
    } else {
        pill(modifier)
    }
}

/** A calm centred empty state: what is missing and the next step. */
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
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_nostos_mark),
            contentDescription = null,
            modifier = Modifier.size(NostosSizes.emptyStateMarkSize),
            tint = colors.faint,
        )
        Spacer(Modifier.height(NostosSpacing.large))
        Text(
            text = title,
            style = NostosType.emptyMessage,
            color = colors.text,
            textAlign = TextAlign.Center,
        )
        Text(
            text = body,
            modifier = Modifier.padding(top = NostosSpacing.small),
            style = NostosType.emptyDetail,
            color = colors.lightText,
            textAlign = TextAlign.Center,
        )
        if (action != null) {
            Spacer(Modifier.height(NostosSpacing.xLarge))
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
    showStudio: Boolean = true,
    askSelected: Boolean = false,
    onAskClick: (() -> Unit)? = null,
    accountProfile: AccountDockProfile? = null,
    accountSelected: Boolean = false,
    onAccountClick: (() -> Unit)? = null,
) {
    val colors = NostosTheme.colors
    val destinations = TopLevelDestination.visible(showStudio)
    val leading = destinations.take(2)
    val trailing = destinations.drop(2)
    Row(modifier = modifier.fillMaxHeight().testTag("nostos-navigation-rail")) {
        Column(
            modifier =
                Modifier
                    .width(NostosSizes.navRailWidth)
                    .fillMaxHeight()
                    .background(colors.dockSurface)
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(vertical = NostosSpacing.medium),
            verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            leading.forEach { destination ->
                NavRailDestinationItem(
                    destination = destination,
                    selected = !askSelected && !accountSelected && currentDestination.isIn(destination),
                    onClick = { onSelect(destination) },
                )
            }
            if (onAskClick != null) {
                NavAskItem(
                    selected = askSelected,
                    onClick = onAskClick,
                    modifier = Modifier.fillMaxWidth().padding(vertical = NostosSpacing.small),
                )
            }
            trailing.forEach { destination ->
                NavRailDestinationItem(
                    destination = destination,
                    selected = !askSelected && !accountSelected && currentDestination.isIn(destination),
                    onClick = { onSelect(destination) },
                )
            }
            if (onAccountClick != null) {
                Spacer(Modifier.weight(1f))
                NavAccountItem(
                    profile = accountProfile,
                    selected = accountSelected,
                    onClick = onAccountClick,
                    modifier = Modifier.fillMaxWidth().padding(vertical = NostosSpacing.small),
                )
            }
        }
        Box(
            modifier =
                Modifier
                    .width(NostosSpacing.hairline)
                    .fillMaxHeight()
                    .background(colors.dockBorder),
        )
    }
}

@Composable
private fun NavRailDestinationItem(
    destination: TopLevelDestination,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = NostosTheme.colors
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
                    onClick = onClick,
                ).semantics(mergeDescendants = true) {
                    contentDescription = label
                    stateDescription = state
                }.padding(vertical = NostosSpacing.small)
                .testTag("nostos-nav-${destination.name.lowercase()}"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        NavIconPill(
            selected = selected,
            iconRes = if (selected) destination.selectedIcon else destination.icon,
            tint = if (selected) colors.text else colors.muted,
        )
        Spacer(Modifier.height(NostosSizes.navLabelGap))
        Text(
            text = label,
            style = if (selected) NostosType.navLabelSelected else MaterialTheme.typography.labelMedium,
            color = if (selected) colors.text else colors.muted,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * The phone bottom navigation bar matching the Nostos mobile web dock:
 * Books | Brain | Ask (centered brand-accent pill) | Studio | You (account popup).
 * When Studio or Ask is unavailable, the remaining slots keep equal weights cleanly.
 */
@Composable
fun NostosNavigationBar(
    currentDestination: NavDestination?,
    onSelect: (TopLevelDestination) -> Unit,
    modifier: Modifier = Modifier,
    showStudio: Boolean = true,
    askSelected: Boolean = false,
    onAskClick: (() -> Unit)? = null,
    accountProfile: AccountDockProfile? = null,
    accountSelected: Boolean = false,
    onAccountClick: (() -> Unit)? = null,
) {
    val colors = NostosTheme.colors
    val destinations = TopLevelDestination.visible(showStudio)
    val leading = destinations.take(2)
    val trailing = destinations.drop(2)
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .background(colors.dockSurface)
                .testTag("nostos-navigation-bar"),
    ) {
        HorizontalDivider(thickness = NostosSpacing.hairline, color = colors.dockBorder)
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .heightIn(min = NostosSizes.navBarHeight)
                    .padding(horizontal = NostosSpacing.xSmall, vertical = NostosSizes.navBarVerticalPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            leading.forEach { destination ->
                NavBarDestinationItem(
                    destination = destination,
                    selected = !askSelected && !accountSelected && currentDestination.isIn(destination),
                    onClick = { onSelect(destination) },
                    modifier = Modifier.weight(1f),
                )
            }
            if (onAskClick != null) {
                NavAskItem(
                    selected = askSelected,
                    onClick = onAskClick,
                    modifier = Modifier.weight(1f),
                )
            }
            trailing.forEach { destination ->
                NavBarDestinationItem(
                    destination = destination,
                    selected = !askSelected && !accountSelected && currentDestination.isIn(destination),
                    onClick = { onSelect(destination) },
                    modifier = Modifier.weight(1f),
                )
            }
            if (onAccountClick != null) {
                NavAccountItem(
                    profile = accountProfile,
                    selected = accountSelected,
                    onClick = onAccountClick,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun NavBarDestinationItem(
    destination: TopLevelDestination,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    val label = stringResource(destination.label)
    val state = stringResource(if (selected) R.string.settings_selected else R.string.state_not_selected)
    Column(
        modifier =
            modifier
                .heightIn(min = NostosSizes.touchTarget)
                .clip(RoundedCornerShape(NostosSizes.navItemCorner))
                .selectable(
                    selected = selected,
                    role = Role.Tab,
                    onClick = onClick,
                ).semantics(mergeDescendants = true) {
                    contentDescription = label
                    stateDescription = state
                }.padding(vertical = NostosSizes.navItemPaddingVertical)
                .testTag("nostos-nav-${destination.name.lowercase()}"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        NavIconPill(
            selected = selected,
            iconRes = if (selected) destination.selectedIcon else destination.icon,
            tint = if (selected) colors.text else colors.muted,
        )
        Spacer(Modifier.height(NostosSizes.navLabelGap))
        Text(
            text = label,
            style = if (selected) NostosType.navLabelSelected else MaterialTheme.typography.labelMedium,
            color = if (selected) colors.text else colors.muted,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun NavIconPill(
    selected: Boolean,
    iconRes: Int,
    tint: Color,
) {
    val colors = NostosTheme.colors
    val shape = RoundedCornerShape(percent = 50)
    Box(
        modifier =
            Modifier
                .size(width = NostosSizes.navPillWidth, height = NostosSizes.navPillHeight)
                .background(
                    if (selected) colors.dockPill else Color.Transparent,
                    shape,
                ).then(
                    if (selected) {
                        Modifier.border(NostosSpacing.hairline, colors.dockBorder, shape)
                    } else {
                        Modifier
                    },
                ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            modifier = Modifier.size(NostosSizes.navIconSize),
            tint = tint,
        )
    }
}

@Composable
private fun NavAskItem(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    val label = stringResource(R.string.nav_ask)
    val fullLabel = stringResource(R.string.ask_nostos)
    val state = stringResource(if (selected) R.string.settings_selected else R.string.state_not_selected)
    val shape = RoundedCornerShape(percent = 50)
    val pillBackground = if (selected) colors.accentFill else colors.accent.copy(alpha = 0.14f)
    val pillBorder = if (selected) colors.accentFill else colors.accent.copy(alpha = 0.28f)
    val iconTint =
        if (selected) {
            colors.onAccentFill
        } else {
            colors.accent
        }
    Column(
        modifier =
            modifier
                .heightIn(min = NostosSizes.touchTarget)
                .clip(RoundedCornerShape(NostosSizes.navItemCorner))
                .clickable(
                    role = Role.Button,
                    onClickLabel = fullLabel,
                    onClick = onClick,
                ).semantics(mergeDescendants = true) {
                    contentDescription = fullLabel
                    stateDescription = state
                }.padding(vertical = NostosSizes.navItemPaddingVertical)
                .testTag("nostos-nav-ask"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier =
                Modifier
                    .size(width = NostosSizes.navPillWidth, height = NostosSizes.navPillHeight)
                    .background(pillBackground, shape)
                    .border(NostosSpacing.hairline, pillBorder, shape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_sparkle_filled),
                contentDescription = null,
                modifier = Modifier.size(NostosSizes.navAskIconSize),
                tint = iconTint,
            )
        }
        Spacer(Modifier.height(NostosSizes.navLabelGap))
        Text(
            text = label,
            style = NostosType.navLabelSelected,
            color = colors.accent,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun NavAccountItem(
    profile: AccountDockProfile?,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    val label = stringResource(R.string.nav_account)
    val openLabel = stringResource(R.string.nav_account_open)
    val state = stringResource(if (selected) R.string.settings_selected else R.string.state_not_selected)
    val shape = RoundedCornerShape(percent = 50)
    Column(
        modifier =
            modifier
                .heightIn(min = NostosSizes.touchTarget)
                .clip(RoundedCornerShape(NostosSizes.navItemCorner))
                .clickable(
                    role = Role.Button,
                    onClickLabel = openLabel,
                    onClick = onClick,
                ).semantics(mergeDescendants = true) {
                    contentDescription = label
                    stateDescription = state
                }.padding(vertical = NostosSizes.navItemPaddingVertical)
                .testTag("nostos-nav-account"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier =
                Modifier
                    .size(width = NostosSizes.navPillWidth, height = NostosSizes.navPillHeight)
                    .background(
                        if (selected) colors.dockPill else Color.Transparent,
                        shape,
                    ).then(
                        if (selected) {
                            Modifier.border(NostosSpacing.hairline, colors.dockBorder, shape)
                        } else {
                            Modifier
                        },
                    ),
            contentAlignment = Alignment.Center,
        ) {
            AccountAvatar(
                profile = profile,
                size = 24.dp,
                highlighted = selected,
            )
        }
        Spacer(Modifier.height(NostosSizes.navLabelGap))
        Text(
            text = label,
            style = if (selected) NostosType.navLabelSelected else MaterialTheme.typography.labelMedium,
            color = if (selected) colors.text else colors.muted,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun NavDestination?.isIn(destination: TopLevelDestination): Boolean = this?.hierarchy?.any(destination.matches) == true
