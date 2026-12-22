package page.nostos.shared.server

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.test.fail

class ServerAddressParserTest {
    @Test
    fun publicHostWithoutSchemeUsesHttps() {
        assertEquals(listOf("https://nostos.example.com"), origins("nostos.example.com"))
    }

    @Test
    fun pathQueryAndFragmentAreDropped() {
        assertEquals(listOf("https://x.y"), origins("https://x.y/path/?q=1#frag"))
        assertEquals(listOf("https://nostos.example.com"), origins("nostos.example.com/setup"))
    }

    @Test
    fun hostIsLowercasedAndTrailingDotRemoved() {
        assertEquals(listOf("https://nostos.example.com"), origins("HTTPS://Nostos.Example.COM./Path"))
    }

    @Test
    fun explicitHttpsKeepsCustomPort() {
        assertEquals(listOf("https://example.com:8443"), origins("https://example.com:8443"))
    }

    @Test
    fun defaultPortsAreDropped() {
        assertEquals(listOf("https://example.com"), origins("https://example.com:443"))
        assertEquals(listOf("http://192.168.1.1"), origins("http://192.168.1.1:80"))
    }

    @Test
    fun portIsKeptWhenItIsNotTheSchemeDefault() {
        assertEquals(listOf("https://example.com:80"), origins("example.com:80"))
    }

    @Test
    fun privateIpv4WithPortTriesHttpsThenHttp() {
        assertEquals(
            listOf("https://192.168.1.20:5099", "http://192.168.1.20:5099"),
            origins("192.168.1.20:5099"),
        )
    }

    @Test
    fun privateNameTriesHttpsThenHttp() {
        assertEquals(listOf("https://myserver", "http://myserver"), origins("myserver"))
        assertEquals(listOf("https://myserver:5099", "http://myserver:5099"), origins("myserver:5099"))
    }

    @Test
    fun localNamesArePrivate() {
        assertEquals(listOf("https://nas.local", "http://nas.local"), origins("nas.local"))
        assertEquals(listOf("https://printer.lan", "http://printer.lan"), origins("printer.lan"))
        assertEquals(listOf("https://x.home.arpa", "http://x.home.arpa"), origins("x.home.arpa"))
    }

    @Test
    fun explicitHttpOnPrivateHostIsAllowed() {
        assertEquals(listOf("http://192.168.1.20:5099"), origins("http://192.168.1.20:5099"))
        assertEquals(listOf("http://127.0.0.1:5099"), origins("http://127.0.0.1:5099"))
        assertEquals(listOf("http://nas.local"), origins("http://nas.local"))
    }

    @Test
    fun explicitHttpOnPublicHostIsRefused() {
        assertEquals(
            ServerAddressError.InsecurePublicHost("nostos.example.com"),
            error("http://nostos.example.com"),
        )
    }

    @Test
    fun lookAlikePrivateHostIsPublic() {
        assertEquals(
            ServerAddressError.InsecurePublicHost("192.168.1.1.example.com"),
            error("http://192.168.1.1.example.com"),
        )
        assertEquals(
            listOf("https://192.168.1.1.example.com"),
            origins("192.168.1.1.example.com"),
        )
    }

    @Test
    fun userInfoIsRefused() {
        assertEquals(ServerAddressError.UserInfoNotAllowed, error("https://user:pass@example.com"))
        assertEquals(ServerAddressError.UserInfoNotAllowed, error("user@example.com"))
        assertEquals(ServerAddressError.UserInfoNotAllowed, error("https://user@192.168.1.20"))
    }

    @Test
    fun otherSchemesAreRefused() {
        assertEquals(ServerAddressError.UnsupportedScheme("ftp"), error("ftp://example.com"))
        assertEquals(ServerAddressError.UnsupportedScheme("file"), error("file:///etc/hosts"))
        assertEquals(ServerAddressError.UnsupportedScheme("ws"), error("WS://example.com"))
    }

    @Test
    fun invalidPortsAreRefused() {
        listOf("example.com:0", "example.com:65536", "example.com:", "example.com:abc", "example.com:-1")
            .forEach { input ->
                assertEquals(ServerAddressError.InvalidPort, error(input), input)
            }
    }

    @Test
    fun portBoundsAreAccepted() {
        assertEquals(listOf("https://example.com:1"), origins("example.com:1"))
        assertEquals(listOf("https://example.com:65535"), origins("example.com:65535"))
    }

    @Test
    fun loopbackIsPrivate() {
        assertEquals(
            listOf("https://127.0.0.1:5099", "http://127.0.0.1:5099"),
            origins("127.0.0.1:5099"),
        )
    }

    @Test
    fun rfc1918RangesArePrivate() {
        listOf("10.0.0.1", "172.16.0.1", "172.31.255.255", "192.168.0.1").forEach { input ->
            assertEquals(listOf("https://$input", "http://$input"), origins(input), input)
        }
    }

    @Test
    fun adjacentPublicRangesAreNotPrivate() {
        listOf("11.0.0.1", "172.15.0.1", "172.32.0.1", "192.169.0.1").forEach { input ->
            assertEquals(listOf("https://$input"), origins(input), input)
        }
    }

    @Test
    fun linkLocalIpv4IsPrivate() {
        assertEquals(
            listOf("https://169.254.10.10", "http://169.254.10.10"),
            origins("169.254.10.10"),
        )
    }

    @Test
    fun tailscaleRangeIsPrivate() {
        listOf("100.64.0.1", "100.127.255.254").forEach { input ->
            assertEquals(listOf("https://$input", "http://$input"), origins(input), input)
        }
        listOf("100.63.0.1", "100.128.0.1").forEach { input ->
            assertEquals(listOf("https://$input"), origins(input), input)
        }
    }

    @Test
    fun ipv6LoopbackAndLocalRangesArePrivate() {
        assertEquals(listOf("https://[::1]:5099", "http://[::1]:5099"), origins("[::1]:5099"))
        listOf("fc00::1", "fd12:3456::1", "fe80::1", "fd00::5").forEach { input ->
            assertEquals(listOf("https://[$input]", "http://[$input]"), origins("[$input]"), input)
        }
    }

    @Test
    fun globalIpv6IsPublic() {
        assertEquals(listOf("https://[2606:4700::1111]"), origins("[2606:4700::1111]"))
        assertEquals(
            ServerAddressError.InsecurePublicHost("2606:4700::1111"),
            error("http://[2606:4700::1111]"),
        )
    }

    @Test
    fun bareIpv6IsAccepted() {
        assertEquals(listOf("https://[::1]", "http://[::1]"), origins("::1"))
        assertEquals(listOf("https://[fe80::1]", "http://[fe80::1]"), origins("fe80::1"))
    }

    @Test
    fun ipv6IsNormalised() {
        assertEquals(
            listOf("https://[2001:db8::1]"),
            origins("2001:0DB8:0000:0000:0000:0000:0000:0001"),
        )
        assertEquals(listOf("https://[::1]", "http://[::1]"), origins("0:0:0:0:0:0:0:1"))
    }

    @Test
    fun ipv4MappedIpv6FollowsIpv4Rules() {
        assertEquals(
            listOf("https://[::ffff:192.168.1.20]", "http://[::ffff:192.168.1.20]"),
            origins("[::ffff:192.168.1.20]"),
        )
        assertEquals(listOf("https://[::ffff:8.8.8.8]"), origins("[::ffff:8.8.8.8]"))
    }

    @Test
    fun blankInputIsRefused() {
        assertEquals(ServerAddressError.BlankInput, error(""))
        assertEquals(ServerAddressError.BlankInput, error("   "))
    }

    @Test
    fun invalidHostsAreRefused() {
        listOf(
            "exa mple.com",
            "-bad.com",
            "bad-.com",
            "999.1.1.1",
            "192.168.001.020",
            "[::zz]",
            "[::1",
            "https://",
            "https://:5099",
        ).forEach { input ->
            assertEquals(ServerAddressError.InvalidHost, error(input), input)
        }
    }

    @Test
    fun schemeIsCaseInsensitive() {
        assertEquals(listOf("http://192.168.1.20"), origins("HTTP://192.168.1.20"))
    }

    @Test
    fun candidatesCarryTheirParts() {
        val result = ServerAddressParser.parse("http://192.168.1.20:5099")
        assertIs<ServerAddressResult.Candidates>(result)
        assertEquals(ServerScheme.Http, result.origins.single().scheme)
        assertEquals("192.168.1.20", result.origins.single().host)
        assertEquals(5099, result.origins.single().port)
    }

    @Test
    fun privateHostClassificationMatchesTheParser() {
        listOf(
            "127.0.0.1",
            "10.1.2.3",
            "172.16.0.1",
            "192.168.1.20",
            "169.254.1.1",
            "100.64.0.1",
            "::1",
            "fd00::5",
            "fe80::1",
            "nas.local",
            "myserver",
            "[::1]",
        ).forEach { host ->
            assertTrue(ServerAddressParser.isPrivateHost(host), host)
        }
        listOf("8.8.8.8", "172.15.0.1", "192.169.0.1", "example.com", "192.168.1.1.example.com", "::ffff:8.8.8.8", "not a host")
            .forEach { host ->
                assertFalse(ServerAddressParser.isPrivateHost(host), host)
            }
    }

    private fun origins(input: String): List<String> =
        when (val result = ServerAddressParser.parse(input)) {
            is ServerAddressResult.Candidates -> result.origins.map { it.url }
            is ServerAddressResult.Invalid -> fail("Expected candidates for \"$input\", got ${result.error}")
        }

    private fun error(input: String): ServerAddressError =
        when (val result = ServerAddressParser.parse(input)) {
            is ServerAddressResult.Candidates -> fail("Expected an error for \"$input\", got ${result.origins}")
            is ServerAddressResult.Invalid -> result.error
        }
}
