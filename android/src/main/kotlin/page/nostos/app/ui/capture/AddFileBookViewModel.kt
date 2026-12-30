package page.nostos.app.ui.capture

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import page.nostos.app.data.ReadyBookFile
import page.nostos.app.data.SharedFileKind
import page.nostos.shared.repository.BookSummary
import page.nostos.shared.util.normalizeIsbn
import java.util.Locale

/** One immutable state for the page that adds a book file. */
data class AddFileBookUiState(
    val preparing: Boolean = true,
    val unreadable: Boolean = false,
    val fileName: String = "",
    val kind: SharedFileKind? = null,
    val title: String = "",
    val author: String = "",
    val isbn: String = "",
    val titleMissing: Boolean = false,
    val isbnInvalid: Boolean = false,
    /** The library book this file looks like another edition of. */
    val existing: BookSummary? = null,
    val asEdition: Boolean = true,
    val saving: Boolean = false,
    val saveFailed: Boolean = false,
    /** This phone's id of the added book. */
    val addedBookId: String? = null,
) {
    /** An audiobook has no ISBN of its own that a lookup could use. */
    val asksForIsbn: Boolean get() = kind != null && kind.mediaType != "audiobook"
}

/** What the person confirmed for one book file. */
data class FileBookDraft(
    val title: String,
    val author: String?,
    val isbn: String?,
    val editionOf: String?,
)

/** Copies one book file to the phone, offers its title and author, and adds it once. */
class AddFileBookViewModel(
    private val prepare: suspend () -> ReadyBookFile?,
    private val observeBooks: () -> Flow<List<BookSummary>>,
    private val observeCanAddEdition: () -> Flow<Boolean>,
    private val add: suspend (ReadyBookFile, FileBookDraft) -> String,
    private val discard: (ReadyBookFile) -> Unit,
) : ViewModel() {
    private val mutableState = MutableStateFlow(AddFileBookUiState())
    val state: StateFlow<AddFileBookUiState> = mutableState.asStateFlow()

    private var ready: ReadyBookFile? = null
    private var candidates: List<BookSummary> = emptyList()

    init {
        viewModelScope.launch {
            val file = prepare()
            if (file == null) {
                mutableState.update { it.copy(preparing = false, unreadable = true) }
                return@launch
            }
            ready = file
            val books = editionCandidates().first()
            val details = readInLibraryOrder(file, books)
            mutableState.update {
                it
                    .copy(
                        preparing = false,
                        fileName = file.staged.fileName,
                        kind = file.staged.kind,
                        title = details.first,
                        author = details.second,
                    )
            }
            editionCandidates().collect { latest ->
                candidates = latest
                // The added book itself is in the library too, so stop looking once it is saved.
                mutableState.update { if (it.saving || it.addedBookId != null) it else it.withMatch() }
            }
        }
    }

    private fun editionCandidates(): Flow<List<BookSummary>> =
        combine(observeBooks(), observeCanAddEdition()) { books, canAdd -> if (canAdd) books else emptyList() }

    /** A file name can also be "Title - Author"; a book in the library settles which way it reads. */
    private fun readInLibraryOrder(
        file: ReadyBookFile,
        books: List<BookSummary>,
    ): Pair<String, String> {
        val title = file.details.title.orEmpty()
        val author = file.details.author.orEmpty()
        val swapped =
            author.isNotEmpty() && matchingBook(books, title, author) == null && matchingBook(books, author, title) != null
        return if (swapped) author to title else title to author
    }

    private fun AddFileBookUiState.withMatch(): AddFileBookUiState = copy(existing = matchingBook(candidates, title, author))

    fun updateTitle(value: String) {
        mutableState.update { it.copy(title = value, titleMissing = false).withMatch() }
    }

    fun updateAuthor(value: String) {
        mutableState.update { it.copy(author = value).withMatch() }
    }

    fun updateIsbn(value: String) {
        mutableState.update { it.copy(isbn = value, isbnInvalid = false) }
    }

    fun setAsEdition(value: Boolean) {
        mutableState.update { it.copy(asEdition = value) }
    }

    fun save() {
        val file = ready ?: return
        val current = mutableState.value
        if (current.saving || current.addedBookId != null) return
        val title = current.title.trim()
        val rawIsbn = current.isbn.trim().takeIf { it.isNotEmpty() && current.asksForIsbn }
        val isbn = rawIsbn?.let(::normalizeIsbn)
        if (title.isEmpty() || (rawIsbn != null && isbn == null)) {
            mutableState.update { it.copy(titleMissing = title.isEmpty(), isbnInvalid = rawIsbn != null && isbn == null) }
            return
        }
        val draft =
            FileBookDraft(
                title = title,
                author = current.author.trim().takeIf { it.isNotEmpty() },
                isbn = isbn,
                editionOf = current.existing?.id?.takeIf { current.asEdition },
            )
        // From here the file belongs to the book.
        ready = null
        mutableState.update { it.copy(saving = true, saveFailed = false) }
        viewModelScope.launch {
            try {
                val id = add(file, draft)
                mutableState.update { it.copy(saving = false, addedBookId = id) }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                ready = file
                mutableState.update { it.copy(saving = false, saveFailed = true) }
            }
        }
    }

    override fun onCleared() {
        ready?.let(discard)
    }
}

/** The library book with this title whose author does not contradict [author]. */
internal fun matchingBook(
    books: List<BookSummary>,
    title: String,
    author: String,
): BookSummary? {
    val wantedTitle = title.words()
    if (wantedTitle.isEmpty()) return null
    val wantedAuthor = author.words().toSet()
    return books.firstOrNull { book ->
        val bookAuthor =
            book.author
                .orEmpty()
                .words()
                .toSet()
        book.title.words() == wantedTitle &&
            (wantedAuthor.isEmpty() || bookAuthor.isEmpty() || bookAuthor.any { it in wantedAuthor })
    }
}

private val WORD = Regex("""[\p{L}\p{N}]+""")

private fun String.words(): List<String> = WORD.findAll(lowercase(Locale.ROOT)).map { it.value }.toList()
