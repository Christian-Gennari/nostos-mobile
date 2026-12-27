package page.nostos.app.data

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import page.nostos.shared.server.ServerAddressParser
import java.io.IOException
import java.net.URLEncoder

/**
 * The app's one OkHttp client. Ktor and Coil share it, so covers use the
 * same authenticated transport and the same address rules as the API.
 */
fun buildAppOkHttpClient(
    tokenProvider: () -> String?,
    originProvider: () -> String?,
): OkHttpClient =
    OkHttpClient
        .Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .addInterceptor(AppAuthInterceptor(tokenProvider, originProvider))
        .build()

private class AppAuthInterceptor(
    private val tokenProvider: () -> String?,
    private val originProvider: () -> String?,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val url = request.url
        if (!isAllowedNetworkAddress(url.scheme, url.host)) throw IOException("Blocked cleartext request")
        val token = tokenForRequest(url, originProvider(), tokenProvider(), request.header("Authorization"))
        val authorized =
            if (token != null) {
                request.newBuilder().header("Authorization", "Bearer $token").build()
            } else {
                request
            }
        return chain.proceed(authorized)
    }
}

/**
 * The saved token for one request, or null. A token goes only on `/mobile/v1/`
 * paths of the current session's origin (scheme, host and port), and never
 * over an Authorization header that the caller already set.
 */
internal fun tokenForRequest(
    url: HttpUrl,
    sessionOrigin: String?,
    token: String?,
    existingAuthorization: String?,
): String? {
    if (token == null) return null
    if (existingAuthorization != null) return null
    if (!url.encodedPath.startsWith("/mobile/v1/")) return null
    val origin = sessionOrigin?.toHttpUrlOrNull() ?: return null
    if (url.scheme != origin.scheme || url.host != origin.host || url.port != origin.port) return null
    return token
}

/** The fixed cover request widths in pixels, so one cached image serves every screen. */
internal val COVER_REQUEST_WIDTHS = listOf(240, 480, 960)

/** The fixed request width that covers [widthPx]. */
internal fun coverRequestWidth(widthPx: Int): Int {
    val wanted = widthPx.coerceAtLeast(1)
    return COVER_REQUEST_WIDTHS.firstOrNull { it >= wanted } ?: COVER_REQUEST_WIDTHS.last()
}

/** Other cached sizes to show at once while the right width loads, closest first. */
internal fun fallbackCoverWidths(widthPx: Int): List<Int> {
    val target = coverRequestWidth(widthPx)
    return COVER_REQUEST_WIDTHS
        .filter { it != target }
        .sortedBy { kotlin.math.abs(it - target) }
}

/** The cover URL for one book at one pixel width. */
internal fun coverUrl(
    origin: String,
    bookId: String,
    widthPx: Int,
): String {
    val base = origin.trimEnd('/')
    val encoded = URLEncoder.encode(bookId, "UTF-8").replace("+", "%20")
    return "$base/mobile/v1/books/$encoded/cover?width=${widthPx.coerceAtLeast(1)}"
}

/**
 * Resolves a same-origin `/mobile/v1/...` cover path to a full URL. The path
 * keeps its existing percent-encoding exactly: it is appended as sent by the
 * server, never encoded again. Third-party absolute URLs, protocol-relative
 * paths and anything outside `/mobile/v1/` return null.
 */
internal fun coverUrlFromPath(
    origin: String,
    path: String?,
    widthPx: Int,
): String? {
    val raw = path?.trim().orEmpty()
    if (raw.isEmpty()) return null
    if (!raw.startsWith("/mobile/v1/")) return null
    if (raw.startsWith("//") || raw.contains("://") || raw.contains('\\')) return null
    if (raw.any { it.isWhitespace() || it.isISOControl() } || raw.contains('#')) return null
    val base = origin.trimEnd('/')
    val originUrl =
        base.toHttpUrlOrNull() ?: return null
    if (!isAllowedNetworkAddress(originUrl.scheme, originUrl.host)) return null
    val query =
        if (
            raw.startsWith("/mobile/v1/books/") &&
            raw.endsWith("/cover") &&
            !raw.contains('?')
        ) {
            "?width=${widthPx.coerceAtLeast(1)}"
        } else {
            ""
        }
    val candidate = base + raw + query
    val parsed = candidate.toHttpUrlOrNull() ?: return null
    if (
        parsed.scheme != originUrl.scheme ||
        parsed.host != originUrl.host ||
        parsed.port != originUrl.port
    ) {
        return null
    }
    if (!parsed.encodedPath.startsWith("/mobile/v1/")) return null
    return candidate
}

/** The disk and memory cache key for a cover; it changes with the cover version. */
internal fun coverCacheKey(
    bookId: String,
    coverVersion: String,
    widthPx: Int,
): String = "cover|$bookId|$coverVersion|${widthPx.coerceAtLeast(1)}"

/** The cover version prefix set while a locally chosen cover waits to upload. */
internal const val LOCAL_COVER_PREFIX = "local-cover:"

/** The app-private path of a book's waiting local cover image. */
internal fun localCoverFile(
    context: android.content.Context,
    bookId: String,
): java.io.File {
    val directory = java.io.File(context.applicationContext.filesDir, "local_covers").apply { mkdirs() }
    val safeId = bookId.replace(Regex("[^A-Za-z0-9_-]"), "_")
    return java.io.File(directory, "$safeId.jpg")
}

/** HTTPS is always allowed; plain HTTP only for private network hosts. */
internal fun isAllowedNetworkAddress(
    scheme: String,
    host: String,
): Boolean = scheme == "https" || (scheme == "http" && ServerAddressParser.isPrivateHost(host))

/** Checks that a URL is a valid cover origin before Coil makes a request. */
internal fun isAllowedCoverUrl(url: String): Boolean {
    val parsed = url.toHttpUrlOrNull() ?: return false
    return isAllowedNetworkAddress(parsed.scheme, parsed.host)
}
