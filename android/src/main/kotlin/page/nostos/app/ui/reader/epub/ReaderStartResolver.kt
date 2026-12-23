package page.nostos.app.ui.reader.epub

import org.json.JSONObject
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.Publication
import page.nostos.app.ui.reader.ReadingStartMath

/** A stored CFI or quote that still needs the chapter DOM to resolve exactly. */
data class PendingAnchorTarget(
    val cfi: String? = null,
    val quoteText: String? = null,
    val quoteBefore: String? = null,
    val quoteAfter: String? = null,
    val annotationId: String? = null,
)

/** The navigator's first locator plus an optional exact anchor to select after load. */
data class ResolvedStart(
    val initialLocator: Locator?,
    val pendingAnchor: PendingAnchorTarget? = null,
    val pendingProgression: Double? = null,
)

/** Turns the saved progress or annotation anchor into something Readium can open. */
object ReaderStartResolver {
    fun resolve(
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
                        quoteText = start.quote,
                        quoteBefore = start.contextBefore,
                        quoteAfter = start.contextAfter,
                        annotationId = start.annotationId,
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
        val chapterPosition =
            ReadingStartMath.chapterPositionForPercent(chapters.size, start.percent)
                ?: return ResolvedStart(initialLocator = publication.locatorFromLink(chapters.first()))
        val link = chapters[chapterPosition.chapterIndex]
        val base = publication.locatorFromLink(link) ?: return ResolvedStart(initialLocator = null)
        val located =
            if (chapterPosition.withinChapter > 0.0) {
                base.copy(
                    locations =
                        base.locations.copy(
                            progression = chapterPosition.withinChapter.coerceIn(0.0, 1.0),
                        ),
                )
            } else {
                base
            }
        return ResolvedStart(
            initialLocator = located,
            pendingProgression = chapterPosition.withinChapter.takeIf { it > 0.0 },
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
