package page.nostos.app.ui.screens.downloads

import android.text.format.Formatter
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import page.nostos.app.R
import page.nostos.app.ui.components.BackButton
import page.nostos.app.ui.components.BookCover
import page.nostos.app.ui.components.EmptyState
import page.nostos.app.ui.components.LineDivider
import page.nostos.app.ui.components.NostosActionRow
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosCompactButton
import page.nostos.app.ui.components.NostosProgressBar
import page.nostos.app.ui.components.NostosScreen
import page.nostos.app.ui.components.NostosSwitch
import page.nostos.app.ui.components.NostosTextAction
import page.nostos.app.ui.components.ScreenTitle
import page.nostos.app.ui.components.SectionHeading
import page.nostos.app.ui.components.coverDescription
import page.nostos.app.ui.components.rememberNostosHaptics
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.shared.repository.DownloadedBook
import page.nostos.shared.repository.LocalFileFailureReasons
import page.nostos.shared.repository.LocalFileState

@Composable
fun DownloadsScreen(
    state: DownloadsUiState,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onWifiOnlyChange: (Boolean) -> Unit = {},
    onOpenBook: (String) -> Unit = {},
    onDownload: (String) -> Unit = {},
    onPause: (String) -> Unit = {},
    onResume: (String) -> Unit = {},
    onCancel: (String) -> Unit = {},
    onDownloadAnyway: (String) -> Unit = {},
    onRemove: (String) -> Unit = {},
    onRequestClearAll: () -> Unit = {},
    onRequestRemoveCollection: (String, String) -> Unit = { _, _ -> },
    onConfirmPrompt: () -> Unit = {},
    onCancelPrompt: () -> Unit = {},
) {
    NostosScreen(modifier = modifier.testTag("downloads-screen")) {
        BackButton(onClick = onBack)
        Spacer(Modifier.height(NostosSpacing.small))
        ScreenTitle(text = stringResource(R.string.downloads_title))

        SectionHeading(text = stringResource(R.string.downloads_storage_heading))
        StorageSummary(state = state)
        Spacer(Modifier.height(NostosSpacing.medium))
        WifiOnlyRow(
            checked = state.wifiOnly,
            onCheckedChange = onWifiOnlyChange,
        )
        LineDivider(modifier = Modifier.padding(top = NostosSpacing.medium))

        if (state.active.isNotEmpty()) {
            SectionHeading(text = stringResource(R.string.downloads_section_active))
            state.active.forEachIndexed { index, book ->
                ActiveDownloadRow(
                    book = book,
                    onPause = onPause,
                    onResume = onResume,
                    onCancel = onCancel,
                    onDownloadAnyway = onDownloadAnyway,
                )
                if (index < state.active.lastIndex) LineDivider()
            }
        }

        SectionHeading(text = stringResource(R.string.downloads_section_downloaded))
        if (state.loaded && state.downloaded.isEmpty()) {
            EmptyState(
                title = stringResource(R.string.downloads_empty_title),
                body = stringResource(R.string.downloads_empty_body),
            )
        } else if (state.downloaded.isNotEmpty()) {
            state.downloaded.forEachIndexed { index, book ->
                DownloadedBookRow(
                    book = book,
                    onOpenBook = onOpenBook,
                    onDownload = onDownload,
                    onRemove = onRemove,
                )
                if (index < state.downloaded.lastIndex) LineDivider()
            }
            Spacer(Modifier.height(NostosSpacing.large))
            NostosButton(
                text = stringResource(R.string.downloads_clear_all),
                onClick = onRequestClearAll,
                style = NostosButtonStyle.Outline,
                modifier = Modifier.testTag("downloads-clear-all"),
            )
        }

        if (state.collections.isNotEmpty()) {
            SectionHeading(text = stringResource(R.string.downloads_section_collections))
            state.collections.forEachIndexed { index, collection ->
                DownloadCollectionRow(
                    collection = collection,
                    onRemove = { onRequestRemoveCollection(collection.id, collection.name) },
                )
                if (index < state.collections.lastIndex) LineDivider()
            }
        }
    }
    state.prompt?.let { prompt ->
        PromptDialog(
            prompt = prompt,
            onConfirm = onConfirmPrompt,
            onCancel = onCancelPrompt,
        )
    }
}

@Composable
private fun StorageSummary(state: DownloadsUiState) {
    val colors = NostosTheme.colors
    val context = LocalContext.current
    Column(modifier = Modifier.fillMaxWidth().testTag("downloads-storage-summary")) {
        if (state.downloadedCount == 0) {
            Text(
                text = stringResource(R.string.downloads_summary_empty),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.muted,
            )
        } else {
            Text(
                text = stringResource(R.string.downloads_summary_used, byteSize(context, state.totalBytesUsed)),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.text,
            )
            Text(
                text =
                    pluralStringResource(
                        R.plurals.downloads_summary_count,
                        state.downloadedCount,
                        state.downloadedCount,
                    ),
                modifier = Modifier.padding(top = NostosSpacing.xSmall),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.muted,
            )
        }
        Text(
            text = stringResource(R.string.downloads_summary_free, byteSize(context, state.freeBytes)),
            modifier = Modifier.padding(top = NostosSpacing.xSmall),
            style = NostosType.detailMuted,
            color = colors.lightText,
        )
    }
}

@Composable
private fun WifiOnlyRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = NostosTheme.colors
    val haptics = rememberNostosHaptics()
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = NostosSizes.touchTarget)
                .toggleable(
                    value = checked,
                    role = Role.Switch,
                    onValueChange = {
                        haptics.tapSelection()
                        onCheckedChange(it)
                    },
                ).padding(vertical = NostosSpacing.small)
                .testTag("downloads-wifi-only"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = NostosSpacing.medium)) {
            Text(
                text = stringResource(R.string.downloads_wifi_only),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.text,
            )
            Text(
                text = stringResource(R.string.downloads_wifi_only_hint),
                modifier = Modifier.padding(top = NostosSpacing.xSmall),
                style = NostosType.detailMuted,
                color = colors.lightText,
            )
        }
        NostosSwitch(
            checked = checked,
            onCheckedChange = null,
        )
    }
}

@Composable
private fun PromptDialog(
    prompt: DownloadsPrompt,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    val colors = NostosTheme.colors
    val title: String
    val body: String
    val confirmLabel: String
    when (prompt) {
        DownloadsPrompt.ClearAll -> {
            title = stringResource(R.string.downloads_clear_confirm_title)
            body = stringResource(R.string.downloads_clear_confirm_body)
            confirmLabel = stringResource(R.string.downloads_clear_confirm_action)
        }

        is DownloadsPrompt.RemoveCollection -> {
            title = stringResource(R.string.downloads_remove_collection_confirm_title, prompt.name)
            body = stringResource(R.string.downloads_remove_collection_confirm_body)
            confirmLabel = stringResource(R.string.downloads_remove_collection_action)
        }
    }
    AlertDialog(
        onDismissRequest = onCancel,
        modifier = Modifier.testTag("downloads-prompt"),
        containerColor = colors.surface,
        titleContentColor = colors.text,
        textContentColor = colors.muted,
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                color = colors.text,
            )
        },
        text = {
            Text(
                text = body,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.muted,
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = confirmLabel,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.error,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel) {
                Text(
                    text = stringResource(R.string.action_cancel),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.text,
                )
            }
        },
    )
}

@Composable
private fun ActiveDownloadRow(
    book: DownloadedBook,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onCancel: (String) -> Unit,
    onDownloadAnyway: (String) -> Unit,
) {
    val colors = NostosTheme.colors
    val context = LocalContext.current
    val largeText = LocalDensity.current.fontScale >= NostosSizes.LARGE_TEXT_SCALE
    val file = book.file
    val total = file.totalBytes
    val used = file.bytes.coerceAtLeast(0L)
    val hasTotal = total != null && total > 0L
    val showProgress = file.state != LocalFileState.Failed
    val progressText =
        if (!showProgress) {
            null
        } else if (hasTotal) {
            val percent = ((used * 100L) / total).toInt().coerceIn(0, 100)
            stringResource(
                R.string.downloads_progress_percent,
                percent,
                byteSize(context, used),
                byteSize(context, total),
            )
        } else {
            stringResource(R.string.downloads_progress_unknown, byteSize(context, used))
        }
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(vertical = NostosSpacing.medium)
                .testTag("download-item-${book.bookId}"),
    ) {
        Column(modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
            Text(
                text = book.title ?: stringResource(R.string.book_unknown_title),
                style = MaterialTheme.typography.titleMedium,
                color = colors.text,
            )
            val status = stringResource(stateLabel(file.state))
            if (largeText) {
                Text(
                    text = status,
                    modifier = Modifier.padding(top = NostosSpacing.xSmall),
                    style = NostosType.detailMuted,
                    color = colors.muted,
                )
                if (progressText != null) {
                    Text(
                        text = progressText,
                        modifier = Modifier.padding(top = NostosSpacing.xSmall),
                        style = NostosType.detailMuted,
                        color = colors.lightText,
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = NostosSpacing.xSmall),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = status,
                        modifier = Modifier.weight(1f),
                        style = NostosType.detailMuted,
                        color = colors.muted,
                    )
                    if (progressText != null) {
                        Text(
                            text = progressText,
                            modifier = Modifier.padding(start = NostosSpacing.small),
                            style = NostosType.detailMuted,
                            color = colors.lightText,
                            textAlign = TextAlign.End,
                        )
                    }
                }
            }
            if (showProgress) {
                Spacer(Modifier.height(NostosSpacing.small))
                if (hasTotal) {
                    NostosProgressBar(progress = (used.toFloat() / total.toFloat()).coerceIn(0f, 1f))
                } else if (file.state == LocalFileState.Running || file.state == LocalFileState.Queued) {
                    NostosProgressBar()
                }
            }
            if (file.state == LocalFileState.WaitingWifi) {
                Text(
                    text = stringResource(R.string.downloads_waiting_wifi_notice),
                    modifier = Modifier.padding(top = NostosSpacing.small),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.muted,
                )
            }
            if (file.state == LocalFileState.Failed) {
                Text(
                    text = stringResource(failureText(file.failureReason)),
                    modifier = Modifier.padding(top = NostosSpacing.small),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.muted,
                )
            }
        }
        val actionLabel: String
        val action: () -> Unit
        when (file.state) {
            LocalFileState.WaitingWifi -> {
                actionLabel = stringResource(R.string.downloads_action_download_anyway)
                action = { onDownloadAnyway(book.bookId) }
            }

            LocalFileState.Running, LocalFileState.Queued -> {
                actionLabel = stringResource(R.string.downloads_action_pause)
                action = { onPause(book.bookId) }
            }

            LocalFileState.Paused -> {
                actionLabel = stringResource(R.string.downloads_action_resume)
                action = { onResume(book.bookId) }
            }

            LocalFileState.Failed -> {
                actionLabel = stringResource(R.string.action_try_again)
                action = { onResume(book.bookId) }
            }

            else -> {
                actionLabel = ""
                action = {}
            }
        }
        if (actionLabel.isNotEmpty()) {
            Spacer(Modifier.height(NostosSpacing.small))
            NostosActionRow {
                NostosCompactButton(
                    text = actionLabel,
                    onClick = action,
                    style = NostosButtonStyle.Outline,
                )
                NostosTextAction(
                    text = stringResource(R.string.downloads_action_cancel),
                    onClick = { onCancel(book.bookId) },
                )
            }
        }
    }
}

@Composable
private fun DownloadedBookRow(
    book: DownloadedBook,
    onOpenBook: (String) -> Unit,
    onDownload: (String) -> Unit,
    onRemove: (String) -> Unit,
) {
    val colors = NostosTheme.colors
    val context = LocalContext.current
    val file = book.file
    val title = book.title ?: stringResource(R.string.book_unknown_title)
    val openLabel = stringResource(R.string.library_open_book, title)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(vertical = NostosSpacing.medium)
                .testTag("downloaded-book-${book.bookId}"),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = NostosSizes.touchTarget)
                    .clickable(
                        onClickLabel = openLabel,
                        role = Role.Button,
                        onClick = { onOpenBook(book.bookId) },
                    ).semantics(mergeDescendants = true) { role = Role.Button },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BookCover(
                bookId = book.bookId,
                coverVersion = null,
                title = title,
                author = book.author,
                modifier = Modifier.width(NostosSizes.rowCoverWidth),
                contentDescription = coverDescription(title, book.author),
            )
            Column(
                modifier =
                    Modifier
                        .padding(start = NostosSpacing.medium)
                        .weight(1f),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.text,
                )
                val author = book.author?.takeIf { it.isNotBlank() }
                val sizeText = byteSize(context, file.bytes.coerceAtLeast(0L))
                val details =
                    if (author != null) {
                        stringResource(R.string.downloads_detail_join, author, sizeText)
                    } else {
                        sizeText
                    }
                Text(
                    text = details,
                    modifier = Modifier.padding(top = NostosSpacing.xSmall),
                    style = NostosType.detailMuted,
                    color = colors.lightText,
                )
                if (file.needsRefresh) {
                    Text(
                        text = stringResource(R.string.downloads_state_needs_update),
                        modifier = Modifier.padding(top = NostosSpacing.small),
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.text,
                    )
                    if (!file.failureReason.isNullOrBlank()) {
                        Text(
                            text = stringResource(failureText(file.failureReason)),
                            modifier = Modifier.padding(top = NostosSpacing.xSmall),
                            style = NostosType.detailMuted,
                            color = colors.muted,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(NostosSpacing.xSmall))
        NostosActionRow {
            if (file.needsRefresh) {
                NostosTextAction(
                    text = stringResource(R.string.downloads_action_update),
                    onClick = { onDownload(book.bookId) },
                )
            }
            NostosTextAction(
                text = stringResource(R.string.downloads_action_remove_download),
                onClick = { onRemove(book.bookId) },
            )
        }
    }
}

@Composable
private fun DownloadCollectionRow(
    collection: DownloadCollectionSummary,
    onRemove: () -> Unit,
) {
    val colors = NostosTheme.colors
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(vertical = NostosSpacing.small),
    ) {
        Column(modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
            Text(
                text = collection.name,
                style = MaterialTheme.typography.titleMedium,
                color = colors.text,
            )
            Text(
                text =
                    pluralStringResource(
                        R.plurals.downloads_collection_count,
                        collection.downloadedCount,
                        collection.downloadedCount,
                    ),
                modifier = Modifier.padding(top = NostosSpacing.xSmall),
                style = NostosType.detailMuted,
                color = colors.lightText,
            )
        }
        NostosTextAction(
            text = stringResource(R.string.downloads_remove_collection_action),
            onClick = onRemove,
        )
    }
}

private fun byteSize(
    context: android.content.Context,
    bytes: Long,
): String = Formatter.formatShortFileSize(context, bytes.coerceAtLeast(0L))

@StringRes
private fun stateLabel(state: LocalFileState): Int =
    when (state) {
        LocalFileState.Queued -> R.string.downloads_state_queued
        LocalFileState.Running -> R.string.downloads_state_downloading
        LocalFileState.Paused -> R.string.downloads_state_paused
        LocalFileState.WaitingWifi -> R.string.downloads_state_waiting_wifi
        LocalFileState.Failed -> R.string.downloads_state_failed
        LocalFileState.Done -> R.string.downloads_section_downloaded
        LocalFileState.None -> R.string.downloads_state_queued
    }

@StringRes
private fun failureText(reason: String?): Int =
    when (reason) {
        LocalFileFailureReasons.NO_SPACE -> R.string.downloads_no_space
        LocalFileFailureReasons.INTERRUPTED -> R.string.book_download_failed_interrupted
        LocalFileFailureReasons.OFFLINE -> R.string.book_download_failed_offline
        LocalFileFailureReasons.SERVER -> R.string.book_download_failed_server
        LocalFileFailureReasons.STORAGE -> R.string.book_download_failed_storage
        else -> R.string.book_download_failed_other
    }
