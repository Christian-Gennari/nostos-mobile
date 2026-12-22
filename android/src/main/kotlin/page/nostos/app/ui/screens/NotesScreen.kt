package page.nostos.app.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import page.nostos.app.R

@Composable
internal fun NotesScreen() {
    EmptyScreen(
        title = stringResource(R.string.nav_notes),
        message = stringResource(R.string.notes_empty),
    )
}
