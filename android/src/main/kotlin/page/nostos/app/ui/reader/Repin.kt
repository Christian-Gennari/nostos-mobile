package page.nostos.app.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import page.nostos.app.R
import page.nostos.app.ui.components.NostosIconButton
import page.nostos.app.ui.components.NostosTextAction
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType

/** A stale highlight or passage waiting for a new place from the reader. */
data class RepinUiState(
    val annotationId: String,
    val isPassage: Boolean,
    val saving: Boolean = false,
    val failed: Boolean = false,
)

/** The pill that explains how to re-pin and offers the current page when the reader has one. */
@Composable
fun RepinPill(
    repin: RepinUiState,
    hint: String,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    onUseHere: (() -> Unit)? = null,
    useHereLabel: String? = null,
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
                text =
                    stringResource(
                        if (repin.isPassage) R.string.reader_repin_passage else R.string.reader_repin_highlight,
                    ),
                style = MaterialTheme.typography.titleSmall,
                color = colors.text,
            )
            Text(
                text =
                    when {
                        repin.saving -> stringResource(R.string.reader_repin_saving)
                        repin.failed -> stringResource(R.string.reader_repin_failed)
                        else -> hint
                    },
                style = NostosType.detailMuted,
                color = if (repin.failed) colors.error else colors.muted,
            )
        }
        if (onUseHere != null && useHereLabel != null) {
            NostosTextAction(
                text = useHereLabel,
                onClick = onUseHere,
                enabled = !repin.saving,
            )
        }
        NostosIconButton(
            painter = painterResource(R.drawable.ic_close),
            contentDescription = stringResource(R.string.reader_repin_cancel),
            onClick = onCancel,
            enabled = !repin.saving,
            tint = colors.muted,
        )
    }
}
