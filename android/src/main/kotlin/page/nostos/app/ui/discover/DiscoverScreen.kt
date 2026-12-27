package page.nostos.app.ui.discover

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import page.nostos.app.R
import page.nostos.app.ui.components.BackButton
import page.nostos.app.ui.components.DiscoverCover
import page.nostos.app.ui.components.EmptyState
import page.nostos.app.ui.components.LineDivider
import page.nostos.app.ui.components.LocalReducedMotion
import page.nostos.app.ui.components.NostosActionRow
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosCheckbox
import page.nostos.app.ui.components.NostosChip
import page.nostos.app.ui.components.NostosCompactButton
import page.nostos.app.ui.components.NostosDialog
import page.nostos.app.ui.components.NostosIconButton
import page.nostos.app.ui.components.NostosSegmented
import page.nostos.app.ui.components.NostosSheet
import page.nostos.app.ui.components.NostosSwitch
import page.nostos.app.ui.components.NostosTextAction
import page.nostos.app.ui.components.NostosTopBarIconButton
import page.nostos.app.ui.components.QuietNotice
import page.nostos.app.ui.components.ScreenTitle
import page.nostos.app.ui.components.SectionHeading
import page.nostos.app.ui.components.adaptiveContentMaxWidth
import page.nostos.app.ui.components.coverDescription
import page.nostos.app.ui.components.rememberNostosHaptics
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.shared.repository.DiscoverMood
import page.nostos.shared.repository.DiscoverPick

private const val UPDATING_CONTENT_ALPHA = 0.56f

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoverScreen(
    state: DiscoverUiState,
    onBack: () -> Unit,
    onSelectMood: (DiscoverMood) -> Unit,
    onRefresh: () -> Unit,
    onOpenTune: () -> Unit,
    onCloseTune: () -> Unit,
    onSetUseLibrary: (Boolean) -> Unit,
    onSetUseNotes: (Boolean) -> Unit,
    onSetIncludeShelves: (Boolean) -> Unit,
    onSetInstantOnly: (Boolean) -> Unit,
    onSetIncludeAudio: (Boolean) -> Unit,
    onToggleCollectionExcluded: (String) -> Unit,
    onResetPreferences: () -> Unit,
    onSavePick: (DiscoverPick, Boolean) -> Unit,
    onDismissPick: (DiscoverPick) -> Unit,
    onOpenBook: (String) -> Unit,
    onOpenToRead: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    val reducedMotion = LocalReducedMotion.current
    var confirmReset by rememberSaveable { mutableStateOf(false) }
    val targetAlpha = if (state.refreshing && state.loaded) UPDATING_CONTENT_ALPHA else 1f
    val contentAlpha by
        animateFloatAsState(
            targetValue = targetAlpha,
            label = "discoverContentAlpha",
        )
    val effectiveContentAlpha = if (reducedMotion) targetAlpha else contentAlpha

    PullToRefreshBox(
        isRefreshing = state.refreshing && state.loaded,
        onRefresh = onRefresh,
        modifier = modifier.fillMaxSize().background(colors.background),
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier =
                    Modifier
                        .widthIn(max = adaptiveContentMaxWidth())
                        .fillMaxSize(),
            ) {
                LazyColumn(
                    modifier = Modifier.weight(1f).testTag("discover-list"),
                    contentPadding =
                        PaddingValues(
                            start = NostosSpacing.screen,
                            end = NostosSpacing.screen,
                            top = NostosSpacing.xSmall,
                            bottom = NostosSpacing.xScreen,
                        ),
                ) {
                    item(key = "discover-header") {
                        DiscoverHeader(
                            state = state,
                            onBack = onBack,
                            onRefresh = onRefresh,
                            onOpenTune = onOpenTune,
                            onSelectMood = onSelectMood,
                        )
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
                                text = stringResource(R.string.discover_save_failed),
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
                                        onClick = onRefresh,
                                        style = NostosButtonStyle.Outline,
                                    )
                                }
                            }
                        }

                        !state.loaded -> {
                            if (state.refreshing) {
                                item(key = "discover-loading") {
                                    Text(
                                        text = stringResource(R.string.discover_loading),
                                        modifier = Modifier.padding(top = NostosSpacing.xLarge),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = colors.muted,
                                    )
                                }
                            }
                        }

                        !state.hasPicks -> {
                            item(key = "discover-no-picks") {
                                EmptyState(
                                    title = stringResource(R.string.discover_empty_title),
                                    body = stringResource(R.string.discover_empty_body),
                                    modifier = Modifier.testTag("discover-empty"),
                                ) {
                                    NostosButton(
                                        text = stringResource(R.string.discover_reset_preferences),
                                        onClick = { confirmReset = true },
                                        style = NostosButtonStyle.Outline,
                                    )
                                }
                            }
                        }

                        else -> {
                            state.spotlight?.let { pick ->
                                item(key = "discover-spotlight") {
                                    SpotlightSection(
                                        ui = pick,
                                        onSave = onSavePick,
                                        onDismiss = onDismissPick,
                                        onOpenBook = onOpenBook,
                                        onOpenToRead = onOpenToRead,
                                        modifier = Modifier.alpha(effectiveContentAlpha),
                                    )
                                }
                            }
                            if (state.table.isNotEmpty()) {
                                item(key = "discover-table-heading") {
                                    SectionHeading(
                                        text = stringResource(R.string.discover_more_on_the_table),
                                        modifier = Modifier.alpha(effectiveContentAlpha),
                                    )
                                }
                                itemsIndexed(
                                    items = state.table,
                                    key = { _, ui -> "discover-pick-${ui.pick.key}" },
                                ) { index, ui ->
                                    Column(modifier = Modifier.alpha(effectiveContentAlpha)) {
                                        if (index > 0) LineDivider()
                                        DiscoverTableRow(
                                            ui = ui,
                                            onSave = onSavePick,
                                            onDismiss = onDismissPick,
                                            onOpenBook = onOpenBook,
                                            onOpenToRead = onOpenToRead,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (
                        state.loaded &&
                        state.preferences.includeShelves &&
                        state.waitingOnShelves.isNotEmpty()
                    ) {
                        item(key = "discover-shelves-heading") {
                            SectionHeading(
                                text = stringResource(R.string.discover_waiting_on_shelves),
                                modifier = Modifier.alpha(effectiveContentAlpha),
                            )
                        }
                        itemsIndexed(
                            items = state.waitingOnShelves,
                            key = { index, shelf ->
                                "discover-shelf-$index-${shelf.pick.kind}-" +
                                    "${shelf.pick.bookId ?: shelf.pick.readingListEntryId ?: shelf.pick.title}"
                            },
                        ) { index, shelf ->
                            Column(modifier = Modifier.alpha(effectiveContentAlpha)) {
                                if (index > 0) LineDivider()
                                val opensBook = shelf.pick.kind == "library" && shelf.bookId?.isNotBlank() == true
                                ShelfRow(
                                    ui = shelf,
                                    onClick = {
                                        if (opensBook) onOpenBook(shelf.bookId.orEmpty()) else onOpenToRead()
                                    },
                                )
                            }
                        }
                    }
                }
            }
            if (state.tuneOpen) {
                DiscoverTuneSheet(
                    state = state,
                    onClose = onCloseTune,
                    onSetUseLibrary = onSetUseLibrary,
                    onSetUseNotes = onSetUseNotes,
                    onSetIncludeShelves = onSetIncludeShelves,
                    onSetInstantOnly = onSetInstantOnly,
                    onSetIncludeAudio = onSetIncludeAudio,
                    onToggleCollectionExcluded = onToggleCollectionExcluded,
                    onRequestReset = { confirmReset = true },
                )
            }
        }
    }
    if (confirmReset) {
        NostosDialog(
            title = stringResource(R.string.discover_reset_title),
            body = stringResource(R.string.discover_reset_body),
            confirmText = stringResource(R.string.discover_reset_confirm),
            onConfirm = {
                confirmReset = false
                onResetPreferences()
            },
            onDismiss = { confirmReset = false },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DiscoverHeader(
    state: DiscoverUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onOpenTune: () -> Unit,
    onSelectMood: (DiscoverMood) -> Unit,
) {
    val colors = NostosTheme.colors
    val freshStart = !state.preferences.useLibrary || (state.loaded && !state.usingLibrarySignals)
    Column(modifier = Modifier.fillMaxWidth()) {
        BackButton(onClick = onBack, modifier = Modifier.testTag("discover-back"))
        val tuneButton: @Composable () -> Unit = {
            NostosTopBarIconButton(
                painter = painterResource(R.drawable.ic_sliders_horizontal),
                contentDescription = stringResource(R.string.discover_tune_preferences),
                onClick = onOpenTune,
                modifier = Modifier.testTag("discover-tune"),
                showBadge = state.customizationCount > 0,
            )
        }
        val refreshButton: @Composable () -> Unit = {
            NostosTopBarIconButton(
                painter = painterResource(R.drawable.ic_refresh),
                contentDescription = stringResource(R.string.discover_refresh_picks),
                onClick = onRefresh,
                modifier = Modifier.testTag("discover-refresh"),
                enabled = !state.refreshing,
            )
        }
        if (LocalDensity.current.fontScale >= NostosSizes.LARGE_TEXT_SCALE) {
            ScreenTitle(text = stringResource(R.string.discover_title))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tuneButton()
                refreshButton()
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ScreenTitle(
                    text = stringResource(R.string.discover_title),
                    modifier = Modifier.weight(1f),
                )
                tuneButton()
                refreshButton()
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = NostosSpacing.xSmall),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text =
                    stringResource(
                        if (freshStart) {
                            R.string.discover_subtitle_fresh
                        } else {
                            R.string.discover_subtitle_library
                        },
                    ),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.muted,
            )
            if (state.refreshing) {
                Text(
                    text = stringResource(R.string.discover_updating),
                    style = NostosType.detailMuted,
                    color = colors.lightText,
                )
            }
        }
        Spacer(Modifier.height(NostosSpacing.small))
        val largeText = LocalDensity.current.fontScale >= NostosSizes.LARGE_TEXT_SCALE
        FlowRow(
            modifier = Modifier.fillMaxWidth().testTag("discover-moods"),
            horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
            verticalArrangement =
                Arrangement.spacedBy(
                    if (largeText) NostosSpacing.small else NostosSpacing.none,
                ),
        ) {
            DiscoverMood.entries.forEach { mood ->
                NostosChip(
                    label = moodLabel(mood),
                    selected = state.selectedMood == mood,
                    onClick = { onSelectMood(mood) },
                    modifier = Modifier.testTag("discover-mood-${mood.wire}"),
                )
            }
        }
    }
}

@Composable
private fun moodLabel(mood: DiscoverMood): String =
    stringResource(
        when (mood) {
            DiscoverMood.All -> R.string.discover_mood_all
            DiscoverMood.Short -> R.string.discover_mood_short
            DiscoverMood.Atmospheric -> R.string.discover_mood_atmospheric
            DiscoverMood.Essays -> R.string.discover_mood_essays
            DiscoverMood.Audio -> R.string.discover_mood_audio
        },
    )

@Composable
private fun freeEditionLabel(pick: DiscoverPick): String =
    stringResource(
        if (pick.mediaKind.equals("audiobook", ignoreCase = true)) {
            R.string.discover_free_audiobook
        } else {
            R.string.discover_free_ebook
        },
    )

@Composable
private fun SpotlightSection(
    ui: DiscoverPickUi,
    onSave: (DiscoverPick, Boolean) -> Unit,
    onDismiss: (DiscoverPick) -> Unit,
    onOpenBook: (String) -> Unit,
    onOpenToRead: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    val pick = ui.pick
    val shape = RoundedCornerShape(NostosSizes.surfaceCorner)
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(top = NostosSpacing.medium)
                .background(colors.surface, shape)
                .border(NostosSpacing.hairline, colors.border, shape)
                .padding(NostosSpacing.large)
                .testTag("discover-spotlight"),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(modifier = Modifier.fillMaxWidth()) {
                DiscoverCover(
                    path = pick.coverUrl,
                    cacheKey = "discover|${pick.key}|${pick.coverUrl.orEmpty()}",
                    title = pick.title,
                    author = pick.author.takeIf { it.isNotBlank() },
                    modifier =
                        Modifier
                            .align(Alignment.Center)
                            .width(NostosSizes.discoverSpotlightCoverWidth),
                    contentDescription = coverDescription(pick.title, pick.author.takeIf { it.isNotBlank() }),
                )
                NostosIconButton(
                    painter = painterResource(R.drawable.ic_close),
                    contentDescription = stringResource(R.string.discover_dismiss_pick),
                    onClick = { onDismiss(pick) },
                    modifier = Modifier.align(Alignment.TopEnd).testTag("discover-spotlight-dismiss"),
                    tint = colors.lightText,
                )
            }
            Spacer(Modifier.height(NostosSpacing.large))
            Text(
                text = stringResource(R.string.discover_start_here),
                style = NostosType.menuLabel,
                color = colors.accent,
            )
            if (pick.signal.isNotBlank()) {
                Text(
                    text = pick.signal,
                    modifier = Modifier.padding(top = NostosSpacing.xSmall),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.muted,
                )
            }
            Text(
                text = pick.title,
                modifier = Modifier.padding(top = NostosSpacing.small),
                style = MaterialTheme.typography.headlineSmall,
                color = colors.text,
            )
            if (pick.author.isNotBlank()) {
                Text(
                    text = pick.author,
                    modifier = Modifier.padding(top = NostosSpacing.xSmall),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.muted,
                )
            }
            val meta = joinMetaLine(pick.lengthLabel, pick.formatLabel, pick.sourceLabel)
            if (meta.isNotEmpty()) {
                Text(
                    text = meta,
                    modifier = Modifier.padding(top = NostosSpacing.small),
                    style = NostosType.detailMuted,
                    color = colors.lightText,
                )
            }
            if (pick.isInstantDownload) {
                Text(
                    text = freeEditionLabel(pick),
                    modifier = Modifier.padding(top = NostosSpacing.xSmall),
                    style = NostosType.detailMuted,
                    color = colors.accent,
                )
            }
            if (pick.why.isNotBlank()) {
                Text(
                    text = pick.why,
                    modifier = Modifier.padding(top = NostosSpacing.medium),
                    style = NostosType.readingBody,
                    color = colors.text,
                )
            }
            Spacer(Modifier.height(NostosSpacing.medium))
            PickActions(
                ui = ui,
                prominent = true,
                testTagPrefix = "discover-spotlight",
                onSave = onSave,
                onOpenBook = onOpenBook,
                onOpenToRead = onOpenToRead,
            )
        }
    }
}

@Composable
private fun DiscoverTableRow(
    ui: DiscoverPickUi,
    onSave: (DiscoverPick, Boolean) -> Unit,
    onDismiss: (DiscoverPick) -> Unit,
    onOpenBook: (String) -> Unit,
    onOpenToRead: () -> Unit,
) {
    val colors = NostosTheme.colors
    val pick = ui.pick
    val prefix = "discover-pick-${pick.key}"
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(vertical = NostosSpacing.large)
                .testTag(prefix),
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            DiscoverCover(
                path = pick.coverUrl,
                cacheKey = "discover|${pick.key}|${pick.coverUrl.orEmpty()}",
                title = pick.title,
                author = pick.author.takeIf { it.isNotBlank() },
                modifier = Modifier.width(NostosSizes.discoverRowCoverWidth),
                contentDescription = coverDescription(pick.title, pick.author.takeIf { it.isNotBlank() }),
            )
            Spacer(Modifier.width(NostosSpacing.medium))
            Column(modifier = Modifier.weight(1f)) {
                if (pick.signal.isNotBlank()) {
                    Text(
                        text = pick.signal,
                        style = NostosType.detailMuted,
                        color = colors.lightText,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = pick.title,
                    modifier = Modifier.padding(top = NostosSpacing.xSmall),
                    style = NostosType.cardTitle,
                    color = colors.text,
                )
                if (pick.author.isNotBlank()) {
                    Text(
                        text = pick.author,
                        modifier = Modifier.padding(top = NostosSpacing.xSmall),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted,
                    )
                }
                val meta = tableMetaLine(pick)
                if (meta.isNotEmpty()) {
                    Text(
                        text = meta,
                        modifier = Modifier.padding(top = NostosSpacing.xSmall),
                        style = NostosType.detailMuted,
                        color = colors.lightText,
                    )
                }
                if (pick.isInstantDownload) {
                    Text(
                        text = freeEditionLabel(pick),
                        modifier = Modifier.padding(top = NostosSpacing.xSmall),
                        style = NostosType.detailMuted,
                        color = colors.accent,
                    )
                }
            }
            NostosIconButton(
                painter = painterResource(R.drawable.ic_close),
                contentDescription = stringResource(R.string.discover_dismiss_pick),
                onClick = { onDismiss(pick) },
                modifier = Modifier.testTag("$prefix-dismiss"),
                tint = colors.lightText,
            )
        }
        if (pick.why.isNotBlank()) {
            Text(
                text = pick.why,
                modifier = Modifier.padding(top = NostosSpacing.medium),
                style = NostosType.readingBody,
                color = colors.text,
            )
        }
        Spacer(Modifier.height(NostosSpacing.small))
        PickActions(
            ui = ui,
            prominent = false,
            testTagPrefix = prefix,
            onSave = onSave,
            onOpenBook = onOpenBook,
            onOpenToRead = onOpenToRead,
        )
    }
}

@Composable
private fun tableMetaLine(pick: DiscoverPick): String {
    val length = pick.lengthLabel?.trim().orEmpty()
    val includeFormat =
        length.isEmpty() ||
            (
                pick.mediaKind.equals("audiobook", ignoreCase = true) &&
                    !pick.isInstantDownload &&
                    !length.contains("audio", ignoreCase = true)
            )
    return if (includeFormat) {
        joinMetaLine(pick.lengthLabel, pick.formatLabel, pick.sourceLabel)
    } else {
        joinMetaLine(pick.lengthLabel, pick.sourceLabel)
    }
}

@Composable
private fun PickActions(
    ui: DiscoverPickUi,
    prominent: Boolean,
    testTagPrefix: String,
    onSave: (DiscoverPick, Boolean) -> Unit,
    onOpenBook: (String) -> Unit,
    onOpenToRead: () -> Unit,
) {
    val haptics = rememberNostosHaptics()
    val pick = ui.pick
    val ownedBookId = ui.ownedBookId
    NostosActionRow {
        if (ownedBookId != null) {
            NostosCompactButton(
                text = stringResource(R.string.discover_open_in_library),
                onClick = { onOpenBook(ownedBookId) },
                modifier = Modifier.testTag("$testTagPrefix-open-library"),
                style = if (prominent) NostosButtonStyle.Primary else NostosButtonStyle.Outline,
            )
        } else {
            if (ui.tier == DiscoverPickTier.NextUp) {
                SavedTierAction(
                    text = stringResource(R.string.discover_in_next_up),
                    onClick = onOpenToRead,
                    modifier = Modifier.testTag("$testTagPrefix-save-next"),
                )
            } else {
                NostosCompactButton(
                    text =
                        stringResource(
                            if (ui.tier == DiscoverPickTier.Someday) {
                                R.string.discover_move_next_up
                            } else {
                                R.string.discover_save_next_up
                            },
                        ),
                    onClick = {
                        haptics.confirmAction()
                        onSave(pick, true)
                    },
                    modifier = Modifier.testTag("$testTagPrefix-save-next"),
                    style = if (prominent) NostosButtonStyle.Primary else NostosButtonStyle.Outline,
                )
            }
            if (ui.tier == DiscoverPickTier.Someday) {
                SavedTierAction(
                    text = stringResource(R.string.discover_in_someday),
                    onClick = onOpenToRead,
                    modifier = Modifier.testTag("$testTagPrefix-save-someday"),
                )
            } else {
                NostosCompactButton(
                    text =
                        if (prominent) {
                            stringResource(R.string.discover_save_someday)
                        } else {
                            stringResource(R.string.toread_section_later)
                        },
                    onClick = {
                        haptics.confirmAction()
                        onSave(pick, false)
                    },
                    modifier = Modifier.testTag("$testTagPrefix-save-someday"),
                    style = if (prominent) NostosButtonStyle.Outline else NostosButtonStyle.Quiet,
                )
            }
        }
    }
}

@Composable
private fun SavedTierAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    val shape = RoundedCornerShape(NostosSizes.corner)
    val fill = lerp(colors.surface, colors.accent, NostosSizes.CHIP_SELECTED_FILL_ALPHA)
    val borderColor = colors.accent.copy(alpha = NostosSizes.CHIP_SELECTED_BORDER_ALPHA)
    Box(
        modifier =
            modifier
                .heightIn(min = NostosSizes.touchTarget)
                .clip(shape)
                .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier =
                Modifier
                    .heightIn(min = NostosSizes.buttonCompactHeight)
                    .background(fill, shape)
                    .border(NostosSpacing.hairline, borderColor, shape)
                    .padding(horizontal = NostosSizes.buttonCompactPaddingHorizontal, vertical = NostosSpacing.small),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_check),
                contentDescription = null,
                modifier = Modifier.size(NostosSizes.iconSmall),
                tint = colors.accent,
            )
            Text(
                text = text,
                style = NostosType.buttonCompact,
                color = colors.accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ShelfRow(
    ui: DiscoverShelfUi,
    onClick: () -> Unit,
) {
    val colors = NostosTheme.colors
    val pick = ui.pick
    val label =
        if (pick.kind == "library" && !ui.bookId.isNullOrBlank()) {
            stringResource(R.string.toread_open_book, pick.title)
        } else {
            stringResource(R.string.discover_open_to_read)
        }
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = NostosSizes.touchTarget)
                .clickable(
                    onClickLabel = label,
                    role = Role.Button,
                    onClick = onClick,
                ).semantics(mergeDescendants = true) { role = Role.Button }
                .padding(vertical = NostosSpacing.medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DiscoverCover(
            path = pick.coverUrl,
            cacheKey =
                "shelf|${pick.kind}|${pick.bookId.orEmpty()}|${pick.coverVersion.orEmpty()}|" +
                    pick.coverUrl.orEmpty(),
            title = pick.title,
            author = pick.author?.takeIf { it.isNotBlank() },
            modifier = Modifier.width(NostosSizes.discoverShelfCoverWidth),
            contentDescription = coverDescription(pick.title, pick.author?.takeIf { it.isNotBlank() }),
        )
        Spacer(Modifier.width(NostosSpacing.medium))
        Column(modifier = Modifier.weight(1f)) {
            if (pick.originLabel.isNotBlank()) {
                Text(
                    text = pick.originLabel,
                    style = NostosType.detailMuted,
                    color = colors.lightText,
                )
            }
            Text(
                text = pick.title,
                modifier = Modifier.padding(top = NostosSpacing.xSmall),
                style = NostosType.cardTitle,
                color = colors.text,
            )
            val author = pick.author?.takeIf { it.isNotBlank() }
            if (author != null) {
                Text(
                    text = author,
                    modifier = Modifier.padding(top = NostosSpacing.xSmall),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.muted,
                )
            }
            if (pick.why.isNotBlank()) {
                Text(
                    text = pick.why,
                    modifier = Modifier.padding(top = NostosSpacing.xSmall),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(NostosSpacing.small))
        Icon(
            painter = painterResource(R.drawable.ic_arrow_right),
            contentDescription = null,
            modifier = Modifier.size(NostosSizes.iconSmall),
            tint = colors.lightText,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DiscoverTuneSheet(
    state: DiscoverUiState,
    onClose: () -> Unit,
    onSetUseLibrary: (Boolean) -> Unit,
    onSetUseNotes: (Boolean) -> Unit,
    onSetIncludeShelves: (Boolean) -> Unit,
    onSetInstantOnly: (Boolean) -> Unit,
    onSetIncludeAudio: (Boolean) -> Unit,
    onToggleCollectionExcluded: (String) -> Unit,
    onRequestReset: () -> Unit,
) {
    val colors = NostosTheme.colors
    val haptics = rememberNostosHaptics()
    val preferences = state.preferences
    NostosSheet(
        onDismissRequest = onClose,
        modifier = Modifier.testTag("discover-tune-sheet"),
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
                    text = stringResource(R.string.discover_tune_title),
                    modifier = Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall,
                    color = colors.text,
                )
                NostosTopBarIconButton(
                    painter = painterResource(R.drawable.ic_close),
                    contentDescription = stringResource(R.string.discover_tune_close),
                    onClick = onClose,
                    modifier = Modifier.testTag("discover-tune-close"),
                    inset = NostosSpacing.none,
                )
            }
            Spacer(Modifier.height(NostosSpacing.medium))
            Text(
                text = stringResource(R.string.discover_tune_lens),
                style = NostosType.fieldLabel,
                color = colors.muted,
            )
            Spacer(Modifier.height(NostosSpacing.xSmall))
            NostosSegmented(
                options =
                    listOf(
                        true to stringResource(R.string.discover_lens_library),
                        false to stringResource(R.string.discover_lens_fresh),
                    ),
                selected = preferences.useLibrary,
                onSelect = { library ->
                    haptics.tapSelection()
                    onSetUseLibrary(library)
                },
                modifier = Modifier.testTag("discover-lens"),
            )
            Spacer(Modifier.height(NostosSpacing.large))
            TuneSwitchRow(
                label = stringResource(R.string.discover_tune_use_notes),
                hint = stringResource(R.string.discover_tune_use_notes_hint),
                checked = preferences.useNotes,
                enabled = preferences.useLibrary,
                onCheckedChange = { checked ->
                    haptics.tapSelection()
                    onSetUseNotes(checked)
                },
                testTag = "discover-switch-notes",
            )
            TuneSwitchRow(
                label = stringResource(R.string.discover_tune_include_shelves),
                hint = stringResource(R.string.discover_tune_include_shelves_hint),
                checked = preferences.includeShelves,
                onCheckedChange = { checked ->
                    haptics.tapSelection()
                    onSetIncludeShelves(checked)
                },
                testTag = "discover-switch-shelves",
            )
            TuneSwitchRow(
                label = stringResource(R.string.discover_tune_instant_only),
                hint = stringResource(R.string.discover_tune_instant_only_hint),
                checked = preferences.instantOnly,
                onCheckedChange = { checked ->
                    haptics.tapSelection()
                    onSetInstantOnly(checked)
                },
                testTag = "discover-switch-instant",
            )
            TuneSwitchRow(
                label = stringResource(R.string.discover_tune_include_audio),
                hint = stringResource(R.string.discover_tune_include_audio_hint),
                checked = preferences.includeAudio,
                onCheckedChange = { checked ->
                    haptics.tapSelection()
                    onSetIncludeAudio(checked)
                },
                testTag = "discover-switch-audio",
            )
            if (preferences.useLibrary && state.collections.isNotEmpty()) {
                Spacer(Modifier.height(NostosSpacing.large))
                Text(
                    text = stringResource(R.string.discover_tune_exclude_collections),
                    style = NostosType.fieldLabel,
                    color = colors.muted,
                )
                Text(
                    text = stringResource(R.string.discover_tune_exclude_collections_hint),
                    modifier = Modifier.padding(top = NostosSpacing.xSmall),
                    style = NostosType.detailMuted,
                    color = colors.lightText,
                )
                Spacer(Modifier.height(NostosSpacing.small))
                state.collections.forEach { collection ->
                    val checked = collection.id in preferences.excludedCollectionIds
                    TuneCheckboxRow(
                        label = collection.name,
                        bookCount = collection.bookCount,
                        checked = checked,
                        onCheckedChange = {
                            haptics.tapSelection()
                            onToggleCollectionExcluded(collection.id)
                        },
                        testTag = "discover-collection-${collection.id}",
                    )
                }
            }
            Spacer(Modifier.height(NostosSpacing.large))
            LineDivider()
            Spacer(Modifier.height(NostosSpacing.small))
            val statusText =
                if (preferences.dismissedCount > 0) {
                    pluralStringResource(
                        R.plurals.discover_tune_dismissed,
                        preferences.dismissedCount,
                        preferences.dismissedCount,
                    )
                } else {
                    stringResource(R.string.discover_tune_live)
                }
            val largeText = LocalDensity.current.fontScale >= NostosSizes.LARGE_TEXT_SCALE
            if (largeText) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = statusText,
                        style = NostosType.detailMuted,
                        color = colors.lightText,
                    )
                    NostosTextAction(
                        text = stringResource(R.string.discover_reset_to_defaults),
                        onClick = onRequestReset,
                        modifier = Modifier.testTag("discover-reset"),
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = statusText,
                        modifier = Modifier.weight(1f),
                        style = NostosType.detailMuted,
                        color = colors.lightText,
                    )
                    NostosTextAction(
                        text = stringResource(R.string.discover_reset_to_defaults),
                        onClick = onRequestReset,
                        modifier = Modifier.testTag("discover-reset"),
                    )
                }
            }
        }
    }
}

@Composable
private fun TuneSwitchRow(
    label: String,
    hint: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
    enabled: Boolean = true,
) {
    val colors = NostosTheme.colors
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = NostosSizes.touchTarget)
                .toggleable(
                    value = checked,
                    enabled = enabled,
                    role = Role.Switch,
                    onValueChange = onCheckedChange,
                ).testTag(testTag)
                .padding(vertical = NostosSpacing.xSmall),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(NostosSpacing.medium),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = if (enabled) colors.text else colors.lightText,
            )
            Text(
                text = hint,
                modifier = Modifier.padding(top = NostosSpacing.xSmall),
                style = NostosType.detailMuted,
                color = if (enabled) colors.muted else colors.lightText,
            )
        }
        NostosSwitch(
            checked = checked,
            onCheckedChange = null,
            enabled = enabled,
        )
    }
}

@Composable
private fun TuneCheckboxRow(
    label: String,
    bookCount: Int,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
) {
    val colors = NostosTheme.colors
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = NostosSizes.touchTarget)
                .toggleable(
                    value = checked,
                    role = Role.Checkbox,
                    onValueChange = onCheckedChange,
                ).testTag(testTag)
                .padding(vertical = NostosSpacing.xSmall),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
    ) {
        NostosCheckbox(
            checked = checked,
            enabled = true,
            onCheckedChange = null,
        )
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
            color = colors.text,
        )
        if (bookCount > 0) {
            Text(
                text = bookCount.toString(),
                style = NostosType.detailMuted,
                color = colors.lightText,
            )
        }
    }
}

@Composable
private fun joinMetaLine(vararg parts: String?): String {
    val present = parts.mapNotNull { it?.trim() }.filter { it.isNotEmpty() }
    if (present.isEmpty()) return ""
    var joined = present.first()
    for (index in 1 until present.size) {
        joined = stringResource(R.string.book_meta_join, joined, present[index])
    }
    return joined
}
