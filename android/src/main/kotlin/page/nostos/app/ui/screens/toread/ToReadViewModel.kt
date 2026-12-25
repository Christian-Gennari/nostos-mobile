package page.nostos.app.ui.screens.toread

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import page.nostos.shared.repository.BookSummary
import page.nostos.shared.repository.LibraryWriteFailure
import page.nostos.shared.repository.LibraryWriteResult
import page.nostos.shared.repository.ReadingListDraft
import page.nostos.shared.repository.ReadingListEntry

/** One entry with its linked library book when this phone knows it. */
data class ToReadEntry(
    val entry: ReadingListEntry,
    val book: BookSummary?,
)

/** The add or edit sheet state. */
data class ToReadEditState(
    val id: String? = null,
    val title: String = "",
    val author: String = "",
    val notes: String = "",
    val recommendedBy: String = "",
    val isbn: String = "",
    val nextUp: Boolean = false,
    val bookId: String? = null,
    val bookTitle: String? = null,
    val saving: Boolean = false,
    val failed: Boolean = false,
    val missingTitle: Boolean = false,
)

/** The deleted entry waiting for an undo. */
data class ToReadUndo(
    val id: String,
    val restoreFailed: Boolean = false,
)

/** One immutable state for the To read screen. */
data class ToReadUiState(
    val loaded: Boolean = false,
    val loading: Boolean = false,
    val error: Boolean = false,
    val nextUp: List<ToReadEntry> = emptyList(),
    val someday: List<ToReadEntry> = emptyList(),
    val editing: ToReadEditState? = null,
    val undo: ToReadUndo? = null,
    val pendingCount: Int = 0,
    val books: List<BookSummary> = emptyList(),
    val failures: List<LibraryWriteFailure> = emptyList(),
    val linkWritesSupported: Boolean = true,
) {
    val totalCount: Int get() = nextUp.size + someday.size
}

private data class ToReadContent(
    val entries: List<ReadingListEntry>,
    val books: List<BookSummary>,
    val failures: List<LibraryWriteFailure>,
    val linkWritesSupported: Boolean,
)

class ToReadViewModel(
    private val observeEntries: () -> Flow<List<ReadingListEntry>>,
    private val observeBooks: () -> Flow<List<BookSummary>>,
    private val observePendingCount: () -> Flow<Int>,
    private val saveEntry: suspend (ReadingListDraft) -> Result<String>,
    private val setNextUp: suspend (String, Boolean) -> Boolean,
    private val moveNextUp: suspend (String, Boolean) -> Boolean,
    private val deleteEntry: suspend (String) -> Boolean,
    private val restoreEntry: suspend (String) -> Boolean,
    private val dismissSuggestedBook: suspend (String, String) -> Boolean = { _, _ -> true },
    private val observeFailures: () -> Flow<List<LibraryWriteFailure>> = { flowOf(emptyList()) },
    private val observeLinkSupported: () -> Flow<Boolean> = { flowOf(true) },
    private val unlinkEntry: suspend (String) -> LibraryWriteResult = { LibraryWriteResult.Queued(it) },
    private val clearFailure: suspend (String) -> Unit = {},
    private val onLocalChange: () -> Unit = {},
) : ViewModel() {
    private val content = MutableStateFlow<ToReadContent?>(null)
    private val error = MutableStateFlow(false)
    private val loadingVisible = MutableStateFlow(false)
    private val editing = MutableStateFlow<ToReadEditState?>(null)
    private val undo = MutableStateFlow<ToReadUndo?>(null)
    private var observeJob: Job? = null
    private var undoTimer: Job? = null

    init {
        startObserving()
        viewModelScope.launch {
            delay(LOADING_DELAY_MILLIS)
            if (content.value == null && !error.value) loadingVisible.value = true
        }
    }

    private fun startObserving() {
        observeJob?.cancel()
        error.value = false
        observeJob =
            viewModelScope.launch {
                try {
                    combine(
                        observeEntries(),
                        observeBooks(),
                        observeFailures(),
                        observeLinkSupported(),
                    ) { entries, books, failures, linkSupported ->
                        ToReadContent(entries, books, failures, linkSupported)
                    }.collect { newContent ->
                        content.value = newContent
                        error.value = false
                    }
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    error.value = true
                }
            }
    }

    private fun toEntries(current: ToReadContent): List<ToReadEntry> {
        val books = current.books.associateBy { it.id }
        return current.entries.map { entry ->
            val linkedId = entry.bookId ?: entry.linkedBookId
            ToReadEntry(entry = entry, book = linkedId?.let { books[it] })
        }
    }

    val state: StateFlow<ToReadUiState> =
        combine(
            content,
            error,
            loadingVisible,
        ) { currentContent, hasError, showLoading ->
            Triple(currentContent, hasError, showLoading)
        }.combine(
            combine(editing, undo, observePendingCount()) { edit, deleted, pending ->
                Triple(edit, deleted, pending)
            },
        ) { (currentContent, hasError, showLoading), (edit, deleted, pending) ->
            val entries = currentContent?.let { toEntries(it) }.orEmpty()
            val shelf = entries.filter { it.entry.isNextUp }
            val rest = entries.filterNot { it.entry.isNextUp }
            ToReadUiState(
                loaded = currentContent != null,
                loading = showLoading && currentContent == null && !hasError,
                error = hasError && currentContent == null,
                nextUp = shelf,
                someday = rest,
                editing = edit,
                undo = deleted,
                pendingCount = pending,
                books = currentContent?.books.orEmpty(),
                failures = currentContent?.failures.orEmpty(),
                linkWritesSupported = currentContent?.linkWritesSupported ?: true,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = ToReadUiState(editing = editing.value),
        )

    fun retry() {
        startObserving()
    }

    fun openAdd() {
        editing.value = ToReadEditState()
    }

    fun openEdit(id: String) {
        val entry = content.value?.entries?.firstOrNull { it.id == id } ?: return
        val linkedId = entry.bookId ?: entry.linkedBookId
        val bookTitle =
            content.value
                ?.books
                ?.firstOrNull { it.id == linkedId }
                ?.title
        editing.value =
            ToReadEditState(
                id = entry.id,
                title = entry.title,
                author = entry.author.orEmpty(),
                notes = entry.notes.orEmpty(),
                recommendedBy = entry.recommendedBy.orEmpty(),
                isbn = entry.isbn.orEmpty(),
                nextUp = entry.isNextUp,
                bookId = linkedId,
                bookTitle = bookTitle,
            )
    }

    fun cancelEdit() {
        editing.value = null
    }

    fun updateEditTitle(value: String) {
        val current = editing.value ?: return
        editing.value = current.copy(title = value, missingTitle = false, failed = false)
    }

    fun updateEditAuthor(value: String) {
        val current = editing.value ?: return
        editing.value = current.copy(author = value)
    }

    fun updateEditNotes(value: String) {
        val current = editing.value ?: return
        editing.value = current.copy(notes = value)
    }

    fun updateEditRecommendedBy(value: String) {
        val current = editing.value ?: return
        editing.value = current.copy(recommendedBy = value)
    }

    fun updateEditIsbn(value: String) {
        val current = editing.value ?: return
        editing.value = current.copy(isbn = value)
    }

    fun updateEditNextUp(value: Boolean) {
        val current = editing.value ?: return
        editing.value = current.copy(nextUp = value)
    }

    fun selectEditBook(book: BookSummary?) {
        val current = editing.value ?: return
        if (book == null && current.id != null && current.bookId != null) {
            unlink(current.id)
            return
        }
        editing.value = current.copy(bookId = book?.id, bookTitle = book?.title)
    }

    fun unlink(id: String) {
        viewModelScope.launch {
            val result =
                try {
                    unlinkEntry(id)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    null
                }
            if (result !is LibraryWriteResult.Queued) return@launch
            val current = editing.value
            if (current?.id == id) {
                editing.value = current.copy(bookId = null, bookTitle = null)
            }
            onLocalChange()
        }
    }

    fun dismissFailure(entityId: String) {
        viewModelScope.launch {
            try {
                clearFailure(entityId)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                // The notice stays if the local store cannot clear it.
            }
        }
    }

    fun saveEdit() {
        val current = editing.value ?: return
        if (current.saving) return
        if (current.title.isBlank()) {
            editing.value = current.copy(missingTitle = true)
            return
        }
        editing.value = current.copy(saving = true, failed = false, missingTitle = false)
        viewModelScope.launch {
            val result =
                try {
                    saveEntry(
                        ReadingListDraft(
                            id = current.id,
                            title = current.title,
                            author = current.author.orNullIfBlank(),
                            isbn = current.isbn.orNullIfBlank(),
                            notes = current.notes.orNullIfBlank(),
                            recommendedBy = current.recommendedBy.orNullIfBlank(),
                            bookId = current.bookId,
                            isNextUp = current.nextUp,
                        ),
                    )
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (failure: Throwable) {
                    Result.failure(failure)
                }
            val latest = editing.value ?: return@launch
            if (latest.id != current.id) return@launch
            if (result.isSuccess) {
                editing.value = null
                onLocalChange()
            } else {
                editing.value = latest.copy(saving = false, failed = true)
            }
        }
    }

    fun linkSuggested(
        entryId: String,
        bookId: String,
    ) {
        val entry = content.value?.entries?.firstOrNull { it.id == entryId } ?: return
        viewModelScope.launch {
            val result =
                try {
                    saveEntry(entry.toDraft(bookId = bookId))
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (failure: Throwable) {
                    Result.failure(failure)
                }
            if (result.isSuccess) onLocalChange()
        }
    }

    fun dismissSuggestion(
        entryId: String,
        bookId: String,
    ) {
        viewModelScope.launch {
            runLocal { dismissSuggestedBook(entryId, bookId) }
        }
    }

    fun toggleNextUp(
        id: String,
        nextUp: Boolean,
    ) {
        viewModelScope.launch {
            val changed = runLocal { setNextUp(id, nextUp) }
            if (changed) onLocalChange()
        }
    }

    fun moveUp(id: String) {
        viewModelScope.launch {
            val changed = runLocal { moveNextUp(id, true) }
            if (changed) onLocalChange()
        }
    }

    fun moveDown(id: String) {
        viewModelScope.launch {
            val changed = runLocal { moveNextUp(id, false) }
            if (changed) onLocalChange()
        }
    }

    fun delete(id: String) {
        viewModelScope.launch {
            val deleted = runLocal { deleteEntry(id) }
            if (!deleted) return@launch
            if (editing.value?.id == id) editing.value = null
            undo.value = ToReadUndo(id)
            onLocalChange()
            undoTimer?.cancel()
            undoTimer =
                viewModelScope.launch {
                    delay(UNDO_MILLIS)
                    if (undo.value?.id == id) undo.value = null
                }
        }
    }

    fun undoDelete() {
        val deleted = undo.value ?: return
        if (deleted.restoreFailed) return
        undoTimer?.cancel()
        viewModelScope.launch {
            val restored = runLocal { restoreEntry(deleted.id) }
            if (restored) {
                if (undo.value?.id == deleted.id) undo.value = null
                onLocalChange()
            } else if (undo.value?.id == deleted.id) {
                undo.value = ToReadUndo(deleted.id, restoreFailed = true)
                undoTimer =
                    viewModelScope.launch {
                        delay(UNDO_MILLIS)
                        if (undo.value?.id == deleted.id) undo.value = null
                    }
            }
        }
    }

    private suspend fun runLocal(block: suspend () -> Boolean): Boolean =
        try {
            block()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Throwable) {
            false
        }

    private fun String.orNullIfBlank(): String? = trim().takeIf { it.isNotEmpty() }

    private fun ReadingListEntry.toDraft(bookId: String? = this.bookId): ReadingListDraft =
        ReadingListDraft(
            id = id,
            title = title,
            author = author,
            isbn = isbn,
            notes = notes,
            recommendedBy = recommendedBy,
            publishedDate = publishedDate,
            bookId = bookId,
            isNextUp = isNextUp,
        )

    companion object {
        const val LOADING_DELAY_MILLIS = 300L
        const val UNDO_MILLIS = 6_000L
    }
}
