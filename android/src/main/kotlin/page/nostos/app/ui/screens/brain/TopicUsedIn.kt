package page.nostos.app.ui.screens.brain

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import page.nostos.app.R
import page.nostos.app.ui.components.NostosChip
import page.nostos.app.ui.components.NostosMenu
import page.nostos.app.ui.components.NostosMenuItem
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.shared.repository.TopicWritingUsage

/** How many documents the "Used in" row shows as chips before a "+N" menu. */
const val TOPIC_USED_IN_SHOWN = 3

/**
 * The topic page's read-only "Used in" row, under "Often with": documents
 * that hold a note with the topic or name it, newest edit first. The first
 * three are chips; the rest sit behind a "+N" chip and its menu. Each opens
 * the document's reading page.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BrainTopicUsedIn(
    usage: List<TopicWritingUsage>,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (usage.isEmpty()) return
    val colors = NostosTheme.colors
    val shown = remember(usage) { usage.take(TOPIC_USED_IN_SHOWN) }
    val rest = remember(usage) { usage.drop(TOPIC_USED_IN_SHOWN) }
    var menuOpen by remember { mutableStateOf(false) }
    FlowRow(
        modifier = modifier.fillMaxWidth().testTag("brain-topic-used-in"),
        horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
        verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.brain_topic_used_in),
            style = NostosType.detailMuted,
            color = colors.lightText,
        )
        shown.forEach { document ->
            NostosChip(
                label = document.name,
                selected = false,
                onClick = { onOpen(document.id) },
                modifier = Modifier.testTag("brain-topic-used-in-chip-${document.id}"),
            )
        }
        if (rest.isNotEmpty()) {
            val moreLabel = pluralStringResource(R.plurals.brain_topic_used_in_more, rest.size, rest.size)
            Box {
                NostosChip(
                    label = stringResource(R.string.brain_topic_used_in_more_chip, rest.size),
                    selected = false,
                    onClick = { menuOpen = true },
                    modifier =
                        Modifier
                            .semantics { contentDescription = moreLabel }
                            .testTag("brain-topic-used-in-more"),
                )
                NostosMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                ) {
                    rest.forEach { document ->
                        NostosMenuItem(
                            text = document.name,
                            onClick = {
                                menuOpen = false
                                onOpen(document.id)
                            },
                            modifier = Modifier.testTag("brain-topic-used-in-item-${document.id}"),
                        )
                    }
                }
            }
        }
    }
}
