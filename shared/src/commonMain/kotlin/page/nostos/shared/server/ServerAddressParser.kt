package page.nostos.shared.server

/**
 * Reads what a person types as a server address and returns the origins to try.
 *
 * HTTPS is the default. Plain HTTP is offered only for loopback, private IPv4
 * ranges, link-local addresses, Tailscale's 100.64.0.0/10, IPv6 unique-local and
 * link-local addresses, and local names. A public host with `http://` is refused.
 */
object ServerAddressParser {
    private val schemePattern = Regex("[a-zA-Z][a-zA-Z0-9+.-]*")

    fun parse(input: String): ServerAddressResult =
        try {
            ServerAddressResult.Candidates(readOrigins(input))
        } catch (failure: AddressFailure) {
            ServerAddressResult.Invalid(failure.error)
        }

    /**
     * Whether [host] is an address [ServerAddressParser] treats as private
     * (loopback, private IPv4, link-local, Tailscale, IPv6 unique-local or
     * link-local, or a local name). A public host must never receive plain HTTP.
     */
    fun isPrivateHost(host: String): Boolean {
        val text =
            host
                .trim()
                .removePrefix("[")
                .removeSuffix("]")
                .lowercase()
        if (text.isEmpty()) return false
        val hostInfo =
            try {
                readHost(text)
            } catch (_: AddressFailure) {
                return false
            }
        return hostInfo.isPrivate
    }

    private fun readOrigins(input: String): List<ServerOrigin> {
        val text = input.trim()
        if (text.isEmpty()) fail(ServerAddressError.BlankInput)

        val separator = text.indexOf("://")
        val explicitScheme: ServerScheme?
        val remainder: String
        if (separator >= 0) {
            val prefix = text.substring(0, separator)
            if (!schemePattern.matches(prefix)) fail(ServerAddressError.InvalidHost)
            explicitScheme =
                when (prefix.lowercase()) {
                    "https" -> ServerScheme.Https
                    "http" -> ServerScheme.Http
                    else -> fail(ServerAddressError.UnsupportedScheme(prefix.lowercase()))
                }
            remainder = text.substring(separator + 3)
        } else {
            explicitScheme = null
            remainder = text
        }

        val authority = remainder.takeWhile { it != '/' && it != '?' && it != '#' }
        if (authority.isEmpty()) fail(ServerAddressError.InvalidHost)
        if (authority.contains('@')) fail(ServerAddressError.UserInfoNotAllowed)

        val (host, port) = splitAuthority(authority)
        val hostInfo = readHost(host)

        val https = origin(ServerScheme.Https, hostInfo.text, port)
        val http = origin(ServerScheme.Http, hostInfo.text, port)
        return when (explicitScheme) {
            ServerScheme.Https -> {
                listOf(https)
            }

            ServerScheme.Http -> {
                if (!hostInfo.isPrivate) fail(ServerAddressError.InsecurePublicHost(hostInfo.text))
                listOf(http)
            }

            null -> {
                if (hostInfo.isPrivate) listOf(https, http) else listOf(https)
            }
        }
    }

    private fun splitAuthority(authority: String): Pair<String, Int?> {
        if (authority.startsWith("[")) {
            val close = authority.indexOf(']')
            if (close <= 0) fail(ServerAddressError.InvalidHost)
            val host = authority.substring(1, close)
            val rest = authority.substring(close + 1)
            return when {
                rest.isEmpty() -> host to null
                rest.startsWith(":") -> host to readPort(rest.substring(1))
                else -> fail(ServerAddressError.InvalidHost)
            }
        }

        return when (authority.count { it == ':' }) {
            0 -> {
                authority to null
            }

            1 -> {
                val colon = authority.indexOf(':')
                authority.substring(0, colon) to readPort(authority.substring(colon + 1))
            }

            // A bare IPv6 literal, which cannot carry a port.
            else -> {
                authority to null
            }
        }
    }

    private fun readPort(text: String): Int {
        if (text.isEmpty() || !text.all { it in '0'..'9' }) fail(ServerAddressError.InvalidPort)
        val port = text.toIntOrNull() ?: fail(ServerAddressError.InvalidPort)
        if (port !in 1..65535) fail(ServerAddressError.InvalidPort)
        return port
    }

    private fun readHost(rawHost: String): HostInfo {
        val host = rawHost.lowercase()
        if (host.isEmpty()) fail(ServerAddressError.InvalidHost)

        val ipv4 = parseIpv4(host)
        if (ipv4 != null) return HostInfo(ipv4.text, ipv4.isPrivate)

        if (host.contains(':')) {
            val ipv6 = parseIpv6(host) ?: fail(ServerAddressError.InvalidHost)
            return HostInfo(ipv6.text, ipv6.isPrivate)
        }

        // Four all-numeric labels are an IPv4 attempt, never a name.
        if (host.all { it in '0'..'9' || it == '.' }) fail(ServerAddressError.InvalidHost)
        if (!isHostname(host)) fail(ServerAddressError.InvalidHost)

        val name = host.removeSuffix(".")
        return HostInfo(name, isPrivateName(name))
    }

    private fun isHostname(host: String): Boolean {
        val name = host.removeSuffix(".")
        if (name.isEmpty() || name.length > 253) return false
        return name.split('.').all { label ->
            label.isNotEmpty() &&
                label.length <= 63 &&
                label.first().isAsciiLetterOrDigit() &&
                label.last().isAsciiLetterOrDigit() &&
                label.all { it.isAsciiLetterOrDigit() || it == '-' }
        }
    }

    private fun isPrivateName(name: String): Boolean =
        !name.contains('.') ||
            name.endsWith(".local") ||
            name.endsWith(".lan") ||
            name.endsWith(".home.arpa")

    private fun parseIpv4(host: String): IpAddress? {
        val parts = host.split('.')
        if (parts.size != 4) return null

        val octets = IntArray(4)
        for (index in parts.indices) {
            val part = parts[index]
            if (part.isEmpty() || part.length > 3) return null
            if (part.length > 1 && part[0] == '0') return null
            if (!part.all { it in '0'..'9' }) return null
            octets[index] = part.toInt()
        }
        if (octets.any { it !in 0..255 }) return null

        return IpAddress(octets.joinToString("."), isPrivateIpv4(octets))
    }

    private fun isPrivateIpv4(octets: IntArray): Boolean =
        when {
            octets[0] == 10 -> true
            octets[0] == 127 -> true
            octets[0] == 169 && octets[1] == 254 -> true
            octets[0] == 172 && octets[1] in 16..31 -> true
            octets[0] == 192 && octets[1] == 168 -> true
            octets[0] == 100 && octets[1] in 64..127 -> true
            else -> false
        }

    private fun parseIpv6(host: String): IpAddress? {
        if (host.contains('%')) return null
        val doubleColon = host.indexOf("::")
        if (doubleColon != host.lastIndexOf("::")) return null

        val headText = if (doubleColon >= 0) host.substring(0, doubleColon) else host
        val head = readGroups(headText, allowEmbeddedIpv4 = doubleColon < 0) ?: return null
        val tail =
            if (doubleColon >= 0) {
                readGroups(host.substring(doubleColon + 2), allowEmbeddedIpv4 = true) ?: return null
            } else {
                emptyList()
            }
        if (doubleColon < 0 && head.size != 8) return null
        if (doubleColon >= 0 && head.size + tail.size >= 8) return null

        val groups = IntArray(8)
        head.forEachIndexed { index, value -> groups[index] = value }
        val tailStart = 8 - tail.size
        tail.forEachIndexed { index, value -> groups[tailStart + index] = value }

        val bytes = ByteArray(16)
        for (index in 0 until 8) {
            bytes[index * 2] = (groups[index] shr 8).toByte()
            bytes[index * 2 + 1] = groups[index].toByte()
        }

        if (isLoopback(bytes)) return IpAddress("::1", true)
        mappedIpv4(bytes)?.let { return IpAddress("::ffff:${it.text}", it.isPrivate) }
        return IpAddress(formatIpv6(groups), isLinkLocal(bytes) || isUniqueLocal(bytes))
    }

    private fun readGroups(
        text: String,
        allowEmbeddedIpv4: Boolean,
    ): List<Int>? {
        if (text.isEmpty()) return emptyList()
        val parts = text.split(':')
        val groups = mutableListOf<Int>()
        parts.forEachIndexed { index, part ->
            if (part.isEmpty()) return null
            if (allowEmbeddedIpv4 && index == parts.lastIndex && part.contains('.')) {
                val ipv4 = parseIpv4(part) ?: return null
                val octets = ipv4.text.split('.').map { it.toInt() }
                groups += (octets[0] shl 8) or octets[1]
                groups += (octets[2] shl 8) or octets[3]
            } else {
                if (part.length > 4 || !part.all { it.isAsciiHexDigit() }) return null
                val value = part.toIntOrNull(16) ?: return null
                groups += value
            }
        }
        return groups
    }

    private fun Char.isAsciiHexDigit(): Boolean = this in '0'..'9' || this in 'a'..'f' || this in 'A'..'F'

    private fun isLoopback(bytes: ByteArray): Boolean = bytes.take(15).all { it == 0.toByte() } && bytes[15] == 1.toByte()

    private fun mappedIpv4(bytes: ByteArray): IpAddress? {
        if (bytes.take(10).any { it != 0.toByte() }) return null
        if (bytes[10] != 0xFF.toByte() || bytes[11] != 0xFF.toByte()) return null
        val octets =
            intArrayOf(
                bytes[12].toInt() and 0xFF,
                bytes[13].toInt() and 0xFF,
                bytes[14].toInt() and 0xFF,
                bytes[15].toInt() and 0xFF,
            )
        return IpAddress(octets.joinToString("."), isPrivateIpv4(octets))
    }

    private fun isLinkLocal(bytes: ByteArray): Boolean = bytes[0] == 0xFE.toByte() && (bytes[1].toInt() and 0xC0) == 0x80

    private fun isUniqueLocal(bytes: ByteArray): Boolean = (bytes[0].toInt() and 0xFE) == 0xFC

    private fun formatIpv6(groups: IntArray): String {
        var bestStart = -1
        var bestLength = 0
        var index = 0
        while (index < groups.size) {
            if (groups[index] != 0) {
                index++
                continue
            }
            val start = index
            while (index < groups.size && groups[index] == 0) index++
            val length = index - start
            if (length > bestLength) {
                bestStart = start
                bestLength = length
            }
        }

        val text = StringBuilder()
        var cursor = 0
        while (cursor < groups.size) {
            if (cursor == bestStart && bestLength >= 2) {
                text.append("::")
                cursor += bestLength
            } else {
                if (text.isNotEmpty() && !text.endsWith(":")) text.append(':')
                text.append(groups[cursor].toString(16))
                cursor++
            }
        }
        return text.toString()
    }

    private fun origin(
        scheme: ServerScheme,
        host: String,
        port: Int?,
    ): ServerOrigin {
        val normalisedPort =
            when (scheme) {
                ServerScheme.Https -> port.takeUnless { it == 443 }
                ServerScheme.Http -> port.takeUnless { it == 80 }
            }
        return ServerOrigin(scheme, host, normalisedPort)
    }

    private fun fail(error: ServerAddressError): Nothing = throw AddressFailure(error)

    private data class HostInfo(
        val text: String,
        val isPrivate: Boolean,
    )

    private data class IpAddress(
        val text: String,
        val isPrivate: Boolean,
    )

    private class AddressFailure(
        val error: ServerAddressError,
    ) : Exception()
}

private fun Char.isAsciiLetterOrDigit(): Boolean = this in 'a'..'z' || this in '0'..'9'
