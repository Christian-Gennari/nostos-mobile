package page.nostos.app.ui.reader.epub

import org.readium.r2.shared.ExperimentalReadiumApi
import org.readium.r2.shared.publication.Link
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.publication.services.search.isSearchable
import org.readium.r2.shared.publication.services.search.search

/** Builds reader lists from a Readium publication without touching the WebView. */
object ReaderPublicationSupport {
    fun flattenToc(
        links: List<Link>,
        publication: Publication? = null,
    ): List<EpubTocEntry> {
        val out = mutableListOf<EpubTocEntry>()
        var counter = 0

        fun walk(
            children: List<Link>,
            depth: Int,
        ) {
            for (link in children) {
                val href = link.href.toString()
                val locator =
                    publication?.locatorFromLink(link)?.let { locator ->
                        if (link.title.isNullOrBlank()) locator else locator.copy(title = link.title)
                    }
                out +=
                    EpubTocEntry(
                        id = "toc-${counter++}",
                        title = link.title.orEmpty(),
                        href = href,
                        depth = depth,
                        locator = locator,
                    )
                if (link.children.isNotEmpty()) {
                    walk(link.children, depth + 1)
                }
            }
        }
        walk(links, 0)
        return out
    }

    @OptIn(ExperimentalReadiumApi::class)
    suspend fun search(
        publication: Publication,
        query: String,
        limit: Int = 100,
    ): List<ReaderSearchResult> {
        if (query.isBlank() || !publication.isSearchable) return emptyList()
        val iterator = publication.search(query) ?: return emptyList()
        val results = mutableListOf<ReaderSearchResult>()
        try {
            while (results.size < limit) {
                val page = iterator.next()
                val locators =
                    page.fold(
                        onSuccess = { collection -> collection?.locators.orEmpty() },
                        onFailure = { null },
                    ) ?: break
                for (locator in locators) {
                    results += locator.toSearchResult()
                    if (results.size >= limit) break
                }
                if (locators.isEmpty() && iterator.resultCount != null && results.size >= iterator.resultCount!!) {
                    break
                }
            }
        } finally {
            iterator.close()
        }
        return results
    }

    private fun Locator.toSearchResult(): ReaderSearchResult {
        val before =
            text.before
                .orEmpty()
                .trim()
                .replace(Regex("\\s+"), " ")
        val highlight = text.highlight.orEmpty().replace(Regex("\\s+"), " ")
        val after =
            text.after
                .orEmpty()
                .trim()
                .replace(Regex("\\s+"), " ")
        val snippet =
            buildString {
                if (before.isNotEmpty()) append('…').append(before.takeLast(40)).append(' ')
                append(highlight)
                if (after.isNotEmpty()) append(' ').append(after.take(40)).append('…')
            }.trim()
        return ReaderSearchResult(
            title = title,
            snippet = snippet.ifEmpty { highlight },
            locator = this,
        )
    }

    fun readingOrderIndexForHref(
        publication: Publication,
        href: String?,
    ): Int {
        val wanted = EpubCfiBridge.normalizeHref(href)
        if (wanted.isEmpty()) return -1
        return publication.readingOrder.indexOfFirst { link ->
            EpubCfiBridge.normalizeHref(link.url().toString()) == wanted ||
                EpubCfiBridge.normalizeHref(link.href.toString()) == wanted
        }
    }
}
