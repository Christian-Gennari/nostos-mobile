package page.nostos.app.data

import android.app.Application
import android.app.LocaleManager
import android.os.Build
import android.os.LocaleList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class LanguageStoreTest {
    private lateinit var app: Application

    @Before
    fun setUp() {
        app = RuntimeEnvironment.getApplication()
        app
            .getSharedPreferences(LanguageStore.PREFS_NAME, Application.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            localeManager().applicationLocales = LocaleList.getEmptyLocaleList()
        }
    }

    private fun localeManager(): LocaleManager = app.getSystemService(LocaleManager::class.java)

    @Test
    fun storeDefaultsToSystemWhenNothingIsStored() {
        val store = LanguageStore(app)
        assertEquals(AppLanguage.System, store.language.value)
        assertEquals(AppLanguage.System, store.currentLanguage())
    }

    @Test
    fun storePersistsSelectionUpdatesStateAndAppliesLocaleManager() {
        val store = LanguageStore(app)
        store.setLanguage(AppLanguage.Swedish)

        assertEquals(AppLanguage.Swedish, store.language.value)
        assertEquals(
            "sv",
            app
                .getSharedPreferences(LanguageStore.PREFS_NAME, Application.MODE_PRIVATE)
                .getString(LanguageStore.KEY_LANGUAGE, null),
        )
        assertEquals("sv", localeManager().applicationLocales[0].toLanguageTag())
        assertEquals(AppLanguage.Swedish, LanguageStore(app).language.value)

        store.setLanguage(AppLanguage.English)
        assertEquals(AppLanguage.English, store.language.value)
        assertEquals("en", localeManager().applicationLocales[0].toLanguageTag())
        assertEquals(AppLanguage.English, LanguageStore(app).language.value)

        store.setLanguage(AppLanguage.System)
        assertEquals(AppLanguage.System, store.language.value)
        assertTrue(localeManager().applicationLocales.isEmpty)
        assertEquals(
            "system",
            app
                .getSharedPreferences(LanguageStore.PREFS_NAME, Application.MODE_PRIVATE)
                .getString(LanguageStore.KEY_LANGUAGE, null),
        )
        assertEquals(AppLanguage.System, LanguageStore(app).language.value)
    }

    @Test
    fun storeReadsLocaleManagerBeforeStoredPreference() {
        app
            .getSharedPreferences(LanguageStore.PREFS_NAME, Application.MODE_PRIVATE)
            .edit()
            .putString(LanguageStore.KEY_LANGUAGE, AppLanguage.English.storageValue)
            .commit()
        localeManager().applicationLocales = LocaleList.forLanguageTags("sv")

        val store = LanguageStore(app)
        assertEquals(AppLanguage.Swedish, store.language.value)
        assertEquals(AppLanguage.Swedish, store.currentLanguage())
    }

    @Test
    fun refreshPicksUpLocaleManagerChangesMadeInSystemSettings() {
        val store = LanguageStore(app)
        assertEquals(AppLanguage.System, store.language.value)

        localeManager().applicationLocales = LocaleList.forLanguageTags("sv")
        store.refresh()
        assertEquals(AppLanguage.Swedish, store.language.value)

        localeManager().applicationLocales = LocaleList.forLanguageTags("en")
        store.refresh()
        assertEquals(AppLanguage.English, store.language.value)
    }
}
