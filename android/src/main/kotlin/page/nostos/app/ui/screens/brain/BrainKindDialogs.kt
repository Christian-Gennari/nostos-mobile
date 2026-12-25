package page.nostos.app.ui.screens.brain

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import page.nostos.app.R
import page.nostos.app.ui.components.NostosDialog
import page.nostos.app.ui.components.NostosIconButton
import page.nostos.app.ui.components.NostosSheet
import page.nostos.app.ui.components.NostosTextField
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.app.ui.theme.topicKindColor
import page.nostos.app.ui.util.topicNameKey
import page.nostos.shared.repository.TopicKind

/** The twelve palette keys a kind may use, in palette order. */
internal val KIND_COLOR_KEYS: List<String> = (1..12).map { "kind-$it" }

/** The first palette colour no kind uses, or null when all twelve are taken. */
internal fun firstFreeKindColor(kinds: List<TopicKind>): String? {
    val used = kinds.mapTo(mutableSetOf()) { it.colorKey }
    return KIND_COLOR_KEYS.firstOrNull { it !in used }
}

internal fun kindUsingColor(
    kinds: List<TopicKind>,
    colorKey: String,
    exceptKindId: String,
): TopicKind? = kinds.firstOrNull { it.id != exceptKindId && it.colorKey == colorKey }

internal data class BrainKindSwapState(
    val kind: TopicKind,
    val colorKey: String,
    val other: TopicKind,
)

@Composable
internal fun BrainKindNameDialog(
    title: String,
    body: String,
    name: String,
    confirmText: String,
    errorRes: Int?,
    tag: String,
    onNameChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val error = errorRes?.let { stringResource(it) }
    NostosDialog(
        title = title,
        body = body,
        confirmText = confirmText,
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        modifier = Modifier.testTag(tag),
    ) {
        NostosTextField(
            value = name,
            onValueChange = onNameChange,
            label = stringResource(R.string.brain_kinds_name_label),
            isError = error != null,
            supportingText = error,
            modifier = Modifier.testTag("$tag-field"),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BrainKindColourSheet(
    kind: TopicKind,
    kinds: List<TopicKind>,
    onChoose: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = NostosTheme.colors
    NostosSheet(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("brain-kind-colour-sheet"),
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
                    text = stringResource(R.string.brain_kinds_colour_title, kind.name),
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
            KIND_COLOR_KEYS.chunked(6).forEach { rowKeys ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    rowKeys.forEach { key ->
                        val current = kind.colorKey == key
                        val other = kindUsingColor(kinds, key, kind.id)
                        val label =
                            when {
                                current -> stringResource(R.string.brain_kinds_colour_current)
                                other != null -> stringResource(R.string.brain_kinds_colour_taken, other.name)
                                else -> stringResource(R.string.brain_kinds_colour_free)
                            }
                        val stateText =
                            stringResource(if (current) R.string.settings_selected else R.string.state_not_selected)
                        Box(
                            modifier =
                                Modifier
                                    .size(NostosSizes.touchTarget)
                                    .clip(RoundedCornerShape(NostosSizes.iconButtonCorner))
                                    .clickable(role = Role.Button, onClick = { onChoose(key) })
                                    .semantics {
                                        contentDescription = label
                                        selected = current
                                        stateDescription = stateText
                                    }.testTag("brain-kind-colour-option-$key"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier =
                                    Modifier
                                        .size(NostosSizes.kindSwatchOption)
                                        .clip(CircleShape)
                                        .background(topicKindColor(key), CircleShape)
                                        .border(
                                            if (current) {
                                                NostosSizes.kindSwatchSelectedBorder
                                            } else {
                                                NostosSpacing.hairline
                                            },
                                            if (current) colors.text else colors.controlBorder,
                                            CircleShape,
                                        ),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (current) {
                                    Box(
                                        modifier =
                                            Modifier
                                                .size(NostosSizes.iconSmall)
                                                .background(colors.surface, CircleShape),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_check),
                                            contentDescription = null,
                                            modifier = Modifier.size(NostosSizes.iconTiny),
                                            tint = colors.text,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.padding(top = NostosSpacing.small))
            Text(
                text = stringResource(R.string.brain_kinds_colour_hint),
                style = NostosType.detailMuted,
                color = colors.muted,
            )
        }
    }
}

@Composable
internal fun BrainKindSwapDialog(
    swap: BrainKindSwapState,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    NostosDialog(
        title = stringResource(R.string.brain_kinds_swap_title),
        body = stringResource(R.string.brain_kinds_swap_body, swap.other.name, swap.kind.name),
        confirmText = stringResource(R.string.brain_kinds_swap_confirm),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        modifier = Modifier.testTag("brain-kind-swap-dialog"),
    )
}

@Composable
internal fun BrainKindDeleteDialog(
    kind: TopicKind,
    topicCount: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    NostosDialog(
        title = stringResource(R.string.brain_kinds_delete_title, kind.name),
        body = pluralStringResource(R.plurals.brain_kinds_delete_body, topicCount, topicCount),
        confirmText = stringResource(R.string.brain_kinds_delete_confirm),
        danger = true,
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        modifier = Modifier.testTag("brain-kind-delete-dialog"),
    )
}

/** Names folded the way the server compares kind names. */
internal fun kindNameKey(name: String): String = topicNameKey(name)
