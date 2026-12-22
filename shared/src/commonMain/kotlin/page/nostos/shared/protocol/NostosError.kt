package page.nostos.shared.protocol

/**
 * Every way a request to Nostos can fail. The carry data is safe to show but
 * never contains a token, book text or a note.
 */
sealed class NostosError(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause) {
    /** The device has no usable connection or the name does not resolve. */
    class Offline(
        cause: Throwable? = null,
    ) : NostosError("offline", cause)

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
    ) : NostosError("server error $status")

    /** The answer could not be read as the expected wire shape. */
    class MalformedAnswer(
        cause: Throwable? = null,
    ) : NostosError("malformed answer", cause)

    /** A local failure such as a database error inside the sync engine. */
    class LocalFailure(
        cause: Throwable? = null,
    ) : NostosError("local failure", cause)
}

internal fun wrapFailure(cause: Throwable?): NostosError {
    if (cause == null) return NostosError.Offline()
    val names = generateSequence(cause) { it.cause }.take(8).map { it::class.simpleName.orEmpty() }.toList()
    if (names.any { it.contains("Timeout", ignoreCase = true) }) return NostosError.Timeout(cause)
    if (
        names.any {
            it.contains("SSL", ignoreCase = true) ||
                it.contains("Certificate", ignoreCase = true) ||
                it.contains("CertPath", ignoreCase = true)
        }
    ) {
        return NostosError.UntrustedCertificate(cause)
    }
    return NostosError.Offline(cause)
}
