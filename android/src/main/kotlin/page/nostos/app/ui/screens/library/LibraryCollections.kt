package page.nostos.app.ui.screens.library

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import page.nostos.app.R
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosCheckbox
import page.nostos.app.ui.components.NostosSheet
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme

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
