package page.nostos.app.ui.screens.toread

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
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
import page.nostos.app.ui.components.SectionHeading
import page.nostos.app.ui.components.coverDescription
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ToReadAcquireSheet(
    acquire: ToReadAcquireState,
    onClose: () -> Unit,
    onChooseBook: (String) -> Unit,
    onAddBook: (ToReadAcquireState) -> Unit,
) {
    val colors = NostosTheme.colors
    var query by remember(acquire.entryId) { mutableStateOf("") }
    val needle = query.trim().lowercase(Locale.ROOT)
    val matches =
        remember(acquire.choices, needle) {
            if (needle.isEmpty()) {
                acquire.choices
            } else {
                acquire.choices.filter { choice ->
                    choice.title.lowercase(Locale.ROOT).contains(needle) ||
                        choice.author
                            .orEmpty()
                            .lowercase(Locale.ROOT)
                            .contains(needle)
                }
            }
        }
    NostosSheet(onDismissRequest = { if (!acquire.busy) onClose() }) {
        LazyColumn(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding(),
            contentPadding =
                PaddingValues(
                    start = NostosSpacing.screen,
                    end = NostosSpacing.screen,
                    bottom = NostosSpacing.xLarge,
                ),
        ) {
            item(key = "acquire-head") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(R.string.toread_acquire_title),
                        modifier = Modifier.semantics { heading() },
                        style = MaterialTheme.typography.headlineSmall,
                        color = colors.text,
                    )
                    Spacer(Modifier.height(NostosSpacing.small))
                    Text(
                        text = acquire.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.text,
                    )
                    if (!acquire.author.isNullOrBlank()) {
                        Text(
                            text = acquire.author.orEmpty(),
                            modifier = Modifier.padding(top = NostosSpacing.xSmall),
                            style = NostosType.detailMuted,
                            color = colors.muted,
                        )
                    }
                    if (acquire.hasReason) {
                        Spacer(Modifier.height(NostosSpacing.medium))
                        Text(
                            text = stringResource(R.string.toread_acquire_reason_note),
                            style = NostosType.detailMuted,
                            color = colors.muted,
                        )
                    }
                }
            }
            item(key = "acquire-library-heading") {
                SectionHeading(
                    text = stringResource(R.string.toread_acquire_from_library),
                    modifier = Modifier.padding(top = NostosSpacing.large),
                )
            }
            if (acquire.choices.isEmpty()) {
                item(key = "acquire-no-books") {
                    Text(
                        text = stringResource(R.string.toread_acquire_no_books),
                        modifier = Modifier.padding(top = NostosSpacing.small),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted,
                    )
                }
            } else {
                item(key = "acquire-search") {
                    SearchField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = stringResource(R.string.toread_book_search),
                        modifier = Modifier.padding(top = NostosSpacing.small),
                    )
                }
                if (matches.isEmpty()) {
                    item(key = "acquire-no-match") {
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
                        key = { choice -> "acquire-${choice.id}" },
                    ) { choice ->
                        AcquireChoiceRow(
                            choice = choice,
                            enabled = !acquire.busy,
                            onClick = { onChooseBook(choice.id) },
                        )
                    }
                }
            }
            if (acquire.failed) {
                item(key = "acquire-failed") {
                    HelpNotice(
                        title = stringResource(R.string.toread_acquire_failed),
                        modifier = Modifier.padding(top = NostosSpacing.medium),
                        danger = true,
                    )
                }
            }
            item(key = "acquire-actions") {
                Column(modifier = Modifier.padding(top = NostosSpacing.large)) {
                    NostosButton(
                        text = stringResource(R.string.toread_acquire_add_book),
                        onClick = { onAddBook(acquire) },
                        enabled = !acquire.busy,
                        style = NostosButtonStyle.Outline,
                    )
                    Spacer(Modifier.height(NostosSpacing.small))
                    NostosButton(
                        text = stringResource(R.string.action_cancel),
                        onClick = onClose,
                        enabled = !acquire.busy,
                        style = NostosButtonStyle.Quiet,
                    )
                }
            }
        }
    }
}

@Composable
private fun AcquireChoiceRow(
    choice: ToReadAcquireChoice,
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
                ).semantics(mergeDescendants = true) { role = Role.Button }
                .padding(vertical = NostosSpacing.xSmall),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BookCover(
            bookId = choice.id,
            coverVersion = choice.coverVersion,
            title = choice.title,
            author = choice.author,
            modifier = Modifier.width(NostosSizes.rowCoverWidth),
            contentDescription = coverDescription(choice.title, choice.author),
        )
        Spacer(Modifier.width(NostosSpacing.medium))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = choice.title,
                style = MaterialTheme.typography.titleMedium,
                color = colors.text,
            )
            if (!choice.author.isNullOrBlank()) {
                Text(
                    text = choice.author.orEmpty(),
                    modifier = Modifier.padding(top = NostosSpacing.xSmall),
                    style = NostosType.detailMuted,
                    color = colors.muted,
                )
            }
        }
    }
}
