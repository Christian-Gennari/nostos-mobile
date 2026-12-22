package page.nostos.app.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import page.nostos.app.R

@Composable
internal fun SearchScreen() {
    EmptyScreen(
        title = stringResource(R.string.nav_search),
        message = stringResource(R.string.search_empty),
    )
}
