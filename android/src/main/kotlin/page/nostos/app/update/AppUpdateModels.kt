package page.nostos.app.update

import java.io.File

/** Metadata for one downloadable Android release published on GitHub Releases. */
data class AppReleaseInfo(
    val versionName: String,
    val tagName: String,
    val releaseUrl: String,
    val apkName: String,
    val apkUrl: String,
    val apkSizeBytes: Long,
    val expectedSha256: String?,
    val checksumUrl: String?,
    val isPrerelease: Boolean,
)

/** Reasons an update check, download, checksum check, or install handoff failed. */
enum class AppUpdateError {
    Offline,
    CheckFailed,
    DownloadFailed,
    ChecksumMismatch,
    InstallFailed,
}

/** One immutable snapshot of the in-app updater flow. */
sealed interface AppUpdateState {
    data object Idle : AppUpdateState

    data object Checking : AppUpdateState

    data object UpToDate : AppUpdateState

    data class Available(
        val release: AppReleaseInfo,
    ) : AppUpdateState

    data class Downloading(
        val release: AppReleaseInfo,
        val bytesRead: Long,
        val totalBytes: Long,
    ) : AppUpdateState {
        val progressFraction: Float?
            get() =
                if (totalBytes > 0L) {
                    (bytesRead.toDouble() / totalBytes.toDouble()).toFloat().coerceIn(0f, 1f)
                } else {
                    null
                }
    }

    data class Verifying(
        val release: AppReleaseInfo,
    ) : AppUpdateState

    data class ReadyToInstall(
        val release: AppReleaseInfo,
        val apkFile: File,
        val needsInstallPermission: Boolean = false,
    ) : AppUpdateState

    data class Failed(
        val reason: AppUpdateError,
        val release: AppReleaseInfo? = null,
    ) : AppUpdateState
}

/** Returns the version name when a newer release is known to be ready or downloadable. */
fun AppUpdateState.availableVersionName(): String? =
    when (this) {
        is AppUpdateState.Available -> release.versionName
        is AppUpdateState.Downloading -> release.versionName
        is AppUpdateState.Verifying -> release.versionName
        is AppUpdateState.ReadyToInstall -> release.versionName
        else -> null
    }
