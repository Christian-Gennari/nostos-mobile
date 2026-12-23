package page.nostos.app.ui.screens.notes

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import page.nostos.app.R
import page.nostos.app.ui.components.BackButton
import page.nostos.app.ui.components.EmptyState
import page.nostos.app.ui.components.HelpText
import page.nostos.app.ui.components.HelpTextNotice
import page.nostos.app.ui.components.LineDivider
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosChip
import page.nostos.app.ui.components.NostosIconButton
import page.nostos.app.ui.components.NostosMultilineField
import page.nostos.app.ui.components.NostosTextAction
import page.nostos.app.ui.components.QuoteBlock
import page.nostos.app.ui.components.ScreenTitle
import page.nostos.app.ui.components.SearchField
import page.nostos.app.ui.components.TopicLabel
import page.nostos.app.ui.components.TopicLinkedText
import page.nostos.app.ui.components.highlightPen
import page.nostos.app.ui.reader.HighlightPen
import page.nostos.app.ui.reader.PenSelectorRow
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
import page.nostos.shared.repository.TopicKind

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
) {
    val colors = NostosTheme.colors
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
            modifier = modifier,
        )
        return
    }
    Box(
        modifier = modifier.fillMaxSize().background(colors.background),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier =
                Modifier
                    .widthIn(max = NostosSizes.contentMaxWidth)
                    .fillMaxWidth()
                    .fillMaxSize(),
        ) {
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
                    )
                }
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
                                NoteRow(
                                    entry = entry,
                                    topicIdsByName = state.topicIdsByName,
                                    onOpen = { onOpenNote(entry.annotation.bookId, entry.annotation.id) },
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
            state.undo?.let { deleted ->
                UndoBar(deleted = deleted, onUndo = onUndoDelete)
            }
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
) {
    val colors = NostosTheme.colors
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ScreenTitle(
                text = stringResource(R.string.nav_notes),
                modifier = Modifier.weight(1f),
            )
            NostosTextAction(
                text = stringResource(R.string.capture_open),
                onClick = onOpenCapture,
            )
        }
        Spacer(Modifier.padding(top = NostosSpacing.medium))
        SearchField(
            value = state.query,
            onValueChange = onQueryChange,
            placeholder = stringResource(R.string.notes_search_placeholder),
        )
        Spacer(Modifier.padding(top = NostosSpacing.small))
        Row(
            horizontalArrangement = Arrangement.spacedBy(NostosSizes.chipGap),
            verticalAlignment = Alignment.CenterVertically,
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
private fun NotesGroupHeader(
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
private fun TopicKindDot(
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
private fun NoteRow(
    entry: NoteEntry,
    topicIdsByName: Map<String, String>,
    onOpen: () -> Unit,
    onOpenTopic: (String) -> Unit,
    onPlayClip: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = NostosTheme.colors
    val annotation = entry.annotation
    val context = LocalContext.current
    var menuOpen by remember { mutableStateOf(false) }
    val openLabel =
        stringResource(
            R.string.notes_open_in_book,
            entry.bookTitle ?: stringResource(R.string.notes_unknown_book),
        )
    val mentioned = mentionedTopicKeys(annotation.selectedText.orEmpty(), annotation.content)
    val visibleTopics = entry.topics.filterNot { topicNameKey(it.name) in mentioned }
    Column(modifier = Modifier.fillMaxWidth().padding(top = NostosSpacing.medium)) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier =
                    Modifier
                        .weight(1f)
                        .combinedClickable(
                            onClickLabel = openLabel,
                            role = Role.Button,
                            onClick = onOpen,
                            onLongClick = { menuOpen = true },
                        ).semantics { role = Role.Button },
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
                        visibleTopics.forEach { topic -> TopicLabel(topic.name, kind = topic.kind) }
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
            Box {
                NostosIconButton(
                    painter = painterResource(R.drawable.ic_more_vertical),
                    contentDescription = stringResource(R.string.notes_more_actions),
                    onClick = { menuOpen = true },
                    modifier = Modifier.offset(x = NostosSizes.topBarIconInset),
                    tint = colors.muted,
                )
                DropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.notes_edit_action)) },
                        onClick = {
                            menuOpen = false
                            onEdit()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.notes_copy)) },
                        onClick = {
                            menuOpen = false
                            copyNoteText(context, annotation)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.notes_share)) },
                        onClick = {
                            menuOpen = false
                            shareNoteText(context, annotation)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.notes_delete_action)) },
                        onClick = {
                            menuOpen = false
                            onDelete()
                        },
                    )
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
private fun UndoBar(
    deleted: DeletedNote,
    onUndo: () -> Unit,
) {
    val colors = NostosTheme.colors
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
                text =
                    stringResource(
                        if (deleted.restoreFailed) R.string.notes_restore_failed else R.string.notes_deleted,
                    ),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.muted,
            )
            if (!deleted.restoreFailed) {
                NostosTextAction(
                    text = stringResource(R.string.notes_undo),
                    onClick = onUndo,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NoteEditorPage(
    editing: NoteEditState,
    onTextChange: (String) -> Unit,
    onColourChange: (String) -> Unit,
    onTopicSuggestion: (String) -> Unit,
    onAddTopic: (String) -> Unit,
    onRemoveTopic: (String) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    val openMention = editing.text.lastIndexOf("[[")
    val hasOpenMention = openMention >= 0 && editing.text.lastIndexOf("]]") < openMention
    Box(
        modifier = modifier.fillMaxSize().background(colors.background),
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
            Spacer(Modifier.padding(top = NostosSpacing.small))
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
                Spacer(Modifier.padding(top = NostosSpacing.large))
                QuoteBlock(
                    text = quote,
                    style = MaterialTheme.typography.titleLarge,
                    pen = highlightPen(editing.highlightColour),
                )
            }
            Spacer(Modifier.padding(top = NostosSpacing.large))
            Text(
                text = stringResource(R.string.notes_colour_heading),
                style = NostosType.detailMuted,
                color = colors.lightText,
            )
            PenSelectorRow(
                selected = HighlightPen.fromWire(editing.highlightColour),
                onSelect = { pen -> onColourChange(pen.wireName) },
                modifier = Modifier.padding(top = NostosSpacing.xSmall),
            )
            Spacer(Modifier.padding(top = NostosSpacing.medium))
            NostosMultilineField(
                value = editing.text,
                onValueChange = onTextChange,
                label = stringResource(R.string.notes_edit_label),
            )
            if (editing.topics.isNotEmpty()) {
                Spacer(Modifier.padding(top = NostosSpacing.medium))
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
                        EditTopicChip(topic = topic, onRemove = { onRemoveTopic(topic.id) })
                    }
                }
            }
            if (editing.topicSuggestions.isNotEmpty()) {
                Spacer(Modifier.padding(top = NostosSpacing.medium))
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
            if (editing.failed) {
                Text(
                    text = stringResource(R.string.notes_save_failed),
                    modifier = Modifier.padding(top = NostosSpacing.small),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.muted,
                )
            }
            Spacer(Modifier.padding(top = NostosSpacing.xLarge))
            NostosButton(
                text = stringResource(R.string.action_save),
                onClick = onSave,
            )
            Spacer(Modifier.padding(top = NostosSpacing.small))
            NostosButton(
                text = stringResource(R.string.action_cancel),
                onClick = onCancel,
                style = NostosButtonStyle.Quiet,
            )
        }
    }
}

@Composable
private fun EditTopicChip(
    topic: NoteTopic,
    onRemove: () -> Unit,
) {
    val colors = NostosTheme.colors
    val shape = RoundedCornerShape(percent = 50)
    val removeDescription = stringResource(R.string.notes_topic_remove, topic.name)
    Row(
        modifier =
            Modifier
                .heightIn(min = NostosSizes.touchTarget)
                .clickable(
                    onClickLabel = removeDescription,
                    role = Role.Button,
                    onClick = onRemove,
                ).semantics {
                    role = Role.Button
                    contentDescription = removeDescription
                },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier =
                Modifier
                    .background(colors.surfaceAlt, shape)
                    .border(NostosSpacing.hairline, colors.border, shape)
                    .padding(
                        start = NostosSizes.topicLabelPaddingHorizontal,
                        end = NostosSpacing.xSmall,
                        top = NostosSizes.topicLabelPaddingVertical,
                        bottom = NostosSizes.topicLabelPaddingVertical,
                    ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
        ) {
            if (topic.kind != null) {
                TopicKindDot(kind = topic.kind)
            }
            Text(
                text = topic.name,
                style = NostosType.detailMuted,
                color = colors.muted,
            )
            topic.kind?.takeIf { it.name.isNotBlank() }?.let { kind ->
                Text(
                    text = kind.name,
                    style = NostosType.detailMuted,
                    color = colors.lightText,
                )
            }
            Icon(
                painter = painterResource(R.drawable.ic_close),
                contentDescription = null,
                modifier = Modifier.size(NostosSizes.iconTiny),
                tint = colors.muted,
            )
        }
    }
}
