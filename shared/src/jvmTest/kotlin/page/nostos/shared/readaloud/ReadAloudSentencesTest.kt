package page.nostos.shared.readaloud

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The web app's own read-aloud sentence cases, ported to the shared splitter.
 * Every span's offset must point at its own text, and a span must be a unit a
 * listener would call a sentence.
 */
class ReadAloudSentencesTest {
    private fun texts(
        value: String,
        language: String? = null,
    ): List<String> = splitReadAloudSentences(value, language).map { it.text }

    @Test
    fun keepsEachSpanAddressableByItsOffset() {
        val source = "It was a bright cold day in April. The clocks were striking thirteen, all of them.\nChapter Two"
        for (span in splitReadAloudSentences(source, "en")) {
            assertEquals(span.text, source.substring(span.start, span.start + span.length))
        }
    }

    @Test
    fun doesNotSayNoteNumbersOrLineReferencesAndSplitsAroundThem() {
        val source =
            "For instance when someone is asleep or insane or drunk.185 So as a result there are [1147A] two ways of having premises."
        val spans = splitReadAloudSentences(source, "en")

        assertEquals(
            listOf(
                "For instance when someone is asleep or insane or drunk.",
                "So as a result there are two ways of having premises.",
            ),
            spans.map { it.text },
        )
        // The mark still covers the printed words, reference included.
        assertEquals(
            "So as a result there are [1147A] two ways of having premises.",
            source.substring(spans[1].start, spans[1].start + spans[1].length),
        )
    }

    @Test
    fun keepsNumbersThatArePartOfTheSentence() {
        assertEquals(
            listOf(
                "The year was 1984, as far as he could tell.",
                "Pi is 3.14 and the train left at 5:30 sharp.",
            ),
            texts("The year was 1984, as far as he could tell. Pi is 3.14 and the train left at 5:30 sharp.", "en"),
        )
    }

    @Test
    fun splitsSentencesInsideABlockAndTreatsANewlineAsAHardBreak() {
        assertEquals(
            listOf(
                "It was a bright cold day in April.",
                "The clocks were striking thirteen, all of them.",
                "Chapter Two",
            ),
            texts("It was a bright cold day in April. The clocks were striking thirteen, all of them.\nChapter Two", "en"),
        )
    }

    @Test
    fun doesNotEndASentenceAtATitleOrAnInitial() {
        assertEquals(
            listOf(
                "“My dear Mr. Bennet,” said his lady to him one day, “have you heard the news?”",
                "Mr. Bennet replied that he had not.",
            ),
            texts(
                "“My dear Mr. Bennet,” said his lady to him one day, “have you heard the news?” Mr. Bennet replied that he had not.",
                "en",
            ),
        )
        assertEquals(1, texts("The book was written by J. R. R. Tolkien in the nineteen thirties.", "en").size)
    }

    @Test
    fun joinsAShortFragmentToItsNeighbour() {
        assertEquals(
            listOf("“No.” He closed the door behind him and went out."),
            texts("“No.” He closed the door behind him and went out.", "en"),
        )
        assertEquals(
            listOf("He closed the door behind him and went out. “No.”"),
            texts("He closed the door behind him and went out. “No.”", "en"),
        )
    }

    @Test
    fun cutsAVeryLongSentenceAtAPauseLosingNoWords() {
        val clause = "and the road went ever on and on, down from the door where it began"
        val long = (1..12).joinToString(", ") { clause } + "."
        val spans = splitReadAloudSentences(long, "en")

        assertTrue(spans.size > 1)
        assertTrue(spans.maxOf { it.length } <= 420)
        assertEquals(long, spans.map { it.text }.joinToString(" ").replace(Regex("\\s+"), " "))
    }

    @Test
    fun dropsBlocksWithNothingToSay() {
        assertEquals(
            listOf("The next morning it rained without stopping."),
            texts("* * *\nThe next morning it rained without stopping.\n—", "en"),
        )
    }

    @Test
    fun splitsOtherLanguagesToo() {
        assertEquals(
            2,
            texts(
                "Longtemps, je me suis couché de bonne heure. Parfois, à peine ma bougie éteinte, mes yeux se fermaient.",
                "fr",
            ).size,
        )
        assertTrue(
            texts("吾輩は猫である。名前はまだ無い。どこで生れたかとんと見当がつかぬ。", "ja").size >= 1,
        )
    }

    @Test
    fun findsTheSentenceAnOffsetFallsIn() {
        val spans =
            splitReadAloudSentences(
                "It was a bright cold day in April. The clocks were striking thirteen, all of them.",
                "en",
            )
        assertEquals(0, sentenceIndexAtOffset(spans, 0))
        assertEquals(1, sentenceIndexAtOffset(spans, 40))
        assertEquals(spans.size, sentenceIndexAtOffset(spans, 10_000))
    }
}
