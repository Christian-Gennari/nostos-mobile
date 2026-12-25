package page.nostos.app.ui.screens.brain

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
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
import page.nostos.app.R
import page.nostos.app.ui.components.BackButton
import page.nostos.app.ui.components.EmptyState
import page.nostos.app.ui.components.HelpNotice
import page.nostos.app.ui.components.LineDivider
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosChip
import page.nostos.app.ui.components.NostosMultilineField
import page.nostos.app.ui.components.NostosSheet
import page.nostos.app.ui.components.NostosTextAction
import page.nostos.app.ui.components.ScreenTitle
import page.nostos.app.ui.components.rememberNostosHaptics
import page.nostos.app.ui.screens.documents.LocalDocumentActions
import page.nostos.app.ui.screens.notes.NoteRow
import page.nostos.app.ui.screens.notes.NoteSelectionActions
import page.nostos.app.ui.screens.notes.NoteSelectionBar
import page.nostos.app.ui.screens.notes.NotesUiState
import page.nostos.app.ui.screens.notes.topicPickerItems
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.app.ui.theme.topicKindColor
import page.nostos.shared.repository.Annotation
import page.nostos.shared.repository.Topic
import page.nostos.shared.repository.TopicKind

@Composable
fun BrainKindPill(
    kind: TopicKind?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    if (!enabled) {
        if (kind != null) {
            BrainKindTag(kind = kind, modifier = modifier)
        }
        return
    }
    val swatch = if (kind != null) topicKindColor(kind.colorKey) else null
    NostosChip(
        label = kind?.name ?: stringResource(R.string.brain_topic_add_kind),
        selected = false,
        onClick = onClick,
        modifier = modifier,
        swatchBackground = swatch,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrainKindPickerSheet(
    kinds: List<TopicKind>,
    selectedKindId: String?,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    title: String = stringResource(R.string.brain_topic_kind_picker_title),
    showNone: Boolean = true,
) {
    val colors = NostosTheme.colors
    NostosSheet(onDismissRequest = onDismiss, modifier = modifier) {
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
                text = title,
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
                color = colors.text,
            )
            Spacer(Modifier.padding(top = NostosSpacing.small))
            if (showNone) {
                KindPickerRow(
                    label = stringResource(R.string.brain_topic_kind_none),
                    swatch = topicKindColor(null, colors.isLight),
                    selected = selectedKindId == null,
                    onClick = { onSelect(null) },
                    testTag = "brain-kind-option-none",
                )
            }
            kinds.forEach { kind ->
                KindPickerRow(
                    label = kind.name,
                    swatch = topicKindColor(kind.colorKey, colors.isLight),
                    selected = selectedKindId == kind.id,
                    onClick = { onSelect(kind.id) },
                    testTag = "brain-kind-option-${kind.id}",
                )
            }
        }
    }
}

@Composable
private fun KindPickerRow(
    label: String,
    swatch: Color,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
) {
    val colors = NostosTheme.colors
    val state = stringResource(if (selected) R.string.settings_selected else R.string.state_not_selected)
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = NostosSizes.touchTarget)
                .clickable(role = Role.Button, onClick = onClick)
                .semantics {
                    role = Role.Button
                    this.selected = selected
                    stateDescription = state
                }.testTag(testTag)
                .padding(vertical = NostosSpacing.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier =
                Modifier
                    .size(NostosSizes.iconTiny)
                    .background(swatch, RoundedCornerShape(percent = 50)),
        )
        Spacer(Modifier.size(NostosSpacing.medium))
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
            color = colors.text,
        )
        if (selected) {
            Icon(
                painter = painterResource(R.drawable.ic_check),
                contentDescription = null,
                modifier = Modifier.size(NostosSizes.iconSmall),
                tint = colors.text,
            )
        }
    }
    LineDivider()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BrainTopicDetailView(
    state: NotesUiState,
    onBack: () -> Unit,
    onSaveDescription: (String, String) -> Unit,
    onSetKind: (String, String?) -> Unit,
    onSelectWith: (String) -> Unit,
    onShowOnMap: (String) -> Unit,
    onOpenNote: (String, String) -> Unit,
    onOpenTopic: (String) -> Unit,
    onEditNote: (String) -> Unit,
    onDeleteNote: (String) -> Unit,
    onPlayClip: (Annotation) -> Unit,
    modifier: Modifier = Modifier,
    selection: NoteSelectionActions = NoteSelectionActions(),
    onRenameTopic: (Topic) -> Unit = {},
    onMergeTopic: (Topic) -> Unit = {},
    onDeleteTopic: (Topic) -> Unit = {},
) {
    val colors = NostosTheme.colors
    val haptics = rememberNostosHaptics()
    val detail = state.topicDetail
    BackHandler(onBack = onBack)
    if (detail == null) {
        Box(
            modifier = modifier.fillMaxSize().background(colors.background),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = NostosSpacing.screen)
                        .padding(top = NostosSpacing.small),
            ) {
                BackButton(onClick = onBack)
                EmptyState(
                    title = stringResource(R.string.brain_topic_not_found_title),
                    body = stringResource(R.string.brain_topic_not_found_body),
                )
            }
        }
        return
    }
    var showKindPicker by remember { mutableStateOf(false) }
    var editingWords by rememberSaveable(detail.topic.id) { mutableStateOf(false) }
    var wordsDraft by rememberSaveable(detail.topic.id) { mutableStateOf("") }
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(colors.background)
                .imePadding(),
    ) {
        LazyColumn(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag("brain-topic-detail"),
            contentPadding =
                PaddingValues(bottom = NostosSpacing.xScreen),
        ) {
            item(key = "topic-top") {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = NostosSpacing.screen)
                            .padding(top = NostosSpacing.small),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BackButton(onClick = onBack)
                        Spacer(Modifier.weight(1f))
                        BrainTopicMenuButton(
                            canWriteTopics = state.canWriteTopics,
                            tagPrefix = "brain-topic-menu",
                            onRename = { onRenameTopic(detail.topic) },
                            onMerge = { onMergeTopic(detail.topic) },
                            onKind = { showKindPicker = true },
                            onShowOnMap = { onShowOnMap(detail.topic.id) },
                            onDelete = { onDeleteTopic(detail.topic) },
                        )
                    }
                    ScreenTitle(text = detail.topic.name)
                    Spacer(Modifier.padding(top = NostosSpacing.small))
                    val notesCountLabel =
                        if (detail.withTopicId != null) {
                            pluralStringResource(
                                R.plurals.brain_topic_notes_narrowed,
                                detail.noteCount,
                                detail.narrowedCount,
                                detail.noteCount,
                            )
                        } else {
                            pluralStringResource(R.plurals.brain_topic_notes_count, detail.noteCount, detail.noteCount)
                        }
                    val booksCountLabel =
                        pluralStringResource(R.plurals.brain_topic_books_count, detail.bookCount, detail.bookCount)
                    Text(
                        text = stringResource(R.string.book_meta_join, notesCountLabel, booksCountLabel),
                        style = NostosType.detailMuted,
                        color = colors.lightText,
                    )
                    detail.withTopicName?.let { withName ->
                        Spacer(Modifier.padding(top = NostosSpacing.small))
                        NostosChip(
                            label = stringResource(R.string.brain_topic_shared_with, withName),
                            selected = true,
                            onClick = { onSelectWith(detail.withTopicId.orEmpty()) },
                            removable = true,
                        )
                    }
                    Spacer(Modifier.padding(top = NostosSpacing.medium))
                    BrainKindPill(
                        kind = detail.kind,
                        onClick = { showKindPicker = true },
                        modifier = Modifier.testTag("brain-topic-kind-pill"),
                        enabled = state.canWriteTopics,
                    )
                    if (state.topicSaveError) {
                        HelpNotice(
                            title = stringResource(R.string.error_local_title),
                            body = stringResource(R.string.brain_topic_save_error),
                            modifier = Modifier.padding(top = NostosSpacing.small),
                            danger = true,
                        )
                    }
                }
            }
            item(key = "topic-words") {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = NostosSpacing.screen)
                            .padding(top = NostosSpacing.large),
                ) {
                    Text(
                        text = stringResource(R.string.brain_topic_words_heading),
                        modifier = Modifier.semantics { heading() },
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.text,
                    )
                    Spacer(Modifier.padding(top = NostosSpacing.small))
                    if (editingWords && state.canWriteTopics) {
                        NostosMultilineField(
                            value = wordsDraft,
                            onValueChange = { wordsDraft = it },
                            label = stringResource(R.string.brain_topic_words_heading),
                            modifier = Modifier.testTag("brain-topic-words-field"),
                        )
                        Spacer(Modifier.padding(top = NostosSpacing.small))
                        Row(horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small)) {
                            Box(modifier = Modifier.weight(1f)) {
                                NostosButton(
                                    text = stringResource(R.string.action_save),
                                    onClick = {
                                        onSaveDescription(detail.topic.id, wordsDraft)
                                        editingWords = false
                                    },
                                    modifier = Modifier.testTag("brain-topic-words-save"),
                                )
                            }
                            Box(modifier = Modifier.weight(1f)) {
                                NostosButton(
                                    text = stringResource(R.string.action_cancel),
                                    onClick = { editingWords = false },
                                    style = NostosButtonStyle.Outline,
                                )
                            }
                        }
                    } else {
                        val description = detail.topic.description?.takeIf { it.isNotBlank() }
                        if (description != null) {
                            Column(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .then(
                                            if (state.canWriteTopics) {
                                                Modifier.clickable(
                                                    role = Role.Button,
                                                    onClick = {
                                                        wordsDraft = description
                                                        editingWords = true
                                                    },
                                                )
                                            } else {
                                                Modifier
                                            },
                                        ),
                                verticalArrangement = Arrangement.spacedBy(NostosSpacing.small),
                            ) {
                                description.split(PARAGRAPH_BREAK).filter { it.isNotBlank() }.forEach { paragraph ->
                                    Text(
                                        text = paragraph.trim(),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = colors.muted,
                                    )
                                }
                            }
                            if (state.canWriteTopics) {
                                NostosTextAction(
                                    text = stringResource(R.string.brain_topic_words_edit),
                                    onClick = {
                                        wordsDraft = description
                                        editingWords = true
                                    },
                                )
                            }
                        } else if (state.canWriteTopics) {
                            NostosTextAction(
                                text = stringResource(R.string.brain_topic_words_add),
                                onClick = {
                                    wordsDraft = ""
                                    editingWords = true
                                },
                                modifier = Modifier.testTag("brain-topic-words-add"),
                            )
                        }
                    }
                }
            }
            item(key = "topic-often-with") {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = NostosSpacing.screen)
                            .padding(top = NostosSpacing.large),
                ) {
                    Text(
                        text = stringResource(R.string.brain_topic_often_with),
                        modifier = Modifier.semantics { heading() },
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.text,
                    )
                    Spacer(Modifier.padding(top = NostosSpacing.small))
                    if (detail.oftenWith.isEmpty()) {
                        Text(
                            text = stringResource(R.string.brain_topic_often_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.muted,
                        )
                    } else {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
                            verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
                            itemVerticalAlignment = Alignment.CenterVertically,
                        ) {
                            detail.oftenWith.forEach { coTopic ->
                                val selected = detail.withTopicId == coTopic.topic.id
                                val kind = coTopic.topic.kind
                                val description =
                                    stringResource(R.string.brain_topic_shared_with, coTopic.topic.name)
                                NostosChip(
                                    label = coTopic.topic.name,
                                    selected = selected,
                                    onClick = {
                                        haptics.tapSelection()
                                        onSelectWith(coTopic.topic.id)
                                    },
                                    modifier = Modifier.semantics { contentDescription = description },
                                    swatchBackground = if (kind != null) topicKindColor(kind.colorKey) else null,
                                    removable = selected,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.padding(top = NostosSpacing.medium))
                    NostosButton(
                        text = stringResource(R.string.brain_topic_show_on_map),
                        onClick = { onShowOnMap(detail.topic.id) },
                        style = NostosButtonStyle.Outline,
                        leadingIcon = painterResource(R.drawable.ic_graph),
                        modifier = Modifier.testTag("brain-topic-show-on-map"),
                    )
                }
            }
            if (detail.usedIn.isNotEmpty()) {
                item(key = "topic-used-in") {
                    val documentActions = LocalDocumentActions.current
                    BrainTopicUsedIn(
                        usage = detail.usedIn,
                        onOpen = { id -> documentActions.onOpenDocument(id) },
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = NostosSpacing.screen)
                                .padding(top = NostosSpacing.xLarge),
                    )
                }
            }
            item(key = "topic-notes-heading") {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = NostosSpacing.screen)
                            .padding(top = NostosSpacing.xLarge)
                            .padding(bottom = NostosSpacing.xSmall),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.brain_topic_notes_heading),
                        modifier = Modifier.weight(1f).semantics { heading() },
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.text,
                    )
                    NostosTextAction(
                        text = stringResource(R.string.notes_select_action),
                        onClick = selection.onToggleSelecting,
                        modifier = Modifier.testTag("brain-topic-select-toggle"),
                    )
                }
            }
            if (detail.notes.isEmpty()) {
                item(key = "topic-notes-empty") {
                    Text(
                        text = stringResource(R.string.brain_topic_no_notes),
                        modifier = Modifier.padding(horizontal = NostosSpacing.screen),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted,
                    )
                }
            } else {
                items(
                    items = detail.notes,
                    key = { entry -> "topic-note-${entry.annotation.id}" },
                ) { entry ->
                    val checked = entry.annotation.id in state.selectedIds
                    Box(modifier = Modifier.padding(horizontal = NostosSpacing.screen)) {
                        NoteRow(
                            entry = entry,
                            topicIdsByName = state.topicIdsByName,
                            selected = false,
                            onOpen = { onOpenNote(entry.annotation.bookId, entry.annotation.id) },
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
        if (state.selecting) {
            NoteSelectionBar(
                count = state.selectedIds.size,
                totalCount =
                    detail.notes
                        .map { it.annotation.id }
                        .distinct()
                        .size,
                topics = state.topicPickerItems(),
                actions = selection,
            )
        }
    }
    if (showKindPicker && state.canWriteTopics) {
        BrainKindPickerSheet(
            kinds = state.topicKinds,
            selectedKindId = detail.kind?.id,
            onSelect = { kindId ->
                onSetKind(detail.topic.id, kindId)
                showKindPicker = false
            },
            onDismiss = { showKindPicker = false },
        )
    }
}

private val PARAGRAPH_BREAK = Regex("\\n\\s*\\n")
