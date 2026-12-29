package page.nostos.app.ui.screens.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import page.nostos.app.R
import page.nostos.app.ReconnectReason
import page.nostos.app.data.AppLanguage
import page.nostos.app.data.formatOriginHost
import page.nostos.app.data.isNostosCloudOrigin
import page.nostos.app.ui.components.AppThemeSwatchPicker
import page.nostos.app.ui.components.BackButton
import page.nostos.app.ui.components.DetailRow
import page.nostos.app.ui.components.HelpNotice
import page.nostos.app.ui.components.HelpTextNotice
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosCompactButton
import page.nostos.app.ui.components.NostosListAction
import page.nostos.app.ui.components.NostosMenuItem
import page.nostos.app.ui.components.NostosProgressBar
import page.nostos.app.ui.components.NostosScreen
import page.nostos.app.ui.components.NostosSwitch
import page.nostos.app.ui.components.NostosValueRow
import page.nostos.app.ui.components.QuietNotice
import page.nostos.app.ui.components.ScreenTitle
import page.nostos.app.ui.components.SectionHeading
import page.nostos.app.ui.components.errorHelp
import page.nostos.app.ui.components.helpBodyText
import page.nostos.app.ui.components.helpTitleText
import page.nostos.app.ui.components.rememberNostosHaptics
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.app.update.AppReleaseInfo
import page.nostos.shared.auth.AccountState
import page.nostos.shared.protocol.NostosError
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

@Composable
fun SettingsScreen(
    state: SettingsUiState,
    onBack: () -> Unit,
    onConnectAgain: () -> Unit,
    onSyncNow: () -> Unit,
    onThemeSelect: (ThemeMode) -> Unit,
    onUnpairClicked: () -> Unit,
    onCancelUnpair: () -> Unit,
    onSyncFirst: () -> Unit,
    onUnpairAnyway: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenDownloads: () -> Unit = {},
    onWifiOnlyChange: (Boolean) -> Unit = {},
    onLanguageSelect: (AppLanguage) -> Unit = {},
    onOpenBilling: (() -> Unit)? = null,
    onOpenWebSettings: (String) -> Unit = {},
    onCheckForUpdates: () -> Unit = {},
    onDownloadUpdate: (AppReleaseInfo) -> Unit = {},
    onCancelUpdateDownload: () -> Unit = {},
    onInstallUpdate: () -> Unit = {},
) {
    val colors = NostosTheme.colors
    val haptics = rememberNostosHaptics()
    val context = LocalContext.current
    val appVersion =
        remember(context) {
            runCatching {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0).versionName
            }.getOrNull()?.takeIf { it.isNotBlank() }
        }
    NostosScreen(modifier = modifier) {
        BackButton(onClick = onBack)
        Spacer(Modifier.height(NostosSpacing.small))
        ScreenTitle(text = stringResource(R.string.settings_title))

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

        val lastError = state.lastSyncError
        if (
            lastError != null &&
            lastError !is NostosError.Unauthorised &&
            state.reconnect == null &&
            state.prompt !is UnpairPrompt.SyncFailed
        ) {
            Spacer(Modifier.height(NostosSpacing.large))
            HelpTextNotice(help = errorHelp(lastError), danger = true) {
                NostosButton(
                    text = stringResource(R.string.action_try_again),
                    onClick = onSyncNow,
                    style = NostosButtonStyle.Outline,
                )
            }
        }

        SectionHeading(text = stringResource(R.string.settings_section_account))
        val account = state.account
        val isCloud = isNostosCloudOrigin(account?.origin)
        val unknown = stringResource(R.string.settings_not_connected)
        val serverDisplay =
            when {
                isCloud -> stringResource(R.string.account_menu_cloud_name)
                account?.origin != null -> formatOriginHost(account.origin) ?: account.origin
                else -> unknown
            }
        DetailRow(
            label = stringResource(R.string.settings_server),
            value = serverDisplay,
        )
        DetailRow(
            label = stringResource(R.string.settings_device_name),
            value = account?.deviceName ?: stringResource(R.string.settings_not_set),
        )
        val signedOut =
            state.reconnect == ReconnectReason.SignedOutByServer ||
                account?.state == AccountState.SignedOutByServer
        if (signedOut) {
            DetailRow(
                label = stringResource(R.string.settings_account_state),
                value = stringResource(R.string.settings_signed_out),
            )
        }
        SyncRow(
            lastSync = lastSyncText(account?.lastSyncAtMillis),
            syncing = state.syncing,
            enabled = !state.syncing && state.reconnect == null,
            onSyncNow = onSyncNow,
        )
        if (state.pendingChanges > 0) {
            DetailRow(
                label = stringResource(R.string.settings_waiting),
                value =
                    pluralStringResource(
                        R.plurals.settings_pending_changes,
                        state.pendingChanges,
                        state.pendingChanges,
                    ),
            )
        }
        if (isCloud && onOpenBilling != null) {
            NostosListAction(
                text = stringResource(R.string.account_menu_billing),
                onClick = onOpenBilling,
                trailing = painterResource(R.drawable.ic_caret_right),
            )
        }

        SectionHeading(text = stringResource(R.string.settings_section_storage))
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = NostosSizes.touchTarget)
                    .toggleable(
                        value = state.wifiOnlyDownloads,
                        role = Role.Switch,
                        onValueChange = {
                            haptics.tapSelection()
                            onWifiOnlyChange(it)
                        },
                    ).padding(vertical = NostosSpacing.small),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = NostosSpacing.medium)) {
                Text(
                    text = stringResource(R.string.downloads_wifi_only),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.text,
                )
                Text(
                    text = stringResource(R.string.downloads_wifi_only_hint),
                    modifier = Modifier.padding(top = NostosSpacing.xSmall),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.muted,
                )
            }
            NostosSwitch(
                checked = state.wifiOnlyDownloads,
                onCheckedChange = null,
            )
        }
        NostosListAction(
            text = stringResource(R.string.settings_downloads_and_storage),
            onClick = onOpenDownloads,
            trailing = painterResource(R.drawable.ic_caret_right),
        )

        SectionHeading(text = stringResource(R.string.settings_section_appearance))
        AppThemeSwatchPicker(
            selected = state.theme,
            onSelect = { mode ->
                haptics.tapSelection()
                onThemeSelect(mode)
            },
            modifier = Modifier.padding(vertical = NostosSpacing.xSmall),
        )
        NostosValueRow(
            label = stringResource(R.string.settings_section_language),
            value = stringResource(languageLabel(state.language)),
            modifier = Modifier.testTag("settings-language"),
        ) { close ->
            AppLanguage.entries.forEach { language ->
                NostosMenuItem(
                    text = stringResource(languageLabel(language)),
                    onClick = {
                        close()
                        if (state.language != language) {
                            haptics.tapSelection()
                            onLanguageSelect(language)
                        }
                    },
                    selected = state.language == language,
                )
            }
        }

        WebSettingsSectionView(
            links = state.webSettings,
            feedbackUrl = state.feedbackUrl,
            onOpenUrl = { url ->
                haptics.tapSelection()
                onOpenWebSettings(url)
            },
        )

        if (state.showUpdates) {
            SettingsUpdateSection(
                updateState = state.updateState,
                appVersion = appVersion,
                onCheckForUpdates = {
                    haptics.tapSelection()
                    onCheckForUpdates()
                },
                onDownloadUpdate = { release ->
                    haptics.confirmAction()
                    onDownloadUpdate(release)
                },
                onCancelUpdateDownload = {
                    haptics.tapSelection()
                    onCancelUpdateDownload()
                },
                onInstallUpdate = {
                    haptics.confirmAction()
                    onInstallUpdate()
                },
                onOpenReleaseNotes = { url ->
                    haptics.tapSelection()
                    onOpenWebSettings(url)
                },
            )
        }

        Spacer(Modifier.height(NostosSpacing.xLarge))
        when (val prompt = state.prompt) {
            null -> {
                NostosListAction(
                    text = stringResource(R.string.settings_unpair),
                    onClick = onUnpairClicked,
                    danger = true,
                )
            }

            UnpairPrompt.Confirm -> {
                HelpNotice(
                    title = stringResource(R.string.settings_unpair_confirm_title),
                    body = stringResource(R.string.settings_unpair_confirm_body),
                ) {
                    NostosButton(
                        text = stringResource(R.string.settings_unpair_action),
                        onClick = onUnpairAnyway,
                        style = NostosButtonStyle.Danger,
                    )
                    Spacer(Modifier.height(NostosSpacing.small))
                    NostosButton(
                        text = stringResource(R.string.action_cancel),
                        onClick = onCancelUnpair,
                        style = NostosButtonStyle.Quiet,
                    )
                }
            }

            is UnpairPrompt.PendingChanges -> {
                HelpNotice(
                    title = stringResource(R.string.settings_unpair_sync_title),
                    body =
                        pluralStringResource(
                            R.plurals.settings_unpair_sync_body,
                            prompt.count,
                            prompt.count,
                        ),
                ) {
                    NostosButton(
                        text = stringResource(R.string.settings_sync_first),
                        onClick = onSyncFirst,
                    )
                    Spacer(Modifier.height(NostosSpacing.small))
                    NostosButton(
                        text = stringResource(R.string.settings_unpair_anyway),
                        onClick = onUnpairAnyway,
                        style = NostosButtonStyle.Danger,
                    )
                    Spacer(Modifier.height(NostosSpacing.small))
                    NostosButton(
                        text = stringResource(R.string.action_cancel),
                        onClick = onCancelUnpair,
                        style = NostosButtonStyle.Quiet,
                    )
                }
            }

            UnpairPrompt.Syncing -> {
                HelpNotice(
                    title = stringResource(R.string.settings_unpair_sync_title),
                    body = stringResource(R.string.settings_unpair_syncing),
                ) {
                    SyncProgressLine()
                    Spacer(Modifier.height(NostosSpacing.small))
                    NostosButton(
                        text = stringResource(R.string.action_cancel),
                        onClick = onCancelUnpair,
                        style = NostosButtonStyle.Quiet,
                    )
                }
            }

            is UnpairPrompt.SyncFailed -> {
                val help = errorHelp(prompt.error)
                val title = helpTitleText(help)
                val errorBody = helpBodyText(help)
                HelpNotice(
                    title = title,
                    body = stringResource(R.string.settings_sentence_join, errorBody, stringResource(R.string.settings_unpair_sync_failed)),
                    danger = true,
                ) {
                    NostosButton(
                        text = stringResource(R.string.settings_sync_first),
                        onClick = onSyncFirst,
                    )
                    Spacer(Modifier.height(NostosSpacing.small))
                    NostosButton(
                        text = stringResource(R.string.settings_unpair_anyway),
                        onClick = onUnpairAnyway,
                        style = NostosButtonStyle.Danger,
                    )
                    Spacer(Modifier.height(NostosSpacing.small))
                    NostosButton(
                        text = stringResource(R.string.action_cancel),
                        onClick = onCancelUnpair,
                        style = NostosButtonStyle.Quiet,
                    )
                }
            }

            UnpairPrompt.Unpairing -> {
                HelpNotice(
                    title = stringResource(R.string.settings_unpair),
                    body = stringResource(R.string.settings_unpairing),
                ) {
                    SyncProgressLine()
                }
            }
        }
        if (appVersion != null) {
            Text(
                text = stringResource(R.string.settings_version_line, appVersion),
                modifier = Modifier.padding(top = NostosSpacing.large),
                style = NostosType.detailMuted,
                color = colors.lightText,
            )
        }
    }
}

/** When the phone last synced, and the way to do it now, on one line. */
@Composable
private fun SyncRow(
    lastSync: String,
    syncing: Boolean,
    enabled: Boolean,
    onSyncNow: () -> Unit,
) {
    val colors = NostosTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = NostosSizes.touchTarget),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.settings_last_sync),
                style = NostosType.detailMuted,
                color = colors.muted,
            )
            Text(
                text = lastSync,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.text,
            )
        }
        NostosCompactButton(
            text = stringResource(if (syncing) R.string.settings_syncing else R.string.settings_sync_now),
            onClick = onSyncNow,
            enabled = enabled,
            style = NostosButtonStyle.Outline,
        )
    }
    if (syncing) SyncProgressLine()
}

@Composable
private fun SyncProgressLine() {
    NostosProgressBar()
}

@StringRes
private fun languageLabel(language: AppLanguage): Int =
    when (language) {
        AppLanguage.System -> R.string.settings_language_system
        AppLanguage.English -> R.string.settings_language_english
        AppLanguage.Swedish -> R.string.settings_language_swedish
    }

@Composable
private fun lastSyncText(lastSyncMillis: Long?): String {
    if (lastSyncMillis == null) return stringResource(R.string.settings_never)
    val now = System.currentTimeMillis()
    val locale = LocalConfiguration.current.locales[0]
    val sameDay = isSameDay(lastSyncMillis, now)
    val date = Date(lastSyncMillis)
    return if (sameDay) {
        val time = DateFormat.getTimeInstance(DateFormat.SHORT, locale).format(date)
        stringResource(R.string.settings_today_at, time)
    } else {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale).format(date)
    }
}

private fun isSameDay(
    firstMillis: Long,
    secondMillis: Long,
): Boolean {
    val first = Calendar.getInstance()
    first.timeInMillis = firstMillis
    val second = Calendar.getInstance()
    second.timeInMillis = secondMillis
    return first.get(Calendar.YEAR) == second.get(Calendar.YEAR) &&
        first.get(Calendar.DAY_OF_YEAR) == second.get(Calendar.DAY_OF_YEAR)
}
