package page.nostos.app.ui.screens.toread

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import page.nostos.app.R
import page.nostos.app.ui.components.BookCover
import page.nostos.app.ui.components.HelpNotice
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosSheet
import page.nostos.app.ui.components.SearchField
import page.nostos.app.ui.components.coverDescription
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.shared.repository.BookSummary
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ToReadLibraryPickerSheet(
    picker: ToReadLibraryPickerState,
    books: List<BookSummary>,
    listedBookIds: Set<String>,
    onClose: () -> Unit,
    onPick: (BookSummary) -> Unit,
) {
    val colors = NostosTheme.colors
    var query by remember { mutableStateOf("") }
    val needle = query.trim().lowercase(Locale.ROOT)
    val matches =
        remember(books, needle) {
            if (needle.isEmpty()) {
                books
            } else {
                books.filter { book ->
                    book.title.lowercase(Locale.ROOT).contains(needle) ||
                        book.author
                            .orEmpty()
                            .lowercase(Locale.ROOT)
                            .contains(needle)
                }
            }
        }
    NostosSheet(onDismissRequest = { if (!picker.busy) onClose() }) {
        LazyColumn(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .testTag("toread-library-picker-list")
                    .navigationBarsPadding()
                    .imePadding(),
            contentPadding =
                PaddingValues(
                    start = NostosSpacing.screen,
                    end = NostosSpacing.screen,
                    bottom = NostosSpacing.xLarge,
                ),
        ) {
            item(key = "picker-head") {
                Text(
                    text = stringResource(R.string.toread_acquire_from_library),
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall,
                    color = colors.text,
                )
            }
            if (books.isEmpty()) {
                item(key = "picker-no-books") {
                    Text(
                        text = stringResource(R.string.toread_acquire_no_books),
                        modifier = Modifier.padding(top = NostosSpacing.medium),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted,
                    )
                }
            } else {
                item(key = "picker-search") {
                    SearchField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = stringResource(R.string.toread_book_search),
                        modifier = Modifier.padding(top = NostosSpacing.medium),
                    )
                }
                if (matches.isEmpty()) {
                    item(key = "picker-no-match") {
                        Text(
                            text = stringResource(R.string.toread_acquire_no_match),
                            modifier = Modifier.padding(top = NostosSpacing.medium),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.muted,
                        )
                    }
                } else {
                    items(
                        items = matches,
                        key = { book -> "picker-${book.id}" },
                    ) { book ->
                        val listed = book.id in listedBookIds
                        LibraryBookRow(
                            book = book,
                            listed = listed,
                            enabled = !picker.busy && !listed,
                            onClick = { onPick(book) },
                        )
                    }
                }
            }
            if (picker.failed) {
                item(key = "picker-failed") {
                    HelpNotice(
                        title = stringResource(R.string.toread_add_from_library_failed),
                        modifier = Modifier.padding(top = NostosSpacing.medium),
                        danger = true,
                    )
                }
            }
            item(key = "picker-actions") {
                Column(modifier = Modifier.padding(top = NostosSpacing.large)) {
                    NostosButton(
                        text = stringResource(R.string.action_cancel),
                        onClick = onClose,
                        enabled = !picker.busy,
                        style = NostosButtonStyle.Quiet,
                    )
                }
            }
        }
    }
}

@Composable
private fun LibraryBookRow(
    book: BookSummary,
    listed: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = NostosTheme.colors
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = NostosSizes.touchTarget)
                .clickable(
                    enabled = enabled,
                    role = Role.Button,
                    onClick = onClick,
                ).semantics(mergeDescendants = true) {
                    role = Role.Button
                    if (!enabled) disabled()
                }.padding(vertical = NostosSpacing.xSmall),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BookCover(
            bookId = book.id,
            coverVersion = book.coverVersion,
            title = book.title,
            author = book.author,
            modifier = Modifier.width(NostosSizes.rowCoverWidth),
            contentDescription = coverDescription(book.title, book.author),
        )
        Spacer(Modifier.width(NostosSpacing.medium))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = book.title,
                style = MaterialTheme.typography.titleMedium,
                color = if (listed) colors.lightText else colors.text,
            )
            if (!book.author.isNullOrBlank()) {
                Text(
                    text = book.author.orEmpty(),
                    modifier = Modifier.padding(top = NostosSpacing.xSmall),
                    style = NostosType.detailMuted,
                    color = colors.muted,
                )
            }
        }
        if (listed) {
            Text(
                text = stringResource(R.string.toread_library_on_list),
                modifier = Modifier.padding(start = NostosSpacing.small),
                style = NostosType.detailMuted,
                color = colors.lightText,
            )
        }
    }
}
