package page.nostos.shared.repository

import page.nostos.shared.store.NostosDatabase
import page.nostos.shared.store.buildFtsQuery
import page.nostos.shared.store.toSummary
import page.nostos.shared.store.toTopic

/**
 * Offline full-text search over books, annotations and topics with SQLite
 * FTS4. Input is split into Unicode letter and digit tokens, each matched as
 * a prefix (`"term"*`), so Swedish letters work and punctuation or FTS
 * operators can never break the query.
 */
class SearchRepository(
    private val db: NostosDatabase,
) {
    /** Searches every area; an input without letters or digits returns an empty result. */
    suspend fun search(
        query: String,
        limit: Int = 20,
    ): SearchResults {
        val match = buildFtsQuery(query) ?: return SearchResults(emptyList(), emptyList(), emptyList())
        val safeLimit = limit.coerceIn(1, 100)
        val books = db.searchDao().searchBooks(match, safeLimit).map { it.toSummary() }
        val annotations =
            db.searchDao().searchAnnotations(match, safeLimit).map { row ->
                AnnotationSearchHit(
                    id = row.id,
                    bookId = row.bookId,
                    kind = AnnotationKind.fromWire(row.kind),
                    selectedText = row.selectedText,
                    content = row.content,
                    passageTitle = row.passageTitle,
                    updatedAtMillis = row.updatedAtMillis,
                    highlightColour = row.highlightColour,
                )
            }
        val topics = db.searchDao().searchTopics(match, safeLimit).map { it.toTopic() }
        return SearchResults(books = books, annotations = annotations, topics = topics)
    }
}
