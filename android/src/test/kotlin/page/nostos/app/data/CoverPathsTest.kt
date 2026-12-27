package page.nostos.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CoverPathsTest {
    @Test
    fun resolvesSameOriginMobilePathsAndKeepsExistingEncoding() {
        val origin = "https://nostos.test"

        assertEquals(
            "https://nostos.test/mobile/v1/books/book-1/cover?width=240",
            coverUrlFromPath(origin, "/mobile/v1/books/book-1/cover", 240),
        )
        assertEquals(
            "https://nostos.test/mobile/v1/discover/providers/foo/items/a%2Fb%20c/cover",
            coverUrlFromPath(
                origin,
                "/mobile/v1/discover/providers/foo/items/a%2Fb%20c/cover",
                240,
            ),
        )
        assertEquals(
            "https://nostos.test/mobile/v1/discover/providers/foo/items/books%3A123/cover",
            coverUrlFromPath(
                origin,
                "/mobile/v1/discover/providers/foo/items/books%3A123/cover",
                480,
            ),
        )
        assertEquals(
            "http://192.168.1.20:5099/mobile/v1/books/a/cover?width=240",
            coverUrlFromPath("http://192.168.1.20:5099/", "/mobile/v1/books/a/cover", 240),
        )
    }

    @Test
    fun rejectsThirdPartyAndNonMobilePaths() {
        val origin = "https://nostos.test"
        assertNull(coverUrlFromPath(origin, null, 240))
        assertNull(coverUrlFromPath(origin, "", 240))
        assertNull(coverUrlFromPath(origin, "https://evil.example/cover.jpg", 240))
        assertNull(coverUrlFromPath(origin, "//evil.example/mobile/v1/books/a/cover", 240))
        assertNull(coverUrlFromPath(origin, "/api/books/a/cover", 240))
        assertNull(coverUrlFromPath(origin, "/mobile/v1/../admin", 240))
        assertNull(coverUrlFromPath(origin, "/mobile/v1/books/a/cover#fragment", 240))
        assertNull(coverUrlFromPath(origin, "/mobile/v1/books/a/cover with space", 240))
        assertNull(coverUrlFromPath("not a url", "/mobile/v1/books/a/cover", 240))
        assertNull(coverUrlFromPath("http://example.com", "/mobile/v1/books/a/cover", 240))
    }
}
