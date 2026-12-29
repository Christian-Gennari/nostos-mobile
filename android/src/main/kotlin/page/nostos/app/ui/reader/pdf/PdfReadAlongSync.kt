package page.nostos.app.ui.reader.pdf

import kotlinx.coroutines.CancellationException
import page.nostos.app.readalong.ReadAlongPresentResult
import page.nostos.app.readalong.ReadAlongReader
import page.nostos.shared.protocol.SyncMapCueDto
import page.nostos.shared.readaloud.excerptFromVisibleProse
import page.nostos.shared.readaloud.pdfCuePageNumber
import page.nostos.shared.readaloud.pdfSyncCueKey
import page.nostos.shared.readaloud.resolvePdfCueSpan

/** What PDF read-along sync needs from the open PDF reader. */
interface PdfReadAlongSyncHost {
    fun pageCount(): Int

    fun currentPage(): Int

    /** Loads the pdf.js text layer of a one-based physical page. */
    suspend fun loadPage(pageNumber: Int): PdfPageContent?

    fun goToPage(pageNumber: Int)

    fun showMark(
        pageNumber: Int,
        rects: List<PageRect>,
        keepInView: Boolean = true,
    )

    fun clearMark()
}

/** Pages kept in memory for cue anchors. */
private const val KEEP_SYNC_PAGES = 12

/**
 * Drives live sentence highlighting and automatic page turns for a dense PDF
 * sync map. Ported from the web app's `pdf-read-along-sync.ts`; it reuses the
 * PDF read-aloud page-text builder, rectangles and mark.
 */
class PdfReadAlongSync(
    private val host: PdfReadAlongSyncHost,
    private val textBookId: String,
) : ReadAlongReader {
    private var running = false
    private var lastPresentedKey: String? = null
    private var lastFollowPage = true
    private var lastResult: ReadAlongPresentResult = ReadAlongPresentResult.Cleared
    private var presenting = false
    private var pending: PendingCue? = null
    private val pages = LinkedHashMap<Int, PdfPageText>()

    private data class PendingCue(
        val cue: SyncMapCueDto?,
        val followPage: Boolean,
        val force: Boolean,
    )

    override fun textBookId(): String = textBookId

    override fun canSyncText(): Boolean = true

    override fun setActive(active: Boolean) {
        if (running == active) return
        running = active
        if (!active) {
            lastPresentedKey = null
            lastResult = ReadAlongPresentResult.Cleared
            pending = null
            pages.clear()
            host.clearMark()
        }
    }

    override fun end() {
        running = false
        lastPresentedKey = null
        lastResult = ReadAlongPresentResult.Cleared
        pending = null
        pages.clear()
        host.clearMark()
    }

    override suspend fun presentCue(
        cue: SyncMapCueDto?,
        followPage: Boolean,
        force: Boolean,
    ): ReadAlongPresentResult {
        if (!running) return ReadAlongPresentResult.Cleared
        val key = cue?.let(::pdfSyncCueKey)
        if (!force && !presenting && key == lastPresentedKey && followPage == lastFollowPage) {
            return lastResult
        }
        if (presenting) {
            pending = PendingCue(cue, followPage, force || (pending?.force ?: false))
            return lastResult
        }
        presenting = true
        try {
            var outcome = applyCue(cue, followPage)
            while (true) {
                val next = pending ?: break
                if (!running) break
                pending = null
                outcome = applyCue(next.cue, next.followPage)
            }
            return outcome
        } finally {
            presenting = false
        }
    }

    override suspend fun cueAtVisiblePage(cues: List<SyncMapCueDto>): SyncMapCueDto? {
        if (cues.isEmpty()) return null
        val pageNumber = host.currentPage()
        return cues.firstOrNull { pdfCuePageNumber(it) == pageNumber }
    }

    override suspend fun hasReadableText(): Boolean {
        val pageText = loadPageText(host.currentPage()) ?: return false
        return pageText.text.isNotBlank()
    }

    override suspend fun visibleExcerpt(): String? {
        val pageText = loadPageText(host.currentPage()) ?: return null
        return excerptFromVisibleProse(pageText.text, 0)
    }

    override fun progressPercent(): Double? {
        val count = host.pageCount()
        if (count <= 0) return null
        val page = host.currentPage().coerceAtLeast(1)
        return (page.toDouble() / count.toDouble() * 100.0).coerceIn(0.0, 100.0)
    }

    private suspend fun applyCue(
        cue: SyncMapCueDto?,
        followPage: Boolean,
    ): ReadAlongPresentResult {
        if (!running) return ReadAlongPresentResult.Cleared
        lastFollowPage = followPage
        if (cue == null) {
            lastPresentedKey = null
            lastResult = ReadAlongPresentResult.Cleared
            host.clearMark()
            return ReadAlongPresentResult.Cleared
        }
        val key = pdfSyncCueKey(cue)
        val pageNumber = pdfCuePageNumber(cue)
        val pageCount = host.pageCount()
        if (pageNumber < 1 || (pageCount > 0 && pageNumber > pageCount)) {
            lastPresentedKey = key
            lastResult = ReadAlongPresentResult.Cleared
            host.clearMark()
            return ReadAlongPresentResult.Cleared
        }
        if (!followPage && pageNumber != host.currentPage()) {
            lastPresentedKey = key
            lastResult = ReadAlongPresentResult.Cleared
            host.clearMark()
            return ReadAlongPresentResult.Cleared
        }
        // Turn the page first so the viewer starts rendering the text layer;
        // the host stores the mark and paints it when that layer is ready.
        if (followPage && pageNumber != host.currentPage()) {
            host.goToPage(pageNumber)
        }
        val pageText = loadPageText(pageNumber)
        if (!running) return ReadAlongPresentResult.Cleared
        if (pageText == null) {
            lastPresentedKey = null
            lastResult = ReadAlongPresentResult.Failed
            host.clearMark()
            return ReadAlongPresentResult.Failed
        }
        val span = resolvePdfCueSpan(pageText.text, cue)
        if (span == null) {
            lastPresentedKey = key
            lastResult = ReadAlongPresentResult.Cleared
            host.clearMark()
            return ReadAlongPresentResult.Cleared
        }
        val rects = rectsForPdfSpan(pageText, span.start, span.length)
        if (rects.isEmpty()) {
            lastPresentedKey = key
            lastResult = ReadAlongPresentResult.Cleared
            host.clearMark()
            return ReadAlongPresentResult.Cleared
        }
        host.showMark(pageNumber, rects, keepInView = followPage)
        lastPresentedKey = key
        val outcome =
            if (followPage || pageNumber == host.currentPage()) {
                ReadAlongPresentResult.PresentedVisible
            } else {
                ReadAlongPresentResult.PresentedOffScreen
            }
        lastResult = outcome
        return outcome
    }

    private suspend fun loadPageText(pageNumber: Int): PdfPageText? {
        pages[pageNumber]?.let { return it }
        val content =
            try {
                host.loadPage(pageNumber)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                null
            } ?: return null
        val text = buildPdfPageText(content.items, content.geometry)
        pages[pageNumber] = text
        while (pages.size > KEEP_SYNC_PAGES) {
            pages.remove(pages.keys.first())
        }
        return text
    }
}
