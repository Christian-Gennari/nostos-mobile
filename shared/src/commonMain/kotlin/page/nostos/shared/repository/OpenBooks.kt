package page.nostos.shared.repository

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/**
 * Books currently open in the reader, in memory only. [ProgressRepository]
 * and the sync engine must share one instance: a server position is applied
 * to the book row at once only while its book is closed.
 */
class OpenBooks {
    private val open = MutableStateFlow<Set<String>>(emptySet())

    /** Marks a book as open in the reader. */
    fun open(bookId: String) {
        open.update { it + bookId }
    }

    /** Marks a book as closed; a later sync may move its position directly. */
    fun close(bookId: String) {
        open.update { it - bookId }
    }

    /** Whether the reader has the book open now. */
    fun isOpen(bookId: String): Boolean = bookId in open.value
}
