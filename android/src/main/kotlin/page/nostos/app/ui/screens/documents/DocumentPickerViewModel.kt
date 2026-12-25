package page.nostos.app.ui.screens.documents

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import page.nostos.shared.repository.LibraryWriteResult
import page.nostos.shared.repository.Writing
import java.util.Locale

/** A local failure of the document picker; the sheet maps it to a string. */
enum class DocumentPickerError {
    CreateFailed,
    KeepFailed,
    Unsupported,
}

/** What the sheet shows once keeping finished: counts for the web's done wording. */
data class DocumentPickerDone(
    val writingId: String,
    val writingName: String,
    val addedCount: Int,
    val alreadyCount: Int,
    val failedCount: Int,
) {
    val succeededCount: Int get() = addedCount + alreadyCount
}

/** One immutable state for the "Keep in a document" sheet. */
data class DocumentPickerUiState(
    val supported: Boolean = true,
    val loading: Boolean = true,
    val loadError: Boolean = false,
    val noteCount: Int = 0,
    val documents: List<Writing> = emptyList(),
    val query: String = "",
    val filtered: List<Writing> = emptyList(),
    val selectedId: String? = null,
    val newDocument: Boolean = false,
    val newTitle: String = "",
    val missingTitle: Boolean = false,
    val openAfter: Boolean = false,
    val busy: Boolean = false,
    val error: DocumentPickerError? = null,
    val done: DocumentPickerDone? = null,
) {
    val canConfirm: Boolean
        get() =
            supported &&
                !loading &&
                !busy &&
                done == null &&
                if (newDocument) newTitle.isNotBlank() else selectedId != null
}

private data class PickerContent(
    val documents: List<Writing>,
    val supported: Boolean,
)

private data class PickerOverlay(
    val query: String = "",
    val selectedId: String? = null,
    val newDocument: Boolean = false,
    val newTitle: String = "",
    val missingTitle: Boolean = false,
    val openAfter: Boolean = false,
    val busy: Boolean = false,
    val error: DocumentPickerError? = null,
    val done: DocumentPickerDone? = null,
)

class DocumentPickerViewModel(
    private val noteIds: List<String>,
    private val observeDocuments: () -> Flow<List<Writing>>,
    private val observeSupported: () -> Flow<Boolean>,
    private val createDocument: suspend (String) -> LibraryWriteResult,
    private val attachNote: suspend (String, String) -> LibraryWriteResult,
    private val keptNoteIds: suspend (String) -> Set<String>,
) : ViewModel() {
    private val uniqueNoteIds = noteIds.filter { it.isNotBlank() }.distinct()
    private val content = MutableStateFlow<PickerContent?>(null)
    private val loadError = MutableStateFlow(false)
    private val overlay = MutableStateFlow(PickerOverlay())
    private var observeJob: Job? = null

    init {
        startObserving()
    }

    private fun startObserving() {
        observeJob?.cancel()
        loadError.value = false
        observeJob =
            viewModelScope.launch {
                try {
                    combine(observeDocuments(), observeSupported()) { documents, supported ->
                        PickerContent(
                            documents =
                                documents
                                    .filter { it.isDocument }
                                    .sortedWith(
                                        compareBy<Writing> { it.name.lowercase(Locale.ROOT) }
                                            .thenBy { it.id },
                                    ),
                            supported = supported,
                        )
                    }.collect { latest ->
                        content.value = latest
                        loadError.value = false
                    }
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    loadError.value = true
                }
            }
    }

    val state: StateFlow<DocumentPickerUiState> =
        combine(content, loadError, overlay) { current, failed, currentOverlay ->
            val documents = current?.documents.orEmpty()
            val needle = currentOverlay.query.trim().lowercase(Locale.ROOT)
            val filtered =
                if (needle.isEmpty()) {
                    documents
                } else {
                    documents.filter { it.name.lowercase(Locale.ROOT).contains(needle) }
                }
            DocumentPickerUiState(
                supported = current?.supported ?: true,
                loading = current == null && !failed,
                loadError = current == null && failed,
                noteCount = uniqueNoteIds.size,
                documents = documents,
                query = currentOverlay.query,
                filtered = filtered,
                selectedId = currentOverlay.selectedId?.takeIf { id -> documents.any { it.id == id } },
                newDocument = currentOverlay.newDocument || (current != null && documents.isEmpty()),
                newTitle = currentOverlay.newTitle,
                missingTitle = currentOverlay.missingTitle,
                openAfter = currentOverlay.openAfter,
                busy = currentOverlay.busy,
                error = currentOverlay.error,
                done = currentOverlay.done,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = DocumentPickerUiState(noteCount = uniqueNoteIds.size),
        )

    /** Clears the sheet for a fresh opening when the host is shown again. */
    fun reset() {
        overlay.value = PickerOverlay()
        loadError.value = false
        if (content.value == null) startObserving()
    }

    fun updateQuery(value: String) {
        overlay.update { it.copy(query = value, error = null) }
    }

    fun chooseNew() {
        if (overlay.value.busy || overlay.value.done != null) return
        overlay.update {
            it.copy(
                newDocument = true,
                selectedId = null,
                missingTitle = false,
                error = null,
            )
        }
    }

    fun chooseExisting(id: String) {
        if (overlay.value.busy || overlay.value.done != null) return
        val documents = content.value?.documents.orEmpty()
        if (documents.none { it.id == id }) return
        overlay.update {
            it.copy(
                newDocument = false,
                selectedId = id,
                missingTitle = false,
                error = null,
            )
        }
    }

    fun updateNewTitle(value: String) {
        if (overlay.value.busy) return
        overlay.update { it.copy(newTitle = value, missingTitle = false, error = null) }
    }

    fun setOpenAfter(value: Boolean) {
        if (overlay.value.busy) return
        overlay.update { it.copy(openAfter = value) }
    }

    fun retryLoad() {
        startObserving()
    }

    /** Keeps the notes in the chosen document or a new one, all locally first. */
    fun confirm() {
        val current = content.value ?: return
        val snapshot = overlay.value
        if (snapshot.busy || snapshot.done != null || !current.supported) return
        if (uniqueNoteIds.isEmpty()) {
            overlay.update {
                it.copy(done = DocumentPickerDone("", "", addedCount = 0, alreadyCount = 0, failedCount = 0))
            }
            return
        }
        val makeNew = snapshot.newDocument || current.documents.isEmpty()
        if (makeNew) {
            val title = snapshot.newTitle.trim()
            if (title.isEmpty()) {
                overlay.update { it.copy(missingTitle = true) }
                return
            }
            overlay.update { it.copy(busy = true, error = null, missingTitle = false) }
            viewModelScope.launch {
                val created =
                    try {
                        createDocument(title)
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (_: Throwable) {
                        null
                    }
                val id =
                    when (created) {
                        is LibraryWriteResult.Queued -> created.id
                        is LibraryWriteResult.Applied -> created.id
                        else -> null
                    }
                if (id == null) {
                    overlay.update {
                        it.copy(
                            busy = false,
                            error =
                                if (created is LibraryWriteResult.Unsupported) {
                                    DocumentPickerError.Unsupported
                                } else {
                                    DocumentPickerError.CreateFailed
                                },
                        )
                    }
                    return@launch
                }
                finishKeep(id, title, already = emptySet())
            }
            return
        }
        val id = snapshot.selectedId ?: return
        val document = current.documents.firstOrNull { it.id == id } ?: return
        overlay.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            val already =
                try {
                    keptNoteIds(id).intersect(uniqueNoteIds.toSet())
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    null
                }
            if (already == null) {
                overlay.update { it.copy(busy = false, error = DocumentPickerError.KeepFailed) }
                return@launch
            }
            finishKeep(id, document.name, already)
        }
    }

    private suspend fun finishKeep(
        writingId: String,
        writingName: String,
        already: Set<String>,
    ) {
        val missing = uniqueNoteIds.filterNot { it in already }
        var added = 0
        var failed = 0
        var unsupported = false
        for (noteId in missing) {
            val result =
                try {
                    attachNote(writingId, noteId)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    null
                }
            when (result) {
                is LibraryWriteResult.Queued,
                is LibraryWriteResult.Applied,
                -> {
                    added += 1
                }

                is LibraryWriteResult.Unsupported -> {
                    unsupported = true
                    failed += 1
                }

                else -> {
                    failed += 1
                }
            }
        }
        if (unsupported && added == 0 && already.isEmpty()) {
            overlay.update { it.copy(busy = false, error = DocumentPickerError.Unsupported) }
            return
        }
        overlay.update {
            it.copy(
                busy = false,
                error = null,
                done =
                    DocumentPickerDone(
                        writingId = writingId,
                        writingName = writingName,
                        addedCount = added,
                        alreadyCount = already.size,
                        failedCount = failed,
                    ),
            )
        }
    }
}
