package page.nostos.app.ui.screens.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import page.nostos.app.R
import page.nostos.app.ui.components.LineDivider
import page.nostos.app.ui.components.NostosDialog
import page.nostos.app.ui.components.NostosMenu
import page.nostos.app.ui.components.NostosMenuItem
import page.nostos.app.ui.components.NostosTextAction
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType

/** The Select-mode bar: how many books are ticked and the bulk actions. */
@OptIn(ExperimentalLayoutApi::class)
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
    val colors = NostosTheme.colors
    var addMenuOpen by remember { mutableStateOf(false) }
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .testTag("library-selection-bar")
                .background(colors.surface),
    ) {
        LineDivider()
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = NostosSpacing.screen, vertical = NostosSpacing.small),
        ) {
            Text(
                text = pluralStringResource(R.plurals.library_selection_count, selectedCount, selectedCount),
                modifier = Modifier.semantics { heading() },
                style = NostosType.sectionLabel,
                color = colors.text,
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
                verticalArrangement = Arrangement.spacedBy(NostosSpacing.none),
            ) {
                NostosTextAction(
                    text = stringResource(R.string.library_select_all),
                    onClick = onSelectAll,
                    modifier = Modifier.testTag("selection-select-all"),
                )
                if (canEditBooks) {
                    Box {
                        NostosTextAction(
                            text = stringResource(R.string.library_selection_add_collection),
                            onClick = { addMenuOpen = true },
                            enabled = selectedCount > 0,
                            modifier = Modifier.testTag("selection-add-collection"),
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
                            } else {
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
                            }
                        }
                    }
                }
                if (canEditBooks && inCollection) {
                    NostosTextAction(
                        text = stringResource(R.string.library_selection_remove_collection),
                        onClick = onRemoveFromCollection,
                        enabled = selectedCount > 0,
                        modifier = Modifier.testTag("selection-remove-collection"),
                    )
                }
                NostosTextAction(
                    text = stringResource(R.string.library_selection_mark_finished),
                    onClick = onMarkFinished,
                    enabled = selectedCount > 0,
                    modifier = Modifier.testTag("selection-mark-finished"),
                )
                if (canDeleteBooks) {
                    NostosTextAction(
                        text = stringResource(R.string.library_selection_delete),
                        onClick = onDelete,
                        enabled = selectedCount > 0,
                        danger = true,
                        modifier = Modifier.testTag("selection-delete"),
                    )
                }
                NostosTextAction(
                    text = stringResource(R.string.library_selection_close),
                    onClick = onLeave,
                    modifier = Modifier.testTag("selection-close"),
                )
            }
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
