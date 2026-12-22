package page.nostos.app.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import page.nostos.app.R

@Composable
internal fun LibraryScreen() {
    EmptyScreen(
        title = stringResource(R.string.nav_library),
        message = stringResource(R.string.library_empty),
    )
}
