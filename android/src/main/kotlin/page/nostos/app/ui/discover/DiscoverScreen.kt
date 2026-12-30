package page.nostos.app.ui.discover

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import page.nostos.app.R
import page.nostos.app.ui.components.BackButton
import page.nostos.app.ui.components.DiscoverCover
import page.nostos.app.ui.components.EmptyState
import page.nostos.app.ui.components.LineDivider
import page.nostos.app.ui.components.LocalReducedMotion
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosChip
import page.nostos.app.ui.components.NostosSheet
import page.nostos.app.ui.components.NostosTextAction
import page.nostos.app.ui.components.NostosTopBarIconButton
import page.nostos.app.ui.components.QuietNotice
import page.nostos.app.ui.components.QuoteBlock
import page.nostos.app.ui.components.ScreenTitle
import page.nostos.app.ui.components.SectionHeading
import page.nostos.app.ui.components.adaptiveContentMaxWidth
import page.nostos.app.ui.components.rememberNostosHaptics
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.shared.repository.DiscoverPick
import page.nostos.shared.repository.DiscoverSection

private const val UPDATING_CONTENT_ALPHA = 0.56f
private const val META_SEPARATOR = " · "
private const val DESCRIPTION_LINES = 3
private const val TOPIC_SECTION = "topic:"
private const val COLLECTION_SECTION = "collection:"

/**
 * The books that the reader's own books and notes lead to, each with the reason
 * it is here. A row opens the book's page, where it can be added, found or
 * turned down, so this page holds nothing but books.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoverScreen(
    state: DiscoverUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onShowOthers: () -> Unit,
    onOpenPick: (DiscoverPick) -> Unit,
    onOpenCollections: () -> Unit,
    onCloseCollections: () -> Unit,
    onToggleCollection: (String) -> Unit,
    onStartOver: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    val targetAlpha = if (state.refreshing && state.loaded) UPDATING_CONTENT_ALPHA else 1f
    val animatedAlpha by animateFloatAsState(targetValue = targetAlpha, label = "discoverContentAlpha")
    val contentAlpha = if (LocalReducedMotion.current) targetAlpha else animatedAlpha
    val listState = rememberLazyListState()
    // Other books start at the top of the page.
    var turning by remember { mutableStateOf(false) }
    LaunchedEffect(turning, state.refreshing) {
        if (turning && !state.refreshing) {
            turning = false
            listState.scrollToItem(0)
        }
    }

    PullToRefreshBox(
        isRefreshing = state.refreshing && state.loaded,
        onRefresh = onRetry,
        modifier = modifier.fillMaxSize().background(colors.background),
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                state = listState,
                modifier =
                    Modifier
                        .widthIn(max = adaptiveContentMaxWidth())
                        .fillMaxSize()
                        .testTag("discover-list"),
                contentPadding =
                    PaddingValues(
                        start = NostosSpacing.screen,
                        end = NostosSpacing.screen,
                        top = NostosSpacing.xSmall,
                        bottom = NostosSpacing.xScreen,
                    ),
            ) {
                item(key = "discover-header") {
                    DiscoverHeader(state = state, onBack = onBack, onOpenCollections = onOpenCollections)
                }
                if (state.stale && state.loaded) {
                    item(key = "discover-stale") {
                        QuietNotice(
                            text = stringResource(R.string.discover_offline_notice),
                            modifier = Modifier.padding(top = NostosSpacing.small),
                        )
                    }
                }
                if (state.saveFailed) {
                    item(key = "discover-save-failed") {
                        QuietNotice(
                            text = stringResource(R.string.discover_change_failed),
                            modifier = Modifier.padding(top = NostosSpacing.small),
                        )
                    }
                }
                when {
                    !state.loaded && state.stale -> {
                        item(key = "discover-offline-empty") {
                            EmptyState(
                                title = stringResource(R.string.discover_offline_title),
                                body = stringResource(R.string.discover_offline_body),
                                modifier = Modifier.testTag("discover-empty"),
                            ) {
                                NostosButton(
                                    text = stringResource(R.string.action_try_again),
                                    onClick = onRetry,
                                    style = NostosButtonStyle.Outline,
                                )
                            }
                        }
                    }

                    !state.loaded -> {
                        item(key = "discover-loading") {
                            Text(
                                text =
                                    if (state.booksTotal > 0) {
                                        stringResource(
                                            R.string.discover_reading_books,
                                            state.booksRead,
                                            state.booksTotal,
                                        )
                                    } else {
                                        stringResource(R.string.discover_loading)
                                    },
                                modifier = Modifier.padding(top = NostosSpacing.xLarge),
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.muted,
                            )
                        }
                    }

                    !state.hasPicks -> {
                        item(key = "discover-no-picks") {
                            EmptyState(
                                title = stringResource(R.string.discover_empty_title),
                                body = stringResource(R.string.discover_empty_body),
                                modifier = Modifier.testTag("discover-empty"),
                            )
                        }
                    }

                    else -> {
                        state.spotlight?.let { ui ->
                            item(key = "discover-spotlight") {
                                LeadBook(
                                    pick = ui.pick,
                                    onClick = { onOpenPick(ui.pick) },
                                    modifier = Modifier.alpha(contentAlpha),
                                )
                            }
                        }
                        state.sections.forEach { section -> bookSection(section, state, contentAlpha, onOpenPick) }
                        item(key = "discover-others") {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(top = NostosSpacing.xLarge),
                                contentAlignment = Alignment.Center,
                            ) {
                                NostosButton(
                                    text = stringResource(R.string.discover_show_others),
                                    onClick = {
                                        turning = true
                                        onShowOthers()
                                    },
                                    modifier = Modifier.testTag("discover-others"),
                                    enabled = !state.refreshing,
                                    style = NostosButtonStyle.Outline,
                                )
                            }
                        }
                    }
                }
            }
            if (state.collectionsOpen) {
                CollectionsSheet(
                    state = state,
                    onClose = onCloseCollections,
                    onToggleCollection = onToggleCollection,
                    onStartOver = onStartOver,
                )
            }
        }
    }
}

private fun LazyListScope.bookSection(
    section: DiscoverSection,
    state: DiscoverUiState,
    contentAlpha: Float,
    onOpenPick: (DiscoverPick) -> Unit,
) {
    item(key = "discover-section-${section.id}") {
        SectionHeading(
            text = sectionTitle(section, state),
            modifier = Modifier.alpha(contentAlpha),
        )
    }
    itemsIndexed(
        items = section.picks,
        key = { _, pick -> "discover-${section.id}-${pick.key}" },
    ) { index, pick ->
        Column(modifier = Modifier.alpha(contentAlpha)) {
            if (index > 0) LineDivider()
            BookRow(pick = pick, onClick = { onOpenPick(pick) })
        }
    }
}

/** The app's own words for the sections it knows; the server's for any other. */
@Composable
private fun sectionTitle(
    section: DiscoverSection,
    state: DiscoverUiState,
): String {
    val collection =
        section.id
            .takeIf { it.startsWith(COLLECTION_SECTION) }
            ?.let { id -> state.collections.firstOrNull { it.id == id.removePrefix(COLLECTION_SECTION) } }
    return when {
        section.id == "cited" -> {
            stringResource(R.string.discover_section_cited)
        }

        section.id == "notes" -> {
            stringResource(R.string.discover_section_notes)
        }

        section.id == "authors" -> {
            stringResource(R.string.discover_section_authors)
        }

        section.id.startsWith(TOPIC_SECTION) -> {
            stringResource(R.string.discover_section_topic, section.id.removePrefix(TOPIC_SECTION))
        }

        collection != null -> {
            stringResource(R.string.discover_section_collection, collection.name)
        }

        else -> {
            section.title.ifBlank { stringResource(R.string.discover_section_more) }
        }
    }
}

@Composable
private fun DiscoverHeader(
    state: DiscoverUiState,
    onBack: () -> Unit,
    onOpenCollections: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        BackButton(onClick = onBack, modifier = Modifier.testTag("discover-back"))
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            ScreenTitle(text = stringResource(R.string.discover_title), modifier = Modifier.weight(1f))
            if (state.loaded && state.hasSettings) {
                NostosTopBarIconButton(
                    painter = painterResource(R.drawable.ic_sliders_horizontal),
                    contentDescription = stringResource(R.string.discover_collections),
                    onClick = onOpenCollections,
                    modifier = Modifier.testTag("discover-collections"),
                    showBadge = state.excludedCollectionIds.isNotEmpty(),
                )
            }
        }
        Text(
            text = stringResource(R.string.discover_subtitle),
            modifier = Modifier.padding(top = NostosSpacing.xSmall),
            style = MaterialTheme.typography.bodyMedium,
            color = NostosTheme.colors.muted,
        )
    }
}

/** Year and length on one quiet line, after the author. */
internal fun DiscoverPick.byline(): String =
    listOfNotNull(author, publishedDate, lengthLabel)
        .filter { it.isNotBlank() }
        .joinToString(META_SEPARATOR)

@Composable
internal fun PickCover(
    pick: DiscoverPick,
    modifier: Modifier = Modifier,
) {
    DiscoverCover(
        path = pick.coverUrl,
        cacheKey = "discover|${pick.key}|${pick.coverUrl.orEmpty()}",
        title = pick.title,
        author = pick.author.takeIf { it.isNotBlank() },
        modifier = modifier,
    )
}

@Composable
private fun LeadBook(
    pick: DiscoverPick,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onClick)
                .padding(vertical = NostosSpacing.large)
                .testTag("discover-spotlight"),
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            PickCover(pick, Modifier.width(NostosSizes.discoverSpotlightCoverWidth))
            Column(modifier = Modifier.weight(1f).padding(start = NostosSpacing.large)) {
                if (pick.why.isNotBlank()) {
                    Text(text = pick.why, style = NostosType.detailMuted, color = colors.muted)
                }
                Text(
                    text = pick.title,
                    modifier = Modifier.padding(top = NostosSpacing.small),
                    style = MaterialTheme.typography.headlineSmall,
                    color = colors.text,
                )
                Text(
                    text = pick.byline(),
                    modifier = Modifier.padding(top = NostosSpacing.xSmall),
                    style = NostosType.detailMuted,
                    color = colors.muted,
                )
            }
        }
        pick.description?.let { description ->
            Text(
                text = description,
                modifier = Modifier.padding(top = NostosSpacing.medium),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.text,
            )
        }
        pick.quote?.let { quote ->
            QuoteBlock(
                text = quote,
                modifier = Modifier.padding(top = NostosSpacing.medium),
                style = NostosType.readingBody,
            )
            Text(
                text = pick.quoteFrom.orEmpty(),
                modifier =
                    Modifier.padding(
                        start = NostosSizes.quoteRailPaddingStart,
                        top = NostosSpacing.xSmall,
                    ),
                style = NostosType.detailMuted,
                color = colors.muted,
            )
        }
    }
}

@Composable
private fun BookRow(
    pick: DiscoverPick,
    onClick: () -> Unit,
) {
    val colors = NostosTheme.colors
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onClick)
                .padding(vertical = NostosSpacing.medium)
                .testTag("discover-pick-${pick.key}"),
    ) {
        PickCover(pick, Modifier.width(NostosSizes.discoverRowCoverWidth))
        Column(modifier = Modifier.weight(1f).padding(start = NostosSpacing.medium)) {
            Text(text = pick.title, style = NostosType.cardTitle, color = colors.text)
            Text(
                text = pick.byline(),
                modifier = Modifier.padding(top = NostosSpacing.xSmall),
                style = NostosType.detailMuted,
                color = colors.muted,
            )
            pick.description?.let { description ->
                Text(
                    text = description,
                    modifier = Modifier.padding(top = NostosSpacing.small),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.text,
                    maxLines = DESCRIPTION_LINES,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (pick.why.isNotBlank()) {
                Text(
                    text = pick.why,
                    modifier = Modifier.padding(top = NostosSpacing.small),
                    style = NostosType.detailMuted,
                    color = colors.muted,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun CollectionsSheet(
    state: DiscoverUiState,
    onClose: () -> Unit,
    onToggleCollection: (String) -> Unit,
    onStartOver: () -> Unit,
) {
    val colors = NostosTheme.colors
    val haptics = rememberNostosHaptics()
    NostosSheet(
        onDismissRequest = onClose,
        modifier = Modifier.testTag("discover-collections-sheet"),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = NostosSpacing.screen)
                    .padding(bottom = NostosSpacing.xLarge),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.discover_collections),
                    modifier = Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall,
                    color = colors.text,
                )
                NostosTopBarIconButton(
                    painter = painterResource(R.drawable.ic_close),
                    contentDescription = stringResource(R.string.discover_close),
                    onClick = onClose,
                    modifier = Modifier.testTag("discover-collections-close"),
                    inset = NostosSpacing.none,
                )
            }
            if (state.collections.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.discover_collections_hint),
                    modifier = Modifier.padding(vertical = NostosSpacing.small),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.muted,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(NostosSizes.chipGap)) {
                    state.collections.forEach { collection ->
                        NostosChip(
                            label = collection.name,
                            selected = collection.id !in state.excludedCollectionIds,
                            onClick = {
                                haptics.tapSelection()
                                onToggleCollection(collection.id)
                            },
                            modifier = Modifier.testTag("discover-collection-${collection.id}"),
                        )
                    }
                }
            }
            if (state.dismissedCount > 0) {
                Spacer(Modifier.height(NostosSpacing.medium))
                Text(
                    text =
                        pluralStringResource(
                            R.plurals.discover_dismissed,
                            state.dismissedCount,
                            state.dismissedCount,
                        ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.muted,
                )
                NostosTextAction(
                    text = stringResource(R.string.discover_start_over),
                    onClick = onStartOver,
                    modifier = Modifier.testTag("discover-start-over"),
                )
            }
        }
    }
}
