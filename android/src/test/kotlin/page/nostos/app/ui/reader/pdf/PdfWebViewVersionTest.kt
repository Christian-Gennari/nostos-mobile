package page.nostos.app.ui.reader.pdf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfWebViewVersionTest {
    @Test
    fun parsesChromeMajorFromWebViewUserAgents() {
        val modern =
            "Mozilla/5.0 (Linux; Android 15; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) " +
                "Version/4.0 Chrome/124.0.6367.219 Mobile Safari/537.36"
        val oldest =
            "Mozilla/5.0 (Linux; Android 10; SM-G973F) AppleWebKit/537.36 (KHTML, like Gecko) " +
                "Version/4.0 Chrome/80.0.3987.132 Mobile Safari/537.36"
        assertEquals(124, PdfWebViewVersion.parseMajor(modern))
        assertEquals(80, PdfWebViewVersion.parseMajor(oldest))
    }

    @Test
    fun returnsNullForMissingOrMalformedChromeVersion() {
        assertNull(PdfWebViewVersion.parseMajor(null))
        assertNull(PdfWebViewVersion.parseMajor(""))
        assertNull(PdfWebViewVersion.parseMajor("Mozilla/5.0 Version/4.0 Mobile Safari/537.36"))
        assertNull(PdfWebViewVersion.parseMajor("Mozilla/5.0 Chrome/abc Mobile Safari/537.36"))
        assertNull(PdfWebViewVersion.parseMajor("Mozilla/5.0 Chrome/ Mobile Safari/537.36"))
    }

    @Test
    fun gateRequiresAndroidSystemWebView80OrNewer() {
        assertFalse(PdfWebViewVersion.isSupported(null))
        assertFalse(PdfWebViewVersion.isSupported(0))
        assertFalse(PdfWebViewVersion.isSupported(79))
        assertTrue(PdfWebViewVersion.isSupported(80))
        assertTrue(PdfWebViewVersion.isSupported(81))
        assertTrue(PdfWebViewVersion.isSupported(124))
        assertEquals(80, PdfWebViewVersion.MIN_MAJOR)
    }
}
