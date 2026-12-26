package page.nostos.app.ui.screens.notes

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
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
import page.nostos.app.ui.components.BackButton
import page.nostos.app.ui.components.HelpNotice
import page.nostos.app.ui.components.LineDivider
import page.nostos.app.ui.components.NostosActionPair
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
import page.nostos.app.ui.components.TopicLabel
import page.nostos.app.ui.components.TopicLinkedText
import page.nostos.app.ui.components.TopicPickerItem
import page.nostos.app.ui.components.TopicPickerSheet
import page.nostos.app.ui.components.adaptiveContentMaxWidth
import page.nostos.app.ui.components.highlightPen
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

internal fun NotesUiState.topicPickerItems(): List<TopicPickerItem> =
    allTopics.map { summary ->
        TopicPickerItem(summary.topic.id, summary.topic.name, summary.kind)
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
    var menuOpen by remember { mutableStateOf(false) }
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
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.notes_detail_title),
                    modifier = Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall,
                    color = colors.text,
                )
                Box {
                    NostosTopBarIconButton(
                        painter = painterResource(R.drawable.ic_more_vertical),
                        contentDescription = stringResource(R.string.notes_more_actions),
                        onClick = { menuOpen = true },
                        modifier = Modifier.testTag("note-detail-menu"),
                        inset = NostosSizes.topBarOverflowInset,
                    )
                    NoteMenu(
                        expanded = menuOpen,
                        onDismiss = { menuOpen = false },
                        annotation = annotation,
                        keepTag = "note-keep-in-document",
                        onEdit = null,
                        onSelect = null,
                        onDelete = onDelete,
                    )
                }
            }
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
            NostosActionPair(
                first = {
                    NostosButton(
                        text = stringResource(R.string.notes_detail_open_in_book),
                        onClick = { onOpenNote(annotation.bookId, annotation.id) },
                    )
                },
                second = {
                    NostosButton(
                        text = stringResource(R.string.notes_edit_action),
                        onClick = onEdit,
                        style = NostosButtonStyle.Outline,
                    )
                },
            )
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
        Text(
            text = stringResource(R.string.notes_related_title),
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleMedium,
            color = colors.text,
        )
        if (sharedTopics.isNotEmpty()) {
            Text(
                text = stringResource(R.string.notes_related_sharing, sharedTopics.joinToString(", ")),
                modifier = Modifier.padding(top = NostosSpacing.xSmall),
                style = NostosType.detailMuted,
                color = colors.lightText,
            )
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
        Row(
            modifier = Modifier.fillMaxWidth(),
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
    val configuration = LocalConfiguration.current
    val locale = configuration.locales[0]
    val date = remember(note.createdAtMillis, locale) { formatConnectionDate(note.createdAtMillis, locale) }
    val bookTitle = note.bookTitle.ifBlank { stringResource(R.string.notes_unknown_book) }
    val excerpt = note.excerpt.ifBlank { stringResource(R.string.notes_related_empty) }
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = NostosSizes.touchTarget)
                .clickable(role = Role.Button, onClick = onOpen)
                .padding(vertical = NostosSpacing.medium)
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
    LineDivider()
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
    val annotation = entry.annotation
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
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
                        verticalAlignment = Alignment.CenterVertically,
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
                                modifier = Modifier.padding(vertical = NostosSpacing.small),
                                style = NostosType.detailMuted,
                                color = colors.lightText,
                            )
                        }
                    }
                }
            }
            if (!selectionMode) {
                Box {
                    NostosTopBarIconButton(
                        painter = painterResource(R.drawable.ic_more_vertical),
                        contentDescription = stringResource(R.string.notes_more_actions),
                        onClick = { menuOpen = true },
                        tint = colors.muted,
                        inset = NostosSizes.topBarOverflowInset,
                    )
                    NoteMenu(
                        expanded = menuOpen,
                        onDismiss = { menuOpen = false },
                        annotation = annotation,
                        keepTag = "note-keep-in-document-${annotation.id}",
                        onEdit = onEdit,
                        onSelect = onStartSelecting,
                        onDelete = onDelete,
                    )
                }
            }
        }
        LineDivider(modifier = Modifier.padding(top = NostosSpacing.medium))
    }
}

/** Everything that can be done with one note, in one place. */
@Composable
private fun NoteMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    annotation: Annotation,
    keepTag: String,
    onEdit: (() -> Unit)?,
    onSelect: (() -> Unit)?,
    onDelete: (() -> Unit)?,
) {
    val context = LocalContext.current
    val haptics = rememberNostosHaptics()
    val documentActions = LocalDocumentActions.current
    val choose: (() -> Unit) -> () -> Unit = { action ->
        {
            onDismiss()
            action()
        }
    }
    NostosMenu(expanded = expanded, onDismissRequest = onDismiss) {
        if (onEdit != null) {
            NostosMenuItem(text = stringResource(R.string.notes_edit_action), onClick = choose(onEdit))
        }
        documentActions.onKeepNotes?.let { keep ->
            NostosMenuItem(
                text = stringResource(R.string.documents_keep_action),
                onClick = choose { keep(listOf(annotation.id)) },
                modifier = Modifier.testTag(keepTag),
            )
        }
        NostosMenuItem(
            text = stringResource(R.string.notes_copy),
            onClick = choose { copyNoteText(context, annotation) },
        )
        NostosMenuItem(
            text = stringResource(R.string.notes_share),
            onClick = choose { shareNoteText(context, annotation) },
        )
        if (onSelect != null) {
            NostosMenuItem(text = stringResource(R.string.notes_select_action), onClick = choose(onSelect))
        }
        if (onDelete != null) {
            NostosMenuItem(
                text = stringResource(R.string.notes_delete_action),
                onClick =
                    choose {
                        haptics.confirmAction()
                        onDelete()
                    },
                danger = true,
            )
        }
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
