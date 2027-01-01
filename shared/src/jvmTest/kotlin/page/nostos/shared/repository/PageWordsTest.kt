package page.nostos.shared.repository

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PageWordsTest {
    /** One line of [text] is one line of the page; an empty one starts a paragraph. */
    private fun page(text: String): List<PageWord> {
        var line = 0
        return text.split("\n\n").flatMapIndexed { paragraph, lines ->
            lines.lines().flatMap { words ->
                val at = line++
                words.split(" ").map { PageWord(it, line = at, paragraph = paragraph) }
            }
        }
    }

    private val words =
        page(
            "VII\n\nBut these are all golden dreams. Oh, tell me,\nwho was it first announced, that man does nas-\n" +
                "ty things? Mr. Rarey knew it! It was so.",
        )

    private fun sentenceOf(word: String) = pageText(words, sentenceAt(words, words.indexOfFirst { it.text == word }))

    @Test
    fun linesRunOnAndBrokenWordsAreJoined() {
        assertEquals("VII\n\nBut these", pageText(words, 0..2))
        assertEquals(
            "does nasty things?",
            pageText(
                words,
                words.indexOfFirst { it.text == "does" }..words.indexOfFirst { it.text == "things?" },
            ),
        )
        assertEquals("", pageText(emptyList()))
    }

    @Test
    fun aTapFindsTheWholeSentence() {
        assertEquals("But these are all golden dreams.", sentenceOf("golden"))
        assertEquals("Oh, tell me, who was it first announced, that man does nasty things?", sentenceOf("announced,"))
        assertEquals("Mr. Rarey knew it!", sentenceOf("Rarey"))
        assertEquals("VII", sentenceOf("VII"))
        assertEquals(listOf("VII", "But", "Oh,", "Mr.", "It"), sentences(words).map { words[it.first].text })
    }

    @Test
    fun speechGoesOnInLowerCase() {
        val speech = page("“Oh!” she said. “No.” He left.")
        assertEquals("“Oh!” she said.", pageText(speech, sentenceAt(speech, 0)))
    }

    @Test
    fun theQuoteIsFoundThoughThePhotoWasMisread() {
        val misread = words.map { if (it.text == "golden") it.copy(text = "goIden") else it }
        assertEquals(
            "But these are all goIden dreams.",
            pageText(misread, findOnPage(misread, "But these are all golden dreams.")!!),
        )
        assertEquals("nasty things?", pageText(words, findOnPage(words, "nasty things")!!))
        assertEquals(
            "It was so.",
            pageText(words, findOnPage(words, "It was so.")!!),
        )
    }

    @Test
    fun aQuoteFromElsewhereIsNotMarked() {
        assertNull(findOnPage(words, "Call me Ishmael, some years ago, never mind how long precisely."))
        assertNull(findOnPage(emptyList(), "golden"))
        assertNull(findOnPage(words, " … "))
    }

    @Test
    fun linesWithoutPlacesStillGiveWords() {
        val plain = pageWordsFromLines(listOf("One two", "three"))
        assertEquals("One two three", pageText(plain))
        assertEquals(false, plain.any { it.placed })
    }
}
