package page.nostos.app.data

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import page.nostos.app.testing.resetDownloadTestEnvironment

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class DownloadPreferencesTest {
    private lateinit var context: Application

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        resetDownloadTestEnvironment(context)
    }

    @Test
    fun wifiOnlyDefaultsToTrueAndPersistsChanges() {
        val first = SharedPrefsDownloadPreferences(context)
        assertTrue(first.wifiOnly.value)

        first.setWifiOnly(false)
        assertFalse(first.wifiOnly.value)

        val second = SharedPrefsDownloadPreferences(context)
        assertFalse(second.wifiOnly.value)
        second.setWifiOnly(true)
        assertTrue(second.wifiOnly.value)
        assertEquals(true, second.wifiOnly.value)
    }
}
