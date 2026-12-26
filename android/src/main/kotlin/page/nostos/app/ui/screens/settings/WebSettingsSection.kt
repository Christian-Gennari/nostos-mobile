package page.nostos.app.ui.screens.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import page.nostos.app.R
import page.nostos.app.ui.components.LineDivider
import page.nostos.app.ui.components.NostosListAction
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType

/** The Settings section with links to the web app's remaining settings pages. */
@Composable
internal fun WebSettingsSectionView(
    links: List<WebSettingsLink>,
    feedbackUrl: String?,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (links.isEmpty() && feedbackUrl == null) return
    var open by rememberSaveable { mutableStateOf(false) }
    val stateText = stringResource(if (open) R.string.state_expanded else R.string.state_collapsed)
    Column(modifier = modifier.fillMaxWidth().padding(top = NostosSpacing.large)) {
        if (links.isNotEmpty()) {
            NostosListAction(
                text = stringResource(R.string.settings_section_web),
                onClick = { open = !open },
                trailing = painterResource(if (open) R.drawable.ic_caret_up else R.drawable.ic_caret_down),
                modifier = Modifier.semantics { stateDescription = stateText }.testTag("settings-web-toggle"),
            )
            if (open) {
                links.forEach { link ->
                    WebSettingsRow(
                        section = link.section,
                        onClick = { onOpenUrl(link.url) },
                    )
                }
            }
        }
        if (feedbackUrl != null) {
            NostosListAction(
                text = stringResource(R.string.settings_web_feedback),
                onClick = { onOpenUrl(feedbackUrl) },
                trailing = painterResource(R.drawable.ic_arrow_up_right),
            )
        }
    }
}

@Composable
private fun WebSettingsRow(
    section: WebSettingsSection,
    onClick: () -> Unit,
) {
    val colors = NostosTheme.colors
    val label = stringResource(section.labelRes)
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = NostosSizes.touchTarget)
                .clickable(
                    onClickLabel = label,
                    role = Role.Button,
                    onClick = onClick,
                ).semantics(mergeDescendants = true) { role = Role.Button }
                .padding(vertical = NostosSpacing.medium),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(NostosSpacing.medium),
    ) {
        Icon(
            painter = painterResource(section.iconRes),
            contentDescription = null,
            modifier = Modifier.size(NostosSizes.iconSmall),
            tint = colors.muted,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.text,
            )
            Text(
                text = stringResource(section.descriptionRes),
                modifier = Modifier.padding(top = NostosSpacing.xSmall),
                style = NostosType.detailMuted,
                color = colors.muted,
            )
        }
        Icon(
            painter = painterResource(R.drawable.ic_arrow_up_right),
            contentDescription = null,
            modifier = Modifier.size(NostosSizes.iconTiny),
            tint = colors.lightText,
        )
    }
    LineDivider()
}
