package page.nostos.app.ui.reader.epub

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import page.nostos.app.readaloud.ReadAloudSegment
import page.nostos.app.readaloud.ReaderReadAloud
import page.nostos.shared.readaloud.SentenceSpan
import page.nostos.shared.readaloud.sentenceIndexAtOffset
import page.nostos.shared.readaloud.splitReadAloudSentences

/**
 * What read-aloud needs from the EPUB reader host: the current chapter's
 * normalized prose, where its first visible character is, and how to show or
 * turn to a sentence.
 */
interface EpubReadAloudHost {
    /** The book's language tag, already normalised from the file or catalogue. */
    fun language(): String?

    fun spineLength(): Int

    /** Reading-order index of the chapter currently rendered, or -1. */
    fun currentSpineIndex(): Int

    /** The current chapter's normalized prose, or null when nothing can be read. */
    suspend fun currentProse(): String?

    /** Offset of the selection when one exists, else the first visible character on the page; null when none. */
    suspend fun firstVisibleOffset(): Int?

    /** Shows the spine section and waits until its prose is ready. */
    suspend fun displaySection(index: Int): Boolean

    /**
     * Marks the span in the current chapter and, when [turnPage] is true and
     * the span is not on screen, turns the page to it first.
     */
    suspend fun showSpan(
        spineIndex: Int,
        start: Int,
        length: Int,
        turnPage: Boolean,
    )

    fun clearMark()
}

/**
 * The read-aloud cursor of an EPUB: a spine section and a sentence in it.
 *
 * Sentences are addressed by offsets into the chapter's normalized prose, the
 * same model the editor's anchors and the web reader use. The host re-derives
 * the DOM range from whichever layout is rendered now.
 *
 * Ported from the web app's `epub-read-aloud.ts`.
 */
class EpubReadAloud(
    private val host: EpubReadAloudHost,
) : ReaderReadAloud {
    private val moved = MutableStateFlow(0)
    override val userMoved: StateFlow<Int> = moved

    private var sectionIndex: Int? = null
    private var spans: List<SentenceSpan> = emptyList()
    private var index = -1
    private var running = false

    /** True from [begin] until [end]. */
    val active: Boolean
        get() = running

    /** Called by the reader when the page changed and read-aloud did not ask for it. */
    fun notifyUserMoved() {
        if (running) moved.value += 1
    }

    override fun language(): String? = host.language()

    override suspend fun begin(): ReadAloudSegment? {
        running = true

        val current = host.currentSpineIndex()
        val prose = if (current >= 0) safely { host.currentProse() } else null
        if (current < 0 || prose == null) {
            return fromNextSection(if (current >= 0) current else -1)
        }

        loadSection(current, prose)
        val visible = safely { host.firstVisibleOffset() }
        index = if (visible != null) sentenceIndexAtOffset(spans, visible) else 0

        if (index >= spans.size) return fromNextSection(sectionIndex ?: current)
        // A page often opens mid-sentence. That sentence is read whole, from the
        // page the person is looking at: never turn back to where it began.
        return present(false)
    }

    override suspend fun step(direction: Int): ReadAloudSegment? {
        if (!running || sectionIndex == null) return null

        val target = index + direction
        if (target >= spans.size) return fromNextSection(sectionIndex ?: return null)
        if (target < 0) return fromPreviousSection(sectionIndex ?: return null)

        index = target
        return present(true)
    }

    override fun upcoming(count: Int): List<String> = spans.drop(index + 1).take(count).map { it.text }

    override fun end() {
        running = false
        sectionIndex = null
        spans = emptyList()
        index = -1
        host.clearMark()
    }

    /** Marks the cursor's sentence and turns the page to it when it is not shown. */
    private suspend fun present(turnPage: Boolean): ReadAloudSegment? {
        val span = spans.getOrNull(index) ?: return null
        val section = sectionIndex ?: return null

        try {
            host.showSpan(section, span.start, span.length, turnPage)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Throwable) {
            // The sentence is still read; only its mark is missing.
        }

        return if (running) ReadAloudSegment(span.text) else null
    }

    private suspend fun fromNextSection(after: Int): ReadAloudSegment? {
        val length = host.spineLength()
        var next = after + 1
        while (next < length) {
            val shown = host.displaySection(next)
            if (!running) return null
            if (shown) {
                val prose = safely { host.currentProse() }
                if (prose != null) {
                    loadSection(next, prose)
                    if (spans.isNotEmpty()) {
                        index = 0
                        return present(true)
                    }
                }
            }
            next++
        }
        return null
    }

    private suspend fun fromPreviousSection(before: Int): ReadAloudSegment? {
        var previous = before - 1
        while (previous >= 0) {
            val shown = host.displaySection(previous)
            if (!running) return null
            if (shown) {
                val prose = safely { host.currentProse() }
                if (prose != null) {
                    loadSection(previous, prose)
                    if (spans.isNotEmpty()) {
                        index = spans.size - 1
                        return present(true)
                    }
                }
            }
            previous--
        }
        return null
    }

    private fun loadSection(
        index: Int,
        prose: String,
    ) {
        sectionIndex = index
        spans = splitReadAloudSentences(prose, language())
    }

    private suspend fun <T> safely(work: suspend () -> T?): T? =
        try {
            work()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Throwable) {
            null
        }
}
