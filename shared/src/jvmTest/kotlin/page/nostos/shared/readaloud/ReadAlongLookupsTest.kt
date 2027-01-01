package page.nostos.shared.readaloud

import page.nostos.shared.protocol.SyncMapCueDto
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The web's read-along lookup cases, ported for the shared core. */
class ReadAlongLookupsTest {
    private fun cue(
        startMs: Long = 1000,
        endMs: Long = 4000,
        spineIndex: Int = 0,
        startOffset: Int = 0,
        endOffset: Int = 16,
        globalStartOffset: Int = startOffset,
        globalEndOffset: Int = endOffset,
        pageIndex: Int? = null,
        normalizedOffset: Int? = null,
        anchorText: String? = null,
        resourceHref: String = "ch1.xhtml",
    ): SyncMapCueDto =
        SyncMapCueDto(
            startMs = startMs,
            endMs = endMs,
            spineIndex = spineIndex,
            resourceHref = resourceHref,
            startOffset = startOffset,
            endOffset = endOffset,
            globalStartOffset = globalStartOffset,
            globalEndOffset = globalEndOffset,
            confidence = 0.97,
            pageIndex = pageIndex,
            normalizedOffset = normalizedOffset,
            anchorText = anchorText,
        )

    private val cues =
        listOf(
            cue(startMs = 1000, endMs = 4000, startOffset = 0, endOffset = 16),
            cue(startMs = 4400, endMs = 8000, startOffset = 17, endOffset = 42),
            cue(startMs = 15000, endMs = 19000, startOffset = 43, endOffset = 75),
        )

    @Test
    fun findsTheContainingCueByBinarySearch() {
        assertEquals(1000, lookupSyncCueAtMs(cues, 2500.0)?.startMs)
        assertEquals(4400, lookupSyncCueAtMs(cues, 4400.0)?.startMs)
        assertEquals(15000, lookupSyncCueAtMs(cues, 18999.0)?.startMs)
    }

    @Test
    fun bridgesBriefPausesWithoutFlickeringButReturnsNullInsideRealGaps() {
        // 400 ms gap between cue 0 (end 4000) and cue 1 (start 4400): holds cue 0.
        assertEquals(1000, lookupSyncCueAtMs(cues, 4200.0)?.startMs)
        // 7000 ms gap between cue 1 (end 8000) and cue 2 (start 15000): null.
        assertNull(lookupSyncCueAtMs(cues, 11000.0))
        // Before the intro: null.
        assertNull(lookupSyncCueAtMs(cues, 200.0))
    }

    @Test
    fun lookupRejectsEmptyInvalidAndNegativeTimes() {
        assertNull(lookupSyncCueAtMs(emptyList(), 1000.0))
        assertNull(lookupSyncCueAtMs(cues, -1.0))
        assertNull(lookupSyncCueAtMs(cues, Double.NaN))
        assertEquals("0:0:16:1000", syncCueKey(cues.first()))
    }

    @Test
    fun lookupNearestSyncCueAtMsFindsClosestCueInsideLongGaps() {
        assertNull(lookupNearestSyncCueAtMs(emptyList(), 1000.0))
        assertEquals(cues[0], lookupNearestSyncCueAtMs(cues, 0.0))
        assertEquals(cues[0], lookupNearestSyncCueAtMs(cues, 200.0))
        // Gap between cue 1 (end 8000) and cue 2 (start 15000): midpoint is 11500.
        assertEquals(cues[1], lookupNearestSyncCueAtMs(cues, 10000.0))
        assertEquals(cues[2], lookupNearestSyncCueAtMs(cues, 13000.0))
        assertEquals(cues[2], lookupNearestSyncCueAtMs(cues, 99000.0))
    }

    @Test
    fun alignmentAudioToTextLookupFindsTheCueAtAPosition() {
        assertEquals(cues[2], lookupByAudioMs(cues, cues[2].startMs + 200))
        assertEquals(cues[0], lookupByAudioMs(cues, 4300))
        assertNull(lookupByAudioMs(cues, 10000))
        assertNull(lookupByAudioMs(emptyList(), 1000))
    }

    @Test
    fun alignmentTextToAudioLookupReturnsSecondsAndHonoursDistance() {
        assertEquals(
            cues[2].startMs / 1000.0,
            lookupByGlobalTextOffset(cues, cues[2].globalStartOffset + 5),
        )
        assertEquals(1.0, lookupByGlobalTextOffset(cues, 16))
        assertNull(lookupByGlobalTextOffset(cues, 1200))
        assertNull(lookupByGlobalTextOffset(emptyList(), 0))
    }

    @Test
    fun epubCueAtOffsetPicksTheContainingFollowingOrLastCue() {
        assertEquals(cues[0], epubCueAtOffset(cues, null))
        assertEquals(cues[0], epubCueAtOffset(cues, 5))
        assertEquals(cues[1], epubCueAtOffset(cues, 30))
        assertEquals(cues[2], epubCueAtOffset(cues, 500))
    }

    private fun sentence(
        text: String,
        endOfWord: String,
    ): String? {
        val span = sentenceSpanAt(text, text.indexOf(endOfWord) + endOfWord.length) ?: return null
        return text.substring(span.start, span.start + span.length)
    }

    private val passage =
        "Marley was dead: to begin with. There is no doubt whatever about that. " +
            "“Bah!” said Scrooge. “Humbug!” Mr. Utterson the lawyer was a man of a rugged countenance."

    @Test
    fun sentenceSpanMarksTheWholeSentenceAPositionFallsInside() {
        assertEquals("There is no doubt whatever about that.", sentence(passage, "no doubt"))
    }

    @Test
    fun sentenceSpanStartsAtTheBlockWhenTheSentenceOpensIt() {
        assertEquals("Marley was dead: to begin with.", sentence(passage, "Marley was"))
    }

    @Test
    fun sentenceSpanKeepsClosingQuotationMarksWithTheirSentence() {
        assertEquals("“Bah!” said Scrooge.", sentence(passage, "said"))
        assertEquals("“Humbug!”", sentence(passage, "Humbug"))
    }

    @Test
    fun sentenceSpanDoesNotEndAtATitleOrAnInitial() {
        assertEquals(
            "Mr. Utterson the lawyer was a man of a rugged countenance.",
            sentence(passage, "lawyer"),
        )
        assertEquals(
            "He met J. K. Jerome there.",
            sentence("He met J. K. Jerome there. Then left.", "Jerome"),
        )
    }

    @Test
    fun sentenceSpanReadsThroughLineBreaksInsideAParagraph() {
        val wrapped =
            "This must be distinctly understood. If we were not perfectly convinced\n" +
                "that Hamlet’s Father died before the play began, there would be nothing\n" +
                "more remarkable in his taking a stroll at night, upon his own ramparts,\n" +
                "than there would be in any other gentleman. Scrooge never painted it out."
        assertEquals(
            "If we were not perfectly convinced\nthat Hamlet’s Father died before the play began, " +
                "there would be nothing\nmore remarkable in his taking a stroll at night, upon his own " +
                "ramparts,\nthan there would be in any other gentleman.",
            sentence(wrapped, "ramparts"),
        )
    }

    @Test
    fun sentenceSpanEndsAtTheMarkWithoutSpaces() {
        assertEquals(
            "还没有名字。",
            sentence("我是猫。还没有名字。在哪里出生的也不清楚。", "名字"),
        )
    }

    @Test
    fun sentenceSpanCutsAnUnbrokenRunToWholeWords() {
        val run = List(600) { "word" }.joinToString(" ")
        val span = sentenceSpanAt(run, 1500)!!
        val marked = run.substring(span.start, span.start + span.length)
        assertTrue(span.length <= 1200)
        assertTrue(span.start < 1500)
        assertTrue(span.start + span.length > 1500)
        assertTrue(marked.startsWith("word"))
        assertTrue(marked.endsWith("word"))
    }

    @Test
    fun sentenceSpanReturnsNothingForEmptyText() {
        assertNull(sentenceSpanAt("", 3))
        assertNull(sentenceSpanAt("   ", 2))
    }

    @Test
    fun sentenceSpanInResourceStaysInsideItsBlock() {
        val blocks =
            listOf(
                "Stave One",
                "Marley was dead: to begin with. There is no doubt whatever about that. The register was signed.",
                "Scrooge knew he was dead? Of course he did.",
            )
        val text = blocks.joinToString("\n")

        fun marked(endOfWord: String): String? {
            val span = sentenceSpanInResource(blocks, text.indexOf(endOfWord) + endOfWord.length) ?: return null
            return text.substring(span.start, span.start + span.length)
        }

        assertEquals("There is no doubt whatever about that.", marked("no doubt"))
        assertEquals("Stave One", marked("Stave"))
        assertEquals("Marley was dead: to begin with.", marked("Marley"))
        assertEquals("The register was signed.", marked("signed"))
        assertEquals("Scrooge knew he was dead?", marked("Scrooge knew"))
        assertNull(sentenceSpanInResource(blocks, text.length + 50))
    }

    @Test
    fun pdfCuesMapZeroBasedPagesToOneBasedPagesAndKeys() {
        val pdfCue = cue(pageIndex = 2, spineIndex = 2)
        assertEquals(3, pdfCuePageNumber(pdfCue))
        assertEquals(5, pdfCuePageNumber(cue(pageIndex = null, spineIndex = 4)))
        assertTrue(pdfSyncCueKey(pdfCue).startsWith("2:"))
    }

    @Test
    fun pdfCueUsesTheNormalizedOffsetWhenItMatchesTheAnchorText() {
        val pageText = "Call me Ishmael.\nSome years ago."
        val span = resolvePdfCueSpan(pageText, cue(normalizedOffset = 0, endOffset = 16, anchorText = "Call me Ishmael."))
        assertEquals(PdfCueSpan(0, 16), span)
    }

    @Test
    fun pdfCueFallsBackToAnchorTextWhenOffsetsDifferFromLocalText() {
        val pageText = "Running header\nThe patient traveller carried a golden lantern."
        val pdfCue =
            cue(
                normalizedOffset = 2,
                startOffset = 2,
                endOffset = 16,
                anchorText = "patient traveller carried",
                resourceHref = "pdf-page",
            )
        val span = resolvePdfCueSpan(pageText, pdfCue)
        assertTrue(span != null)
        assertEquals("patient traveller carried", pageText.substring(span.start, span.start + span.length))
        assertTrue(span.start > 10)
    }

    @Test
    fun pdfCueDoesNotHighlightADifferentPassageWhenBothOffsetAndAnchorMiss() {
        val span =
            resolvePdfCueSpan(
                "Call me Ishmael.",
                cue(normalizedOffset = 0, endOffset = 5, anchorText = "Nothing like this exists"),
            )
        assertNull(span)
    }

    @Test
    fun companionTimesFormatWithAndWithoutHours() {
        assertEquals("1:05", formatCompanionTime(65.0, false))
        assertEquals("1:01:05", formatCompanionTime(3665.0, true))
        assertEquals("0:00:00", formatCompanionTime(0.0, true))
        assertEquals("0:00", formatCompanionTime(-3.0, false))
    }

    @Test
    fun visibleExcerptStartsAtTheVisibleOffsetAndCutsCleanly() {
        val prose = "  Opening paragraph. " + "word ".repeat(300).trimEnd()
        val offset = prose.indexOf("word")
        val excerpt = excerptFromVisibleProse(prose, offset)
        assertTrue(excerpt != null)
        assertTrue(excerpt!!.length <= READ_ALONG_EXCERPT_MAX_CHARS)
        assertTrue(excerpt.startsWith("word"))
        assertFalse(excerpt.endsWith(" "))
        assertFalse(excerpt.endsWith("wor"))
        assertNull(excerptFromVisibleProse("   ", 0))
        assertNull(excerptFromVisibleProse("abc", 3))
        assertEquals("abc", excerptFromVisibleProse("abc", 0))
        assertEquals("bc", excerptFromVisibleProse("abc", -5).let { excerptFromVisibleProse("abc", 1) })
        assertEquals("x", excerptFromVisibleProse("x", 0, maxChars = 1))
    }

    @Test
    fun theHeardSentenceIsFoundFromItsStartOrItsEnd() {
        val first = "He slept badly."
        val second = "Then the storm came."
        val prose = "$first $second\nA new block starts."

        fun opensAt(offset: Int) = heardSentenceSpan(prose, offset)?.start

        val secondStart = prose.indexOf(second)
        val blockStart = prose.indexOf("A new block")
        assertEquals(0, opensAt(0))
        assertEquals(0, opensAt(first.length), "the end of the heard words")
        assertEquals(secondStart, opensAt(secondStart), "the start of a synced sentence")
        assertEquals(secondStart, opensAt(prose.indexOf("storm") + "storm".length))
        assertEquals(secondStart, opensAt(prose.indexOf('\n')), "the end of a block")
        assertEquals(blockStart, opensAt(blockStart))
        assertEquals(blockStart, opensAt(prose.length))
        assertNull(heardSentenceSpan("", 0))
        assertNull(heardSentenceSpan(prose, -1))
    }
}
