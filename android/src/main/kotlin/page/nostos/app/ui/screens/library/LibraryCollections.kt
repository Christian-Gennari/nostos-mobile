package page.nostos.app.ui.screens.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import page.nostos.app.R
import page.nostos.app.ui.components.HelpNotice
import page.nostos.app.ui.components.LineDivider
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosCheckbox
import page.nostos.app.ui.components.NostosDialog
import page.nostos.app.ui.components.NostosIconButton
import page.nostos.app.ui.components.NostosListAction
import page.nostos.app.ui.components.NostosMenu
import page.nostos.app.ui.components.NostosMenuItem
import page.nostos.app.ui.components.NostosSheet
import page.nostos.app.ui.components.NostosTextAction
import page.nostos.app.ui.components.NostosTextField
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType

/** Picks the collections one book belongs to; changes apply at once and offline. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LibraryBookCollectionsSheet(
    state: BookCollectionsState,
    collections: List<CollectionNode>,
    onToggle: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = NostosTheme.colors
    NostosSheet(onDismissRequest = onDismiss) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .testTag("library-book-collections")
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = NostosSpacing.screen)
                    .padding(bottom = NostosSpacing.xScreen),
        ) {
            Text(
                text = stringResource(R.string.library_collections_label),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
                color = colors.text,
            )
            if (state.title.isNotBlank()) {
                Text(
                    text = state.title,
                    modifier = Modifier.padding(top = NostosSpacing.xSmall),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.muted,
                )
            }
            Spacer(Modifier.height(NostosSpacing.small))
            if (collections.isEmpty()) {
                Text(
                    text = stringResource(R.string.library_collections_empty),
                    modifier = Modifier.padding(vertical = NostosSpacing.medium),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.muted,
                )
            } else {
                collections.forEach { node ->
                    val checked = node.id in state.selectedIds
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = NostosSizes.touchTarget)
                                .testTag("book-collection-${node.id}")
                                .toggleable(
                                    value = checked,
                                    role = Role.Checkbox,
                                    onValueChange = { onToggle(node.id) },
                                ).padding(
                                    start = NostosSizes.collectionIndent * node.depth,
                                    top = NostosSpacing.xSmall,
                                    bottom = NostosSpacing.xSmall,
                                ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        NostosCheckbox(checked = checked, onCheckedChange = null)
                        Text(
                            text = node.name,
                            modifier = Modifier.padding(start = NostosSpacing.small),
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.text,
                        )
                    }
                }
            }
            Spacer(Modifier.height(NostosSpacing.large))
            NostosButton(
                text = stringResource(R.string.library_quick_done),
                onClick = onDismiss,
                modifier = Modifier.testTag("book-collections-done"),
            )
        }
    }
}

/** Manages collections: create at the top level or inside another, rename, move and delete. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LibraryCollectionsSheet(
    state: LibraryUiState,
    onDismiss: () -> Unit,
    onNewCollection: () -> Unit,
    onAddInside: (String) -> Unit,
    onRename: (String) -> Unit,
    onMove: (String) -> Unit,
    onDelete: (String) -> Unit,
    onDismissError: () -> Unit,
) {
    val colors = NostosTheme.colors
    NostosSheet(onDismissRequest = onDismiss) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .testTag("library-collections-sheet")
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = NostosSpacing.screen)
                    .padding(bottom = NostosSpacing.xScreen),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.library_collections_label),
                    modifier = Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall,
                    color = colors.text,
                )
                NostosTextAction(
                    text = stringResource(R.string.library_quick_done),
                    onClick = onDismiss,
                    modifier = Modifier.testTag("collections-done"),
                )
            }
            state.collectionError?.let { error ->
                HelpNotice(
                    title = collectionErrorText(error),
                    modifier = Modifier.padding(top = NostosSpacing.small).testTag("collection-error"),
                    danger = true,
                ) {
                    NostosTextAction(
                        text = stringResource(R.string.library_collection_error_dismiss),
                        onClick = onDismissError,
                    )
                }
            }
            NostosListAction(
                text = stringResource(R.string.library_collection_new),
                onClick = onNewCollection,
                painter = painterResource(R.drawable.ic_plus),
                modifier = Modifier.testTag("collections-new-root"),
            )
            if (state.collections.isEmpty()) {
                Text(
                    text = stringResource(R.string.library_collections_empty),
                    modifier = Modifier.padding(vertical = NostosSpacing.medium),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.muted,
                )
            } else {
                state.collections.forEach { node ->
                    CollectionManageRow(
                        node = node,
                        count = state.counts.collections[node.id] ?: 0,
                        onAddInside = { onAddInside(node.id) },
                        onRename = { onRename(node.id) },
                        onMove = { onMove(node.id) },
                        onDelete = { onDelete(node.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun CollectionManageRow(
    node: CollectionNode,
    count: Int,
    onAddInside: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = NostosTheme.colors
    val actionsLabel = stringResource(R.string.library_collection_actions, node.name)
    var menuOpen by remember { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = NostosSizes.touchTarget)
                    .padding(start = NostosSizes.collectionIndent * node.depth),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = node.name,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.text,
            )
            Text(
                text = count.toString(),
                modifier = Modifier.padding(end = NostosSpacing.small),
                style = NostosType.detailMuted,
                color = colors.lightText,
            )
            Box {
                NostosIconButton(
                    painter = painterResource(R.drawable.ic_more_vertical),
                    contentDescription = actionsLabel,
                    onClick = { menuOpen = true },
                    modifier = Modifier.testTag("collection-actions-${node.id}"),
                )
                NostosMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                ) {
                    NostosMenuItem(
                        text = stringResource(R.string.library_collection_add_inside),
                        onClick = {
                            menuOpen = false
                            onAddInside()
                        },
                        modifier = Modifier.testTag("collection-add-inside-${node.id}"),
                    )
                    NostosMenuItem(
                        text = stringResource(R.string.library_collection_rename_action),
                        onClick = {
                            menuOpen = false
                            onRename()
                        },
                        modifier = Modifier.testTag("collection-rename-${node.id}"),
                    )
                    NostosMenuItem(
                        text = stringResource(R.string.library_collection_move_action),
                        onClick = {
                            menuOpen = false
                            onMove()
                        },
                        modifier = Modifier.testTag("collection-move-${node.id}"),
                    )
                    NostosMenuItem(
                        text = stringResource(R.string.library_collection_delete),
                        onClick = {
                            menuOpen = false
                            onDelete()
                        },
                        danger = true,
                        modifier = Modifier.testTag("collection-delete-${node.id}"),
                    )
                }
            }
        }
        LineDivider()
    }
}

/** The create or rename collection dialog with inline validation. */
@Composable
internal fun LibraryCollectionEditorDialog(
    editor: CollectionEditorState,
    onNameChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val title =
        when (val mode = editor.mode) {
            is CollectionEditorMode.Create -> {
                val parentName = mode.parentName
                if (parentName.isNullOrBlank()) {
                    stringResource(R.string.library_collection_new)
                } else {
                    stringResource(R.string.library_collection_new_inside, parentName)
                }
            }

            is CollectionEditorMode.Rename -> {
                stringResource(R.string.library_collection_rename)
            }
        }
    val confirmText =
        when (editor.mode) {
            is CollectionEditorMode.Create -> stringResource(R.string.library_collection_create)
            is CollectionEditorMode.Rename -> stringResource(R.string.library_collection_save)
        }
    NostosDialog(
        title = title,
        body = "",
        confirmText = confirmText,
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        modifier = Modifier.testTag("collection-editor-dialog"),
        content = {
            NostosTextField(
                value = editor.name,
                onValueChange = onNameChange,
                label = stringResource(R.string.library_collection_name_label),
                placeholder = stringResource(R.string.library_collection_name_placeholder),
                isError = editor.error != null,
                supportingText = editor.error?.let { collectionFormErrorText(it) },
                modifier = Modifier.fillMaxWidth().testTag("collection-name-field"),
            )
        },
    )
}

/** Picks the new parent of a collection; the collection and its descendants are never offered. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LibraryCollectionMoveSheet(
    move: CollectionMoveState,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = NostosTheme.colors
    NostosSheet(onDismissRequest = onDismiss) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .testTag("library-collection-move")
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = NostosSpacing.screen)
                    .padding(bottom = NostosSpacing.xScreen),
        ) {
            Text(
                text = stringResource(R.string.library_collection_move_title, move.name),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
                color = colors.text,
            )
            Spacer(Modifier.height(NostosSpacing.small))
            move.destinations.forEach { destination ->
                val selected = destination.id == move.currentParentId
                val label =
                    if (destination.id == null) {
                        stringResource(R.string.library_collection_root)
                    } else {
                        destination.name
                    }
                val tag = if (destination.id == null) "move-destination-root" else "move-destination-${destination.id}"
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = NostosSizes.touchTarget)
                            .testTag(tag)
                            .selectable(
                                selected = selected,
                                role = Role.RadioButton,
                                onClick = { onSelect(destination.id) },
                            ).padding(
                                start = NostosSizes.collectionIndent * destination.depth,
                                top = NostosSpacing.small,
                                bottom = NostosSpacing.small,
                            ),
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
                            modifier = Modifier.size(NostosSizes.iconSmall),
                            tint = colors.text,
                        )
                    }
                }
                LineDivider()
            }
            Spacer(Modifier.height(NostosSpacing.medium))
            NostosButton(
                text = stringResource(R.string.action_cancel),
                onClick = onDismiss,
                style = NostosButtonStyle.Outline,
                modifier = Modifier.testTag("collection-move-cancel"),
            )
        }
    }
}

/** Confirms deleting a collection; its books stay in the library. */
@Composable
internal fun LibraryDeleteCollectionDialog(
    dialog: LibraryDialogState.DeleteCollection,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val title =
        if (dialog.name.isBlank()) {
            stringResource(R.string.library_collection_delete_generic)
        } else {
            stringResource(R.string.library_collection_delete_title, dialog.name)
        }
    val body =
        if (dialog.bookCount > 0) {
            stringResource(R.string.library_collection_delete_body) +
                " " +
                pluralStringResource(R.plurals.library_collection_delete_books, dialog.bookCount, dialog.bookCount)
        } else {
            stringResource(R.string.library_collection_delete_body)
        }
    NostosDialog(
        title = title,
        body = body,
        confirmText = stringResource(R.string.library_collection_delete),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        danger = true,
        modifier = Modifier.testTag("library-delete-collection-dialog"),
    )
}

@Composable
private fun collectionFormErrorText(error: CollectionFormError): String =
    when (error) {
        CollectionFormError.NameRequired -> {
            stringResource(R.string.library_collection_required)
        }

        is CollectionFormError.NameTaken -> {
            stringResource(R.string.library_collection_name_taken, error.name)
        }

        is CollectionFormError.Failed -> {
            error.message?.takeIf { it.isNotBlank() } ?: stringResource(R.string.library_collection_failed)
        }
    }

@Composable
private fun collectionErrorText(error: CollectionError): String =
    when (error) {
        CollectionError.HasChildren -> {
            stringResource(R.string.library_collection_has_children)
        }

        CollectionError.Cycle -> {
            stringResource(R.string.library_collection_cycle)
        }

        CollectionError.ParentMissing -> {
            stringResource(R.string.library_collection_parent_missing)
        }

        is CollectionError.NameTaken -> {
            stringResource(R.string.library_collection_name_conflict, error.name)
        }

        is CollectionError.Failed -> {
            error.message?.takeIf { it.isNotBlank() } ?: stringResource(R.string.library_collection_failed)
        }
    }
