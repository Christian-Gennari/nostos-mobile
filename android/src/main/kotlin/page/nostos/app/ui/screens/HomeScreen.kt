package page.nostos.app.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import page.nostos.app.R

@Composable
internal fun HomeScreen() {
    EmptyScreen(
        title = stringResource(R.string.nav_home),
        message = stringResource(R.string.home_empty),
    )
}
