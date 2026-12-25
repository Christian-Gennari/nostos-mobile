package page.nostos.app.ui.screens.toread

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import page.nostos.app.R
import page.nostos.app.ui.components.BookCover
import page.nostos.app.ui.components.NostosTextAction
import page.nostos.app.ui.components.coverDescription
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.shared.repository.BookSummary
import page.nostos.shared.repository.ReadingListSuggestedBook

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ToReadSuggestions(
    entry: ToReadEntry,
    books: List<BookSummary>,
    onLink: (ReadingListSuggestedBook) -> Unit,
    onDismiss: (ReadingListSuggestedBook) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    val item = entry.entry
    val linkedId = item.bookId ?: item.linkedBookId
    val suggestions = if (linkedId == null) item.visibleSuggestedBooks else emptyList()
    if (suggestions.isEmpty()) return
    val booksById = books.associateBy { it.id }
    Column(modifier = modifier.fillMaxWidth().padding(top = NostosSpacing.small)) {
        Text(
            text = stringResource(R.string.toread_suggestions_title),
            style = NostosType.detailMuted,
            color = colors.muted,
        )
        suggestions.forEach { suggestion ->
            val libraryBook = booksById[suggestion.id]
            val author = suggestion.author
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = NostosSpacing.xSmall),
                verticalAlignment = Alignment.Top,
            ) {
                BookCover(
                    bookId = suggestion.id,
                    coverVersion = suggestion.coverVersion ?: libraryBook?.coverVersion,
                    title = suggestion.title,
                    author = suggestion.author,
                    modifier = Modifier.width(NostosSizes.suggestionCoverWidth),
                    contentDescription = coverDescription(suggestion.title, suggestion.author),
                )
                Spacer(Modifier.width(NostosSpacing.medium))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = suggestion.title,
                        style = NostosType.sectionLabel,
                        color = colors.text,
                    )
                    if (!author.isNullOrBlank()) {
                        Text(
                            text = author,
                            modifier = Modifier.padding(top = NostosSpacing.xSmall),
                            style = NostosType.detailMuted,
                            color = colors.muted,
                        )
                    }
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
                        verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
                    ) {
                        NostosTextAction(
                            text = stringResource(R.string.toread_suggestion_link),
                            onClick = { onLink(suggestion) },
                        )
                        NostosTextAction(
                            text = stringResource(R.string.toread_suggestion_dismiss),
                            onClick = { onDismiss(suggestion) },
                        )
                    }
                }
            }
        }
    }
}
