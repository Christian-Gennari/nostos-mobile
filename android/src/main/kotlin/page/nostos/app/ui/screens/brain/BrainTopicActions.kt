package page.nostos.app.ui.screens.brain

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import page.nostos.app.R
import page.nostos.app.ui.components.HelpNotice
import page.nostos.app.ui.components.LineDivider
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosDialog
import page.nostos.app.ui.components.NostosIconButton
import page.nostos.app.ui.components.NostosMenu
import page.nostos.app.ui.components.NostosMenuItem
import page.nostos.app.ui.components.NostosSheet
import page.nostos.app.ui.components.NostosTextAction
import page.nostos.app.ui.components.NostosTextField
import page.nostos.app.ui.components.NostosTopBarIconButton
import page.nostos.app.ui.components.SearchField
import page.nostos.app.ui.screens.notes.BrainTopicSummary
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.app.ui.theme.topicKindColor
import page.nostos.app.ui.util.topicNameKey
import page.nostos.shared.repository.LibraryWriteFailure
import page.nostos.shared.repository.LibraryWriteKind
import page.nostos.shared.repository.Topic
import page.nostos.shared.repository.TopicKind

/** A quiet read-only kind capsule: colour dot and name, or "No kind". */
@Composable
fun BrainKindTag(
    kind: TopicKind?,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
    ) {
        if (kind != null) {
            Box(
                modifier =
                    Modifier
                        .size(NostosSizes.badgeSize)
                        .background(topicKindColor(kind.colorKey), RoundedCornerShape(percent = 50)),
            )
        }
        Text(
            text = kind?.name ?: stringResource(R.string.brain_topic_kind_none),
            style = NostosType.detailMuted,
            color = if (kind != null) colors.muted else colors.lightText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The topic overflow button and its menu; write items need `topics_write`. */
@Composable
fun BrainTopicMenuButton(
    canWriteTopics: Boolean,
    tagPrefix: String,
    onRename: () -> Unit,
    onMerge: () -> Unit,
    onKind: () -> Unit,
    onShowOnMap: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String = stringResource(R.string.brain_topic_actions),
    onSelectNotes: (() -> Unit)? = null,
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        NostosTopBarIconButton(
            painter = painterResource(R.drawable.ic_more_vertical),
            contentDescription = contentDescription,
            onClick = { expanded = true },
            modifier = Modifier.testTag("$tagPrefix-button"),
            inset = NostosSizes.topBarOverflowInset,
        )
        BrainTopicMenu(
            expanded = expanded,
            onDismiss = { expanded = false },
            canWriteTopics = canWriteTopics,
            tagPrefix = tagPrefix,
            onRename = onRename,
            onMerge = onMerge,
            onKind = onKind,
            onShowOnMap = onShowOnMap,
            onDelete = onDelete,
            onSelectNotes = onSelectNotes,
        )
    }
}

/** What can be done with a topic; the list opens it with a long press. */
@Composable
internal fun BrainTopicMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    canWriteTopics: Boolean,
    tagPrefix: String,
    onRename: () -> Unit,
    onMerge: () -> Unit,
    onKind: () -> Unit,
    onShowOnMap: () -> Unit,
    onDelete: () -> Unit,
    onSelectNotes: (() -> Unit)? = null,
) {
    NostosMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
    ) {
        if (canWriteTopics) {
            NostosMenuItem(
                text = stringResource(R.string.brain_topic_action_rename),
                painter = painterResource(R.drawable.ic_pencil_simple),
                onClick = {
                    onDismiss()
                    onRename()
                },
                modifier = Modifier.testTag("$tagPrefix-rename"),
            )
            NostosMenuItem(
                text = stringResource(R.string.brain_topic_action_merge),
                painter = painterResource(R.drawable.ic_git_merge),
                onClick = {
                    onDismiss()
                    onMerge()
                },
                modifier = Modifier.testTag("$tagPrefix-merge"),
            )
            NostosMenuItem(
                text = stringResource(R.string.brain_topic_action_kind),
                painter = painterResource(R.drawable.ic_kinds),
                onClick = {
                    onDismiss()
                    onKind()
                },
                modifier = Modifier.testTag("$tagPrefix-kind"),
            )
        }
        NostosMenuItem(
            text = stringResource(R.string.brain_topic_show_on_map),
            painter = painterResource(R.drawable.ic_graph),
            onClick = {
                onDismiss()
                onShowOnMap()
            },
            modifier = Modifier.testTag("$tagPrefix-map"),
        )
        if (onSelectNotes != null) {
            NostosMenuItem(
                text = stringResource(R.string.notes_select_notes),
                painter = painterResource(R.drawable.ic_check_square),
                onClick = {
                    onDismiss()
                    onSelectNotes()
                },
                modifier = Modifier.testTag("brain-topic-select-toggle"),
            )
        }
        if (canWriteTopics) {
            NostosMenuItem(
                text = stringResource(R.string.brain_topic_action_delete),
                painter = painterResource(R.drawable.ic_trash),
                danger = true,
                onClick = {
                    onDismiss()
                    onDelete()
                },
                modifier = Modifier.testTag("$tagPrefix-delete"),
            )
        }
    }
}

internal data class BrainRenameDialogState(
    val topic: Topic,
    val name: String,
    val errorRes: Int? = null,
)

internal data class BrainMergePickerState(
    val source: Topic,
    val sourceNoteCount: Int = 0,
    val query: String = "",
    val targetId: String? = null,
)

internal data class BrainMergeConfirmState(
    val source: Topic,
    val target: Topic,
    val sourceNoteCount: Int,
    val fromRename: Boolean = false,
    val renameDraft: String = "",
)

internal data class BrainDeleteDialogState(
    val topic: Topic,
)

/** The server's topic name rule, checked before a rename is queued. */
internal fun isValidTopicNameInput(name: String): Boolean {
    val text = name.trim()
    return text.length in 1..200 &&
        !text.contains("[[") &&
        !text.contains("]]") &&
        !text.startsWith("[") &&
        !text.endsWith("]") &&
        !text.contains('|') &&
        !text.contains('\n') &&
        !text.contains('\r')
}

internal data class MergeCandidate(
    val summary: BrainTopicSummary,
    val rank: Int,
    val key: String,
)

/** Topics another topic can merge into, ranked like the web picker. */
internal fun mergeCandidates(
    topics: List<BrainTopicSummary>,
    sourceId: String,
    query: String,
): List<BrainTopicSummary> {
    val needle = topicNameKey(query)
    val ranked =
        topics.mapNotNull { summary ->
            if (summary.topic.id == sourceId) return@mapNotNull null
            val key = topicNameKey(summary.topic.name)
            val rank =
                when {
                    needle.isEmpty() -> 1
                    key == needle -> 0
                    key.startsWith(needle) -> 1
                    key.contains(needle) -> 2
                    else -> return@mapNotNull null
                }
            MergeCandidate(summary, rank, key)
        }
    return ranked
        .sortedWith(
            compareBy<MergeCandidate> { it.rank }
                .thenByDescending { it.summary.noteCount }
                .thenBy { it.key },
        ).map { it.summary }
}

@Composable
internal fun BrainRenameTopicDialog(
    state: BrainRenameDialogState,
    onNameChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val error = state.errorRes?.let { stringResource(it) }
    NostosDialog(
        title = stringResource(R.string.brain_topic_rename_title),
        body = "",
        confirmText = stringResource(R.string.brain_topic_rename_confirm),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        modifier = Modifier.testTag("brain-topic-rename-dialog"),
    ) {
        NostosTextField(
            value = state.name,
            onValueChange = onNameChange,
            label = stringResource(R.string.brain_topic_rename_label),
            isError = error != null,
            supportingText = error,
            modifier = Modifier.testTag("brain-topic-rename-field"),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BrainMergePickerSheet(
    state: BrainMergePickerState,
    topics: List<BrainTopicSummary>,
    onQueryChange: (String) -> Unit,
    onSelect: (String) -> Unit,
    onContinue: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = NostosTheme.colors
    val candidates = remember(topics, state.source.id, state.query) { mergeCandidates(topics, state.source.id, state.query) }
    NostosSheet(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("brain-topic-merge-picker"),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = NostosSpacing.screen)
                    .padding(bottom = NostosSpacing.large),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.brain_topic_merge_picker_title, state.source.name),
                    modifier = Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.text,
                )
                NostosIconButton(
                    painter = painterResource(R.drawable.ic_close),
                    contentDescription = stringResource(R.string.topic_picker_close),
                    onClick = onDismiss,
                    tint = colors.muted,
                )
            }
            Spacer(Modifier.padding(top = NostosSpacing.small))
            SearchField(
                value = state.query,
                onValueChange = onQueryChange,
                placeholder = stringResource(R.string.brain_topic_merge_search_placeholder),
                modifier = Modifier.testTag("brain-topic-merge-search"),
            )
            Spacer(Modifier.padding(top = NostosSpacing.small))
            LazyColumn(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = NostosSizes.sheetListMaxHeight)
                        .testTag("brain-topic-merge-list"),
            ) {
                if (candidates.isEmpty()) {
                    item(key = "merge-empty") {
                        Text(
                            text =
                                stringResource(
                                    if (state.query.isBlank()) {
                                        R.string.brain_topic_merge_empty
                                    } else {
                                        R.string.brain_topic_merge_no_match
                                    },
                                ),
                            modifier = Modifier.padding(vertical = NostosSpacing.medium),
                            style = NostosType.detailMuted,
                            color = colors.muted,
                        )
                    }
                } else {
                    items(
                        items = candidates,
                        key = { candidate -> candidate.topic.id },
                    ) { candidate ->
                        val selected = state.targetId == candidate.topic.id
                        val stateText =
                            stringResource(if (selected) R.string.settings_selected else R.string.state_not_selected)
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = NostosSizes.touchTarget)
                                    .selectable(
                                        selected = selected,
                                        role = Role.RadioButton,
                                        onClick = { onSelect(candidate.topic.id) },
                                    ).semantics { stateDescription = stateText }
                                    .padding(vertical = NostosSpacing.small)
                                    .testTag("brain-topic-merge-option-${candidate.topic.id}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
                        ) {
                            Text(
                                text = candidate.topic.name,
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.text,
                            )
                            if (candidate.kind != null) {
                                BrainKindTag(kind = candidate.kind)
                            }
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
                }
            }
            Spacer(Modifier.padding(top = NostosSpacing.small))
            NostosButton(
                text = stringResource(R.string.brain_topic_merge_continue),
                onClick = onContinue,
                enabled = state.targetId != null,
                modifier = Modifier.testTag("brain-topic-merge-continue"),
            )
        }
    }
}

@Composable
internal fun BrainMergeConfirmDialog(
    state: BrainMergeConfirmState,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    NostosDialog(
        title = stringResource(R.string.brain_topic_merge_confirm_title, state.source.name, state.target.name),
        body =
            pluralStringResource(
                R.plurals.brain_topic_merge_confirm_body,
                state.sourceNoteCount,
                state.sourceNoteCount,
                state.target.name,
                state.source.name,
                state.target.name,
            ),
        confirmText = stringResource(R.string.brain_topic_merge_confirm),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        modifier = Modifier.testTag("brain-topic-merge-confirm-dialog"),
    )
}

@Composable
internal fun BrainDeleteTopicDialog(
    state: BrainDeleteDialogState,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    NostosDialog(
        title = stringResource(R.string.brain_topic_delete_title, state.topic.name),
        body = stringResource(R.string.brain_topic_delete_body, state.topic.name),
        confirmText = stringResource(R.string.brain_topic_delete_confirm),
        danger = true,
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        modifier = Modifier.testTag("brain-topic-delete-dialog"),
    )
}

/** Refused queued topic and kind writes: the server's message, with a dismiss action. */
@Composable
fun BrainWriteFailureNotice(
    failures: List<LibraryWriteFailure>,
    onDismiss: (LibraryWriteKind, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(NostosSpacing.small),
    ) {
        failures.forEach { failure ->
            val key = "${failure.kind.wire}-${failure.entityId}"
            HelpNotice(
                title = stringResource(R.string.brain_write_failure_title),
                body = failure.message?.takeIf { it.isNotBlank() } ?: stringResource(R.string.brain_write_failure_body),
                danger = true,
                modifier = Modifier.testTag("brain-write-failure-$key"),
                actions = {
                    NostosTextAction(
                        text = stringResource(R.string.action_dismiss),
                        onClick = { onDismiss(failure.kind, failure.entityId) },
                        modifier = Modifier.testTag("brain-write-failure-dismiss-$key"),
                    )
                },
            )
        }
    }
}
