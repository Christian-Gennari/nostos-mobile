package page.nostos.app.data

import java.net.URI

/** The single place the Nostos Cloud origin is written. */
const val NOSTOS_CLOUD_ORIGIN: String = "https://app.nostos.page"

/** The Nostos Cloud account and billing management page. */
const val NOSTOS_CLOUD_ACCOUNT_URL: String = "https://nostos.page/account"

/** Where Nostos Cloud accounts send feedback from the app; never carries personal data. */
const val NOSTOS_FEEDBACK_URL: String = "https://nostos.page/feedback?from=app"

/** Returns true when [origin] points at Nostos Cloud (`nostos.page` or any subdomain). */
fun isNostosCloudOrigin(origin: String?): Boolean {
    val host = formatOriginHost(origin)?.lowercase() ?: return false
    return host == "nostos.page" || host.endsWith(".nostos.page")
}

/** Extracts a clean display host (and non-default port) from a server [origin] URL. */
fun formatOriginHost(origin: String?): String? {
    val raw = origin?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val parsed = runCatching { URI(raw) }.getOrNull()
    val host = parsed?.host?.takeIf { it.isNotBlank() } ?: return raw.removePrefix("https://").removePrefix("http://").trimEnd('/')
    val port = parsed.port
    return if (port > 0 && port != 80 && port != 443) "$host:$port" else host
}
