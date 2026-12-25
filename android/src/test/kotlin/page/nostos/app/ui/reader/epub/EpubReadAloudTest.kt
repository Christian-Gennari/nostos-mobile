package page.nostos.app.ui.reader.epub

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeEpubReadAloudHost(
    private val chapters: List<String>,
    startIndex: Int = 0,
    private val visibleOffsets: Map<Int, Int> = emptyMap(),
) : EpubReadAloudHost {
    var current = startIndex
    val displayed = mutableListOf<Int>()
    val marks = mutableListOf<Mark>()
    var cleared = 0

    data class Mark(
        val section: Int,
        val start: Int,
        val length: Int,
        val turnPage: Boolean,
    )

    override fun language(): String = "en"

    override fun spineLength(): Int = chapters.size

    override fun currentSpineIndex(): Int = current

    override suspend fun currentProse(): String? = chapters.getOrNull(current)

    override suspend fun firstVisibleOffset(): Int? = visibleOffsets[current]

    override suspend fun displaySection(index: Int): Boolean {
        if (index !in chapters.indices) return false
        current = index
        displayed += index
        return true
    }

    override suspend fun showSpan(
        spineIndex: Int,
        start: Int,
        length: Int,
        turnPage: Boolean,
    ) {
        marks += Mark(spineIndex, start, length, turnPage)
    }

    override fun clearMark() {
        cleared++
    }
}

class EpubReadAloudTest {
    private val firstChapter =
        "Loomings. Call me Ishmael. Some years ago, never mind how long precisely, having little or no money in my purse."
    private val secondChapter =
        "The Carpet-Bag. I stuffed a shirt or two into my old carpet-bag and started for Cape Horn and the Pacific."
    private val thirdChapter =
        "The Spouter-Inn. Entering that gable-ended Spouter-Inn, you found yourself in a wide, low, straggling entry."

    @Test
    fun startsAtTheFirstSentenceOnTheVisiblePageAndMarksItWithoutAPageTurn() =
        runTest {
            val visible = firstChapter.indexOf("Some years ago")
            val host = FakeEpubReadAloudHost(listOf(firstChapter, secondChapter), visibleOffsets = mapOf(0 to visible))
            val cursor = EpubReadAloud(host)

            assertEquals(
                "Some years ago, never mind how long precisely, having little or no money in my purse.",
                cursor.begin()?.text,
            )
            assertEquals(0, host.marks.last().section)
            assertFalse(host.marks.last().turnPage)
            assertEquals(visible, host.marks.last().start)
            assertTrue(host.displayed.isEmpty())
        }

    @Test
    fun stepsForwardAndBackMarkingEachSentenceAndTurningThePage() =
        runTest {
            val host = FakeEpubReadAloudHost(listOf(firstChapter, secondChapter))
            val cursor = EpubReadAloud(host)

            // "Loomings." is short and joins its neighbour.
            assertEquals("Loomings. Call me Ishmael.", cursor.begin()?.text)
            assertEquals(
                "Loomings. Call me Ishmael.",
                host.marks.last().let { firstChapter.substring(it.start, it.start + it.length) },
            )
            val next = cursor.step(1)
            assertEquals(
                "Some years ago, never mind how long precisely, having little or no money in my purse.",
                next?.text,
            )
            assertTrue(host.marks.last().turnPage)

            val back = cursor.step(-1)
            assertEquals("Loomings. Call me Ishmael.", back?.text)
        }

    @Test
    fun crossesIntoTheNextChapterAndBackIntoThePreviousChaptersLastSentence() =
        runTest {
            val host = FakeEpubReadAloudHost(listOf(firstChapter, secondChapter))
            val cursor = EpubReadAloud(host)
            cursor.begin()
            assertEquals(
                listOf("Some years ago, never mind how long precisely, having little or no money in my purse."),
                cursor.upcoming(2),
            )
            cursor.step(1)

            assertEquals(
                "The Carpet-Bag. I stuffed a shirt or two into my old carpet-bag and started for Cape Horn and the Pacific.",
                cursor.step(1)?.text,
            )
            assertEquals(listOf(1), host.displayed)
            assertEquals(1, host.marks.last().section)

            cursor.step(-1)
            assertEquals(0, host.current)
            assertEquals(listOf(1, 0), host.displayed)
        }

    @Test
    fun skipsChaptersWithNothingToRead() =
        runTest {
            val host = FakeEpubReadAloudHost(listOf(firstChapter, "", thirdChapter))
            val cursor = EpubReadAloud(host)
            cursor.begin()
            cursor.step(1)

            assertEquals(
                "The Spouter-Inn. Entering that gable-ended Spouter-Inn, you found yourself in a wide, low, straggling entry.",
                cursor.step(1)?.text,
            )
            assertEquals(listOf(1, 2), host.displayed)
        }

    @Test
    fun offersTheFollowingSentencesToFetchAhead() =
        runTest {
            val host = FakeEpubReadAloudHost(listOf(firstChapter))
            val cursor = EpubReadAloud(host)
            cursor.begin()

            assertEquals(
                listOf("Some years ago, never mind how long precisely, having little or no money in my purse."),
                cursor.upcoming(2),
            )
        }

    @Test
    fun answersNullAtTheEndOfTheBookAndBeginsAtTheFirstSentenceWithoutAVisibleOffset() =
        runTest {
            val host = FakeEpubReadAloudHost(listOf(firstChapter))
            val cursor = EpubReadAloud(host)
            assertEquals("Loomings. Call me Ishmael.", cursor.begin()?.text)
            cursor.step(1)
            assertNull(cursor.step(1))

            val empty = FakeEpubReadAloudHost(listOf("", ""))
            assertNull(EpubReadAloud(empty).begin())
        }

    @Test
    fun reportsThePersonMovingOnlyWhileReadingAndClearsTheMarkOnEnd() =
        runTest {
            val host = FakeEpubReadAloudHost(listOf(firstChapter))
            val cursor = EpubReadAloud(host)

            cursor.notifyUserMoved()
            assertEquals(0, cursor.userMoved.value)

            cursor.begin()
            cursor.notifyUserMoved()
            assertEquals(1, cursor.userMoved.value)

            cursor.end()
            assertEquals(1, host.cleared)
            assertFalse(cursor.active)
        }
}
