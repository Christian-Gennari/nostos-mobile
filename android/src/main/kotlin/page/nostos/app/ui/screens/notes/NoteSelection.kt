package page.nostos.app.ui.screens.notes

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import page.nostos.app.R
import page.nostos.app.ui.components.LineDivider
import page.nostos.app.ui.components.NostosActionRow
import page.nostos.app.ui.components.NostosDialog
import page.nostos.app.ui.components.NostosIconButton
import page.nostos.app.ui.components.NostosTextAction
import page.nostos.app.ui.components.TopicPickerItem
import page.nostos.app.ui.components.TopicPickerSheet
import page.nostos.app.ui.components.rememberNostosHaptics
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme

/** The actions a note list offers while notes can be ticked. */
data class NoteSelectionActions(
    val onToggleSelecting: () -> Unit = {},
    val onStartSelecting: (String) -> Unit = {},
    val onSetSelected: (String, Boolean) -> Unit = { _, _ -> },
    val onSelectAll: () -> Unit = {},
    val onAddTopic: (String) -> Unit = {},
    val onCreateTopic: (String) -> Unit = {},
    val onDeleteSelected: () -> Unit = {},
    val onLeaveSelection: () -> Unit = {},
    val onKeepInDocument: (() -> Unit)? = null,
)

/**
 * The bar shown while notes are ticked: the count, Select all, Add topic,
 * Delete and close. It sits below the list, so it never covers the last row
 * or the bottom bar, and Back leaves selection.
 */
@Composable
fun NoteSelectionBar(
    count: Int,
    totalCount: Int,
    topics: List<TopicPickerItem>,
    actions: NoteSelectionActions,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    val haptics = rememberNostosHaptics()
    var showTopicPicker by rememberSaveable { mutableStateOf(false) }
    var showDeleteDialog by rememberSaveable { mutableStateOf(false) }
    BackHandler(onBack = actions.onLeaveSelection)
    if (showTopicPicker) {
        TopicPickerSheet(
            topics = topics,
            title = stringResource(R.string.notes_selection_add_topic_title),
            onChoose = { topicId ->
                showTopicPicker = false
                actions.onAddTopic(topicId)
            },
            onCreate = { name ->
                showTopicPicker = false
                actions.onCreateTopic(name)
            },
            onDismiss = { showTopicPicker = false },
            modifier = Modifier.testTag("notes-add-topic-sheet"),
        )
    }
    if (showDeleteDialog && count > 0) {
        NostosDialog(
            title = pluralStringResource(R.plurals.notes_selection_delete_title, count, count),
            body = stringResource(R.string.notes_selection_delete_body),
            confirmText = pluralStringResource(R.plurals.notes_selection_delete_confirm, count, count),
            danger = true,
            onConfirm = {
                showDeleteDialog = false
                haptics.confirmAction()
                actions.onDeleteSelected()
            },
            onDismiss = { showDeleteDialog = false },
            modifier = Modifier.testTag("notes-delete-selected-dialog"),
        )
    }
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .background(colors.surface)
                .testTag("notes-selection-bar"),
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
                        .testTag("notes-selection-count"),
                style = MaterialTheme.typography.titleMedium,
                color = colors.text,
            )
            NostosIconButton(
                painter = painterResource(R.drawable.ic_close),
                contentDescription = stringResource(R.string.notes_selection_close),
                onClick = actions.onLeaveSelection,
                modifier = Modifier.testTag("notes-selection-close"),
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
                    text = stringResource(R.string.notes_selection_select_all),
                    onClick = actions.onSelectAll,
                    enabled = count < totalCount,
                    modifier = Modifier.testTag("notes-select-all"),
                )
                NostosTextAction(
                    text = stringResource(R.string.notes_selection_add_topic),
                    onClick = { showTopicPicker = true },
                    enabled = count > 0,
                    modifier = Modifier.testTag("notes-add-topic"),
                )
                actions.onKeepInDocument?.let { keep ->
                    NostosTextAction(
                        text = stringResource(R.string.documents_keep_action),
                        onClick = keep,
                        enabled = count > 0,
                        modifier = Modifier.testTag("notes-keep-in-document"),
                    )
                }
                NostosTextAction(
                    text = stringResource(R.string.notes_delete_action),
                    onClick = { showDeleteDialog = true },
                    enabled = count > 0,
                    danger = true,
                    modifier = Modifier.testTag("notes-delete-selected"),
                )
            }
        }
    }
}
