package page.nostos.app.ui.reader

import page.nostos.shared.repository.BookSummary
import page.nostos.shared.repository.BookType

/**
 * The playable audiobook editions of the open work, as the Listen while
 * reading sheet and the companion bar list them.
 */
fun pairedAudiobooks(
    sourceBookId: String?,
    editions: List<BookSummary>,
): List<BookSummary> =
    editions.filter { edition ->
        edition.id != sourceBookId && edition.type == BookType.Audiobook && edition.hasFile
    }
