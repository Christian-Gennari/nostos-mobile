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
class CfiSpikeTest {
    @Test
    fun readsWebCfiDecorationInReadium() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val intent = Intent(context, CfiSpikeActivity::class.java)
        ActivityScenario.launch<CfiSpikeActivity>(intent).use { scenario ->
            var raw: String? = null
            val deadline = System.currentTimeMillis() + 90_000L
            while (raw == null && System.currentTimeMillis() < deadline) {
                scenario.onActivity { activity ->
                    raw = activity.resultJson
                }
                if (raw == null) {
                    Thread.sleep(200L)
                }
            }
            val loaded = raw
            assertTrue("CfiSpikeActivity did not finish in time", loaded != null)
            val result = JSONObject(loaded ?: "{}")
            println("CFI_SPIKE_TEST " + result.toString())
            assertTrue("CFI spike failed: $result", result.optBoolean("ok"))
            val cases = result.getJSONArray("cases")
            assertTrue("No cases ran", cases.length() >= 3)
            for (index in 0 until cases.length()) {
                val case = cases.getJSONObject(index)
                assertTrue("Case ${case.optString("category")} failed: $case", case.optBoolean("ok"))
            }
        }
    }
}
