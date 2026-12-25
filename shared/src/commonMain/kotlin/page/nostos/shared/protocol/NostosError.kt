package page.nostos.shared.protocol

import page.nostos.shared.server.ServerAddressParser

/**
 * Every way a request to Nostos can fail. The carry data is safe to show but
 * never contains a token, book text or a note.
 */
sealed class NostosError(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause) {
    /** The device has no usable connection. */
    class Offline(
        cause: Throwable? = null,
    ) : NostosError("offline", cause)

    /** The host name could not be found. */
    class NotFound(
        cause: Throwable? = null,
    ) : NostosError("not found", cause)

    /** The request or connection timed out. */
    class Timeout(
        cause: Throwable? = null,
    ) : NostosError("timeout", cause)

    /** The TLS certificate is not trusted. */
    class UntrustedCertificate(
        cause: Throwable? = null,
    ) : NostosError("untrusted certificate", cause)

    /** The address answered, but not like a Nostos server. */
    data object NotANostosServer : NostosError("not a Nostos server")

    /** The server speaks another protocol or lacks a required feature. */
    data class ServerTooOld(
        val protocol: String? = null,
        val missingFeatures: Set<String> = emptySet(),
    ) : NostosError("server too old")

    /** The server refused the token (401). */
    data object Unauthorised : NostosError("unauthorised")

    /** The token is not allowed on this route (403). */
    data object Forbidden : NostosError("forbidden")

    /** The server asked the client to slow down (429). */
    data class RateLimited(
        val retryAfterSeconds: Long? = null,
    ) : NostosError("rate limited")

    /** The server answered with an error status other than the ones above. */
    data class ServerError(
        val status: Int,
        /** The server's safe `{ "error": ... }` message, when it sent one. */
        val detail: String? = null,
        /** The stable `{ "code": ... }` value on routes that send one, such as read-aloud. */
        val code: String? = null,
    ) : NostosError("server error $status")

    /** The answer could not be read as the expected wire shape. */
    class MalformedAnswer(
        cause: Throwable? = null,
    ) : NostosError("malformed answer", cause)

    /** Plain HTTP was requested for a host [ServerAddressParser] calls public. */
    data class InsecureAddress(
        val host: String,
    ) : NostosError("plain HTTP is not allowed for public host $host")

    /** A local failure such as a database error inside the sync engine. */
    class LocalFailure(
        cause: Throwable? = null,
    ) : NostosError(LOCAL_FAILURE_TEXT, cause) {
        companion object {
            const val LOCAL_FAILURE_TEXT = "Something went wrong on this phone"
        }
    }
}

internal fun wrapFailure(cause: Throwable?): NostosError {
    if (cause == null) return NostosError.Offline()
    val chain = generateSequence(cause) { it.cause }.take(8).toList()
    val names = chain.map { it::class.simpleName.orEmpty() }
    if (names.any { it.contains("Timeout", ignoreCase = true) }) return NostosError.Timeout(cause)
    if (names.any { it.contains("UnknownHost", ignoreCase = true) }) return NostosError.NotFound(cause)
    val certificateProblem =
        names.any {
            it.contains("Certificate", ignoreCase = true) ||
                it.contains("CertPath", ignoreCase = true) ||
                it.contains("TrustAnchor", ignoreCase = true)
        } ||
            chain.any { error ->
                val message = error.message.orEmpty().lowercase()
                message.contains("certificate") ||
                    message.contains("pkix") ||
                    message.contains("trust anchor") ||
                    message.contains("trustmanager")
            }
    if (certificateProblem) return NostosError.UntrustedCertificate(cause)
    return NostosError.Offline(cause)
}
