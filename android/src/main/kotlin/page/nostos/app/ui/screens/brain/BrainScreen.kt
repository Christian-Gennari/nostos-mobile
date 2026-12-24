package page.nostos.app.ui.screens.brain

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import page.nostos.app.R
import page.nostos.app.ui.components.AdaptiveTwoPane
import page.nostos.app.ui.components.EmptyState
import page.nostos.app.ui.components.HelpText
import page.nostos.app.ui.components.HelpTextNotice
import page.nostos.app.ui.components.LineDivider
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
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
import page.nostos.shared.repository.TopicKind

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
    var mapFocusMode by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.place) {
        if (state.place != BrainPlace.Map && mapFocusMode) {
            mapFocusMode = false
        }
    }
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
    val hideChromeForMapFocus = state.place == BrainPlace.Map && state.selectedTopicId == null && mapFocusMode
    val hideChromeForTopicDetail = !expanded && state.selectedTopicId != null
    Column(modifier = modifier.fillMaxSize().background(colors.background)) {
        if (!hideChromeForMapFocus && !hideChromeForTopicDetail) {
            BrainHeader(onOpenCapture = onOpenCapture)
            BrainPlacesBar(state = state, onPlaceSelect = onPlaceSelect)
        }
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
                        focusMode = mapFocusMode,
                        onToggleFocusMode = { mapFocusMode = !mapFocusMode },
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
                .padding(top = NostosSpacing.medium),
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
    }
}

@Composable
private fun BrainPlacesBar(
    state: NotesUiState,
    onPlaceSelect: (BrainPlace) -> Unit,
) {
    val scrollState = rememberScrollState()
    var viewportWidth by remember { mutableIntStateOf(0) }
    val tabBounds = remember { mutableStateMapOf<BrainPlace, Pair<Int, Int>>() }
    val activeBounds = tabBounds[state.place]

    LaunchedEffect(state.place, viewportWidth, scrollState.maxValue, activeBounds) {
        val (x, width) = activeBounds ?: return@LaunchedEffect
        if (viewportWidth <= 0 || scrollState.maxValue <= 0) return@LaunchedEffect
        val target = (x + width / 2 - viewportWidth / 2).coerceIn(0, scrollState.maxValue)
        scrollState.scrollTo(target)
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .onSizeChanged { viewportWidth = it.width }
                    .horizontalScroll(scrollState)
                    .padding(horizontal = NostosSpacing.screen)
                    .testTag("brain-places-bar"),
            horizontalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val places =
                listOf(
                    BrainPlaceSpec(
                        place = BrainPlace.All,
                        iconRes = R.drawable.ic_notes,
                        label = stringResource(R.string.brain_place_all),
                        count = state.totalNotes,
                    ),
                    BrainPlaceSpec(
                        place = BrainPlace.Passages,
                        iconRes = R.drawable.ic_passage,
                        label = stringResource(R.string.brain_place_passages),
                        count = state.passagesCount,
                    ),
                    BrainPlaceSpec(
                        place = BrainPlace.Unsorted,
                        iconRes = R.drawable.ic_unsorted,
                        label = stringResource(R.string.brain_place_unsorted),
                        count = state.unsortedCount,
                    ),
                    BrainPlaceSpec(
                        place = BrainPlace.Topics,
                        iconRes = R.drawable.ic_topic,
                        label = stringResource(R.string.brain_place_topics),
                        count = state.allTopics.size,
                    ),
                    BrainPlaceSpec(
                        place = BrainPlace.Map,
                        iconRes = R.drawable.ic_graph,
                        label = stringResource(R.string.brain_place_map),
                        count = -1,
                    ),
                )
            places.forEach { spec ->
                BrainPlaceTab(
                    iconRes = spec.iconRes,
                    label = if (spec.count >= 0) "${spec.label} ${spec.count}" else spec.label,
                    selected = state.place == spec.place,
                    onClick = { onPlaceSelect(spec.place) },
                    modifier =
                        Modifier
                            .onGloballyPositioned { coords ->
                                tabBounds[spec.place] = coords.positionInParent().x.toInt() to coords.size.width
                            }.testTag("brain-place-${spec.place.name.lowercase()}"),
                )
            }
        }
        LineDivider()
    }
}

private data class BrainPlaceSpec(
    val place: BrainPlace,
    val iconRes: Int,
    val label: String,
    val count: Int,
)

@Composable
private fun BrainPlaceTab(
    iconRes: Int,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    val haptics = rememberNostosHaptics()
    val pillShape = RoundedCornerShape(percent = 50)
    val stateDesc = stringResource(if (selected) R.string.settings_selected else R.string.state_not_selected)
    val contentColor = if (selected) colors.onPrimary else colors.muted
    Box(
        modifier =
            modifier
                .heightIn(min = NostosSizes.touchTarget)
                .clickable(
                    role = Role.Tab,
                    onClickLabel = label,
                    onClick = {
                        haptics.tapSelection()
                        onClick()
                    },
                ).semantics {
                    role = Role.Tab
                    this.selected = selected
                    stateDescription = stateDesc
                },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier =
                Modifier
                    .height(32.dp)
                    .clip(pillShape)
                    .background(if (selected) colors.primary else Color.Transparent)
                    .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                modifier = Modifier.size(15.dp),
                tint = contentColor,
            )
            Text(
                text = label,
                style = if (selected) NostosType.navLabelSelected else NostosType.chipLabel,
                color = contentColor,
                maxLines = 1,
            )
        }
    }
}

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
    var orderMenuOpen by remember { mutableStateOf(false) }
    var bookMenuOpen by remember { mutableStateOf(false) }
    val nonDefaultOrder = state.grouping == NotesGrouping.ByTopic || state.order != NotesOrder.ByBook
    val selectedBookTitle =
        state.bookFilterId?.let { filterId ->
            (
                state.availableBooks.firstOrNull { it.bookId == filterId }?.title
                    ?: state.allEntries.firstOrNull { it.annotation.bookId == filterId }?.bookTitle
            ).orEmpty().ifBlank { stringResource(R.string.notes_unknown_book) }
        }

    Column(modifier = modifier) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = NostosSpacing.screen)
                    .padding(top = NostosSpacing.medium),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
            ) {
                SearchField(
                    value = state.query,
                    onValueChange = onQueryChange,
                    placeholder = stringResource(R.string.notes_search_placeholder),
                    modifier = Modifier.weight(1f).testTag("brain-search"),
                )
                Box {
                    CompactToolbarIconButton(
                        iconRes = R.drawable.ic_sort,
                        contentDescription = stringResource(R.string.brain_order_menu),
                        active = nonDefaultOrder,
                        onClick = { orderMenuOpen = true },
                        modifier = Modifier.testTag("brain-order-menu"),
                    )
                    DropdownMenu(
                        expanded = orderMenuOpen,
                        onDismissRequest = { orderMenuOpen = false },
                        containerColor = colors.surface,
                    ) {
                        OrderMenuItem(
                            label = stringResource(R.string.brain_sort_newest),
                            selected = state.grouping == NotesGrouping.ByBook && state.order == NotesOrder.Newest,
                            onClick = {
                                orderMenuOpen = false
                                onOrderSelect(NotesOrder.Newest)
                            },
                        )
                        OrderMenuItem(
                            label = stringResource(R.string.brain_sort_oldest),
                            selected = state.grouping == NotesGrouping.ByBook && state.order == NotesOrder.Oldest,
                            onClick = {
                                orderMenuOpen = false
                                onOrderSelect(NotesOrder.Oldest)
                            },
                        )
                        OrderMenuItem(
                            label = stringResource(R.string.notes_group_by_book),
                            selected = state.grouping == NotesGrouping.ByBook && state.order == NotesOrder.ByBook,
                            onClick = {
                                orderMenuOpen = false
                                onOrderSelect(NotesOrder.ByBook)
                            },
                        )
                        OrderMenuItem(
                            label = stringResource(R.string.notes_group_by_topic),
                            selected = state.grouping == NotesGrouping.ByTopic,
                            onClick = {
                                orderMenuOpen = false
                                onGroupingSelect(NotesGrouping.ByTopic)
                            },
                        )
                    }
                }
                Box {
                    CompactToolbarIconButton(
                        iconRes = R.drawable.ic_book,
                        contentDescription = stringResource(R.string.brain_book_filter_menu),
                        active = state.bookFilterId != null,
                        onClick = { bookMenuOpen = true },
                        modifier = Modifier.testTag("brain-book-filter"),
                    )
                    DropdownMenu(
                        expanded = bookMenuOpen,
                        onDismissRequest = { bookMenuOpen = false },
                        containerColor = colors.surface,
                    ) {
                        OrderMenuItem(
                            label = stringResource(R.string.brain_all_books),
                            selected = state.bookFilterId == null,
                            onClick = {
                                bookMenuOpen = false
                                onBookFilterSelect(null)
                            },
                        )
                        state.availableBooks.forEach { book ->
                            val title = book.title.ifBlank { stringResource(R.string.notes_unknown_book) }
                            OrderMenuItem(
                                label = "$title (${book.noteCount})",
                                selected = state.bookFilterId == book.bookId,
                                onClick = {
                                    bookMenuOpen = false
                                    onBookFilterSelect(book.bookId)
                                },
                            )
                        }
                    }
                }
            }
            if (nonDefaultOrder || selectedBookTitle != null) {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(top = NostosSpacing.xSmall),
                    horizontalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (nonDefaultOrder) {
                        val orderLabel =
                            when {
                                state.grouping == NotesGrouping.ByTopic -> stringResource(R.string.notes_group_by_topic)
                                state.order == NotesOrder.Oldest -> stringResource(R.string.brain_sort_oldest)
                                else -> stringResource(R.string.brain_sort_newest)
                            }
                        CompactDismissiblePill(
                            label = "$orderLabel ×",
                            onClick = { onOrderSelect(NotesOrder.ByBook) },
                        )
                    }
                    if (selectedBookTitle != null) {
                        CompactDismissiblePill(
                            label = "${stringResource(R.string.brain_book_filter_selected, selectedBookTitle)} ×",
                            onClick = { onBookFilterSelect(null) },
                        )
                    }
                }
            }
            if (state.place == BrainPlace.Unsorted && state.unsortedCount > 0) {
                Spacer(Modifier.height(NostosSpacing.small))
                NostosButton(
                    text = stringResource(R.string.brain_sort_one_by_one),
                    onClick = onStartTriage,
                    modifier = Modifier.testTag("brain-sort-one-by-one"),
                )
            } else {
                Spacer(Modifier.height(NostosSpacing.xSmall))
            }
        }
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding =
                PaddingValues(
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
    var sortMenuOpen by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxSize().background(colors.background).testTag("brain-topics-list"),
        contentPadding =
            PaddingValues(
                start = NostosSpacing.screen,
                end = NostosSpacing.screen,
                top = NostosSpacing.medium,
                bottom = NostosSpacing.xScreen,
            ),
    ) {
        item(key = "topic-controls") {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
                ) {
                    SearchField(
                        value = state.topicQuery,
                        onValueChange = onTopicQueryChange,
                        placeholder = stringResource(R.string.brain_topics_search_placeholder),
                        modifier = Modifier.weight(1f).testTag("brain-topic-search"),
                    )
                    Box {
                        CompactToolbarIconButton(
                            iconRes = R.drawable.ic_sort,
                            contentDescription = stringResource(R.string.brain_topic_sort_menu),
                            active = state.topicSort != NotesTopicSort.MostUsed,
                            onClick = { sortMenuOpen = true },
                            modifier = Modifier.testTag("brain-topic-sort-menu"),
                        )
                        DropdownMenu(
                            expanded = sortMenuOpen,
                            onDismissRequest = { sortMenuOpen = false },
                            containerColor = colors.surface,
                        ) {
                            OrderMenuItem(
                                label = stringResource(R.string.brain_topics_sort_most_used),
                                selected = state.topicSort == NotesTopicSort.MostUsed,
                                onClick = {
                                    sortMenuOpen = false
                                    onTopicSortSelect(NotesTopicSort.MostUsed)
                                },
                            )
                            OrderMenuItem(
                                label = stringResource(R.string.brain_topics_sort_az),
                                selected = state.topicSort == NotesTopicSort.Alphabetical,
                                onClick = {
                                    sortMenuOpen = false
                                    onTopicSortSelect(NotesTopicSort.Alphabetical)
                                },
                            )
                        }
                    }
                }
                if (state.topicKinds.isNotEmpty()) {
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(top = NostosSpacing.xSmall),
                        horizontalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TopicKindFilterPill(
                            label = stringResource(R.string.brain_topics_filter_all),
                            selected = state.topicKindFilter == null,
                            kind = null,
                            onClick = { onTopicKindFilterSelect(null) },
                        )
                        TopicKindFilterPill(
                            label = stringResource(R.string.brain_topics_filter_no_kind),
                            selected = state.topicKindFilter == NotesViewModel.NO_KIND_FILTER,
                            kind = null,
                            onClick = { onTopicKindFilterSelect(NotesViewModel.NO_KIND_FILTER) },
                        )
                        state.topicKinds.sortedBy { it.sortOrder }.forEach { kind ->
                            TopicKindFilterPill(
                                label = kind.name,
                                selected = state.topicKindFilter == kind.id,
                                kind = kind,
                                onClick = { onTopicKindFilterSelect(kind.id) },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(NostosSpacing.xSmall))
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
private fun CompactToolbarIconButton(
    @androidx.annotation.DrawableRes iconRes: Int,
    contentDescription: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    val shape = RoundedCornerShape(NostosSizes.corner)
    Box(
        modifier =
            modifier
                .size(NostosSizes.searchFieldHeight)
                .clip(shape)
                .background(if (active) colors.accent.copy(alpha = 0.12f) else colors.surfaceAlt, shape)
                .border(
                    NostosSpacing.hairline,
                    if (active) colors.accent else colors.controlBorder,
                    shape,
                ).clickable(
                    role = Role.Button,
                    onClickLabel = contentDescription,
                    onClick = onClick,
                ).semantics {
                    role = Role.Button
                    this.contentDescription = contentDescription
                    this.selected = active
                },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            modifier = Modifier.size(NostosSizes.iconSmall),
            tint = if (active) colors.accent else colors.text,
        )
        if (active) {
            Box(
                modifier =
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 8.dp, end = 8.dp)
                        .size(6.dp)
                        .background(colors.accent, CircleShape),
            )
        }
    }
}

@Composable
private fun OrderMenuItem(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = NostosTheme.colors
    DropdownMenuItem(
        text = {
            Text(
                text = label,
                style = if (selected) NostosType.navLabelSelected else MaterialTheme.typography.bodyMedium,
                color = if (selected) colors.text else colors.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingIcon =
            if (selected) {
                {
                    Icon(
                        painter = painterResource(R.drawable.ic_check),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = colors.accent,
                    )
                }
            } else {
                null
            },
        onClick = onClick,
    )
}

@Composable
private fun CompactDismissiblePill(
    label: String,
    onClick: () -> Unit,
) {
    val colors = NostosTheme.colors
    val shape = RoundedCornerShape(percent = 50)
    Box(
        modifier =
            Modifier
                .heightIn(min = NostosSizes.touchTarget)
                .clickable(role = Role.Button, onClick = onClick)
                .semantics { role = Role.Button },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier =
                Modifier
                    .height(30.dp)
                    .clip(shape)
                    .background(colors.surfaceAlt)
                    .border(NostosSpacing.hairline, colors.border, shape)
                    .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = NostosType.chipLabel,
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun TopicKindFilterPill(
    label: String,
    selected: Boolean,
    kind: TopicKind?,
    onClick: () -> Unit,
) {
    val colors = NostosTheme.colors
    val haptics = rememberNostosHaptics()
    val shape = RoundedCornerShape(percent = 50)
    val stateDesc = stringResource(if (selected) R.string.settings_selected else R.string.state_not_selected)
    Box(
        modifier =
            Modifier
                .heightIn(min = NostosSizes.touchTarget)
                .clickable(
                    role = Role.Button,
                    onClickLabel = label,
                    onClick = {
                        haptics.tapSelection()
                        onClick()
                    },
                ).semantics {
                    role = Role.Button
                    this.selected = selected
                    stateDescription = stateDesc
                },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier =
                Modifier
                    .height(32.dp)
                    .clip(shape)
                    .background(if (selected) colors.surfaceAlt else Color.Transparent)
                    .border(
                        NostosSpacing.hairline,
                        if (selected) colors.text else colors.border,
                        shape,
                    ).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
        ) {
            if (kind != null) {
                TopicKindDot(kind = kind)
            }
            Text(
                text = label,
                style = if (selected) NostosType.navLabelSelected else NostosType.chipLabel,
                color = if (selected) colors.text else colors.muted,
                maxLines = 1,
            )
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
                        onDelete = { onDeleteNote(selectedEntry.annotation.id) },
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
