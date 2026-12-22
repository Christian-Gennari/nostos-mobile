package page.nostos.app.data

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
fun buildAppOkHttpClient(tokenProvider: () -> String?): OkHttpClient =
    OkHttpClient
        .Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .addInterceptor(AppAuthInterceptor(tokenProvider))
        .build()

private class AppAuthInterceptor(
    private val tokenProvider: () -> String?,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val url = request.url
        if (!isAllowedNetworkAddress(url.scheme, url.host)) throw IOException("Blocked cleartext request")
        val needsToken = url.encodedPath.startsWith("/mobile/v1/")
        val token = if (needsToken) tokenProvider() else null
        val authorized =
            if (token != null) {
                request.newBuilder().header("Authorization", "Bearer $token").build()
            } else {
                request
            }
        return chain.proceed(authorized)
    }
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

/** The disk and memory cache key for a cover; it changes with the cover version. */
internal fun coverCacheKey(
    bookId: String,
    coverVersion: String,
    widthPx: Int,
): String = "cover|$bookId|$coverVersion|${widthPx.coerceAtLeast(1)}"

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
