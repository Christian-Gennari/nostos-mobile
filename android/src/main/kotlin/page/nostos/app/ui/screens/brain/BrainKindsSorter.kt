package page.nostos.app.ui.screens.brain

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import page.nostos.app.R
import page.nostos.app.ui.components.LineDivider
import page.nostos.app.ui.components.NostosActionRow
import page.nostos.app.ui.components.NostosCheckbox
import page.nostos.app.ui.components.NostosChip
import page.nostos.app.ui.components.NostosIconButton
import page.nostos.app.ui.components.NostosTextAction
import page.nostos.app.ui.components.rememberNostosHaptics
import page.nostos.app.ui.screens.notes.BrainTopicSummary
import page.nostos.app.ui.screens.notes.NotesViewModel
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.app.ui.theme.topicKindColor
import page.nostos.shared.repository.TopicKind

/** One topic row in the kinds sorter: a checkbox, name, note count and kind. */
@Composable
internal fun BrainSorterTopicRow(
    summary: BrainTopicSummary,
    checked: Boolean,
    canWriteTopics: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onOpenTopic: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    val topic = summary.topic
    Column(
        modifier = modifier.fillMaxWidth().testTag("brain-sorter-row-${topic.id}"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = NostosSpacing.xSmall),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (canWriteTopics) {
                val selectLabel = stringResource(R.string.brain_kinds_select_topic, topic.name)
                NostosCheckbox(
                    checked = checked,
                    onCheckedChange = onCheckedChange,
                    modifier =
                        Modifier
                            .semantics { contentDescription = selectLabel }
                            .testTag("brain-sorter-check-${topic.id}"),
                )
            }
            Column(
                modifier =
                    Modifier
                        .weight(1f)
                        .padding(horizontal = NostosSpacing.xSmall)
                        .clickable(role = Role.Button, onClick = onOpenTopic)
                        .semantics { role = Role.Button }
                        .testTag("brain-sorter-topic-${topic.id}")
                        .padding(vertical = NostosSpacing.xSmall),
            ) {
                Text(
                    text = topic.name,
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.text,
                )
                Text(
                    text = pluralStringResource(R.plurals.brain_topic_notes_count, summary.noteCount, summary.noteCount),
                    style = NostosType.detailMuted,
                    color = colors.lightText,
                )
            }
            BrainKindTag(
                kind = summary.kind,
                modifier = Modifier.padding(end = NostosSpacing.small),
            )
        }
        LineDivider()
    }
}

/** The sorter's kind and untyped filter chips. */
@Composable
internal fun BrainKindFilterRow(
    kinds: List<TopicKind>,
    selectedFilter: String?,
    onSelectFilter: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberNostosHaptics()
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NostosChip(
            label = stringResource(R.string.brain_kinds_sorter_all),
            selected = selectedFilter == null,
            onClick = {
                haptics.tapSelection()
                onSelectFilter(null)
            },
            modifier = Modifier.testTag("brain-kinds-filter-all"),
        )
        NostosChip(
            label = stringResource(R.string.brain_topic_kind_none),
            selected = selectedFilter == NotesViewModel.NO_KIND_FILTER,
            onClick = {
                haptics.tapSelection()
                onSelectFilter(NotesViewModel.NO_KIND_FILTER)
            },
            modifier = Modifier.testTag("brain-kinds-filter-none"),
        )
        kinds.forEach { kind ->
            NostosChip(
                label = kind.name,
                selected = selectedFilter == kind.id,
                onClick = {
                    haptics.tapSelection()
                    onSelectFilter(kind.id)
                },
                swatchBackground = topicKindColor(kind.colorKey),
                modifier = Modifier.testTag("brain-kinds-filter-${kind.id}"),
            )
        }
    }
}

/** The bar shown while topics are ticked in the kinds sorter. */
@Composable
internal fun BrainKindsSelectionBar(
    count: Int,
    onSetKind: () -> Unit,
    onClearKind: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .background(colors.surface)
                .testTag("brain-kinds-selection-bar"),
    ) {
        LineDivider()
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(start = NostosSpacing.screen, end = NostosSpacing.xSmall, top = NostosSpacing.xSmall),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = pluralStringResource(R.plurals.notes_selection_count, count, count),
                modifier =
                    Modifier
                        .weight(1f)
                        .semantics { liveRegion = LiveRegionMode.Polite }
                        .testTag("brain-kinds-selection-count"),
                style = MaterialTheme.typography.titleMedium,
                color = colors.text,
            )
            NostosIconButton(
                painter = painterResource(R.drawable.ic_close),
                contentDescription = stringResource(R.string.notes_selection_close),
                onClick = onClose,
                modifier = Modifier.testTag("brain-kinds-selection-close"),
                tint = colors.muted,
            )
        }
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = NostosSpacing.small, vertical = NostosSpacing.xSmall),
        ) {
            NostosActionRow {
                NostosTextAction(
                    text = stringResource(R.string.brain_kinds_set_kind),
                    onClick = onSetKind,
                    modifier = Modifier.testTag("brain-kinds-set-kind"),
                )
                NostosTextAction(
                    text = stringResource(R.string.brain_kinds_clear_kind),
                    onClick = onClearKind,
                    modifier = Modifier.testTag("brain-kinds-clear-kind"),
                )
            }
        }
    }
}
