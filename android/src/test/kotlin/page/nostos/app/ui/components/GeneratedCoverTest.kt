package page.nostos.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GeneratedCoverTest {
    /** The web app asserts the same table, 1-based (generated-cover.spec.ts). */
    @Test
    fun aTitleHasTheSameClothAsOnTheWeb() {
        val cloths =
            listOf("Meditations", "Walden", "The Brothers Karamazov", "Röda rummet", "罪と罰")
                .map { coverClothIndex(it) + 1 }
        assertEquals(listOf(7, 3, 6, 5, 6), cloths)
        assertEquals(coverClothIndex("The Brothers Karamazov"), coverClothIndex("  the  BROTHERS Karamazov "))
    }

    @Test
    fun theMonogramIsTheFirstLetterOrDigit() {
        assertEquals("W", coverMonogram("“walden”"))
        assertEquals("1", coverMonogram("1984"))
        assertEquals("…", coverMonogram("…"))
        assertEquals("?", coverMonogram(" "))
    }

    /** The web app asserts the same titles (generated-cover.spec.ts). */
    @Test
    fun theMonogramSkipsALeadingArticle() {
        val titles =
            listOf(
                "The Old Man and the Sea",
                "The Metamorphosis",
                "A Room of One’s Own",
                "“The Dead”",
                "Den allvarsamma leken",
                "L’Étranger",
            )
        assertEquals(listOf("O", "M", "R", "D", "A", "É"), titles.map(::coverMonogram))
        // Not an article: the whole title, part of a word, or an initial.
        val whole = listOf("The", "A", "Theogony", "Ansichten", "A. B. C.")
        assertEquals(listOf("T", "A", "T", "A", "A"), whole.map(::coverMonogram))
    }

    @Test
    fun longTitlesAndWordsShrinkTheType() {
        assertEquals(0.13f, coverTitleFraction("Walden"), 0f)
        assertTrue(coverTitleFraction("Antidisestablishmentarianism") < 0.061f)
        assertEquals(0.13f, coverTitleFraction(""), 0f)
    }
}
