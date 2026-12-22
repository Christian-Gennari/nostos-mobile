package page.nostos.app.ui.screens.connect

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import page.nostos.app.R
import page.nostos.app.ReconnectReason
import page.nostos.app.ui.components.HelpNotice
import page.nostos.app.ui.components.HelpTextNotice
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosScreen
import page.nostos.app.ui.components.NostosTextField
import page.nostos.app.ui.components.QuietNotice
import page.nostos.app.ui.components.ScreenTitle
import page.nostos.app.ui.components.addressErrorHelp
import page.nostos.app.ui.components.errorHelp
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme

@Composable
fun ConnectScreen(
    state: ConnectUiState,
    onConnectCloud: () -> Unit,
    onToggleOwnServer: () -> Unit,
    onAddressChange: (String) -> Unit,
    onSubmitOwnServer: () -> Unit,
    onContinueHttp: () -> Unit,
    onCancelHttp: () -> Unit,
    onConfirmRemoveData: () -> Unit,
    onCancelRemoveData: () -> Unit,
    modifier: Modifier = Modifier,
) {
    NostosScreen(modifier = modifier) {
        ScreenTitle(text = stringResource(R.string.app_name))
        Spacer(Modifier.height(NostosSpacing.xSmall))
        Text(
            text = stringResource(R.string.connect_tagline),
            style = MaterialTheme.typography.bodyLarge,
            color = NostosTheme.colors.muted,
        )
        Spacer(Modifier.height(NostosSizes.connectTopGap))

        state.notice?.let { reason ->
            QuietNotice(
                text =
                    stringResource(
                        when (reason) {
                            ReconnectReason.SignedOutByServer -> R.string.connect_notice_signed_out
                            ReconnectReason.KeyUnavailable -> R.string.connect_notice_key_lost
                        },
                    ),
            )
            Spacer(Modifier.height(NostosSpacing.xLarge))
        }

        NostosButton(
            text =
                if (state.checking) {
                    stringResource(R.string.connect_checking)
                } else {
                    stringResource(R.string.connect_cloud)
                },
            onClick = onConnectCloud,
            enabled = !state.checking,
        )
        Spacer(Modifier.height(NostosSpacing.large))
        NostosButton(
            text = stringResource(R.string.connect_use_own),
            onClick = onToggleOwnServer,
            enabled = !state.checking,
            style = NostosButtonStyle.Outline,
        )

        if (state.ownServerOpen) {
            Spacer(Modifier.height(NostosSpacing.large))
            val addressError = state.addressError
            NostosTextField(
                value = state.address,
                onValueChange = onAddressChange,
                label = stringResource(R.string.connect_server_address_label),
                placeholder = stringResource(R.string.connect_server_address_placeholder),
                enabled = !state.checking,
                isError = addressError != null,
                supportingText =
                    addressError?.let { error ->
                        val help = addressErrorHelp(error)
                        if (help.bodyArg != null) {
                            stringResource(help.body, help.bodyArg)
                        } else {
                            stringResource(help.body)
                        }
                    },
            )
            if (state.httpWarning == null) {
                Spacer(Modifier.height(NostosSpacing.medium))
                NostosButton(
                    text =
                        if (state.checking) {
                            stringResource(R.string.connect_checking)
                        } else {
                            stringResource(R.string.connect_continue)
                        },
                    onClick = onSubmitOwnServer,
                    enabled = !state.checking,
                )
            }
        }

        state.serverError?.let { error ->
            Spacer(Modifier.height(NostosSpacing.xLarge))
            HelpTextNotice(help = errorHelp(error))
        }

        state.httpWarning?.let { ready ->
            Spacer(Modifier.height(NostosSpacing.xLarge))
            HelpNotice(
                title = stringResource(R.string.connect_http_warning_title),
                body = stringResource(R.string.connect_http_warning_body, ready.originUrl),
            ) {
                NostosButton(
                    text = stringResource(R.string.connect_http_continue),
                    onClick = onContinueHttp,
                )
                Spacer(Modifier.height(NostosSpacing.small))
                NostosButton(
                    text = stringResource(R.string.action_cancel),
                    onClick = onCancelHttp,
                    style = NostosButtonStyle.Quiet,
                )
            }
        }

        state.removeDataPrompt?.let { ready ->
            Spacer(Modifier.height(NostosSpacing.xLarge))
            HelpNotice(
                title = stringResource(R.string.connect_remove_title),
                body = stringResource(R.string.connect_remove_body, ready.originUrl),
            ) {
                NostosButton(
                    text = stringResource(R.string.connect_remove_confirm),
                    onClick = onConfirmRemoveData,
                )
                Spacer(Modifier.height(NostosSpacing.small))
                NostosButton(
                    text = stringResource(R.string.action_cancel),
                    onClick = onCancelRemoveData,
                    style = NostosButtonStyle.Quiet,
                )
            }
        }
    }
}
