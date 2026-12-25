package page.nostos.app.ui.reader.pdf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The web app's own PDF page text cases, ported to the Kotlin builder. */
class PdfReadAloudTextTest {
    private val page = PdfPageGeometry(width = 600.0, height = 800.0, transform = listOf(1.0, 0.0, 0.0, -1.0, 0.0, 800.0))

    private fun run(
        str: String,
        x: Double,
        fromTop: Double,
        width: Double = str.length * 6.0,
        hasEol: Boolean = false,
    ): PdfTextItem =
        PdfTextItem(
            str = str,
            transform = listOf(12.0, 0.0, 0.0, 12.0, x, 800.0 - fromTop),
            width = width,
            height = 12.0,
            hasEol = hasEol,
        )

    @Test
    fun joinsTheRunsOfALineAndTheLinesOfAParagraphWithSingleSpaces() {
        val text =
            buildPdfPageText(
                listOf(run("It was a bright", 50.0, 200.0), run("cold day", 150.0, 200.0, 48.0, true), run("in April.", 50.0, 216.0)),
                page,
            )
        assertEquals("It was a bright cold day in April.", text.text)
    }

    @Test
    fun rejoinsAWordHyphenatedAcrossALineBreak() {
        val text =
            buildPdfPageText(
                listOf(run("a matter of philo-", 50.0, 200.0, 108.0, true), run("sophy and of habit.", 50.0, 216.0)),
                page,
            )
        assertEquals("a matter of philosophy and of habit.", text.text)
    }

    @Test
    fun keepsARealHyphenBeforeACapitalOrANumber() {
        val text =
            buildPdfPageText(
                listOf(
                    run("the years 1914-", 50.0, 200.0, 90.0, true),
                    run("1918 and the Anglo-", 50.0, 216.0, 114.0, true),
                    run("Saxon world.", 50.0, 232.0),
                ),
                page,
            )
        assertEquals("the years 1914- 1918 and the Anglo- Saxon world.", text.text)
    }

    @Test
    fun startsANewBlockAfterAParagraphGapAndAtAHeading() {
        val heading = PdfTextItem("Chapter One", listOf(20.0, 0.0, 0.0, 20.0, 50.0, 700.0), 120.0, 20.0)
        val text =
            buildPdfPageText(
                listOf(
                    heading,
                    run("First line of the first paragraph", 50.0, 140.0, 200.0, true),
                    run("and its second line.", 50.0, 156.0, 120.0, true),
                    run("and its third line.", 50.0, 172.0, 120.0, true),
                    run("A new paragraph after a gap.", 50.0, 220.0),
                ),
                page,
            )
        assertEquals(
            listOf(
                "Chapter One",
                "First line of the first paragraph and its second line. and its third line.",
                "A new paragraph after a gap.",
            ),
            text.text.split('\n'),
        )
    }

    @Test
    fun keepsALineWholeWhenAnOcrLayerMarksEveryWordAsEndingALine() {
        val word = { str: String, x: Double, fromTop: Double -> run(str, x, fromTop, str.length * 6.0, true) }
        val text =
            buildPdfPageText(
                listOf(
                    word("tragic", 50.0, 200.0),
                    word("view", 92.0, 199.7),
                    word("of", 122.0, 199.5),
                    word("current", 140.0, 199.3),
                    word("societies;", 50.0, 216.0),
                    word("our", 116.0, 216.2),
                    word("societies", 140.0, 216.4),
                    word("fail.", 200.0, 216.6),
                ),
                page,
            )
        assertEquals("tragic view of current societies; our societies fail.", text.text)
    }

    @Test
    fun doesNotTakeTheUnevenWordHeightsOfAScannedPageForHeadings() {
        val word = { str: String, x: Double, fromTop: Double, height: Double, hasEol: Boolean ->
            PdfTextItem(
                str = str,
                transform = listOf(height, 0.0, 0.0, height, x, 800.0 - fromTop),
                width = str.length * 6.0,
                height = height,
                hasEol = hasEol,
            )
        }
        val text =
            buildPdfPageText(
                listOf(
                    word("necessary", 50.0, 200.0, 6.8, false),
                    word("reductions", 110.0, 200.0, 6.8, false),
                    word("had", 176.0, 200.0, 8.0, true),
                    word("been", 50.0, 212.0, 7.5, false),
                    word("made,", 80.0, 212.0, 8.0, false),
                    word("did", 116.0, 212.0, 9.5, true),
                    word("there", 50.0, 224.0, 6.7, false),
                    word("seem.", 86.0, 224.0, 6.5, false),
                ),
                page,
            )
        assertEquals("necessary reductions had been made, did there seem.", text.text)
    }

    @Test
    fun doesNotReadARaisedNoteNumberOrLetItBreakTheLine() {
        val marker = PdfTextItem("17", listOf(7.0, 0.0, 0.0, 7.0, 182.0, 800.0 - 196.0), 8.0, 7.0)
        val text =
            buildPdfPageText(
                listOf(
                    run("came into being with this civil", 50.0, 200.0, 132.0),
                    marker,
                    run("world in which the king ruled.", 194.0, 200.0),
                ),
                page,
            )
        assertEquals("came into being with this civil world in which the king ruled.", text.text)
    }

    @Test
    fun leavesOutAPageNumberInTheMarginButNotANumberInTheText() {
        val text =
            buildPdfPageText(
                listOf(
                    run("In all there were", 50.0, 300.0, 102.0, true),
                    run("42", 50.0, 316.0, 12.0, true),
                    run("of them.", 50.0, 332.0),
                    run("127", 290.0, 780.0),
                ),
                page,
            )
        assertEquals("In all there were 42 of them.", text.text)
    }

    @Test
    fun leavesOutARunningHeaderThatAlsoStandsOnTheNeighbouringPage() {
        val items = listOf(run("THE MAGIC MOUNTAIN 214", 200.0, 30.0), run("He had not meant to stay.", 50.0, 200.0))

        val alone = buildPdfPageText(items, page)
        assertTrue(alone.text.contains("THE MAGIC MOUNTAIN"))
        assertTrue(alone.marginLines.any { it.key == "themagicmountain" })

        val withNeighbour =
            buildPdfPageText(items, page, listOf(MarginLine(key = "themagicmountain", size = 1.0, at = 30.0 / 800.0 - 12.0 / 800.0)))
        assertEquals("He had not meant to stay.", withNeighbour.text)
    }

    @Test
    fun findsTheRunningHeaderOfAScanSetWellInsideThePageAndMisreadHereAndThere() {
        val neighbour =
            buildPdfPageText(
                listOf(run("66 GENEALOGY OF MORALS", 120.0, 110.0), run("the concept of revenge does not.", 50.0, 140.0)),
                page,
            )
        val text =
            buildPdfPageText(
                listOf(run("68 OENEALOOY OF MORALS", 120.0, 110.0), run("Perhaps in those days it was so.", 50.0, 140.0)),
                page,
                neighbour.marginLines,
            )
        assertEquals("Perhaps in those days it was so.", text.text)
    }

    @Test
    fun readsAChapterTitleEvenWhenThePagesAfterRepeatItAsTheirHeader() {
        val title = PdfTextItem("The End", listOf(20.0, 0.0, 0.0, 20.0, 200.0, 800.0 - 160.0), 80.0, 20.0)
        val text =
            buildPdfPageText(
                listOf(title, run("Lying on his back, he opened his eyes.", 50.0, 220.0)),
                page,
                listOf(MarginLine(key = "theend", size = 1.0, at = 0.05)),
            )
        assertEquals(listOf("The End", "Lying on his back, he opened his eyes."), text.text.split('\n'))
    }

    @Test
    fun keepsTheDatedEntriesOfADiaryWhichAreNotOneRunningHeader() {
        val neighbour = buildPdfPageText(listOf(run("January 22nd", 250.0, 60.0), run("Some text.", 50.0, 200.0)), page)
        val text =
            buildPdfPageText(
                listOf(run("January 23rd", 250.0, 60.0), run("Today was long.", 50.0, 200.0)),
                page,
                neighbour.marginLines,
            )
        assertTrue(text.text.contains("January 23rd"))
    }

    @Test
    fun leavesOutAPageNumberSetJustOutsideTheMarginButNotAYearUnderATitle() {
        val text = buildPdfPageText(listOf(run("Some text on the page.", 50.0, 300.0), run("6", 50.0, 745.0)), page)
        assertEquals("Some text on the page.", text.text)

        val partTitle = buildPdfPageText(listOf(run("Brodie's Report", 200.0, 150.0), run("(1970)", 260.0, 180.0)), page)
        assertTrue(partTitle.text.contains("(1970)"))
    }

    @Test
    fun readsSmallCapitalsAndOldStyleFiguresAFontKeepsInPrivateCodePoints() {
        val smallCaps = "iberius".map { ch -> (0xf700 + ch.code).toChar() }.joinToString("")
        val oldStyle = 0xf731.toChar()
        val text =
            buildPdfPageText(
                listOf(run("The history of a T$smallCaps in Part $oldStyle.", 50.0, 300.0)),
                page,
            )
        assertEquals("The history of a Tiberius in Part 1.", text.text)
    }

    @Test
    fun closesUpLetterSpacedTextSoItIsNotSpelledOut() {
        val heading = buildPdfPageText(listOf(run("C O N T E N T S", 200.0, 300.0, 120.0, true), run("The opening.", 50.0, 340.0)), page)
        assertTrue(heading.text.contains("CONTENTS"))

        val line =
            buildPdfPageText(
                listOf(
                    run("b u t", 50.0, 300.0, 20.0),
                    run(" ", 70.0, 300.0, 6.0),
                    run("r a t h e r", 76.0, 300.0, 34.0),
                    run(" ", 110.0, 300.0, 6.0),
                    run("d e p th s ,", 116.0, 300.0, 40.0),
                ),
                page,
            )
        assertEquals("but rather depths,", line.text)
    }

    @Test
    fun putsADropCapBackOnTheFirstWordOfItsParagraph() {
        val cap = PdfTextItem("T", listOf(43.0, 0.0, 0.0, 43.0, 50.0, 800.0 - 260.0), 26.0, 43.0)
        val text =
            buildPdfPageText(
                listOf(
                    run("January 18th", 250.0, 120.0, 72.0, true),
                    run("A heading", 50.0, 180.0, 54.0, true),
                    run("here are some turns of phrase", 78.0, 236.0, 180.0, true),
                    run("in this book.", 78.0, 252.0),
                    cap,
                ),
                page,
            )
        assertEquals("There are some turns of phrase in this book.", text.text.split('\n').last())
    }

    @Test
    fun answersAnEmptyPageWithNoText() {
        assertEquals("", buildPdfPageText(emptyList(), page).text)
        assertEquals("", buildPdfPageText(listOf(run("   ", 50.0, 200.0)), page).text)
    }

    @Test
    fun rectsGiveOneRectanglePerLineAsFractionsOfThePage() {
        val text =
            buildPdfPageText(
                listOf(
                    run("It was a bright", 50.0, 200.0, 90.0),
                    run("cold day", 150.0, 200.0, 48.0, true),
                    run("in April.", 50.0, 216.0, 54.0),
                ),
                page,
            )
        val rects = rectsForPdfSpan(text, 0, text.text.length)

        assertEquals(2, rects.size)
        assertEquals(50.0 / 600.0, rects[0].left, 0.0001)
        assertEquals((198.0 - 50.0) / 600.0, rects[0].width, 0.0001)
        assertEquals((200.0 - 12.0) / 800.0, rects[0].top, 0.0001)
        assertEquals(12.0 / 800.0, rects[0].height, 0.0001)
        assertEquals((216.0 - 12.0) / 800.0, rects[1].top, 0.0001)
    }

    @Test
    fun rectsCoverOnlyPartOfARunWhenTheSentenceStartsInsideIt() {
        val text =
            buildPdfPageText(
                listOf(
                    run("It was a bright", 50.0, 200.0, 90.0),
                    run("cold day", 150.0, 200.0, 48.0, true),
                    run("in April.", 50.0, 216.0, 54.0),
                ),
                page,
            )
        val start = text.text.indexOf("bright")
        val rect = rectsForPdfSpan(text, start, "bright".length).single()

        assertEquals((50.0 + 90.0 * (9.0 / 15.0)) / 600.0, rect.left, 0.0001)
        assertEquals((90.0 * (6.0 / 15.0)) / 600.0, rect.width, 0.0001)
    }

    @Test
    fun rectsAnswerASpanWithNoRunsWithNothing() {
        val text =
            buildPdfPageText(
                listOf(
                    run("It was a bright", 50.0, 200.0, 90.0),
                    run("cold day", 150.0, 200.0, 48.0, true),
                    run("in April.", 50.0, 216.0, 54.0),
                ),
                page,
            )
        assertTrue(rectsForPdfSpan(text, 500, 10).isEmpty())
    }
}
