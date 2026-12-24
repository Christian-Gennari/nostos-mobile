package page.nostos.app.ui.screens.brain

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import page.nostos.app.ui.components.LineDivider
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosChip
import page.nostos.app.ui.components.NostosMultilineField
import page.nostos.app.ui.components.NostosTextAction
import page.nostos.app.ui.components.ScreenTitle
import page.nostos.app.ui.components.rememberNostosHaptics
import page.nostos.app.ui.screens.notes.BrainCoTopic
import page.nostos.app.ui.screens.notes.NoteRow
import page.nostos.app.ui.screens.notes.NotesUiState
import page.nostos.app.ui.screens.notes.TopicKindDot
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.app.ui.theme.topicKindColor
import page.nostos.shared.repository.Annotation
import page.nostos.shared.repository.TopicKind

@Composable
fun BrainKindPill(
    kind: TopicKind?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    if (kind == null) {
        NostosChip(
            label = stringResource(R.string.brain_topic_add_kind),
            selected = false,
            onClick = onClick,
            modifier = modifier,
        )
        return
    }
    val shape = RoundedCornerShape(percent = 50)
    Box(
        modifier =
            modifier
                .heightIn(min = NostosSizes.touchTarget)
                .clickable(role = Role.Button, onClick = onClick)
                .semantics { role = Role.Button },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier =
                Modifier
                    .heightIn(min = NostosSizes.chipHeight)
                    .background(colors.surfaceAlt, shape)
                    .border(NostosSpacing.hairline, colors.border, shape)
                    .padding(
                        horizontal = NostosSizes.chipPaddingHorizontal,
                        vertical = NostosSizes.chipTouchPadding,
                    ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TopicKindDot(kind = kind)
            Spacer(Modifier.size(NostosSpacing.xSmall))
            Text(
                text = kind.name,
                style = NostosType.chipLabel,
                color = colors.muted,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrainKindPickerSheet(
    kinds: List<TopicKind>,
    selectedKindId: String?,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = NostosTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = NostosSizes.sheetCorner, topEnd = NostosSizes.sheetCorner),
        containerColor = colors.surface,
        contentColor = colors.text,
        scrimColor = Color.Black.copy(alpha = if (colors.isLight) 0.32f else 0.54f),
    ) {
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
                text = stringResource(R.string.brain_topic_kind_picker_title),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
                color = colors.text,
            )
            Spacer(Modifier.padding(top = NostosSpacing.small))
            KindPickerRow(
                label = stringResource(R.string.brain_topic_kind_none),
                swatch = topicKindColor(null, colors.isLight),
                selected = selectedKindId == null,
                onClick = { onSelect(null) },
            )
            kinds.forEach { kind ->
                KindPickerRow(
                    label = kind.name,
                    swatch = topicKindColor(kind.colorKey, colors.isLight),
                    selected = selectedKindId == kind.id,
                    onClick = { onSelect(kind.id) },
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
                }.padding(vertical = NostosSpacing.small),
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
) {
    val colors = NostosTheme.colors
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
    LazyColumn(
        modifier =
            modifier
                .fillMaxSize()
                .background(colors.background)
                .imePadding()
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
                BackButton(onClick = onBack)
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
                    BrainSharedFilterChip(
                        label = stringResource(R.string.brain_topic_shared_with, withName),
                        onClick = { onSelectWith(detail.withTopicId.orEmpty()) },
                    )
                }
                Spacer(Modifier.padding(top = NostosSpacing.medium))
                BrainKindPill(
                    kind = detail.kind,
                    onClick = { showKindPicker = true },
                    modifier = Modifier.testTag("brain-topic-kind-pill"),
                )
                if (state.topicSaveError) {
                    Text(
                        text = stringResource(R.string.brain_topic_save_error),
                        modifier = Modifier.padding(top = NostosSpacing.small),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.error,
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
                if (editingWords) {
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
                                    .clickable(
                                        role = Role.Button,
                                        onClick = {
                                            wordsDraft = description
                                            editingWords = true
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
                        NostosTextAction(
                            text = stringResource(R.string.brain_topic_words_edit),
                            onClick = {
                                wordsDraft = description
                                editingWords = true
                            },
                        )
                    } else {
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
                            BrainCoTopicChip(
                                coTopic = coTopic,
                                selected = detail.withTopicId == coTopic.topic.id,
                                onClick = { onSelectWith(coTopic.topic.id) },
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
        item(key = "topic-notes-heading") {
            Text(
                text = stringResource(R.string.brain_topic_notes_heading),
                modifier =
                    Modifier
                        .padding(horizontal = NostosSpacing.screen)
                        .padding(top = NostosSpacing.xLarge)
                        .padding(bottom = NostosSpacing.xSmall)
                        .semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
                color = colors.text,
            )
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
                    )
                }
            }
        }
    }
    if (showKindPicker) {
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

@Composable
private fun BrainSharedFilterChip(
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
        Row(
            modifier =
                Modifier
                    .heightIn(min = NostosSizes.chipHeight)
                    .background(colors.primary, shape)
                    .padding(
                        horizontal = NostosSizes.chipPaddingHorizontal,
                        vertical = NostosSizes.chipTouchPadding,
                    ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "$label ×",
                style = NostosType.chipLabel,
                color = colors.onPrimary,
            )
        }
    }
}

@Composable
private fun BrainCoTopicChip(
    coTopic: BrainCoTopic,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = NostosTheme.colors
    val haptics = rememberNostosHaptics()
    val shape = RoundedCornerShape(percent = 50)
    val background = if (selected) colors.primary else colors.surfaceAlt
    val content = if (selected) colors.onPrimary else colors.muted
    val state = stringResource(if (selected) R.string.settings_selected else R.string.state_not_selected)
    val description =
        stringResource(R.string.brain_topic_shared_with, coTopic.topic.name)
    Box(
        modifier =
            Modifier
                .heightIn(min = NostosSizes.touchTarget)
                .clickable(
                    onClickLabel = description,
                    role = Role.Button,
                    onClick = {
                        haptics.tapSelection()
                        onClick()
                    },
                ).semantics {
                    role = Role.Button
                    this.selected = selected
                    stateDescription = state
                    contentDescription = description
                },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier =
                Modifier
                    .heightIn(min = NostosSizes.chipHeight)
                    .background(background, shape)
                    .border(NostosSpacing.hairline, if (selected) background else colors.border, shape)
                    .padding(
                        horizontal = NostosSizes.chipPaddingHorizontal,
                        vertical = NostosSizes.chipTouchPadding,
                    ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
        ) {
            if (coTopic.topic.kind != null) {
                TopicKindDot(kind = coTopic.topic.kind)
            }
            Text(
                text = if (selected) "${coTopic.topic.name} ×" else coTopic.topic.name,
                style = NostosType.chipLabel,
                color = content,
            )
        }
    }
}

private val PARAGRAPH_BREAK = Regex("\\n\\s*\\n")
