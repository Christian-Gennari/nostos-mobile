package page.nostos.app.ui.screens.documents

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import page.nostos.app.R
import page.nostos.app.ui.components.HelpNotice
import page.nostos.app.ui.components.LineDivider
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosCheckbox
import page.nostos.app.ui.components.NostosIconButton
import page.nostos.app.ui.components.NostosProgressBar
import page.nostos.app.ui.components.NostosSheet
import page.nostos.app.ui.components.NostosTextAction
import page.nostos.app.ui.components.NostosTextField
import page.nostos.app.ui.components.QuietNotice
import page.nostos.app.ui.components.SearchField
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType

/** Hosts the picker sheet, opens the new document after keeping when asked, and resets on re-entry. */
@Composable
fun DocumentPickerHost(
    viewModel: DocumentPickerViewModel,
    onDismiss: () -> Unit,
    onOpenDocument: (String) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel) {
        viewModel.reset()
    }
    val done = state.done
    LaunchedEffect(done, state.openAfter) {
        if (done != null && state.openAfter && done.failedCount == 0) {
            onOpenDocument(done.writingId)
            onDismiss()
        }
    }
    DocumentPickerSheet(
        state = state,
        onQueryChange = viewModel::updateQuery,
        onChooseNew = viewModel::chooseNew,
        onChooseExisting = viewModel::chooseExisting,
        onNewTitleChange = viewModel::updateNewTitle,
        onOpenAfterChange = viewModel::setOpenAfter,
        onConfirm = viewModel::confirm,
        onCancel = { if (!state.busy) onDismiss() },
        onRetryLoad = viewModel::retryLoad,
        onDone = onDismiss,
    )
}

/** The web app's "Keep in a document" sheet with the same wording and states. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentPickerSheet(
    state: DocumentPickerUiState,
    onQueryChange: (String) -> Unit,
    onChooseNew: () -> Unit,
    onChooseExisting: (String) -> Unit,
    onNewTitleChange: (String) -> Unit,
    onOpenAfterChange: (Boolean) -> Unit,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    onRetryLoad: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    NostosSheet(
        onDismissRequest = { if (!state.busy) onCancel() },
        modifier = modifier,
    ) {
        DocumentPickerSheetContent(
            state = state,
            onQueryChange = onQueryChange,
            onChooseNew = onChooseNew,
            onChooseExisting = onChooseExisting,
            onNewTitleChange = onNewTitleChange,
            onOpenAfterChange = onOpenAfterChange,
            onConfirm = onConfirm,
            onCancel = onCancel,
            onRetryLoad = onRetryLoad,
            onDone = onDone,
        )
    }
}

/** The sheet's body, also rendered directly by tests and screenshot captures. */
@Composable
fun DocumentPickerSheetContent(
    state: DocumentPickerUiState,
    onQueryChange: (String) -> Unit,
    onChooseNew: () -> Unit,
    onChooseExisting: (String) -> Unit,
    onNewTitleChange: (String) -> Unit,
    onOpenAfterChange: (Boolean) -> Unit,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    onRetryLoad: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    LazyColumn(
        modifier =
            modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .heightIn(max = NostosSizes.documentPickerMaxHeight)
                .testTag("document-picker"),
        contentPadding =
            PaddingValues(
                start = NostosSpacing.screen,
                end = NostosSpacing.screen,
                bottom = NostosSpacing.large,
            ),
    ) {
        item(key = "header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
            ) {
                Text(
                    text = stringResource(R.string.documents_picker_title),
                    modifier = Modifier.weight(1f).semantics { heading() }.testTag("document-picker-heading"),
                    style = MaterialTheme.typography.headlineSmall,
                    color = colors.text,
                )
                NostosIconButton(
                    painter = painterResource(R.drawable.ic_close),
                    contentDescription = stringResource(R.string.documents_picker_close),
                    onClick = onCancel,
                    enabled = !state.busy,
                    tint = colors.muted,
                    modifier = Modifier.testTag("document-picker-close"),
                )
            }
        }
        item(key = "description") {
            Text(
                text =
                    pluralStringResource(
                        R.plurals.documents_picker_description,
                        state.noteCount,
                        state.noteCount,
                    ),
                modifier = Modifier.padding(top = NostosSpacing.small).testTag("document-picker-description"),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.muted,
            )
            Spacer(Modifier.height(NostosSpacing.medium))
        }
        when {
            state.loading -> {
                item(key = "loading") {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = NostosSpacing.xLarge),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(NostosSpacing.small),
                    ) {
                        NostosProgressBar(modifier = Modifier.fillMaxWidth())
                        Text(
                            text = stringResource(R.string.documents_picker_loading),
                            style = NostosType.detailMuted,
                            color = colors.muted,
                            modifier = Modifier.testTag("document-picker-loading"),
                        )
                    }
                }
            }

            state.loadError -> {
                item(key = "load-error") {
                    HelpNotice(
                        title = stringResource(R.string.documents_picker_load_error),
                        modifier = Modifier.testTag("document-picker-load-error"),
                        danger = true,
                        actions = {
                            NostosTextAction(
                                text = stringResource(R.string.action_try_again),
                                onClick = onRetryLoad,
                            )
                        },
                    )
                }
            }

            !state.supported -> {
                item(key = "unsupported") {
                    Text(
                        text = stringResource(R.string.documents_unavailable),
                        modifier = Modifier.padding(vertical = NostosSpacing.xLarge).testTag("document-picker-unsupported"),
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.muted,
                    )
                }
            }

            else -> {
                item(key = "new") {
                    PickerChoiceRow(
                        title = stringResource(R.string.documents_picker_new),
                        subtitle = stringResource(R.string.documents_picker_new_subtitle),
                        selected = state.newDocument,
                        enabled = !state.busy,
                        onClick = onChooseNew,
                        modifier = Modifier.testTag("document-picker-new"),
                    )
                }
                if (state.newDocument) {
                    item(key = "new-title") {
                        NostosTextField(
                            value = state.newTitle,
                            onValueChange = onNewTitleChange,
                            label = stringResource(R.string.documents_picker_title_label),
                            placeholder = stringResource(R.string.documents_picker_title_placeholder),
                            enabled = !state.busy,
                            isError = state.missingTitle,
                            modifier =
                                Modifier
                                    .padding(top = NostosSpacing.medium, bottom = NostosSpacing.small)
                                    .testTag("document-picker-title"),
                        )
                    }
                }
                if (state.documents.isEmpty()) {
                    item(key = "empty") {
                        Text(
                            text = stringResource(R.string.documents_picker_empty),
                            modifier = Modifier.padding(vertical = NostosSpacing.medium).testTag("document-picker-empty"),
                            style = NostosType.emptyMessage,
                            color = colors.lightText,
                        )
                    }
                } else {
                    item(key = "existing-heading") {
                        Text(
                            text = stringResource(R.string.documents_picker_existing_heading),
                            modifier =
                                Modifier
                                    .padding(top = NostosSpacing.medium, bottom = NostosSpacing.small)
                                    .semantics { heading() }
                                    .testTag("document-picker-existing-heading"),
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.text,
                        )
                    }
                    item(key = "filter") {
                        SearchField(
                            value = state.query,
                            onValueChange = onQueryChange,
                            placeholder = stringResource(R.string.documents_picker_filter_placeholder),
                            modifier = Modifier.fillMaxWidth().testTag("document-picker-search"),
                        )
                        Spacer(Modifier.height(NostosSpacing.small))
                    }
                    if (state.filtered.isEmpty()) {
                        item(key = "filter-empty") {
                            Text(
                                text = stringResource(R.string.documents_picker_filter_empty),
                                modifier = Modifier.padding(vertical = NostosSpacing.medium).testTag("document-picker-filter-empty"),
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.muted,
                            )
                        }
                    } else {
                        items(
                            items = state.filtered,
                            key = { document -> "option-${document.id}" },
                        ) { document ->
                            PickerChoiceRow(
                                title = document.name,
                                subtitle = null,
                                selected = state.selectedId == document.id,
                                enabled = !state.busy,
                                onClick = { onChooseExisting(document.id) },
                                modifier = Modifier.testTag("document-picker-option-${document.id}"),
                            )
                        }
                    }
                }
                item(key = "open-after") {
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(top = NostosSpacing.medium)
                                .heightIn(min = NostosSizes.touchTarget)
                                .toggleable(
                                    value = state.openAfter,
                                    enabled = !state.busy,
                                    role = Role.Checkbox,
                                    onValueChange = onOpenAfterChange,
                                ).testTag("document-picker-open-after"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        NostosCheckbox(checked = state.openAfter, enabled = !state.busy)
                        Spacer(Modifier.width(NostosSpacing.small))
                        Text(
                            text = stringResource(R.string.documents_picker_open_after),
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.text,
                        )
                    }
                }
            }
        }
        state.error?.let { error ->
            item(key = "action-error") {
                val message =
                    when (error) {
                        DocumentPickerError.CreateFailed -> stringResource(R.string.documents_picker_create_failed)
                        DocumentPickerError.KeepFailed -> stringResource(R.string.documents_picker_keep_failed)
                        DocumentPickerError.Unsupported -> stringResource(R.string.documents_unavailable)
                    }
                HelpNotice(
                    title = message,
                    modifier = Modifier.padding(top = NostosSpacing.small).testTag("document-picker-action-error"),
                    danger = true,
                )
            }
        }
        val done = state.done
        if (done != null) {
            item(key = "done") {
                val message = documentPickerDoneMessage(done)
                if (done.failedCount > 0) {
                    HelpNotice(
                        title = message,
                        modifier = Modifier.padding(top = NostosSpacing.medium).testTag("document-picker-done"),
                        danger = true,
                    )
                } else {
                    QuietNotice(
                        text = message,
                        modifier = Modifier.padding(top = NostosSpacing.medium).testTag("document-picker-done"),
                    )
                }
                Spacer(Modifier.height(NostosSpacing.medium))
                NostosButton(
                    text = stringResource(R.string.documents_picker_done),
                    onClick = onDone,
                    modifier = Modifier.testTag("document-picker-done-button"),
                )
            }
        } else if (!state.loading && state.supported) {
            item(key = "actions") {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = NostosSpacing.large),
                    verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
                ) {
                    NostosButton(
                        text =
                            if (state.busy) {
                                stringResource(R.string.documents_picker_keeping)
                            } else {
                                stringResource(R.string.documents_picker_keep)
                            },
                        onClick = onConfirm,
                        enabled = state.canConfirm,
                        modifier = Modifier.testTag("document-picker-confirm"),
                    )
                    NostosButton(
                        text = stringResource(R.string.action_cancel),
                        onClick = onCancel,
                        enabled = !state.busy,
                        style = NostosButtonStyle.Outline,
                        modifier = Modifier.testTag("document-picker-cancel"),
                    )
                }
            }
        }
    }
}

@Composable
private fun PickerChoiceRow(
    title: String,
    subtitle: String?,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier =
                modifier
                    .fillMaxWidth()
                    .heightIn(min = NostosSizes.touchTarget)
                    .selectable(
                        selected = selected,
                        enabled = enabled,
                        role = Role.RadioButton,
                        onClick = onClick,
                    ).padding(vertical = NostosSpacing.small),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        modifier = Modifier.padding(top = NostosSpacing.xSmall),
                        style = NostosType.detailMuted,
                        color = colors.lightText,
                    )
                }
            }
            if (selected) {
                Icon(
                    painter = painterResource(R.drawable.ic_check),
                    contentDescription = null,
                    tint = colors.accent,
                )
            }
        }
        LineDivider()
    }
}

@Composable
internal fun documentPickerDoneMessage(done: DocumentPickerDone): String {
    val sourceOne = stringResource(R.string.documents_picker_source_one)
    val sourceOther = stringResource(R.string.documents_picker_source_other)

    fun noun(count: Int): String = if (count == 1) sourceOne else sourceOther
    val succeeded = done.succeededCount
    val alreadySuffix =
        if (done.alreadyCount > 0 && !(done.addedCount == 0 && done.failedCount == 0)) {
            pluralStringResource(
                R.plurals.documents_picker_already_suffix,
                done.alreadyCount,
                done.alreadyCount,
            )
        } else {
            ""
        }
    return when {
        done.failedCount > 0 -> {
            stringResource(
                R.string.documents_picker_kept_partial,
                succeeded,
                noun(succeeded),
                done.writingName,
                done.failedCount,
                noun(done.failedCount),
                alreadySuffix,
            )
        }

        done.addedCount == 0 && done.alreadyCount > 0 -> {
            if (done.alreadyCount == 1) {
                stringResource(R.string.documents_picker_already_one, done.writingName)
            } else {
                stringResource(R.string.documents_picker_already_other, done.writingName)
            }
        }

        else -> {
            stringResource(R.string.documents_picker_kept, succeeded, noun(succeeded), done.writingName, alreadySuffix)
        }
    }
}
