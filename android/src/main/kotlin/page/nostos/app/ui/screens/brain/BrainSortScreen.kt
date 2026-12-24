package page.nostos.app.ui.screens.brain

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import page.nostos.app.R
import page.nostos.app.ui.components.BackButton
import page.nostos.app.ui.components.LineDivider
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosChip
import page.nostos.app.ui.components.NostosTextAction
import page.nostos.app.ui.components.NostosTextField
import page.nostos.app.ui.components.QuoteBlock
import page.nostos.app.ui.components.ScreenTitle
import page.nostos.app.ui.components.TopicLinkedText
import page.nostos.app.ui.components.highlightPen
import page.nostos.app.ui.screens.notes.BrainTriageState
import page.nostos.app.ui.screens.notes.NoteTopic
import page.nostos.app.ui.screens.notes.NotesUiState
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.app.ui.util.topicNameKey

/** Full-screen triage for unsorted notes: one note, one question, quick topic chips. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BrainSortScreen(
    state: NotesUiState,
    onToggleTopic: (String) -> Unit,
    onAddTopic: (String) -> Unit,
    onSaveAndNext: () -> Unit,
    onSkip: () -> Unit,
    onPrevious: () -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val triage = state.triage ?: return
    val colors = NostosTheme.colors
    var addQuery by rememberSaveable { mutableStateOf("") }
    BackHandler(onBack = onExit)

    val allSearchTopics =
        remember(triage.topics, state.allTopics) {
            val seen = mutableSetOf<String>()
            buildList {
                triage.topics.forEach { topic ->
                    if (seen.add(topic.id)) add(topic)
                }
                state.allTopics.forEach { summary ->
                    if (seen.add(summary.topic.id)) {
                        add(NoteTopic(summary.topic.id, summary.topic.name, summary.kind))
                    }
                }
            }
        }
    val needle = addQuery.trim().lowercase()
    val filtered =
        if (needle.isEmpty()) {
            triage.topics
        } else {
            allSearchTopics.filter { it.name.lowercase().contains(needle) }
        }
    val exactMatch =
        if (needle.isEmpty()) {
            null
        } else {
            allSearchTopics.firstOrNull { topicNameKey(it.name) == topicNameKey(addQuery) }
        }
    val submitAddQuery: () -> Unit = {
        val trimmed = addQuery.trim()
        if (trimmed.isNotEmpty()) {
            if (exactMatch != null) {
                if (exactMatch.id !in triage.selectedTopicIds) onToggleTopic(exactMatch.id)
            } else {
                onAddTopic(trimmed)
            }
            addQuery = ""
        }
    }

    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(colors.background)
                .imePadding()
                .testTag("brain-sort-screen"),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier =
                Modifier
                    .widthIn(max = NostosSizes.contentMaxWidth)
                    .fillMaxWidth()
                    .fillMaxSize(),
        ) {
            Column(
                modifier =
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = NostosSpacing.screen)
                        .padding(top = NostosSpacing.small, bottom = NostosSpacing.large),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BackButton(onClick = onExit)
                    Spacer(Modifier.weight(1f))
                    ProgressLabel(triage = triage)
                    NostosTextAction(
                        text = stringResource(R.string.brain_sort_done),
                        onClick = onExit,
                    )
                }
                ScreenTitle(
                    text = stringResource(R.string.brain_sort_title),
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = stringResource(R.string.brain_sort_prompt),
                    modifier = Modifier.padding(top = NostosSpacing.xSmall),
                    style = NostosType.detailMuted,
                    color = colors.muted,
                )
                NotePreview(triage = triage)
                if (triage.failed) {
                    Text(
                        text = stringResource(R.string.brain_sort_failed),
                        modifier = Modifier.padding(top = NostosSpacing.medium),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.error,
                    )
                }
                Spacer(Modifier.height(NostosSpacing.large))
                Text(
                    text = stringResource(R.string.brain_place_topics),
                    style = NostosType.detailMuted,
                    color = colors.lightText,
                )
                if (filtered.isNotEmpty()) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth().padding(top = NostosSpacing.small),
                        horizontalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
                        verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        filtered.forEach { topic ->
                            SortTopicChip(
                                topic = topic,
                                selected = topic.id in triage.selectedTopicIds,
                                onClick = {
                                    onToggleTopic(topic.id)
                                    if (addQuery.isNotBlank()) addQuery = ""
                                },
                            )
                        }
                    }
                }
                if (needle.isNotEmpty() && exactMatch == null) {
                    Spacer(Modifier.height(NostosSpacing.small))
                    NostosChip(
                        label = stringResource(R.string.brain_sort_create_topic, addQuery.trim()),
                        selected = false,
                        onClick = {
                            onAddTopic(addQuery)
                            addQuery = ""
                        },
                        modifier = Modifier.testTag("brain-sort-create-topic"),
                    )
                }
                Spacer(Modifier.height(NostosSpacing.medium))
                NostosTextField(
                    value = addQuery,
                    onValueChange = { addQuery = it },
                    label = stringResource(R.string.brain_sort_add_topic_label),
                    placeholder = stringResource(R.string.brain_sort_add_topic_placeholder),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submitAddQuery() }),
                    modifier = Modifier.testTag("brain-sort-topic-field"),
                )
            }
            LineDivider()
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .background(colors.background)
                        .padding(horizontal = NostosSpacing.screen, vertical = NostosSpacing.medium),
                verticalArrangement = Arrangement.spacedBy(NostosSpacing.small),
            ) {
                NostosButton(
                    text = stringResource(R.string.brain_sort_save_next),
                    onClick = onSaveAndNext,
                    modifier = Modifier.testTag("brain-sort-save-next"),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        NostosButton(
                            text = stringResource(R.string.brain_sort_previous),
                            onClick = onPrevious,
                            enabled = triage.index > 0,
                            style = NostosButtonStyle.Outline,
                        )
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        NostosButton(
                            text = stringResource(R.string.brain_sort_skip),
                            onClick = onSkip,
                            style = NostosButtonStyle.Outline,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProgressLabel(triage: BrainTriageState) {
    val colors = NostosTheme.colors
    Text(
        text =
            stringResource(
                R.string.brain_sort_progress,
                triage.index + 1,
                triage.total,
            ),
        style = NostosType.detailMuted,
        color = colors.lightText,
    )
}

@Composable
private fun NotePreview(triage: BrainTriageState) {
    val colors = NostosTheme.colors
    val entry = triage.note
    Column(modifier = Modifier.fillMaxWidth().padding(top = NostosSpacing.large)) {
        if (entry == null) {
            Text(
                text = stringResource(R.string.notes_unknown_book),
                style = NostosType.detailMuted,
                color = colors.lightText,
            )
            return@Column
        }
        val annotation = entry.annotation
        entry.bookTitle?.takeIf { it.isNotBlank() }?.let { title ->
            Text(
                text = title,
                style = NostosType.detailMuted,
                color = colors.lightText,
            )
        }
        val quote = annotation.selectedText?.takeIf { it.isNotBlank() }
        if (quote != null) {
            Spacer(Modifier.padding(top = NostosSpacing.medium))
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
                        top = if (quote != null) NostosSpacing.medium else NostosSpacing.medium,
                    ),
                style = MaterialTheme.typography.bodyLarge,
                color = if (quote != null) colors.muted else colors.text,
            )
        }
        val passageTitle = annotation.passageTitle?.takeIf { it.isNotBlank() }
        if (passageTitle != null) {
            Text(
                text = passageTitle,
                modifier = Modifier.padding(top = NostosSpacing.small),
                style = NostosType.detailMuted,
                color = colors.lightText,
            )
        }
    }
}

@Composable
private fun SortTopicChip(
    topic: NoteTopic,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val label =
        if (selected) {
            "${topic.name} ×"
        } else {
            topic.name
        }
    NostosChip(
        label = label,
        selected = selected,
        onClick = onClick,
    )
}
