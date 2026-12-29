package page.nostos.app.ui.screens.book

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import page.nostos.app.R
import page.nostos.app.ui.components.HelpNotice
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosChoiceRow
import page.nostos.app.ui.components.NostosCompactButton
import page.nostos.app.ui.components.NostosDialog
import page.nostos.app.ui.components.NostosProgressBar
import page.nostos.app.ui.components.NostosSheet
import page.nostos.app.ui.components.NostosTextAction
import page.nostos.app.ui.components.rememberNostosHaptics
import page.nostos.app.ui.reader.ReaderSheetHeader
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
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

/**
 * Intent-first chooser for the Book Details Listen action when a work has both
 * an ebook and an audiobook: lets the reader pick read-along or the full player.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BookListenSheet(
    onReadAlong: () -> Unit,
    onOpenFullPlayer: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = NostosTheme.colors
    val haptics = rememberNostosHaptics()
    val trail: @Composable () -> Unit = {
        Icon(
            painter = painterResource(R.drawable.ic_caret_right),
            contentDescription = null,
            modifier = Modifier.size(NostosSizes.choiceTrailSize),
            tint = colors.muted,
        )
    }
    NostosSheet(onDismissRequest = onDismiss) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = NostosSpacing.screen)
                    .padding(bottom = NostosSpacing.xLarge)
                    .testTag("book-listen-sheet"),
        ) {
            ReaderSheetHeader(
                title = stringResource(R.string.listen_sheet_title),
                onClose = onDismiss,
                closeDescription = stringResource(R.string.listen_sheet_close),
            )
            Column(verticalArrangement = Arrangement.spacedBy(NostosSpacing.small)) {
                NostosChoiceRow(
                    title = stringResource(R.string.listen_sheet_paired_audiobook_title),
                    subtitle = stringResource(R.string.listen_sheet_paired_audiobook_marks),
                    leadingIcon = painterResource(R.drawable.ic_headphones),
                    trailing = trail,
                    onClick = {
                        haptics.tapSelection()
                        onDismiss()
                        onReadAlong()
                    },
                    modifier = Modifier.testTag("book-listen-read-along"),
                )
                NostosChoiceRow(
                    title = stringResource(R.string.listen_sheet_full_player_title),
                    subtitle = stringResource(R.string.listen_sheet_full_player_sub),
                    leadingIcon = painterResource(R.drawable.ic_play),
                    trailing = trail,
                    onClick = {
                        haptics.tapSelection()
                        onDismiss()
                        onOpenFullPlayer()
                    },
                    modifier = Modifier.testTag("book-listen-full-player"),
                )
            }
        }
    }
}

/**
 * Intent-first chooser for the Book Details Read action when viewing an
 * audiobook that has a paired ebook: read along with audio or switch to ebook.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BookReadSheet(
    onReadAlong: () -> Unit,
    onSwitchToEbook: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = NostosTheme.colors
    val haptics = rememberNostosHaptics()
    val trail: @Composable () -> Unit = {
        Icon(
            painter = painterResource(R.drawable.ic_caret_right),
            contentDescription = null,
            modifier = Modifier.size(NostosSizes.choiceTrailSize),
            tint = colors.muted,
        )
    }
    NostosSheet(onDismissRequest = onDismiss) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = NostosSpacing.screen)
                    .padding(bottom = NostosSpacing.xLarge)
                    .testTag("book-read-sheet"),
        ) {
            ReaderSheetHeader(
                title = stringResource(R.string.player_read_sheet_title),
                onClose = onDismiss,
                closeDescription = stringResource(R.string.player_read_sheet_close),
            )
            Column(verticalArrangement = Arrangement.spacedBy(NostosSpacing.small)) {
                NostosChoiceRow(
                    title = stringResource(R.string.player_read_along_title),
                    subtitle = stringResource(R.string.player_read_along_sub),
                    leadingIcon = painterResource(R.drawable.ic_headphones),
                    trailing = trail,
                    onClick = {
                        haptics.tapSelection()
                        onDismiss()
                        onReadAlong()
                    },
                    modifier = Modifier.testTag("book-read-along"),
                )
                NostosChoiceRow(
                    title = stringResource(R.string.player_switch_ebook_title),
                    subtitle = stringResource(R.string.player_switch_ebook_sub),
                    leadingIcon = painterResource(R.drawable.ic_book),
                    trailing = trail,
                    onClick = {
                        haptics.tapSelection()
                        onDismiss()
                        onSwitchToEbook()
                    },
                    modifier = Modifier.testTag("book-read-switch-ebook"),
                )
            }
        }
    }
}
