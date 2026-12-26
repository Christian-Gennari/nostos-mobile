package page.nostos.app.ui.screens.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import page.nostos.app.R
import page.nostos.app.ui.components.NostosDialog
import page.nostos.app.ui.components.NostosIconAction
import page.nostos.app.ui.components.NostosMenu
import page.nostos.app.ui.components.NostosMenuItem
import page.nostos.app.ui.components.NostosMenuSeparator
import page.nostos.app.ui.components.NostosSelectionBar
import page.nostos.app.ui.components.NostosTextAction
import page.nostos.app.ui.theme.NostosSizes

/** The Select-mode bar: how many books are ticked and the bulk actions. */
@Composable
internal fun LibrarySelectionBar(
    selectedCount: Int,
    collections: List<CollectionNode>,
    inCollection: Boolean,
    canEditBooks: Boolean,
    canDeleteBooks: Boolean,
    onSelectAll: () -> Unit,
    onAddToCollection: (String) -> Unit,
    onRemoveFromCollection: () -> Unit,
    onMarkFinished: () -> Unit,
    onDelete: () -> Unit,
    onLeave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var addMenuOpen by remember { mutableStateOf(false) }
    val anySelected = selectedCount > 0
    NostosSelectionBar(
        countText = pluralStringResource(R.plurals.library_selection_count, selectedCount, selectedCount),
        onClose = onLeave,
        modifier = modifier.testTag("library-selection-bar"),
        closeModifier = Modifier.testTag("selection-close"),
        selectAll = {
            NostosTextAction(
                text = stringResource(R.string.library_select_all),
                onClick = onSelectAll,
                modifier = Modifier.testTag("selection-select-all"),
            )
        },
    ) {
        if (canEditBooks) {
            Box(modifier = Modifier.weight(1f)) {
                NostosIconAction(
                    label = stringResource(R.string.library_selection_collect),
                    description = stringResource(R.string.library_selection_add_collection),
                    painter = painterResource(R.drawable.ic_folder),
                    onClick = { addMenuOpen = true },
                    enabled = anySelected,
                    modifier = Modifier.fillMaxWidth().testTag("selection-add-collection"),
                )
                NostosMenu(
                    expanded = addMenuOpen,
                    onDismissRequest = { addMenuOpen = false },
                ) {
                    if (collections.isEmpty()) {
                        NostosMenuItem(
                            text = stringResource(R.string.library_collections_empty),
                            onClick = {},
                            enabled = false,
                        )
                    }
                    collections.forEach { node ->
                        NostosMenuItem(
                            text = node.name,
                            onClick = {
                                addMenuOpen = false
                                onAddToCollection(node.id)
                            },
                            modifier =
                                Modifier
                                    .padding(start = NostosSizes.collectionIndent * node.depth)
                                    .testTag("selection-collection-${node.id}"),
                        )
                    }
                    if (inCollection) {
                        NostosMenuSeparator()
                        NostosMenuItem(
                            text = stringResource(R.string.library_selection_remove_collection),
                            onClick = {
                                addMenuOpen = false
                                onRemoveFromCollection()
                            },
                            modifier = Modifier.testTag("selection-remove-collection"),
                        )
                    }
                }
            }
        }
        NostosIconAction(
            label = stringResource(R.string.library_status_finished),
            description = stringResource(R.string.library_selection_mark_finished),
            painter = painterResource(R.drawable.ic_check),
            onClick = onMarkFinished,
            enabled = anySelected,
            modifier = Modifier.weight(1f).testTag("selection-mark-finished"),
        )
        if (canDeleteBooks) {
            NostosIconAction(
                label = stringResource(R.string.library_selection_delete),
                painter = painterResource(R.drawable.ic_trash),
                onClick = onDelete,
                enabled = anySelected,
                danger = true,
                modifier = Modifier.weight(1f).testTag("selection-delete"),
            )
        }
    }
}

/** Confirms deleting every ticked book with the count in the question. */
@Composable
internal fun LibraryDeleteSelectionDialog(
    dialog: LibraryDialogState.DeleteSelection,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val count = dialog.bookIds.size
    NostosDialog(
        title = pluralStringResource(R.plurals.library_delete_selection_title, count, count),
        body = stringResource(R.string.library_delete_selection_body),
        confirmText = stringResource(R.string.library_delete_book_confirm),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        danger = true,
        modifier = Modifier.testTag("library-delete-selection-dialog"),
    )
}
