package page.nostos.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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
}
