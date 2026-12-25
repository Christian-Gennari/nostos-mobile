package page.nostos.app.ui.screens.connect

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import page.nostos.app.R
import page.nostos.app.ReconnectReason
import page.nostos.app.ui.components.HelpNotice
import page.nostos.app.ui.components.HelpTextNotice
import page.nostos.app.ui.components.LineDivider
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosTextField
import page.nostos.app.ui.components.QuietNotice
import page.nostos.app.ui.components.ScreenTitle
import page.nostos.app.ui.components.adaptiveContentMaxWidth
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
    val colors = NostosTheme.colors
    val anyChecking = state.checking || state.checkingTarget != null
    val checkingCloud =
        state.checkingTarget == ConnectTarget.Cloud ||
            (state.checking && state.checkingTarget == null && !state.ownServerOpen)
    val checkingOwn =
        state.checkingTarget == ConnectTarget.OwnServer ||
            (state.checking && state.checkingTarget == null && state.ownServerOpen)
    Box(
        modifier = modifier.fillMaxSize().background(colors.background).imePadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        BoxWithConstraints(
            modifier =
                Modifier
                    .widthIn(max = adaptiveContentMaxWidth())
                    .fillMaxWidth()
                    .fillMaxSize(),
        ) {
            val viewportHeight = maxHeight
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .heightIn(min = viewportHeight)
                        .padding(horizontal = NostosSpacing.screen)
                        .padding(top = NostosSpacing.xLarge, bottom = NostosSpacing.xScreen),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_nostos_arch),
                    contentDescription = null,
                    modifier =
                        Modifier
                            .offset(x = -NostosSizes.emptyMarkInset)
                            .size(NostosSizes.emptyMarkSize),
                    tint = colors.lightText,
                )
                Spacer(Modifier.height(NostosSpacing.medium))
                ScreenTitle(text = stringResource(R.string.app_name))
                Spacer(Modifier.height(NostosSpacing.xSmall))
                Text(
                    text = stringResource(R.string.connect_tagline),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.muted,
                )
                Spacer(Modifier.height(NostosSpacing.xLarge))
                ConnectFeatureSummary()

                Spacer(Modifier.weight(1f))
                Spacer(Modifier.height(NostosSpacing.xLarge))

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
                    Spacer(Modifier.height(NostosSpacing.medium))
                }

                NostosButton(
                    text =
                        if (checkingCloud) {
                            stringResource(R.string.connect_checking)
                        } else {
                            stringResource(R.string.connect_cloud)
                        },
                    onClick = onConnectCloud,
                    enabled = !anyChecking,
                )
                Spacer(Modifier.height(NostosSpacing.medium))
                NostosButton(
                    text = stringResource(R.string.connect_use_own),
                    onClick = onToggleOwnServer,
                    enabled = !anyChecking,
                    style = NostosButtonStyle.Outline,
                )

                if (state.ownServerOpen) {
                    Spacer(Modifier.height(NostosSpacing.medium))
                    val addressError = state.addressError
                    NostosTextField(
                        value = state.address,
                        onValueChange = onAddressChange,
                        label = stringResource(R.string.connect_server_address_label),
                        placeholder = stringResource(R.string.connect_server_address_placeholder),
                        enabled = !anyChecking,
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
                        keyboardOptions =
                            KeyboardOptions(
                                keyboardType = KeyboardType.Uri,
                                autoCorrectEnabled = false,
                                imeAction = ImeAction.Go,
                            ),
                        keyboardActions = KeyboardActions(onGo = { onSubmitOwnServer() }),
                    )
                    if (state.httpWarning == null) {
                        Spacer(Modifier.height(NostosSpacing.small))
                        NostosButton(
                            text =
                                if (checkingOwn) {
                                    stringResource(R.string.connect_checking)
                                } else {
                                    stringResource(R.string.connect_continue)
                                },
                            onClick = onSubmitOwnServer,
                            enabled = !anyChecking,
                        )
                    }
                }

                state.serverError?.let { error ->
                    Spacer(Modifier.height(NostosSpacing.large))
                    HelpTextNotice(help = errorHelp(error), danger = true)
                }

                state.httpWarning?.let { ready ->
                    Spacer(Modifier.height(NostosSpacing.large))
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
                    Spacer(Modifier.height(NostosSpacing.large))
                    HelpNotice(
                        title = stringResource(R.string.connect_remove_title),
                        body = stringResource(R.string.connect_remove_body, ready.originUrl),
                    ) {
                        NostosButton(
                            text = stringResource(R.string.connect_remove_confirm),
                            onClick = onConfirmRemoveData,
                            style = NostosButtonStyle.Danger,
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
    }
}

@Composable
private fun ConnectFeatureSummary() {
    val colors = NostosTheme.colors
    val features =
        listOf(
            R.string.connect_feature_read,
            R.string.connect_feature_listen,
            R.string.connect_feature_keep,
        )
    Column(modifier = Modifier.fillMaxWidth()) {
        LineDivider()
        features.forEach { feature ->
            Text(
                text = stringResource(feature),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = NostosSpacing.medium),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.muted,
            )
            LineDivider()
        }
    }
}
