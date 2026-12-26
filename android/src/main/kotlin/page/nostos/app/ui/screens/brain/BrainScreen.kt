package page.nostos.app.ui.screens.brain

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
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
import page.nostos.app.ui.components.NostosIconButton
import page.nostos.app.ui.components.NostosListAction
import page.nostos.app.ui.components.NostosMenu
import page.nostos.app.ui.components.NostosMenuItem
import page.nostos.app.ui.components.NostosSheet
import page.nostos.app.ui.components.NostosTab
import page.nostos.app.ui.components.NostosTopBarIconButton
import page.nostos.app.ui.components.NostosTopHeader
import page.nostos.app.ui.components.isExpandedLayout
import page.nostos.app.ui.components.rememberNostosHaptics
import page.nostos.app.ui.screens.documents.LocalDocumentActions
import page.nostos.app.ui.screens.notes.BrainPlace
import page.nostos.app.ui.screens.notes.BrainTopicSummary
import page.nostos.app.ui.screens.notes.NoteDetailPane
import page.nostos.app.ui.screens.notes.NoteEditorPage
import page.nostos.app.ui.screens.notes.NoteEntry
import page.nostos.app.ui.screens.notes.NoteRow
import page.nostos.app.ui.screens.notes.NoteSelectionActions
import page.nostos.app.ui.screens.notes.NoteSelectionBar
import page.nostos.app.ui.screens.notes.NotesGroupHeader
import page.nostos.app.ui.screens.notes.NotesGrouping
import page.nostos.app.ui.screens.notes.NotesOrder
import page.nostos.app.ui.screens.notes.NotesPanePrompt
import page.nostos.app.ui.screens.notes.NotesTopicSort
import page.nostos.app.ui.screens.notes.NotesUiState
import page.nostos.app.ui.screens.notes.NotesViewModel
import page.nostos.app.ui.screens.notes.TopicKindDot
import page.nostos.app.ui.screens.notes.UndoBar
import page.nostos.app.ui.screens.notes.topicPickerItems
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.app.ui.theme.topicKindColor
import page.nostos.app.ui.util.topicNameKey
import page.nostos.shared.repository.Annotation
import page.nostos.shared.repository.LibraryWriteKind
import page.nostos.shared.repository.LibraryWriteResult
import page.nostos.shared.repository.Topic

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
    selection: NoteSelectionActions = NoteSelectionActions(),
    onNoteDetailShown: (String?) -> Unit = {},
    onCreateEditTopic: (String) -> Unit = {},
    onRenameTopic: (String, String, (LibraryWriteResult) -> Unit) -> Unit = { _, _, _ -> },
    onMergeTopic: (String, String, (LibraryWriteResult) -> Unit) -> Unit = { _, _, _ -> },
    onDeleteTopic: (String, (Boolean) -> Unit) -> Unit = { _, _ -> },
    onClearTopicFailure: (LibraryWriteKind, String) -> Unit = { _, _ -> },
    onCreateKind: (String, String, (LibraryWriteResult) -> Unit) -> Unit = { _, _, _ -> },
    onUpdateKind: (String, String?, String?, Boolean, (LibraryWriteResult) -> Unit) -> Unit = { _, _, _, _, _ -> },
    onReorderKinds: (List<String>, (LibraryWriteResult) -> Unit) -> Unit = { _, _ -> },
    onDeleteKind: (String, (LibraryWriteResult) -> Unit) -> Unit = { _, _ -> },
    onSetTopicKinds: (List<String>, String?, (LibraryWriteResult) -> Unit) -> Unit = { _, _, _ -> },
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
            topicChoices = state.topicPickerItems(),
            onCreateTopic = onCreateEditTopic,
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
    var renameDialog by remember { mutableStateOf<BrainRenameDialogState?>(null) }
    var mergePicker by remember { mutableStateOf<BrainMergePickerState?>(null) }
    var mergeConfirm by remember { mutableStateOf<BrainMergeConfirmState?>(null) }
    var deleteDialog by remember { mutableStateOf<BrainDeleteDialogState?>(null) }
    val noteCountOf: (String) -> Int = { id -> state.allTopics.firstOrNull { it.topic.id == id }?.noteCount ?: 0 }
    val askRename: (Topic) -> Unit = { topic -> renameDialog = BrainRenameDialogState(topic, topic.name) }
    val askMerge: (Topic) -> Unit = { topic -> mergePicker = BrainMergePickerState(topic, noteCountOf(topic.id)) }
    val askDelete: (Topic) -> Unit = { topic -> deleteDialog = BrainDeleteDialogState(topic) }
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
            selection = selection,
            modifier = Modifier.fillMaxSize(),
            onRenameTopic = askRename,
            onMergeTopic = askMerge,
            onDeleteTopic = askDelete,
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
                topicChoices = state.topicPickerItems(),
                onCreateTopic = onCreateEditTopic,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
    val hideChromeForMapFocus = state.place == BrainPlace.Map && state.selectedTopicId == null && mapFocusMode
    val hideChromeForTopicDetail = !expanded && state.selectedTopicId != null
    Column(modifier = modifier.fillMaxSize().background(colors.background)) {
        if (!hideChromeForMapFocus && !hideChromeForTopicDetail && state.place != BrainPlace.Kinds) {
            BrainHeader(
                state = state,
                onQueryChange = onQueryChange,
                onTopicQueryChange = onTopicQueryChange,
                onOpenCapture = onOpenCapture,
                onPlaceSelect = onPlaceSelect,
                onToggleSelecting = selection.onToggleSelecting,
            )
            BrainPlacesBar(state = state, onPlaceSelect = onPlaceSelect)
        }
        if (state.topicFailures.isNotEmpty()) {
            BrainWriteFailureNotice(
                failures = state.topicFailures,
                onDismiss = onClearTopicFailure,
                modifier = Modifier.padding(horizontal = NostosSpacing.screen).padding(top = NostosSpacing.small),
            )
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                state.selectedTopicId != null &&
                    (state.place == BrainPlace.Map || state.place == BrainPlace.Kinds) -> {
                    topicDetail()
                }

                expanded && state.place != BrainPlace.Map && state.place != BrainPlace.Kinds -> {
                    BrainExpandedContent(
                        state = state,
                        onPlaceSelect = onPlaceSelect,
                        onOrderSelect = onOrderSelect,
                        onGroupingSelect = onGroupingSelect,
                        onBookFilterSelect = onBookFilterSelect,
                        onClearListFilters = onClearListFilters,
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
                        onTopicSortSelect = onTopicSortSelect,
                        onTopicKindFilterSelect = onTopicKindFilterSelect,
                        onClearTopicFilters = onClearTopicFilters,
                        onStartTriage = onStartTriage,
                        selection = selection,
                        onNoteDetailShown = onNoteDetailShown,
                        topicDetail = topicDetail,
                        editor = editor,
                        onSetTopicKind = onSetTopicKind,
                        onRenameTopic = askRename,
                        onMergeTopic = askMerge,
                        onDeleteTopic = askDelete,
                        onShowOnMap = { topic -> showOnMap(topic.id) },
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

                state.place == BrainPlace.Kinds -> {
                    BrainKindsScreen(
                        state = state,
                        onBack = { onPlaceSelect(BrainPlace.Topics) },
                        onOpenTopic = onOpenTopic,
                        onCreateKind = onCreateKind,
                        onUpdateKind = onUpdateKind,
                        onReorderKinds = onReorderKinds,
                        onDeleteKind = onDeleteKind,
                        onSetTopicKinds = onSetTopicKinds,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                state.place == BrainPlace.Topics -> {
                    BrainTopicsList(
                        state = state,
                        onTopicSortSelect = onTopicSortSelect,
                        onTopicKindFilterSelect = onTopicKindFilterSelect,
                        onClearTopicFilters = onClearTopicFilters,
                        onOpenTopic = onOpenTopic,
                        onSetTopicKind = onSetTopicKind,
                        onRenameTopic = askRename,
                        onMergeTopic = askMerge,
                        onDeleteTopic = askDelete,
                        onShowOnMap = { topic -> showOnMap(topic.id) },
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                else -> {
                    BrainNotesList(
                        state = state,
                        onPlaceSelect = onPlaceSelect,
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
                        selection = selection,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        state.undo?.let { deleted ->
            UndoBar(deleted = deleted, onUndo = onUndoDelete)
        }
    }
    renameDialog?.let { dialog ->
        BrainRenameTopicDialog(
            state = dialog,
            onNameChange = { value -> renameDialog = dialog.copy(name = value, errorRes = null) },
            onConfirm = {
                val trimmed = dialog.name.trim()
                when {
                    trimmed.isEmpty() -> {
                        renameDialog = dialog.copy(errorRes = R.string.brain_topic_rename_required)
                    }

                    !isValidTopicNameInput(trimmed) -> {
                        renameDialog = dialog.copy(errorRes = R.string.brain_topic_rename_invalid)
                    }

                    trimmed == dialog.topic.name -> {
                        renameDialog = null
                    }

                    else -> {
                        val existing =
                            state.allTopics.firstOrNull { summary ->
                                summary.topic.id != dialog.topic.id &&
                                    topicNameKey(summary.topic.name) == topicNameKey(trimmed)
                            }
                        if (existing != null) {
                            renameDialog = null
                            mergeConfirm =
                                BrainMergeConfirmState(
                                    source = dialog.topic,
                                    target = existing.topic,
                                    sourceNoteCount = noteCountOf(dialog.topic.id),
                                    fromRename = true,
                                    renameDraft = dialog.name,
                                )
                        } else {
                            val topicId = dialog.topic.id
                            onRenameTopic(topicId, trimmed) { result ->
                                renameDialog =
                                    when (result) {
                                        is LibraryWriteResult.Queued, is LibraryWriteResult.Applied -> {
                                            null
                                        }

                                        is LibraryWriteResult.Invalid -> {
                                            renameDialog
                                                ?.takeIf { it.topic.id == topicId }
                                                ?.copy(errorRes = R.string.brain_topic_rename_invalid)
                                        }

                                        else -> {
                                            renameDialog
                                                ?.takeIf { it.topic.id == topicId }
                                                ?.copy(errorRes = R.string.brain_topic_rename_failed)
                                        }
                                    }
                            }
                        }
                    }
                }
            },
            onDismiss = { renameDialog = null },
        )
    }
    mergePicker?.let { picker ->
        BrainMergePickerSheet(
            state = picker,
            topics = state.allTopics,
            onQueryChange = { value -> mergePicker = picker.copy(query = value) },
            onSelect = { targetId -> mergePicker = picker.copy(targetId = targetId) },
            onContinue = {
                val target = state.allTopics.firstOrNull { it.topic.id == picker.targetId }?.topic
                if (target != null) {
                    mergePicker = null
                    mergeConfirm = BrainMergeConfirmState(picker.source, target, picker.sourceNoteCount)
                }
            },
            onDismiss = { mergePicker = null },
        )
    }
    mergeConfirm?.let { confirm ->
        BrainMergeConfirmDialog(
            state = confirm,
            onConfirm = {
                mergeConfirm = null
                onMergeTopic(confirm.source.id, confirm.target.id) { }
            },
            onDismiss = {
                mergeConfirm = null
                if (confirm.fromRename) {
                    renameDialog = BrainRenameDialogState(confirm.source, confirm.renameDraft)
                }
            },
        )
    }
    deleteDialog?.let { dialog ->
        BrainDeleteTopicDialog(
            state = dialog,
            onConfirm = {
                deleteDialog = null
                onDeleteTopic(dialog.topic.id) { }
            },
            onDismiss = { deleteDialog = null },
        )
    }
}

/**
 * The one header for notes, topics and the map: the name, search, add and a
 * menu for what is needed now and then. The three places sit right under it.
 */
@Composable
private fun BrainHeader(
    state: NotesUiState,
    onQueryChange: (String) -> Unit,
    onTopicQueryChange: (String) -> Unit,
    onOpenCapture: () -> Unit,
    onPlaceSelect: (BrainPlace) -> Unit,
    onToggleSelecting: () -> Unit,
) {
    val topics = state.place == BrainPlace.Topics
    val modifier =
        Modifier
            .padding(horizontal = NostosSpacing.screen)
            .padding(top = NostosSpacing.medium)
    key(topics) {
        NostosTopHeader(
            title = stringResource(R.string.nav_notes),
            query = if (topics) state.topicQuery else state.query,
            onQueryChange = if (topics) onTopicQueryChange else onQueryChange,
            searchPlaceholder =
                stringResource(
                    if (topics) R.string.brain_topics_search_placeholder else R.string.brain_notes_search_placeholder,
                ),
            actionCount = 2,
            modifier = modifier,
            showSearch = state.place != BrainPlace.Map,
        ) {
            NostosTopBarIconButton(
                painter = painterResource(R.drawable.ic_plus),
                contentDescription = stringResource(R.string.home_quick_capture),
                onClick = onOpenCapture,
                modifier = Modifier.testTag("brain-capture"),
            )
            BrainOverflowMenu(
                state = state,
                onPlaceSelect = onPlaceSelect,
                onToggleSelecting = onToggleSelecting,
            )
        }
    }
}

@Composable
private fun BrainOverflowMenu(
    state: NotesUiState,
    onPlaceSelect: (BrainPlace) -> Unit,
    onToggleSelecting: () -> Unit,
) {
    val documentActions = LocalDocumentActions.current
    var open by remember { mutableStateOf(false) }
    Box {
        NostosTopBarIconButton(
            painter = painterResource(R.drawable.ic_more_vertical),
            contentDescription = stringResource(R.string.brain_menu),
            onClick = { open = true },
            modifier = Modifier.testTag("brain-menu"),
        )
        NostosMenu(expanded = open, onDismissRequest = { open = false }) {
            if (state.place != BrainPlace.Topics && state.place != BrainPlace.Map) {
                NostosMenuItem(
                    text = stringResource(R.string.notes_select_notes),
                    onClick = {
                        open = false
                        onToggleSelecting()
                    },
                    painter = painterResource(R.drawable.ic_check_square),
                    modifier = Modifier.testTag("brain-select-toggle"),
                )
            }
            NostosMenuItem(
                text = stringResource(R.string.brain_open_kinds),
                onClick = {
                    open = false
                    onPlaceSelect(BrainPlace.Kinds)
                },
                painter = painterResource(R.drawable.ic_kinds),
                modifier = Modifier.testTag("brain-place-kinds"),
            )
            if (documentActions.showDocuments) {
                NostosMenuItem(
                    text = stringResource(R.string.documents_title),
                    onClick = {
                        open = false
                        documentActions.onOpenDocuments()
                    },
                    painter = painterResource(R.drawable.ic_file_text),
                    modifier = Modifier.testTag("brain-documents"),
                )
            }
        }
    }
}

@Composable
private fun BrainPlacesBar(
    state: NotesUiState,
    onPlaceSelect: (BrainPlace) -> Unit,
) {
    val haptics = rememberNostosHaptics()
    val places =
        listOf(
            BrainPlace.All to stringResource(R.string.brain_place_notes),
            BrainPlace.Topics to stringResource(R.string.brain_place_topics),
            BrainPlace.Map to stringResource(R.string.brain_place_map),
        )
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = NostosSpacing.screen)
                .testTag("brain-places-bar"),
        horizontalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        places.forEach { (place, label) ->
            NostosTab(
                label = label,
                selected = if (place == BrainPlace.All) state.place.isNotes else state.place == place,
                onClick = {
                    haptics.tapSelection()
                    onPlaceSelect(place)
                },
                modifier = Modifier.testTag("brain-place-${place.name.lowercase()}"),
            )
        }
    }
}

/** Passages and unsorted notes are narrower looks at the notes, not places of their own. */
private val BrainPlace.isNotes: Boolean
    get() = this == BrainPlace.All || this == BrainPlace.Passages || this == BrainPlace.Unsorted

/** The order button and, beside it, everything that narrows the list. */
@Composable
private fun BrainFilterRow(
    orderLabel: String,
    ordered: Boolean,
    orderTag: String,
    menu: @Composable ColumnScope.(close: () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
    chips: @Composable RowScope.() -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.offset(x = -NostosSizes.topBarIconInset)) {
            NostosIconButton(
                painter = painterResource(R.drawable.ic_sort),
                contentDescription = orderLabel,
                onClick = { open = true },
                modifier = Modifier.testTag(orderTag),
                showBadge = ordered,
            )
            NostosMenu(expanded = open, onDismissRequest = { open = false }) {
                menu { open = false }
            }
        }
        Row(
            modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(NostosSizes.chipGap),
            verticalAlignment = Alignment.CenterVertically,
            content = chips,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BrainBookSheet(
    state: NotesUiState,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val check = painterResource(R.drawable.ic_check)
    NostosSheet(onDismissRequest = onDismiss, modifier = Modifier.testTag("brain-book-sheet")) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = NostosSpacing.screen)
                    .padding(bottom = NostosSpacing.large),
        ) {
            Text(
                text = stringResource(R.string.brain_book_filter_title),
                modifier = Modifier.padding(bottom = NostosSpacing.small).semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
                color = NostosTheme.colors.text,
            )
            NostosListAction(
                text = stringResource(R.string.brain_all_books),
                onClick = { onSelect(null) },
                trailing = check.takeIf { state.bookFilterId == null },
            )
            state.availableBooks.forEach { book ->
                NostosListAction(
                    text = book.title.ifBlank { stringResource(R.string.notes_unknown_book) },
                    onClick = { onSelect(book.bookId) },
                    value = book.noteCount.toString(),
                    trailing = check.takeIf { state.bookFilterId == book.bookId },
                )
            }
        }
    }
}

@Composable
private fun BrainNotesList(
    state: NotesUiState,
    onPlaceSelect: (BrainPlace) -> Unit,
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
    selection: NoteSelectionActions = NoteSelectionActions(),
) {
    val colors = NostosTheme.colors
    var bookSheetOpen by rememberSaveable { mutableStateOf(false) }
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
                    .padding(top = NostosSpacing.xSmall),
        ) {
            BrainFilterRow(
                orderLabel = stringResource(R.string.brain_order_menu),
                ordered = nonDefaultOrder,
                orderTag = "brain-order-menu",
                menu = { close ->
                    NostosMenuItem(
                        text = stringResource(R.string.notes_group_by_book),
                        selected = state.grouping == NotesGrouping.ByBook && state.order == NotesOrder.ByBook,
                        onClick = {
                            close()
                            onOrderSelect(NotesOrder.ByBook)
                        },
                    )
                    NostosMenuItem(
                        text = stringResource(R.string.notes_group_by_topic),
                        selected = state.grouping == NotesGrouping.ByTopic,
                        onClick = {
                            close()
                            onGroupingSelect(NotesGrouping.ByTopic)
                        },
                    )
                    NostosMenuItem(
                        text = stringResource(R.string.brain_sort_newest),
                        selected = state.grouping == NotesGrouping.ByBook && state.order == NotesOrder.Newest,
                        onClick = {
                            close()
                            onOrderSelect(NotesOrder.Newest)
                        },
                    )
                    NostosMenuItem(
                        text = stringResource(R.string.brain_sort_oldest),
                        selected = state.grouping == NotesGrouping.ByBook && state.order == NotesOrder.Oldest,
                        onClick = {
                            close()
                            onOrderSelect(NotesOrder.Oldest)
                        },
                    )
                    if (state.availableBooks.isNotEmpty()) {
                        NostosMenuItem(
                            text = stringResource(R.string.brain_book_filter_choose),
                            onClick = {
                                close()
                                bookSheetOpen = true
                            },
                            modifier = Modifier.testTag("brain-book-filter"),
                        )
                    }
                },
            ) {
                NostosChip(
                    label = stringResource(R.string.brain_topics_filter_all),
                    selected = state.place == BrainPlace.All && selectedBookTitle == null,
                    onClick = {
                        if (selectedBookTitle != null) onBookFilterSelect(null)
                        onPlaceSelect(BrainPlace.All)
                    },
                )
                if (selectedBookTitle != null) {
                    NostosChip(
                        label = selectedBookTitle,
                        selected = true,
                        onClick = { onBookFilterSelect(null) },
                        removable = true,
                    )
                }
                if (state.passagesCount > 0 || state.place == BrainPlace.Passages) {
                    NostosChip(
                        label = stringResource(R.string.brain_place_passages),
                        selected = state.place == BrainPlace.Passages,
                        onClick = { onPlaceSelect(BrainPlace.Passages) },
                        modifier = Modifier.testTag("brain-place-passages"),
                    )
                }
                if (state.unsortedCount > 0 || state.place == BrainPlace.Unsorted) {
                    NostosChip(
                        label = stringResource(R.string.brain_unsorted_count, state.unsortedCount),
                        selected = state.place == BrainPlace.Unsorted,
                        onClick = { onPlaceSelect(BrainPlace.Unsorted) },
                        modifier = Modifier.testTag("brain-place-unsorted"),
                    )
                }
            }
            if (state.place == BrainPlace.Unsorted && state.unsortedCount > 0) {
                Spacer(Modifier.height(NostosSpacing.small))
                NostosButton(
                    text = stringResource(R.string.brain_sort_one_by_one),
                    onClick = onStartTriage,
                    modifier = Modifier.testTag("brain-sort-one-by-one"),
                )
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
                            val checked = entry.annotation.id in state.selectedIds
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
                                selectionMode = state.selecting,
                                checked = checked,
                                onToggleChecked = { selection.onSetSelected(entry.annotation.id, !checked) },
                                onStartSelecting = { selection.onStartSelecting(entry.annotation.id) },
                            )
                        }
                    }
                }
            }
        }
        if (state.selecting) {
            NoteSelectionBar(
                count = state.selectedIds.size,
                totalCount =
                    state.groups
                        .flatMap { group -> group.notes.map { it.annotation.id } }
                        .distinct()
                        .size,
                topics = state.topicPickerItems(),
                actions = selection,
            )
        }
    }
    if (bookSheetOpen) {
        BrainBookSheet(
            state = state,
            onSelect = { bookId ->
                bookSheetOpen = false
                onBookFilterSelect(bookId)
            },
            onDismiss = { bookSheetOpen = false },
        )
    }
}

@Composable
private fun BrainTopicsList(
    state: NotesUiState,
    onTopicSortSelect: (NotesTopicSort) -> Unit,
    onTopicKindFilterSelect: (String?) -> Unit,
    onClearTopicFilters: () -> Unit,
    onOpenTopic: (String) -> Unit,
    onSetTopicKind: (String, String?) -> Unit,
    onRenameTopic: (Topic) -> Unit,
    onMergeTopic: (Topic) -> Unit,
    onDeleteTopic: (Topic) -> Unit,
    onShowOnMap: (Topic) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    val haptics = rememberNostosHaptics()
    var kindPickerTopicId by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = modifier.fillMaxSize().background(colors.background).testTag("brain-topics-list"),
        contentPadding =
            PaddingValues(
                start = NostosSpacing.screen,
                end = NostosSpacing.screen,
                top = NostosSpacing.xSmall,
                bottom = NostosSpacing.xScreen,
            ),
    ) {
        item(key = "topic-controls") {
            BrainFilterRow(
                orderLabel = stringResource(R.string.brain_topic_sort_menu),
                ordered = state.topicSort != NotesTopicSort.MostUsed,
                orderTag = "brain-topic-sort-menu",
                menu = { close ->
                    NostosMenuItem(
                        text = stringResource(R.string.brain_topics_sort_most_used),
                        selected = state.topicSort == NotesTopicSort.MostUsed,
                        onClick = {
                            close()
                            onTopicSortSelect(NotesTopicSort.MostUsed)
                        },
                    )
                    NostosMenuItem(
                        text = stringResource(R.string.brain_topics_sort_az),
                        selected = state.topicSort == NotesTopicSort.Alphabetical,
                        onClick = {
                            close()
                            onTopicSortSelect(NotesTopicSort.Alphabetical)
                        },
                    )
                },
            ) {
                NostosChip(
                    label = stringResource(R.string.brain_topics_filter_all),
                    selected = state.topicKindFilter == null,
                    onClick = {
                        haptics.tapSelection()
                        onTopicKindFilterSelect(null)
                    },
                )
                state.topicKinds.sortedBy { it.sortOrder }.forEach { kind ->
                    NostosChip(
                        label = kind.name,
                        selected = state.topicKindFilter == kind.id,
                        onClick = {
                            haptics.tapSelection()
                            onTopicKindFilterSelect(kind.id)
                        },
                        swatchBackground = topicKindColor(kind.colorKey),
                    )
                }
                if (state.topicKinds.isNotEmpty()) {
                    NostosChip(
                        label = stringResource(R.string.brain_topics_filter_no_kind),
                        selected = state.topicKindFilter == NotesViewModel.NO_KIND_FILTER,
                        onClick = {
                            haptics.tapSelection()
                            onTopicKindFilterSelect(NotesViewModel.NO_KIND_FILTER)
                        },
                    )
                }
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
                TopicRow(
                    summary = summary,
                    canWriteTopics = state.canWriteTopics,
                    onClick = { onOpenTopic(summary.topic.id) },
                    onRename = { onRenameTopic(summary.topic) },
                    onMerge = { onMergeTopic(summary.topic) },
                    onKind = { kindPickerTopicId = summary.topic.id },
                    onShowOnMap = { onShowOnMap(summary.topic) },
                    onDelete = { onDeleteTopic(summary.topic) },
                )
            }
        }
    }
    kindPickerTopicId?.let { topicId ->
        val current = state.allTopics.firstOrNull { it.topic.id == topicId }
        BrainKindPickerSheet(
            kinds = state.topicKinds,
            selectedKindId = current?.topic?.kindId,
            onSelect = { kindId ->
                onSetTopicKind(topicId, kindId)
                kindPickerTopicId = null
            },
            onDismiss = { kindPickerTopicId = null },
        )
    }
}

/** A topic on one or two calm lines; a long press opens the actions its own page has too. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TopicRow(
    summary: BrainTopicSummary,
    canWriteTopics: Boolean,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onMerge: () -> Unit,
    onKind: () -> Unit,
    onShowOnMap: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = NostosTheme.colors
    val haptics = rememberNostosHaptics()
    val topic = summary.topic
    var menuOpen by remember { mutableStateOf(false) }
    val actionsLabel = stringResource(R.string.brain_topic_row_actions, topic.name)
    val countLabel = pluralStringResource(R.plurals.brain_topic_notes_count, summary.noteCount, summary.noteCount)
    val about =
        listOfNotNull(
            summary.kind?.name?.takeIf { it.isNotBlank() },
            topic.description?.trim()?.takeIf { it.isNotEmpty() },
        ).joinToString(" · ")
    Column(modifier = Modifier.fillMaxWidth()) {
        Box {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = NostosSizes.touchTarget)
                        .combinedClickable(
                            role = Role.Button,
                            onLongClickLabel = actionsLabel,
                            onLongClick = {
                                haptics.tapSelection()
                                menuOpen = true
                            },
                            onClick = {
                                haptics.tapSelection()
                                onClick()
                            },
                        ).semantics {
                            customActions =
                                listOf(
                                    CustomAccessibilityAction(actionsLabel) {
                                        menuOpen = true
                                        true
                                    },
                                )
                        }.testTag("brain-topic-row-${topic.id}")
                        .padding(vertical = NostosSpacing.medium),
                horizontalArrangement = Arrangement.spacedBy(NostosSpacing.medium),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
                    ) {
                        summary.kind?.let { TopicKindDot(kind = it) }
                        Text(
                            text = topic.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (about.isNotEmpty()) {
                        Text(
                            text = about,
                            modifier = Modifier.padding(top = NostosSpacing.xSmall),
                            style = NostosType.detailMuted,
                            color = colors.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Text(
                    text = summary.noteCount.toString(),
                    modifier = Modifier.semantics { contentDescription = countLabel },
                    style = NostosType.detailMuted,
                    color = colors.lightText,
                )
            }
            BrainTopicMenu(
                expanded = menuOpen,
                onDismiss = { menuOpen = false },
                canWriteTopics = canWriteTopics,
                tagPrefix = "brain-topic-row-menu-${topic.id}",
                onRename = onRename,
                onMerge = onMerge,
                onKind = onKind,
                onShowOnMap = onShowOnMap,
                onDelete = onDelete,
            )
        }
        LineDivider()
    }
}

@Composable
private fun BrainExpandedContent(
    state: NotesUiState,
    onPlaceSelect: (BrainPlace) -> Unit,
    onOrderSelect: (NotesOrder) -> Unit,
    onGroupingSelect: (NotesGrouping) -> Unit,
    onBookFilterSelect: (String?) -> Unit,
    onClearListFilters: () -> Unit,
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
    onTopicSortSelect: (NotesTopicSort) -> Unit,
    onTopicKindFilterSelect: (String?) -> Unit,
    onClearTopicFilters: () -> Unit,
    onStartTriage: () -> Unit,
    selection: NoteSelectionActions = NoteSelectionActions(),
    onNoteDetailShown: (String?) -> Unit = {},
    topicDetail: @Composable () -> Unit,
    editor: @Composable () -> Unit,
    onSetTopicKind: (String, String?) -> Unit,
    onRenameTopic: (Topic) -> Unit,
    onMergeTopic: (Topic) -> Unit,
    onDeleteTopic: (Topic) -> Unit,
    onShowOnMap: (Topic) -> Unit,
) {
    val colors = NostosTheme.colors
    if (state.place == BrainPlace.Topics || state.selectedTopicId != null) {
        AdaptiveTwoPane(
            modifier = Modifier.fillMaxSize().background(colors.background),
            start = {
                BrainTopicsList(
                    state = state,
                    onTopicSortSelect = onTopicSortSelect,
                    onTopicKindFilterSelect = onTopicKindFilterSelect,
                    onClearTopicFilters = onClearTopicFilters,
                    onOpenTopic = onOpenTopic,
                    onSetTopicKind = onSetTopicKind,
                    onRenameTopic = onRenameTopic,
                    onMergeTopic = onMergeTopic,
                    onDeleteTopic = onDeleteTopic,
                    onShowOnMap = onShowOnMap,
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
    LaunchedEffect(selectedEntry?.annotation?.id) {
        onNoteDetailShown(selectedEntry?.annotation?.id)
    }
    AdaptiveTwoPane(
        modifier = Modifier.fillMaxSize().background(colors.background),
        start = {
            BrainNotesList(
                state = state,
                onPlaceSelect = onPlaceSelect,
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
                selection = selection,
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
                        relatedNotes = state.relatedNotes,
                        moreFromBook = state.moreFromBook,
                        onOpenRelated = { related -> onOpenNote(related.bookId, related.id) },
                        onSeeAllFromBook = { bookId ->
                            selectedNoteId = null
                            onBookFilterSelect(bookId)
                        },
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
