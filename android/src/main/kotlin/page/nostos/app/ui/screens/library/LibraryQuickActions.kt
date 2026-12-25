package page.nostos.app.ui.screens.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import page.nostos.app.R
import page.nostos.app.ui.components.HelpNotice
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosChip
import page.nostos.app.ui.components.NostosDialog
import page.nostos.app.ui.components.NostosSheet
import page.nostos.app.ui.components.NostosSwitch
import page.nostos.app.ui.components.NostosTextAction
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.shared.repository.BookType
import page.nostos.shared.repository.LibraryFilter
import page.nostos.shared.repository.LibraryWriteKind
import page.nostos.shared.repository.ReadingStatus

/** The quick actions for one book, opened by long press or the list row's overflow button. */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun LibraryQuickActionsSheet(
    quickActions: QuickActionsState,
    canEditBooks: Boolean,
    canDeleteBooks: Boolean,
    onDismiss: () -> Unit,
    onOpen: (String) -> Unit,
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
            Spacer(Modifier.padding(top = NostosSpacing.small))
            LibraryActionRow(
                text = stringResource(R.string.library_quick_open),
                onClick = { onOpen(book.id) },
                modifier = Modifier.testTag("quick-open"),
            )
            Spacer(Modifier.padding(top = NostosSpacing.small))
            Text(
                text = stringResource(R.string.library_status_label),
                style = NostosType.sectionLabel,
                color = colors.text,
            )
            Spacer(Modifier.padding(top = NostosSpacing.xSmall))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
                verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
            ) {
                ReadingStatus.entries.forEach { status ->
                    NostosChip(
                        label = statusLabel(status),
                        selected = book.readingStatus == status,
                        onClick = { onStatusSelect(book.id, status) },
                        modifier = Modifier.testTag("quick-status-${status.wire}"),
                    )
                }
            }
            Spacer(Modifier.padding(top = NostosSpacing.small))
            if (canEditBooks) {
                val favouriteLabel = stringResource(R.string.library_quick_favourite)
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = NostosSizes.touchTarget)
                            .padding(vertical = NostosSpacing.xSmall),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = favouriteLabel,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.text,
                    )
                    NostosSwitch(
                        checked = book.favourite,
                        onCheckedChange = { onFavouriteChange(book.id, it) },
                        modifier =
                            Modifier
                                .testTag("quick-favourite")
                                .semantics { contentDescription = favouriteLabel },
                    )
                }
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = NostosSizes.touchTarget)
                            .padding(vertical = NostosSpacing.xSmall),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.library_quick_rating),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.text,
                    )
                    Row(
                        modifier = Modifier.testTag("quick-rating"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        for (star in 1..5) {
                            val label = pluralStringResource(R.plurals.library_rate_stars, star, star)
                            Box(
                                modifier =
                                    Modifier
                                        .size(NostosSizes.touchTarget)
                                        .clickable(
                                            role = Role.Button,
                                            onClickLabel = label,
                                            onClick = { onRatingChange(book.id, if (book.rating == star) 0 else star) },
                                        ).semantics {
                                            role = Role.Button
                                            contentDescription = label
                                        },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    painter =
                                        painterResource(
                                            if (star <= book.rating) R.drawable.ic_star_filled else R.drawable.ic_star,
                                        ),
                                    contentDescription = null,
                                    modifier = Modifier.size(NostosSizes.iconMedium),
                                    tint = if (star <= book.rating) colors.accent else colors.lightText,
                                )
                            }
                        }
                    }
                }
                LibraryActionRow(
                    text = stringResource(R.string.library_quick_collections),
                    onClick = { onCollections(book.id) },
                    modifier = Modifier.testTag("quick-collections"),
                )
            }
            LibraryActionRow(
                text = stringResource(R.string.library_quick_select),
                onClick = { onSelect(book.id) },
                modifier = Modifier.testTag("quick-select"),
            )
            if (canDeleteBooks) {
                LibraryActionRow(
                    text = stringResource(R.string.library_quick_delete),
                    onClick = { onDelete(book.id) },
                    danger = true,
                    modifier = Modifier.testTag("quick-delete"),
                )
            }
        }
    }
}

/** A 48 dp text action row for a sheet or menu surface. */
@Composable
internal fun LibraryActionRow(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    painter: Painter? = null,
    danger: Boolean = false,
) {
    val colors = NostosTheme.colors
    val contentColor = if (danger) colors.error else colors.text
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = NostosSizes.touchTarget)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(vertical = NostosSpacing.small),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
    ) {
        if (painter != null) {
            Icon(
                painter = painter,
                contentDescription = null,
                modifier = Modifier.size(NostosSizes.iconSmall),
                tint = contentColor,
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = contentColor,
        )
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

/** A refused queued write: the server's message, the book or collection name, and Dismiss. */
@Composable
internal fun LibraryFailureNoticeCard(
    notice: LibraryFailureNotice,
    onDismiss: () -> Unit,
) {
    val title = notice.message?.takeIf { it.isNotBlank() } ?: stringResource(R.string.library_write_failed_title)
    val name = notice.name?.takeIf { it.isNotBlank() }
    val body =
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
    HelpNotice(
        title = title,
        body = body,
        modifier = Modifier.testTag("library-failure-notice"),
        danger = true,
    ) {
        NostosTextAction(
            text = stringResource(R.string.library_failure_dismiss),
            onClick = onDismiss,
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
