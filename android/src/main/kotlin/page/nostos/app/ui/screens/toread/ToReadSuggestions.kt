package page.nostos.app.ui.screens.toread

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import page.nostos.app.R
import page.nostos.app.ui.components.NostosTextAction
import page.nostos.app.ui.components.NostosTopBarIconButton
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.shared.repository.ReadingListSuggestedBook

/** A book on the shelf that looks like this entry: one line to link it or wave it away. */
@Composable
internal fun ToReadSuggestions(
    entry: ToReadEntry,
    onLink: (ReadingListSuggestedBook) -> Unit,
    onDismiss: (ReadingListSuggestedBook) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    val item = entry.entry
    val linkedId = item.bookId ?: item.linkedBookId
    val suggestions = if (linkedId == null) item.visibleSuggestedBooks else emptyList()
    if (suggestions.isEmpty()) return
    Column(modifier = modifier.fillMaxWidth().padding(top = NostosSpacing.small)) {
        suggestions.forEach { suggestion ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text =
                        stringResource(
                            R.string.toread_suggestion_line,
                            listOfNotNull(suggestion.title, suggestion.author?.takeIf { it.isNotBlank() }).joinToString(" · "),
                        ),
                    modifier = Modifier.weight(1f),
                    style = NostosType.detailMuted,
                    color = colors.muted,
                )
                NostosTextAction(
                    text = stringResource(R.string.toread_suggestion_link),
                    onClick = { onLink(suggestion) },
                )
                NostosTopBarIconButton(
                    painter = painterResource(R.drawable.ic_close),
                    contentDescription = stringResource(R.string.toread_suggestion_dismiss_title, suggestion.title),
                    onClick = { onDismiss(suggestion) },
                    tint = colors.muted,
                )
            }
        }
    }
}
