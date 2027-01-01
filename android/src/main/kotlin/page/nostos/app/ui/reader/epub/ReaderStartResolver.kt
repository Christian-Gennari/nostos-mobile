package page.nostos.app.ui.reader.epub

import org.json.JSONObject
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.publication.services.locateProgression
import page.nostos.app.ui.reader.ReadingStartMath

/**
 * The sentence an audiobook had reached, as an offset into the chapter's
 * reading prose. It belongs to the saved place [locator], which names only the
 * chapter until the reader has the chapter's text.
 */
data class HeardSentence(
    val bookId: String,
    val locator: String,
    val offset: Int,
    val quote: String? = null,
)

/** A stored CFI or quote that still needs the chapter DOM to resolve exactly. */
data class PendingAnchorTarget(
    val cfi: String? = null,
    val quoteText: String? = null,
    val quoteBefore: String? = null,
    val quoteAfter: String? = null,
    val annotationId: String? = null,
    val heard: HeardSentence? = null,
)

/** The navigator's first locator plus an optional exact anchor to select after load. */
data class ResolvedStart(
    val initialLocator: Locator?,
    val pendingAnchor: PendingAnchorTarget? = null,
    val pendingProgression: Double? = null,
)

/** Turns the saved progress or annotation anchor into something Readium can open. */
object ReaderStartResolver {
    suspend fun resolve(
        publication: Publication,
        start: EpubStartPosition.Ready,
    ): ResolvedStart {
        val chapters = publication.readingOrder
        if (chapters.isEmpty()) return ResolvedStart(initialLocator = null)
        val locatorString = start.locator?.trim()?.takeIf { it.isNotEmpty() }
        val cfiSpine = EpubCfiBridge.parseSpineIndex(locatorString)
        if (EpubCfiBridge.isCfi(locatorString) && cfiSpine != null && cfiSpine in chapters.indices) {
            val link = chapters[cfiSpine]
            val initial =
                publication.locatorFromLink(link)?.let { locator ->
                    val title = publication.tableOfContentsTitle(link) ?: locator.title
                    if (title == null) locator else locator.copy(title = title)
                }
            return ResolvedStart(
                initialLocator = initial,
                pendingAnchor =
                    PendingAnchorTarget(
                        cfi = locatorString,
                        quoteText = start.quote ?: start.heard?.quote,
                        quoteBefore = start.contextBefore,
                        quoteAfter = start.contextAfter,
                        annotationId = start.annotationId,
                        heard = start.heard,
                    ),
            )
        }
        if (locatorString != null && !EpubCfiBridge.isCfi(locatorString)) {
            val parsed =
                runCatching { Locator.fromJSON(JSONObject(locatorString)) }.getOrNull()
            if (parsed != null) {
                return ResolvedStart(initialLocator = parsed)
            }
        }
        val located =
            locatorForPercent(publication, start.percent)
                ?: return ResolvedStart(initialLocator = publication.locatorFromLink(chapters.first()))
        return ResolvedStart(
            initialLocator = located,
            pendingProgression = located.locations.progression?.takeIf { it > 0.0 },
        )
    }

    /**
     * The place at [percent] of the whole book, measured by the length of the
     * text. Only a book without measured positions counts every chapter as
     * equally long.
     */
    suspend fun locatorForPercent(
        publication: Publication,
        percent: Double,
    ): Locator? {
        val chapters = publication.readingOrder
        val fraction = if (percent.isFinite()) (percent / 100.0).coerceIn(0.0, 1.0) else 0.0
        if (fraction > 0.0) publication.locateProgression(fraction)?.let { return it }
        val position = ReadingStartMath.chapterPositionForPercent(chapters.size, percent) ?: return null
        val base = publication.locatorFromLink(chapters[position.chapterIndex]) ?: return null
        if (position.withinChapter <= 0.0) return base
        return base.copy(
            locations = base.locations.copy(progression = position.withinChapter.coerceIn(0.0, 1.0)),
        )
    }

    private fun Publication.tableOfContentsTitle(link: org.readium.r2.shared.publication.Link): String? {
        val wanted = EpubCfiBridge.normalizeHref(link.url().toString())
        val stack = ArrayDeque<org.readium.r2.shared.publication.Link>()
        stack.addAll(tableOfContents)
        while (stack.isNotEmpty()) {
            val item = stack.removeFirst()
            if (EpubCfiBridge.normalizeHref(item.url().toString()) == wanted) {
                item.title?.takeIf { it.isNotBlank() }?.let { return it }
            }
            stack.addAll(item.children)
        }
        return link.title?.takeIf { it.isNotBlank() }
    }
}
