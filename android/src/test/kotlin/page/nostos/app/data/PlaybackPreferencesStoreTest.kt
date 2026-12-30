package page.nostos.app.data

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PlaybackPreferencesStoreTest {
    private val app: Application = RuntimeEnvironment.getApplication()

    @Test
    fun remembersAFineSpeedPerBookAndTheLastChosenOne() {
        val store = SharedPrefsPlaybackPreferencesStore(app)
        assertNull(store.speedFor("book-1"))
        assertNull(store.lastChosenSpeed())

        store.setSpeed("book-1", 1.15f)
        store.setLastChosenSpeed(1.35f)

        val reopened = SharedPrefsPlaybackPreferencesStore(app)
        assertEquals(1.15f, reopened.speedFor("book-1"))
        assertNull(reopened.speedFor("book-2"))
        assertEquals(1.35f, reopened.lastChosenSpeed())
    }
}
