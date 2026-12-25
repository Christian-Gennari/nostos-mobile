package page.nostos.app.ui.screens.toread

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import page.nostos.app.R
import page.nostos.app.ui.components.HelpNotice
import page.nostos.app.ui.components.NostosTextAction
import page.nostos.shared.repository.LibraryWriteFailure

@Composable
internal fun ToReadFailureNotice(
    failure: LibraryWriteFailure,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val message =
        failure.message
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: stringResource(R.string.toread_write_refused)
    HelpNotice(
        title = message,
        modifier = modifier,
        danger = true,
        actions = {
            NostosTextAction(
                text = stringResource(R.string.toread_failure_dismiss),
                onClick = onDismiss,
            )
        },
    )
}
