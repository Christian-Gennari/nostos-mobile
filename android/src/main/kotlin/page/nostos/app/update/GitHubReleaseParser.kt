package page.nostos.app.update

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.net.URI
import java.util.Locale

/**
 * Pure parser for GitHub Releases payloads and `SHA256SUMS.txt` checksum files.
 * Kept Android-free so every version and security rule is unit-tested directly.
 */
object GitHubReleaseParser {
    private val json = Json { ignoreUnknownKeys = true }

    private val allowedHosts =
        setOf(
            "api.github.com",
            "github.com",
            "objects.githubusercontent.com",
            "release-assets.githubusercontent.com",
            "github-releases.githubusercontent.com",
        )

    private val sha256Pattern = Regex("^[0-9a-fA-F]{64}$")

    /** Returns true only for HTTPS URLs hosted on official GitHub release domains. */
    fun isAllowedUpdateUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val uri =
            try {
                URI(url.trim())
            } catch (_: Throwable) {
                return false
            }
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        val host = uri.host?.lowercase(Locale.ROOT) ?: return false
        return host in allowedHosts
    }

    /**
     * Picks the newest valid release strictly above [currentVersion].
     *
     * Prerelease builds (alpha/beta/rc) track both prereleases and stable
     * releases; stable builds only offer stable releases.
     */
    fun selectLatestUpdate(
        releasesJson: String,
        currentVersion: AppVersion,
    ): AppReleaseInfo? {
        val releases =
            try {
                json.parseToJsonElement(releasesJson).jsonArray
            } catch (_: Throwable) {
                return null
            }
        var bestVersion: AppVersion? = null
        var bestRelease: AppReleaseInfo? = null

        for (element in releases) {
            val obj = runCatching { element.jsonObject }.getOrNull() ?: continue
            if (obj.bool("draft")) continue
            val isPrerelease = obj.bool("prerelease")
            if (isPrerelease && !currentVersion.isPrerelease) continue

            val tagName = obj.str("tag_name")
            val parsedVersion = AppVersion.parse(tagName) ?: continue
            if (parsedVersion <= currentVersion) continue
            if (bestVersion != null && parsedVersion <= bestVersion) continue

            val releaseUrl = obj.str("html_url")
            if (!isAllowedUpdateUrl(releaseUrl)) continue

            val assets = runCatching { obj["assets"]?.jsonArray }.getOrNull() ?: continue
            val parsedAssets = extractAssets(assets) ?: continue

            bestVersion = parsedVersion
            bestRelease =
                AppReleaseInfo(
                    versionName = parsedVersion.toString(),
                    tagName = tagName,
                    releaseUrl = releaseUrl,
                    apkName = parsedAssets.apkName,
                    apkUrl = parsedAssets.apkUrl,
                    apkSizeBytes = parsedAssets.apkSizeBytes,
                    expectedSha256 = parsedAssets.digestSha256,
                    checksumUrl = parsedAssets.checksumUrl,
                    isPrerelease = isPrerelease,
                )
        }
        return bestRelease
    }

    /** Extracts the 64-char hex SHA-256 checksum for [fileName] from `SHA256SUMS.txt`. */
    fun parseSha256ForFile(
        checksumText: String,
        fileName: String,
    ): String? {
        if (checksumText.isBlank() || fileName.isBlank()) return null
        for (rawLine in checksumText.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val parts = line.split(Regex("\\s+"), limit = 2)
            if (parts.size != 2) continue
            val hash = parts[0].trim()
            val listedName = parts[1].trim().removePrefix("*").substringAfterLast('/')
            if (listedName == fileName && sha256Pattern.matches(hash)) {
                return hash.lowercase(Locale.ROOT)
            }
        }
        return null
    }

    private data class ParsedAssets(
        val apkName: String,
        val apkUrl: String,
        val apkSizeBytes: Long,
        val digestSha256: String?,
        val checksumUrl: String?,
    )

    private fun extractAssets(assets: JsonArray): ParsedAssets? {
        var apkObj: JsonObject? = null
        var checksumUrl: String? = null
        for (element in assets) {
            val asset = runCatching { element.jsonObject }.getOrNull() ?: continue
            val name = asset.str("name")
            val url = asset.str("browser_download_url")
            if (!isAllowedUpdateUrl(url)) continue
            if (name.endsWith(".apk", ignoreCase = true) && apkObj == null) {
                apkObj = asset
            } else if (name.equals("SHA256SUMS.txt", ignoreCase = true)) {
                checksumUrl = url
            }
        }
        val apk = apkObj ?: return null
        val apkName = apk.str("name")
        val apkUrl = apk.str("browser_download_url")
        val size = apk.long("size").coerceAtLeast(0L)
        val rawDigest = apk.str("digest")
        val digestSha256 =
            rawDigest
                .takeIf { it.startsWith("sha256:", ignoreCase = true) }
                ?.substringAfter(':')
                ?.trim()
                ?.takeIf { sha256Pattern.matches(it) }
                ?.lowercase(Locale.ROOT)
        return ParsedAssets(
            apkName = apkName,
            apkUrl = apkUrl,
            apkSizeBytes = size,
            digestSha256 = digestSha256,
            checksumUrl = checksumUrl,
        )
    }

    private fun JsonObject.str(key: String): String =
        runCatching { this[key]?.jsonPrimitive?.contentOrNull }
            .getOrNull()
            ?.trim()
            .orEmpty()

    private fun JsonObject.bool(key: String): Boolean =
        runCatching { this[key]?.jsonPrimitive?.booleanOrNull }
            .getOrNull() == true

    private fun JsonObject.long(key: String): Long =
        runCatching { this[key]?.jsonPrimitive?.longOrNull }
            .getOrNull() ?: 0L
}
