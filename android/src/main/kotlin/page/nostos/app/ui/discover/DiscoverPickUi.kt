package page.nostos.app.ui.discover

import page.nostos.shared.repository.BookSummary
import page.nostos.shared.repository.DiscoverPick
import page.nostos.shared.repository.ReadingListEntry
import page.nostos.shared.util.isbn13FromIsbn10
import page.nostos.shared.util.normalizeIsbn
import java.text.Normalizer
import java.util.Locale

/** One pick with what this phone knows about it now. */
data class DiscoverPickUi(
    val pick: DiscoverPick,
    val inToRead: Boolean = false,
    /** The pick's library book id, only when that book is in the local library. */
    val ownedBookId: String? = null,
)

internal fun toPickUi(
    pick: DiscoverPick,
    entries: List<ReadingListEntry>,
    booksById: Map<String, BookSummary>,
): DiscoverPickUi {
    val ownedBookId = pick.ownedBookId?.takeIf { it.isNotBlank() && booksById.containsKey(it) }
    return DiscoverPickUi(
        pick = pick,
        inToRead = findEntry(pick, entries) != null,
        ownedBookId = ownedBookId,
    )
}

private fun findEntry(
    pick: DiscoverPick,
    entries: List<ReadingListEntry>,
): ReadingListEntry? {
    val entryId = pick.readingListEntryId?.takeIf { it.isNotBlank() }
    if (entryId != null) {
        entries
            .firstOrNull { it.id == entryId || it.serverId == entryId }
            ?.let { return it }
    }
    val owned = pick.ownedBookId?.takeIf { it.isNotBlank() }
    if (owned != null) {
        entries
            .firstOrNull { it.bookId == owned || it.linkedBookId == owned }
            ?.let { return it }
    }
    val isbnKeys = isbnKeys(pick.isbn)
    if (isbnKeys.isNotEmpty()) {
        entries
            .firstOrNull { entry ->
                val entryKeys = isbnKeys(entry.isbn)
                entryKeys.isNotEmpty() && entryKeys.any { it in isbnKeys }
            }?.let { return it }
    }
    val title = normalizeText(pick.title)
    val author = normalizeText(pick.author)
    if (title.isNotEmpty()) {
        entries
            .firstOrNull { entry ->
                normalizeText(entry.title) == title &&
                    normalizeText(entry.author) == author
            }?.let { return it }
    }
    return null
}

private fun isbnKeys(raw: String?): Set<String> {
    val normalized = normalizeIsbn(raw) ?: return emptySet()
    if (normalized.length == 10) {
        val thirteen = isbn13FromIsbn10(normalized)
        if (thirteen != null) return setOf(normalized, thirteen)
    }
    return setOf(normalized)
}

private fun normalizeText(value: String?): String =
    Normalizer
        .normalize(value.orEmpty().trim(), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "")
        .lowercase(Locale.ROOT)
        .replace(Regex("[\\p{Punct}]+"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
