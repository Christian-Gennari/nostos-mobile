package page.nostos.app.ui.reader.epub

import kotlinx.coroutines.CancellationException
import page.nostos.app.readalong.ReadAlongReader
import page.nostos.shared.protocol.SyncMapCueDto
import page.nostos.shared.readaloud.epubCueAtOffset
import page.nostos.shared.readaloud.excerptFromVisibleProse
import page.nostos.shared.readaloud.syncCueKey

/** What the EPUB read-along sync needs from the open reader. */
interface EpubReadAlongSyncHost {
    fun currentSpineIndex(): Int

    /** Shows the spine section and waits until its prose is ready. */
    suspend fun displaySection(index: Int): Boolean

    /**
     * Marks the span of the current chapter in the chapter's own raw text, and
     * when [turnPage] is true and it is not on screen, turns the page to it.
     */
    suspend fun showSpan(
        spineIndex: Int,
        start: Int,
        length: Int,
        turnPage: Boolean,
    )

    fun clearMark()

    /** Normalized prose offset of the first visible reading character, or null. */
    suspend fun visibleProseOffset(): Int?

    /** The current chapter's normalized prose, or null when the chapter is not ready. */
    suspend fun currentProse(): String? = null

    /** Whole-book reading progress percent (0..100) when the host knows it. */
    fun progressPercent(): Double? = null
}

/**
 * Drives live EPUB sentence highlighting and automatic page turns for a dense
 * sync map. Ported from the web app's `epub-read-along-sync.ts`; the actual
 * mark uses the read-aloud path (`showSpan` / `NostosCfi.proseSpanText`), so
 * it finds text by the chapter's own raw characters and leaves no selection.
 */
class EpubReadAlongSync(
    private val host: EpubReadAlongSyncHost,
    private val textBookId: String,
) : ReadAlongReader {
    private var running = false
    private var lastPresentedKey: String? = null
    private var lastFollowPage = true
    private var presenting = false
    private var pending: PendingCue? = null

    private data class PendingCue(
        val cue: SyncMapCueDto?,
        val followPage: Boolean,
        val force: Boolean,
    )

    override fun textBookId(): String = textBookId

    override fun canSyncText(): Boolean = true

    override fun currentSpineIndex(): Int? = host.currentSpineIndex()

    /** Activates or deactivates live cue marking. Deactivating clears the mark. */
    override fun setActive(active: Boolean) {
        if (running == active) return
        running = active
        if (!active) {
            lastPresentedKey = null
            pending = null
            host.clearMark()
        }
    }

    /** Stops live sync and removes any active sentence mark. */
    override fun end() {
        running = false
        lastPresentedKey = null
        pending = null
        host.clearMark()
    }

    override suspend fun presentCue(
        cue: SyncMapCueDto?,
        followPage: Boolean,
        force: Boolean,
    ) {
        if (!running) return
        val key = cue?.let(::syncCueKey)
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
        val spine = host.currentSpineIndex()
        if (spine < 0) return null
        val sectionCues = cues.filter { it.spineIndex == spine }
        if (sectionCues.isEmpty()) return null
        val offset = safely { host.visibleProseOffset() }
        return epubCueAtOffset(sectionCues, offset)
    }

    override suspend fun hasReadableText(): Boolean = host.currentSpineIndex() >= 0 && safely { host.visibleProseOffset() } != null

    override suspend fun visibleExcerpt(): String? {
        if (host.currentSpineIndex() < 0) return null
        val offset = safely { host.visibleProseOffset() } ?: return null
        val prose = safely { host.currentProse() } ?: return null
        return excerptFromVisibleProse(prose, offset)
    }

    override fun progressPercent(): Double? =
        runCatching { host.progressPercent() }
            .getOrNull()
            ?.takeIf { it.isFinite() }
            ?.coerceIn(0.0, 100.0)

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
        val key = syncCueKey(cue)
        if (cue.spineIndex != host.currentSpineIndex()) {
            if (!followPage) {
                lastPresentedKey = key
                host.clearMark()
                return
            }
            val turned = safely { host.displaySection(cue.spineIndex) } == true
            if (!running) return
            if (!turned || cue.spineIndex != host.currentSpineIndex()) {
                lastPresentedKey = null
                host.clearMark()
                return
            }
        }
        val length = maxOf(1, cue.endOffset - cue.startOffset)
        safely {
            host.showSpan(cue.spineIndex, cue.startOffset, length, followPage)
        }
        if (!running) {
            host.clearMark()
            return
        }
        lastPresentedKey = key
    }

    private suspend fun <T> safely(work: suspend () -> T): T? =
        try {
            work()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Throwable) {
            null
        }
}
