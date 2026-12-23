package page.nostos.app.data

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppHttpTest {
    @Test
    fun buildsCoverUrlWithWidthAndCacheKeyWithVersion() {
        assertEquals(
            "https://books.example.com/mobile/v1/books/book-1/cover?width=240",
            coverUrl("https://books.example.com/", "book-1", 240),
        )
        assertEquals(
            "http://192.168.1.20:5099/mobile/v1/books/book%201/cover?width=1",
            coverUrl("http://192.168.1.20:5099", "book 1", 0),
        )
        val key = coverCacheKey("book-1", "c-abc", 240)
        assertEquals(key, coverCacheKey("book-1", "c-abc", 240))
        assertNotEquals(key, coverCacheKey("book-1", "c-def", 240))
        assertNotEquals(key, coverCacheKey("book-1", "c-abc", 120))
        assertNotEquals(key, coverCacheKey("book-2", "c-abc", 240))
    }

    @Test
    fun allowsHttpsAndOnlyPrivatePlainHttp() {
        assertTrue(isAllowedNetworkAddress("https", "books.example.com"))
        assertTrue(isAllowedNetworkAddress("http", "192.168.1.20"))
        assertTrue(isAllowedNetworkAddress("http", "127.0.0.1"))
        assertTrue(isAllowedNetworkAddress("http", "localhost"))
        assertFalse(isAllowedNetworkAddress("http", "books.example.com"))
        assertFalse(isAllowedNetworkAddress("http", "8.8.8.8"))
        assertTrue(isAllowedCoverUrl("https://books.example.com/mobile/v1/books/1/cover?width=100"))
        assertTrue(isAllowedCoverUrl("http://192.168.1.20:5099/mobile/v1/books/1/cover?width=100"))
        assertFalse(isAllowedCoverUrl("http://books.example.com/mobile/v1/books/1/cover?width=100"))
        assertFalse(isAllowedCoverUrl("ftp://books.example.com/cover"))
        assertFalse(isAllowedCoverUrl("not a url"))
    }

    @Test
    fun coversUseFixedWidthsAndFallBackToOtherCachedSizes() {
        assertEquals(240, coverRequestWidth(1))
        assertEquals(240, coverRequestWidth(240))
        assertEquals(480, coverRequestWidth(241))
        assertEquals(480, coverRequestWidth(480))
        assertEquals(960, coverRequestWidth(481))
        assertEquals(960, coverRequestWidth(2000))
        assertEquals(listOf(240, 960), fallbackCoverWidths(480))
        assertEquals(listOf(480, 960), fallbackCoverWidths(200))
        assertEquals(listOf(480, 240), fallbackCoverWidths(900))
        assertTrue(fallbackCoverWidths(240).none { it == 240 })
        assertEquals(COVER_REQUEST_WIDTHS.toSet(), (fallbackCoverWidths(240) + 240).toSet())
    }

    @Test
    fun bookFileNamesUseCheckedIdsAndKnownExtensions() {
        val id = "019b6f3e-4444-7000-8000-000000000001"
        assertEquals("$id.epub", safeBookFileName(id, "epub"))
        assertEquals("$id.m4b", safeBookFileName(id, "M4B"))
        assertEquals("$id.epub", safeBookFileName(id, " EPUB "))
        assertEquals("$id.bin", safeBookFileName(id, "../evil.sh"))
        assertEquals("$id.bin", safeBookFileName(id, null))
        assertNull(safeBookFileName("../../etc/passwd", "epub"))
        assertNull(safeBookFileName("019b6f3e-4444-7000-8000-00000000000/", "epub"))
        assertNull(safeBookFileName("not a uuid", "epub"))
    }

    @Test
    fun sendsTokenOnlyToTheSessionOriginWithoutAnExistingHeader() {
        val origin = "https://books.example.com:8443"
        val token = "secret-token"
        assertEquals(
            token,
            tokenForRequest(
                "https://books.example.com:8443/mobile/v1/books".toHttpUrl(),
                origin,
                token,
                existingAuthorization = null,
            ),
        )
        assertNull(
            "other host",
            tokenForRequest(
                "https://other.example.com:8443/mobile/v1/books".toHttpUrl(),
                origin,
                token,
                existingAuthorization = null,
            ),
        )
        assertNull(
            "other port",
            tokenForRequest(
                "https://books.example.com:9443/mobile/v1/books".toHttpUrl(),
                origin,
                token,
                existingAuthorization = null,
            ),
        )
        assertNull(
            "default port differs from explicit port",
            tokenForRequest(
                "https://books.example.com/mobile/v1/books".toHttpUrl(),
                origin,
                token,
                existingAuthorization = null,
            ),
        )
        assertNull(
            "other scheme",
            tokenForRequest(
                "http://books.example.com:8443/mobile/v1/books".toHttpUrl(),
                origin,
                token,
                existingAuthorization = null,
            ),
        )
        assertNull(
            "existing header",
            tokenForRequest(
                "https://books.example.com:8443/mobile/v1/books".toHttpUrl(),
                origin,
                token,
                existingAuthorization = "Bearer stale",
            ),
        )
        assertNull(
            "no session",
            tokenForRequest(
                "https://books.example.com:8443/mobile/v1/books".toHttpUrl(),
                null,
                token,
                existingAuthorization = null,
            ),
        )
        assertNull(
            "other path",
            tokenForRequest(
                "https://books.example.com:8443/other".toHttpUrl(),
                origin,
                token,
                existingAuthorization = null,
            ),
        )
        assertEquals(
            token,
            tokenForRequest(
                "https://books.example.com/mobile/v1/books".toHttpUrl(),
                "https://books.example.com",
                token,
                existingAuthorization = null,
            ),
        )
    }
}
