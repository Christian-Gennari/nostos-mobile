package page.nostos.shared.readaloud

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ReadAloudLanguageTest {
    @Test
    fun acceptsATagAndALanguageNameAndRefusesToGuess() {
        assertEquals("en", languageTagFromCatalogue("en"))
        assertEquals("pt-BR", languageTagFromCatalogue("pt_BR"))
        assertEquals("en", languageTagFromCatalogue("English"))
        assertEquals("it", languageTagFromCatalogue(" Italiano "))
        assertNull(languageTagFromCatalogue("Klingon"))
        assertNull(languageTagFromCatalogue(""))
        assertNull(languageTagFromCatalogue(null))
    }

    @Test
    fun readsThreeLetterCodesAndRefusesUndetermined() {
        assertEquals("en", languageTagFromCatalogue("eng"))
        assertEquals("EN", languageTagFromCatalogue("EN"))
        assertEquals("fr", languageTagFromCatalogue("fre"))
        assertEquals("pt-BR", languageTagFromCatalogue("por-BR"))
        assertNull(languageTagFromCatalogue("und"))
    }
}
