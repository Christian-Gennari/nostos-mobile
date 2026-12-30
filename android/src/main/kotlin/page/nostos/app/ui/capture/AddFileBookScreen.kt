package page.nostos.app.ui.capture

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import page.nostos.app.AppContainer
import page.nostos.app.R
import page.nostos.app.data.SharedFileKind
import page.nostos.app.ui.addFileBookViewModelFactory
import page.nostos.app.ui.components.BackButton
import page.nostos.app.ui.components.HelpNotice
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosCheckbox
import page.nostos.app.ui.components.NostosProgressBar
import page.nostos.app.ui.components.NostosTextField
import page.nostos.app.ui.components.ScreenTitle
import page.nostos.app.ui.components.adaptiveContentMaxWidth
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType

/** Wires the page that adds one book file, for the library and the share target. */
@Composable
fun AddFileBookHost(
    container: AppContainer,
    uri: Uri,
    title: String,
    onBack: () -> Unit,
    onAdded: (String) -> Unit,
    displayName: String? = null,
    mimeType: String? = null,
) {
    val viewModel: AddFileBookViewModel =
        viewModel(
            key = "add-file:$uri",
            factory = addFileBookViewModelFactory(container, uri, displayName, mimeType),
        )
    val state by viewModel.state.collectAsStateWithLifecycle()
    val currentOnAdded by rememberUpdatedState(onAdded)
    LaunchedEffect(state.addedBookId) {
        state.addedBookId?.let { currentOnAdded(it) }
    }
    AddFileBookScreen(
        state = state,
        screenTitle = title,
        onBack = onBack,
        onTitleChange = viewModel::updateTitle,
        onAuthorChange = viewModel::updateAuthor,
        onIsbnChange = viewModel::updateIsbn,
        onAsEditionChange = viewModel::setAsEdition,
        onAdd = viewModel::save,
    )
}

@Composable
fun AddFileBookScreen(
    state: AddFileBookUiState,
    screenTitle: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onTitleChange: (String) -> Unit = {},
    onAuthorChange: (String) -> Unit = {},
    onIsbnChange: (String) -> Unit = {},
    onAsEditionChange: (Boolean) -> Unit = {},
    onAdd: () -> Unit = {},
) {
    Box(
        modifier = modifier.fillMaxSize().background(NostosTheme.colors.background).imePadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier =
                Modifier
                    .widthIn(max = adaptiveContentMaxWidth())
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = NostosSpacing.screen)
                    .padding(top = NostosSpacing.xSmall, bottom = NostosSpacing.xScreen),
        ) {
            BackButton(onClick = onBack)
            ScreenTitle(text = screenTitle)
            Spacer(Modifier.height(NostosSpacing.medium))
            when {
                state.preparing -> {
                    Text(
                        text = stringResource(R.string.share_file_preparing),
                        style = MaterialTheme.typography.bodyLarge,
                        color = NostosTheme.colors.muted,
                    )
                    Spacer(Modifier.height(NostosSpacing.medium))
                    NostosProgressBar()
                }

                state.unreadable -> {
                    HelpNotice(
                        title = stringResource(R.string.library_file_failed_title),
                        body = stringResource(R.string.library_file_failed_body),
                        danger = true,
                    )
                    Spacer(Modifier.height(NostosSpacing.large))
                    NostosButton(
                        text = stringResource(R.string.share_close),
                        onClick = onBack,
                        style = NostosButtonStyle.Outline,
                    )
                }

                else -> {
                    FileBookForm(
                        state = state,
                        onTitleChange = onTitleChange,
                        onAuthorChange = onAuthorChange,
                        onIsbnChange = onIsbnChange,
                        onAsEditionChange = onAsEditionChange,
                        onAdd = onAdd,
                        onCancel = onBack,
                    )
                }
            }
        }
    }
}

@Composable
private fun FileBookForm(
    state: AddFileBookUiState,
    onTitleChange: (String) -> Unit,
    onAuthorChange: (String) -> Unit,
    onIsbnChange: (String) -> Unit,
    onAsEditionChange: (Boolean) -> Unit,
    onAdd: () -> Unit,
    onCancel: () -> Unit,
) {
    val colors = NostosTheme.colors
    Text(
        text = state.fileName,
        style = MaterialTheme.typography.bodyLarge,
        color = colors.text,
    )
    Text(
        text =
            stringResource(
                when (state.kind) {
                    SharedFileKind.Epub -> R.string.share_format_epub
                    SharedFileKind.Pdf -> R.string.share_format_pdf
                    else -> R.string.book_type_audiobook
                },
            ),
        modifier = Modifier.padding(top = NostosSpacing.xSmall),
        style = NostosType.detailMuted,
        color = colors.muted,
    )
    Spacer(Modifier.height(NostosSpacing.large))
    NostosTextField(
        value = state.title,
        onValueChange = onTitleChange,
        label = stringResource(R.string.capture_book_title_label),
        isError = state.titleMissing,
    )
    if (state.titleMissing) FieldError(stringResource(R.string.capture_book_title_required))
    Spacer(Modifier.height(NostosSpacing.medium))
    NostosTextField(
        value = state.author,
        onValueChange = onAuthorChange,
        label = stringResource(R.string.capture_book_author_label),
    )
    if (state.asksForIsbn) {
        Spacer(Modifier.height(NostosSpacing.medium))
        NostosTextField(
            value = state.isbn,
            onValueChange = onIsbnChange,
            label = stringResource(R.string.capture_isbn_label),
            isError = state.isbnInvalid,
        )
        if (state.isbnInvalid) FieldError(stringResource(R.string.capture_invalid_isbn))
    }
    state.existing?.let { book ->
        Spacer(Modifier.height(NostosSpacing.medium))
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = NostosSizes.touchTarget)
                    .toggleable(
                        value = state.asEdition,
                        role = Role.Checkbox,
                        onValueChange = onAsEditionChange,
                    ).padding(vertical = NostosSpacing.small)
                    .testTag("add-file-as-edition"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NostosCheckbox(checked = state.asEdition)
            Spacer(Modifier.width(NostosSpacing.medium))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.add_file_edition_label, book.title),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.text,
                )
                Text(
                    text = stringResource(R.string.add_file_edition_hint),
                    modifier = Modifier.padding(top = NostosSpacing.xSmall),
                    style = NostosType.detailMuted,
                    color = colors.muted,
                )
            }
        }
    }
    if (state.saveFailed) {
        HelpNotice(
            title = stringResource(R.string.add_file_save_failed),
            modifier = Modifier.padding(top = NostosSpacing.medium),
            danger = true,
        )
    }
    Spacer(Modifier.height(NostosSpacing.xLarge))
    NostosButton(
        text = stringResource(R.string.share_file_add),
        onClick = onAdd,
        enabled = !state.saving,
    )
    Spacer(Modifier.height(NostosSpacing.small))
    NostosButton(
        text = stringResource(R.string.action_cancel),
        onClick = onCancel,
        style = NostosButtonStyle.Quiet,
    )
    Text(
        text = stringResource(R.string.share_file_offline_hint),
        modifier = Modifier.padding(top = NostosSpacing.medium),
        style = NostosType.detailMuted,
        color = colors.lightText,
    )
}

@Composable
private fun FieldError(text: String) {
    Text(
        text = text,
        modifier = Modifier.padding(top = NostosSpacing.xSmall),
        style = MaterialTheme.typography.bodyMedium,
        color = NostosTheme.colors.error,
    )
}
