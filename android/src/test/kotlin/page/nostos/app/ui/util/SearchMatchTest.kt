package page.nostos.app.ui.util

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchMatchTest {
    @Test
    fun marksWholeWordsThatStartWithAQueryToken() {
        val text = "Attention and attention span. Meditations."
        assertEquals(listOf(0..8, 14..22), matchedWordRanges(text, "att"))
        assertEquals(listOf(30..40), matchedWordRanges(text, "med"))
        assertEquals(emptyList<IntRange>(), matchedWordRanges(text, "tion"))
        assertEquals(emptyList<IntRange>(), matchedWordRanges(text, "!!!"))
    }

    @Test
    fun handlesSwedishLettersPrefixesAndMultipleTokens() {
        val text = "Ångermanland och äventyr i Älvdalen, Ångest."
        assertEquals(listOf(0..11, 37..42), matchedWordRanges(text, "ång"))
        assertEquals(listOf(17..23), matchedWordRanges(text, "även"))
        assertEquals(
            listOf(0..11, 17..23, 27..34, 37..42),
            matchedWordRanges(text, "ång älv även"),
        )
        assertEquals(emptyList<IntRange>(), matchedWordRanges(text, "ang"))
        assertEquals(emptyList<IntRange>(), matchedWordRanges("", "ång"))
    }

    @Test
    fun searchTokensFollowTheFtsTokenizerRules() {
        assertEquals(listOf("sver", "ång"), searchTokens("SVER, ång! ång"))
        assertEquals(emptyList<String>(), searchTokens("\"* ()"))
    }
}
