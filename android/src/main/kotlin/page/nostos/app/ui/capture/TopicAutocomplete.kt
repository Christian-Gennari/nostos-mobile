package page.nostos.app.ui.capture

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import page.nostos.app.R
import page.nostos.app.ui.components.NostosChip
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.shared.repository.Topic
import java.util.Locale

/** The start index and query of an open `[[Topic` mention at the end of [text], if any. */
data class ActiveTopicMention(
    val start: Int,
    val query: String,
)

fun activeTopicMention(text: String): ActiveTopicMention? {
    val start = text.lastIndexOf("[[")
    if (start < 0) return null
    val tail = text.substring(start + 2)
    if (tail.contains("]]") || tail.contains('\n') || tail.contains('\r') || tail.contains('|')) return null
    if (tail.length > MAX_MENTION_QUERY) return null
    return ActiveTopicMention(start = start, query = tail.trim())
}

fun applyTopicMention(
    text: String,
    start: Int,
    topicName: String,
): String = text.substring(0, start) + "[[" + topicName + "]] "

/** Shows matching known topics while the person types a `[[Topic]]` mention. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TopicAutocompleteChips(
    text: String,
    topics: List<Topic>,
    onTextChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val active = remember(text) { activeTopicMention(text) } ?: return
    val needle = active.query.lowercase(Locale.ROOT)
    val matches =
        remember(topics, needle) {
            val sorted = topics.sortedBy { it.name.lowercase(Locale.ROOT) }
            if (needle.isEmpty()) {
                sorted.take(MAX_SUGGESTIONS)
            } else {
                sorted
                    .filter {
                        val name = it.name.lowercase(Locale.ROOT)
                        name.startsWith(needle) || name.contains(needle)
                    }.take(MAX_SUGGESTIONS)
            }
        }
    if (matches.isEmpty()) return
    val colors = NostosTheme.colors
    Column(modifier = modifier.padding(top = NostosSpacing.small), verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall)) {
        Text(
            text = stringResource(R.string.capture_topic_suggestions),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.muted,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
            verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
        ) {
            matches.forEach { topic ->
                NostosChip(
                    label = topic.name,
                    selected = false,
                    onClick = { onTextChange(applyTopicMention(text, active.start, topic.name)) },
                )
            }
        }
    }
}

private const val MAX_MENTION_QUERY = 60
private const val MAX_SUGGESTIONS = 6
