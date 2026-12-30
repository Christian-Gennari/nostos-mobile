package page.nostos.app.ui.screens.book

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import page.nostos.app.data.IsbnMetadata
import page.nostos.app.data.StagedBookFile
import page.nostos.app.ui.reader.ReaderLauncher
import page.nostos.app.ui.screens.notes.DeletedNote
import page.nostos.app.ui.screens.notes.NoteEditState
import page.nostos.app.ui.screens.notes.NotesUiState
import page.nostos.app.ui.screens.notes.NotesViewModel
import page.nostos.app.ui.util.simpleHtmlToText
import page.nostos.app.ui.util.topicIdsByName
import page.nostos.shared.protocol.NostosError
import page.nostos.shared.repository.Annotation
import page.nostos.shared.repository.BookDetail
import page.nostos.shared.repository.BookPatch
import page.nostos.shared.repository.BookSummary
import page.nostos.shared.repository.BookType
import page.nostos.shared.repository.Collection
import page.nostos.shared.repository.EditionSuggestionsResult
import page.nostos.shared.repository.LibraryWriteFailure
import page.nostos.shared.repository.LibraryWriteResult
import page.nostos.shared.repository.LocalFileFailureReasons
import page.nostos.shared.repository.LocalFileInfo
import page.nostos.shared.repository.LocalFileState
import page.nostos.shared.repository.PendingBook
import page.nostos.shared.repository.PendingBookState
import page.nostos.shared.repository.ReadingStatus
import page.nostos.shared.repository.ServerFeatures
import page.nostos.shared.repository.Topic
import page.nostos.shared.repository.clampPaperPage
import page.nostos.shared.repository.readPaperPage
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** The primary action on a book page. */
enum class BookPrimaryAction {
    Download,
    Read,
    Listen,
    None,
}

/** A plain reason for a failed book download, shown with a retry. */
enum class DownloadFailure {
    Interrupted,
    Offline,
    Server,
    Storage,
    NoSpace,
    Other,
}

/** One immutable state for the book page. */
data class BookUiState(
    val loaded: Boolean = false,
    val loading: Boolean = false,
    val error: Boolean = false,
    val missing: Boolean = false,
    val detail: BookDetail? = null,
    /** The notes of every edition of this book, oldest first. */
    val annotations: List<Annotation> = emptyList(),
    /** The edition the notes are filtered to, or null for all of them. */
    val chosenNoteEditionId: String? = null,
    val topicNames: Map<String, String> = emptyMap(),
    val topicIdsByName: Map<String, String> = emptyMap(),
    val description: String = "",
    val highlightId: String? = null,
    val primaryAction: BookPrimaryAction = BookPrimaryAction.None,
    val downloading: Boolean = false,
    val downloadPercent: Int? = null,
    val downloadFailure: DownloadFailure? = null,
    val paused: Boolean = false,
    val waitingForWifi: Boolean = false,
    val downloaded: Boolean = false,
    val downloadedBytes: Long? = null,
    val readNotice: Boolean = false,
    val features: Set<String> = allBookFeatures(),
    val failures: List<LibraryWriteFailure> = emptyList(),
    val collections: List<Collection> = emptyList(),
    val libraryBooks: List<BookSummary> = emptyList(),
    val fileUpload: PendingBook? = null,
    /** Unfinished uploads of this book's editions, by edition id. */
    val editionUploads: Map<String, PendingBook> = emptyMap(),
    /** The id this book got on the server, once a book added on this phone exists there. */
    val serverBookId: String? = null,
    val addEditionOpen: Boolean = false,
    val addingEdition: Boolean = false,
    val pendingReset: Boolean = false,
    val finishPrompt: FinishEditionsPrompt? = null,
    val reviewEditor: ReviewEditorState? = null,
    val edit: BookEditUi? = null,
    val editions: BookEditionsUi? = null,
    val deleteConfirm: Boolean = false,
    val coverRemoveConfirm: Boolean = false,
    val replaceFileConfirm: Boolean = false,
    val localError: BookLocalError? = null,
    val deleted: Boolean = false,
    val noteEditing: NoteEditState? = null,
    val noteUndo: DeletedNote? = null,
) {
    val supportsBookEdit: Boolean get() = ServerFeatures.BOOK_EDIT in features
    val supportsBookDelete: Boolean get() = ServerFeatures.BOOK_DELETE in features
    val supportsCoverWrite: Boolean get() = ServerFeatures.COVER_WRITE in features
    val supportsCollectionsWrite: Boolean get() = ServerFeatures.COLLECTIONS_WRITE in features
    val supportsEditionsWrite: Boolean get() = ServerFeatures.EDITIONS_WRITE in features
    val supportsAddEdition: Boolean get() = ServerFeatures.ADD_EDITION in features

    /** The first upload carries the book's own file, so no second one is offered next to it. */
    val canChooseFile: Boolean
        get() {
            val upload = fileUpload?.takeIf { it.isActive } ?: return true
            return upload.state == PendingBookState.Failed && upload.serverBookId != null
        }
    val paperPage: Int? get() = readPaperPage(detail?.book?.location)
    val paperPageCount: Int? get() = detail?.book?.pageCount?.takeIf { it > 0 }

    /** The editions that have notes; empty when there is nothing to filter by. */
    val noteEditions: List<NoteEdition> by lazy { noteEditionsOf(detail, annotations) }

    /** The filter in effect: a chosen edition with no notes left falls back to all. */
    val noteEditionId: String? by lazy {
        chosenNoteEditionId?.takeIf { chosen -> noteEditions.any { it.id == chosen } }
    }

    /** The notes the page shows and counts. */
    val visibleAnnotations: List<Annotation> by lazy {
        noteEditionId?.let { id -> annotations.filter { it.bookId == id } } ?: annotations
    }
}

private data class LocalUi(
    val pendingReset: Boolean = false,
    val finishPrompt: FinishEditionsPrompt? = null,
    val reviewEditor: ReviewEditorState? = null,
    val edit: BookEditUi? = null,
    val editions: BookEditionsUi? = null,
    val addEditionOpen: Boolean = false,
    val addingEdition: Boolean = false,
    val deleteConfirm: Boolean = false,
    val coverRemoveConfirm: Boolean = false,
    val replaceFileConfirm: Boolean = false,
    val localError: BookLocalError? = null,
    val deleted: Boolean = false,
    val chosenNoteEditionId: String? = null,
)

class BookViewModel(
    private val bookId: String,
    private val highlightId: String?,
    private val observeBookDetail: (String) -> Flow<BookDetail?>,
    private val observeAnnotations: (String) -> Flow<List<Annotation>>,
    private val observeTopics: () -> Flow<List<Topic>>,
    private val onRead: () -> Unit = {},
    private val onDownload: () -> Unit = {},
    private val onPauseDownload: () -> Unit = {},
    private val onResumeDownload: () -> Unit = {},
    private val onCancelDownload: () -> Unit = {},
    private val onRemoveDownload: () -> Unit = {},
    private val onDownloadOnMobileData: () -> Unit = {},
    private val actions: BookPageActions = BookPageActions(),
    private val observeCollections: () -> Flow<List<Collection>> = { flowOf(emptyList()) },
    private val observeFailures: (String) -> Flow<List<LibraryWriteFailure>> = { flowOf(emptyList()) },
    private val observeFeatures: () -> Flow<Set<String>> = { flowOf(emptySet()) },
    private val observeLibrary: () -> Flow<List<BookSummary>> = { flowOf(emptyList()) },
    private val notesEditor: NotesViewModel? = null,
    private val today: () -> LocalDate = { LocalDate.now() },
) : ViewModel() {
    private data class Content(
        val detail: BookDetail?,
        val annotations: List<Annotation>,
        val topics: List<Topic>,
    )

    private data class Inputs(
        val features: Set<String>,
        val failures: List<LibraryWriteFailure>,
        val collections: List<Collection>,
        val libraryBooks: List<BookSummary>,
    )

    private data class Extras(
        val fileUpload: PendingBook?,
        val comments: NotesUiState,
        val serverBookId: String? = null,
        val uploads: Map<String, PendingBook> = emptyMap(),
    )

    private data class Base(
        val content: Content?,
        val hasError: Boolean,
        val showLoading: Boolean,
        val notice: Boolean,
        val ui: LocalUi,
    )

    private val content = MutableStateFlow<Content?>(null)
    private val inputs =
        MutableStateFlow(Inputs(emptySet(), emptyList(), emptyList(), emptyList()))
    private val extras = MutableStateFlow(Extras(null, NotesUiState()))
    private val error = MutableStateFlow(false)
    private val loadingVisible = MutableStateFlow(false)
    private val readNotice = MutableStateFlow(false)
    private val local = MutableStateFlow(LocalUi())

    // Before init: on an immediate dispatcher the observers write here at once.
    private val stateValue = MutableStateFlow(BookUiState(highlightId = highlightId))

    val state: StateFlow<BookUiState> = stateValue.asStateFlow()

    private val observeJobs = mutableListOf<Job>()
    private var paperFinishPromptedBookId: String? = null

    init {
        startObserving()
        viewModelScope.launch {
            delay(LOADING_DELAY_MILLIS)
            if (content.value == null && !error.value) loadingVisible.value = true
        }
    }

    private fun startObserving() {
        observeJobs.forEach { it.cancel() }
        observeJobs.clear()
        error.value = false
        observeJobs +=
            viewModelScope.launch {
                combine(
                    observeBookDetail(bookId),
                    observeAnnotations(bookId),
                    observeTopics(),
                ) { detail, annotations, topics -> Content(detail, annotations, topics) }
                    .catch { failure ->
                        if (failure is CancellationException) throw failure
                        error.value = true
                    }.collect { newContent ->
                        content.value = newContent
                        error.value = false
                    }
            }
        observeJobs +=
            viewModelScope.launch {
                combine(
                    observeFeatures(),
                    observeFailures(bookId),
                    observeCollections(),
                    observeLibrary(),
                ) { features, failures, collections, library -> Inputs(features, failures, collections, library) }
                    .catch { failure ->
                        if (failure is CancellationException) throw failure
                        error.value = true
                    }.collect { inputs.value = it }
            }
        observeJobs +=
            viewModelScope.launch {
                combine(
                    actions.observeFileUpload(bookId),
                    notesEditor?.state ?: flowOf(NotesUiState()),
                    actions.observeServerBookId(bookId),
                    actions.observeUploads(),
                ) { upload, comments, serverBookId, uploads -> Extras(upload, comments, serverBookId, uploads) }
                    .catch { failure ->
                        if (failure is CancellationException) throw failure
                        error.value = true
                    }.collect { extras.value = it }
            }
        observeJobs +=
            viewModelScope.launch {
                val baseFlow =
                    combine(
                        content,
                        error,
                        loadingVisible,
                        readNotice,
                        local,
                    ) { currentContent, hasError, showLoading, notice, ui ->
                        Base(currentContent, hasError, showLoading, notice, ui)
                    }
                combine(baseFlow, inputs, extras) { base, currentInputs, currentExtras ->
                    withExtras(baseState(base), currentInputs, currentExtras)
                }.collect { stateValue.value = it }
            }
    }

    private fun baseState(base: Base): BookUiState {
        val detail = base.content?.detail
        val book = detail?.book
        val current = base.content
        return BookUiState(
            loaded = current != null,
            loading = base.showLoading && current == null && !base.hasError,
            error = base.hasError && current == null,
            missing = current != null && detail == null,
            detail = detail,
            annotations = current?.annotations.orEmpty(),
            topicNames = current?.topics.orEmpty().associate { topic -> topic.id to topic.name },
            topicIdsByName = topicIdsByName(current?.topics.orEmpty()),
            description = simpleHtmlToText(book?.description),
            highlightId = highlightId,
            primaryAction = primaryAction(detail, detail?.localFile),
            downloading =
                detail?.localFile?.state == LocalFileState.Running ||
                    detail?.localFile?.state == LocalFileState.Queued,
            downloadPercent = downloadPercent(detail?.localFile),
            downloadFailure =
                detail
                    ?.localFile
                    ?.takeIf {
                        it.state == LocalFileState.Failed ||
                            (it.state == LocalFileState.Done && it.needsRefresh && !it.failureReason.isNullOrBlank())
                    }?.let { downloadFailure(it.failureReason) },
            paused = detail?.localFile?.state == LocalFileState.Paused,
            waitingForWifi = detail?.localFile?.state == LocalFileState.WaitingWifi,
            downloaded = detail?.localFile?.state == LocalFileState.Done,
            downloadedBytes =
                detail
                    ?.localFile
                    ?.takeIf { it.state == LocalFileState.Done }
                    ?.bytes,
            readNotice = base.notice,
            pendingReset = base.ui.pendingReset,
            finishPrompt = base.ui.finishPrompt,
            reviewEditor = base.ui.reviewEditor,
            edit = base.ui.edit,
            editions = base.ui.editions,
            addEditionOpen = base.ui.addEditionOpen,
            addingEdition = base.ui.addingEdition,
            deleteConfirm = base.ui.deleteConfirm,
            coverRemoveConfirm = base.ui.coverRemoveConfirm,
            replaceFileConfirm = base.ui.replaceFileConfirm,
            localError = base.ui.localError,
            deleted = base.ui.deleted,
            chosenNoteEditionId = base.ui.chosenNoteEditionId,
        )
    }

    private fun withExtras(
        state: BookUiState,
        inputs: Inputs,
        extras: Extras,
    ): BookUiState =
        state.copy(
            features = inputs.features,
            failures = inputs.failures,
            collections = inputs.collections,
            libraryBooks = inputs.libraryBooks,
            fileUpload = extras.fileUpload,
            serverBookId = extras.serverBookId,
            // The page is about to move to the server's id; the old one is not a missing book.
            missing = state.missing && extras.serverBookId == null,
            editionUploads =
                extras.uploads.filterKeys { id -> state.detail?.editions?.any { it.id == id } == true },
            noteEditing = extras.comments.editing,
            noteUndo = extras.comments.undo,
        )

    private fun primaryAction(
        detail: BookDetail?,
        localFile: LocalFileInfo?,
    ): BookPrimaryAction {
        val book = detail?.book ?: return BookPrimaryAction.None
        return when {
            book.type == BookType.Audiobook -> {
                if (book.isListenable) BookPrimaryAction.Listen else BookPrimaryAction.None
            }

            localFile?.state == LocalFileState.Done -> {
                BookPrimaryAction.Read
            }

            book.hasFile -> {
                BookPrimaryAction.Download
            }

            else -> {
                BookPrimaryAction.None
            }
        }
    }

    private fun downloadPercent(localFile: LocalFileInfo?): Int? {
        if (localFile == null) return null
        if (localFile.state != LocalFileState.Running && localFile.state != LocalFileState.Paused) return null
        val total = localFile.totalBytes ?: return null
        if (total <= 0) return null
        return ((localFile.bytes * 100L) / total).toInt().coerceIn(0, 100)
    }

    private fun downloadFailure(reason: String?): DownloadFailure =
        when (reason) {
            LocalFileFailureReasons.INTERRUPTED -> DownloadFailure.Interrupted
            LocalFileFailureReasons.OFFLINE -> DownloadFailure.Offline
            LocalFileFailureReasons.SERVER -> DownloadFailure.Server
            LocalFileFailureReasons.STORAGE -> DownloadFailure.Storage
            LocalFileFailureReasons.NO_SPACE -> DownloadFailure.NoSpace
            else -> DownloadFailure.Other
        }

    private fun currentDetail(): BookDetail? = content.value?.detail

    private fun currentBook(): page.nostos.shared.repository.Book? = currentDetail()?.book

    private fun unfinishedOtherEditions(): List<BookSummary> {
        val detail = currentDetail() ?: return emptyList()
        val book = detail.book
        return detail.editions.filter { edition ->
            edition.id != book.id &&
                edition.finishedAtMillis == null &&
                edition.readingStatus != ReadingStatus.Finished
        }
    }

    // --- Reading status ---

    fun requestReadingStatus(status: ReadingStatus) {
        val book = currentBook() ?: return
        if (book.readingStatus == status) return
        when (status) {
            ReadingStatus.Unread -> {
                local.update { it.copy(pendingReset = true) }
            }

            ReadingStatus.Reading -> {
                viewModelScope.launch { actions.setReadingStatus(listOf(book.id), ReadingStatus.Reading) }
            }

            ReadingStatus.Finished -> {
                val others = unfinishedOtherEditions()
                if (others.isEmpty()) {
                    viewModelScope.launch { actions.setReadingStatus(listOf(book.id), ReadingStatus.Finished) }
                } else {
                    local.update {
                        it.copy(
                            finishPrompt =
                                FinishEditionsPrompt(
                                    bookId = book.id,
                                    targetIds = (listOf(book.id) + others.map { edition -> edition.id }).distinct(),
                                    otherEditions = others,
                                ),
                        )
                    }
                }
            }
        }
    }

    fun dismissResetConfirm() {
        local.update { it.copy(pendingReset = false) }
    }

    fun confirmResetProgress() {
        val detail = currentDetail() ?: return
        val ids = (listOf(detail.book.id) + detail.editions.map { it.id }).distinct()
        local.update { it.copy(pendingReset = false) }
        viewModelScope.launch { actions.setReadingStatus(ids, ReadingStatus.Unread) }
    }

    fun confirmFinishAllEditions() {
        val prompt = local.value.finishPrompt ?: return
        local.update { it.copy(finishPrompt = null) }
        viewModelScope.launch { actions.setReadingStatus(prompt.targetIds, ReadingStatus.Finished) }
    }

    fun chooseFinishOnlyThisEdition() {
        val prompt = local.value.finishPrompt ?: return
        local.update { it.copy(finishPrompt = null) }
        if (!prompt.fromPaperPage) {
            viewModelScope.launch { actions.setReadingStatus(listOf(prompt.bookId), ReadingStatus.Finished) }
        }
    }

    fun cancelFinishPrompt() {
        local.update { it.copy(finishPrompt = null) }
    }

    // --- Finished date ---

    fun setFinishedDate(
        year: Int,
        month: Int,
        day: Int,
    ) {
        val book = currentBook() ?: return
        val finishedAt = book.finishedAtMillis ?: return
        val date = runCatching { LocalDate.of(year, month, day) }.getOrNull() ?: return
        if (date.isAfter(today())) return
        val existing = Instant.ofEpochMilli(finishedAt).atZone(ZoneId.systemDefault()).toLocalDate()
        if (existing == date) return
        val millis =
            date
                .atTime(12, 0)
                .atZone(ZoneId.systemDefault())
                .toInstant()
                .toEpochMilli()
        viewModelScope.launch { actions.setFinishedAt(book.id, millis) }
    }

    // --- Paper book page ---

    fun stepPaperPage(delta: Int) {
        val book = currentBook() ?: return
        if (book.type != BookType.Physical) return
        val current = readPaperPage(book.location)
        val next = if (current == null) 1 else current + delta
        setPaperPage(next)
    }

    fun setPaperPage(page: Int) {
        val book = currentBook() ?: return
        if (book.type != BookType.Physical) return
        val count = book.pageCount?.takeIf { it > 0 }
        val clamped = clampPaperPage(page, count)
        val reachesEnd = count != null && clamped >= count
        val wasFinished = book.readingStatus == ReadingStatus.Finished || book.finishedAtMillis != null
        viewModelScope.launch { actions.setPaperPage(book.id, clamped) }
        if (reachesEnd && !wasFinished && paperFinishPromptedBookId != book.id) {
            val others = unfinishedOtherEditions()
            if (others.isNotEmpty()) {
                paperFinishPromptedBookId = book.id
                local.update {
                    it.copy(
                        finishPrompt =
                            FinishEditionsPrompt(
                                bookId = book.id,
                                targetIds = (listOf(book.id) + others.map { edition -> edition.id }).distinct(),
                                otherEditions = others,
                                fromPaperPage = true,
                            ),
                    )
                }
            }
        }
    }

    fun commitPaperPageText(text: String) {
        val typed = text.trim().toIntOrNull() ?: return
        if (typed < 1) return
        setPaperPage(typed)
    }

    // --- Rating, favourite, review ---

    fun rate(value: Int) {
        val book = currentBook() ?: return
        if (value !in 0..5) return
        val next =
            if (value == 0) {
                0
            } else if (book.rating == value) {
                0
            } else {
                value
            }
        if (next == book.rating) return
        viewModelScope.launch { actions.editBook(book.id, BookPatch(rating = next)) }
    }

    fun rateEdition(value: Int) {
        val book = currentBook() ?: return
        if (value !in 0..5) return
        val next =
            if (value == 0) {
                0
            } else if (book.editionRating == value) {
                0
            } else {
                value
            }
        if (next == book.editionRating) return
        viewModelScope.launch { actions.editBook(book.id, BookPatch(editionRating = next)) }
    }

    fun toggleFavourite() {
        val book = currentBook() ?: return
        viewModelScope.launch { actions.editBook(book.id, BookPatch(favourite = !book.favourite)) }
    }

    fun openReviewEditor() {
        val book = currentBook() ?: return
        val existing = book.personalReview.orEmpty()
        local.update {
            it.copy(
                reviewEditor =
                    ReviewEditorState(
                        draft = existing,
                        hadReview = existing.isNotBlank(),
                    ),
            )
        }
    }

    fun updateReviewDraft(text: String) {
        local.update { ui ->
            val editor = ui.reviewEditor ?: return@update ui
            ui.copy(reviewEditor = editor.copy(draft = text))
        }
    }

    fun dismissReviewEditor() {
        local.update { it.copy(reviewEditor = null) }
    }

    fun saveReview() {
        val book = currentBook() ?: return
        val draft = local.value.reviewEditor?.draft ?: return
        val value = if (draft.trim().isEmpty()) "" else draft
        local.update { it.copy(reviewEditor = null) }
        viewModelScope.launch { actions.editBook(book.id, BookPatch(personalReview = value)) }
    }

    fun clearReview() {
        val book = currentBook() ?: return
        local.update { it.copy(reviewEditor = null) }
        viewModelScope.launch { actions.editBook(book.id, BookPatch(personalReview = "")) }
    }

    fun removeEditionReview(editionId: String) {
        viewModelScope.launch { actions.editBook(editionId, BookPatch(editionReview = "")) }
    }

    // --- Edit details ---

    fun openEditDetails() {
        val detail = currentDetail() ?: return
        val book = detail.book
        val baseline =
            BookEditDraft.fromBook(
                book = book,
                collectionIds = detail.collections.map { it.id },
            )
        local.update {
            it.copy(
                edit =
                    BookEditUi(
                        draft = baseline,
                        baseline = baseline,
                        editionCount = 1 + detail.editions.size,
                    ),
            )
        }
    }

    fun updateEditDraft(draft: BookEditDraft) {
        local.update { ui ->
            val edit = ui.edit ?: return@update ui
            ui.copy(edit = edit.copy(draft = draft, saveFailed = false))
        }
    }

    fun selectEditTab(tab: BookEditTab) {
        local.update { ui ->
            val edit = ui.edit ?: return@update ui
            ui.copy(edit = edit.copy(activeTab = tab))
        }
    }

    fun revealEditField(key: String) {
        local.update { ui ->
            val edit = ui.edit ?: return@update ui
            if (!edit.allowedByFormat(key)) return@update ui
            ui.copy(edit = edit.copy(revealed = edit.revealed + key))
        }
    }

    fun requestCloseEdit() {
        val edit = local.value.edit ?: return
        if (edit.saving) return
        if (edit.draft.hasChanges(edit.baseline)) {
            local.update { ui -> ui.copy(edit = edit.copy(discardConfirm = true)) }
        } else {
            local.update { it.copy(edit = null) }
        }
    }

    fun cancelDiscardEdit() {
        local.update { ui ->
            val edit = ui.edit ?: return@update ui
            ui.copy(edit = edit.copy(discardConfirm = false))
        }
    }

    fun confirmDiscardEdit() {
        local.update { it.copy(edit = null) }
    }

    fun saveEdit() {
        val detail = currentDetail() ?: return
        val edit = local.value.edit ?: return
        if (edit.saving || !edit.draft.titleValid) return
        val patch = edit.draft.toPatch(edit.baseline, edit.editionCount)
        if (!patch.hasChanges) {
            local.update { it.copy(edit = null) }
            return
        }
        local.update { ui ->
            val current = ui.edit ?: return@update ui
            ui.copy(edit = current.copy(saving = true, saveFailed = false))
        }
        viewModelScope.launch {
            val result = actions.editBook(detail.book.id, patch)
            val saved = result is LibraryWriteResult.Queued || result is LibraryWriteResult.Applied
            if (saved) {
                local.update { it.copy(edit = null) }
            } else {
                local.update { ui ->
                    val current = ui.edit ?: return@update ui
                    ui.copy(edit = current.copy(saving = false, saveFailed = true))
                }
            }
        }
    }

    fun toggleEditCollection(collectionId: String) {
        local.update { ui ->
            val edit = ui.edit ?: return@update ui
            val ids =
                if (collectionId in edit.draft.collectionIds) {
                    edit.draft.collectionIds.filterNot { it == collectionId }
                } else {
                    edit.draft.collectionIds + collectionId
                }
            ui.copy(edit = edit.copy(draft = edit.draft.copy(collectionIds = ids)))
        }
    }

    fun updateNewCollectionName(value: String) {
        local.update { ui ->
            val edit = ui.edit ?: return@update ui
            ui.copy(edit = edit.copy(newCollectionName = value, newCollectionError = false))
        }
    }

    fun createEditCollection() {
        val edit = local.value.edit ?: return
        val name = edit.newCollectionName.trim()
        if (name.isEmpty() || edit.lookupBusy) {
            if (name.isEmpty()) {
                local.update { ui -> ui.edit?.let { ui.copy(edit = it.copy(newCollectionError = true)) } ?: ui }
            }
            return
        }
        viewModelScope.launch {
            val result = actions.createCollection(name, null)
            local.update { ui ->
                val current = ui.edit ?: return@update ui
                if (result is LibraryWriteResult.Queued) {
                    val ids = (current.draft.collectionIds + result.id).distinct()
                    ui.copy(
                        edit =
                            current.copy(
                                draft = current.draft.copy(collectionIds = ids),
                                newCollectionName = "",
                                newCollectionError = false,
                            ),
                    )
                } else {
                    ui.copy(edit = current.copy(newCollectionError = true))
                }
            }
        }
    }

    fun fillEditFromIsbn() {
        val edit = local.value.edit ?: return
        if (edit.lookupBusy) return
        val isbn = sanitizeIsbn(edit.draft.isbn)
        if (isbn.isEmpty()) return
        local.update { ui ->
            val current = ui.edit ?: return@update ui
            ui.copy(
                edit =
                    current.copy(
                        draft = current.draft.copy(isbn = isbn),
                        lookupBusy = true,
                        lookupNotice = null,
                    ),
            )
        }
        viewModelScope.launch {
            val metadata: IsbnMetadata? = actions.lookupIsbn(isbn)
            local.update { ui ->
                val current = ui.edit ?: return@update ui
                if (metadata == null) {
                    ui.copy(edit = current.copy(lookupBusy = false, lookupNotice = EditLookupNotice.Failed))
                } else {
                    val (next, changed) =
                        current.draft.filledFromLookup(metadata, multiEdition = current.editionCount > 1)
                    ui.copy(
                        edit =
                            current.copy(
                                draft = next,
                                lookupBusy = false,
                                lookupNotice = if (changed) EditLookupNotice.Filled else EditLookupNotice.NothingToFill,
                            ),
                    )
                }
            }
        }
    }

    // --- Editions ---

    fun openAddEdition() {
        if (currentBook() != null) local.update { it.copy(addEditionOpen = true) }
    }

    fun closeAddEdition() {
        local.update { it.copy(addEditionOpen = false) }
    }

    /** Copies the chosen file and adds it; the new edition then shows its own upload. */
    fun addFileEdition(uriText: String) {
        val book = currentBook() ?: return
        if (local.value.addingEdition) return
        local.update { it.copy(addingEdition = true, localError = null) }
        viewModelScope.launch {
            val added = actions.addFileEdition(book, uriText)
            local.update {
                it.copy(
                    addingEdition = false,
                    addEditionOpen = false,
                    localError = if (added) it.localError else BookLocalError.EditionFileFailed,
                )
            }
        }
    }

    fun openEditions() {
        val book = currentBook() ?: return
        local.update { it.copy(editions = BookEditionsUi(suggestionsLoading = true)) }
        loadEditionSuggestions(book.id)
    }

    private fun loadEditionSuggestions(bookId: String) {
        viewModelScope.launch {
            val result = actions.suggestEditions(bookId)
            local.update { ui ->
                val editions = ui.editions ?: return@update ui
                val detail = currentDetail()
                val book = detail?.book
                when (result) {
                    is EditionSuggestionsResult.Found -> {
                        val workId = book?.workId.orEmpty()
                        val filtered =
                            result.books.filter { candidate ->
                                candidate.id != book?.id &&
                                    !(workId.isNotBlank() && candidate.workId == workId)
                            }
                        ui.copy(
                            editions =
                                editions.copy(
                                    suggestions = filtered,
                                    suggestionsLoading = false,
                                    suggestionsOffline = false,
                                    suggestionsFailed = false,
                                ),
                        )
                    }

                    is EditionSuggestionsResult.Failed -> {
                        val offline = result.error.isOfflineLike()
                        ui.copy(
                            editions =
                                editions.copy(
                                    suggestions = emptyList(),
                                    suggestionsLoading = false,
                                    suggestionsOffline = offline,
                                    suggestionsFailed = !offline,
                                ),
                        )
                    }

                    is EditionSuggestionsResult.Unsupported -> {
                        ui.copy(
                            editions =
                                editions.copy(
                                    suggestions = emptyList(),
                                    suggestionsLoading = false,
                                    suggestionsOffline = false,
                                    suggestionsFailed = true,
                                ),
                        )
                    }
                }
            }
        }
    }

    fun retryEditionSuggestions() {
        val book = currentBook() ?: return
        val current = local.value.editions ?: return
        if (current.suggestionsLoading) return
        local.update {
            it.copy(
                editions =
                    current.copy(
                        suggestionsLoading = true,
                        suggestionsOffline = false,
                        suggestionsFailed = false,
                    ),
            )
        }
        loadEditionSuggestions(book.id)
    }

    fun updateEditionsQuery(query: String) {
        local.update { ui ->
            val editions = ui.editions ?: return@update ui
            ui.copy(editions = editions.copy(query = query))
        }
    }

    fun requestLinkEdition(candidate: BookSummary) {
        local.update { ui ->
            val editions = ui.editions ?: return@update ui
            if (editions.linking) return@update ui
            ui.copy(
                editions =
                    editions.copy(
                        pendingLink = candidate,
                        pendingUnlink = null,
                        actionFailure = null,
                        rejectionMessage = null,
                    ),
            )
        }
    }

    fun requestUnlinkEdition(edition: BookSummary) {
        local.update { ui ->
            val editions = ui.editions ?: return@update ui
            if (editions.linking) return@update ui
            ui.copy(
                editions =
                    editions.copy(
                        pendingUnlink = edition,
                        pendingLink = null,
                        actionFailure = null,
                        rejectionMessage = null,
                    ),
            )
        }
    }

    fun cancelEditionAction() {
        local.update { ui ->
            val editions = ui.editions ?: return@update ui
            if (editions.linking) return@update ui
            ui.copy(editions = editions.copy(pendingLink = null, pendingUnlink = null))
        }
    }

    fun confirmLinkEdition() {
        val book = currentBook() ?: return
        val editions = local.value.editions ?: return
        val candidate = editions.pendingLink ?: return
        if (editions.linking) return
        local.update { ui ->
            val current = ui.editions ?: return@update ui
            ui.copy(
                editions =
                    current.copy(
                        linking = true,
                        pendingLink = null,
                        actionFailure = null,
                        rejectionMessage = null,
                    ),
            )
        }
        viewModelScope.launch {
            val result = actions.linkEditions(book.id, candidate.id)
            finishEditionAction(result)
        }
    }

    fun confirmUnlinkEdition() {
        val editions = local.value.editions ?: return
        val member = editions.pendingUnlink ?: return
        if (editions.linking) return
        local.update { ui ->
            val current = ui.editions ?: return@update ui
            ui.copy(
                editions =
                    current.copy(
                        linking = true,
                        pendingUnlink = null,
                        actionFailure = null,
                        rejectionMessage = null,
                    ),
            )
        }
        viewModelScope.launch {
            val result = actions.unlinkEdition(member.id)
            finishEditionAction(result)
        }
    }

    private fun finishEditionAction(result: LibraryWriteResult) {
        local.update { ui ->
            val current = ui.editions ?: return@update ui
            val updated =
                when (result) {
                    is LibraryWriteResult.Applied, is LibraryWriteResult.Queued -> {
                        current.copy(
                            linking = false,
                            pendingLink = null,
                            pendingUnlink = null,
                            actionFailure = null,
                            rejectionMessage = null,
                        )
                    }

                    is LibraryWriteResult.Rejected -> {
                        current.copy(
                            linking = false,
                            actionFailure = EditionsActionFailure.Rejected,
                            rejectionMessage = result.message,
                        )
                    }

                    is LibraryWriteResult.Invalid -> {
                        current.copy(
                            linking = false,
                            actionFailure = EditionsActionFailure.Rejected,
                            rejectionMessage = result.message,
                        )
                    }

                    is LibraryWriteResult.Failed -> {
                        current.copy(
                            linking = false,
                            actionFailure =
                                if (result.error.isOfflineLike()) {
                                    EditionsActionFailure.Offline
                                } else {
                                    EditionsActionFailure.Failed
                                },
                        )
                    }

                    is LibraryWriteResult.Unsupported -> {
                        current.copy(linking = false, actionFailure = EditionsActionFailure.Failed)
                    }
                }
            ui.copy(editions = updated)
        }
    }

    fun dismissEditionsFailure() {
        local.update { ui ->
            val editions = ui.editions ?: return@update ui
            ui.copy(editions = editions.copy(actionFailure = null, rejectionMessage = null))
        }
    }

    fun closeEditions() {
        val editions = local.value.editions ?: return
        if (editions.linking) return
        local.update { it.copy(editions = null) }
    }

    // --- Delete, cover, file ---

    fun requestDeleteBook() {
        local.update { it.copy(deleteConfirm = true) }
    }

    fun dismissDeleteConfirm() {
        local.update { it.copy(deleteConfirm = false) }
    }

    fun confirmDeleteBook() {
        val book = currentBook() ?: return
        local.update { it.copy(deleteConfirm = false) }
        viewModelScope.launch {
            val result = actions.deleteBook(book.id)
            if (result is LibraryWriteResult.Queued || result is LibraryWriteResult.Applied) {
                local.update { it.copy(deleted = true) }
            } else {
                local.update { it.copy(localError = BookLocalError.DeleteFailed) }
            }
        }
    }

    fun requestRemoveCover() {
        val book = currentBook() ?: return
        if (book.coverVersion.isNullOrBlank()) return
        local.update { it.copy(coverRemoveConfirm = true) }
    }

    fun dismissRemoveCover() {
        local.update { it.copy(coverRemoveConfirm = false) }
    }

    fun confirmRemoveCover() {
        val book = currentBook() ?: return
        local.update { it.copy(coverRemoveConfirm = false) }
        viewModelScope.launch {
            val result = actions.removeCover(book.id)
            if (result !is LibraryWriteResult.Queued && result !is LibraryWriteResult.Applied) {
                local.update { it.copy(localError = BookLocalError.CoverSaveFailed) }
            }
        }
    }

    fun coverChosen(localPath: String) {
        val book = currentBook() ?: return
        viewModelScope.launch {
            val result = actions.setCover(book.id, localPath)
            if (result !is LibraryWriteResult.Queued && result !is LibraryWriteResult.Applied) {
                local.update { it.copy(localError = BookLocalError.CoverSaveFailed) }
            }
        }
    }

    fun coverFailed() {
        local.update { it.copy(localError = BookLocalError.CoverReadFailed) }
    }

    fun requestReplaceFile() {
        val book = currentBook() ?: return
        if (book.type == BookType.Physical) return
        local.update { it.copy(replaceFileConfirm = true) }
    }

    fun dismissReplaceFileConfirm() {
        local.update { it.copy(replaceFileConfirm = false) }
    }

    fun startReplaceFile(staged: StagedBookFile) {
        val book = currentBook() ?: return
        viewModelScope.launch {
            val started = actions.startReplaceFile(book.id, staged)
            if (!started) local.update { it.copy(localError = BookLocalError.FileFailed) }
        }
    }

    fun fileStagingFailed() {
        local.update { it.copy(localError = BookLocalError.FileFailed) }
    }

    fun retryReplaceFile() {
        val upload = extras.value.fileUpload ?: return
        actions.retryReplaceFile(upload.localId)
    }

    fun dismissLocalError() {
        local.update { it.copy(localError = null) }
    }

    // --- Failures ---

    fun dismissFailure(failure: LibraryWriteFailure) {
        viewModelScope.launch { actions.clearFailure(failure.kind, failure.entityId) }
    }

    // --- Notes editor (reused NotesViewModel) ---

    /** Shows the notes of one edition, or of every edition when [editionId] is null. */
    fun showNotesFrom(editionId: String?) {
        local.update { it.copy(chosenNoteEditionId = editionId) }
    }

    fun editNote(id: String) {
        notesEditor?.beginEdit(id)
    }

    fun updateNoteEditText(value: String) {
        notesEditor?.updateEditText(value)
    }

    fun updateNoteEditColour(value: String) {
        notesEditor?.updateEditColour(value)
    }

    fun applyNoteEditTopicSuggestion(topicId: String) {
        notesEditor?.applyEditTopicSuggestion(topicId)
    }

    fun addNoteEditTopic(topicId: String) {
        notesEditor?.addEditTopic(topicId)
    }

    fun removeNoteEditTopic(topicId: String) {
        notesEditor?.removeEditTopic(topicId)
    }

    fun saveNoteEdit() {
        notesEditor?.saveEdit()
    }

    fun cancelNoteEdit() {
        notesEditor?.cancelEdit()
    }

    fun deleteNote(id: String) {
        notesEditor?.delete(id)
    }

    fun undoNoteDelete() {
        notesEditor?.undoDelete()
    }

    fun dismissNoteUndo() {
        notesEditor?.dismissUndo()
    }

    // --- Existing actions ---

    fun retry() {
        startObserving()
    }

    fun read() {
        val format =
            content.value
                ?.detail
                ?.book
                ?.format
        readNotice.value = !ReaderLauncher.isSupportedFormat(format)
        onRead()
    }

    fun download() {
        readNotice.value = false
        onDownload()
    }

    fun pauseDownload() {
        onPauseDownload()
    }

    fun resumeDownload() {
        readNotice.value = false
        onResumeDownload()
    }

    fun cancelDownload() {
        onCancelDownload()
    }

    fun removeDownload() {
        onRemoveDownload()
    }

    fun downloadOnMobileData() {
        readNotice.value = false
        onDownloadOnMobileData()
    }

    override fun onCleared() {
        notesEditor?.viewModelScope?.cancel()
    }

    private fun NostosError.isOfflineLike(): Boolean =
        this is NostosError.Offline || this is NostosError.Timeout || this is NostosError.NotFound

    companion object {
        const val LOADING_DELAY_MILLIS = 300L
    }
}
