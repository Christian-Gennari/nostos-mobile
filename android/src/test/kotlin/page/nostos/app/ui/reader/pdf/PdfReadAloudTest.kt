package page.nostos.app.ui.reader.pdf

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

@OptIn(ExperimentalCoroutinesApi::class)
class PdfReadAloudTest {
    private val geometry = PdfPageGeometry(width = 600.0, height = 800.0, transform = listOf(1.0, 0.0, 0.0, -1.0, 0.0, 800.0))

    /** A page of body lines, one run per line, with an optional running header. */
    private fun page(
        lines: List<String>,
        header: String? = null,
    ): PdfPageContent {
        val items = mutableListOf<PdfTextItem>()
        if (header != null) items += PdfTextItem(header, listOf(10.0, 0.0, 0.0, 10.0, 200.0, 770.0), 150.0, 10.0)
        lines.forEachIndexed { index, str ->
            items +=
                PdfTextItem(
                    str = str,
                    transform = listOf(12.0, 0.0, 0.0, 12.0, 50.0, 600.0 - index * 16.0),
                    width = str.length * 6.0,
                    height = 12.0,
                    hasEol = true,
                )
        }
        return PdfPageContent(items, geometry)
    }

    private class Calls {
        val turns = mutableListOf<Int>()
        val marks = mutableListOf<Pair<Int, Int>>()
        var cleared = 0
        var selection: PdfSelectionStart? = null
    }

    private fun TestScope.setup(
        pages: List<PdfPageContent?>,
        startPage: Int = 1,
    ): Pair<PdfReadAloud, Calls> {
        val calls = Calls()
        var current = startPage
        val host =
            object : PdfReadAloudHost {
                override fun selectionToStart(): PdfSelectionStart? = calls.selection

                override fun language(): String? = "en"

                override fun pageCount(): Int = pages.size

                override fun currentPage(): Int = current

                override suspend fun loadPage(pageNumber: Int): PdfPageContent? = pages.getOrNull(pageNumber - 1)

                override fun goToPage(pageNumber: Int) {
                    calls.turns += pageNumber
                    current = pageNumber
                }

                override fun showMark(
                    pageNumber: Int,
                    rects: List<PageRect>,
                ) {
                    calls.marks += pageNumber to rects.size
                }

                override fun clearMark() {
                    calls.cleared++
                }
            }
        return PdfReadAloud(host, backgroundScope) to calls
    }

    private fun close(
        expected: Double,
        actual: Double,
    ) {
        assertTrue("expected $expected but was $actual", abs(expected - actual) < 0.0001)
    }

    @Test
    fun startsWithTheFirstSentenceOfTheOpenPageAndMarksItThere() =
        runTest {
            val (readAloud, calls) =
                setup(
                    listOf(
                        page(listOf("Page one has a sentence here.")),
                        page(listOf("The second page opens with this one.", "And goes on with another sentence.")),
                    ),
                    startPage = 2,
                )

            assertEquals("The second page opens with this one.", readAloud.begin()?.text)
            assertEquals(2 to 1, calls.marks.last())
            assertTrue(calls.turns.isEmpty())
            assertEquals(listOf("And goes on with another sentence."), readAloud.upcoming(2))
        }

    @Test
    fun startsAtTheSentenceHoldingThePersonSelectionWhenThereIsOne() =
        runTest {
            val (readAloud, calls) =
                setup(
                    listOf(
                        page(
                            listOf(
                                "First sentence stands on the page here.",
                                "The selected sentence sits in the middle.",
                                "Third sentence closes the page nicely.",
                            ),
                        ),
                    ),
                )
            calls.selection = PdfSelectionStart(1, "selected sentence sits")

            assertEquals("The selected sentence sits in the middle.", readAloud.begin()?.text)
        }

    @Test
    fun turnsThePageWhenTheCurrentOneRunsOut() =
        runTest {
            val (readAloud, calls) =
                setup(
                    listOf(
                        page(listOf("The first page has one sentence.")),
                        page(listOf("The second page has another one.")),
                    ),
                )
            readAloud.begin()

            assertEquals("The second page has another one.", readAloud.step(1)?.text)
            assertEquals(listOf(2), calls.turns)
            assertEquals(2, calls.marks.last().first)
        }

    @Test
    fun skipsAPageWithNothingToReadSuchAsAPlateOrAScan() =
        runTest {
            val (readAloud, calls) =
                setup(
                    listOf(
                        page(listOf("The first page has one sentence.")),
                        page(emptyList()),
                        null,
                        page(listOf("The fourth page carries on from there.")),
                    ),
                )
            readAloud.begin()

            assertEquals("The fourth page carries on from there.", readAloud.step(1)?.text)
            assertEquals(listOf(4), calls.turns)
        }

    @Test
    fun saysASentenceThatRunsOverThePageBreakWholeAndDoesNotRepeatItsEnd() =
        runTest {
            val (readAloud, calls) =
                setup(
                    listOf(
                        page(listOf("A complete opening sentence stands here.", "This one starts on the first page and")),
                        page(listOf("ends on the second, as sentences do.", "Then a fresh sentence begins again.")),
                    ),
                )
            readAloud.begin()

            assertEquals(
                "This one starts on the first page and ends on the second, as sentences do.",
                readAloud.step(1)?.text,
            )
            assertEquals(1, calls.marks.last().first)

            assertEquals("Then a fresh sentence begins again.", readAloud.step(1)?.text)
            assertEquals(listOf(2), calls.turns)
        }

    @Test
    fun rejoinsAWordHyphenatedOverThePageBreak() =
        runTest {
            val (readAloud, _) =
                setup(
                    listOf(
                        page(listOf("He spoke at length about the philo-")),
                        page(listOf("sophy of the thing and then sat down.")),
                    ),
                )

            assertEquals(
                "He spoke at length about the philosophy of the thing and then sat down.",
                readAloud.begin()?.text,
            )
        }

    @Test
    fun doesNotReadARunningHeaderAtTheTopOfEveryPage() =
        runTest {
            val (readAloud, _) =
                setup(
                    listOf(
                        page(listOf("The first page has one sentence."), header = "THE MAGIC MOUNTAIN 213"),
                        page(listOf("The second page has another one."), header = "THE MAGIC MOUNTAIN 214"),
                    ),
                )

            assertEquals("The first page has one sentence.", readAloud.begin()?.text)
            assertEquals("The second page has another one.", readAloud.step(1)?.text)
        }

    @Test
    fun doesNotReadRunningHeadersThatDifferBetweenLeftAndRightPages() =
        runTest {
            val (readAloud, _) =
                setup(
                    listOf(
                        page(listOf("The first page has one sentence."), header = "212 THE MAGIC MOUNTAIN"),
                        page(listOf("The second page has another one."), header = "SNOW 213"),
                        page(listOf("The third page has a third one."), header = "214 THE MAGIC MOUNTAIN"),
                        page(listOf("The fourth page has the last one."), header = "SNOW 215"),
                    ),
                    startPage = 3,
                )

            assertEquals("The third page has a third one.", readAloud.begin()?.text)
        }

    @Test
    fun offersTheNextPagesSentencesToFetchAheadBeforeThePageTurns() =
        runTest {
            val (readAloud, _) =
                setup(
                    listOf(
                        page(listOf("A complete opening sentence stands here.", "This one starts on the first page and")),
                        page(
                            listOf(
                                "ends on the second, as sentences do.",
                                "Then a fresh sentence begins again.",
                                "And one more after that.",
                            ),
                        ),
                    ),
                )
            readAloud.begin()
            runCurrent()

            assertEquals(
                listOf(
                    "This one starts on the first page and ends on the second, as sentences do.",
                    "Then a fresh sentence begins again.",
                ),
                readAloud.upcoming(2),
            )
            readAloud.step(1)
            assertEquals(
                listOf("Then a fresh sentence begins again.", "And one more after that."),
                readAloud.upcoming(2),
            )
        }

    @Test
    fun goesBackIntoThePreviousPageAtItsLastSentence() =
        runTest {
            val (readAloud, calls) =
                setup(
                    listOf(
                        page(listOf("One sentence on the first page.", "And a second one right after it.")),
                        page(listOf("The second page starts here.")),
                    ),
                    startPage = 2,
                )
            readAloud.begin()

            assertEquals("And a second one right after it.", readAloud.step(-1)?.text)
            assertEquals(listOf(1), calls.turns)
        }

    @Test
    fun answersNullAtTheEndOfTheDocumentAndForADocumentWithNoText() =
        runTest {
            val (ending, _) = setup(listOf(page(listOf("The only sentence in the whole document."))))
            ending.begin()
            assertNull(ending.step(1))

            val (scan, _) = setup(listOf(page(emptyList()), page(emptyList())))
            assertNull(scan.begin())
        }

    @Test
    fun clearsTheMarkWhenReadingEndsAndReportsThePersonMovingOnlyWhileReading() =
        runTest {
            val (readAloud, calls) = setup(listOf(page(listOf("The only sentence in the whole document."))))

            readAloud.notifyUserMoved()
            assertEquals(0, readAloud.userMoved.value)

            readAloud.begin()
            readAloud.notifyUserMoved()
            assertEquals(1, readAloud.userMoved.value)

            readAloud.end()
            assertEquals(1, calls.cleared)
            assertFalse(readAloud.active)
        }
}
