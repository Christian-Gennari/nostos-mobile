package page.nostos.app.ui.reader.pdf

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import page.nostos.app.readalong.ReadAlongPresentResult
import page.nostos.shared.protocol.SyncMapCueDto

private class FakePdfReadAlongSyncHost(
    private val pages: List<PdfPageContent?>,
    startPage: Int = 1,
) : PdfReadAlongSyncHost {
    val loads = mutableListOf<Int>()
    val turns = mutableListOf<Int>()
    val marks = mutableListOf<Pair<Int, List<PageRect>>>()
    val keepInViewFlags = mutableListOf<Boolean>()
    var cleared = 0
    var page = startPage
    var available = true

    override fun pageCount(): Int = pages.size

    override fun currentPage(): Int = page

    override suspend fun loadPage(pageNumber: Int): PdfPageContent? {
        loads += pageNumber
        if (!available) return null
        return pages.getOrNull(pageNumber - 1)
    }

    override fun goToPage(pageNumber: Int) {
        turns += pageNumber
        page = pageNumber
    }

    override fun showMark(
        pageNumber: Int,
        rects: List<PageRect>,
        keepInView: Boolean,
    ) {
        marks += pageNumber to rects
        keepInViewFlags += keepInView
    }

    override fun clearMark() {
        cleared++
    }
}

private val PDF_GEOMETRY =
    PdfPageGeometry(width = 600.0, height = 800.0, transform = listOf(1.0, 0.0, 0.0, -1.0, 0.0, 800.0))

private fun pdfPage(lines: List<String>): PdfPageContent {
    val items =
        lines.mapIndexed { index, str ->
            PdfTextItem(
                str = str,
                transform = listOf(12.0, 0.0, 0.0, 12.0, 50.0, 800.0 - (200.0 + index * 20.0)),
                width = str.length * 6.0,
                height = 12.0,
                hasEol = true,
            )
        }
    return PdfPageContent(items = items, geometry = PDF_GEOMETRY)
}

private fun pdfCue(
    pageIndex: Int = 0,
    startMs: Long = 1_000,
    endMs: Long = 4_000,
    normalizedOffset: Int = 0,
    endOffset: Int = 16,
    anchorText: String = "Call me Ishmael.",
    spineIndex: Int = pageIndex,
) = SyncMapCueDto(
    startMs = startMs,
    endMs = endMs,
    spineIndex = spineIndex,
    resourceHref = "pdf-page",
    startOffset = normalizedOffset,
    endOffset = endOffset,
    globalStartOffset = normalizedOffset,
    globalEndOffset = endOffset,
    confidence = 0.98,
    pageIndex = pageIndex,
    normalizedOffset = normalizedOffset,
    anchorText = anchorText,
)

class PdfReadAlongSyncTest {
    @Test
    fun highlightsTheActiveCueOnTheCurrentPageWithRectangles() =
        runTest {
            val host =
                FakePdfReadAlongSyncHost(
                    listOf(pdfPage(listOf("Call me Ishmael. Some years ago."))),
                    startPage = 1,
                )
            val sync = PdfReadAlongSync(host, "pdf-1")
            sync.setActive(true)

            sync.presentCue(pdfCue(), followPage = true)

            assertTrue(host.turns.isEmpty())
            assertEquals(1, host.marks.size)
            assertEquals(1, host.marks.first().first)
            val rects = host.marks.first().second
            assertTrue(rects.isNotEmpty())
            assertTrue(rects.first().width > 0.0)
            assertTrue(rects.first().height > 0.0)
        }

    @Test
    fun turnsPagesAutomaticallyWhenTheCueMovesAndClearsTheOldMark() =
        runTest {
            val host =
                FakePdfReadAlongSyncHost(
                    listOf(
                        pdfPage(listOf("Page one starts the story.")),
                        pdfPage(listOf("Page two continues the story with more words.")),
                    ),
                )
            val sync = PdfReadAlongSync(host, "pdf-1")
            sync.setActive(true)

            sync.presentCue(
                pdfCue(
                    pageIndex = 0,
                    normalizedOffset = 0,
                    endOffset = 27,
                    anchorText = "Page one starts the story.",
                ),
                followPage = true,
            )
            assertTrue(host.turns.isEmpty())
            assertEquals(1, host.marks.last().first)

            sync.presentCue(
                pdfCue(
                    pageIndex = 1,
                    startMs = 4_000,
                    normalizedOffset = 0,
                    endOffset = 18,
                    anchorText = "Page two continues",
                ),
                followPage = true,
            )
            assertEquals(listOf(2), host.turns)
            assertTrue(host.loads.contains(2))
            assertEquals(2, host.marks.last().first)
            assertTrue(
                host.marks
                    .last()
                    .second
                    .isNotEmpty(),
            )

            val before = host.cleared
            sync.end()
            assertTrue(host.cleared > before)
        }

    @Test
    fun detachedNeverTurnsPagesOrHighlightsOffPageCues() =
        runTest {
            val host =
                FakePdfReadAlongSyncHost(
                    listOf(pdfPage(listOf("Page one text.")), pdfPage(listOf("Page two text."))),
                    startPage = 1,
                )
            val sync = PdfReadAlongSync(host, "pdf-1")
            sync.setActive(true)

            sync.presentCue(
                pdfCue(
                    pageIndex = 1,
                    normalizedOffset = 0,
                    endOffset = 8,
                    anchorText = "Page two",
                ),
                followPage = false,
            )
            assertTrue(host.turns.isEmpty())
            assertTrue(host.marks.isEmpty())
            assertTrue(host.cleared > 0)
        }

    @Test
    fun cueAtVisiblePagePicksTheFirstCueOnTheCurrentPage() =
        runTest {
            val host =
                FakePdfReadAlongSyncHost(
                    listOf(pdfPage(listOf("Page one text.")), pdfPage(listOf("Page two text."))),
                    startPage = 2,
                )
            val sync = PdfReadAlongSync(host, "pdf-1")
            val cues =
                listOf(
                    pdfCue(pageIndex = 0, startMs = 1_000),
                    pdfCue(pageIndex = 1, startMs = 5_000, anchorText = "Page two text."),
                )
            assertEquals(5_000L, sync.cueAtVisiblePage(cues)?.startMs)
            host.page = 1
            assertEquals(1_000L, sync.cueAtVisiblePage(cues)?.startMs)
            assertNull(sync.cueAtVisiblePage(emptyList()))
        }

    @Test
    fun missingPageContentIsHandledCalmlyAndRetriedOnceItLoads() =
        runTest {
            val host = FakePdfReadAlongSyncHost(listOf(pdfPage(listOf("Call me Ishmael."))), startPage = 1)
            host.available = false
            val sync = PdfReadAlongSync(host, "pdf-1")
            sync.setActive(true)

            sync.presentCue(pdfCue(), followPage = true)
            assertTrue(host.marks.isEmpty())

            host.available = true
            sync.presentCue(pdfCue(), followPage = true)
            assertEquals(1, host.marks.size)
            assertEquals(1, host.marks.first().first)
        }

    @Test
    fun visibleExcerptUsesTheCurrentPageAndCutsCleanlyWithin800Chars() =
        runTest {
            val longLine = "word ".repeat(300).trimEnd()
            val host =
                FakePdfReadAlongSyncHost(
                    listOf(pdfPage(listOf("Call me Ishmael.")), pdfPage(listOf(longLine))),
                    startPage = 1,
                )
            val sync = PdfReadAlongSync(host, "pdf-1")
            assertTrue(sync.visibleExcerpt()?.startsWith("Call") == true)
            host.page = 2
            val excerpt = sync.visibleExcerpt()
            assertTrue(excerpt != null)
            assertTrue(excerpt!!.length <= 800)
            assertTrue(excerpt.startsWith("word"))
            assertFalse(excerpt.endsWith("wor"))

            val missing = FakePdfReadAlongSyncHost(listOf(pdfPage(listOf("Call me Ishmael."))), startPage = 1)
            missing.available = false
            assertNull(PdfReadAlongSync(missing, "pdf-1").visibleExcerpt())
        }

    @Test
    fun progressPercentReflectsTheCurrentPageOverThePageCount() =
        runTest {
            val host =
                FakePdfReadAlongSyncHost(
                    listOf(pdfPage(listOf("One.")), pdfPage(listOf("Two.")), pdfPage(listOf("Three."))),
                    startPage = 2,
                )
            val sync = PdfReadAlongSync(host, "pdf-1")
            assertEquals(66.666, sync.progressPercent() ?: 0.0, 0.05)
            host.page = 3
            assertEquals(100.0, sync.progressPercent() ?: 0.0, 0.001)
            val empty = FakePdfReadAlongSyncHost(emptyList(), startPage = 1)
            assertNull(PdfReadAlongSync(empty, "pdf-1").progressPercent())
        }

    @Test
    fun readableTextReflectsTheCurrentPageContent() =
        runTest {
            val host = FakePdfReadAlongSyncHost(listOf(pdfPage(listOf("Call me Ishmael."))), startPage = 1)
            val sync = PdfReadAlongSync(host, "pdf-1")
            assertTrue(sync.hasReadableText())
            assertEquals("pdf-1", sync.textBookId())
            assertTrue(sync.canSyncText())

            val missing = FakePdfReadAlongSyncHost(listOf(pdfPage(listOf("Call me Ishmael."))), startPage = 1)
            missing.available = false
            val missingSync = PdfReadAlongSync(missing, "pdf-1")
            assertFalse(missingSync.hasReadableText())
        }

    @Test
    fun detachedMarkDoesNotScrollAndReportsVisibleOnCurrentPage() =
        runTest {
            val host = FakePdfReadAlongSyncHost(listOf(pdfPage(listOf("Call me Ishmael."))), startPage = 1)
            val sync = PdfReadAlongSync(host, "pdf-1")
            sync.setActive(true)

            val result = sync.presentCue(pdfCue(pageIndex = 0), followPage = false)
            assertEquals(ReadAlongPresentResult.PresentedVisible, result)
            assertEquals(listOf(false), host.keepInViewFlags)
        }
}
