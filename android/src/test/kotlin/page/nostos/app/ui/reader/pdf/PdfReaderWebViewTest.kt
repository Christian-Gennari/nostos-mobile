package page.nostos.app.ui.reader.pdf

import android.app.Application
import android.graphics.Color
import android.view.ViewGroup
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.lang.reflect.Proxy

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PdfReaderWebViewTest {
    /** A web view that wraps its content gives its page no height, and the reader then reports the page before. */
    @Test
    fun thePageIsLaidOutWithTheHeightOfTheScreen() {
        val host =
            Proxy.newProxyInstance(
                javaClass.classLoader,
                arrayOf(PdfReaderBridgeHost::class.java),
            ) { _, _, _ -> null } as PdfReaderBridgeHost

        val webView =
            createPdfWebView(
                context = ApplicationProvider.getApplicationContext(),
                server = PdfAssetServer(File("book.pdf")) { null },
                bridge = PdfReaderBridge(host),
                backgroundColor = Color.WHITE,
                onError = {},
            )

        assertEquals(ViewGroup.LayoutParams.MATCH_PARENT, webView.layoutParams.height)
        assertEquals(ViewGroup.LayoutParams.MATCH_PARENT, webView.layoutParams.width)
    }
}
