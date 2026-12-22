package page.nostos.shared.server

/** A scheme the app may use to reach a Nostos server. */
enum class ServerScheme(
    val text: String,
) {
    Https("https"),
    Http("http"),
}

/**
 * A normalised server origin: scheme, host and, when it is not the default, a port.
 *
 * The origin never carries a path, query or fragment. When [port] is null the
 * scheme's default port applies.
 */
data class ServerOrigin(
    val scheme: ServerScheme,
    val host: String,
    val port: Int? = null,
) {
    /** The origin as a URL, with an IPv6 host in brackets. */
    val url: String =
        buildString {
            append(scheme.text)
            append("://")
            append(if (host.contains(':')) "[$host]" else host)
            if (port != null) {
                append(':')
                append(port)
            }
        }
}

/** The outcome of reading what a person typed as a server address. */
sealed interface ServerAddressResult {
    /** Origins to try, in order. */
    data class Candidates(
        val origins: List<ServerOrigin>,
    ) : ServerAddressResult

    /** The input cannot be used as a server address. */
    data class Invalid(
        val error: ServerAddressError,
    ) : ServerAddressResult
}

/** Why a server address was refused. The interface turns each one into words. */
sealed interface ServerAddressError {
    /** Nothing was typed. */
    data object BlankInput : ServerAddressError

    /** A scheme other than http or https was typed. */
    data class UnsupportedScheme(
        val scheme: String,
    ) : ServerAddressError

    /** The address carries a user name or password. */
    data object UserInfoNotAllowed : ServerAddressError

    /** The host is empty or malformed. */
    data object InvalidHost : ServerAddressError

    /** The port is empty, not a number, or outside 1 to 65535. */
    data object InvalidPort : ServerAddressError

    /** Plain http was asked for a host that is not on the local network. */
    data class InsecurePublicHost(
        val host: String,
    ) : ServerAddressError
}
