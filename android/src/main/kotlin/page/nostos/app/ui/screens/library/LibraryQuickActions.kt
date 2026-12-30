package page.nostos.app.ui.screens.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import page.nostos.app.R
import page.nostos.app.ui.components.HelpNotice
import page.nostos.app.ui.components.NostosCompactButton
import page.nostos.app.ui.components.LineDivider
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosDialog
import page.nostos.app.ui.components.NostosIconButton
import page.nostos.app.ui.components.NostosListAction
import page.nostos.app.ui.components.NostosSegmented
import page.nostos.app.ui.components.NostosSheet
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.shared.repository.BookType
import page.nostos.shared.repository.LibraryFilter
import page.nostos.shared.repository.LibraryWriteKind
import page.nostos.shared.repository.ReadingStatus

/** The quick actions for one book, opened by a long press. */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun LibraryQuickActionsSheet(
    quickActions: QuickActionsState,
    canEditBooks: Boolean,
    canDeleteBooks: Boolean,
    onDismiss: () -> Unit,
    onStatusSelect: (String, ReadingStatus) -> Unit,
    onFavouriteChange: (String, Boolean) -> Unit,
    onRatingChange: (String, Int) -> Unit,
    onCollections: (String) -> Unit,
    onSelect: (String) -> Unit,
    onDelete: (String) -> Unit,
) {
    val colors = NostosTheme.colors
    val book = quickActions.book
    NostosSheet(onDismissRequest = onDismiss) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .testTag("library-quick-actions")
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = NostosSpacing.screen)
                    .padding(bottom = NostosSpacing.xScreen),
        ) {
            Text(
                text = book.title,
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
                color = colors.text,
            )
            if (!book.author.isNullOrBlank()) {
                Text(
                    text = book.author.orEmpty(),
                    modifier = Modifier.padding(top = NostosSpacing.xSmall),
                    style = NostosType.detailMuted,
                    color = colors.muted,
                )
            }
            Spacer(Modifier.height(NostosSpacing.large))
            NostosSegmented(
                options = ReadingStatus.entries.map { it to statusLabel(it) },
                selected = book.readingStatus,
                onSelect = { onStatusSelect(book.id, it) },
                modifier = Modifier.testTag("quick-status"),
            )
            Spacer(Modifier.height(NostosSpacing.small))
            if (canEditBooks) {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .testTag("quick-rating"),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    for (star in 1..5) {
                        val label = pluralStringResource(R.plurals.library_rate_stars, star, star)
                        NostosIconButton(
                            painter =
                                painterResource(
                                    if (star <= book.rating) R.drawable.ic_star_filled else R.drawable.ic_star,
                                ),
                            contentDescription = label,
                            onClick = { onRatingChange(book.id, if (book.rating == star) 0 else star) },
                            tint = if (star <= book.rating) colors.text else colors.lightText,
                        )
                    }
                }
                Spacer(Modifier.height(NostosSpacing.small))
                LineDivider()
                NostosListAction(
                    text =
                        stringResource(
                            if (book.favourite) R.string.library_quick_unfavourite else R.string.library_quick_favourite,
                        ),
                    painter =
                        painterResource(if (book.favourite) R.drawable.ic_heart_filled else R.drawable.ic_heart),
                    onClick = { onFavouriteChange(book.id, !book.favourite) },
                    modifier = Modifier.testTag("quick-favourite"),
                )
                NostosListAction(
                    text = stringResource(R.string.library_quick_collections),
                    painter = painterResource(R.drawable.ic_folder),
                    onClick = { onCollections(book.id) },
                    modifier = Modifier.testTag("quick-collections"),
                )
            }
            NostosListAction(
                text = stringResource(R.string.library_quick_select),
                painter = painterResource(R.drawable.ic_check_square),
                onClick = { onSelect(book.id) },
                modifier = Modifier.testTag("quick-select"),
            )
            if (canDeleteBooks) {
                NostosListAction(
                    text = stringResource(R.string.library_quick_delete),
                    painter = painterResource(R.drawable.ic_trash),
                    onClick = { onDelete(book.id) },
                    danger = true,
                    modifier = Modifier.testTag("quick-delete"),
                )
            }
        }
    }
}

/** The web's question when a finished edition has other unfinished editions. */
@Composable
internal fun LibraryFinishEditionsDialog(
    prompt: FinishEditionsPromptState,
    onFinishAll: () -> Unit,
    onFinishOnly: () -> Unit,
    onDismiss: () -> Unit,
) {
    val names = editionPromptNames(prompt.otherEditions)
    NostosDialog(
        title = stringResource(R.string.library_finish_other_title),
        body = pluralStringResource(R.plurals.library_finish_other_body, prompt.otherEditions.size, names),
        confirmText = stringResource(R.string.library_finish_all_editions),
        onConfirm = onFinishAll,
        onDismiss = onDismiss,
        modifier = Modifier.testTag("library-finish-editions-dialog"),
        content = {
            NostosButton(
                text = stringResource(R.string.library_finish_only_this),
                onClick = onFinishOnly,
                style = NostosButtonStyle.Outline,
                modifier = Modifier.testTag("library-finish-only-edition"),
            )
        },
    )
}

/** A refused queued write: what happened, the book or collection name, the server's reason, and Dismiss. */
@Composable
internal fun LibraryFailureNoticeCard(
    notice: LibraryFailureNotice,
    onDismiss: () -> Unit,
) {
    val name = notice.name?.takeIf { it.isNotBlank() }
    val subject =
        name?.let {
            stringResource(
                if (notice.kind == LibraryWriteKind.Collection) {
                    R.string.library_failure_collection
                } else {
                    R.string.library_failure_book
                },
                it,
            )
        }
    val body = listOfNotNull(subject, notice.message?.takeIf { it.isNotBlank() }).joinToString("\n").ifEmpty { null }
    HelpNotice(
        title = stringResource(R.string.library_write_failed_title),
        body = body,
        modifier = Modifier.testTag("library-failure-notice"),
        danger = true,
    ) {
        NostosCompactButton(
            text = stringResource(R.string.library_failure_dismiss),
            onClick = onDismiss,
            style = NostosButtonStyle.Outline,
            modifier = Modifier.testTag("library-failure-dismiss"),
        )
    }
}

/** Confirms deleting one book from the library. */
@Composable
internal fun LibraryDeleteBookDialog(
    dialog: LibraryDialogState.DeleteBook,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val title =
        if (dialog.title.isBlank()) {
            stringResource(R.string.library_delete_book_title_generic)
        } else {
            stringResource(R.string.library_delete_book_title, dialog.title)
        }
    NostosDialog(
        title = title,
        body = stringResource(R.string.library_delete_book_body),
        confirmText = stringResource(R.string.library_delete_book_confirm),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        danger = true,
        modifier = Modifier.testTag("library-delete-book-dialog"),
    )
}

@Composable
private fun editionPromptNames(editions: List<EditionPromptItem>): String {
    val base =
        editions.map { edition ->
            when {
                edition.type == BookType.Audiobook -> {
                    stringResource(R.string.book_type_audiobook)
                }

                edition.type == BookType.Physical -> {
                    stringResource(R.string.book_type_physical)
                }

                edition.format?.trim()?.lowercase() == LibraryFilter.FORMAT_PDF -> {
                    stringResource(R.string.library_format_pdf)
                }

                else -> {
                    stringResource(R.string.book_type_ebook)
                }
            }
        }
    val counts = base.groupingBy { it }.eachCount()
    val seen = mutableMapOf<String, Int>()
    val labels =
        base.mapIndexed { index, name ->
            if ((counts[name] ?: 0) <= 1) {
                name
            } else {
                val edition = editions[index].edition?.trim().orEmpty()
                val year =
                    Regex("\\b(\\d{4})\\b")
                        .find(editions[index].published.orEmpty())
                        ?.groupValues
                        ?.get(1)
                        .orEmpty()
                val detail = edition.ifEmpty { year }
                if (detail.isNotEmpty()) {
                    stringResource(R.string.library_edition_detail, name, detail)
                } else {
                    val copy = (seen[name] ?: 0) + 1
                    seen[name] = copy
                    stringResource(R.string.library_edition_copy, name, copy)
                }
            }
        }
    return joinEditionNames(labels)
}

@Composable
private fun joinEditionNames(names: List<String>): String =
    when (names.size) {
        0 -> {
            ""
        }

        1 -> {
            names.first()
        }

        2 -> {
            stringResource(R.string.library_edition_list_last, names[0], names[1])
        }

        else -> {
            val separator = stringResource(R.string.library_edition_list_separator)
            stringResource(
                R.string.library_edition_list_last,
                names.dropLast(1).joinToString(separator),
                names.last(),
            )
        }
    }
