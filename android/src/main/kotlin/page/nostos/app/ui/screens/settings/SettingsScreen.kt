package page.nostos.app.ui.screens.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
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
import page.nostos.app.ui.components.HelpTextNotice
import page.nostos.app.ui.components.LineDivider
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosCompactButton
import page.nostos.app.ui.components.NostosDialog
import page.nostos.app.ui.components.NostosMenuItem
import page.nostos.app.ui.components.NostosProgressBar
import page.nostos.app.ui.components.NostosScreen
import page.nostos.app.ui.components.NostosSettingRow
import page.nostos.app.ui.components.NostosSwitch
import page.nostos.app.ui.components.NostosValueRow
import page.nostos.app.ui.components.QuietNotice
import page.nostos.app.ui.components.ScreenTitle
import page.nostos.app.ui.components.SectionHeading
import page.nostos.app.ui.components.SettingRowMark
import page.nostos.app.ui.components.errorHelp
import page.nostos.app.ui.components.helpBodyText
import page.nostos.app.ui.components.helpTitleText
import page.nostos.app.ui.components.rememberNostosHaptics
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.app.update.AppReleaseInfo
import page.nostos.shared.auth.AccountState
import page.nostos.shared.protocol.NostosError
import page.nostos.shared.repository.AudioDefaults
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
    onSkipBackwardSecondsSelect: (Int) -> Unit = {},
    onSkipForwardSecondsSelect: (Int) -> Unit = {},
    onLanguageSelect: (AppLanguage) -> Unit = {},
    onOpenBilling: (() -> Unit)? = null,
    onOpenWebSettings: (String) -> Unit = {},
    onCheckForUpdates: () -> Unit = {},
    onDownloadUpdate: (AppReleaseInfo) -> Unit = {},
    onCancelUpdateDownload: () -> Unit = {},
    onInstallUpdate: () -> Unit = {},
    onPagePhotosToAiChange: (Boolean) -> Unit = {},
) {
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

        if (state.showUpdates && state.updateState.needsAttention()) {
            Spacer(Modifier.height(NostosSpacing.large))
            SettingsUpdateNotice(
                updateState = state.updateState,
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

        SectionHeading(text = stringResource(R.string.settings_section_account))
        AccountRows(state = state, onSyncNow = onSyncNow, onOpenBilling = onOpenBilling)

        SettingsGroup(title = stringResource(R.string.settings_section_appearance)) {
            AppThemeSwatchPicker(
                selected = state.theme,
                onSelect = { mode ->
                    haptics.tapSelection()
                    onThemeSelect(mode)
                },
                modifier = Modifier.padding(bottom = NostosSpacing.small),
            )
            NostosValueRow(
                label = stringResource(R.string.settings_section_language),
                value = stringResource(languageLabel(state.language)),
                painter = painterResource(R.drawable.ic_globe),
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
        }

        SettingsGroup(title = stringResource(R.string.settings_section_listening)) {
            SkipLengthRow(
                label = stringResource(R.string.player_skip_backward_setting),
                seconds = state.skipBackwardSeconds,
                painter = painterResource(R.drawable.ic_rewind_seconds),
                onSelect = onSkipBackwardSecondsSelect,
                modifier = Modifier.testTag("settings-skip-backward"),
            )
            SkipLengthRow(
                label = stringResource(R.string.player_skip_forward_setting),
                seconds = state.skipForwardSeconds,
                painter = painterResource(R.drawable.ic_forward_seconds),
                onSelect = onSkipForwardSecondsSelect,
                modifier = Modifier.testTag("settings-skip-forward"),
            )
        }

        state.pagePhotosToAi?.let { allowed ->
            SettingsGroup(title = stringResource(R.string.settings_section_paper)) {
                NostosSettingRow(
                    title = stringResource(R.string.settings_page_photos),
                    supporting = stringResource(R.string.settings_page_photos_hint),
                    painter = painterResource(R.drawable.ic_camera),
                    modifier =
                        Modifier
                            .testTag("settings-page-photos")
                            .toggleable(
                                value = allowed,
                                role = Role.Switch,
                                onValueChange = {
                                    haptics.tapSelection()
                                    onPagePhotosToAiChange(it)
                                },
                            ),
                ) {
                    NostosSwitch(checked = allowed, onCheckedChange = null)
                }
            }
        }

        SettingsGroup(title = stringResource(R.string.settings_section_storage)) {
            NostosSettingRow(
                title = stringResource(R.string.downloads_wifi_only),
                supporting = stringResource(R.string.downloads_wifi_only_hint),
                painter = painterResource(R.drawable.ic_wifi),
                modifier =
                    Modifier.toggleable(
                        value = state.wifiOnlyDownloads,
                        role = Role.Switch,
                        onValueChange = {
                            haptics.tapSelection()
                            onWifiOnlyChange(it)
                        },
                    ),
            ) {
                NostosSwitch(checked = state.wifiOnlyDownloads, onCheckedChange = null)
            }
            NostosSettingRow(
                title = stringResource(R.string.settings_downloads_and_storage),
                painter = painterResource(R.drawable.ic_download),
                onClick = onOpenDownloads,
            ) {
                SettingRowMark(painterResource(R.drawable.ic_caret_right))
            }
        }

        SettingsGroup(title = stringResource(R.string.settings_section_more)) {
            WebSettingsRows(
                links = state.webSettings,
                feedbackUrl = state.feedbackUrl,
                onOpenUrl = { url ->
                    haptics.tapSelection()
                    onOpenWebSettings(url)
                },
            )
            if (appVersion != null || state.showUpdates) {
                SettingsVersionRow(
                    updateState = state.updateState.takeIf { state.showUpdates },
                    appVersion = appVersion,
                    onCheckForUpdates = {
                        haptics.tapSelection()
                        onCheckForUpdates()
                    },
                )
            }
            NostosSettingRow(
                title = stringResource(R.string.settings_unpair),
                painter = painterResource(R.drawable.ic_sign_out),
                danger = true,
                onClick = onUnpairClicked,
                modifier = Modifier.testTag("settings-sign-out"),
            )
        }
    }
    state.prompt?.let { prompt ->
        UnpairDialog(
            prompt = prompt,
            onCancel = onCancelUnpair,
            onSyncFirst = onSyncFirst,
            onUnpairAnyway = onUnpairAnyway,
        )
    }
}

/** One group of settings: a hairline, its name and its rows. */
@Composable
private fun SettingsGroup(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        LineDivider(modifier = Modifier.padding(top = NostosSpacing.medium))
        SectionHeading(text = title)
        content()
    }
}

/** How far one of the audiobook player's skip buttons moves. */
@Composable
private fun SkipLengthRow(
    label: String,
    seconds: Int,
    painter: Painter,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberNostosHaptics()
    NostosValueRow(
        label = label,
        value = pluralStringResource(R.plurals.player_skip_seconds_option, seconds, seconds),
        painter = painter,
        modifier = modifier,
    ) { close ->
        AudioDefaults.SKIP_OPTIONS_SECONDS.forEach { option ->
            NostosMenuItem(
                text = pluralStringResource(R.plurals.player_skip_seconds_option, option, option),
                onClick = {
                    close()
                    haptics.tapSelection()
                    onSelect(option)
                },
                selected = seconds == option,
            )
        }
    }
}

/** Which library this phone uses, when it last synced, and the plan. */
@Composable
private fun AccountRows(
    state: SettingsUiState,
    onSyncNow: () -> Unit,
    onOpenBilling: (() -> Unit)?,
) {
    val account = state.account
    val isCloud = isNostosCloudOrigin(account?.origin)
    val signedOut =
        state.reconnect == ReconnectReason.SignedOutByServer ||
            account?.state == AccountState.SignedOutByServer
    NostosSettingRow(
        title =
            when {
                isCloud -> stringResource(R.string.account_menu_cloud_name)
                account?.origin != null -> formatOriginHost(account.origin) ?: account.origin
                else -> stringResource(R.string.settings_not_connected)
            },
        supporting = if (signedOut) stringResource(R.string.settings_signed_out) else account?.deviceName,
        painter = painterResource(if (isCloud) R.drawable.ic_cloud else R.drawable.ic_hard_drives),
    )
    val lastSync = lastSyncText(account?.lastSyncAtMillis)
    val waiting =
        if (state.pendingChanges > 0) {
            pluralStringResource(R.plurals.settings_changes_waiting, state.pendingChanges, state.pendingChanges)
        } else {
            null
        }
    NostosSettingRow(
        title = stringResource(R.string.settings_last_sync),
        supporting =
            when {
                state.syncing -> stringResource(R.string.settings_syncing)
                waiting != null -> "$lastSync\n$waiting"
                else -> lastSync
            },
        painter = painterResource(R.drawable.ic_refresh),
        stackTrailing = true,
    ) {
        NostosCompactButton(
            text = stringResource(R.string.settings_sync_now),
            onClick = onSyncNow,
            enabled = !state.syncing && state.reconnect == null,
            style = NostosButtonStyle.Outline,
        )
    }
    if (isCloud && onOpenBilling != null) {
        NostosSettingRow(
            title = stringResource(R.string.account_menu_billing),
            painter = painterResource(R.drawable.ic_credit_card),
            onClick = onOpenBilling,
        ) {
            SettingRowMark(painterResource(R.drawable.ic_arrow_up_right))
        }
    }
}

/** Every step of signing out, in one dialog above the settings. */
@Composable
private fun UnpairDialog(
    prompt: UnpairPrompt,
    onCancel: () -> Unit,
    onSyncFirst: () -> Unit,
    onUnpairAnyway: () -> Unit,
) {
    when (prompt) {
        UnpairPrompt.Confirm -> {
            NostosDialog(
                title = stringResource(R.string.settings_unpair_confirm_title),
                body = stringResource(R.string.settings_unpair_confirm_body),
                confirmText = stringResource(R.string.settings_unpair_action),
                onConfirm = onUnpairAnyway,
                onDismiss = onCancel,
                danger = true,
            )
        }

        is UnpairPrompt.PendingChanges -> {
            SyncFirstDialog(
                title = stringResource(R.string.settings_unpair_sync_title),
                body = pluralStringResource(R.plurals.settings_unpair_sync_body, prompt.count, prompt.count),
                onCancel = onCancel,
                onSyncFirst = onSyncFirst,
                onUnpairAnyway = onUnpairAnyway,
            )
        }

        is UnpairPrompt.SyncFailed -> {
            val help = errorHelp(prompt.error)
            SyncFirstDialog(
                title = helpTitleText(help),
                body =
                    stringResource(
                        R.string.settings_sentence_join,
                        helpBodyText(help),
                        stringResource(R.string.settings_unpair_sync_failed),
                    ),
                onCancel = onCancel,
                onSyncFirst = onSyncFirst,
                onUnpairAnyway = onUnpairAnyway,
            )
        }

        UnpairPrompt.Syncing -> {
            NostosDialog(
                title = stringResource(R.string.settings_unpair_sync_title),
                body = stringResource(R.string.settings_unpair_syncing),
                confirmText = stringResource(R.string.settings_unpair_action),
                onConfirm = {},
                onDismiss = onCancel,
                danger = true,
                confirmEnabled = false,
            ) {
                NostosProgressBar()
            }
        }

        UnpairPrompt.Unpairing -> {
            NostosDialog(
                title = stringResource(R.string.settings_unpair_confirm_title),
                body = stringResource(R.string.settings_unpairing),
                confirmText = stringResource(R.string.settings_unpair_action),
                onConfirm = {},
                onDismiss = {},
                danger = true,
                busy = true,
            ) {
                NostosProgressBar()
            }
        }
    }
}

@Composable
private fun SyncFirstDialog(
    title: String,
    body: String,
    onCancel: () -> Unit,
    onSyncFirst: () -> Unit,
    onUnpairAnyway: () -> Unit,
) {
    NostosDialog(
        title = title,
        body = body,
        confirmText = stringResource(R.string.settings_sync_first),
        onConfirm = onSyncFirst,
        onDismiss = onCancel,
    ) {
        NostosButton(
            text = stringResource(R.string.settings_unpair_anyway),
            onClick = onUnpairAnyway,
            style = NostosButtonStyle.Danger,
        )
    }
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
