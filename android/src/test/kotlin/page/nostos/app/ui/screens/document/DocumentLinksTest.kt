package page.nostos.app.ui.screens.document

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class DocumentLinksTest {
    @Test
    fun studioUrlUsesTheWebRouteAndCarriesNoToken() {
        val url = writingStudioUrl("https://books.example.com/", "019b6f3e-4444-7000-8000-000000000071")
        assertEquals(
            "https://books.example.com/studio?writingId=019b6f3e-4444-7000-8000-000000000071",
            url,
        )
        assertFalse(url.contains("token"))
        assertFalse(url.contains("Bearer"))
        assertTrue(url.startsWith("https://books.example.com/studio"))
        assertFalse(url.contains("//studio"))
    }

    @Test
    fun studioUrlEncodesSpecialCharactersInTheId() {
        assertEquals(
            "http://selfhosted.test:8443/studio?writingId=a%20b%3Fc",
            writingStudioUrl("http://selfhosted.test:8443", "a b?c"),
        )
    }
}
