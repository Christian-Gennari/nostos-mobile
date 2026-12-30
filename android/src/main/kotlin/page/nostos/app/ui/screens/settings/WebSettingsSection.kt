package page.nostos.app.ui.screens.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import page.nostos.app.R
import page.nostos.app.ui.components.NostosSettingRow
import page.nostos.app.ui.components.NostosSheet
import page.nostos.app.ui.components.SettingRowMark
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType

/** The way to the web app's remaining settings pages, and to send feedback. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WebSettingsRows(
    links: List<WebSettingsLink>,
    feedbackUrl: String?,
    onOpenUrl: (String) -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    if (links.isNotEmpty()) {
        NostosSettingRow(
            title = stringResource(R.string.settings_section_web),
            painter = painterResource(R.drawable.ic_sliders_horizontal),
            onClick = { open = true },
            modifier = Modifier.testTag("settings-web-toggle"),
        ) {
            SettingRowMark(painterResource(R.drawable.ic_caret_right))
        }
    }
    if (feedbackUrl != null) {
        NostosSettingRow(
            title = stringResource(R.string.settings_web_feedback),
            painter = painterResource(R.drawable.ic_chat_circle),
            onClick = { onOpenUrl(feedbackUrl) },
        ) {
            SettingRowMark(painterResource(R.drawable.ic_arrow_up_right))
        }
    }
    if (open && links.isNotEmpty()) {
        NostosSheet(onDismissRequest = { open = false }) {
            WebSettingsSheetContent(
                links = links,
                onOpenUrl = { url ->
                    open = false
                    onOpenUrl(url)
                },
                modifier = Modifier.navigationBarsPadding(),
            )
        }
    }
}

/** The sheet body: one row per web settings page. */
@Composable
internal fun WebSettingsSheetContent(
    links: List<WebSettingsLink>,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = NostosSpacing.screen)
                .padding(bottom = NostosSpacing.large)
                .testTag("settings-web-sheet"),
    ) {
        Text(
            text = stringResource(R.string.settings_section_web),
            modifier = Modifier.semantics { heading() },
            style = NostosType.dialogTitle,
            color = colors.text,
        )
        Text(
            text = stringResource(R.string.settings_web_sheet_body),
            modifier = Modifier.padding(top = NostosSpacing.xSmall, bottom = NostosSpacing.small),
            style = NostosType.detailMuted,
            color = colors.muted,
        )
        links.forEach { link ->
            NostosSettingRow(
                title = stringResource(link.section.labelRes),
                supporting = stringResource(link.section.descriptionRes),
                painter = painterResource(link.section.iconRes),
                onClick = { onOpenUrl(link.url) },
            ) {
                SettingRowMark(painterResource(R.drawable.ic_arrow_up_right))
            }
        }
    }
}
