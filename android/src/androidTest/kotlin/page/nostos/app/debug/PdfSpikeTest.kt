package page.nostos.app.debug

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PdfSpikeTest {
    @Test
    fun comparesPhoneAndWebHighlights() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val intent = Intent(context, PdfSpikeActivity::class.java)
        ActivityScenario.launch<PdfSpikeActivity>(intent).use { scenario ->
            var raw: String? = null
            val deadline = System.currentTimeMillis() + 300_000L
            while (raw == null && System.currentTimeMillis() < deadline) {
                scenario.onActivity { activity ->
                    raw = activity.resultJson
                }
                if (raw == null) {
                    Thread.sleep(250L)
                }
            }
            val loaded = raw
            assertTrue("PdfSpikeActivity did not finish in time", loaded != null)
            val result = JSONObject(loaded ?: "{}")
            val routes = result.getJSONObject("routes")
            // One line per route and fixture: logcat cuts a line at about 4,000 characters.
            println("PDF_SPIKE_TEST environment " + result.opt("webViewEnvironment"))
            for (route in routes.keys()) {
                val fixtures = routes.getJSONObject(route)
                for (id in fixtures.keys()) {
                    val fixture = JSONObject(fixtures.getJSONObject(id).toString()).apply { remove("byPage") }
                    println("PDF_SPIKE_TEST $route $id $fixture")
                }
            }
            assertTrue("PDF spike failed, see the PDF_SPIKE_TEST lines", result.optBoolean("ok"))
            val web = routes.getJSONObject("webview")
            val pdfium = routes.getJSONObject("pdfium")
            val ids =
                listOf(
                    "01-911-commission-report",
                    "02-sidewalk-by-design",
                    "03-synthetic-rotated-crop",
                )
            for (id in ids) {
                val webFixture = web.getJSONObject(id)
                val pdfiumFixture = pdfium.getJSONObject(id)
                assertTrue("webview $id failed: $webFixture", webFixture.optBoolean("ok"))
                assertTrue("pdfium $id failed: $pdfiumFixture", pdfiumFixture.optBoolean("ok"))
                assertTrue("webview $id processed fewer than 20", webFixture.optInt("count") >= 20)
                assertTrue("pdfium $id processed fewer than 20", pdfiumFixture.optInt("count") >= 20)
                assertTrue(
                    "webview $id has no overlap values",
                    webFixture.has("phoneOverlapMin") && webFixture.has("phoneOverlapMedian"),
                )
                assertTrue(
                    "pdfium $id has no overlap values",
                    pdfiumFixture.has("phoneOverlapMin") && pdfiumFixture.has("phoneOverlapMedian"),
                )
                val webTimings = webFixture.getJSONObject("timings")
                val pdfiumTimings = pdfiumFixture.getJSONObject("timings")
                assertTrue(
                    "webview $id timings missing",
                    webTimings.has("openMs") && webTimings.has("firstPageMs"),
                )
                assertTrue(
                    "pdfium $id timings missing",
                    pdfiumTimings.has("openMs") && pdfiumTimings.has("firstPageMs"),
                )
            }
        }
    }
}
