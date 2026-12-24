package page.nostos.app.ui.screens.brain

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import page.nostos.app.R
import page.nostos.app.ui.components.BackButton
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosChip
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
    Box(
        modifier = modifier.fillMaxSize().background(colors.background).testTag("brain-sort-screen"),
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BackButton(onClick = onExit)
                Spacer(Modifier.weight(1f))
                ProgressLabel(triage = triage)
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
                    color = colors.muted,
                )
            }
            Spacer(Modifier.padding(top = NostosSpacing.large))
            Text(
                text = stringResource(R.string.brain_place_topics),
                style = NostosType.detailMuted,
                color = colors.lightText,
            )
            val needle = addQuery.trim().lowercase()
            val filtered =
                if (needle.isEmpty()) {
                    triage.topics
                } else {
                    triage.topics.filter { it.name.lowercase().contains(needle) }
                }
            val exactExists =
                triage.topics.any { topicNameKey(it.name) == topicNameKey(addQuery) } ||
                    state.allTopics.any { topicNameKey(it.topic.name) == topicNameKey(addQuery) }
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
            } else if (needle.isNotEmpty() && exactExists) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth().padding(top = NostosSpacing.small),
                    horizontalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
                ) {
                    val match = triage.topics.firstOrNull { topicNameKey(it.name) == topicNameKey(addQuery) }
                    if (match != null) {
                        SortTopicChip(
                            topic = match,
                            selected = match.id in triage.selectedTopicIds,
                            onClick = { onToggleTopic(match.id) },
                        )
                    }
                }
            }
            if (needle.isNotEmpty() && !exactExists) {
                Spacer(Modifier.padding(top = NostosSpacing.small))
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
            Spacer(Modifier.padding(top = NostosSpacing.medium))
            NostosTextField(
                value = addQuery,
                onValueChange = { addQuery = it },
                label = stringResource(R.string.brain_sort_add_topic_label),
                placeholder = stringResource(R.string.brain_sort_add_topic_placeholder),
                modifier = Modifier.testTag("brain-sort-topic-field"),
            )
            Spacer(Modifier.padding(top = NostosSpacing.large))
            NostosButton(
                text = stringResource(R.string.brain_sort_save_next),
                onClick = onSaveAndNext,
                modifier = Modifier.testTag("brain-sort-save-next"),
            )
            Spacer(Modifier.padding(top = NostosSpacing.small))
            NostosButton(
                text = stringResource(R.string.brain_sort_skip),
                onClick = onSkip,
                style = NostosButtonStyle.Outline,
            )
            Spacer(Modifier.padding(top = NostosSpacing.small))
            NostosButton(
                text = stringResource(R.string.brain_sort_previous),
                onClick = onPrevious,
                enabled = triage.index > 0,
                style = NostosButtonStyle.Outline,
            )
            Spacer(Modifier.padding(top = NostosSpacing.small))
            NostosButton(
                text = stringResource(R.string.brain_sort_done),
                onClick = onExit,
                style = NostosButtonStyle.Quiet,
            )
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
