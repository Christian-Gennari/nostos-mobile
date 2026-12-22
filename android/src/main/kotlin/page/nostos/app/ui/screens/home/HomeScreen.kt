package page.nostos.app.ui.screens.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import page.nostos.app.R
import page.nostos.app.ReconnectReason
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.QuietNotice
import page.nostos.app.ui.components.ScreenTitle
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: HomeUiState,
    onOpenSettings: () -> Unit,
    onConnectAgain: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    PullToRefreshBox(
        isRefreshing = state.refreshing,
        onRefresh = onRefresh,
        modifier = modifier.fillMaxSize().background(colors.background),
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier =
                    Modifier
                        .widthIn(max = NostosSizes.contentMaxWidth)
                        .fillMaxWidth()
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = NostosSpacing.screen)
                        .padding(top = NostosSpacing.xLarge, bottom = NostosSpacing.xScreen),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ScreenTitle(
                        text = stringResource(R.string.nav_home),
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = onOpenSettings,
                        modifier =
                            Modifier
                                .heightIn(min = NostosSizes.touchTarget)
                                .semantics { role = Role.Button },
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_settings),
                            contentDescription = stringResource(R.string.home_open_settings),
                            tint = colors.text,
                        )
                    }
                }
                Spacer(Modifier.height(NostosSpacing.xSmall))
                val syncLineHeight =
                    with(LocalDensity.current) {
                        MaterialTheme.typography.bodyMedium
                            .lineHeight
                            .toDp()
                    }
                Box(modifier = Modifier.height(syncLineHeight)) {
                    if (state.syncing) {
                        Text(
                            text = stringResource(R.string.sync_running),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.muted,
                        )
                    }
                }
                state.reconnect?.let { reason ->
                    Spacer(Modifier.height(NostosSpacing.large))
                    QuietNotice(
                        text =
                            stringResource(
                                when (reason) {
                                    ReconnectReason.SignedOutByServer -> R.string.home_signed_out_notice
                                    ReconnectReason.KeyUnavailable -> R.string.home_key_lost_notice
                                },
                            ),
                    )
                    Spacer(Modifier.height(NostosSpacing.medium))
                    NostosButton(
                        text = stringResource(R.string.action_connect_again),
                        onClick = onConnectAgain,
                        style = NostosButtonStyle.Outline,
                    )
                }
                Spacer(Modifier.height(NostosSpacing.xLarge))
                Text(
                    text = stringResource(R.string.home_empty),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.muted,
                )
            }
        }
    }
}
