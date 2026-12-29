package page.nostos.app.ui.screens.settings

import android.text.format.Formatter
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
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
import page.nostos.app.ui.components.NostosListAction
import page.nostos.app.ui.components.NostosProgressBar
import page.nostos.app.ui.components.QuietNotice
import page.nostos.app.ui.components.SectionHeading
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.app.update.AppReleaseInfo
import page.nostos.app.update.AppUpdateError
import page.nostos.app.update.AppUpdateState

/**
 * Settings section for checking, downloading, verifying, and installing
 * signed Nostos APK updates from GitHub Releases.
 */
@Composable
internal fun SettingsUpdateSection(
    updateState: AppUpdateState,
    appVersion: String?,
    onCheckForUpdates: () -> Unit,
    onDownloadUpdate: (AppReleaseInfo) -> Unit,
    onCancelUpdateDownload: () -> Unit,
    onInstallUpdate: () -> Unit,
    onOpenReleaseNotes: (String) -> Unit,
) {
    val colors = NostosTheme.colors
    val context = LocalContext.current
    SectionHeading(text = stringResource(R.string.settings_section_updates))
    when (updateState) {
        AppUpdateState.Idle, AppUpdateState.UpToDate -> {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = NostosSizes.touchTarget)
                        .testTag("settings-update-row"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = NostosSpacing.medium)) {
                    Text(
                        text =
                            if (updateState == AppUpdateState.UpToDate) {
                                stringResource(R.string.settings_update_up_to_date)
                            } else {
                                stringResource(R.string.settings_update_app_label)
                            },
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.text,
                    )
                    if (appVersion != null) {
                        Text(
                            text = stringResource(R.string.settings_version_line, appVersion),
                            style = NostosType.detailMuted,
                            color = colors.muted,
                        )
                    }
                }
                NostosCompactButton(
                    text = stringResource(R.string.settings_update_check),
                    onClick = onCheckForUpdates,
                    style = NostosButtonStyle.Outline,
                    modifier = Modifier.testTag("settings-update-check"),
                )
            }
        }

        AppUpdateState.Checking -> {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = NostosSpacing.small)
                        .testTag("settings-update-checking"),
            ) {
                Text(
                    text = stringResource(R.string.settings_update_checking),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.muted,
                )
                Spacer(Modifier.height(NostosSpacing.small))
                NostosProgressBar()
            }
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
                NostosListAction(
                    text = stringResource(R.string.settings_update_release_notes),
                    onClick = { onOpenReleaseNotes(updateState.release.releaseUrl) },
                    trailing = painterResource(R.drawable.ic_arrow_up_right),
                    modifier = Modifier.testTag("settings-update-notes"),
                )
            }
        }

        is AppUpdateState.Downloading -> {
            val downloaded = Formatter.formatShortFileSize(context, updateState.bytesRead)
            val detail =
                if (updateState.totalBytes > 0L) {
                    val total = Formatter.formatShortFileSize(context, updateState.totalBytes)
                    stringResource(R.string.settings_update_downloading_progress, downloaded, total)
                } else {
                    stringResource(R.string.settings_update_downloading, updateState.release.versionName)
                }
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = NostosSpacing.small)
                        .testTag("settings-update-downloading"),
            ) {
                Text(
                    text = stringResource(R.string.settings_update_downloading, updateState.release.versionName),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.text,
                )
                Text(
                    text = detail,
                    modifier = Modifier.padding(top = NostosSpacing.xSmall),
                    style = NostosType.detailMuted,
                    color = colors.muted,
                )
                Spacer(Modifier.height(NostosSpacing.small))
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
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = NostosSpacing.small)
                        .testTag("settings-update-verifying"),
            ) {
                Text(
                    text = stringResource(R.string.settings_update_verifying),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.muted,
                )
                Spacer(Modifier.height(NostosSpacing.small))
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
            val message =
                when (updateState.reason) {
                    AppUpdateError.Offline -> stringResource(R.string.settings_update_error_offline)
                    AppUpdateError.CheckFailed -> stringResource(R.string.settings_update_error_check)
                    AppUpdateError.DownloadFailed -> stringResource(R.string.settings_update_error_download)
                    AppUpdateError.ChecksumMismatch -> stringResource(R.string.settings_update_error_checksum)
                    AppUpdateError.InstallFailed -> stringResource(R.string.settings_update_error_install)
                }
            QuietNotice(text = message)
            Spacer(Modifier.height(NostosSpacing.small))
            NostosButton(
                text = stringResource(R.string.action_try_again),
                onClick = {
                    val release = updateState.release
                    if (release != null && updateState.reason != AppUpdateError.CheckFailed) {
                        onDownloadUpdate(release)
                    } else {
                        onCheckForUpdates()
                    }
                },
                style = NostosButtonStyle.Outline,
                modifier = Modifier.testTag("settings-update-retry"),
            )
        }
    }
}
