package page.nostos.app.ui.screens.brain

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import page.nostos.app.R
import page.nostos.app.ui.components.AdaptiveTwoPane
import page.nostos.app.ui.components.EmptyState
import page.nostos.app.ui.components.HelpText
import page.nostos.app.ui.components.HelpTextNotice
import page.nostos.app.ui.components.LineDivider
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosChip
import page.nostos.app.ui.components.NostosTopBarIconButton
import page.nostos.app.ui.components.ScreenTitle
import page.nostos.app.ui.components.SearchField
import page.nostos.app.ui.components.TopicLabel
import page.nostos.app.ui.components.isExpandedLayout
import page.nostos.app.ui.components.rememberNostosHaptics
import page.nostos.app.ui.screens.notes.BrainPlace
import page.nostos.app.ui.screens.notes.BrainTopicSummary
import page.nostos.app.ui.screens.notes.NoteDetailPane
import page.nostos.app.ui.screens.notes.NoteEditorPage
import page.nostos.app.ui.screens.notes.NoteEntry
import page.nostos.app.ui.screens.notes.NoteRow
import page.nostos.app.ui.screens.notes.NotesGroupHeader
import page.nostos.app.ui.screens.notes.NotesGrouping
import page.nostos.app.ui.screens.notes.NotesOrder
import page.nostos.app.ui.screens.notes.NotesPanePrompt
import page.nostos.app.ui.screens.notes.NotesTopicSort
import page.nostos.app.ui.screens.notes.NotesUiState
import page.nostos.app.ui.screens.notes.NotesViewModel
import page.nostos.app.ui.screens.notes.TopicKindDot
import page.nostos.app.ui.screens.notes.UndoBar
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.shared.repository.Annotation

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BrainScreen(
    state: NotesUiState,
    onPlaceSelect: (BrainPlace) -> Unit,
    onOrderSelect: (NotesOrder) -> Unit,
    onGroupingSelect: (NotesGrouping) -> Unit,
    onBookFilterSelect: (String?) -> Unit,
    onClearListFilters: () -> Unit,
    onQueryChange: (String) -> Unit,
    onOpenNote: (bookId: String, annotationId: String) -> Unit,
    onEditNote: (String) -> Unit,
    onDeleteNote: (String) -> Unit,
    onUndoDelete: () -> Unit,
    onEditTextChange: (String) -> Unit,
    onUpdateEditColour: (String) -> Unit,
    onApplyEditTopicSuggestion: (String) -> Unit,
    onAddEditTopic: (String) -> Unit,
    onRemoveEditTopic: (String) -> Unit,
    onSaveEdit: () -> Unit,
    onCancelEdit: () -> Unit,
    onOpenTopic: (String) -> Unit,
    onCloseTopic: () -> Unit,
    onPlayClip: (Annotation) -> Unit,
    onOpenCapture: () -> Unit,
    onOpenLibrary: () -> Unit,
    onRetry: () -> Unit,
    onTopicQueryChange: (String) -> Unit,
    onTopicSortSelect: (NotesTopicSort) -> Unit,
    onTopicKindFilterSelect: (String?) -> Unit,
    onClearTopicFilters: () -> Unit,
    onSaveTopicDescription: (String, String) -> Unit,
    onSetTopicKind: (String, String?) -> Unit,
    onSelectTopicWith: (String) -> Unit,
    onStartTriage: () -> Unit,
    onTriageToggleTopic: (String) -> Unit,
    onTriageAddTopic: (String) -> Unit,
    onTriageSaveAndNext: () -> Unit,
    onTriageSkip: () -> Unit,
    onTriagePrevious: () -> Unit,
    onTriageExit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    val expanded = isExpandedLayout()
    if (state.triage != null) {
        BrainSortScreen(
            state = state,
            onToggleTopic = onTriageToggleTopic,
            onAddTopic = onTriageAddTopic,
            onSaveAndNext = onTriageSaveAndNext,
            onSkip = onTriageSkip,
            onPrevious = onTriagePrevious,
            onExit = onTriageExit,
            modifier = modifier,
        )
        return
    }
    if (state.editing != null && !expanded) {
        NoteEditorPage(
            editing = state.editing,
            onTextChange = onEditTextChange,
            onColourChange = onUpdateEditColour,
            onTopicSuggestion = onApplyEditTopicSuggestion,
            onAddTopic = onAddEditTopic,
            onRemoveTopic = onRemoveEditTopic,
            onSave = onSaveEdit,
            onCancel = onCancelEdit,
            modifier = modifier,
        )
        return
    }
    var mapAroundId by rememberSaveable { mutableStateOf<String?>(null) }
    var mapDepth by rememberSaveable { mutableIntStateOf(1) }
    var mapMinShared by rememberSaveable { mutableIntStateOf(1) }
    val showOnMap: (String) -> Unit = { topicId ->
        mapAroundId = topicId
        mapDepth = 1
        onPlaceSelect(BrainPlace.Map)
    }
    val topicDetail: @Composable () -> Unit = {
        BrainTopicDetailView(
            state = state,
            onBack = onCloseTopic,
            onSaveDescription = onSaveTopicDescription,
            onSetKind = onSetTopicKind,
            onSelectWith = onSelectTopicWith,
            onShowOnMap = showOnMap,
            onOpenNote = onOpenNote,
            onOpenTopic = onOpenTopic,
            onEditNote = onEditNote,
            onDeleteNote = onDeleteNote,
            onPlayClip = onPlayClip,
            modifier = Modifier.fillMaxSize(),
        )
    }
    val editor: @Composable () -> Unit = {
        val editing = state.editing
        if (editing != null) {
            NoteEditorPage(
                editing = editing,
                onTextChange = onEditTextChange,
                onColourChange = onUpdateEditColour,
                onTopicSuggestion = onApplyEditTopicSuggestion,
                onAddTopic = onAddEditTopic,
                onRemoveTopic = onRemoveEditTopic,
                onSave = onSaveEdit,
                onCancel = onCancelEdit,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
    Column(modifier = modifier.fillMaxSize().background(colors.background)) {
        BrainHeader(onOpenCapture = onOpenCapture)
        BrainPlacesBar(state = state, onPlaceSelect = onPlaceSelect)
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                expanded && state.place != BrainPlace.Map -> {
                    BrainExpandedContent(
                        state = state,
                        onOrderSelect = onOrderSelect,
                        onGroupingSelect = onGroupingSelect,
                        onBookFilterSelect = onBookFilterSelect,
                        onClearListFilters = onClearListFilters,
                        onQueryChange = onQueryChange,
                        onOpenNote = onOpenNote,
                        onEditNote = onEditNote,
                        onDeleteNote = onDeleteNote,
                        onOpenTopic = onOpenTopic,
                        onCloseTopic = onCloseTopic,
                        onPlayClip = onPlayClip,
                        onOpenCapture = onOpenCapture,
                        onOpenLibrary = onOpenLibrary,
                        onRetry = onRetry,
                        onEditTextChange = onEditTextChange,
                        onUpdateEditColour = onUpdateEditColour,
                        onApplyEditTopicSuggestion = onApplyEditTopicSuggestion,
                        onAddEditTopic = onAddEditTopic,
                        onRemoveEditTopic = onRemoveEditTopic,
                        onSaveEdit = onSaveEdit,
                        onCancelEdit = onCancelEdit,
                        onTopicQueryChange = onTopicQueryChange,
                        onTopicSortSelect = onTopicSortSelect,
                        onTopicKindFilterSelect = onTopicKindFilterSelect,
                        onClearTopicFilters = onClearTopicFilters,
                        onStartTriage = onStartTriage,
                        topicDetail = topicDetail,
                        editor = editor,
                    )
                }

                state.selectedTopicId != null -> {
                    topicDetail()
                }

                state.place == BrainPlace.Map -> {
                    BrainMapScreen(
                        state = state,
                        aroundTopicId = mapAroundId,
                        depth = mapDepth,
                        minSharedNotes = mapMinShared,
                        onClearScope = { mapAroundId = null },
                        onDepthSelect = { mapDepth = it },
                        onStrengthSelect = { mapMinShared = it },
                        onMapAround = { topicId ->
                            mapAroundId = topicId
                            mapDepth = 1
                        },
                        onOpenTopic = onOpenTopic,
                        onSetTopicKind = onSetTopicKind,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                state.place == BrainPlace.Topics -> {
                    BrainTopicsList(
                        state = state,
                        onTopicQueryChange = onTopicQueryChange,
                        onTopicSortSelect = onTopicSortSelect,
                        onTopicKindFilterSelect = onTopicKindFilterSelect,
                        onClearTopicFilters = onClearTopicFilters,
                        onOpenTopic = onOpenTopic,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                else -> {
                    BrainNotesList(
                        state = state,
                        onQueryChange = onQueryChange,
                        onOrderSelect = onOrderSelect,
                        onGroupingSelect = onGroupingSelect,
                        onBookFilterSelect = onBookFilterSelect,
                        onClearListFilters = onClearListFilters,
                        onOpenNote = onOpenNote,
                        onEditNote = onEditNote,
                        onDeleteNote = onDeleteNote,
                        onOpenTopic = onOpenTopic,
                        onPlayClip = onPlayClip,
                        onOpenLibrary = onOpenLibrary,
                        onOpenCapture = onOpenCapture,
                        onRetry = onRetry,
                        onStartTriage = onStartTriage,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        state.undo?.let { deleted ->
            UndoBar(deleted = deleted, onUndo = onUndoDelete)
        }
    }
}

@Composable
private fun BrainHeader(onOpenCapture: () -> Unit) {
    val largeText = LocalDensity.current.fontScale >= NostosSizes.LARGE_TEXT_SCALE
    val capture: @Composable () -> Unit = {
        NostosTopBarIconButton(
            painter = painterResource(R.drawable.ic_plus),
            contentDescription = stringResource(R.string.home_quick_capture),
            onClick = onOpenCapture,
            modifier = Modifier.testTag("brain-capture"),
        )
    }
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = NostosSpacing.screen)
                .padding(top = NostosSpacing.xLarge),
    ) {
        if (largeText) {
            ScreenTitle(text = stringResource(R.string.nav_notes))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                capture()
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ScreenTitle(
                    text = stringResource(R.string.nav_notes),
                    modifier = Modifier.weight(1f),
                )
                capture()
            }
        }
        Spacer(Modifier.padding(top = NostosSpacing.xSmall))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BrainPlacesBar(
    state: NotesUiState,
    onPlaceSelect: (BrainPlace) -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = NostosSpacing.screen)
                .padding(bottom = NostosSpacing.small)
                .testTag("brain-places-bar"),
        horizontalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val places =
            listOf(
                Triple(BrainPlace.All, stringResource(R.string.brain_place_all), state.totalNotes),
                Triple(BrainPlace.Passages, stringResource(R.string.brain_place_passages), state.passagesCount),
                Triple(BrainPlace.Unsorted, stringResource(R.string.brain_place_unsorted), state.unsortedCount),
                Triple(BrainPlace.Topics, stringResource(R.string.brain_place_topics), state.allTopics.size),
                Triple(BrainPlace.Map, stringResource(R.string.brain_place_map), -1),
            )
        places.forEach { (place, label, count) ->
            NostosChip(
                label = if (count >= 0) "$label $count" else label,
                selected = state.place == place,
                onClick = { onPlaceSelect(place) },
                modifier = Modifier.testTag("brain-place-${place.name.lowercase()}"),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BrainNotesList(
    state: NotesUiState,
    onQueryChange: (String) -> Unit,
    onOrderSelect: (NotesOrder) -> Unit,
    onGroupingSelect: (NotesGrouping) -> Unit,
    onBookFilterSelect: (String?) -> Unit,
    onClearListFilters: () -> Unit,
    onOpenNote: (bookId: String, annotationId: String) -> Unit,
    onEditNote: (String) -> Unit,
    onDeleteNote: (String) -> Unit,
    onOpenTopic: (String) -> Unit,
    onPlayClip: (Annotation) -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenCapture: () -> Unit,
    onRetry: () -> Unit,
    onStartTriage: () -> Unit,
    modifier: Modifier = Modifier,
    selectedNoteId: String? = null,
    onSelectNote: ((NoteEntry) -> Unit)? = null,
) {
    val colors = NostosTheme.colors
    var bookMenuOpen by remember { mutableStateOf(false) }
    Column(modifier = modifier) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = NostosSpacing.screen),
        ) {
            SearchField(
                value = state.query,
                onValueChange = onQueryChange,
                placeholder = stringResource(R.string.notes_search_placeholder),
                modifier = Modifier.testTag("brain-search"),
            )
            Spacer(Modifier.padding(top = NostosSpacing.small))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(NostosSizes.chipGap),
                verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                NostosChip(
                    label = stringResource(R.string.brain_sort_newest),
                    selected = state.grouping == NotesGrouping.ByBook && state.order == NotesOrder.Newest,
                    onClick = { onOrderSelect(NotesOrder.Newest) },
                )
                NostosChip(
                    label = stringResource(R.string.brain_sort_oldest),
                    selected = state.grouping == NotesGrouping.ByBook && state.order == NotesOrder.Oldest,
                    onClick = { onOrderSelect(NotesOrder.Oldest) },
                )
                NostosChip(
                    label = stringResource(R.string.notes_group_by_book),
                    selected = state.grouping == NotesGrouping.ByBook && state.order == NotesOrder.ByBook,
                    onClick = { onOrderSelect(NotesOrder.ByBook) },
                )
                NostosChip(
                    label = stringResource(R.string.notes_group_by_topic),
                    selected = state.grouping == NotesGrouping.ByTopic,
                    onClick = { onGroupingSelect(NotesGrouping.ByTopic) },
                )
                Box {
                    val selectedTitle =
                        state.availableBooks
                            .firstOrNull { it.bookId == state.bookFilterId }
                            ?.title
                            ?.ifBlank { stringResource(R.string.notes_unknown_book) }
                    val bookLabel =
                        if (selectedTitle != null) {
                            stringResource(R.string.brain_book_filter_selected, selectedTitle)
                        } else {
                            stringResource(R.string.brain_all_books)
                        }
                    NostosChip(
                        label = bookLabel,
                        selected = state.bookFilterId != null,
                        onClick = { bookMenuOpen = true },
                        modifier = Modifier.testTag("brain-book-filter"),
                    )
                    DropdownMenu(
                        expanded = bookMenuOpen,
                        onDismissRequest = { bookMenuOpen = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.brain_all_books)) },
                            onClick = {
                                bookMenuOpen = false
                                onBookFilterSelect(null)
                            },
                        )
                        state.availableBooks.forEach { book ->
                            val title = book.title.ifBlank { stringResource(R.string.notes_unknown_book) }
                            DropdownMenuItem(
                                text = { Text("$title (${book.noteCount})") },
                                onClick = {
                                    bookMenuOpen = false
                                    onBookFilterSelect(book.bookId)
                                },
                            )
                        }
                    }
                }
            }
            if (state.place == BrainPlace.Unsorted && state.unsortedCount > 0) {
                Spacer(Modifier.padding(top = NostosSpacing.small))
                NostosButton(
                    text = stringResource(R.string.brain_sort_one_by_one),
                    onClick = onStartTriage,
                    modifier = Modifier.testTag("brain-sort-one-by-one"),
                )
            } else {
                Spacer(Modifier.padding(top = NostosSpacing.xSmall))
            }
        }
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding =
                androidx.compose.foundation.layout
                    .PaddingValues(
                        start = NostosSpacing.screen,
                        end = NostosSpacing.screen,
                        top = NostosSpacing.small,
                        bottom = NostosSpacing.xScreen,
                    ),
        ) {
            when {
                state.error -> {
                    item(key = "notes-error") {
                        HelpTextNotice(
                            help = HelpText(R.string.error_local_title, R.string.error_local_body),
                            modifier = Modifier.padding(top = NostosSpacing.large),
                        ) {
                            NostosButton(
                                text = stringResource(R.string.action_try_again),
                                onClick = onRetry,
                                style = NostosButtonStyle.Outline,
                            )
                        }
                    }
                }

                !state.loaded -> {
                    if (state.loading) {
                        item(key = "notes-loading") {
                            Text(
                                text = stringResource(R.string.notes_loading),
                                modifier = Modifier.padding(top = NostosSpacing.xLarge),
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.muted,
                            )
                        }
                    }
                }

                state.place == BrainPlace.All && state.totalNotes == 0 -> {
                    item(key = "notes-empty") {
                        EmptyState(
                            title = stringResource(R.string.notes_empty_title),
                            body = stringResource(R.string.notes_empty_body),
                        ) {
                            NostosButton(
                                text = stringResource(R.string.action_open_library),
                                onClick = onOpenLibrary,
                            )
                            Spacer(Modifier.padding(top = NostosSpacing.xSmall))
                            NostosButton(
                                text = stringResource(R.string.capture_open),
                                onClick = onOpenCapture,
                                style = NostosButtonStyle.Quiet,
                                modifier = Modifier.testTag("notes-empty-capture"),
                            )
                        }
                    }
                }

                state.groups.isEmpty() -> {
                    item(key = "notes-empty-filtered") {
                        when {
                            state.place == BrainPlace.Unsorted && state.unsortedCount == 0 -> {
                                EmptyState(
                                    title = stringResource(R.string.brain_empty_unsorted_title),
                                    body = stringResource(R.string.brain_empty_unsorted_body),
                                )
                            }

                            state.place == BrainPlace.Passages && state.passagesCount == 0 -> {
                                EmptyState(
                                    title = stringResource(R.string.brain_empty_passages_title),
                                    body = stringResource(R.string.brain_empty_passages_body),
                                )
                            }

                            else -> {
                                EmptyState(
                                    title = stringResource(R.string.notes_no_matches_title),
                                    body = stringResource(R.string.notes_no_matches_body),
                                ) {
                                    NostosButton(
                                        text = stringResource(R.string.brain_clear_filters),
                                        onClick = onClearListFilters,
                                        style = NostosButtonStyle.Outline,
                                    )
                                }
                            }
                        }
                    }
                }

                else -> {
                    state.groups.forEach { group ->
                        if (group.key != NotesViewModel.FLAT_GROUP_KEY) {
                            item(key = "group-${group.key}") {
                                NotesGroupHeader(group = group, grouping = state.grouping)
                            }
                        }
                        items(
                            items = group.notes,
                            key = { entry -> "note-${group.key}-${entry.annotation.id}" },
                        ) { entry ->
                            NoteRow(
                                entry = entry,
                                topicIdsByName = state.topicIdsByName,
                                selected = selectedNoteId == entry.annotation.id,
                                onOpen = {
                                    if (onSelectNote != null) {
                                        onSelectNote(entry)
                                    } else {
                                        onOpenNote(entry.annotation.bookId, entry.annotation.id)
                                    }
                                },
                                onOpenTopic = onOpenTopic,
                                onPlayClip = { onPlayClip(entry.annotation) },
                                onEdit = { onEditNote(entry.annotation.id) },
                                onDelete = { onDeleteNote(entry.annotation.id) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BrainTopicsList(
    state: NotesUiState,
    onTopicQueryChange: (String) -> Unit,
    onTopicSortSelect: (NotesTopicSort) -> Unit,
    onTopicKindFilterSelect: (String?) -> Unit,
    onClearTopicFilters: () -> Unit,
    onOpenTopic: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    LazyColumn(
        modifier = modifier.fillMaxSize().background(colors.background).testTag("brain-topics-list"),
        contentPadding =
            androidx.compose.foundation.layout
                .PaddingValues(
                    start = NostosSpacing.screen,
                    end = NostosSpacing.screen,
                    bottom = NostosSpacing.xScreen,
                ),
    ) {
        item(key = "topic-controls") {
            Column(modifier = Modifier.fillMaxWidth()) {
                SearchField(
                    value = state.topicQuery,
                    onValueChange = onTopicQueryChange,
                    placeholder = stringResource(R.string.brain_topics_search_placeholder),
                    modifier = Modifier.testTag("brain-topic-search"),
                )
                Spacer(Modifier.padding(top = NostosSpacing.small))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(NostosSizes.chipGap),
                    verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    NostosChip(
                        label = stringResource(R.string.brain_topics_sort_most_used),
                        selected = state.topicSort == NotesTopicSort.MostUsed,
                        onClick = { onTopicSortSelect(NotesTopicSort.MostUsed) },
                    )
                    NostosChip(
                        label = stringResource(R.string.brain_topics_sort_az),
                        selected = state.topicSort == NotesTopicSort.Alphabetical,
                        onClick = { onTopicSortSelect(NotesTopicSort.Alphabetical) },
                    )
                }
                Spacer(Modifier.padding(top = NostosSpacing.xSmall))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(NostosSizes.chipGap),
                    verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    NostosChip(
                        label = stringResource(R.string.brain_topics_filter_all),
                        selected = state.topicKindFilter == null,
                        onClick = { onTopicKindFilterSelect(null) },
                    )
                    NostosChip(
                        label = stringResource(R.string.brain_topics_filter_no_kind),
                        selected = state.topicKindFilter == NotesViewModel.NO_KIND_FILTER,
                        onClick = { onTopicKindFilterSelect(NotesViewModel.NO_KIND_FILTER) },
                    )
                    state.topicKinds.sortedBy { it.sortOrder }.forEach { kind ->
                        NostosChip(
                            label = kind.name,
                            selected = state.topicKindFilter == kind.id,
                            onClick = { onTopicKindFilterSelect(kind.id) },
                        )
                    }
                }
                Spacer(Modifier.padding(top = NostosSpacing.small))
            }
        }
        if (state.topics.isEmpty()) {
            item(key = "topics-empty") {
                if (state.allTopics.isEmpty()) {
                    EmptyState(
                        title = stringResource(R.string.brain_topics_empty_title),
                        body = stringResource(R.string.brain_topics_empty_body),
                    )
                } else {
                    EmptyState(
                        title = stringResource(R.string.brain_topics_no_matches_title),
                        body = stringResource(R.string.brain_topics_no_matches_body),
                    ) {
                        NostosButton(
                            text = stringResource(R.string.brain_topics_clear_filters),
                            onClick = onClearTopicFilters,
                            style = NostosButtonStyle.Outline,
                        )
                    }
                }
            }
        } else {
            items(
                items = state.topics,
                key = { summary -> "topic-${summary.topic.id}" },
            ) { summary ->
                TopicRow(summary = summary, onClick = { onOpenTopic(summary.topic.id) })
            }
        }
    }
}

@Composable
private fun TopicRow(
    summary: BrainTopicSummary,
    onClick: () -> Unit,
) {
    val colors = NostosTheme.colors
    val haptics = rememberNostosHaptics()
    val topic = summary.topic
    val description = topic.description?.trim().orEmpty()
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(
                    role = Role.Button,
                    onClick = {
                        haptics.tapSelection()
                        onClick()
                    },
                ).semantics { role = Role.Button }
                .padding(vertical = NostosSpacing.medium),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (summary.kind != null) {
                TopicKindDot(kind = summary.kind)
                Spacer(Modifier.padding(end = NostosSpacing.xSmall))
            }
            Text(
                text = topic.name,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = pluralStringResource(R.plurals.brain_topic_notes_count, summary.noteCount, summary.noteCount),
                style = NostosType.detailMuted,
                color = colors.lightText,
            )
        }
        if (summary.kind != null || description.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = NostosSpacing.xSmall),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (summary.kind != null) {
                    TopicLabel(name = summary.kind.name)
                    Spacer(Modifier.padding(end = NostosSpacing.xSmall))
                }
                if (description.isNotEmpty()) {
                    Text(
                        text = description,
                        modifier = Modifier.weight(1f),
                        style = NostosType.detailMuted,
                        color = colors.muted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
    LineDivider()
}

@Composable
private fun BrainExpandedContent(
    state: NotesUiState,
    onOrderSelect: (NotesOrder) -> Unit,
    onGroupingSelect: (NotesGrouping) -> Unit,
    onBookFilterSelect: (String?) -> Unit,
    onClearListFilters: () -> Unit,
    onQueryChange: (String) -> Unit,
    onOpenNote: (bookId: String, annotationId: String) -> Unit,
    onEditNote: (String) -> Unit,
    onDeleteNote: (String) -> Unit,
    onOpenTopic: (String) -> Unit,
    onCloseTopic: () -> Unit,
    onPlayClip: (Annotation) -> Unit,
    onOpenCapture: () -> Unit,
    onOpenLibrary: () -> Unit,
    onRetry: () -> Unit,
    onEditTextChange: (String) -> Unit,
    onUpdateEditColour: (String) -> Unit,
    onApplyEditTopicSuggestion: (String) -> Unit,
    onAddEditTopic: (String) -> Unit,
    onRemoveEditTopic: (String) -> Unit,
    onSaveEdit: () -> Unit,
    onCancelEdit: () -> Unit,
    onTopicQueryChange: (String) -> Unit,
    onTopicSortSelect: (NotesTopicSort) -> Unit,
    onTopicKindFilterSelect: (String?) -> Unit,
    onClearTopicFilters: () -> Unit,
    onStartTriage: () -> Unit,
    topicDetail: @Composable () -> Unit,
    editor: @Composable () -> Unit,
) {
    val colors = NostosTheme.colors
    if (state.place == BrainPlace.Topics || state.selectedTopicId != null) {
        AdaptiveTwoPane(
            modifier = Modifier.fillMaxSize().background(colors.background),
            start = {
                BrainTopicsList(
                    state = state,
                    onTopicQueryChange = onTopicQueryChange,
                    onTopicSortSelect = onTopicSortSelect,
                    onTopicKindFilterSelect = onTopicKindFilterSelect,
                    onClearTopicFilters = onClearTopicFilters,
                    onOpenTopic = onOpenTopic,
                    modifier = Modifier.fillMaxSize(),
                )
            },
            end = {
                when {
                    state.editing != null -> {
                        editor()
                    }

                    state.selectedTopicId != null -> {
                        topicDetail()
                    }

                    else -> {
                        TopicPrompt()
                    }
                }
            },
        )
        return
    }
    var selectedNoteId by rememberSaveable { mutableStateOf<String?>(null) }
    val allNotes = state.groups.flatMap { it.notes }
    val selectedEntry =
        allNotes.firstOrNull { it.annotation.id == selectedNoteId } ?: allNotes.firstOrNull()
    AdaptiveTwoPane(
        modifier = Modifier.fillMaxSize().background(colors.background),
        start = {
            BrainNotesList(
                state = state,
                onQueryChange = onQueryChange,
                onOrderSelect = onOrderSelect,
                onGroupingSelect = onGroupingSelect,
                onBookFilterSelect = onBookFilterSelect,
                onClearListFilters = onClearListFilters,
                onOpenNote = onOpenNote,
                onEditNote = onEditNote,
                onDeleteNote = onDeleteNote,
                onOpenTopic = onOpenTopic,
                onPlayClip = onPlayClip,
                onOpenLibrary = onOpenLibrary,
                onOpenCapture = onOpenCapture,
                onRetry = onRetry,
                onStartTriage = onStartTriage,
                modifier = Modifier.fillMaxSize(),
                selectedNoteId = selectedEntry?.annotation?.id,
                onSelectNote = { entry -> selectedNoteId = entry.annotation.id },
            )
        },
        end = {
            when {
                state.editing != null -> {
                    editor()
                }

                selectedEntry != null -> {
                    NoteDetailPane(
                        entry = selectedEntry,
                        topicIdsByName = state.topicIdsByName,
                        onOpenNote = onOpenNote,
                        onOpenTopic = onOpenTopic,
                        onPlayClip = onPlayClip,
                        onEdit = { onEditNote(selectedEntry.annotation.id) },
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                else -> {
                    NotesPanePrompt()
                }
            }
        },
    )
}

@Composable
private fun TopicPrompt() {
    val colors = NostosTheme.colors
    Box(
        modifier = Modifier.fillMaxSize().padding(NostosSpacing.screen),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = stringResource(R.string.brain_select_topic_title),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
                color = colors.text,
            )
            Text(
                text = stringResource(R.string.brain_select_topic_body),
                modifier = Modifier.padding(top = NostosSpacing.small),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.muted,
            )
        }
    }
}
