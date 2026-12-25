package page.nostos.app.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import page.nostos.app.R
import page.nostos.app.ui.components.HelpNotice
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosChip
import page.nostos.app.ui.components.NostosIconButton
import page.nostos.app.ui.components.NostosMultilineField
import page.nostos.app.ui.components.NostosSheet
import page.nostos.app.ui.components.NostosTextAction
import page.nostos.app.ui.components.NostosTextField
import page.nostos.app.ui.components.QuoteBlock
import page.nostos.app.ui.components.highlightPen
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.shared.repository.Topic

/** The pill that keeps one marked end visible until the passage is finished or cancelled. */
@Composable
fun PassageMarkPill(
    mark: PassageMark,
    onGoToMark: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    val shape = RoundedCornerShape(NostosSizes.surfaceCorner)
    Row(
        modifier =
            modifier
                .widthIn(max = NostosSizes.contentMaxWidth)
                .fillMaxWidth()
                .background(colors.surface, shape)
                .border(NostosSpacing.hairline, colors.border, shape)
                .padding(horizontal = NostosSpacing.medium, vertical = NostosSpacing.xSmall),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.reader_passage_started),
                style = MaterialTheme.typography.titleSmall,
                color = colors.text,
            )
            Text(
                text = stringResource(R.string.reader_passage_hint),
                style = NostosType.detailMuted,
                color = colors.muted,
            )
            if (mark.excerpt.isNotBlank()) {
                Text(
                    text = passageExcerpt(mark.excerpt, 80),
                    style = NostosType.detailMuted,
                    color = colors.lightText,
                    maxLines = 2,
                )
            }
        }
        NostosTextAction(
            text = stringResource(R.string.reader_passage_go_to_mark),
            onClick = onGoToMark,
        )
        NostosIconButton(
            painter = painterResource(R.drawable.ic_close),
            contentDescription = stringResource(R.string.reader_passage_cancel),
            onClick = onCancel,
            tint = colors.muted,
        )
    }
}

/** Names the passage between two marks and saves it as one Passage annotation. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PassageDraftSheet(
    draft: PassageDraftState,
    topics: List<Topic>,
    penColour: String,
    onTitleChange: (String) -> Unit,
    onNoteChange: (String) -> Unit,
    onToggleTopic: (String) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = NostosTheme.colors
    var noteValue by remember(draft.start, draft.end) {
        mutableStateOf(TextFieldValue(draft.note, TextRange(draft.note.length)))
    }
    LaunchedEffect(draft.note) {
        if (noteValue.text != draft.note) {
            noteValue = TextFieldValue(draft.note, TextRange(draft.note.length))
        }
    }
    NostosSheet(onDismissRequest = onDismiss) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = NostosSpacing.screen)
                    .padding(bottom = NostosSpacing.xScreen),
            verticalArrangement = Arrangement.spacedBy(NostosSpacing.medium),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.reader_passage_sheet_title),
                    modifier = Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall,
                    color = colors.text,
                )
                NostosTextAction(
                    text = stringResource(R.string.reader_close),
                    onClick = onDismiss,
                    enabled = !draft.saving,
                )
            }
            if (draft.opening.isNotBlank()) {
                QuoteBlock(
                    text =
                        if (draft.closing.isNotBlank() && draft.closing != draft.opening) {
                            draft.opening + "\n…\n" + draft.closing
                        } else {
                            draft.opening
                        },
                    style = MaterialTheme.typography.titleLarge,
                    pen = highlightPen(penColour),
                )
            }
            NostosTextField(
                value = draft.title,
                onValueChange = onTitleChange,
                label = stringResource(R.string.reader_passage_title_label),
                modifier = Modifier.fillMaxWidth(),
                enabled = !draft.saving,
            )
            NostosMultilineField(
                value = noteValue,
                onValueChange = { value ->
                    noteValue = value
                    onNoteChange(value.text)
                },
                label = stringResource(R.string.reader_passage_note_label),
                placeholder = stringResource(R.string.reader_passage_note_placeholder),
                modifier = Modifier.fillMaxWidth().heightIn(min = NostosSizes.noteEditorMinHeight),
                enabled = !draft.saving,
            )
            if (topics.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall)) {
                    Text(
                        text = stringResource(R.string.reader_passage_topics),
                        style = NostosType.detailMuted,
                        color = colors.muted,
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
                        verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
                    ) {
                        topics.take(12).forEach { topic ->
                            NostosChip(
                                label = topic.name,
                                selected = topic.id in draft.selectedTopicIds,
                                onClick = { onToggleTopic(topic.id) },
                            )
                        }
                    }
                }
            }
            if (draft.failed) {
                HelpNotice(
                    title = stringResource(R.string.reader_passage_save_failed),
                    danger = true,
                )
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
                verticalArrangement = Arrangement.spacedBy(NostosSpacing.small),
            ) {
                NostosButton(
                    text = stringResource(R.string.action_cancel),
                    onClick = onDismiss,
                    enabled = !draft.saving,
                    style = NostosButtonStyle.Outline,
                )
                NostosButton(
                    text =
                        stringResource(
                            if (draft.saving) R.string.pdf_saving else R.string.reader_passage_save,
                        ),
                    onClick = onSave,
                    enabled = !draft.saving && draft.title.isNotBlank(),
                )
            }
        }
    }
}
