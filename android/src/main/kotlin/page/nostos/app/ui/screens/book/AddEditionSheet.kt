package page.nostos.app.ui.screens.book

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import page.nostos.app.R
import page.nostos.app.ui.components.NostosChoiceRow
import page.nostos.app.ui.components.NostosSheet
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType

/** The ways to add another edition of the book on screen. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AddEditionSheet(
    bookTitle: String,
    busy: Boolean,
    canLink: Boolean,
    actions: BookPageUiActions,
) {
    val colors = NostosTheme.colors
    NostosSheet(onDismissRequest = actions.onCloseAddEdition) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .testTag("add-edition-sheet")
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = NostosSpacing.screen)
                    .padding(bottom = NostosSpacing.xLarge),
            verticalArrangement = Arrangement.spacedBy(NostosSpacing.small),
        ) {
            Text(
                text = stringResource(R.string.book_add_edition),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
                color = colors.text,
            )
            Text(
                text = stringResource(R.string.book_add_edition_hint, bookTitle),
                modifier = Modifier.padding(bottom = NostosSpacing.small),
                style = NostosType.detailMuted,
                color = colors.muted,
            )
            NostosChoiceRow(
                title = stringResource(R.string.book_add_edition_file),
                subtitle =
                    stringResource(if (busy) R.string.share_file_preparing else R.string.book_add_edition_file_sub),
                leadingIcon = painterResource(R.drawable.ic_headphones),
                onClick = actions.onPickEditionFile,
                enabled = !busy,
                busy = busy,
                modifier = Modifier.testTag("add-edition-file"),
            )
            NostosChoiceRow(
                title = stringResource(R.string.book_add_edition_paper),
                subtitle = stringResource(R.string.book_add_edition_paper_sub),
                leadingIcon = painterResource(R.drawable.ic_book),
                onClick = actions.onAddPaperEdition,
                enabled = !busy,
                modifier = Modifier.testTag("add-edition-paper"),
            )
            NostosChoiceRow(
                title = stringResource(R.string.book_add_edition_scan),
                subtitle = stringResource(R.string.book_add_edition_scan_sub),
                leadingIcon = painterResource(R.drawable.ic_barcode),
                onClick = actions.onScanEdition,
                enabled = !busy,
                modifier = Modifier.testTag("add-edition-scan"),
            )
            if (canLink) {
                NostosChoiceRow(
                    title = stringResource(R.string.book_add_edition_link),
                    subtitle = stringResource(R.string.book_add_edition_link_sub),
                    leadingIcon = painterResource(R.drawable.ic_library),
                    onClick = actions.onLinkLibraryEdition,
                    enabled = !busy,
                    modifier = Modifier.testTag("add-edition-link"),
                )
            }
        }
    }
}
