package page.nostos.app.ui.reader.pdf

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import page.nostos.app.readaloud.ReadAloudSegment
import page.nostos.app.readaloud.ReaderReadAloud
import page.nostos.shared.readaloud.SentenceSpan
import page.nostos.shared.readaloud.splitReadAloudSentences

/** The text runs of one PDF page and its scale-1 viewport geometry. */
data class PdfPageContent(
    val items: List<PdfTextItem>,
    val geometry: PdfPageGeometry,
)

/** A selection in the PDF, so reading can start at the words the person picked. */
data class PdfSelectionStart(
    val pageNumber: Int,
    val text: String,
)

/** What read aloud needs from the PDF reader. */
interface PdfReadAloudHost {
    /** The current text selection, or null when nothing is selected. */
    fun selectionToStart(): PdfSelectionStart? = null

    fun language(): String?

    fun pageCount(): Int

    fun currentPage(): Int

    /** The text runs of a page, or null when the page cannot be read. */
    suspend fun loadPage(pageNumber: Int): PdfPageContent?

    fun goToPage(pageNumber: Int)

    fun showMark(
        pageNumber: Int,
        rects: List<PageRect>,
    )

    fun clearMark()
}

private class LoadedPage(
    val text: PdfPageText,
    val spans: List<SentenceSpan>,
)

private data class Spoken(
    val text: String,
    val carried: Boolean,
)

/** Pages kept in memory: the one being read and its neighbours. */
private const val KEEP_PAGES = 4

/** Margin lines kept, by page: enough for the pages two either side of a few pages. */
private const val KEEP_MARGINS = 12

/** Fewer sentences than this left on the page, and the next page is read ahead. */
private const val READ_AHEAD = 3

/**
 * The read-aloud cursor of a PDF: a page and a sentence on it.
 *
 * A sentence that runs over the page break is spoken whole. Its first half is
 * marked on the page it starts on, and reading resumes on the next page after
 * its second half.
 *
 * Ported from the web app's `pdf-read-aloud.ts`.
 */
class PdfReadAloud(
    private val host: PdfReadAloudHost,
    private val scope: CoroutineScope,
) : ReaderReadAloud {
    private val moved = MutableStateFlow(0)
    override val userMoved: StateFlow<Int> = moved

    private val pages = mutableMapOf<Int, LoadedPage?>()
    private val loading = mutableMapOf<Int, Deferred<LoadedPage?>>()
    private val margins = mutableMapOf<Int, Deferred<List<MarginLine>>>()
    private var page = 0
    private var spans: List<SentenceSpan> = emptyList()
    private var pageText: PdfPageText? = null
    private var index = -1

    /** The next page's first sentence was already spoken with this page's last. */
    private var carried = false
    private var running = false

    val active: Boolean
        get() = running

    /** Called by the reader when the page changed and read aloud did not ask for it. */
    fun notifyUserMoved() {
        if (running) moved.value += 1
    }

    override fun language(): String? = host.language()

    override suspend fun begin(): ReadAloudSegment? {
        running = true
        carried = false
        pages.clear()
        loading.clear()
        margins.clear()
        val selection = host.selectionToStart()
        if (selection != null) {
            fromSelection(selection.pageNumber, selection.text)?.let { return it }
        }
        return fromPage(host.currentPage(), 1, 0)
    }

    /** Starts at the sentence holding the person's selection, when it can be found on its page. */
    private suspend fun fromSelection(
        pageNumber: Int,
        text: String,
    ): ReadAloudSegment? {
        val needle = normaliseForMatch(text)
        if (needle.isEmpty() || host.pageCount() < 1) return null
        val number = pageNumber.coerceIn(1, host.pageCount())
        val loaded = load(number) ?: return null
        if (!running) return null
        val lead = needle.split(" ").take(3).joinToString(" ")
        val found = loaded.spans.indexOfFirst { normaliseForMatch(it.text).contains(lead) }
        if (found < 0) return null
        page = number
        spans = loaded.spans
        pageText = loaded.text
        index = found
        if (number != host.currentPage()) host.goToPage(number)
        return present()
    }

    override suspend fun step(direction: Int): ReadAloudSegment? {
        if (!running || page == 0) return null

        val target = index + direction
        if (target in spans.indices) {
            index = target
            carried = false
            return present()
        }

        if (direction == 1) {
            val skip = if (carried) 1 else 0
            carried = false
            return fromPage(page + 1, 1, skip)
        }
        carried = false
        return fromPage(page - 1, -1, 0)
    }

    /**
     * The sentences after this one, as they will be said, so the voice can
     * fetch them ahead. They carry on over the page break when the next page is
     * already read, and a sentence split by the break is given whole.
     */
    override fun upcoming(count: Int): List<String> {
        val texts = mutableListOf<String>()
        var pageNumber = page
        var currentSpans = spans
        var currentIndex = index
        var skipFirst = carried

        while (texts.size < count && pageNumber > 0) {
            currentIndex++
            if (currentIndex >= currentSpans.size) {
                // As `fromPage` will go: the next page with something left to read,
                // as far as the pages already read reach.
                val start = pageNumber + 1
                var found = false
                for (number in start..host.pageCount()) {
                    if (!pages.containsKey(number)) break
                    val loaded = pages[number]
                    val skip = if (number == start && skipFirst) 1 else 0
                    if (loaded != null && loaded.spans.size > skip) {
                        pageNumber = number
                        currentSpans = loaded.spans
                        currentIndex = skip
                        found = true
                        break
                    }
                }
                if (!found) break
            }
            val spoken = spokenAt(currentSpans, currentIndex, pages[pageNumber + 1])
            texts += spoken.text
            skipFirst = spoken.carried
        }
        return texts
    }

    override fun end() {
        running = false
        page = 0
        spans = emptyList()
        pageText = null
        index = -1
        carried = false
        pages.clear()
        loading.clear()
        margins.clear()
        host.clearMark()
    }

    /**
     * Places the cursor on the first page at or after [start] (or before it,
     * going backward) that has something to read. [skip] leaves out leading
     * sentences that were already spoken.
     */
    private suspend fun fromPage(
        start: Int,
        direction: Int,
        skip: Int,
    ): ReadAloudSegment? {
        val last = host.pageCount()
        var number = start
        while (number in 1..last) {
            val loaded = load(number)
            if (!running) return null

            val available = if (loaded != null) loaded.spans.size - (if (number == start) skip else 0) else 0
            if (loaded != null && available > 0) {
                page = number
                spans = loaded.spans
                pageText = loaded.text
                index = if (direction == 1) (if (number == start) skip else 0) else loaded.spans.lastIndex
                if (number != host.currentPage()) host.goToPage(number)
                return present()
            }
            number += direction
        }
        return null
    }

    private suspend fun present(): ReadAloudSegment? {
        val span = spans.getOrNull(index) ?: return null
        val text = pageText ?: return null
        host.showMark(page, rectsForPdfSpan(text, span.start, span.length))

        val pageNumber = page
        val isLast = index == spans.size - 1
        // The page ends mid-sentence: the rest, from the next page, is said with it.
        if (isLast && !endsSentence(span.text) && pageNumber < host.pageCount()) {
            load(pageNumber + 1)
            if (!running) return null
        } else if (index >= spans.size - READ_AHEAD) {
            // Read the next page now, so its first sentences can be fetched ahead
            // and there is no pause when the page turns.
            scope.launch { runCatching { load(pageNumber + 1) } }
        }

        val spoken = spokenAt(spans, index, pages[pageNumber + 1])
        carried = spoken.carried
        return ReadAloudSegment(spoken.text)
    }

    /** What is said for the sentence at [index]: with the next page's start when the page breaks it. */
    private fun spokenAt(
        spans: List<SentenceSpan>,
        index: Int,
        next: LoadedPage?,
    ): Spoken {
        val text = spans[index].text
        if (index != spans.lastIndex || endsSentence(text)) return Spoken(text, false)

        val continuation = next?.spans?.firstOrNull()?.text
        if (continuation != null && Regex("^[\\p{Ll}\\p{N}\"“‘'(]").containsMatchIn(continuation)) {
            return Spoken(joinAcrossBreak(text, continuation), true)
        }
        return Spoken(text, false)
    }

    private suspend fun load(pageNumber: Int): LoadedPage? {
        if (pageNumber < 1 || pageNumber > host.pageCount()) return null
        if (pages.containsKey(pageNumber)) return pages[pageNumber]

        // Reading ahead and reading on may ask for the same page at once.
        loading[pageNumber]?.let { return it.await() }
        val pending = scope.async { read(pageNumber) }
        loading[pageNumber] = pending
        return try {
            pending.await()
        } finally {
            if (loading[pageNumber] === pending) loading.remove(pageNumber)
        }
    }

    private suspend fun read(pageNumber: Int): LoadedPage? {
        val content = host.loadPage(pageNumber)
        var loaded: LoadedPage? = null

        if (content != null) {
            // A margin line that also stands on a page nearby is a running header.
            // Left and right pages often carry different ones, so the pages two
            // away are compared as well as the pages either side.
            val nearby =
                listOf(pageNumber - 2, pageNumber - 1, pageNumber + 1, pageNumber + 2)
                    .map { marginsOf(it).await() }
                    .flatten()
            val text = buildPdfPageText(content.items, content.geometry, nearby)
            margins[pageNumber] = CompletableDeferred(text.marginLines)
            while (margins.size > KEEP_MARGINS) {
                val oldest = margins.keys.first()
                margins.remove(oldest)
            }
            loaded = LoadedPage(text = text, spans = splitReadAloudSentences(text.text, host.language()))
        }

        pages[pageNumber] = loaded
        while (pages.size > KEEP_PAGES) {
            val oldest = pages.keys.first()
            pages.remove(oldest)
        }
        return loaded
    }

    private fun marginsOf(pageNumber: Int): Deferred<List<MarginLine>> {
        if (pageNumber < 1 || pageNumber > host.pageCount()) {
            return CompletableDeferred(emptyList())
        }
        margins[pageNumber]?.let { return it }
        val deferred =
            scope.async {
                val content =
                    try {
                        host.loadPage(pageNumber)
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (_: Throwable) {
                        null
                    }
                if (content == null) emptyList() else buildPdfPageText(content.items, content.geometry).marginLines
            }
        margins[pageNumber] = deferred
        while (margins.size > KEEP_MARGINS) {
            margins.remove(margins.keys.first())
        }
        return deferred
    }
}

private fun normaliseForMatch(value: String): String = value.replace(Regex("\\s+"), " ").trim()

private fun endsSentence(text: String): Boolean = Regex("[.!?…。！？][\"'”’)»\\]]*$").containsMatchIn(text.trim())

/** Joins the two halves of a sentence split by a page break, undoing a hyphenation. */
private fun joinAcrossBreak(
    head: String,
    tail: String,
): String {
    if (Regex("\\p{L}[-‐]$").containsMatchIn(head) && Regex("^\\p{Ll}").containsMatchIn(tail)) {
        return head.dropLast(1) + tail
    }
    return "$head $tail"
}
