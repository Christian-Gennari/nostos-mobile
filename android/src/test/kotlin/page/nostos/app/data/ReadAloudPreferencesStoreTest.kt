package page.nostos.app.data

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ReadAloudPreferencesStoreTest {
    private lateinit var app: Application

    @Before
    fun setUp() {
        app = RuntimeEnvironment.getApplication()
        app
            .getSharedPreferences(SharedPrefsReadAloudPreferencesStore.PREFS_NAME, Application.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @Test
    fun remembersTheVoiceAndSpeedOnThisPhone() {
        val store = SharedPrefsReadAloudPreferencesStore(app)
        assertNull(store.voice())
        assertEquals(1.0, store.rate(), 0.0001)

        store.setVoice("bf_emma")
        store.setRate(1.25)

        val reopened = SharedPrefsReadAloudPreferencesStore(app)
        assertEquals("bf_emma", reopened.voice())
        assertEquals(1.25, reopened.rate(), 0.0001)

        reopened.setVoice("device")
        assertEquals("device", SharedPrefsReadAloudPreferencesStore(app).voice())
    }

    @Test
    fun bringsAStoredSpeedAboveTheFastestOneOfferedDownToIt() {
        val prefs = app.getSharedPreferences(SharedPrefsReadAloudPreferencesStore.PREFS_NAME, Application.MODE_PRIVATE)
        prefs.edit().putString(SharedPrefsReadAloudPreferencesStore.KEY_RATE, "2").commit()
        assertEquals(1.5, SharedPrefsReadAloudPreferencesStore(app).rate(), 0.0001)

        prefs.edit().putString(SharedPrefsReadAloudPreferencesStore.KEY_RATE, "0.5").commit()
        assertEquals(1.0, SharedPrefsReadAloudPreferencesStore(app).rate(), 0.0001)

        prefs.edit().putString(SharedPrefsReadAloudPreferencesStore.KEY_RATE, "1.25").commit()
        assertEquals(1.25, SharedPrefsReadAloudPreferencesStore(app).rate(), 0.0001)
    }
}
