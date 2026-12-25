package page.nostos.app.ui.screens.notes

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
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
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import page.nostos.app.R
import page.nostos.app.ui.components.AdaptiveTwoPane
import page.nostos.app.ui.components.BackButton
import page.nostos.app.ui.components.EmptyState
import page.nostos.app.ui.components.HelpNotice
import page.nostos.app.ui.components.HelpText
import page.nostos.app.ui.components.HelpTextNotice
import page.nostos.app.ui.components.LineDivider
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosCheckbox
import page.nostos.app.ui.components.NostosChip
import page.nostos.app.ui.components.NostosIconButton
import page.nostos.app.ui.components.NostosMenu
import page.nostos.app.ui.components.NostosMenuItem
import page.nostos.app.ui.components.NostosMultilineField
import page.nostos.app.ui.components.NostosTextAction
import page.nostos.app.ui.components.NostosTopBarIconButton
import page.nostos.app.ui.components.QuoteBlock
import page.nostos.app.ui.components.ScreenTitle
import page.nostos.app.ui.components.SearchField
import page.nostos.app.ui.components.TopicLabel
import page.nostos.app.ui.components.TopicLinkedText
import page.nostos.app.ui.components.TopicPickerItem
import page.nostos.app.ui.components.TopicPickerSheet
import page.nostos.app.ui.components.adaptiveContentMaxWidth
import page.nostos.app.ui.components.highlightPen
import page.nostos.app.ui.components.isExpandedLayout
import page.nostos.app.ui.components.rememberNostosHaptics
import page.nostos.app.ui.reader.HighlightPen
import page.nostos.app.ui.reader.PenSelectorRow
import page.nostos.app.ui.screens.documents.LocalDocumentActions
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.app.ui.theme.topicKindColor
import page.nostos.app.ui.util.mentionedTopicKeys
import page.nostos.app.ui.util.topicNameKey
import page.nostos.shared.repository.Annotation
import page.nostos.shared.repository.AudioPlaybackMath
import page.nostos.shared.repository.PlacedState
import page.nostos.shared.repository.RelatedNote
import page.nostos.shared.repository.TopicKind
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NotesScreen(
    state: NotesUiState,
    onQueryChange: (String) -> Unit,
    onGroupingSelect: (NotesGrouping) -> Unit,
    onClearTopicFocus: () -> Unit,
    onOpenNote: (bookId: String, annotationId: String) -> Unit,
    onEditNote: (String) -> Unit,
    onDeleteNote: (String) -> Unit,
    onUndoDelete: () -> Unit,
    onEditTextChange: (String) -> Unit,
    onSaveEdit: () -> Unit,
    onCancelEdit: () -> Unit,
    onClearSearchAndTopic: () -> Unit,
    onOpenLibrary: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenTopic: (String) -> Unit = {},
    onUpdateEditColour: (String) -> Unit = {},
    onApplyEditTopicSuggestion: (String) -> Unit = {},
    onAddEditTopic: (String) -> Unit = {},
    onRemoveEditTopic: (String) -> Unit = {},
    onPlayClip: (Annotation) -> Unit = {},
    onOpenCapture: () -> Unit = {},
    selection: NoteSelectionActions = NoteSelectionActions(),
    onNoteDetailShown: (String?) -> Unit = {},
    onSeeAllFromBook: (String) -> Unit = {},
    onCreateEditTopic: (String) -> Unit = {},
) {
    val colors = NostosTheme.colors
    val editing = state.editing
    val expanded = isExpandedLayout()
    if (editing != null && !expanded) {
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
            modifier = modifier,
        )
        return
    }
    if (expanded) {
        NotesExpandedContent(
            state = state,
            editing = editing,
            onQueryChange = onQueryChange,
            onGroupingSelect = onGroupingSelect,
            onClearTopicFocus = onClearTopicFocus,
            onOpenNote = onOpenNote,
            onEditNote = onEditNote,
            onDeleteNote = onDeleteNote,
            onUndoDelete = onUndoDelete,
            onEditTextChange = onEditTextChange,
            onSaveEdit = onSaveEdit,
            onCancelEdit = onCancelEdit,
            onClearSearchAndTopic = onClearSearchAndTopic,
            onOpenLibrary = onOpenLibrary,
            onRetry = onRetry,
            onOpenTopic = onOpenTopic,
            onUpdateEditColour = onUpdateEditColour,
            onApplyEditTopicSuggestion = onApplyEditTopicSuggestion,
            onAddEditTopic = onAddEditTopic,
            onRemoveEditTopic = onRemoveEditTopic,
            onPlayClip = onPlayClip,
            onOpenCapture = onOpenCapture,
            selection = selection,
            onNoteDetailShown = onNoteDetailShown,
            onSeeAllFromBook = onSeeAllFromBook,
            onCreateEditTopic = onCreateEditTopic,
            modifier = modifier,
        )
        return
    }
    Box(
        modifier = modifier.fillMaxSize().background(colors.background),
        contentAlignment = Alignment.TopCenter,
    ) {
        NotesListPane(
            state = state,
            onQueryChange = onQueryChange,
            onGroupingSelect = onGroupingSelect,
            onClearTopicFocus = onClearTopicFocus,
            onOpenNote = onOpenNote,
            onEditNote = onEditNote,
            onDeleteNote = onDeleteNote,
            onUndoDelete = onUndoDelete,
            onClearSearchAndTopic = onClearSearchAndTopic,
            onOpenLibrary = onOpenLibrary,
            onRetry = onRetry,
            onOpenTopic = onOpenTopic,
            onPlayClip = onPlayClip,
            onOpenCapture = onOpenCapture,
            selection = selection,
            modifier =
                Modifier
                    .widthIn(max = adaptiveContentMaxWidth())
                    .fillMaxWidth()
                    .fillMaxSize(),
        )
    }
}

internal fun NotesUiState.topicPickerItems(): List<TopicPickerItem> =
    allTopics.map { summary ->
        TopicPickerItem(summary.topic.id, summary.topic.name, summary.kind)
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NotesListPane(
    state: NotesUiState,
    onQueryChange: (String) -> Unit,
    onGroupingSelect: (NotesGrouping) -> Unit,
    onClearTopicFocus: () -> Unit,
    onOpenNote: (bookId: String, annotationId: String) -> Unit,
    onEditNote: (String) -> Unit,
    onDeleteNote: (String) -> Unit,
    onUndoDelete: () -> Unit,
    onClearSearchAndTopic: () -> Unit,
    onOpenLibrary: () -> Unit,
    onRetry: () -> Unit,
    onOpenTopic: (String) -> Unit,
    onPlayClip: (Annotation) -> Unit,
    onOpenCapture: () -> Unit,
    modifier: Modifier = Modifier,
    selectedNoteId: String? = null,
    onSelectNote: ((NoteEntry) -> Unit)? = null,
    selection: NoteSelectionActions = NoteSelectionActions(),
) {
    val colors = NostosTheme.colors
    Column(modifier = modifier) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding =
                PaddingValues(
                    start = NostosSpacing.screen,
                    end = NostosSpacing.screen,
                    top = NostosSpacing.xLarge,
                    bottom = NostosSpacing.xScreen,
                ),
        ) {
            item(key = "notes-header") {
                NotesHeader(
                    state = state,
                    onQueryChange = onQueryChange,
                    onGroupingSelect = onGroupingSelect,
                    onClearTopicFocus = onClearTopicFocus,
                    onOpenCapture = onOpenCapture,
                    onToggleSelecting = selection.onToggleSelecting,
                )
            }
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

                state.totalNotes == 0 -> {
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
                    item(key = "notes-no-matches") {
                        EmptyState(
                            title = stringResource(R.string.notes_no_matches_title),
                            body = stringResource(R.string.notes_no_matches_body),
                        ) {
                            NostosButton(
                                text = stringResource(R.string.notes_clear_search),
                                onClick = onClearSearchAndTopic,
                                style = NostosButtonStyle.Outline,
                            )
                        }
                    }
                }

                else -> {
                    state.groups.forEach { group ->
                        item(key = "group-${group.key}") {
                            NotesGroupHeader(
                                group = group,
                                grouping = state.grouping,
                            )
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
        state.undo?.let { deleted ->
            UndoBar(deleted = deleted, onUndo = onUndoDelete)
        }
    }
}

@Composable
private fun NotesExpandedContent(
    state: NotesUiState,
    editing: NoteEditState?,
    onQueryChange: (String) -> Unit,
    onGroupingSelect: (NotesGrouping) -> Unit,
    onClearTopicFocus: () -> Unit,
    onOpenNote: (bookId: String, annotationId: String) -> Unit,
    onEditNote: (String) -> Unit,
    onDeleteNote: (String) -> Unit,
    onUndoDelete: () -> Unit,
    onEditTextChange: (String) -> Unit,
    onSaveEdit: () -> Unit,
    onCancelEdit: () -> Unit,
    onClearSearchAndTopic: () -> Unit,
    onOpenLibrary: () -> Unit,
    onRetry: () -> Unit,
    onOpenTopic: (String) -> Unit,
    onUpdateEditColour: (String) -> Unit,
    onApplyEditTopicSuggestion: (String) -> Unit,
    onAddEditTopic: (String) -> Unit,
    onRemoveEditTopic: (String) -> Unit,
    onPlayClip: (Annotation) -> Unit,
    onOpenCapture: () -> Unit,
    modifier: Modifier = Modifier,
    selection: NoteSelectionActions = NoteSelectionActions(),
    onNoteDetailShown: (String?) -> Unit = {},
    onSeeAllFromBook: (String) -> Unit = {},
    onCreateEditTopic: (String) -> Unit = {},
) {
    val colors = NostosTheme.colors
    var selectedNoteId by rememberSaveable { mutableStateOf<String?>(null) }
    val allNotes = state.groups.flatMap { it.notes }
    val selectedEntry =
        allNotes.firstOrNull { it.annotation.id == selectedNoteId } ?: allNotes.firstOrNull()
    LaunchedEffect(selectedEntry?.annotation?.id) {
        onNoteDetailShown(selectedEntry?.annotation?.id)
    }
    AdaptiveTwoPane(
        modifier = modifier.fillMaxSize().background(colors.background),
        start = {
            NotesListPane(
                state = state,
                onQueryChange = onQueryChange,
                onGroupingSelect = onGroupingSelect,
                onClearTopicFocus = onClearTopicFocus,
                onOpenNote = onOpenNote,
                onEditNote = onEditNote,
                onDeleteNote = onDeleteNote,
                onUndoDelete = onUndoDelete,
                onClearSearchAndTopic = onClearSearchAndTopic,
                onOpenLibrary = onOpenLibrary,
                onRetry = onRetry,
                onOpenTopic = onOpenTopic,
                onPlayClip = onPlayClip,
                onOpenCapture = onOpenCapture,
                selectedNoteId = selectedEntry?.annotation?.id,
                onSelectNote = { entry -> selectedNoteId = entry.annotation.id },
                selection = selection,
                modifier = Modifier.fillMaxSize(),
            )
        },
        end = {
            when {
                editing != null -> {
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

                selectedEntry != null -> {
                    NoteDetailPane(
                        entry = selectedEntry,
                        topicIdsByName = state.topicIdsByName,
                        onOpenNote = onOpenNote,
                        onOpenTopic = onOpenTopic,
                        onPlayClip = onPlayClip,
                        onEdit = { onEditNote(selectedEntry.annotation.id) },
                        relatedNotes = state.relatedNotes,
                        moreFromBook = state.moreFromBook,
                        onOpenRelated = { related -> onOpenNote(related.bookId, related.id) },
                        onSeeAllFromBook = { bookId ->
                            selectedNoteId = null
                            onSeeAllFromBook(bookId)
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
internal fun NoteDetailPane(
    entry: NoteEntry,
    topicIdsByName: Map<String, String>,
    onOpenNote: (bookId: String, annotationId: String) -> Unit,
    onOpenTopic: (String) -> Unit,
    onPlayClip: (Annotation) -> Unit,
    onEdit: () -> Unit,
    modifier: Modifier = Modifier,
    onDelete: (() -> Unit)? = null,
    relatedNotes: List<RelatedNote> = emptyList(),
    moreFromBook: List<RelatedNote> = emptyList(),
    onOpenRelated: (RelatedNote) -> Unit = {},
    onSeeAllFromBook: (String) -> Unit = {},
) {
    val colors = NostosTheme.colors
    val documentActions = LocalDocumentActions.current
    val haptics = rememberNostosHaptics()
    val annotation = entry.annotation
    val mentioned = mentionedTopicKeys(annotation.selectedText.orEmpty(), annotation.content)
    val visibleTopics = entry.topics.filterNot { topicNameKey(it.name) in mentioned }
    Box(
        modifier = modifier.background(colors.background).testTag("note-detail-pane"),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier =
                Modifier
                    .widthIn(max = adaptiveContentMaxWidth())
                    .fillMaxWidth()
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = NostosSpacing.screen)
                    .padding(top = NostosSpacing.xLarge, bottom = NostosSpacing.xScreen),
        ) {
            Text(
                text = stringResource(R.string.notes_detail_title),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
                color = colors.text,
            )
            entry.bookTitle?.takeIf { it.isNotBlank() }?.let { bookTitle ->
                Text(
                    text = bookTitle,
                    modifier = Modifier.padding(top = NostosSpacing.xSmall),
                    style = NostosType.detailMuted,
                    color = colors.lightText,
                )
            }
            val quote = annotation.selectedText?.takeIf { it.isNotBlank() }
            if (quote != null) {
                Spacer(Modifier.height(NostosSpacing.large))
                QuoteBlock(
                    text = quote,
                    style = MaterialTheme.typography.titleLarge,
                    pen = highlightPen(annotation.highlightColour),
                )
            }
            if (annotation.content.isNotBlank()) {
                TopicLinkedText(
                    text = annotation.content,
                    modifier =
                        Modifier.padding(
                            top = if (quote != null) NostosSpacing.medium else NostosSpacing.large,
                        ),
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (quote != null) colors.muted else colors.text,
                    onOpenTopic = { name -> topicIdsByName[topicNameKey(name)]?.let(onOpenTopic) },
                )
            }
            val clipStart = annotation.clipStartSeconds
            val clipEnd = annotation.clipEndSeconds
            if (clipStart != null && clipEnd != null) {
                Spacer(Modifier.height(NostosSpacing.small))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text =
                            stringResource(
                                R.string.player_clip_range,
                                AudioPlaybackMath.formatTime(clipStart),
                                AudioPlaybackMath.formatTime(clipEnd),
                            ),
                        modifier = Modifier.weight(1f),
                        style = NostosType.detailMuted,
                        color = colors.lightText,
                    )
                    NostosTextAction(
                        text = stringResource(R.string.player_clip_play),
                        onClick = { onPlayClip(annotation) },
                    )
                }
            }
            if (visibleTopics.isNotEmpty()) {
                Spacer(Modifier.height(NostosSpacing.medium))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
                    verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
                ) {
                    visibleTopics.forEach { topic ->
                        TopicLabel(
                            name = topic.name,
                            kind = topic.kind,
                            onClick = { onOpenTopic(topic.id) },
                        )
                    }
                }
            }
            annotation.passageTitle?.takeIf { it.isNotBlank() }?.let { passage ->
                Text(
                    text = passage,
                    modifier = Modifier.padding(top = NostosSpacing.small),
                    style = NostosType.detailMuted,
                    color = colors.lightText,
                )
            }
            if (annotation.placedState == PlacedState.NotPlaced) {
                Text(
                    text = stringResource(R.string.book_note_not_placed),
                    modifier = Modifier.padding(top = NostosSpacing.xSmall),
                    style = NostosType.detailMuted,
                    color = colors.lightText,
                )
            }
            Spacer(Modifier.height(NostosSpacing.xLarge))
            NostosButton(
                text = stringResource(R.string.notes_detail_open_in_book),
                onClick = { onOpenNote(annotation.bookId, annotation.id) },
            )
            Spacer(Modifier.height(NostosSpacing.small))
            NostosButton(
                text = stringResource(R.string.notes_edit_action),
                onClick = onEdit,
                style = NostosButtonStyle.Outline,
            )
            documentActions.onKeepNotes?.let { keep ->
                Spacer(Modifier.height(NostosSpacing.small))
                NostosButton(
                    text = stringResource(R.string.documents_keep_action),
                    onClick = { keep(listOf(annotation.id)) },
                    style = NostosButtonStyle.Outline,
                    modifier = Modifier.testTag("note-keep-in-document"),
                )
            }
            if (onDelete != null) {
                Spacer(Modifier.height(NostosSpacing.small))
                NostosButton(
                    text = stringResource(R.string.notes_delete_action),
                    onClick = {
                        haptics.confirmAction()
                        onDelete()
                    },
                    style = NostosButtonStyle.Danger,
                )
            }
            if (relatedNotes.isNotEmpty()) {
                RelatedNotesSection(
                    notes = relatedNotes,
                    onOpen = onOpenRelated,
                    modifier = Modifier.testTag("note-related-section"),
                )
            }
            if (moreFromBook.isNotEmpty()) {
                MoreFromBookSection(
                    notes = moreFromBook,
                    onOpen = onOpenRelated,
                    onSeeAll = { onSeeAllFromBook(annotation.bookId) },
                    modifier = Modifier.testTag("note-more-from-book-section"),
                )
            }
        }
    }
}

@Composable
private fun RelatedNotesSection(
    notes: List<RelatedNote>,
    onOpen: (RelatedNote) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    val sharedTopics =
        notes
            .flatMap { it.sharedTopics }
            .distinct()
            .take(4)
    Column(modifier = modifier.fillMaxWidth().padding(top = NostosSpacing.xLarge)) {
        LineDivider()
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(top = NostosSpacing.medium, bottom = NostosSpacing.small),
            horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
            verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.notes_related_title),
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.text,
                )
                Text(
                    text = stringResource(R.string.notes_related_count, notes.size),
                    style = NostosType.detailMuted,
                    color = colors.lightText,
                )
            }
            if (sharedTopics.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.notes_related_sharing, sharedTopics.joinToString(", ")),
                    style = NostosType.detailMuted,
                    color = colors.lightText,
                )
            }
        }
        notes.forEach { note ->
            NoteConnectionRow(note = note, onOpen = { onOpen(note) })
        }
    }
}

@Composable
private fun MoreFromBookSection(
    notes: List<RelatedNote>,
    onOpen: (RelatedNote) -> Unit,
    onSeeAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    Column(modifier = modifier.fillMaxWidth().padding(top = NostosSpacing.xLarge)) {
        LineDivider()
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = NostosSpacing.medium),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.notes_more_from_book),
                modifier = Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
                color = colors.text,
            )
            NostosTextAction(
                text = stringResource(R.string.notes_more_from_book_see_all),
                onClick = onSeeAll,
                modifier = Modifier.testTag("note-more-from-book-see-all"),
            )
        }
        notes.forEach { note ->
            NoteConnectionRow(note = note, onOpen = { onOpen(note) })
        }
    }
}

@Composable
private fun NoteConnectionRow(
    note: RelatedNote,
    onOpen: () -> Unit,
) {
    val colors = NostosTheme.colors
    val shape = RoundedCornerShape(NostosSizes.corner)
    val configuration = LocalConfiguration.current
    val locale = configuration.locales[0]
    val date = remember(note.createdAtMillis, locale) { formatConnectionDate(note.createdAtMillis, locale) }
    val bookTitle = note.bookTitle.ifBlank { stringResource(R.string.notes_unknown_book) }
    val excerpt = note.excerpt.ifBlank { stringResource(R.string.notes_related_empty) }
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(top = NostosSpacing.xSmall)
                .heightIn(min = NostosSizes.touchTarget)
                .border(BorderStroke(NostosSpacing.hairline, colors.border), shape)
                .clickable(role = Role.Button, onClick = onOpen)
                .padding(NostosSpacing.medium)
                .testTag("note-connection-row"),
        verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
    ) {
        if (note.isQuote) {
            QuoteBlock(
                text = excerpt,
                style = MaterialTheme.typography.bodyLarge,
                pen = colors.border,
            )
        } else {
            Text(
                text = excerpt,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.muted,
            )
        }
        Text(
            text = stringResource(R.string.notes_related_meta, bookTitle, date),
            style = NostosType.detailMuted,
            color = colors.lightText,
        )
    }
}

private fun formatConnectionDate(
    millis: Long,
    locale: Locale,
): String = DateFormat.getDateInstance(DateFormat.MEDIUM, locale).format(Date(millis))

@Composable
internal fun NotesPanePrompt() {
    val colors = NostosTheme.colors
    Box(
        modifier = Modifier.fillMaxSize().padding(NostosSpacing.screen),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = stringResource(R.string.notes_select_note_title),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
                color = colors.text,
            )
            Text(
                text = stringResource(R.string.notes_select_note_body),
                modifier = Modifier.padding(top = NostosSpacing.small),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.muted,
            )
        }
    }
}

@Composable
private fun NotesHeader(
    state: NotesUiState,
    onQueryChange: (String) -> Unit,
    onGroupingSelect: (NotesGrouping) -> Unit,
    onClearTopicFocus: () -> Unit,
    onOpenCapture: () -> Unit,
    onToggleSelecting: () -> Unit,
) {
    val colors = NostosTheme.colors
    val largeText = LocalDensity.current.fontScale >= NostosSizes.LARGE_TEXT_SCALE
    val captureButton: @Composable () -> Unit = {
        NostosTopBarIconButton(
            painter = painterResource(R.drawable.ic_plus),
            contentDescription = stringResource(R.string.home_quick_capture),
            onClick = onOpenCapture,
            modifier = Modifier.testTag("notes-capture"),
        )
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        if (largeText) {
            ScreenTitle(text = stringResource(R.string.nav_notes))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                captureButton()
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
                captureButton()
            }
        }
        Spacer(Modifier.padding(top = NostosSpacing.medium))
        SearchField(
            value = state.query,
            onValueChange = onQueryChange,
            placeholder = stringResource(R.string.notes_search_placeholder),
        )
        Spacer(Modifier.padding(top = NostosSpacing.small))
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(NostosSizes.chipGap),
            verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            NostosChip(
                label = stringResource(R.string.notes_group_by_book),
                selected = state.grouping == NotesGrouping.ByBook,
                onClick = { onGroupingSelect(NotesGrouping.ByBook) },
            )
            NostosChip(
                label = stringResource(R.string.notes_group_by_topic),
                selected = state.grouping == NotesGrouping.ByTopic,
                onClick = { onGroupingSelect(NotesGrouping.ByTopic) },
            )
            NostosTextAction(
                text = stringResource(R.string.notes_select_action),
                onClick = onToggleSelecting,
                modifier = Modifier.testTag("notes-select-toggle"),
            )
        }
        state.focusTopicId?.let {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = NostosSpacing.xSmall),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text =
                        stringResource(
                            R.string.notes_topic_focus,
                            state.focusTopicName ?: stringResource(R.string.notes_no_topic),
                        ),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.muted,
                )
                NostosTextAction(
                    text = stringResource(R.string.notes_show_all_notes),
                    onClick = onClearTopicFocus,
                )
            }
        }
    }
}

@Composable
internal fun NotesGroupHeader(
    group: NoteGroup,
    grouping: NotesGrouping,
) {
    val colors = NostosTheme.colors
    val title =
        group.title ?: when (grouping) {
            NotesGrouping.ByBook -> stringResource(R.string.notes_unknown_book)
            NotesGrouping.ByTopic -> stringResource(R.string.notes_no_topic)
        }
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = NostosSpacing.xLarge, bottom = NostosSpacing.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (group.kind != null) {
                    TopicKindDot(kind = group.kind)
                    Spacer(Modifier.padding(end = NostosSpacing.xSmall))
                }
                Text(
                    text = title,
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.text,
                )
                group.kind?.let { kind ->
                    if (kind.name.isNotBlank()) {
                        Text(
                            text = stringResource(R.string.notes_group_kind, kind.name),
                            style = NostosType.detailMuted,
                            color = colors.lightText,
                        )
                    }
                }
            }
            if (!group.subtitle.isNullOrBlank()) {
                Text(
                    text = group.subtitle,
                    modifier = Modifier.padding(top = NostosSpacing.xSmall),
                    style = NostosType.detailMuted,
                    color = colors.lightText,
                )
            }
        }
        Text(
            text = group.notes.size.toString(),
            style = NostosType.detailMuted,
            color = colors.lightText,
        )
    }
    LineDivider()
}

@Composable
internal fun TopicKindDot(
    kind: TopicKind,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier =
            modifier
                .size(NostosSizes.badgeSize)
                .background(topicKindColor(kind.colorKey), RoundedCornerShape(percent = 50)),
    )
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
internal fun NoteRow(
    entry: NoteEntry,
    topicIdsByName: Map<String, String>,
    selected: Boolean,
    onOpen: () -> Unit,
    onOpenTopic: (String) -> Unit,
    onPlayClip: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    selectionMode: Boolean = false,
    checked: Boolean = false,
    onToggleChecked: (() -> Unit)? = null,
    onStartSelecting: (() -> Unit)? = null,
) {
    val colors = NostosTheme.colors
    val documentActions = LocalDocumentActions.current
    val annotation = entry.annotation
    val context = LocalContext.current
    val haptics = rememberNostosHaptics()
    var menuOpen by remember { mutableStateOf(false) }
    val openLabel =
        stringResource(
            R.string.notes_open_in_book,
            entry.bookTitle ?: stringResource(R.string.notes_unknown_book),
        )
    val mentioned = mentionedTopicKeys(annotation.selectedText.orEmpty(), annotation.content)
    val visibleTopics = entry.topics.filterNot { topicNameKey(it.name) in mentioned }
    val selectionState = stringResource(if (selected) R.string.settings_selected else R.string.state_not_selected)
    val checkedState = stringResource(if (checked) R.string.settings_selected else R.string.state_not_selected)
    val highlighted = if (selectionMode) checked else selected
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(top = NostosSpacing.medium)
                .background(
                    if (highlighted) colors.surfaceAlt else androidx.compose.ui.graphics.Color.Transparent,
                    RoundedCornerShape(NostosSizes.corner),
                ),
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            if (selectionMode) {
                Box(modifier = Modifier.padding(top = NostosSpacing.xSmall, end = NostosSpacing.xSmall)) {
                    NostosCheckbox(checked = checked)
                }
            }
            Column(
                modifier =
                    Modifier
                        .weight(1f)
                        .combinedClickable(
                            onClickLabel = if (selectionMode) stringResource(R.string.notes_select_action) else openLabel,
                            role = if (selectionMode) Role.Checkbox else Role.Button,
                            onClick = {
                                if (selectionMode) onToggleChecked?.invoke() else onOpen()
                            },
                            onLongClick = {
                                if (onStartSelecting != null) onStartSelecting() else menuOpen = true
                            },
                        ).semantics(mergeDescendants = true) {
                            role = if (selectionMode) Role.Checkbox else Role.Button
                            if (selectionMode) {
                                toggleableState = ToggleableState(checked)
                                this.selected = checked
                                stateDescription = checkedState
                            } else {
                                this.selected = selected
                                stateDescription = selectionState
                            }
                        },
            ) {
                val quote = annotation.selectedText?.takeIf { it.isNotBlank() }
                if (quote != null) {
                    QuoteBlock(
                        text = quote,
                        style = MaterialTheme.typography.titleLarge,
                        pen = highlightPen(annotation.highlightColour),
                    )
                }
                if (annotation.content.isNotBlank()) {
                    TopicLinkedText(
                        text = annotation.content,
                        modifier =
                            Modifier.padding(
                                top = if (quote != null) NostosSpacing.small else NostosSpacing.xSmall,
                            ),
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (quote != null) colors.muted else colors.text,
                        onOpenTopic = { name -> topicIdsByName[topicNameKey(name)]?.let(onOpenTopic) },
                    )
                }
                val clipStart = annotation.clipStartSeconds
                val clipEnd = annotation.clipEndSeconds
                if (clipStart != null && clipEnd != null) {
                    Row(
                        modifier = Modifier.padding(top = NostosSpacing.small),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text =
                                stringResource(
                                    R.string.player_clip_range,
                                    AudioPlaybackMath.formatTime(clipStart),
                                    AudioPlaybackMath.formatTime(clipEnd),
                                ),
                            modifier = Modifier.weight(1f),
                            style = NostosType.detailMuted,
                            color = colors.lightText,
                        )
                        NostosTextAction(
                            text = stringResource(R.string.player_clip_play),
                            onClick = onPlayClip,
                        )
                    }
                }
                val passages =
                    listOfNotNull(
                        annotation.passageTitle?.takeIf { it.isNotBlank() },
                        if (annotation.placedState == PlacedState.NotPlaced) {
                            stringResource(R.string.book_note_not_placed)
                        } else {
                            null
                        },
                    )
                if (visibleTopics.isNotEmpty() || passages.isNotEmpty()) {
                    FlowRow(
                        modifier = Modifier.padding(top = NostosSpacing.small),
                        horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
                        verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        visibleTopics.forEach { topic ->
                            TopicLabel(
                                name = topic.name,
                                kind = topic.kind,
                                onClick = { onOpenTopic(topic.id) },
                            )
                        }
                        passages.forEach { passage ->
                            Text(
                                text = passage,
                                style = NostosType.detailMuted,
                                color = colors.lightText,
                            )
                        }
                    }
                }
            }
            if (!selectionMode) {
                Box {
                    NostosIconButton(
                        painter = painterResource(R.drawable.ic_more_vertical),
                        contentDescription = stringResource(R.string.notes_more_actions),
                        onClick = { menuOpen = true },
                        modifier = Modifier.offset(x = NostosSizes.topBarIconInset),
                        tint = colors.muted,
                    )
                    NostosMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                    ) {
                        NostosMenuItem(
                            text = stringResource(R.string.notes_edit_action),
                            onClick = {
                                menuOpen = false
                                onEdit()
                            },
                        )
                        documentActions.onKeepNotes?.let { keep ->
                            NostosMenuItem(
                                text = stringResource(R.string.documents_keep_action),
                                onClick = {
                                    menuOpen = false
                                    keep(listOf(annotation.id))
                                },
                                modifier = Modifier.testTag("note-keep-in-document-${annotation.id}"),
                            )
                        }
                        NostosMenuItem(
                            text = stringResource(R.string.notes_copy),
                            onClick = {
                                menuOpen = false
                                copyNoteText(context, annotation)
                            },
                        )
                        NostosMenuItem(
                            text = stringResource(R.string.notes_share),
                            onClick = {
                                menuOpen = false
                                shareNoteText(context, annotation)
                            },
                        )
                        if (onStartSelecting != null) {
                            NostosMenuItem(
                                text = stringResource(R.string.notes_select_action),
                                onClick = {
                                    menuOpen = false
                                    onStartSelecting()
                                },
                            )
                        }
                        NostosMenuItem(
                            text = stringResource(R.string.notes_delete_action),
                            onClick = {
                                menuOpen = false
                                haptics.confirmAction()
                                onDelete()
                            },
                            danger = true,
                        )
                    }
                }
            }
        }
        LineDivider(modifier = Modifier.padding(top = NostosSpacing.medium))
    }
}

/** Plain text for Copy and Share: the quote and the note body, without logging or markup changes. */
fun noteClipText(annotation: Annotation): String =
    listOfNotNull(
        annotation.selectedText?.takeIf { it.isNotBlank() },
        annotation.content.takeIf { it.isNotBlank() },
    ).joinToString("\n\n")

private fun copyNoteText(
    context: Context,
    annotation: Annotation,
) {
    val text = noteClipText(annotation)
    if (text.isEmpty()) return
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText(context.getString(R.string.notes_copy), text))
    Toast.makeText(context, R.string.notes_copy_done, Toast.LENGTH_SHORT).show()
}

private fun shareNoteText(
    context: Context,
    annotation: Annotation,
) {
    val text = noteClipText(annotation)
    if (text.isEmpty()) return
    val send =
        Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
    val chooser = Intent.createChooser(send, context.getString(R.string.notes_share_title))
    runCatching { context.startActivity(chooser) }
}

@Composable
internal fun UndoBar(
    deleted: DeletedNote,
    onUndo: () -> Unit,
) {
    val colors = NostosTheme.colors
    val haptics = rememberNostosHaptics()
    val message =
        when {
            deleted.restoreFailed && deleted.count == 1 -> stringResource(R.string.notes_restore_failed)
            deleted.restoreFailed -> pluralStringResource(R.plurals.notes_restore_failed_many, deleted.count, deleted.count)
            deleted.count == 1 -> stringResource(R.string.notes_deleted)
            else -> pluralStringResource(R.plurals.notes_deleted_many, deleted.count, deleted.count)
        }
    Column(modifier = Modifier.fillMaxWidth().background(colors.surface)) {
        LineDivider()
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = NostosSizes.touchTarget)
                    .padding(horizontal = NostosSpacing.screen, vertical = NostosSpacing.small),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = message,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.muted,
            )
            if (!deleted.restoreFailed) {
                NostosTextAction(
                    text = stringResource(R.string.notes_undo),
                    onClick = {
                        haptics.tapSelection()
                        onUndo()
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NoteEditorPage(
    editing: NoteEditState,
    onTextChange: (String) -> Unit,
    onColourChange: (String) -> Unit,
    onTopicSuggestion: (String) -> Unit,
    onAddTopic: (String) -> Unit,
    onRemoveTopic: (String) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    topicChoices: List<TopicPickerItem> = emptyList(),
    onCreateTopic: (String) -> Unit = {},
) {
    val colors = NostosTheme.colors
    val haptics = rememberNostosHaptics()
    var showTopicPicker by rememberSaveable { mutableStateOf(false) }
    val openMention = editing.text.lastIndexOf("[[")
    val hasOpenMention = openMention >= 0 && editing.text.lastIndexOf("]]") < openMention
    BackHandler(onBack = onCancel)
    if (showTopicPicker) {
        TopicPickerSheet(
            topics = topicChoices,
            title = stringResource(R.string.notes_topic_picker_title),
            onChoose = { topicId ->
                showTopicPicker = false
                onAddTopic(topicId)
            },
            onCreate = { name ->
                showTopicPicker = false
                onCreateTopic(name)
            },
            onDismiss = { showTopicPicker = false },
            excludeNames = editing.topics.map { it.name }.toSet(),
            modifier = Modifier.testTag("notes-edit-topic-picker-sheet"),
        )
    }
    Box(
        modifier = modifier.fillMaxSize().background(colors.background).imePadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier =
                Modifier
                    .widthIn(max = NostosSizes.contentMaxWidth)
                    .fillMaxWidth()
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = NostosSpacing.screen)
                    .padding(top = NostosSpacing.small, bottom = NostosSpacing.xScreen),
        ) {
            BackButton(onClick = onCancel)
            Spacer(Modifier.height(NostosSpacing.small))
            ScreenTitle(text = stringResource(R.string.notes_edit_title))
            editing.bookTitle?.let { bookTitle ->
                Text(
                    text = bookTitle,
                    modifier = Modifier.padding(top = NostosSpacing.xSmall),
                    style = NostosType.detailMuted,
                    color = colors.lightText,
                )
            }
            editing.quote?.let { quote ->
                Spacer(Modifier.height(NostosSpacing.large))
                QuoteBlock(
                    text = quote,
                    style = MaterialTheme.typography.titleLarge,
                    pen = highlightPen(editing.highlightColour),
                )
            }
            Spacer(Modifier.height(NostosSpacing.large))
            Text(
                text = stringResource(R.string.notes_colour_heading),
                style = NostosType.detailMuted,
                color = colors.lightText,
            )
            PenSelectorRow(
                selected = HighlightPen.fromWire(editing.highlightColour),
                onSelect = { pen ->
                    haptics.tapSelection()
                    onColourChange(pen.wireName)
                },
                modifier = Modifier.padding(top = NostosSpacing.xSmall),
            )
            Spacer(Modifier.height(NostosSpacing.medium))
            NostosMultilineField(
                value = editing.text,
                onValueChange = onTextChange,
                label = stringResource(R.string.notes_edit_label),
            )
            if (editing.topics.isNotEmpty()) {
                Spacer(Modifier.height(NostosSpacing.medium))
                Text(
                    text = stringResource(R.string.notes_topic_heading),
                    style = NostosType.detailMuted,
                    color = colors.lightText,
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth().padding(top = NostosSpacing.xSmall),
                    horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
                    verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
                ) {
                    editing.topics.forEach { topic ->
                        val kind = topic.kind
                        val label =
                            if (kind != null && kind.name.isNotBlank()) {
                                "${topic.name} ${kind.name}"
                            } else {
                                topic.name
                            }
                        val removeDescription = stringResource(R.string.notes_topic_remove, topic.name)
                        NostosChip(
                            label = label,
                            selected = false,
                            onClick = { onRemoveTopic(topic.id) },
                            modifier = Modifier.semantics { contentDescription = removeDescription },
                            swatchBackground = if (kind != null) topicKindColor(kind.colorKey) else null,
                            removable = true,
                        )
                    }
                }
            }
            if (editing.topicSuggestions.isNotEmpty()) {
                Spacer(Modifier.height(NostosSpacing.medium))
                Text(
                    text = stringResource(R.string.notes_topic_suggestions),
                    style = NostosType.detailMuted,
                    color = colors.lightText,
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth().padding(top = NostosSpacing.xSmall),
                    horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
                    verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
                ) {
                    editing.topicSuggestions.forEach { topic ->
                        val description = stringResource(R.string.notes_topic_add, topic.name)
                        Box(modifier = Modifier.semantics { contentDescription = description }) {
                            NostosChip(
                                label = topic.name,
                                selected = false,
                                onClick = {
                                    if (hasOpenMention) {
                                        onTopicSuggestion(topic.id)
                                    } else {
                                        onAddTopic(topic.id)
                                    }
                                },
                            )
                        }
                    }
                }
            }
            NostosTextAction(
                text = stringResource(R.string.notes_selection_add_topic),
                onClick = { showTopicPicker = true },
                modifier = Modifier.testTag("notes-edit-topic-picker"),
            )
            if (editing.failed) {
                HelpNotice(
                    title = stringResource(R.string.error_local_title),
                    body = stringResource(R.string.notes_save_failed),
                    modifier = Modifier.padding(top = NostosSpacing.small),
                    danger = true,
                )
            }
            Spacer(Modifier.height(NostosSpacing.xLarge))
            NostosButton(
                text = stringResource(R.string.action_save),
                onClick = {
                    haptics.confirmAction()
                    onSave()
                },
            )
            Spacer(Modifier.height(NostosSpacing.small))
            NostosButton(
                text = stringResource(R.string.action_cancel),
                onClick = onCancel,
                style = NostosButtonStyle.Quiet,
            )
        }
    }
}
