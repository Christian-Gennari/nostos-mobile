package page.nostos.app.ui.capture

import android.graphics.Bitmap
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import page.nostos.app.data.BookFileMetadata
import page.nostos.app.data.IsbnMetadata
import page.nostos.app.data.OcrEngine
import page.nostos.app.data.StagedSharedFile
import page.nostos.shared.repository.Book
import page.nostos.shared.repository.BookSummary
import page.nostos.shared.repository.CaptureSources
import page.nostos.shared.repository.OcrLine
import page.nostos.shared.repository.PendingBook
import page.nostos.shared.repository.Topic
import page.nostos.shared.repository.ocrLinesFromText
import page.nostos.shared.repository.selectedQuoteText
import page.nostos.shared.util.isbnFromBarcode
import page.nostos.shared.util.normalizeIsbn

/** The three capture tools on one screen. */
enum class CaptureMode {
    Note,
    Photo,
    Book,
}

/** Why the add-book form cannot save. */
enum class CaptureBookError {
    MissingTitle,
    InvalidIsbn,
    SaveFailed,
    FileFailed,
}

/** What was just saved, for the confirmation notice and share fallback. */
enum class CaptureSavedNotice {
    Note,
    PhotoQuote,
    PageQuote,
    PaperBook,
}

/** A paper book entered by hand or from a scanned ISBN. */
data class PaperBookDraft(
    val title: String,
    val author: String? = null,
    val isbn: String? = null,
    val subtitle: String? = null,
    val publisher: String? = null,
    val publishedDate: String? = null,
    val pageCount: Int? = null,
)

/** One immutable state for the capture screen. */
data class CaptureUiState(
    val mode: CaptureMode = CaptureMode.Note,
    val books: List<BookSummary> = emptyList(),
    val topics: List<Topic> = emptyList(),
    val pendingBooks: List<PendingBook> = emptyList(),
    val savedNotice: CaptureSavedNotice? = null,
    // Quick note
    val noteBookId: String? = null,
    val noteText: String = "",
    val notePage: String = "",
    val noteSaving: Boolean = false,
    val noteError: Boolean = false,
    val noteSaveError: Boolean = false,
    val notePageError: Boolean = false,
    // Photo quote OCR
    val photoBookId: String? = null,
    val photoPage: String = "",
    val photoHasImage: Boolean = false,
    val photoBusy: Boolean = false,
    val photoError: Boolean = false,
    val ocrLines: List<OcrLine> = emptyList(),
    val ocrSelectedWords: Set<Int> = emptySet(),
    val ocrQuoteText: String = "",
    val photoNote: String = "",
    val photoSaving: Boolean = false,
    val photoQuoteMissing: Boolean = false,
    val photoSaveError: Boolean = false,
    val photoPageError: Boolean = false,
    /** Keeping a quote by saying what to keep; null when this phone cannot. */
    val pageCapture: PageCaptureState? = null,
    // Add paper book
    val bookTitle: String = "",
    val bookAuthor: String = "",
    val bookIsbn: String = "",
    val bookLookupBusy: Boolean = false,
    val bookLookupFailed: Boolean = false,
    val bookSaving: Boolean = false,
    val bookError: CaptureBookError? = null,
    val scannerOpen: Boolean = false,
    val bookLookupSubtitle: String? = null,
    val bookLookupPublisher: String? = null,
    val bookLookupPublishedDate: String? = null,
    val bookLookupPageCount: Int? = null,
    /** The form adds one more edition of a book, so it shows nothing else. */
    val forEdition: Boolean = false,
)

/**
 * The library lists one edition of each work. The one the reader came from
 * takes its place, so a paper copy is not hidden behind its ebook.
 */
internal fun List<BookSummary>.withEdition(edition: Book?): List<BookSummary> =
    if (edition == null || any { it.id == edition.id }) {
        this
    } else {
        map { book ->
            if (book.workId == edition.workId) {
                book.copy(id = edition.id, type = edition.type, title = edition.title, author = edition.author)
            } else {
                book
            }
        }.distinctBy { it.id }
    }

class CaptureViewModel(
    observeBooks: () -> Flow<List<BookSummary>>,
    observeTopics: () -> Flow<List<Topic>>,
    observePendingBooks: () -> Flow<List<PendingBook>>,
    private val saveQuickNote: suspend (
        bookId: String?,
        note: String,
        quote: String?,
        pageNumber: Int?,
        captureSource: String,
    ) -> String,
    private val addPaperBook: suspend (PaperBookDraft) -> String,
    private val addSharedFileBook: suspend (PaperBookDraft, StagedSharedFile) -> String? = { _, _ -> null },
    private val isOnline: () -> Boolean,
    private val lookupIsbn: suspend (String) -> IsbnMetadata?,
    private val ocrEngine: OcrEngine,
    private val onLocalChange: () -> Unit,
    private val onBookQueued: (String) -> Unit,
    private val retryPendingBook: (String) -> Unit,
    private val savedState: SavedStateHandle,
    initialText: String? = null,
    initialBookTitle: String? = null,
    initialBookAuthor: String? = null,
    initialBookIsbn: String? = null,
    private val initialBookPublishedDate: String? = null,
    private val acquireEntryId: String? = null,
    private val onAcquireBook: (suspend (String, String) -> Unit)? = null,
    initialBookId: String? = null,
    initialPage: String? = null,
    initialMode: String? = null,
    openScannerOnStart: Boolean = false,
    forEdition: Boolean = false,
    private val pageCapture: PageCaptureController? = null,
) : ViewModel() {
    private val mutableState =
        MutableStateFlow(
            CaptureUiState(
                mode =
                    if (!initialBookTitle.isNullOrBlank() || !initialBookIsbn.isNullOrBlank()) {
                        CaptureMode.Book
                    } else {
                        captureModeFrom(initialMode)
                    },
                noteBookId =
                    initialBookId?.takeIf { it.isNotBlank() }
                        ?: savedState.get<String>(KEY_NOTE_BOOK_ID)?.takeIf { it.isNotBlank() },
                scannerOpen = openScannerOnStart,
                forEdition = forEdition,
                noteText = initialText ?: savedState.get<String>(KEY_NOTE_TEXT).orEmpty(),
                notePage = initialPage?.takeIf { it.isNotBlank() } ?: savedState.get<String>(KEY_NOTE_PAGE).orEmpty(),
                photoBookId = initialBookId?.takeIf { it.isNotBlank() },
                photoPage = initialPage?.takeIf { it.isNotBlank() }.orEmpty(),
                bookTitle = savedState.get<String>(KEY_BOOK_TITLE) ?: initialBookTitle.orEmpty(),
                bookAuthor = savedState.get<String>(KEY_BOOK_AUTHOR) ?: initialBookAuthor.orEmpty(),
                bookIsbn = savedState.get<String>(KEY_BOOK_ISBN) ?: initialBookIsbn.orEmpty(),
            ),
        )
    val state: StateFlow<CaptureUiState> = mutableState.asStateFlow()

    private var pageReading: Deferred<String>? = null
    private var photoPageTyped = false

    init {
        viewModelScope.launch {
            observeBooks().collect { books -> mutableState.update { it.copy(books = books) } }
        }
        viewModelScope.launch {
            observeTopics().collect { topics -> mutableState.update { it.copy(topics = topics) } }
        }
        viewModelScope.launch {
            observePendingBooks().collect { pending -> mutableState.update { it.copy(pendingBooks = pending) } }
        }
        if (pageCapture != null) {
            viewModelScope.launch { pageCapture.state.collect(::onPageCapture) }
        }
    }

    fun setMode(mode: CaptureMode) {
        mutableState.update { it.copy(mode = mode, savedNotice = null, scannerOpen = false) }
    }

    fun dismissSavedNotice() {
        mutableState.update { it.copy(savedNotice = null) }
    }

    // Quick note

    fun updateNoteText(value: String) {
        savedState[KEY_NOTE_TEXT] = value
        mutableState.update {
            it.copy(noteText = value, noteError = false, noteSaveError = false, savedNotice = null)
        }
    }

    fun updateNoteBook(bookId: String?) {
        val cleaned = bookId?.takeIf { id -> id.isNotBlank() }
        if (cleaned == null) {
            savedState.remove<String>(KEY_NOTE_BOOK_ID)
        } else {
            savedState[KEY_NOTE_BOOK_ID] = cleaned
        }
        mutableState.update { it.copy(noteBookId = cleaned) }
    }

    fun updateNotePage(value: String) {
        savedState[KEY_NOTE_PAGE] = value
        mutableState.update {
            it.copy(notePage = value, notePageError = false, noteSaveError = false, savedNotice = null)
        }
    }

    fun saveNote() {
        val current = mutableState.value
        if (current.noteSaving) return
        if (current.noteText.isBlank()) {
            mutableState.update { it.copy(noteError = true, noteSaveError = false) }
            return
        }
        val page = parsePage(current.notePage)
        if (page == INVALID_PAGE) {
            mutableState.update { it.copy(notePageError = true, noteSaveError = false) }
            return
        }
        mutableState.update {
            it.copy(noteSaving = true, noteError = false, noteSaveError = false, notePageError = false)
        }
        viewModelScope.launch {
            val saved =
                try {
                    saveQuickNote(current.noteBookId, current.noteText.trim(), null, page, CaptureSources.QUICK_NOTE)
                    true
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    false
                }
            if (saved) {
                savedState.remove<String>(KEY_NOTE_TEXT)
                savedState.remove<String>(KEY_NOTE_PAGE)
                mutableState.update {
                    it.copy(
                        noteSaving = false,
                        noteText = "",
                        notePage = "",
                        savedNotice = CaptureSavedNotice.Note,
                    )
                }
                onLocalChange()
            } else {
                mutableState.update { it.copy(noteSaving = false, noteSaveError = true) }
            }
        }
    }

    // Photo quote OCR

    fun updatePhotoBook(bookId: String?) {
        mutableState.update { it.copy(photoBookId = bookId?.takeIf { id -> id.isNotBlank() }) }
        pageCapture?.bookChosen()
    }

    fun updatePhotoPage(value: String) {
        photoPageTyped = value.isNotBlank()
        mutableState.update { it.copy(photoPage = value, photoPageError = false) }
    }

    fun updatePhotoNote(value: String) {
        mutableState.update { it.copy(photoNote = value) }
    }

    fun onPhotoFailed() {
        mutableState.update {
            it.copy(photoHasImage = true, photoBusy = false, photoError = true, savedNotice = null)
        }
    }

    fun clearPhoto() {
        pageReading = null
        pageCapture?.clearPhoto()
        mutableState.update {
            it.copy(
                photoHasImage = false,
                photoBusy = false,
                photoError = false,
                ocrLines = emptyList(),
                ocrSelectedWords = emptySet(),
                ocrQuoteText = "",
                photoQuoteMissing = false,
            )
        }
    }

    fun onPhotoBitmap(bitmap: Bitmap) {
        mutableState.update {
            it.copy(
                photoHasImage = true,
                photoBusy = true,
                photoError = false,
                ocrLines = emptyList(),
                ocrSelectedWords = emptySet(),
                ocrQuoteText = "",
                photoQuoteMissing = false,
                savedNotice = null,
            )
        }
        // In the capture's own scope, so a page that is being kept is still read when the screen is left.
        val reading = (pageCapture?.scope ?: viewModelScope).async { readPage(bitmap) }
        pageReading = reading
        pageCapture?.onPhoto(bitmap, reading)
        viewModelScope.launch {
            val lines = ocrLinesFromText(reading.await())
            // Cleared or replaced while it was being read.
            if (pageReading !== reading) return@launch
            if (lines.isEmpty()) {
                mutableState.update { it.copy(photoBusy = false, photoError = true, ocrLines = emptyList()) }
                return@launch
            }
            val allWords = (0 until lines.sumOf { it.words.size }).toSet()
            mutableState.update {
                it.copy(
                    photoBusy = false,
                    photoError = false,
                    ocrLines = lines,
                    ocrSelectedWords = allWords,
                    ocrQuoteText = selectedQuoteText(lines, allWords),
                )
            }
        }
    }

    private suspend fun readPage(bitmap: Bitmap): String =
        try {
            ocrEngine.recognize(bitmap).lines.joinToString("\n")
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Throwable) {
            ""
        }

    // Keeping a quote by saying what to keep

    /** Saves with the book and page on the screen; the capture itself decides what is missing. */
    fun savePageCapture() {
        val current = mutableState.value
        val page = parsePage(current.photoPage)
        if (page == INVALID_PAGE) {
            mutableState.update { it.copy(photoPageError = true) }
            return
        }
        pageCapture?.save(current.photoBookId, page, photoPageTyped)
    }

    /** Marking the words by hand; what was said stays as the note. */
    fun selectByHand() {
        val words =
            mutableState.value.pageCapture
                ?.words
                .orEmpty()
        mutableState.update { if (it.photoNote.isBlank()) it.copy(photoNote = words) else it }
        pageCapture?.chooseByHand()
    }

    private fun onPageCapture(now: PageCaptureState) {
        mutableState.update { before ->
            val settled = now.savedQuote != null && now.check == null
            val wasSettled = before.pageCapture?.let { it.savedQuote != null && it.check == null } == true
            val kept = now.savedQuote != null && before.pageCapture?.savedQuote == null
            (if (kept) before.withoutPhoto() else before).copy(
                pageCapture = now,
                savedNotice = if (settled && !wasSettled) CaptureSavedNotice.PageQuote else before.savedNotice,
            )
        }
        if (now.savedQuote != null && mutableState.value.photoPage.isEmpty()) photoPageTyped = false
    }

    private fun CaptureUiState.withoutPhoto(): CaptureUiState =
        copy(
            photoHasImage = false,
            photoBusy = false,
            photoError = false,
            photoPage = "",
            ocrLines = emptyList(),
            ocrSelectedWords = emptySet(),
            ocrQuoteText = "",
            photoNote = "",
        )

    val pageCaptureActions: PageCaptureActions =
        if (pageCapture == null) {
            PageCaptureActions()
        } else {
            PageCaptureActions(
                onWordsChange = pageCapture::setWords,
                onStartVoice = pageCapture::startVoice,
                onStopVoice = { pageCapture.stopVoice() },
                onCancelVoice = pageCapture::cancelVoice,
                onVoiceDenied = { pageCapture.failVoice(PageCaptureVoiceError.Permission) },
                onSave = ::savePageCapture,
                onSelectByHand = ::selectByHand,
                onAllowPhotos = pageCapture::allowPhotos,
                onQuoteChange = pageCapture::setCheckedQuote,
                onChecked = pageCapture::checked,
            )
        }

    override fun onCleared() {
        pageCapture?.leave()
    }

    fun toggleOcrWord(
        lineIndex: Int,
        wordIndex: Int,
    ) {
        val current = mutableState.value
        val global = globalWordIndex(current.ocrLines, lineIndex, wordIndex) ?: return
        val selected = current.ocrSelectedWords.toMutableSet()
        if (!selected.add(global)) selected.remove(global)
        mutableState.update {
            it.copy(
                ocrSelectedWords = selected,
                ocrQuoteText = selectedQuoteText(it.ocrLines, selected),
                photoQuoteMissing = false,
            )
        }
    }

    fun toggleOcrLine(lineIndex: Int) {
        val current = mutableState.value
        val range = globalWordRange(current.ocrLines, lineIndex) ?: return
        val selected = current.ocrSelectedWords.toMutableSet()
        if (range.all { it in selected }) {
            selected.removeAll(range.toSet())
        } else {
            selected.addAll(range)
        }
        mutableState.update {
            it.copy(
                ocrSelectedWords = selected,
                ocrQuoteText = selectedQuoteText(it.ocrLines, selected),
                photoQuoteMissing = false,
            )
        }
    }

    fun updateOcrQuoteText(value: String) {
        mutableState.update { it.copy(ocrQuoteText = value, photoQuoteMissing = false, photoSaveError = false) }
    }

    fun savePhotoQuote() {
        val current = mutableState.value
        if (current.photoSaving) return
        if (current.ocrQuoteText.isBlank()) {
            mutableState.update { it.copy(photoQuoteMissing = true) }
            return
        }
        val page = parsePage(current.photoPage)
        if (page == INVALID_PAGE) {
            mutableState.update { it.copy(photoPageError = true) }
            return
        }
        mutableState.update {
            it.copy(
                photoSaving = true,
                photoQuoteMissing = false,
                photoSaveError = false,
                photoPageError = false,
            )
        }
        viewModelScope.launch {
            val saved =
                try {
                    saveQuickNote(
                        current.photoBookId,
                        current.photoNote.trim(),
                        current.ocrQuoteText.trim(),
                        page,
                        CaptureSources.PHOTO_QUOTE,
                    )
                    true
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    false
                }
            if (saved) {
                mutableState.update {
                    it.withoutPhoto().copy(photoSaving = false, savedNotice = CaptureSavedNotice.PhotoQuote)
                }
                photoPageTyped = false
                pageCapture?.savedByHand()
                onLocalChange()
            } else {
                mutableState.update { it.copy(photoSaving = false, photoSaveError = true) }
            }
        }
    }

    // Add paper book

    fun updateBookTitle(value: String) {
        savedState[KEY_BOOK_TITLE] = value
        mutableState.update { it.copy(bookTitle = value, bookError = null, savedNotice = null) }
    }

    fun updateBookAuthor(value: String) {
        savedState[KEY_BOOK_AUTHOR] = value
        mutableState.update { it.copy(bookAuthor = value, bookError = null, savedNotice = null) }
    }

    fun updateBookIsbn(value: String) {
        savedState[KEY_BOOK_ISBN] = value
        mutableState.update { it.copy(bookIsbn = value, bookError = null, savedNotice = null) }
    }

    fun openScanner() {
        mutableState.update { it.copy(scannerOpen = true, bookError = null) }
    }

    fun closeScanner() {
        mutableState.update { it.copy(scannerOpen = false) }
    }

    fun onBarcodeScanned(code: String) {
        val isbn = isbnFromBarcode(code)
        if (isbn == null) {
            mutableState.update { it.copy(scannerOpen = false, bookError = CaptureBookError.InvalidIsbn) }
            return
        }
        savedState[KEY_BOOK_ISBN] = isbn
        mutableState.update {
            it.copy(scannerOpen = false, bookIsbn = isbn, bookError = null, bookLookupFailed = false)
        }
        lookupBookIsbn()
    }

    fun lookupBookIsbn() {
        val current = mutableState.value
        if (current.bookLookupBusy) return
        val isbn = normalizeIsbn(current.bookIsbn)
        if (isbn == null) {
            mutableState.update { it.copy(bookError = CaptureBookError.InvalidIsbn) }
            return
        }
        if (!isOnline()) {
            mutableState.update { it.copy(bookLookupFailed = true) }
            return
        }
        mutableState.update { it.copy(bookLookupBusy = true, bookLookupFailed = false, bookError = null) }
        viewModelScope.launch {
            val metadata =
                try {
                    lookupIsbn(isbn)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    null
                }
            val latest = mutableState.value
            if (metadata == null || metadata.title.isNullOrBlank()) {
                mutableState.update { it.copy(bookLookupBusy = false, bookLookupFailed = true) }
                return@launch
            }
            val title = metadata.title.orEmpty()
            val author = metadata.author ?: latest.bookAuthor
            savedState[KEY_BOOK_TITLE] = title
            savedState[KEY_BOOK_AUTHOR] = author
            mutableState.update {
                it.copy(
                    bookLookupBusy = false,
                    bookLookupFailed = false,
                    bookTitle = title,
                    bookAuthor = author,
                    bookLookupSubtitle = metadata.subtitle,
                    bookLookupPublisher = metadata.publisher,
                    bookLookupPublishedDate = metadata.publishedDate,
                    bookLookupPageCount = metadata.pageCount,
                )
            }
        }
    }

    fun saveBook() {
        val current = mutableState.value
        if (current.bookSaving) return
        if (current.bookTitle.isBlank()) {
            mutableState.update { it.copy(bookError = CaptureBookError.MissingTitle) }
            return
        }
        val rawIsbn = current.bookIsbn.trim().takeIf { it.isNotEmpty() }
        val isbn = rawIsbn?.let(::normalizeIsbn)
        if (rawIsbn != null && isbn == null) {
            mutableState.update { it.copy(bookError = CaptureBookError.InvalidIsbn) }
            return
        }
        mutableState.update { it.copy(bookSaving = true, bookError = null) }
        viewModelScope.launch {
            val localId =
                try {
                    addPaperBook(
                        PaperBookDraft(
                            title = current.bookTitle.trim(),
                            author = current.bookAuthor.trim().takeIf { it.isNotEmpty() },
                            isbn = isbn,
                            subtitle = current.bookLookupSubtitle,
                            publisher = current.bookLookupPublisher,
                            publishedDate = current.bookLookupPublishedDate ?: initialBookPublishedDate,
                            pageCount = current.bookLookupPageCount,
                        ),
                    )
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    null
                }
            if (localId == null) {
                mutableState.update { it.copy(bookSaving = false, bookError = CaptureBookError.SaveFailed) }
                return@launch
            }
            finishBookSave(localId)
        }
    }

    fun saveSharedFile(
        staged: StagedSharedFile,
        metadata: BookFileMetadata,
    ) {
        val current = mutableState.value
        if (current.bookSaving) return
        val title =
            current.bookTitle
                .trim()
                .ifEmpty { metadata.title?.trim().orEmpty() }
                .ifEmpty { staged.fileName.substringBeforeLast('.').trim() }
        if (title.isEmpty()) {
            mutableState.update { it.copy(scannerOpen = false, bookError = CaptureBookError.MissingTitle) }
            return
        }
        val rawIsbn = current.bookIsbn.trim().takeIf { it.isNotEmpty() }
        val isbn = rawIsbn?.let(::normalizeIsbn)
        if (rawIsbn != null && isbn == null) {
            mutableState.update { it.copy(scannerOpen = false, bookError = CaptureBookError.InvalidIsbn) }
            return
        }
        val author =
            current.bookAuthor
                .trim()
                .ifEmpty { metadata.author?.trim().orEmpty() }
                .takeIf { it.isNotEmpty() }
        mutableState.update { it.copy(bookSaving = true, bookError = null, scannerOpen = false) }
        viewModelScope.launch {
            val localId =
                try {
                    addSharedFileBook(
                        PaperBookDraft(
                            title = title,
                            author = author,
                            isbn = isbn,
                            subtitle = current.bookLookupSubtitle,
                            publisher = current.bookLookupPublisher,
                            publishedDate = current.bookLookupPublishedDate ?: initialBookPublishedDate,
                            pageCount = current.bookLookupPageCount,
                        ),
                        staged,
                    )
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    null
                }
            if (localId.isNullOrBlank()) {
                mutableState.update { it.copy(bookSaving = false, bookError = CaptureBookError.SaveFailed) }
                return@launch
            }
            finishBookSave(localId)
        }
    }

    fun showBookFileFailed() {
        mutableState.update { it.copy(bookError = CaptureBookError.FileFailed) }
    }

    private suspend fun finishBookSave(localId: String) {
        if (acquireEntryId != null) {
            try {
                onAcquireBook?.invoke(acquireEntryId, localId)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                // The book is saved; the entry can still be acquired later.
            }
        }
        savedState.remove<String>(KEY_BOOK_TITLE)
        savedState.remove<String>(KEY_BOOK_AUTHOR)
        savedState.remove<String>(KEY_BOOK_ISBN)
        mutableState.update {
            it.copy(
                bookSaving = false,
                bookTitle = "",
                bookAuthor = "",
                bookIsbn = "",
                bookLookupFailed = false,
                bookLookupSubtitle = null,
                bookLookupPublisher = null,
                bookLookupPublishedDate = null,
                bookLookupPageCount = null,
                savedNotice = CaptureSavedNotice.PaperBook,
            )
        }
        onBookQueued(localId)
    }

    fun retryPending(localId: String) {
        retryPendingBook(localId)
    }

    companion object {
        private fun captureModeFrom(value: String?): CaptureMode =
            when (value?.trim()?.lowercase()) {
                "photo", "photo_quote" -> CaptureMode.Photo
                "book" -> CaptureMode.Book
                else -> CaptureMode.Note
            }

        private const val KEY_NOTE_TEXT = "capture_note_text"
        private const val KEY_NOTE_BOOK_ID = "capture_note_book_id"
        private const val KEY_NOTE_PAGE = "capture_note_page"
        private const val KEY_BOOK_TITLE = "capture_book_title"
        private const val KEY_BOOK_AUTHOR = "capture_book_author"
        private const val KEY_BOOK_ISBN = "capture_book_isbn"
        private const val INVALID_PAGE = -1

        private fun parsePage(text: String): Int? {
            val trimmed = text.trim()
            if (trimmed.isEmpty()) return null
            val value = trimmed.toIntOrNull() ?: return INVALID_PAGE
            return if (value > 0) value else INVALID_PAGE
        }

        internal fun globalWordIndex(
            lines: List<OcrLine>,
            lineIndex: Int,
            wordIndex: Int,
        ): Int? {
            val line = lines.getOrNull(lineIndex) ?: return null
            if (wordIndex !in line.words.indices) return null
            var offset = 0
            for (index in 0 until lineIndex) offset += lines[index].words.size
            return offset + wordIndex
        }

        internal fun globalWordRange(
            lines: List<OcrLine>,
            lineIndex: Int,
        ): IntRange? {
            val line = lines.getOrNull(lineIndex) ?: return null
            if (line.words.isEmpty()) return null
            var offset = 0
            for (index in 0 until lineIndex) offset += lines[index].words.size
            return offset until offset + line.words.size
        }
    }
}
