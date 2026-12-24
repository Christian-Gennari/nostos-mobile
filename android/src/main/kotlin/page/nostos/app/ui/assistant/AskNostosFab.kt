package page.nostos.app.ui.assistant

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import page.nostos.app.R
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType

/**
 * The calm pill that opens Ask Nostos. It matches the web trigger: surface,
 * subtle border and readable ink, never a bright accent tile.
 */
@Composable
fun AskNostosFab(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    val label = stringResource(R.string.ask_nostos)
    val shape = RoundedCornerShape(percent = 50)
    Box(
        modifier =
            modifier
                .heightIn(min = NostosSizes.touchTarget)
                .clickable(
                    onClickLabel = label,
                    role = Role.Button,
                    onClick = onClick,
                ).semantics {
                    role = Role.Button
                    contentDescription = label
                },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier =
                Modifier
                    .height(NostosSizes.askFabHeight)
                    .background(colors.surface, shape)
                    .border(NostosSpacing.hairline, colors.border, shape)
                    .padding(PaddingValues(horizontal = NostosSizes.askFabPaddingHorizontal)),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(NostosSizes.askFabGap),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_sparkle),
                contentDescription = null,
                modifier = Modifier.size(NostosSizes.askFabIcon),
                tint = colors.text,
            )
            Text(
                text = label,
                style = NostosType.chipLabel,
                color = colors.text,
            )
        }
    }
}
