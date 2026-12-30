package page.nostos.app.ui.screens.settings

import android.text.format.Formatter
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import page.nostos.app.R
import page.nostos.app.ui.components.HelpNotice
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosCompactButton
import page.nostos.app.ui.components.NostosProgressBar
import page.nostos.app.ui.components.NostosSettingRow
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.update.AppReleaseInfo
import page.nostos.app.update.AppUpdateError
import page.nostos.app.update.AppUpdateState

/** True while an update waits for the person or runs; plain checks stay in the version row. */
internal fun AppUpdateState.needsAttention(): Boolean =
    when (this) {
        AppUpdateState.Idle, AppUpdateState.UpToDate, AppUpdateState.Checking -> false

        is AppUpdateState.Failed -> release != null && reason != AppUpdateError.CheckFailed

        is AppUpdateState.Available,
        is AppUpdateState.Downloading,
        is AppUpdateState.Verifying,
        is AppUpdateState.ReadyToInstall,
        -> true
    }

/** The installed version and, for direct installs, the way to look for a newer one. */
@Composable
internal fun SettingsVersionRow(
    updateState: AppUpdateState?,
    appVersion: String?,
    onCheckForUpdates: () -> Unit,
) {
    NostosSettingRow(
        title =
            if (appVersion != null) {
                stringResource(R.string.settings_version_line, appVersion)
            } else {
                stringResource(R.string.settings_update_app_label)
            },
        supporting =
            when (updateState) {
                AppUpdateState.UpToDate -> stringResource(R.string.settings_update_up_to_date)
                AppUpdateState.Checking -> stringResource(R.string.settings_update_checking)
                is AppUpdateState.Failed -> updateErrorText(updateState.reason)
                else -> null
            },
        painter = painterResource(R.drawable.ic_info),
        stackTrailing = true,
        modifier = Modifier.testTag("settings-update-row"),
        trailing =
            if (updateState != null && !updateState.needsAttention()) {
                {
                    NostosCompactButton(
                        text = stringResource(R.string.settings_update_check),
                        onClick = onCheckForUpdates,
                        enabled = updateState != AppUpdateState.Checking,
                        style = NostosButtonStyle.Outline,
                        modifier = Modifier.testTag("settings-update-check"),
                    )
                }
            } else {
                null
            },
    )
}

/**
 * The app update as one notice at the top of Settings, from "available" to
 * "ready to install". Updates are signed APKs from GitHub Releases.
 */
@Composable
internal fun SettingsUpdateNotice(
    updateState: AppUpdateState,
    onDownloadUpdate: (AppReleaseInfo) -> Unit,
    onCancelUpdateDownload: () -> Unit,
    onInstallUpdate: () -> Unit,
    onOpenReleaseNotes: (String) -> Unit,
) {
    val context = LocalContext.current
    when (updateState) {
        AppUpdateState.Idle, AppUpdateState.UpToDate, AppUpdateState.Checking -> {
            Unit
        }

        is AppUpdateState.Available -> {
            val sizeLabel =
                if (updateState.release.apkSizeBytes > 0L) {
                    Formatter.formatShortFileSize(context, updateState.release.apkSizeBytes)
                } else {
                    null
                }
            val body =
                if (sizeLabel != null) {
                    stringResource(
                        R.string.settings_update_available_body_size,
                        updateState.release.versionName,
                        sizeLabel,
                    )
                } else {
                    stringResource(
                        R.string.settings_update_available_body,
                        updateState.release.versionName,
                    )
                }
            HelpNotice(
                title = stringResource(R.string.settings_update_available_title, updateState.release.versionName),
                body = body,
                modifier = Modifier.testTag("settings-update-available"),
            ) {
                NostosButton(
                    text = stringResource(R.string.settings_update_download),
                    onClick = { onDownloadUpdate(updateState.release) },
                    modifier = Modifier.testTag("settings-update-download"),
                    leadingIcon = painterResource(R.drawable.ic_download),
                )
                Spacer(Modifier.height(NostosSpacing.small))
                NostosButton(
                    text = stringResource(R.string.settings_update_release_notes),
                    onClick = { onOpenReleaseNotes(updateState.release.releaseUrl) },
                    style = NostosButtonStyle.Quiet,
                    modifier = Modifier.testTag("settings-update-notes"),
                )
            }
        }

        is AppUpdateState.Downloading -> {
            val downloaded = Formatter.formatShortFileSize(context, updateState.bytesRead)
            HelpNotice(
                title = stringResource(R.string.settings_update_downloading, updateState.release.versionName),
                body =
                    if (updateState.totalBytes > 0L) {
                        stringResource(
                            R.string.settings_update_downloading_progress,
                            downloaded,
                            Formatter.formatShortFileSize(context, updateState.totalBytes),
                        )
                    } else {
                        downloaded
                    },
                modifier = Modifier.testTag("settings-update-downloading"),
            ) {
                val fraction = updateState.progressFraction
                if (fraction != null) {
                    NostosProgressBar(progress = fraction)
                } else {
                    NostosProgressBar()
                }
                Spacer(Modifier.height(NostosSpacing.small))
                NostosButton(
                    text = stringResource(R.string.action_cancel),
                    onClick = onCancelUpdateDownload,
                    style = NostosButtonStyle.Quiet,
                    modifier = Modifier.testTag("settings-update-cancel"),
                )
            }
        }

        is AppUpdateState.Verifying -> {
            HelpNotice(
                title = stringResource(R.string.settings_update_verifying),
                modifier = Modifier.testTag("settings-update-verifying"),
            ) {
                NostosProgressBar()
            }
        }

        is AppUpdateState.ReadyToInstall -> {
            val body =
                if (updateState.needsInstallPermission) {
                    stringResource(R.string.settings_update_permission_hint)
                } else {
                    stringResource(R.string.settings_update_ready_body, updateState.release.versionName)
                }
            HelpNotice(
                title = stringResource(R.string.settings_update_ready_title, updateState.release.versionName),
                body = body,
                modifier = Modifier.testTag("settings-update-ready"),
            ) {
                NostosButton(
                    text =
                        stringResource(
                            if (updateState.needsInstallPermission) {
                                R.string.settings_update_allow_install
                            } else {
                                R.string.settings_update_install
                            },
                        ),
                    onClick = onInstallUpdate,
                    modifier = Modifier.testTag("settings-update-install"),
                )
            }
        }

        is AppUpdateState.Failed -> {
            HelpNotice(
                title = updateErrorText(updateState.reason),
                danger = true,
                modifier = Modifier.testTag("settings-update-failed"),
            ) {
                NostosButton(
                    text = stringResource(R.string.action_try_again),
                    onClick = { updateState.release?.let(onDownloadUpdate) },
                    style = NostosButtonStyle.Outline,
                    modifier = Modifier.testTag("settings-update-retry"),
                )
            }
        }
    }
}

@Composable
private fun updateErrorText(reason: AppUpdateError): String =
    stringResource(
        when (reason) {
            AppUpdateError.Offline -> R.string.settings_update_error_offline
            AppUpdateError.CheckFailed -> R.string.settings_update_error_check
            AppUpdateError.DownloadFailed -> R.string.settings_update_error_download
            AppUpdateError.ChecksumMismatch -> R.string.settings_update_error_checksum
            AppUpdateError.InstallFailed -> R.string.settings_update_error_install
        },
    )
