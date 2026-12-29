package page.nostos.app.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppVersionAndParserTest {
    @Test
    fun parsesAndOrdersSemVerAndPrereleasesNumerically() {
        val alpha9 = AppVersion.parse("v0.1.0-alpha.9")!!
        val alpha13 = AppVersion.parse("0.1.0-alpha.13")!!
        val alpha14 = AppVersion.parse("v0.1.0-alpha.14+build.99")!!
        val beta1 = AppVersion.parse("0.1.0-beta.1")!!
        val rc1 = AppVersion.parse("0.1.0-rc.1")!!
        val stable = AppVersion.parse("0.1.0")!!
        val nextPatch = AppVersion.parse("0.1.1")!!

        assertTrue(alpha9 < alpha13)
        assertTrue(alpha13 < alpha14)
        assertTrue(alpha14 < beta1)
        assertTrue(beta1 < rc1)
        assertTrue(rc1 < stable)
        assertTrue(stable < nextPatch)

        assertTrue(alpha14.isPrerelease)
        assertFalse(stable.isPrerelease)
        assertEquals("0.1.0-alpha.14", alpha14.toString())
        assertNull(AppVersion.parse(""))
        assertNull(AppVersion.parse("not-a-version"))
    }

    @Test
    fun allowsOnlyHttpsOfficialGitHubHosts() {
        assertTrue(GitHubReleaseParser.isAllowedUpdateUrl("https://api.github.com/repos/Christian-Gennari/nostos-mobile/releases"))
        assertTrue(
            GitHubReleaseParser.isAllowedUpdateUrl(
                "https://github.com/Christian-Gennari/nostos-mobile/releases/download/v0.1.0-alpha.15/nostos-android-0.1.0-alpha.15.apk",
            ),
        )
        assertTrue(GitHubReleaseParser.isAllowedUpdateUrl("https://objects.githubusercontent.com/some/asset.apk"))
        assertFalse(GitHubReleaseParser.isAllowedUpdateUrl("http://github.com/Christian-Gennari/nostos-mobile/releases"))
        assertFalse(GitHubReleaseParser.isAllowedUpdateUrl("https://evil.example.com/nostos.apk"))
        assertFalse(GitHubReleaseParser.isAllowedUpdateUrl("https://github.com.evil.example/nostos.apk"))
    }

    @Test
    fun selectsNewestPrereleaseForAlphaChannelAndIgnoresPrereleasesForStableChannel() {
        val digest = "a".repeat(64)
        val payload =
            """
            [
              {
                "tag_name": "v0.1.0-alpha.16",
                "draft": true,
                "prerelease": true,
                "html_url": "https://github.com/Christian-Gennari/nostos-mobile/releases/tag/v0.1.0-alpha.16",
                "assets": [
                  {
                    "name": "nostos-android-0.1.0-alpha.16.apk",
                    "size": 54000000,
                    "browser_download_url": "https://github.com/Christian-Gennari/nostos-mobile/releases/download/v0.1.0-alpha.16/nostos-android-0.1.0-alpha.16.apk"
                  }
                ]
              },
              {
                "tag_name": "v0.1.0-alpha.15",
                "draft": false,
                "prerelease": true,
                "html_url": "https://github.com/Christian-Gennari/nostos-mobile/releases/tag/v0.1.0-alpha.15",
                "assets": [
                  {
                    "name": "nostos-android-0.1.0-alpha.15.apk",
                    "size": 55000000,
                    "digest": "sha256:$digest",
                    "browser_download_url": "https://github.com/Christian-Gennari/nostos-mobile/releases/download/v0.1.0-alpha.15/nostos-android-0.1.0-alpha.15.apk"
                  },
                  {
                    "name": "SHA256SUMS.txt",
                    "size": 300,
                    "browser_download_url": "https://github.com/Christian-Gennari/nostos-mobile/releases/download/v0.1.0-alpha.15/SHA256SUMS.txt"
                  }
                ]
              },
              {
                "tag_name": "v0.1.0-alpha.14",
                "draft": false,
                "prerelease": true,
                "html_url": "https://github.com/Christian-Gennari/nostos-mobile/releases/tag/v0.1.0-alpha.14",
                "assets": [
                  {
                    "name": "nostos-android-0.1.0-alpha.14.apk",
                    "size": 54000000,
                    "browser_download_url": "https://github.com/Christian-Gennari/nostos-mobile/releases/download/v0.1.0-alpha.14/nostos-android-0.1.0-alpha.14.apk"
                  }
                ]
              }
            ]
            """.trimIndent()

        val forAlpha = GitHubReleaseParser.selectLatestUpdate(payload, AppVersion.parse("0.1.0-alpha.14")!!)
        assertNotNull(forAlpha)
        assertEquals("0.1.0-alpha.15", forAlpha?.versionName)
        assertEquals(digest, forAlpha?.expectedSha256)
        assertEquals(55_000_000L, forAlpha?.apkSizeBytes)

        val alreadyLatest = GitHubReleaseParser.selectLatestUpdate(payload, AppVersion.parse("0.1.0-alpha.15")!!)
        assertNull(alreadyLatest)

        val forStable = GitHubReleaseParser.selectLatestUpdate(payload, AppVersion.parse("0.0.9")!!)
        assertNull(forStable)
    }

    @Test
    fun parsesSha256SumsTextForTargetFilename() {
        val hash = "0123456789abcdef".repeat(4)
        val text =
            """
            # Checksums
            ${"f".repeat(64)}  nostos-android-0.1.0-alpha.15.aab
            $hash  *nostos-android-0.1.0-alpha.15.apk
            """.trimIndent()
        assertEquals(hash, GitHubReleaseParser.parseSha256ForFile(text, "nostos-android-0.1.0-alpha.15.apk"))
        assertNull(GitHubReleaseParser.parseSha256ForFile(text, "missing.apk"))
    }
}
