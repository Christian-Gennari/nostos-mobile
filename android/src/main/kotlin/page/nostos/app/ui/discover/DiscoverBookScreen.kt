package page.nostos.app.ui.discover

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import page.nostos.app.R
import page.nostos.app.ui.components.BackButton
import page.nostos.app.ui.components.EmptyState
import page.nostos.app.ui.components.LineDivider
import page.nostos.app.ui.components.NostosActionRow
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosChoiceRow
import page.nostos.app.ui.components.NostosSheet
import page.nostos.app.ui.components.NostosTextAction
import page.nostos.app.ui.components.NostosTopBarIconButton
import page.nostos.app.ui.components.QuietNotice
import page.nostos.app.ui.components.QuoteBlock
import page.nostos.app.ui.components.SectionHeading
import page.nostos.app.ui.components.adaptiveContentMaxWidth
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.shared.repository.DiscoverBook
import page.nostos.shared.repository.DiscoverCopy
import page.nostos.shared.repository.DiscoverMention

private const val PAGE_PREFIX = "p. "

/**
 * One suggested book. The page is for deciding whether to read it, so it opens
 * with what the book is about. Where the reader's own books name it comes last.
 */
@Composable
fun DiscoverBookScreen(
    state: DiscoverBookUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onSave: () -> Unit,
    onOpenToRead: () -> Unit,
    onFindCopy: () -> Unit,
    onCloseCopies: () -> Unit,
    onGetCopy: (DiscoverCopy) -> Unit,
    onAddOwnCopy: () -> Unit,
    onNotForMe: () -> Unit,
    onOpenBook: (String) -> Unit,
    onOpenSource: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    Box(
        modifier = modifier.fillMaxSize().background(colors.background),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier =
                Modifier
                    .widthIn(max = adaptiveContentMaxWidth())
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = NostosSpacing.screen)
                    .padding(top = NostosSpacing.xSmall, bottom = NostosSpacing.xScreen)
                    .testTag("discover-book"),
        ) {
            BackButton(onClick = onBack)
            BookHead(state)
            BookActions(state, onSave, onOpenToRead, onFindCopy, onAddOwnCopy, onNotForMe, onOpenBook)
            when {
                state.book != null -> {
                    BookBody(state.author, state.book, onOpenBook, onOpenSource)
                }

                state.unavailable || state.notOnServer -> {
                    ListedDescription(state.ui.pick.description)
                    MissingPage(notOnServer = state.notOnServer, onRetry = onRetry)
                }

                else -> {
                    ListedDescription(state.ui.pick.description)
                    Text(
                        text = stringResource(R.string.discover_book_loading),
                        modifier = Modifier.padding(top = NostosSpacing.xLarge),
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.muted,
                    )
                }
            }
        }
        (state.copies as? DiscoverCopies.Found)?.let { found ->
            CopiesSheet(copies = found.copies, onClose = onCloseCopies, onGetCopy = onGetCopy)
        }
    }
}

/** The short description that came with the list, until the full page is here. */
@Composable
private fun ListedDescription(description: String?) {
    if (description.isNullOrBlank()) return
    SectionHeading(text = stringResource(R.string.discover_about_the_book))
    Text(text = description, style = NostosType.readingBody, color = NostosTheme.colors.text)
}

@Composable
private fun MissingPage(
    notOnServer: Boolean,
    onRetry: () -> Unit,
) {
    if (notOnServer) {
        QuietNotice(
            text = stringResource(R.string.discover_book_not_on_server),
            modifier = Modifier.padding(top = NostosSpacing.xLarge).testTag("discover-not-on-server"),
        )
        return
    }
    EmptyState(
        title = stringResource(R.string.discover_book_offline_title),
        body = stringResource(R.string.discover_book_offline_body),
    ) {
        NostosButton(
            text = stringResource(R.string.action_try_again),
            onClick = onRetry,
            style = NostosButtonStyle.Outline,
        )
    }
}

@Composable
private fun BookHead(state: DiscoverBookUiState) {
    val colors = NostosTheme.colors
    val pick = state.ui.pick
    Row(modifier = Modifier.fillMaxWidth().padding(top = NostosSpacing.small)) {
        PickCover(pick, Modifier.width(NostosSizes.discoverSpotlightCoverWidth))
        Column(modifier = Modifier.weight(1f).padding(start = NostosSpacing.large)) {
            Text(
                text = state.title,
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
                color = colors.text,
            )
            Text(
                text = state.author,
                modifier = Modifier.padding(top = NostosSpacing.xSmall),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.text,
            )
            val facts = pick.copy(author = "").byline()
            if (facts.isNotEmpty()) {
                Text(
                    text = facts,
                    modifier = Modifier.padding(top = NostosSpacing.xSmall),
                    style = NostosType.detailMuted,
                    color = colors.muted,
                )
            }
        }
    }
    if (pick.why.isNotBlank()) {
        Text(
            text = pick.why,
            modifier = Modifier.padding(top = NostosSpacing.medium),
            style = MaterialTheme.typography.bodyLarge,
            color = colors.text,
        )
    }
}

@Composable
private fun BookActions(
    state: DiscoverBookUiState,
    onSave: () -> Unit,
    onOpenToRead: () -> Unit,
    onFindCopy: () -> Unit,
    onAddOwnCopy: () -> Unit,
    onNotForMe: () -> Unit,
    onOpenBook: (String) -> Unit,
) {
    val owned = state.ui.ownedBookId
    NostosActionRow(modifier = Modifier.padding(top = NostosSpacing.medium)) {
        if (owned != null) {
            NostosButton(
                text = stringResource(R.string.discover_open_in_library),
                onClick = { onOpenBook(owned) },
            )
            return@NostosActionRow
        }
        if (state.ui.inToRead) {
            NostosButton(
                text = stringResource(R.string.discover_in_to_read),
                onClick = onOpenToRead,
                modifier = Modifier.testTag("discover-in-to-read"),
                style = NostosButtonStyle.Outline,
                leadingIcon = painterResource(R.drawable.ic_check),
            )
        } else {
            NostosButton(
                text = stringResource(R.string.discover_add_to_read),
                onClick = onSave,
                modifier = Modifier.testTag("discover-save"),
            )
        }
        if (!state.notOnServer) {
            NostosButton(
                text = stringResource(R.string.discover_find_copy),
                onClick = onFindCopy,
                modifier = Modifier.testTag("discover-find-copy"),
                enabled = state.copies != DiscoverCopies.Searching,
                style = NostosButtonStyle.Outline,
            )
        }
    }
    val notice =
        when {
            state.saveFailed -> R.string.discover_change_failed
            state.copies == DiscoverCopies.Searching -> R.string.discover_copies_searching
            state.copies == DiscoverCopies.NoneFree -> R.string.discover_copies_none
            state.copies == DiscoverCopies.OnItsWay -> R.string.discover_copies_on_its_way
            state.copies == DiscoverCopies.Failed -> R.string.discover_copies_failed
            else -> null
        }
    if (notice != null) {
        QuietNotice(
            text = stringResource(notice),
            modifier = Modifier.padding(top = NostosSpacing.small).testTag("discover-notice"),
        )
    }
    if (owned == null) {
        if (state.copies == DiscoverCopies.NoneFree) {
            NostosTextAction(
                text = stringResource(R.string.discover_add_own_copy),
                onClick = onAddOwnCopy,
                modifier = Modifier.testTag("discover-own-copy"),
            )
        }
        NostosTextAction(
            text = stringResource(R.string.discover_dismiss_pick),
            onClick = onNotForMe,
            modifier = Modifier.testTag("discover-not-for-me"),
            enabled =
                state.ui.pick.key
                    .isNotBlank(),
        )
    }
}

@Composable
private fun BookBody(
    author: String,
    book: DiscoverBook,
    onOpenBook: (String) -> Unit,
    onOpenSource: (String) -> Unit,
) {
    val colors = NostosTheme.colors
    SectionHeading(text = stringResource(R.string.discover_about_the_book))
    val description = book.description
    if (description == null) {
        Text(
            text = stringResource(R.string.discover_no_description),
            style = MaterialTheme.typography.bodyLarge,
            color = colors.muted,
        )
    } else {
        Text(text = description, style = NostosType.readingBody, color = colors.text)
    }
    book.sourceUrl?.let { url ->
        BookLink(
            text = book.descriptionSource ?: stringResource(R.string.discover_open_catalogue),
            onClick = { onOpenSource(url) },
        )
    }
    if (book.notes.isNotEmpty()) {
        SectionHeading(text = stringResource(R.string.discover_what_you_wrote))
        book.notes.forEach { note ->
            Mention(
                mention = note,
                source =
                    stringResource(
                        if (note.isHighlight) R.string.discover_your_highlight_in else R.string.discover_your_note_in,
                        note.bookTitle,
                    ),
                onOpenBook = onOpenBook,
            )
        }
    }
    if (book.sameAuthor.isNotEmpty()) {
        SectionHeading(text = stringResource(R.string.discover_you_have_by, author))
        book.sameAuthor.forEach { owned ->
            BookLink(text = owned.title, onClick = { onOpenBook(owned.bookId) })
        }
    }
    if (book.passages.isNotEmpty() || book.citedIn.isNotEmpty()) {
        BooksThatNameIt(book, onOpenBook)
    }
}

/** Where the reader's own books name it: proof of the reason, closed until it is asked for. */
@Composable
private fun BooksThatNameIt(
    book: DiscoverBook,
    onOpenBook: (String) -> Unit,
) {
    val colors = NostosTheme.colors
    var open by rememberSaveable(book.pick.key) { mutableStateOf(false) }
    val count = (book.passages + book.citedIn).distinctBy { it.bookId }.size
    val state = stringResource(if (open) R.string.discover_mentions_open else R.string.discover_mentions_closed)
    LineDivider(modifier = Modifier.padding(top = NostosSpacing.xLarge))
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = NostosSizes.touchTarget)
                .clickable(role = Role.Button) { open = !open }
                .semantics { stateDescription = state }
                .padding(vertical = NostosSpacing.medium)
                .testTag("discover-mentions"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.discover_what_books_say),
            modifier = Modifier.weight(1f).semantics { heading() },
            style = MaterialTheme.typography.titleMedium,
            color = colors.text,
        )
        Text(
            text = pluralStringResource(R.plurals.discover_mentions_books, count, count),
            modifier = Modifier.padding(horizontal = NostosSpacing.small),
            style = NostosType.detailMuted,
            color = colors.muted,
        )
        Icon(
            painter = painterResource(if (open) R.drawable.ic_caret_up else R.drawable.ic_caret_down),
            contentDescription = null,
            modifier = Modifier.size(NostosSizes.statusIcon),
            tint = colors.muted,
        )
    }
    if (open) {
        book.passages.forEach { passage ->
            Mention(
                mention = passage,
                source = listOfNotNull(passage.bookTitle, passage.location).joinToString(", "),
                onOpenBook = onOpenBook,
            )
        }
        if (book.citedIn.isNotEmpty()) {
            Text(
                text =
                    stringResource(
                        if (book.passages.isEmpty()) R.string.discover_cited_in else R.string.discover_also_cited_in,
                    ),
                style = NostosType.detailMuted,
                color = colors.lightText,
            )
            book.citedIn.forEach { cited ->
                // A chapter name says nothing about a footnote; its page does.
                val page = cited.location?.takeIf { it.startsWith(PAGE_PREFIX) }
                BookLink(
                    text = listOfNotNull(cited.bookTitle, page).joinToString(", "),
                    onClick = { onOpenBook(cited.bookId) },
                )
            }
        }
    }
}

@Composable
private fun Mention(
    mention: DiscoverMention,
    source: String,
    onOpenBook: (String) -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button) { onOpenBook(mention.bookId) }
                .padding(bottom = NostosSpacing.large),
    ) {
        QuoteBlock(text = mention.text, style = NostosType.readingBody)
        Text(
            text = source,
            modifier =
                Modifier.padding(
                    start = NostosSizes.quoteRailPaddingStart,
                    top = NostosSpacing.xSmall,
                ),
            style = NostosType.detailMuted,
            color = NostosTheme.colors.muted,
        )
    }
}

/** A line that opens a book or a page, with a full touch target. */
@Composable
private fun BookLink(
    text: String,
    onClick: () -> Unit,
) {
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = NostosSizes.touchTarget)
                .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(text = text, style = MaterialTheme.typography.bodyMedium, color = NostosTheme.colors.accent)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CopiesSheet(
    copies: List<DiscoverCopy>,
    onClose: () -> Unit,
    onGetCopy: (DiscoverCopy) -> Unit,
) {
    NostosSheet(onDismissRequest = onClose, modifier = Modifier.testTag("discover-copies-sheet")) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = NostosSpacing.screen)
                    .padding(bottom = NostosSpacing.xLarge),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.discover_copies_title),
                    modifier = Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall,
                    color = NostosTheme.colors.text,
                )
                NostosTopBarIconButton(
                    painter = painterResource(R.drawable.ic_close),
                    contentDescription = stringResource(R.string.discover_close),
                    onClick = onClose,
                    inset = NostosSpacing.none,
                )
            }
            copies.forEach { copy ->
                NostosChoiceRow(
                    title = copy.providerName,
                    subtitle = copy.detail ?: copy.title,
                    onClick = { onGetCopy(copy) },
                    modifier = Modifier.padding(top = NostosSpacing.small),
                    leadingIcon =
                        painterResource(
                            if (copy.isAudiobook) R.drawable.ic_headphones else R.drawable.ic_book,
                        ),
                )
            }
        }
    }
}
