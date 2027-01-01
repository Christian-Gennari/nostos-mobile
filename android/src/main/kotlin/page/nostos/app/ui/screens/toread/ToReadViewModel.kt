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
import page.nostos.app.data.IsbnMetadata
import page.nostos.shared.repository.BookSummary
import page.nostos.shared.repository.LibraryWriteFailure
import page.nostos.shared.repository.LibraryWriteResult
import page.nostos.shared.repository.ReadingListDraft
import page.nostos.shared.repository.ReadingListEntry
import page.nostos.shared.repository.ReadingStatus
import page.nostos.shared.util.isbnFromBarcode
import page.nostos.shared.util.normalizeIsbn

/** One entry with its linked library book when this phone knows it. */
data class ToReadEntry(
    val entry: ReadingListEntry,
    val book: BookSummary?,
    val isFinished: Boolean = false,
)

/** The quiet message shown under the ISBN field after a lookup. */
enum class ToReadIsbnMessage {
    NotFound,
    Unavailable,
    InvalidIsbn,
}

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
    val lookupBusy: Boolean = false,
    /** What the last lookup filled in; a later lookup may replace it, but never typed words. */
    val lookedUpTitle: String? = null,
    val lookedUpAuthor: String? = null,
    val lookupMessage: ToReadIsbnMessage? = null,
    val scannerOpen: Boolean = false,
)

/** One library book offered when the reader says they got a book. */
data class ToReadAcquireChoice(
    val id: String,
    val title: String,
    val author: String? = null,
    val coverVersion: String? = null,
)

/** The "I got this book" sheet state for one unowned entry. */
data class ToReadAcquireState(
    val entryId: String,
    val title: String,
    val author: String? = null,
    val isbn: String? = null,
    val publishedDate: String? = null,
    val hasReason: Boolean = false,
    val choices: List<ToReadAcquireChoice> = emptyList(),
    val busy: Boolean = false,
    val failed: Boolean = false,
)

/** The "From your library" picker sheet state. */
data class ToReadLibraryPickerState(
    val busy: Boolean = false,
    val failed: Boolean = false,
)

/** Book ids already linked to or suggested for a live entry. */
internal fun List<ReadingListEntry>.listedBookIds(): Set<String> =
    buildSet {
        this@listedBookIds.forEach { entry ->
            entry.bookId?.let(::add)
            entry.linkedBookId?.let(::add)
            entry.visibleSuggestedBooks.forEach { suggestion -> add(suggestion.id) }
        }
    }

/** The deleted entry waiting for an undo. */
data class ToReadUndo(
    val id: String,
    val restoreFailed: Boolean = false,
    val checkedOff: Boolean = false,
)

/** One immutable state for the To read screen. */
data class ToReadUiState(
    val loaded: Boolean = false,
    val loading: Boolean = false,
    val error: Boolean = false,
    val nextUp: List<ToReadEntry> = emptyList(),
    val someday: List<ToReadEntry> = emptyList(),
    val editing: ToReadEditState? = null,
    val acquire: ToReadAcquireState? = null,
    val libraryPicker: ToReadLibraryPickerState? = null,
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
    val editions: List<BookSummary>,
    val finishedBookIds: Set<String>,
    val failures: List<LibraryWriteFailure>,
    val linkWritesSupported: Boolean,
)

private data class ToReadOverlays(
    val editing: ToReadEditState?,
    val acquire: ToReadAcquireState?,
    val libraryPicker: ToReadLibraryPickerState?,
    val undo: ToReadUndo?,
    val pendingCount: Int,
)

class ToReadViewModel(
    private val observeEntries: () -> Flow<List<ReadingListEntry>>,
    private val observeBooks: () -> Flow<List<BookSummary>>,
    /** Every edition, for lookups by book id; [observeBooks] hides all but one edition of a work. */
    private val observeEditions: () -> Flow<List<BookSummary>>,
    private val observePendingCount: () -> Flow<Int>,
    private val saveEntry: suspend (ReadingListDraft) -> Result<String>,
    private val setNextUp: suspend (String, Boolean) -> Boolean,
    private val moveNextUp: suspend (String, Boolean) -> Boolean,
    private val deleteEntry: suspend (String) -> Boolean,
    private val restoreEntry: suspend (String) -> Boolean,
    private val dismissSuggestedBook: suspend (String, String) -> Boolean = { _, _ -> true },
    private val observeFinishedBookIds: () -> Flow<Set<String>> = { flowOf(emptySet()) },
    private val observeFailures: () -> Flow<List<LibraryWriteFailure>> = { flowOf(emptyList()) },
    private val observeLinkSupported: () -> Flow<Boolean> = { flowOf(true) },
    private val unlinkEntry: suspend (String) -> LibraryWriteResult = { LibraryWriteResult.Queued(it) },
    private val markAcquired: suspend (String, String) -> LibraryWriteResult = { entryId, _ -> LibraryWriteResult.Queued(entryId) },
    private val clearFailure: suspend (String) -> Unit = {},
    private val lookupIsbn: suspend (String) -> IsbnMetadata? = { null },
    private val isOnline: () -> Boolean = { true },
    private val onLocalChange: () -> Unit = {},
) : ViewModel() {
    private val content = MutableStateFlow<ToReadContent?>(null)
    private val error = MutableStateFlow(false)
    private val loadingVisible = MutableStateFlow(false)
    private val editing = MutableStateFlow<ToReadEditState?>(null)
    private val acquire = MutableStateFlow<ToReadAcquireState?>(null)
    private val libraryPicker = MutableStateFlow<ToReadLibraryPickerState?>(null)
    private val undo = MutableStateFlow<ToReadUndo?>(null)
    private var observeJob: Job? = null
    private var undoTimer: Job? = null
    private var isbnLookupJob: Job? = null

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
                        combine(observeBooks(), observeEditions(), ::Pair),
                        observeFinishedBookIds(),
                        observeFailures(),
                        observeLinkSupported(),
                    ) { entries, (books, editions), finishedBookIds, failures, linkSupported ->
                        ToReadContent(entries, books, editions, finishedBookIds, failures, linkSupported)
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
        val books = current.editions.associateBy { it.id }
        return current.entries.map { entry ->
            val linkedId = entry.bookId ?: entry.linkedBookId
            val book = linkedId?.let { books[it] }
            val isFinished =
                book?.readingStatus == ReadingStatus.Finished ||
                    (linkedId != null && linkedId in current.finishedBookIds)
            ToReadEntry(entry = entry, book = book, isFinished = isFinished)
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
            combine(editing, acquire, undo, libraryPicker, observePendingCount()) { edit, acquiring, deleted, picker, pending ->
                ToReadOverlays(edit, acquiring, picker, deleted, pending)
            },
        ) { (currentContent, hasError, showLoading), overlays ->
            val entries = currentContent?.let { toEntries(it) }.orEmpty()
            val shelf = entries.filter { it.entry.isNextUp }
            val rest = entries.filterNot { it.entry.isNextUp }
            ToReadUiState(
                loaded = currentContent != null,
                loading = showLoading && currentContent == null && !hasError,
                error = hasError && currentContent == null,
                nextUp = shelf,
                someday = rest,
                editing = overlays.editing,
                acquire = overlays.acquire,
                libraryPicker = overlays.libraryPicker,
                undo = overlays.undo,
                pendingCount = overlays.pendingCount,
                books = currentContent?.books.orEmpty(),
                failures = currentContent?.failures.orEmpty(),
                linkWritesSupported = currentContent?.linkWritesSupported ?: true,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue =
                ToReadUiState(
                    editing = editing.value,
                    acquire = acquire.value,
                    libraryPicker = libraryPicker.value,
                ),
        )

    fun retry() {
        startObserving()
    }

    fun openAdd() {
        isbnLookupJob?.cancel()
        editing.value = ToReadEditState()
    }

    fun openEdit(id: String) {
        val entry = content.value?.entries?.firstOrNull { it.id == id } ?: return
        isbnLookupJob?.cancel()
        val linkedId = entry.bookId ?: entry.linkedBookId
        val bookTitle =
            content.value
                ?.editions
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
        isbnLookupJob?.cancel()
        editing.value = null
    }

    fun updateEditTitle(value: String) {
        val current = editing.value ?: return
        editing.value = current.copy(title = value, missingTitle = false, failed = false, lookupMessage = null)
    }

    fun updateEditAuthor(value: String) {
        val current = editing.value ?: return
        editing.value = current.copy(author = value, lookupMessage = null)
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
        isbnLookupJob?.cancel()
        isbnLookupJob = null
        editing.value = current.copy(isbn = value, lookupBusy = false, lookupMessage = null)
        val isbn = normalizeIsbn(value) ?: return
        startIsbnLookup(isbn)
    }

    fun openEditScanner() {
        val current = editing.value ?: return
        editing.value = current.copy(scannerOpen = true, lookupMessage = null)
    }

    fun closeEditScanner() {
        val current = editing.value ?: return
        editing.value = current.copy(scannerOpen = false)
    }

    fun onEditBarcodeScanned(code: String) {
        val current = editing.value ?: return
        val isbn = isbnFromBarcode(code)
        if (isbn == null) {
            isbnLookupJob?.cancel()
            isbnLookupJob = null
            editing.value =
                current.copy(
                    scannerOpen = false,
                    lookupBusy = false,
                    lookupMessage = ToReadIsbnMessage.InvalidIsbn,
                )
            return
        }
        isbnLookupJob?.cancel()
        isbnLookupJob = null
        editing.value =
            current.copy(
                isbn = isbn,
                scannerOpen = false,
                lookupBusy = false,
                lookupMessage = null,
            )
        startIsbnLookup(isbn)
    }

    private fun startIsbnLookup(isbn: String) {
        val current = editing.value ?: return
        isbnLookupJob?.cancel()
        val entryId = current.id
        editing.value = current.copy(lookupBusy = true, lookupMessage = null)
        isbnLookupJob =
            viewModelScope.launch {
                val result =
                    if (!isOnline()) {
                        Result.failure(IllegalStateException("offline"))
                    } else {
                        try {
                            Result.success(lookupIsbn(isbn))
                        } catch (cancellation: CancellationException) {
                            throw cancellation
                        } catch (failure: Throwable) {
                            Result.failure(failure)
                        }
                    }
                val latest = editing.value ?: return@launch
                if (latest.id != entryId) return@launch
                if (latest.isbn.let(::normalizeIsbn) != isbn) return@launch
                if (result.isFailure) {
                    editing.value = latest.copy(lookupBusy = false, lookupMessage = ToReadIsbnMessage.Unavailable)
                    return@launch
                }
                val metadata = result.getOrNull()
                val title = metadata?.title?.trim()?.takeIf { it.isNotEmpty() }
                if (metadata == null || title == null) {
                    editing.value = latest.copy(lookupBusy = false, lookupMessage = ToReadIsbnMessage.NotFound)
                    return@launch
                }
                val lookedUpAuthor = metadata.author?.trim()?.takeIf { it.isNotEmpty() }
                editing.value =
                    latest.copy(
                        title = if (latest.title.isBlank() || latest.title == latest.lookedUpTitle) title else latest.title,
                        author =
                            if (latest.author.isBlank() || latest.author == latest.lookedUpAuthor) {
                                lookedUpAuthor.orEmpty()
                            } else {
                                latest.author
                            },
                        lookedUpTitle = title,
                        lookedUpAuthor = lookedUpAuthor,
                        lookupBusy = false,
                        lookupMessage = null,
                    )
            }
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
        editing.value =
            current.copy(
                bookId = book?.id,
                bookTitle = book?.title,
                title = if (book != null && current.title.isBlank()) book.title else current.title,
                author = if (book != null && current.author.isBlank()) book.author.orEmpty() else current.author,
                missingTitle = if (book != null && current.title.isBlank()) false else current.missingTitle,
            )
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

    fun openAcquire(id: String) {
        val current = content.value ?: return
        val entry = current.entries.firstOrNull { it.id == id } ?: return
        val linkedId = entry.bookId ?: entry.linkedBookId
        val suggestions = entry.visibleSuggestedBooks
        val preferredIds =
            buildList {
                linkedId?.let { add(it) }
                suggestions.forEach { suggestion -> add(suggestion.id) }
            }.distinct()
        val booksById = current.editions.associateBy { it.id }
        val suggestionsById = suggestions.associateBy { it.id }
        val preferred =
            preferredIds.mapNotNull { bookId ->
                val libraryBook = booksById[bookId]
                val suggestion = suggestionsById[bookId]
                val title = libraryBook?.title ?: suggestion?.title ?: return@mapNotNull null
                ToReadAcquireChoice(
                    id = bookId,
                    title = title,
                    author = libraryBook?.author ?: suggestion?.author,
                    coverVersion = libraryBook?.coverVersion ?: suggestion?.coverVersion,
                )
            }
        // The linked edition stands for its work, so the work is not offered twice.
        val linkedWorkId = linkedId?.let { booksById[it] }?.workId?.takeIf { it.isNotBlank() }
        val others =
            current.books
                .filter { it.id !in preferredIds && (linkedWorkId == null || it.workId != linkedWorkId) }
                .map { book ->
                    ToReadAcquireChoice(
                        id = book.id,
                        title = book.title,
                        author = book.author,
                        coverVersion = book.coverVersion,
                    )
                }
        acquire.value =
            ToReadAcquireState(
                entryId = entry.id,
                title = entry.title,
                author = entry.author,
                isbn = entry.isbn,
                publishedDate = entry.publishedDate,
                hasReason = !entry.notes.isNullOrBlank(),
                choices = preferred + others,
            )
    }

    fun closeAcquire() {
        acquire.value = null
    }

    fun openLibraryPicker() {
        if (libraryPicker.value?.busy == true) return
        libraryPicker.value = ToReadLibraryPickerState()
    }

    fun closeLibraryPicker() {
        val current = libraryPicker.value ?: return
        if (current.busy) return
        libraryPicker.value = null
    }

    fun addFromLibrary(book: BookSummary) {
        val current = libraryPicker.value ?: return
        if (current.busy) return
        val entries = content.value?.entries.orEmpty()
        if (book.id in entries.listedBookIds()) return
        libraryPicker.value = current.copy(busy = true, failed = false)
        viewModelScope.launch {
            val result =
                try {
                    saveEntry(
                        ReadingListDraft(
                            title = book.title,
                            author = book.author,
                            bookId = book.id,
                            isNextUp = false,
                        ),
                    )
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (failure: Throwable) {
                    Result.failure(failure)
                }
            if (result.isSuccess) {
                libraryPicker.value = null
                onLocalChange()
            } else {
                val latest = libraryPicker.value ?: return@launch
                libraryPicker.value = latest.copy(busy = false, failed = true)
            }
        }
    }

    fun acquireWithBook(bookId: String) {
        val current = acquire.value ?: return
        if (current.busy || bookId.isBlank()) return
        acquire.value = current.copy(busy = true, failed = false)
        viewModelScope.launch {
            val result =
                try {
                    markAcquired(current.entryId, bookId)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    null
                }
            val latest = acquire.value ?: return@launch
            if (latest.entryId != current.entryId) return@launch
            if (result is LibraryWriteResult.Queued) {
                acquire.value = null
                onLocalChange()
            } else {
                acquire.value = latest.copy(busy = false, failed = true)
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
                isbnLookupJob?.cancel()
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
        removeEntry(id = id, checkedOff = false)
    }

    fun checkOff(id: String) {
        removeEntry(id = id, checkedOff = true)
    }

    private fun removeEntry(
        id: String,
        checkedOff: Boolean,
    ) {
        viewModelScope.launch {
            val deleted = runLocal { deleteEntry(id) }
            if (!deleted) return@launch
            if (editing.value?.id == id) {
                isbnLookupJob?.cancel()
                editing.value = null
            }
            undo.value = ToReadUndo(id, checkedOff = checkedOff)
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
                undo.value = ToReadUndo(deleted.id, restoreFailed = true, checkedOff = deleted.checkedOff)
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
