package page.nostos.app.update

import android.app.Application
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import page.nostos.shared.util.LocalClock
import java.io.File
import java.security.MessageDigest

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AppUpdateControllerTest {
    private val context = RuntimeEnvironment.getApplication()

    private fun fakeClient(responder: (String) -> Pair<Int, ByteArray>): OkHttpClient =
        OkHttpClient
            .Builder()
            .addInterceptor(
                Interceptor { chain ->
                    val request = chain.request()
                    val (code, bytes) = responder(request.url.toString())
                    Response
                        .Builder()
                        .request(request)
                        .protocol(Protocol.HTTP_1_1)
                        .code(code)
                        .message(if (code == 200) "OK" else "Error")
                        .body(bytes.toResponseBody("application/octet-stream".toMediaType()))
                        .build()
                },
            ).build()

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest
            .getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it) }

    private fun releasesPayload(
        tag: String,
        apkName: String,
        apkSize: Long,
        digest: String? = null,
    ): String {
        val digestLine = if (digest != null) """"digest": "sha256:$digest",""" else ""
        return """
            [
              {
                "tag_name": "$tag",
                "draft": false,
                "prerelease": true,
                "html_url": "https://github.com/Christian-Gennari/nostos-mobile/releases/tag/$tag",
                "assets": [
                  {
                    "name": "$apkName",
                    "size": $apkSize,
                    $digestLine
                    "browser_download_url": "https://github.com/Christian-Gennari/nostos-mobile/releases/download/$tag/$apkName"
                  },
                  {
                    "name": "SHA256SUMS.txt",
                    "size": 120,
                    "browser_download_url": "https://github.com/Christian-Gennari/nostos-mobile/releases/download/$tag/SHA256SUMS.txt"
                  }
                ]
              }
            ]
            """.trimIndent()
    }

    @Test
    fun checksDownloadsVerifiesChecksumAndMarksReadyToInstall() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val apkBytes = "signed-apk-payload-bytes".encodeToByteArray()
            val apkHash = sha256Hex(apkBytes)
            val apkName = "nostos-android-0.1.0-alpha.15.apk"
            val payload = releasesPayload("v0.1.0-alpha.15", apkName, apkBytes.size.toLong())
            val sums = "$apkHash  $apkName\n"
            val client =
                fakeClient { url ->
                    when {
                        url.contains("/releases?") -> 200 to payload.encodeToByteArray()
                        url.endsWith("SHA256SUMS.txt") -> 200 to sums.encodeToByteArray()
                        url.endsWith(apkName) -> 200 to apkBytes
                        else -> 404 to ByteArray(0)
                    }
                }
            val controller =
                AppUpdateController(
                    context = context,
                    scope = TestScope(dispatcher),
                    currentVersionName = "0.1.0-alpha.14",
                    isOnline = { true },
                    clock = LocalClock { 1_000_000L },
                    ioDispatcher = dispatcher,
                    httpClient = client,
                )

            controller.checkForUpdates(manual = true)
            advanceUntilIdle()
            val available = controller.state.value as AppUpdateState.Available
            assertEquals("0.1.0-alpha.15", available.release.versionName)

            controller.downloadUpdate(available.release)
            advanceUntilIdle()
            val ready = controller.state.value as AppUpdateState.ReadyToInstall
            assertEquals("0.1.0-alpha.15", ready.release.versionName)
            assertTrue(ready.apkFile.isFile)
            assertEquals(apkBytes.size.toLong(), ready.apkFile.length())
        }

    @Test
    fun rejectsAndDeletesDownloadOnSha256Mismatch() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val apkBytes = "tampered-apk-bytes".encodeToByteArray()
            val wrongHash = "0".repeat(64)
            val apkName = "nostos-android-0.1.0-alpha.16.apk"
            val payload = releasesPayload("v0.1.0-alpha.16", apkName, apkBytes.size.toLong(), digest = wrongHash)
            val client =
                fakeClient { url ->
                    when {
                        url.contains("/releases?") -> 200 to payload.encodeToByteArray()
                        url.endsWith(apkName) -> 200 to apkBytes
                        else -> 404 to ByteArray(0)
                    }
                }
            val controller =
                AppUpdateController(
                    context = context,
                    scope = TestScope(dispatcher),
                    currentVersionName = "0.1.0-alpha.14",
                    isOnline = { true },
                    clock = LocalClock { 2_000_000L },
                    ioDispatcher = dispatcher,
                    httpClient = client,
                )

            controller.checkForUpdates(manual = true)
            advanceUntilIdle()
            val available = controller.state.value as AppUpdateState.Available

            controller.downloadUpdate(available.release)
            advanceUntilIdle()
            val failed = controller.state.value as AppUpdateState.Failed
            assertEquals(AppUpdateError.ChecksumMismatch, failed.reason)
            assertFalse(File(context.cacheDir, "app_updates/$apkName").exists())
            assertFalse(File(context.cacheDir, "app_updates/$apkName.part").exists())
        }

    @Test
    fun backgroundCheckIsQuietOfflineAndCleanupRemovesOldApks() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val updatesDir = File(context.cacheDir, "app_updates").apply { mkdirs() }
            val oldApk = File(updatesDir, "nostos-android-0.1.0-alpha.14.apk").apply { writeText("old") }
            val part = File(updatesDir, "nostos-android-0.1.0-alpha.15.apk.part").apply { writeText("partial") }
            val newerApk = File(updatesDir, "nostos-android-0.1.0-alpha.15.apk").apply { writeText("new") }

            val controller =
                AppUpdateController(
                    context = context,
                    scope = TestScope(dispatcher),
                    currentVersionName = "0.1.0-alpha.14",
                    isOnline = { false },
                    clock = LocalClock { 50_000_000L },
                    ioDispatcher = dispatcher,
                    httpClient = fakeClient { 500 to ByteArray(0) },
                )

            controller.cleanupStaleApks()
            controller.checkForUpdates(manual = false)
            advanceUntilIdle()
            assertEquals(AppUpdateState.Idle, controller.state.value)
            assertFalse(oldApk.exists())
            assertFalse(part.exists())
            assertTrue(newerApk.exists())

            controller.checkForUpdates(manual = true)
            advanceUntilIdle()
            assertEquals(AppUpdateState.Failed(AppUpdateError.Offline), controller.state.value)
        }
}
