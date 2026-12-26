package page.nostos.app.ui.screens.notes

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import page.nostos.app.R
import page.nostos.app.ui.components.NostosDialog
import page.nostos.app.ui.components.NostosIconAction
import page.nostos.app.ui.components.NostosSelectionBar
import page.nostos.app.ui.components.NostosTextAction
import page.nostos.app.ui.components.TopicPickerItem
import page.nostos.app.ui.components.TopicPickerSheet
import page.nostos.app.ui.components.rememberNostosHaptics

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
    NostosSelectionBar(
        countText = pluralStringResource(R.plurals.notes_selection_count, count, count),
        onClose = actions.onLeaveSelection,
        modifier = modifier.testTag("notes-selection-bar"),
        closeModifier = Modifier.testTag("notes-selection-close"),
        countModifier = Modifier.testTag("notes-selection-count"),
        selectAll = {
            NostosTextAction(
                text = stringResource(R.string.notes_selection_select_all),
                onClick = actions.onSelectAll,
                enabled = count < totalCount,
                modifier = Modifier.testTag("notes-select-all"),
            )
        },
    ) {
        NostosIconAction(
            label = stringResource(R.string.notes_selection_topic_short),
            description = stringResource(R.string.notes_selection_add_topic),
            painter = painterResource(R.drawable.ic_topic),
            onClick = { showTopicPicker = true },
            enabled = count > 0,
            modifier = Modifier.weight(1f).testTag("notes-add-topic"),
        )
        actions.onKeepInDocument?.let { keep ->
            NostosIconAction(
                label = stringResource(R.string.notes_selection_document_short),
                description = stringResource(R.string.documents_keep_action),
                painter = painterResource(R.drawable.ic_file_text),
                onClick = keep,
                enabled = count > 0,
                modifier = Modifier.weight(1f).testTag("notes-keep-in-document"),
            )
        }
        NostosIconAction(
            label = stringResource(R.string.notes_delete_action),
            painter = painterResource(R.drawable.ic_trash),
            onClick = { showDeleteDialog = true },
            enabled = count > 0,
            danger = true,
            modifier = Modifier.weight(1f).testTag("notes-delete-selected"),
        )
    }
}
