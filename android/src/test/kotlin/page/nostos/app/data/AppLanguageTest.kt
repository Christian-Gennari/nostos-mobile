package page.nostos.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class AppLanguageTest {
    @Test
    fun storageValuesRoundTripAndUnknownFallsBackToSystem() {
        assertEquals(AppLanguage.System, AppLanguage.fromStorage("system"))
        assertEquals(AppLanguage.English, AppLanguage.fromStorage("en"))
        assertEquals(AppLanguage.Swedish, AppLanguage.fromStorage("sv"))
        assertEquals(AppLanguage.System, AppLanguage.fromStorage(null))
        assertEquals(AppLanguage.System, AppLanguage.fromStorage(""))
        assertEquals(AppLanguage.System, AppLanguage.fromStorage("de"))
        assertEquals(AppLanguage.System, AppLanguage.fromStorage("EN"))
    }

    @Test
    fun languageTagsMatchSupportedLanguagesAndIgnoreRegionAndCase() {
        assertEquals(AppLanguage.English, AppLanguage.fromLanguageTag("en"))
        assertEquals(AppLanguage.English, AppLanguage.fromLanguageTag("en-US"))
        assertEquals(AppLanguage.English, AppLanguage.fromLanguageTag(" EN-gb "))
        assertEquals(AppLanguage.Swedish, AppLanguage.fromLanguageTag("sv"))
        assertEquals(AppLanguage.Swedish, AppLanguage.fromLanguageTag("sv-SE"))
        assertEquals(AppLanguage.Swedish, AppLanguage.fromLanguageTag("SV"))
        assertEquals(AppLanguage.System, AppLanguage.fromLanguageTag(null))
        assertEquals(AppLanguage.System, AppLanguage.fromLanguageTag(""))
        assertEquals(AppLanguage.System, AppLanguage.fromLanguageTag("de-DE"))
    }
}
