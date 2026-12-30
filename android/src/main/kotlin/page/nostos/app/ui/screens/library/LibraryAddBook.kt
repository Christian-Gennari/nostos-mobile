package page.nostos.app.ui.screens.library

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import page.nostos.app.R
import page.nostos.app.data.BOOK_FILE_TYPES
import page.nostos.app.ui.components.NostosMenu
import page.nostos.app.ui.components.NostosMenuItem
import page.nostos.app.ui.components.NostosTopBarIconButton

/** The Library top bar's "+" menu: choose a file, add a paper book or scan an ISBN. */
@Composable
internal fun LibraryAddBookMenu(
    onChooseFile: (Uri) -> Unit,
    onPaperBook: () -> Unit,
    onScanIsbn: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuOpen by rememberSaveable { mutableStateOf(false) }
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) onChooseFile(uri)
        }
    Box(modifier = modifier) {
        NostosTopBarIconButton(
            painter = painterResource(R.drawable.ic_plus),
            contentDescription = stringResource(R.string.library_add_book),
            onClick = { menuOpen = true },
            modifier = Modifier.testTag("library-add-book"),
        )
        NostosMenu(
            expanded = menuOpen,
            onDismissRequest = { menuOpen = false },
        ) {
            NostosMenuItem(
                text = stringResource(R.string.library_add_choose_file),
                onClick = {
                    menuOpen = false
                    picker.launch(BOOK_FILE_TYPES)
                },
                modifier = Modifier.testTag("library-add-choose-file"),
            )
            NostosMenuItem(
                text = stringResource(R.string.library_add_paper_book),
                onClick = {
                    menuOpen = false
                    onPaperBook()
                },
                modifier = Modifier.testTag("library-add-paper-book"),
            )
            NostosMenuItem(
                text = stringResource(R.string.library_add_scan_isbn),
                onClick = {
                    menuOpen = false
                    onScanIsbn()
                },
                modifier = Modifier.testTag("library-add-scan-isbn"),
            )
        }
    }
}
