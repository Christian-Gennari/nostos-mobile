package page.nostos.app.ui.screens.pairing

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.core.content.getSystemService
import kotlinx.coroutines.delay
import page.nostos.app.R
import page.nostos.app.ui.components.BackButton
import page.nostos.app.ui.components.HelpNotice
import page.nostos.app.ui.components.HelpTextNotice
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosProgressBar
import page.nostos.app.ui.components.NostosScreen
import page.nostos.app.ui.components.NostosTextAction
import page.nostos.app.ui.components.NostosTextField
import page.nostos.app.ui.components.ScreenTitle
import page.nostos.app.ui.components.errorHelp
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.shared.protocol.NostosError

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PairingScreen(
    state: PairingUiState,
    onBack: () -> Unit,
    onDeviceNameChange: (String) -> Unit,
    onGetCode: () -> Unit,
    onOpenPageAgain: () -> Unit,
    onToggleOtherDevice: () -> Unit,
    onCheckAgain: () -> Unit,
    modifier: Modifier = Modifier,
    onRetryAccountCheck: () -> Unit = {},
    onRemoveDataAndContinue: () -> Unit = {},
    onCancelAnotherAccount: () -> Unit = {},
    onUseAnotherServer: () -> Unit = {},
) {
    val colors = NostosTheme.colors
    val context = LocalContext.current
    var codeCopied by remember(state.code) { mutableStateOf(false) }
    LaunchedEffect(codeCopied) {
        if (codeCopied) {
            delay(2000L)
            codeCopied = false
        }
    }
    NostosScreen(modifier = modifier.imePadding()) {
        BackButton(onClick = onBack)
        Spacer(Modifier.height(NostosSpacing.small))
        ScreenTitle(text = stringResource(R.string.pairing_title))
        Spacer(Modifier.height(NostosSpacing.xSmall))
        Text(
            text = state.shortAddress,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.lightText,
        )

        when (state.phase) {
            PairingPhase.Ready, PairingPhase.Starting -> {
                Spacer(Modifier.height(NostosSpacing.xLarge))
                Text(
                    text = stringResource(R.string.pairing_description),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.muted,
                )
                Spacer(Modifier.height(NostosSpacing.large))
                val starting = state.phase == PairingPhase.Starting
                NostosTextField(
                    value = state.deviceName,
                    onValueChange = onDeviceNameChange,
                    label = stringResource(R.string.pairing_phone_name_label),
                    enabled = !starting,
                    isError = state.deviceNameProblem != null,
                    supportingText =
                        state.deviceNameProblem?.let { problem ->
                            stringResource(
                                when (problem) {
                                    DeviceNameProblem.Empty -> R.string.pairing_phone_name_empty
                                    DeviceNameProblem.TooLong -> R.string.pairing_phone_name_long
                                },
                            )
                        },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onGetCode() }),
                )
                Spacer(Modifier.height(NostosSpacing.large))
                NostosButton(
                    text =
                        if (starting) {
                            stringResource(R.string.pairing_getting_code)
                        } else {
                            stringResource(R.string.pairing_get_code)
                        },
                    onClick = onGetCode,
                    enabled = !starting,
                )
                state.startError?.let { error ->
                    Spacer(Modifier.height(NostosSpacing.xLarge))
                    HelpTextNotice(help = errorHelp(error), danger = true)
                }
            }

            PairingPhase.Waiting -> {
                Spacer(Modifier.height(NostosSpacing.xLarge))
                Text(
                    text = stringResource(R.string.pairing_instructions),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.muted,
                )
                Spacer(Modifier.height(NostosSpacing.xLarge))
                Text(
                    text = stringResource(R.string.pairing_code_label),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.muted,
                )
                Spacer(Modifier.height(NostosSpacing.xSmall))
                val code = state.code.orEmpty()
                val codeDescription = stringResource(R.string.pairing_code_description, code)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(NostosSpacing.medium),
                    verticalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = code,
                        modifier =
                            Modifier.clearAndSetSemantics {
                                contentDescription = codeDescription
                            },
                        style =
                            MaterialTheme.typography.headlineLarge.copy(
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = NostosSizes.codeLetterSpacing,
                                fontFeatureSettings = "tnum",
                            ),
                        color = colors.text,
                    )
                    if (code.isNotBlank()) {
                        val copyLabel = stringResource(R.string.pairing_code_label)
                        NostosTextAction(
                            text =
                                stringResource(
                                    if (codeCopied) R.string.pairing_code_copied else R.string.pairing_copy_code,
                                ),
                            onClick = {
                                context
                                    .getSystemService<ClipboardManager>()
                                    ?.setPrimaryClip(ClipData.newPlainText(copyLabel, code))
                                codeCopied = true
                            },
                            leadingIcon = painterResource(if (codeCopied) R.drawable.ic_check else R.drawable.ic_copy),
                        )
                    }
                }
                Spacer(Modifier.height(NostosSpacing.xLarge))
                NostosButton(
                    text = stringResource(R.string.pairing_open_again),
                    onClick = onOpenPageAgain,
                )
                Spacer(Modifier.height(NostosSpacing.small))
                NostosButton(
                    text = stringResource(R.string.pairing_other_device),
                    onClick = onToggleOtherDevice,
                    style = NostosButtonStyle.Outline,
                )
                if (state.showOtherDevice) {
                    Spacer(Modifier.height(NostosSpacing.medium))
                    Text(
                        text = stringResource(R.string.pairing_other_device_help, state.shortAddress),
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.muted,
                    )
                }
                Spacer(Modifier.height(NostosSpacing.xLarge))
                val progressDescription = stringResource(R.string.pairing_waiting)
                NostosProgressBar(
                    modifier =
                        Modifier.clearAndSetSemantics { contentDescription = progressDescription },
                )
                Spacer(Modifier.height(NostosSpacing.small))
                Text(
                    text = stringResource(R.string.pairing_waiting),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.muted,
                )
                if (state.httpOnly) {
                    Spacer(Modifier.height(NostosSpacing.medium))
                    Text(
                        text = stringResource(R.string.pairing_http_note),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted,
                    )
                }
                state.pollError?.let { error ->
                    Spacer(Modifier.height(NostosSpacing.xLarge))
                    HelpTextNotice(help = errorHelp(error), danger = true) {
                        if (error !is NostosError.RateLimited) {
                            NostosButton(
                                text = stringResource(R.string.pairing_check_again),
                                onClick = onCheckAgain,
                                style = NostosButtonStyle.Outline,
                            )
                        }
                    }
                }
            }

            PairingPhase.Expired -> {
                TerminalHelp(
                    title = stringResource(R.string.error_expired_title),
                    body = stringResource(R.string.error_expired_body),
                    onNewCode = onGetCode,
                )
            }

            PairingPhase.Denied -> {
                TerminalHelp(
                    title = stringResource(R.string.error_denied_title),
                    body = stringResource(R.string.error_denied_body),
                    onNewCode = onGetCode,
                )
            }

            PairingPhase.Approved -> {
                Spacer(Modifier.height(NostosSpacing.xLarge))
            }

            PairingPhase.VerifyingAccount -> {
                Spacer(Modifier.height(NostosSpacing.xLarge))
                Text(
                    text = stringResource(R.string.pairing_checking_account),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.muted,
                )
                Spacer(Modifier.height(NostosSpacing.medium))
                val checkingDescription = stringResource(R.string.pairing_checking_account)
                NostosProgressBar(
                    modifier =
                        Modifier.clearAndSetSemantics { contentDescription = checkingDescription },
                )
            }

            PairingPhase.AccountError -> {
                Spacer(Modifier.height(NostosSpacing.xLarge))
                HelpTextNotice(help = errorHelp(state.accountError ?: NostosError.LocalFailure()), danger = true) {
                    NostosButton(
                        text = stringResource(R.string.action_try_again),
                        onClick = onRetryAccountCheck,
                        style = NostosButtonStyle.Outline,
                    )
                }
            }

            PairingPhase.AnotherAccount -> {
                Spacer(Modifier.height(NostosSpacing.xLarge))
                val body =
                    if (state.unsentChanges == 0) {
                        stringResource(R.string.pairing_another_account_body_none)
                    } else {
                        pluralStringResource(
                            R.plurals.pairing_another_account_body,
                            state.unsentChanges,
                            state.unsentChanges,
                        )
                    }
                HelpNotice(
                    title = stringResource(R.string.pairing_another_account_title),
                    body = body,
                ) {
                    NostosButton(
                        text = stringResource(R.string.pairing_remove_data_continue),
                        onClick = onRemoveDataAndContinue,
                        style = NostosButtonStyle.Danger,
                    )
                    Spacer(Modifier.height(NostosSpacing.small))
                    NostosButton(
                        text = stringResource(R.string.action_cancel),
                        onClick = onCancelAnotherAccount,
                        style = NostosButtonStyle.Quiet,
                    )
                }
            }
        }

        if (
            state.phase != PairingPhase.Approved &&
            state.phase != PairingPhase.AnotherAccount &&
            state.phase != PairingPhase.VerifyingAccount
        ) {
            Spacer(Modifier.height(NostosSpacing.xLarge))
            NostosButton(
                text = stringResource(R.string.pairing_use_another_server),
                onClick = onUseAnotherServer,
                style = NostosButtonStyle.Quiet,
            )
        }
    }
}

@Composable
private fun TerminalHelp(
    title: String,
    body: String,
    onNewCode: () -> Unit,
) {
    Spacer(Modifier.height(NostosSpacing.xLarge))
    HelpNotice(title = title, body = body, danger = true) {
        NostosButton(
            text = stringResource(R.string.pairing_new_code),
            onClick = onNewCode,
        )
    }
}
