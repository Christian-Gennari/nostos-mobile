package page.nostos.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import page.nostos.app.R
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.app.ui.util.topicNameKey
import page.nostos.shared.repository.TopicKind

/** One topic the picker can offer. */
data class TopicPickerItem(
    val id: String,
    val name: String,
    val kind: TopicKind? = null,
)

/**
 * The shared topic picker used by note editing and the selection bar: a
 * searchable list with a "Create <name>" row for a name no topic has yet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TopicPickerSheet(
    topics: List<TopicPickerItem>,
    title: String,
    onChoose: (String) -> Unit,
    onCreate: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    excludeNames: Set<String> = emptySet(),
) {
    val colors = NostosTheme.colors
    var query by rememberSaveable { mutableStateOf("") }
    val excluded = remember(excludeNames) { excludeNames.mapTo(mutableSetOf(), ::topicNameKey) }
    val ranked = remember(topics, excluded) { rankTopicItems(topics, excluded) }
    val needle = topicNameKey(query)
    val matches =
        remember(ranked, needle) {
            if (needle.isEmpty()) {
                ranked
            } else {
                ranked
                    .filter { topic ->
                        val key = topicNameKey(topic.name)
                        key.startsWith(needle) || key.contains(needle)
                    }.sortedWith(
                        compareBy<TopicPickerItem> { topic ->
                            val key = topicNameKey(topic.name)
                            when {
                                key == needle -> 0
                                key.startsWith(needle) -> 1
                                else -> 2
                            }
                        }.thenBy { topicNameKey(it.name) },
                    )
            }
        }
    val createName = newTopicName(topics, query, excluded)
    NostosSheet(onDismissRequest = onDismiss, modifier = modifier) {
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
                    text = title,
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
                value = query,
                onValueChange = { query = it },
                placeholder = stringResource(R.string.topic_picker_placeholder),
                modifier = Modifier.testTag("topic-picker-search"),
            )
            Spacer(Modifier.padding(top = NostosSpacing.small))
            LazyColumn(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = NostosSizes.sheetListMaxHeight)
                        .testTag("topic-picker-list"),
            ) {
                if (matches.isEmpty() && createName == null) {
                    item(key = "empty") {
                        Text(
                            text =
                                stringResource(
                                    if (query.isBlank()) R.string.topic_picker_empty else R.string.topic_picker_no_match,
                                ),
                            modifier = Modifier.padding(vertical = NostosSpacing.medium),
                            style = NostosType.detailMuted,
                            color = colors.muted,
                        )
                    }
                } else {
                    items(
                        items = matches,
                        key = { topic -> topic.id },
                    ) { topic ->
                        TopicPickerRow(
                            label = topic.name,
                            accent = false,
                            onClick = { onChoose(topic.id) },
                            modifier = Modifier.testTag("topic-picker-option-${topic.id}"),
                        )
                        LineDivider()
                    }
                    if (createName != null) {
                        item(key = "create") {
                            TopicPickerRow(
                                label = stringResource(R.string.topic_picker_create, createName),
                                accent = true,
                                onClick = { onCreate(createName) },
                                modifier = Modifier.testTag("topic-picker-create"),
                            )
                            LineDivider()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TopicPickerRow(
    label: String,
    accent: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = NostosSizes.touchTarget)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(vertical = NostosSpacing.small),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (accent) colors.accent else colors.text,
        )
    }
}

private fun rankTopicItems(
    topics: List<TopicPickerItem>,
    excluded: Set<String>,
): List<TopicPickerItem> =
    topics
        .filterNot { topicNameKey(it.name) in excluded }
        .distinctBy { it.id }
        .sortedWith(compareBy<TopicPickerItem> { topicNameKey(it.name) })

private fun newTopicName(
    topics: List<TopicPickerItem>,
    query: String,
    excluded: Set<String>,
): String? {
    val name = query.trim().replace(Regex("\\s+"), " ")
    if (!isValidPickerTopicName(name)) return null
    val key = topicNameKey(name)
    if (key in excluded) return null
    if (topics.any { topicNameKey(it.name) == key }) return null
    return name
}

private fun isValidPickerTopicName(name: String): Boolean {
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
