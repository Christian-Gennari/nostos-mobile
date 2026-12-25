package page.nostos.app.ui.screens.document

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import page.nostos.app.R
import page.nostos.app.ui.components.BackButton
import page.nostos.app.ui.components.DocumentContent
import page.nostos.app.ui.components.EmptyState
import page.nostos.app.ui.components.HelpNotice
import page.nostos.app.ui.components.LineDivider
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosTextAction
import page.nostos.app.ui.components.QuoteBlock
import page.nostos.app.ui.components.ScreenTitle
import page.nostos.app.ui.components.adaptiveContentMaxWidth
import page.nostos.app.ui.screens.documents.formatDocumentDate
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.app.ui.util.parseDocument
import page.nostos.shared.repository.LibraryWriteFailure
import page.nostos.shared.repository.WritingCitation
import page.nostos.shared.repository.WritingKeptNote

/** The reading page of one document: its body, its kept notes and Continue in Nostos. */
@Composable
fun DocumentScreen(
    state: DocumentUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onRemoveNote: (String) -> Unit,
    onDismissFailure: (LibraryWriteFailure) -> Unit,
    onOpenNote: (WritingKeptNote) -> Unit,
    onOpenCitation: (WritingCitation) -> Unit,
    onOpenLink: (String) -> Unit,
    onContinueInWeb: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    if (!state.supported) {
        Box(modifier = modifier.fillMaxSize().background(colors.background))
        return
    }
    BackHandler(onBack = onBack)
    val writing = state.writing
    val blocks = remember(writing?.content) { parseDocument(writing?.content) }
    Box(
        modifier = modifier.fillMaxSize().background(colors.background),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier =
                Modifier
                    .widthIn(max = adaptiveContentMaxWidth())
                    .fillMaxWidth()
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = NostosSpacing.screen)
                    .padding(top = NostosSpacing.small, bottom = NostosSpacing.xScreen),
        ) {
            BackButton(onClick = onBack)
            if (state.failures.isNotEmpty()) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = NostosSpacing.small),
                    verticalArrangement = Arrangement.spacedBy(NostosSpacing.small),
                ) {
                    state.failures.forEach { failure ->
                        val message =
                            failure.message
                                ?.trim()
                                ?.takeIf { it.isNotEmpty() }
                                ?: stringResource(R.string.documents_write_refused)
                        HelpNotice(
                            title = message,
                            modifier = Modifier.testTag("document-failure"),
                            danger = true,
                            actions = {
                                NostosTextAction(
                                    text = stringResource(R.string.action_dismiss),
                                    onClick = { onDismissFailure(failure) },
                                )
                            },
                        )
                    }
                }
                Spacer(Modifier.height(NostosSpacing.medium))
            }
            when {
                !state.loaded -> {
                    Text(
                        text = stringResource(R.string.documents_loading_document),
                        modifier = Modifier.padding(top = NostosSpacing.large).testTag("document-loading"),
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.muted,
                    )
                }

                state.notFound -> {
                    EmptyState(
                        title = stringResource(R.string.documents_not_found_title),
                        body = stringResource(R.string.documents_not_found_body),
                        modifier = Modifier.testTag("document-not-found"),
                    )
                }

                writing != null -> {
                    ScreenTitle(
                        text = writing.name,
                        modifier = Modifier.testTag("document-title"),
                    )
                    val date = remember(writing.updatedAtMillis) { formatDocumentDate(writing.updatedAtMillis) }
                    Text(
                        text = stringResource(R.string.documents_last_changed, date),
                        modifier = Modifier.padding(top = NostosSpacing.xSmall),
                        style = NostosType.detailMuted,
                        color = colors.lightText,
                    )
                    if (onContinueInWeb != null) {
                        Spacer(Modifier.height(NostosSpacing.medium))
                        NostosButton(
                            text = stringResource(R.string.documents_continue_in_nostos),
                            onClick = onContinueInWeb,
                            style = NostosButtonStyle.Outline,
                            leadingIcon = painterResource(R.drawable.ic_arrow_up_right),
                            modifier = Modifier.testTag("document-continue-web"),
                        )
                    }
                    Spacer(Modifier.height(NostosSpacing.large))
                    when {
                        writing.content != null -> {
                            if (blocks.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.documents_empty_document),
                                    modifier = Modifier.testTag("document-empty"),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = colors.muted,
                                )
                            } else {
                                DocumentContent(
                                    blocks = blocks,
                                    onOpenCitation = onOpenCitation,
                                    onOpenLink = onOpenLink,
                                    modifier = Modifier.testTag("document-content"),
                                )
                            }
                        }

                        state.needsConnection -> {
                            EmptyState(
                                title = stringResource(R.string.documents_content_unavailable_title),
                                body = stringResource(R.string.documents_content_unavailable_body),
                                modifier = Modifier.testTag("document-unavailable"),
                            ) {
                                NostosButton(
                                    text = stringResource(R.string.action_try_again),
                                    onClick = onRetry,
                                    style = NostosButtonStyle.Outline,
                                    modifier = Modifier.testTag("document-retry"),
                                )
                            }
                        }

                        else -> {
                            Text(
                                text = stringResource(R.string.documents_loading_document),
                                modifier = Modifier.testTag("document-loading-content"),
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.muted,
                            )
                        }
                    }
                    Spacer(Modifier.height(NostosSpacing.xLarge))
                    LineDivider()
                    Spacer(Modifier.height(NostosSpacing.medium))
                    Text(
                        text = stringResource(R.string.documents_kept_heading),
                        modifier = Modifier.semantics { heading() }.testTag("document-notes-heading"),
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.text,
                    )
                    Spacer(Modifier.height(NostosSpacing.small))
                    if (state.notes.isEmpty()) {
                        Text(
                            text = stringResource(R.string.documents_notes_empty),
                            modifier = Modifier.testTag("document-notes-empty"),
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.muted,
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(NostosSpacing.medium)) {
                            state.notes.forEach { note ->
                                KeptNoteRow(
                                    note = note,
                                    onOpen = { onOpenNote(note) },
                                    onRemove = { onRemoveNote(note.noteId) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KeptNoteRow(
    note: WritingKeptNote,
    onOpen: () -> Unit,
    onRemove: () -> Unit,
) {
    val colors = NostosTheme.colors
    Column(
        modifier = Modifier.fillMaxWidth().testTag("document-note-${note.noteId}"),
        verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
    ) {
        val quote = note.selectedText?.takeIf { it.isNotBlank() }
        if (quote != null) {
            QuoteBlock(
                text = quote,
                style = MaterialTheme.typography.titleLarge,
            )
        }
        if (note.content.isNotBlank()) {
            Text(
                text = note.content,
                modifier = Modifier.padding(top = if (quote != null) NostosSpacing.small else NostosSpacing.none),
                style = MaterialTheme.typography.bodyLarge,
                color = if (quote != null) colors.muted else colors.text,
            )
        }
        val bookTitle = note.bookTitle?.takeIf { it.isNotBlank() }
        val bookAuthor = note.bookAuthor?.takeIf { it.isNotBlank() }
        val meta =
            when {
                bookTitle != null && bookAuthor != null -> {
                    stringResource(R.string.book_meta_join, bookTitle, bookAuthor)
                }

                bookTitle != null -> {
                    bookTitle
                }

                else -> {
                    bookAuthor.orEmpty()
                }
            }
        if (meta.isNotEmpty()) {
            Text(
                text = meta,
                style = NostosType.detailMuted,
                color = colors.lightText,
            )
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
            verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            NostosTextAction(
                text = stringResource(R.string.documents_note_open),
                onClick = onOpen,
                modifier = Modifier.testTag("document-note-open-${note.noteId}"),
            )
            NostosTextAction(
                text = stringResource(R.string.documents_note_remove),
                onClick = onRemove,
                danger = true,
                modifier = Modifier.testTag("document-note-remove-${note.noteId}"),
            )
        }
        LineDivider()
    }
}
