package page.nostos.app.ui.screens.book

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import page.nostos.app.R
import page.nostos.app.ui.components.HelpNotice
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosCompactButton
import page.nostos.app.ui.components.NostosDialog
import page.nostos.app.ui.components.NostosProgressBar
import page.nostos.app.ui.components.NostosTextAction
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.shared.repository.Book
import page.nostos.shared.repository.LibraryWriteFailure
import page.nostos.shared.repository.PendingBook
import page.nostos.shared.repository.PendingBookState

@Composable
internal fun BookFailureNotice(
    failure: LibraryWriteFailure,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    HelpNotice(
        title = stringResource(R.string.book_write_failed_title),
        body = failure.message?.takeIf { it.isNotBlank() } ?: stringResource(R.string.book_write_failed_body),
        modifier = modifier.testTag("book-failure-notice"),
        danger = true,
    ) {
        NostosTextAction(
            text = stringResource(R.string.action_dismiss),
            onClick = onDismiss,
        )
    }
}

@Composable
internal fun BookLocalErrorNotice(
    error: BookLocalError,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val message =
        stringResource(
            when (error) {
                BookLocalError.CoverReadFailed -> R.string.book_cover_read_failed
                BookLocalError.CoverSaveFailed -> R.string.book_cover_save_failed
                BookLocalError.FileFailed -> R.string.book_file_upload_failed
                BookLocalError.DeleteFailed -> R.string.book_delete_failed
            },
        )
    HelpNotice(
        title = message,
        modifier = modifier,
        danger = true,
    ) {
        NostosTextAction(
            text = stringResource(R.string.action_dismiss),
            onClick = onDismiss,
        )
    }
}

@Composable
internal fun BookFileUploadBlock(
    upload: PendingBook?,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (upload == null || upload.state == PendingBookState.Done) return
    val colors = NostosTheme.colors
    Column(
        modifier = modifier.fillMaxWidth().padding(top = NostosSpacing.medium).testTag("book-file-upload"),
    ) {
        when (upload.state) {
            PendingBookState.BookQueued, PendingBookState.UploadQueued -> {
                Text(
                    text = stringResource(R.string.capture_pending_upload_queued),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.text,
                )
            }

            PendingBookState.Uploading -> {
                Row(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(R.string.capture_pending_uploading, upload.progressPercent),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.text,
                    )
                }
                Spacer(Modifier.height(NostosSpacing.small))
                NostosProgressBar(progress = upload.progressPercent / 100f)
            }

            PendingBookState.Failed -> {
                Text(
                    text = stringResource(R.string.capture_pending_failed),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.error,
                )
                Spacer(Modifier.height(NostosSpacing.small))
                NostosCompactButton(
                    text = stringResource(R.string.capture_pending_retry),
                    onClick = onRetry,
                    style = NostosButtonStyle.Outline,
                )
            }

            PendingBookState.Done -> {}
        }
    }
}

@Composable
internal fun BookConfirmDialogs(
    state: BookUiState,
    book: Book?,
    actions: BookPageUiActions,
) {
    if (book == null) return
    if (state.replaceFileConfirm) {
        NostosDialog(
            title = stringResource(R.string.book_file_replace_title),
            body = stringResource(R.string.book_file_replace_body),
            confirmText = stringResource(R.string.book_file_replace_confirm),
            onConfirm = {
                actions.onDismissReplaceFile()
                actions.onPickBookFile()
            },
            onDismiss = actions.onDismissReplaceFile,
            danger = true,
        )
    }
    if (state.coverRemoveConfirm) {
        NostosDialog(
            title = stringResource(R.string.book_cover_remove_title),
            body = stringResource(R.string.book_cover_remove_body),
            confirmText = stringResource(R.string.book_cover_remove),
            onConfirm = actions.onConfirmRemoveCover,
            onDismiss = actions.onDismissRemoveCover,
            danger = true,
        )
    }
    if (state.deleteConfirm) {
        NostosDialog(
            title = stringResource(R.string.book_delete_title, book.title),
            body = stringResource(R.string.book_delete_body),
            confirmText = stringResource(R.string.book_delete_confirm),
            onConfirm = actions.onConfirmDelete,
            onDismiss = actions.onDismissDelete,
            danger = true,
        )
    }
}
