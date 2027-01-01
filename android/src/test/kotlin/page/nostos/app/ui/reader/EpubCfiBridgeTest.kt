package page.nostos.app.ui.reader

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import page.nostos.app.ui.reader.epub.EpubCfiBridge
import page.nostos.app.ui.reader.epub.ReaderStartResolver

class EpubCfiBridgeTest {
    @Test
    fun spineBaseMatchesEpubJsChapterComponents() {
        assertEquals("/6/2", EpubCfiBridge.spineBase(0))
        assertEquals("/6/4", EpubCfiBridge.spineBase(1))
        assertEquals("/6/10", EpubCfiBridge.spineBase(4))
        assertEquals("/6/2[edge-cases]", EpubCfiBridge.spineBase(0, itemrefId = "edge-cases"))
        assertEquals("/8/4", EpubCfiBridge.spineBase(1, spineNodeIndex = 3))
        assertThrows(IllegalArgumentException::class.java) { EpubCfiBridge.spineBase(-1) }
        assertThrows(IllegalArgumentException::class.java) { EpubCfiBridge.spineBase(0, spineNodeIndex = -1) }
    }

    @Test
    fun parseSpineIndexReadsTheItemrefStepOfRangeAndPointCfis() {
        assertEquals(0, EpubCfiBridge.parseSpineIndex("epubcfi(/6/2!/4/2,/1:0,/1:14)"))
        assertEquals(4, EpubCfiBridge.parseSpineIndex("epubcfi(/6/10!/4/4,/1:0)"))
        assertEquals(6, EpubCfiBridge.parseSpineIndex("epubcfi(/6/14!/4/2,/1:0,/1:68)"))
        assertEquals(0, EpubCfiBridge.parseSpineIndex("epubcfi(/6/2[chapter-1]!/4/2,/1:0)"))
        assertEquals(1, EpubCfiBridge.parseSpineIndex("/6/4!/4/2"))
        assertNull(EpubCfiBridge.parseSpineIndex(null))
        assertNull(EpubCfiBridge.parseSpineIndex(""))
        assertNull(EpubCfiBridge.parseSpineIndex("not a cfi"))
        assertNull(EpubCfiBridge.parseSpineIndex("epubcfi(/6/3!/4/2)"))
        assertNull(EpubCfiBridge.parseSpineIndex("epubcfi(/6/x!/4/2)"))
        assertNull(EpubCfiBridge.parseSpineIndex("epubcfi(/6!/4/2)"))
    }

    @Test
    fun recognizesCfisAndNormalizesHrefs() {
        assertTrue(EpubCfiBridge.isCfi("epubcfi(/6/2!/4/2)"))
        assertTrue(EpubCfiBridge.isCfi("  epubcfi(/6/2!/4/2)"))
        assertFalse(EpubCfiBridge.isCfi("{\"href\":\"ch1.xhtml\"}"))
        assertFalse(EpubCfiBridge.isCfi(null))
        assertEquals("OEBPS/ch1.xhtml", EpubCfiBridge.normalizeHref("/OEBPS/ch1.xhtml#section-2"))
        assertEquals("ch1.xhtml", EpubCfiBridge.normalizeHref("ch1.xhtml"))
        assertEquals("", EpubCfiBridge.normalizeHref(null))
    }

    @Test
    fun jsStringEscapesScriptBreakingCharacters() {
        assertEquals("null", EpubCfiBridge.jsString(null))
        assertEquals("\"plain\"", EpubCfiBridge.jsString("plain"))
        assertEquals("\"a\\\"b\\\\c\\n\\r\\t\"", EpubCfiBridge.jsString("a\"b\\c\n\r\t"))
        assertEquals("\"\\u003c/script\\u003e\"", EpubCfiBridge.jsString("</script>"))
        assertEquals("\"don\\u0026#39;t\"", EpubCfiBridge.jsString("don&#39;t"))
        assertEquals("\"\\u0001\"", EpubCfiBridge.jsString("\u0001"))
    }

    @Test
    fun scriptsUseTheInjectedNostosCfiBridgeAndSpineBase() {
        val capture = EpubCfiBridge.selectionCaptureScript("/6/2[edge-cases]")
        assertTrue(capture.contains("window.NostosCfi"))
        assertTrue(capture.contains("cfiFromRange"))
        assertTrue(capture.contains("\"/6/2[edge-cases]\""))
        assertTrue(capture.contains("getSelection"))
        assertTrue(capture.contains("slice(-64)"))
        assertTrue(capture.contains("slice(0, 64)"))

        val resolve =
            EpubCfiBridge.resolveAnchorScript(
                spineBase = "/6/4",
                cfi = "epubcfi(/6/4!/4/2,/1:0,/1:4)",
                text = "A \"quote\"",
                before = "before",
                after = "after",
            )
        assertTrue(resolve.contains("rangeFromCfi"))
        assertTrue(resolve.contains("rangeFromQuote"))
        assertTrue(resolve.contains("usedCfi"))
        assertTrue(resolve.contains("\"A \\\"quote\\\"\""))
        assertTrue(resolve.contains("norm"))

        val locate =
            EpubCfiBridge.locateAnchorScript(
                spineBase = "/6/6",
                cfi = "epubcfi(/6/6!/4/2:0)",
                text = null,
                before = null,
                after = null,
            )
        // A selection left on the page would swallow the reader's first tap.
        assertFalse(locate.contains("addRange"))
        assertTrue(locate.contains("expand"))
        assertTrue(locate.contains("isReadiumInjected"))
        // One backslash: a doubled one never matches white space.
        assertTrue(resolve.contains("replace(/\\s+/g"))
        assertTrue(locate.contains("replace(/\\s+/g"))

        val point = EpubCfiBridge.pointCfiScript("/6/8")
        assertTrue(point.contains("TreeWalker"))
        assertTrue(point.contains("createTreeWalker"))
        assertTrue(point.contains("cfiFromRange"))
        assertTrue(point.contains("\"/6/8\""))
        assertTrue(EpubCfiBridge.READY_SCRIPT.contains("hasScript"))
    }

    @Test
    fun chapterPercentMathMapsWholeBookProgressToChapterAndWithinChapter() {
        assertEquals(ChapterPosition(0, 0.0), ReadingStartMath.chapterPositionForPercent(4, 0.0))
        assertEquals(ChapterPosition(2, 0.0), ReadingStartMath.chapterPositionForPercent(4, 50.0))
        assertEquals(ChapterPosition(0, 0.5), ReadingStartMath.chapterPositionForPercent(4, 12.5))
        assertEquals(ChapterPosition(3, 0.5), ReadingStartMath.chapterPositionForPercent(4, 87.5))
        assertEquals(ChapterPosition(3, 1.0), ReadingStartMath.chapterPositionForPercent(4, 100.0))
        assertEquals(ChapterPosition(0, 0.5), ReadingStartMath.chapterPositionForPercent(1, 50.0))
        assertEquals(ChapterPosition(0, 0.0), ReadingStartMath.chapterPositionForPercent(4, -5.0))
        assertNull(ReadingStartMath.chapterPositionForPercent(0, 50.0))
        assertNotNull(ReaderStartResolver)
    }

    @Test
    fun selectionBarPlacementPrefersAboveThenBelowAndNeverCoversFittingSelections() {
        val above =
            SelectionBarPlacement.compute(
                selection = PixelBounds(left = 40f, top = 300f, right = 320f, bottom = 340f),
                viewportWidth = 360f,
                viewportHeight = 780f,
                barWidth = 344f,
                barHeight = 160f,
                margin = 8f,
                topInset = 24f,
                bottomInset = 24f,
            )
        assertTrue(above.aboveSelection)
        assertEquals(8f, above.x, 0.01f)
        assertEquals(132f, above.y, 0.01f)
        assertTrue(above.y + 160f <= 300f)

        val below =
            SelectionBarPlacement.compute(
                selection = PixelBounds(left = 20f, top = 50f, right = 340f, bottom = 90f),
                viewportWidth = 360f,
                viewportHeight = 780f,
                barWidth = 344f,
                barHeight = 160f,
                margin = 8f,
                topInset = 24f,
                bottomInset = 24f,
            )
        assertFalse(below.aboveSelection)
        assertEquals(98f, below.y, 0.01f)
        assertTrue(below.y >= 90f)

        val nearBottom =
            SelectionBarPlacement.compute(
                selection = PixelBounds(left = 20f, top = 680f, right = 340f, bottom = 720f),
                viewportWidth = 360f,
                viewportHeight = 780f,
                barWidth = 344f,
                barHeight = 160f,
                margin = 8f,
                topInset = 24f,
                bottomInset = 24f,
            )
        assertTrue(nearBottom.aboveSelection)
        assertEquals(512f, nearBottom.y, 0.01f)
        assertTrue(nearBottom.y + 160f <= 680f)

        val narrow =
            SelectionBarPlacement.compute(
                selection = PixelBounds(left = 0f, top = 300f, right = 100f, bottom = 320f),
                viewportWidth = 200f,
                viewportHeight = 400f,
                barWidth = 180f,
                barHeight = 100f,
                margin = 8f,
                topInset = 0f,
                bottomInset = 0f,
            )
        assertTrue(narrow.x >= 8f)
        assertTrue(narrow.x + 180f <= 192.01f)

        val besideWords =
            SelectionBarPlacement.compute(
                selection = PixelBounds(left = 500f, top = 60f, right = 600f, bottom = 90f),
                viewportWidth = 800f,
                viewportHeight = 780f,
                barWidth = 300f,
                barHeight = 160f,
                margin = 8f,
                topInset = 24f,
                bottomInset = 24f,
                handleGap = 32f,
            )
        assertEquals("centred on the words", 400f, besideWords.x, 0.01f)
        assertEquals("below the handles", 122f, besideWords.y, 0.01f)
    }

    @Test
    fun aQuoteInASheetReadsLikeThePageAndNotLikeTheSource() {
        assertEquals(
            "it except at mealtimes, when they passed.\nIn this one matter",
            quoteForSheet("  it except at mealtimes,\n     when they passed.\n\n    \n  In this one\n matter "),
        )
    }

    @Test
    fun theBoundsKeepOnlyTheWordsOnScreen() {
        val whole = PixelBounds(left = 10f, top = 100f, right = 900f, bottom = 700f)
        assertEquals(
            PixelBounds(left = 20f, top = 100f, right = 500f, bottom = 150f),
            EpubCfiBridge.visibleSelectionBounds(whole, listOf(5.0, 0.0, 240.0, 25.0), density = 2f),
        )
        assertEquals(whole, EpubCfiBridge.visibleSelectionBounds(whole, emptyList(), density = 2f))
    }

    @Test
    fun launcherAcceptsEpubAndKepubButNotPdf() {
        assertTrue(ReaderLauncher.isSupportedEpub("epub"))
        assertTrue(ReaderLauncher.isSupportedEpub(" EPUB "))
        assertTrue(ReaderLauncher.isSupportedEpub("kepub"))
        assertFalse(ReaderLauncher.isSupportedEpub("pdf"))
        assertFalse(ReaderLauncher.isSupportedEpub("m4b"))
        assertTrue(ReaderLauncher.isSupportedEpub(null))
        assertFalse(ReaderLauncher.isSupportedEpub("mobi"))
    }

    @Test
    fun volumeKeysOnlyTurnPagesWhenEnabled() {
        assertNull(pageTurnForVolumeKey(KeyEvent.KEYCODE_VOLUME_UP, enabled = false))
        assertNull(pageTurnForVolumeKey(KeyEvent.KEYCODE_VOLUME_DOWN, enabled = false))
        assertEquals(ReaderPageTurn.Previous, pageTurnForVolumeKey(KeyEvent.KEYCODE_VOLUME_UP, enabled = true))
        assertEquals(ReaderPageTurn.Next, pageTurnForVolumeKey(KeyEvent.KEYCODE_VOLUME_DOWN, enabled = true))
        assertNull(pageTurnForVolumeKey(KeyEvent.KEYCODE_BACK, enabled = true))
    }
}
