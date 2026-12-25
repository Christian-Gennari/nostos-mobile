package page.nostos.app.ui.screens.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import page.nostos.app.R
import page.nostos.app.ui.components.BackButton
import page.nostos.app.ui.components.BookCover
import page.nostos.app.ui.components.EmptyState
import page.nostos.app.ui.components.HelpText
import page.nostos.app.ui.components.HelpTextNotice
import page.nostos.app.ui.components.LineDivider
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosChip
import page.nostos.app.ui.components.NostosTextAction
import page.nostos.app.ui.components.QuoteBlock
import page.nostos.app.ui.components.ScreenTitle
import page.nostos.app.ui.components.SearchField
import page.nostos.app.ui.components.SearchMarkedText
import page.nostos.app.ui.components.TopicLinkedText
import page.nostos.app.ui.components.adaptiveContentMaxWidth
import page.nostos.app.ui.components.coverDescription
import page.nostos.app.ui.components.highlightPen
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.app.ui.util.topicNameKey
import page.nostos.shared.repository.BookSummary
import page.nostos.shared.repository.Collection
import page.nostos.shared.repository.Topic

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    state: SearchUiState,
    onQueryChange: (String) -> Unit,
    onSubmitSearch: () -> Unit,
    onRecordSearch: () -> Unit,
    onClearRecent: () -> Unit,
    onRetry: () -> Unit,
    onOpenBook: (String) -> Unit,
    onOpenNote: (bookId: String, annotationId: String) -> Unit,
    onOpenTopic: (String) -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    onAskQuery: ((String) -> Unit)? = null,
    onOpenCollection: (String) -> Unit = {},
    onCommand: (SearchCommandId) -> Unit = {},
    assistantAvailable: Boolean = false,
) {
    val colors = NostosTheme.colors
    val keyboard = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }
    val darkTheme = !colors.isLight
    val parsedQuery = parseSearchQuery(state.query)
    val effectiveScope = if (state.term.isEmpty() && state.query.isNotBlank()) parsedQuery.scope else state.scope
    val effectiveTerm = if (state.term.isEmpty() && state.query.isNotBlank()) parsedQuery.term else state.term
    val commandEntries =
        searchCommandSpecs(darkTheme = darkTheme, assistantAvailable = assistantAvailable).map { spec ->
            SearchCommandEntry(
                id = spec.id,
                label = stringResource(spec.labelRes),
                sub = stringResource(spec.subRes),
                keywords = stringResource(spec.keywordsRes),
                iconRes = spec.iconRes,
            )
        }
    val visibleCommands =
        if (effectiveScope == SearchScope.All || effectiveScope == SearchScope.Commands) {
            matchSearchCommands(effectiveTerm, commandEntries)
        } else {
            emptyList()
        }
    LaunchedEffect(onBack) {
        if (onBack != null && state.query.isBlank()) {
            runCatching { focusRequester.requestFocus() }
        }
    }
    Box(
        modifier = modifier.fillMaxSize().background(colors.background),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier =
                Modifier
                    .widthIn(max = adaptiveContentMaxWidth())
                    .fillMaxWidth()
                    .fillMaxSize(),
            contentPadding =
                PaddingValues(
                    start = NostosSpacing.screen,
                    end = NostosSpacing.screen,
                    top = if (onBack != null) NostosSpacing.medium else NostosSpacing.xLarge,
                    bottom = NostosSpacing.xScreen,
                ),
        ) {
            item(key = "search-header") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (onBack != null) {
                        BackButton(onClick = onBack)
                        Spacer(Modifier.height(NostosSpacing.small))
                    }
                    ScreenTitle(text = stringResource(R.string.nav_search))
                    Spacer(Modifier.height(NostosSpacing.medium))
                    SearchField(
                        value = state.query,
                        onValueChange = onQueryChange,
                        placeholder = stringResource(R.string.search_placeholder),
                        onSearch = {
                            keyboard?.hide()
                            onSubmitSearch()
                        },
                        modifier = Modifier.focusRequester(focusRequester),
                    )
                    Text(
                        text = stringResource(R.string.search_scope_hint),
                        modifier = Modifier.padding(top = NostosSpacing.xSmall),
                        style = NostosType.detailMuted,
                        color = colors.lightText,
                    )
                }
            }
            when {
                state.query.isBlank() -> {
                    if (state.recentSearches.isNotEmpty()) {
                        item(key = "recent-header") {
                            Row(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(top = NostosSpacing.xLarge),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.search_recent_heading),
                                    modifier = Modifier.weight(1f).semantics { heading() },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.text,
                                )
                                NostosTextAction(
                                    text = stringResource(R.string.search_recent_clear),
                                    onClick = onClearRecent,
                                )
                            }
                        }
                        item(key = "recent-list") {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth().padding(top = NostosSpacing.xSmall),
                                horizontalArrangement = Arrangement.spacedBy(NostosSizes.chipGap),
                                verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
                            ) {
                                state.recentSearches.forEach { recent ->
                                    NostosChip(
                                        label = recent,
                                        selected = false,
                                        onClick = {
                                            onQueryChange(recent)
                                            keyboard?.hide()
                                            onSubmitSearch()
                                        },
                                    )
                                }
                            }
                        }
                    } else {
                        item(key = "search-prompt") {
                            SearchPrompt()
                        }
                    }
                    if (visibleCommands.isNotEmpty()) {
                        item(key = "search-commands-heading") {
                            SearchGroupHeading(
                                title = stringResource(R.string.search_group_commands),
                                count = visibleCommands.size,
                            )
                        }
                        items(
                            items = visibleCommands,
                            key = { command -> "command-${command.id.name}" },
                        ) { command ->
                            SearchCommandRow(
                                command = command,
                                onClick = { onCommand(command.id) },
                            )
                        }
                    }
                }

                effectiveScope == SearchScope.Commands -> {
                    if (visibleCommands.isNotEmpty()) {
                        item(key = "search-commands-heading") {
                            SearchGroupHeading(
                                title = stringResource(R.string.search_group_commands),
                                count = visibleCommands.size,
                            )
                        }
                        items(
                            items = visibleCommands,
                            key = { command -> "command-${command.id.name}" },
                        ) { command ->
                            SearchCommandRow(
                                command = command,
                                onClick = { onCommand(command.id) },
                            )
                        }
                    } else {
                        item(key = "search-empty") {
                            SearchEmptyState(
                                body = stringResource(R.string.search_no_matches_commands_body, effectiveTerm),
                                askLabel = null,
                                onAsk = null,
                                onClear = { onQueryChange("") },
                            )
                        }
                    }
                }

                state.error -> {
                    item(key = "search-error") {
                        HelpTextNotice(
                            help = HelpText(R.string.error_local_title, R.string.error_local_body),
                            modifier = Modifier.padding(top = NostosSpacing.large),
                            danger = true,
                        ) {
                            NostosButton(
                                text = stringResource(R.string.action_try_again),
                                onClick = onRetry,
                                style = NostosButtonStyle.Outline,
                            )
                        }
                    }
                }

                state.loading && !state.searched -> {
                    item(key = "search-loading") {
                        Text(
                            text = stringResource(R.string.search_loading),
                            modifier = Modifier.padding(top = NostosSpacing.xLarge),
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.muted,
                        )
                    }
                }

                state.searching && !state.searched -> {
                    // Searching is quick on this phone; nothing is shown for the first 300 ms.
                }

                state.isEmpty && visibleCommands.isEmpty() -> {
                    item(key = "search-empty") {
                        val trimmed = effectiveTerm
                        val body =
                            when (effectiveScope) {
                                SearchScope.Topics -> {
                                    stringResource(R.string.search_no_matches_topics_body, trimmed)
                                }

                                SearchScope.Books -> {
                                    stringResource(R.string.search_no_matches_books_body, trimmed)
                                }

                                SearchScope.Commands -> {
                                    stringResource(R.string.search_no_matches_commands_body, trimmed)
                                }

                                SearchScope.All -> {
                                    stringResource(R.string.search_no_matches_body, trimmed)
                                }
                            }
                        val askLabel =
                            if (effectiveScope == SearchScope.All && onAskQuery != null && trimmed.isNotEmpty()) {
                                stringResource(R.string.search_ask_nostos, trimmed)
                            } else {
                                null
                            }
                        SearchEmptyState(
                            body = body,
                            askLabel = askLabel,
                            onAsk =
                                if (askLabel != null && onAskQuery != null) {
                                    {
                                        keyboard?.hide()
                                        onAskQuery(trimmed)
                                    }
                                } else {
                                    null
                                },
                            onClear = { onQueryChange("") },
                        )
                    }
                }

                else -> {
                    if (state.books.isNotEmpty()) {
                        item(key = "search-books-heading") {
                            SearchGroupHeading(
                                title = stringResource(R.string.search_group_books),
                                count = state.books.size,
                            )
                        }
                        items(
                            items = state.books,
                            key = { book -> "book-${book.id}" },
                        ) { book ->
                            SearchBookRow(
                                book = book,
                                query = effectiveTerm,
                                onClick = {
                                    onRecordSearch()
                                    onOpenBook(book.id)
                                },
                            )
                        }
                    }
                    if (state.notes.isNotEmpty()) {
                        item(key = "search-notes-heading") {
                            SearchGroupHeading(
                                title = stringResource(R.string.search_group_notes),
                                count = state.notes.size,
                            )
                        }
                        items(
                            items = state.notes,
                            key = { note -> "note-${note.hit.id}" },
                        ) { note ->
                            SearchNoteRow(
                                note = note,
                                query = effectiveTerm,
                                topicIdsByName = state.allTopicIdsByName,
                                onOpenTopic = onOpenTopic,
                                onClick = {
                                    onRecordSearch()
                                    onOpenNote(note.hit.bookId, note.hit.id)
                                },
                            )
                        }
                    }
                    if (state.topics.isNotEmpty()) {
                        item(key = "search-topics-heading") {
                            SearchGroupHeading(
                                title = stringResource(R.string.search_group_topics),
                                count = state.topics.size,
                            )
                        }
                        items(
                            items = state.topics,
                            key = { topic -> "topic-${topic.id}" },
                        ) { topic ->
                            SearchTopicRow(
                                topic = topic,
                                query = effectiveTerm,
                                onClick = {
                                    onRecordSearch()
                                    onOpenTopic(topic.id)
                                },
                            )
                        }
                    }
                    if (state.collections.isNotEmpty()) {
                        item(key = "search-collections-heading") {
                            SearchGroupHeading(
                                title = stringResource(R.string.search_group_collections),
                                count = state.collections.size,
                            )
                        }
                        items(
                            items = state.collections,
                            key = { collection -> "collection-${collection.id}" },
                        ) { collection ->
                            SearchCollectionRow(
                                collection = collection,
                                query = effectiveTerm,
                                onClick = {
                                    onRecordSearch()
                                    onOpenCollection(collection.id)
                                },
                            )
                        }
                    }
                    if (visibleCommands.isNotEmpty()) {
                        item(key = "search-commands-heading") {
                            SearchGroupHeading(
                                title = stringResource(R.string.search_group_commands),
                                count = visibleCommands.size,
                            )
                        }
                        items(
                            items = visibleCommands,
                            key = { command -> "command-${command.id.name}" },
                        ) { command ->
                            SearchCommandRow(
                                command = command,
                                onClick = { onCommand(command.id) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchEmptyState(
    body: String,
    askLabel: String?,
    onAsk: (() -> Unit)?,
    onClear: () -> Unit,
) {
    EmptyState(
        title = stringResource(R.string.search_no_matches_title),
        body = body,
    ) {
        if (onAsk != null && askLabel != null) {
            NostosButton(
                text = askLabel,
                onClick = onAsk,
                leadingIcon = painterResource(R.drawable.ic_sparkle),
            )
            Spacer(Modifier.height(NostosSpacing.small))
        }
        NostosButton(
            text = stringResource(R.string.search_clear),
            onClick = onClear,
            style = NostosButtonStyle.Outline,
        )
    }
}

@Composable
private fun SearchCollectionRow(
    collection: Collection,
    query: String,
    onClick: () -> Unit,
) {
    val colors = NostosTheme.colors
    val openLabel = stringResource(R.string.search_open_collection, collection.name)
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = NostosSizes.touchTarget)
                .clickable(
                    onClickLabel = openLabel,
                    role = Role.Button,
                    onClick = onClick,
                ).semantics(mergeDescendants = true) { role = Role.Button }
                .padding(vertical = NostosSizes.listRowVertical),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(NostosSpacing.medium),
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_folder),
            contentDescription = null,
            modifier = Modifier.size(NostosSizes.iconSmall),
            tint = colors.muted,
        )
        Column(modifier = Modifier.weight(1f)) {
            SearchMarkedText(
                text = collection.name,
                query = query,
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                text = stringResource(R.string.search_collection_sub),
                modifier = Modifier.padding(top = NostosSpacing.xSmall),
                style = NostosType.detailMuted,
                color = colors.lightText,
            )
        }
    }
    LineDivider()
}

@Composable
private fun SearchCommandRow(
    command: SearchCommandEntry,
    onClick: () -> Unit,
) {
    val colors = NostosTheme.colors
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = NostosSizes.touchTarget)
                .clickable(
                    onClickLabel = command.label,
                    role = Role.Button,
                    onClick = onClick,
                ).semantics(mergeDescendants = true) { role = Role.Button }
                .padding(vertical = NostosSizes.listRowVertical),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(NostosSpacing.medium),
    ) {
        Icon(
            painter = painterResource(command.iconRes),
            contentDescription = null,
            modifier = Modifier.size(NostosSizes.iconSmall),
            tint = colors.muted,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = command.label,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.text,
            )
            Text(
                text = command.sub,
                modifier = Modifier.padding(top = NostosSpacing.xSmall),
                style = NostosType.detailMuted,
                color = colors.lightText,
            )
        }
    }
    LineDivider()
}

@Composable
private fun SearchPrompt() {
    val colors = NostosTheme.colors
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = NostosSpacing.xScreen),
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_search),
            contentDescription = null,
            modifier =
                Modifier
                    .offset(x = -NostosSizes.searchMarkInset)
                    .size(NostosSizes.emptyMarkSize),
            tint = colors.lightText,
        )
        Text(
            text = stringResource(R.string.search_prompt_title),
            modifier = Modifier.padding(top = NostosSpacing.large),
            style = MaterialTheme.typography.headlineSmall,
            color = colors.text,
        )
        Text(
            text = stringResource(R.string.search_prompt_body),
            modifier = Modifier.padding(top = NostosSpacing.small),
            style = MaterialTheme.typography.bodyLarge,
            color = colors.muted,
        )
    }
}

@Composable
private fun SearchGroupHeading(
    title: String,
    count: Int,
) {
    val colors = NostosTheme.colors
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(top = NostosSpacing.xLarge, bottom = NostosSpacing.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            modifier = Modifier.weight(1f).semantics { heading() },
            style = MaterialTheme.typography.titleMedium,
            color = colors.text,
        )
        Text(
            text = count.toString(),
            style = NostosType.detailMuted,
            color = colors.lightText,
        )
    }
    LineDivider()
}

@Composable
private fun SearchBookRow(
    book: BookSummary,
    query: String,
    onClick: () -> Unit,
) {
    val colors = NostosTheme.colors
    val openLabel = stringResource(R.string.library_open_book, book.title)
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = NostosSizes.touchTarget)
                .clickable(
                    onClickLabel = openLabel,
                    role = Role.Button,
                    onClick = onClick,
                ).semantics(mergeDescendants = true) { role = Role.Button }
                .padding(vertical = NostosSizes.listRowVertical),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BookCover(
            bookId = book.id,
            coverVersion = book.coverVersion,
            title = book.title,
            author = book.author,
            modifier = Modifier.width(NostosSizes.rowCoverWidth),
            contentDescription = coverDescription(book.title, book.author),
            sharedKey = "cover-${book.id}",
        )
        Column(
            modifier =
                Modifier
                    .padding(start = NostosSpacing.large)
                    .weight(1f),
        ) {
            SearchMarkedText(
                text = book.title,
                query = query,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
            )
            if (!book.author.isNullOrBlank()) {
                SearchMarkedText(
                    text = book.author.orEmpty(),
                    query = query,
                    modifier = Modifier.padding(top = NostosSpacing.xSmall),
                    style = NostosType.detailMuted,
                    color = colors.lightText,
                    maxLines = 1,
                )
            }
        }
    }
    LineDivider()
}

@Composable
private fun SearchNoteRow(
    note: SearchNoteResult,
    query: String,
    topicIdsByName: Map<String, String>,
    onOpenTopic: (String) -> Unit,
    onClick: () -> Unit,
) {
    val colors = NostosTheme.colors
    val hit = note.hit
    val openLabel =
        stringResource(
            R.string.notes_open_in_book,
            note.bookTitle ?: stringResource(R.string.notes_unknown_book),
        )
    val quote = hit.selectedText?.takeIf { it.isNotBlank() }
    val content = hit.content.takeIf { it.isNotBlank() && it != quote }
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = NostosSizes.touchTarget)
                .clickable(
                    onClickLabel = openLabel,
                    role = Role.Button,
                    onClick = onClick,
                ).semantics(mergeDescendants = true) { role = Role.Button }
                .padding(vertical = NostosSpacing.medium),
    ) {
        if (quote != null) {
            QuoteBlock(
                text = quote,
                style = MaterialTheme.typography.titleLarge,
                pen = highlightPen(hit.highlightColour),
                query = query,
            )
        }
        if (content != null) {
            TopicLinkedText(
                text = content,
                modifier = Modifier.padding(top = if (quote != null) NostosSpacing.small else NostosSpacing.xSmall),
                style = MaterialTheme.typography.bodyLarge,
                color = if (quote != null) colors.muted else colors.text,
                query = query,
                onOpenTopic = { name -> topicIdsByName[topicNameKey(name)]?.let(onOpenTopic) },
            )
        }
        val bookTitle = note.bookTitle
        val passage = hit.passageTitle?.takeIf { it.isNotBlank() }
        val detail =
            when {
                bookTitle != null && passage != null -> {
                    stringResource(R.string.search_note_detail, bookTitle, passage)
                }

                bookTitle != null -> {
                    bookTitle
                }

                passage != null -> {
                    passage
                }

                else -> {
                    ""
                }
            }
        if (detail.isNotEmpty()) {
            SearchMarkedText(
                text = detail,
                query = query,
                modifier = Modifier.padding(top = NostosSpacing.small),
                style = NostosType.detailMuted,
                color = colors.lightText,
                maxLines = 2,
            )
        }
    }
    LineDivider()
}

@Composable
private fun SearchTopicRow(
    topic: Topic,
    query: String,
    onClick: () -> Unit,
) {
    val colors = NostosTheme.colors
    val openLabel = stringResource(R.string.search_open_topic, topic.name)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = NostosSizes.touchTarget)
                .clickable(
                    onClickLabel = openLabel,
                    role = Role.Button,
                    onClick = onClick,
                ).semantics(mergeDescendants = true) { role = Role.Button }
                .padding(vertical = NostosSpacing.medium),
    ) {
        SearchMarkedText(
            text = topic.name,
            query = query,
            style = MaterialTheme.typography.titleLarge,
        )
        if (!topic.description.isNullOrBlank()) {
            SearchMarkedText(
                text = topic.description.orEmpty(),
                query = query,
                modifier = Modifier.padding(top = NostosSpacing.xSmall),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.muted,
                maxLines = 3,
            )
        }
    }
    LineDivider()
}
