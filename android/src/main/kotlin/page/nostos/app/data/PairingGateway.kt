package page.nostos.app.data

import io.ktor.client.engine.HttpClientEngine
import io.ktor.http.encodeURLParameter
import kotlinx.coroutines.CancellationException
import page.nostos.shared.protocol.CapabilitiesResponse
import page.nostos.shared.protocol.NostosApi
import page.nostos.shared.protocol.NostosError
import page.nostos.shared.protocol.PairPollResponse
import page.nostos.shared.protocol.PairStartResponse
import page.nostos.shared.server.ServerAddressError
import page.nostos.shared.server.ServerAddressParser
import page.nostos.shared.server.ServerAddressResult
import page.nostos.shared.server.ServerOrigin
import page.nostos.shared.server.ServerScheme
import page.nostos.shared.util.LocalClock

/** The outcome of checking an address before pairing. */
sealed interface ServerCheck {
    /** The server answered `/mobile/v1/capabilities` correctly. */
    data class Ready(
        val origin: ServerOrigin,
        val serverVersion: String,
        val features: List<String>,
    ) : ServerCheck {
        val originUrl: String get() = origin.url
        val httpOnly: Boolean get() = origin.scheme == ServerScheme.Http

        /** Address without scheme, for the "approve on another device" hint. */
        val shortAddress: String
            get() = origin.url.removePrefix("${origin.scheme.text}://") + "/pair"
    }

    /** The typed text is not a usable address. */
    data class InvalidAddress(
        val error: ServerAddressError,
    ) : ServerCheck

    /** No candidate answered like a Nostos server. */
    data class Failed(
        val error: NostosError,
    ) : ServerCheck
}

/**
 * Network work of connecting and pairing. Kept behind an interface so the
 * ViewModels can be tested without a network or a Keystore.
 */
interface PairingGateway {
    suspend fun checkServer(input: String): ServerCheck

    suspend fun startPairing(
        originUrl: String,
        deviceName: String,
        devicePublicKey: String,
    ): PairStartResponse

    suspend fun pollPairing(
        originUrl: String,
        pairId: String,
    ): PairPollResponse

    /**
     * Reads the opaque account id with a freshly approved device token. Returns
     * null when the server does not have the account feature (404), so callers
     * keep the address-only rule.
     */
    suspend fun accountId(
        originUrl: String,
        token: String,
    ): String?

    /** The public part of the P-256 device key as base64url. */
    fun pairingPublicKey(): String
}

/** The pairing page URL opened in a Custom Tab or the browser. */
fun pairingPageUrl(
    originUrl: String,
    code: String,
): String = "${originUrl.trimEnd('/')}/pair?code=${code.encodeURLParameter()}&return=app"

/** The pairing page URL for a parsed origin. */
fun pairingPageUrl(
    origin: ServerOrigin,
    code: String,
): String = pairingPageUrl(origin.url, code)

/**
 * Real [PairingGateway]: tries the parser's candidates in order, checks
 * `/mobile/v1/capabilities` before any pairing request, and keeps one
 * tokenless [NostosApi] per origin while pairing.
 */
class NetworkPairingGateway(
    private val engineFactory: () -> HttpClientEngine,
    private val clock: LocalClock = LocalClock.System,
    private val keySource: PairingKeySource,
) : PairingGateway {
    private val clients = mutableMapOf<String, NostosApi>()

    override suspend fun checkServer(input: String): ServerCheck =
        when (val parsed = ServerAddressParser.parse(input)) {
            is ServerAddressResult.Invalid -> {
                ServerCheck.InvalidAddress(parsed.error)
            }

            is ServerAddressResult.Candidates -> {
                val failures = mutableListOf<NostosError>()
                for (origin in parsed.origins) {
                    val api =
                        NostosApi(
                            baseUrl = origin.url,
                            engine = engineFactory(),
                            tokenProvider = { null },
                            clock = clock,
                        )
                    try {
                        val capabilities: CapabilitiesResponse = api.capabilities()
                        return ServerCheck.Ready(
                            origin = origin,
                            serverVersion = capabilities.serverVersion,
                            features = capabilities.features,
                        )
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (error: NostosError) {
                        failures += error
                    } catch (error: Throwable) {
                        failures += NostosError.LocalFailure(error)
                    } finally {
                        api.close()
                    }
                }
                ServerCheck.Failed(selectError(failures))
            }
        }

    override suspend fun startPairing(
        originUrl: String,
        deviceName: String,
        devicePublicKey: String,
    ): PairStartResponse = clientFor(originUrl).startPairing(deviceName, devicePublicKey)

    override suspend fun pollPairing(
        originUrl: String,
        pairId: String,
    ): PairPollResponse = clientFor(originUrl).pollPairing(pairId)

    override suspend fun accountId(
        originUrl: String,
        token: String,
    ): String? {
        val api =
            NostosApi(
                baseUrl = originUrl.trimEnd('/'),
                engine = engineFactory(),
                tokenProvider = { token },
                clock = clock,
            )
        return try {
            api.account()
        } catch (error: NostosError.ServerError) {
            if (error.status == 404) null else throw error
        } finally {
            api.close()
        }
    }

    override fun pairingPublicKey(): String = keySource.publicKeyBase64Url()

    private fun clientFor(originUrl: String): NostosApi {
        val key = originUrl.trimEnd('/')
        return clients.getOrPut(key) {
            NostosApi(
                baseUrl = key,
                engine = engineFactory(),
                tokenProvider = { null },
                clock = clock,
            )
        }
    }

    /**
     * Prefer the most actionable failure when every candidate failed:
     * a certificate problem, an old server or a rate limit explains more
     * than a generic connection error.
     */
    private fun selectError(failures: List<NostosError>): NostosError {
        if (failures.isEmpty()) return NostosError.Offline()
        return failures.firstOrNull { it is NostosError.UntrustedCertificate }
            ?: failures.firstOrNull { it is NostosError.ServerTooOld }
            ?: failures.firstOrNull { it is NostosError.RateLimited }
            ?: failures.firstOrNull { it is NostosError.NotANostosServer }
            ?: failures.firstOrNull { it is NostosError.Timeout }
            ?: failures.firstOrNull { it is NostosError.ServerError }
            ?: failures.firstOrNull { it is NostosError.MalformedAnswer }
            ?: failures.first()
    }
}
