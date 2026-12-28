package page.nostos.app.ui.reader.pdf

import kotlinx.coroutines.CancellationException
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
    )

    fun clearMark()
}

/** Pages kept in memory for cue anchors. */
private const val KEEP_SYNC_PAGES = 6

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
            pending = null
            pages.clear()
            host.clearMark()
        }
    }

    override fun end() {
        running = false
        lastPresentedKey = null
        pending = null
        pages.clear()
        host.clearMark()
    }

    override suspend fun presentCue(
        cue: SyncMapCueDto?,
        followPage: Boolean,
        force: Boolean,
    ) {
        if (!running) return
        val key = cue?.let(::pdfSyncCueKey)
        if (!force && !presenting && key == lastPresentedKey && followPage == lastFollowPage) return
        if (presenting) {
            pending = PendingCue(cue, followPage, force || (pending?.force ?: false))
            return
        }
        presenting = true
        try {
            applyCue(cue, followPage)
            while (true) {
                val next = pending ?: break
                if (!running) break
                pending = null
                applyCue(next.cue, next.followPage)
            }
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
    ) {
        if (!running) return
        lastFollowPage = followPage
        if (cue == null) {
            lastPresentedKey = null
            host.clearMark()
            return
        }
        val key = pdfSyncCueKey(cue)
        val pageNumber = pdfCuePageNumber(cue)
        val pageCount = host.pageCount()
        if (pageNumber < 1 || (pageCount > 0 && pageNumber > pageCount)) {
            lastPresentedKey = key
            host.clearMark()
            return
        }
        if (!followPage && pageNumber != host.currentPage()) {
            lastPresentedKey = key
            host.clearMark()
            return
        }
        // Turn the page first so the viewer starts rendering the text layer;
        // the host stores the mark and paints it when that layer is ready.
        if (followPage && pageNumber != host.currentPage()) {
            host.goToPage(pageNumber)
        }
        val pageText = loadPageText(pageNumber)
        if (!running) return
        if (pageText == null) {
            lastPresentedKey = null
            host.clearMark()
            return
        }
        val span = resolvePdfCueSpan(pageText.text, cue)
        if (span == null) {
            lastPresentedKey = key
            host.clearMark()
            return
        }
        val rects = rectsForPdfSpan(pageText, span.start, span.length)
        if (rects.isEmpty()) {
            lastPresentedKey = key
            host.clearMark()
            return
        }
        host.showMark(pageNumber, rects)
        lastPresentedKey = key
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
