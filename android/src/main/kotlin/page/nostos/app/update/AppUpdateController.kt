package page.nostos.app.update

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.edit
import androidx.core.net.toUri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import page.nostos.shared.util.LocalClock
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * Checks GitHub Releases for newer signed Nostos APKs, downloads them with
 * streaming SHA-256 verification, and hands verified APKs to Android's package
 * installer via [FileProvider].
 *
 * Uses its own unauthenticated [OkHttpClient] so the paired Nostos device
 * token is never sent to GitHub.
 */
class AppUpdateController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val currentVersionName: String,
    private val isOnline: () -> Boolean = { true },
    private val clock: LocalClock = LocalClock.System,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val enabled: Boolean = true,
    private val releasesUrl: String = GITHUB_RELEASES_URL,
    private val httpClient: OkHttpClient = defaultUpdateHttpClient(),
) {
    private val appContext = context.applicationContext
    private val prefs by lazy {
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }
    private val updatesDir: File
        get() = File(appContext.cacheDir, UPDATES_DIR_NAME)

    private val mutableState = MutableStateFlow<AppUpdateState>(AppUpdateState.Idle)
    val state: StateFlow<AppUpdateState> = mutableState.asStateFlow()

    private var activeJob: Job? = null

    /** Deletes any previously downloaded APK whose version is now installed or older. */
    fun cleanupStaleApks() {
        val current = AppVersion.parse(currentVersionName) ?: return
        scope.launch(ioDispatcher) {
            val dir = updatesDir
            if (!dir.isDirectory) return@launch
            dir.listFiles()?.forEach { file ->
                if (file.name.endsWith(".part")) {
                    file.delete()
                } else if (file.name.endsWith(".apk")) {
                    val version =
                        AppVersion.parse(
                            file.name
                                .removePrefix("nostos-android-")
                                .removeSuffix(".apk"),
                        )
                    if (version == null || version <= current) {
                        file.delete()
                    }
                }
            }
        }
    }

    /**
     * Checks for a newer release.
     *
     * Background checks (`manual = false`) run at most once every 12 hours and
     * fail quietly so reading is never interrupted.
     */
    fun checkForUpdates(manual: Boolean = true) {
        if (!enabled) return
        val current = AppVersion.parse(currentVersionName) ?: return
        val existing = mutableState.value
        if (existing is AppUpdateState.Downloading || existing is AppUpdateState.Verifying) return
        if (!manual) {
            val lastChecked = prefs.getLong(KEY_LAST_CHECK_MILLIS, 0L)
            if (clock.nowMillis() - lastChecked < AUTO_CHECK_INTERVAL_MILLIS) return
            if (!isOnline()) return
        }
        if (!isOnline()) {
            if (manual) mutableState.value = AppUpdateState.Failed(AppUpdateError.Offline)
            return
        }
        activeJob?.cancel()
        if (manual) {
            mutableState.value = AppUpdateState.Checking
        }
        activeJob =
            scope.launch {
                val result =
                    withContext(ioDispatcher) {
                        fetchLatestRelease(current)
                    }
                when (result) {
                    is CheckOutcome.Found -> {
                        prefs.edit { putLong(KEY_LAST_CHECK_MILLIS, clock.nowMillis()) }
                        val cachedApk = verifiedCachedApk(result.release)
                        mutableState.value =
                            if (cachedApk != null) {
                                AppUpdateState.ReadyToInstall(
                                    release = result.release,
                                    apkFile = cachedApk,
                                    needsInstallPermission = !canRequestPackageInstalls(),
                                )
                            } else {
                                AppUpdateState.Available(result.release)
                            }
                    }

                    CheckOutcome.UpToDate -> {
                        prefs.edit { putLong(KEY_LAST_CHECK_MILLIS, clock.nowMillis()) }
                        if (manual) {
                            mutableState.value = AppUpdateState.UpToDate
                        }
                    }

                    is CheckOutcome.Error -> {
                        if (manual) {
                            mutableState.value = AppUpdateState.Failed(result.reason)
                        }
                    }
                }
            }
    }

    /** Downloads [release], verifies its SHA-256 checksum, and prepares it for install. */
    fun downloadUpdate(release: AppReleaseInfo) {
        if (!enabled) return
        if (!isOnline()) {
            mutableState.value = AppUpdateState.Failed(AppUpdateError.Offline, release)
            return
        }
        if (!GitHubReleaseParser.isAllowedUpdateUrl(release.apkUrl)) {
            mutableState.value = AppUpdateState.Failed(AppUpdateError.DownloadFailed, release)
            return
        }
        activeJob?.cancel()
        mutableState.value = AppUpdateState.Downloading(release, 0L, release.apkSizeBytes)
        activeJob =
            scope.launch {
                val outcome =
                    withContext(ioDispatcher) {
                        performDownloadAndVerify(release)
                    }
                when (outcome) {
                    is DownloadOutcome.Ready -> {
                        mutableState.value =
                            AppUpdateState.ReadyToInstall(
                                release = release,
                                apkFile = outcome.file,
                                needsInstallPermission = !canRequestPackageInstalls(),
                            )
                    }

                    is DownloadOutcome.Failed -> {
                        mutableState.value = AppUpdateState.Failed(outcome.reason, release)
                    }
                }
            }
    }

    /** Cancels an in-flight download and removes its partial file. */
    fun cancelDownload() {
        val current = mutableState.value
        val release =
            when (current) {
                is AppUpdateState.Downloading -> current.release
                is AppUpdateState.Verifying -> current.release
                else -> return
            }
        activeJob?.cancel()
        activeJob = null
        scope.launch(ioDispatcher) {
            File(updatesDir, "${release.apkName}.part").delete()
        }
        mutableState.value = AppUpdateState.Available(release)
    }

    /** Refreshes `needsInstallPermission` after the user returns from system settings. */
    fun refreshInstallPermission() {
        val current = mutableState.value
        if (current is AppUpdateState.ReadyToInstall) {
            val needsPermission = !canRequestPackageInstalls()
            if (current.needsInstallPermission != needsPermission) {
                mutableState.value = current.copy(needsInstallPermission = needsPermission)
            }
        }
    }

    /**
     * Launches Android's package installer for the verified APK, or opens the
     * system "Install unknown apps" permission screen when not yet granted.
     */
    fun installUpdate(launcherContext: Context = appContext) {
        val current = mutableState.value as? AppUpdateState.ReadyToInstall ?: return
        if (!current.apkFile.isFile) {
            mutableState.value = AppUpdateState.Available(current.release)
            return
        }
        if (!canRequestPackageInstalls()) {
            mutableState.value = current.copy(needsInstallPermission = true)
            val intent =
                Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    "package:${appContext.packageName}".toUri(),
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { launcherContext.startActivity(intent) }.onFailure {
                mutableState.value = AppUpdateState.Failed(AppUpdateError.InstallFailed, current.release)
            }
            return
        }
        mutableState.value = current.copy(needsInstallPermission = false)
        val uri =
            runCatching {
                FileProvider.getUriForFile(
                    appContext,
                    "${appContext.packageName}.fileprovider",
                    current.apkFile,
                )
            }.getOrNull()
        if (uri == null) {
            mutableState.value = AppUpdateState.Failed(AppUpdateError.InstallFailed, current.release)
            return
        }
        val installIntent =
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, APK_MIME_TYPE)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { launcherContext.startActivity(installIntent) }.onFailure {
            mutableState.value = AppUpdateState.Failed(AppUpdateError.InstallFailed, current.release)
        }
    }

    private fun canRequestPackageInstalls(): Boolean =
        runCatching { appContext.packageManager.canRequestPackageInstalls() }.getOrDefault(true)

    private sealed interface CheckOutcome {
        data class Found(
            val release: AppReleaseInfo,
        ) : CheckOutcome

        data object UpToDate : CheckOutcome

        data class Error(
            val reason: AppUpdateError,
        ) : CheckOutcome
    }

    private sealed interface DownloadOutcome {
        data class Ready(
            val file: File,
        ) : DownloadOutcome

        data class Failed(
            val reason: AppUpdateError,
        ) : DownloadOutcome
    }

    private fun fetchLatestRelease(currentVersion: AppVersion): CheckOutcome {
        val request =
            Request
                .Builder()
                .url(releasesUrl)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "Nostos-Android/$currentVersionName")
                .build()
        return try {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return CheckOutcome.Error(AppUpdateError.CheckFailed)
                }
                val body = response.body?.string().orEmpty()
                val update = GitHubReleaseParser.selectLatestUpdate(body, currentVersion)
                if (update != null) CheckOutcome.Found(update) else CheckOutcome.UpToDate
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: IOException) {
            CheckOutcome.Error(if (isOnline()) AppUpdateError.CheckFailed else AppUpdateError.Offline)
        } catch (_: Throwable) {
            CheckOutcome.Error(AppUpdateError.CheckFailed)
        }
    }

    private suspend fun verifiedCachedApk(release: AppReleaseInfo): File? =
        withContext(ioDispatcher) {
            val existing = File(updatesDir, release.apkName)
            if (!existing.isFile || existing.length() <= 0L) return@withContext null
            val expectedHash = resolveExpectedSha256(release) ?: return@withContext null
            val actualHash = sha256OfFile(existing)
            if (actualHash.equals(expectedHash, ignoreCase = true)) {
                existing
            } else {
                existing.delete()
                null
            }
        }

    private suspend fun performDownloadAndVerify(release: AppReleaseInfo): DownloadOutcome {
        val dir = updatesDir
        if (!dir.exists() && !dir.mkdirs()) {
            return DownloadOutcome.Failed(AppUpdateError.DownloadFailed)
        }
        val partFile = File(dir, "${release.apkName}.part")
        val finalFile = File(dir, release.apkName)
        partFile.delete()
        val request =
            Request
                .Builder()
                .url(release.apkUrl)
                .header("User-Agent", "Nostos-Android/$currentVersionName")
                .build()
        val actualSha256 =
            try {
                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        return DownloadOutcome.Failed(AppUpdateError.DownloadFailed)
                    }
                    val finalUrl = response.request.url.toString()
                    if (!GitHubReleaseParser.isAllowedUpdateUrl(finalUrl)) {
                        return DownloadOutcome.Failed(AppUpdateError.DownloadFailed)
                    }
                    val body = response.body ?: return DownloadOutcome.Failed(AppUpdateError.DownloadFailed)
                    val total =
                        body.contentLength().takeIf { it > 0L }
                            ?: release.apkSizeBytes
                    val digest = MessageDigest.getInstance("SHA-256")
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var readTotal = 0L
                    var lastPublished = 0L
                    body.byteStream().use { input ->
                        partFile.outputStream().use { output ->
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val count = input.read(buffer)
                                if (count < 0) break
                                output.write(buffer, 0, count)
                                digest.update(buffer, 0, count)
                                readTotal += count
                                if (readTotal - lastPublished >= PROGRESS_STEP_BYTES || readTotal == total) {
                                    lastPublished = readTotal
                                    mutableState.value = AppUpdateState.Downloading(release, readTotal, total)
                                }
                            }
                        }
                    }
                    digest.digest().joinToString("") { "%02x".format(it) }
                }
            } catch (cancellation: CancellationException) {
                partFile.delete()
                throw cancellation
            } catch (_: IOException) {
                partFile.delete()
                return DownloadOutcome.Failed(
                    if (isOnline()) AppUpdateError.DownloadFailed else AppUpdateError.Offline,
                )
            } catch (_: Throwable) {
                partFile.delete()
                return DownloadOutcome.Failed(AppUpdateError.DownloadFailed)
            }

        mutableState.value = AppUpdateState.Verifying(release)
        val expectedSha256 = resolveExpectedSha256(release)
        if (expectedSha256 == null || !actualSha256.equals(expectedSha256, ignoreCase = true)) {
            partFile.delete()
            return DownloadOutcome.Failed(AppUpdateError.ChecksumMismatch)
        }
        finalFile.delete()
        if (!partFile.renameTo(finalFile)) {
            partFile.delete()
            return DownloadOutcome.Failed(AppUpdateError.DownloadFailed)
        }
        return DownloadOutcome.Ready(finalFile)
    }

    private fun resolveExpectedSha256(release: AppReleaseInfo): String? {
        release.expectedSha256?.let { return it }
        val url = release.checksumUrl?.takeIf { GitHubReleaseParser.isAllowedUpdateUrl(it) } ?: return null
        val request =
            Request
                .Builder()
                .url(url)
                .header("User-Agent", "Nostos-Android/$currentVersionName")
                .build()
        return try {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val body = response.body?.string().orEmpty()
                GitHubReleaseParser.parseSha256ForFile(body, release.apkName)
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun sha256OfFile(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        file.inputStream().use { input ->
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        const val GITHUB_RELEASES_URL =
            "https://api.github.com/repos/Christian-Gennari/nostos-mobile/releases?per_page=10"
        private const val PREFS_NAME = "nostos_app_update"
        private const val KEY_LAST_CHECK_MILLIS = "last_check_millis"
        private const val UPDATES_DIR_NAME = "app_updates"
        private const val APK_MIME_TYPE = "application/vnd.android.package-archive"
        private const val AUTO_CHECK_INTERVAL_MILLIS = 12L * 60L * 60L * 1000L
        private const val PROGRESS_STEP_BYTES = 64L * 1024L

        private fun defaultUpdateHttpClient(): OkHttpClient =
            OkHttpClient
                .Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .build()
    }
}
