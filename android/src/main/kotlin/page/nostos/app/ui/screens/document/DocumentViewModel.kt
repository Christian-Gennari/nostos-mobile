package page.nostos.app.ui.screens.document

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import page.nostos.shared.repository.LibraryWriteFailure
import page.nostos.shared.repository.LibraryWriteKind
import page.nostos.shared.repository.LibraryWriteResult
import page.nostos.shared.repository.Writing
import page.nostos.shared.repository.WritingKeptNote

/** One immutable state for a document's reading page. */
data class DocumentUiState(
    val supported: Boolean = true,
    val loaded: Boolean = false,
    val writing: Writing? = null,
    val notes: List<WritingKeptNote> = emptyList(),
    val failures: List<LibraryWriteFailure> = emptyList(),
    val refreshing: Boolean = false,
    val contentUnavailable: Boolean = false,
) {
    /** True when the document is not on this phone and was removed on the server. */
    val notFound: Boolean
        get() = loaded && supported && writing == null

    /** True when an uncached document could not be fetched because the phone is offline. */
    val needsConnection: Boolean
        get() = contentUnavailable
}

private data class DocumentContentState(
    val writing: Writing?,
    val notes: List<WritingKeptNote>,
    val failures: List<LibraryWriteFailure>,
    val supported: Boolean,
)

private data class DocumentFlags(
    val loaded: Boolean,
    val refreshing: Boolean,
    val contentUnavailable: Boolean,
)

class DocumentViewModel(
    val writingId: String,
    observeWriting: () -> Flow<Writing?>,
    observeKeptNotes: () -> Flow<List<WritingKeptNote>>,
    observeFailures: () -> Flow<List<LibraryWriteFailure>>,
    observeSupported: () -> Flow<Boolean>,
    private val refreshDocument: suspend () -> Boolean,
    private val detachNote: suspend (String) -> LibraryWriteResult,
    private val clearFailure: suspend (LibraryWriteKind, String) -> Unit,
) : ViewModel() {
    private val loaded = MutableStateFlow(false)
    private val refreshing = MutableStateFlow(false)
    private val contentUnavailable = MutableStateFlow(false)

    private val contentFlow: Flow<DocumentContentState> =
        combine(
            observeWriting(),
            observeKeptNotes(),
            observeFailures(),
            observeSupported(),
        ) { writing, notes, failures, supported ->
            DocumentContentState(writing, notes, failures, supported)
        }.onEach { loaded.value = true }

    private val flagsFlow: Flow<DocumentFlags> =
        combine(loaded, refreshing, contentUnavailable) { isLoaded, isRefreshing, unavailable ->
            DocumentFlags(isLoaded, isRefreshing, unavailable)
        }

    init {
        refresh()
    }

    val state: StateFlow<DocumentUiState> =
        combine(contentFlow, flagsFlow) { content, flags ->
            if (!content.supported) {
                DocumentUiState(supported = false, loaded = true)
            } else {
                DocumentUiState(
                    supported = true,
                    loaded = flags.loaded,
                    writing = content.writing,
                    notes = content.notes,
                    failures = content.failures,
                    refreshing = flags.refreshing,
                    contentUnavailable = flags.contentUnavailable && content.writing?.content == null,
                )
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = DocumentUiState(loaded = false, refreshing = true),
        )

    /** Fetches the document and its kept notes, keeping the cached copy on a network error. */
    fun refresh() {
        if (refreshing.value) return
        refreshing.value = true
        viewModelScope.launch {
            val reached =
                try {
                    refreshDocument()
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    false
                }
            contentUnavailable.value = !reached
            refreshing.value = false
        }
    }

    /** Removes one kept note from this document at once and queues the server detach. */
    fun removeNote(noteId: String) {
        viewModelScope.launch {
            try {
                detachNote(noteId)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                // The note stays if the local store cannot change it.
            }
        }
    }

    fun dismissFailure(failure: LibraryWriteFailure) {
        viewModelScope.launch {
            try {
                clearFailure(failure.kind, failure.entityId)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                // The notice stays when the local store cannot clear it.
            }
        }
    }
}
