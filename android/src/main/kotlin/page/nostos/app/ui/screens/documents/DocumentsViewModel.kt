package page.nostos.app.ui.screens.documents

import androidx.lifecycle.SavedStateHandle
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
import page.nostos.shared.repository.Writing
import page.nostos.shared.repository.WritingType
import java.util.Locale

/** One immutable state for the Documents list. */
data class DocumentsUiState(
    val supported: Boolean = true,
    val loaded: Boolean = false,
    val loading: Boolean = false,
    val offline: Boolean = false,
    val query: String = "",
    val folderId: String? = null,
    val folderName: String? = null,
    /** Folders shown for the current folder or search. */
    val folders: List<Writing> = emptyList(),
    /** Documents shown for the current folder or search, newest edit first. */
    val documents: List<Writing> = emptyList(),
    val searching: Boolean = false,
    /** True when there is at least one folder or document on this phone. */
    val hasAny: Boolean = false,
    val pendingCount: Int = 0,
    val failures: List<LibraryWriteFailure> = emptyList(),
    val hasParentFolder: Boolean = false,
) {
    val isEmpty: Boolean get() = folders.isEmpty() && documents.isEmpty()
}

private data class DocumentsContent(
    val writings: List<Writing>,
    val supported: Boolean,
    val failures: List<LibraryWriteFailure>,
    val pendingCount: Int,
)

private data class DocumentsView(
    val query: String,
    val folderId: String?,
    val offline: Boolean,
    val refreshing: Boolean,
    val loaded: Boolean,
)

private class DocumentsFlags(
    val loaded: Boolean,
    val offline: Boolean,
    val refreshing: Boolean,
)

class DocumentsViewModel(
    private val observeWritings: () -> Flow<List<Writing>>,
    private val observeSupported: () -> Flow<Boolean>,
    private val observeFailures: () -> Flow<List<LibraryWriteFailure>>,
    private val observePendingCount: () -> Flow<Int>,
    private val syncDocuments: suspend () -> Boolean,
    private val clearFailure: suspend (LibraryWriteKind, String) -> Unit,
    private val savedState: SavedStateHandle = SavedStateHandle(),
) : ViewModel() {
    private val query = MutableStateFlow(savedState.get<String>(KEY_QUERY).orEmpty())
    private val folderId = MutableStateFlow(savedState.get<String>(KEY_FOLDER))
    private val offline = MutableStateFlow(false)
    private val refreshing = MutableStateFlow(false)
    private val loaded = MutableStateFlow(false)
    private val content = MutableStateFlow<DocumentsContent?>(null)

    private val contentFlow: Flow<DocumentsContent?> =
        combine(
            observeWritings(),
            observeSupported(),
            observeFailures(),
            observePendingCount(),
        ) { writings, supported, failures, pending ->
            DocumentsContent(writings, supported, failures, pending)
        }.onEach { latest ->
            content.value = latest
            loaded.value = true
            val currentFolder = folderId.value
            if (currentFolder != null && latest.writings.none { it.id == currentFolder && it.isFolder }) {
                // The folder vanished on the web or was never here: show the root.
                folderId.value = null
                savedState.remove<String>(KEY_FOLDER)
            }
        }

    private val viewFlow: Flow<DocumentsView> =
        combine(query, folderId, offline, refreshing, loaded) { currentQuery, currentFolder, isOffline, isRefreshing, isLoaded ->
            DocumentsView(currentQuery, currentFolder, isOffline, isRefreshing, isLoaded)
        }

    private val flagsFlow: Flow<DocumentsFlags> =
        combine(loaded, offline, refreshing) { isLoaded, isOffline, isRefreshing ->
            DocumentsFlags(isLoaded, isOffline, isRefreshing)
        }

    init {
        refresh()
    }

    val state: StateFlow<DocumentsUiState> =
        combine(contentFlow, viewFlow, flagsFlow) { current, view, flags ->
            buildState(current, view, flags)
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue =
                DocumentsUiState(
                    query = query.value,
                    folderId = folderId.value,
                    loading = true,
                ),
        )

    /** Syncs the tree and records whether the phone could reach the server. */
    fun refresh() {
        if (refreshing.value) return
        refreshing.value = true
        viewModelScope.launch {
            val reached =
                try {
                    syncDocuments()
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    false
                }
            offline.value = !reached
            refreshing.value = false
        }
    }

    fun retry() {
        refresh()
    }

    fun updateQuery(value: String) {
        query.value = value
        savedState[KEY_QUERY] = value
    }

    fun clearQuery() {
        query.value = ""
        savedState.remove<String>(KEY_QUERY)
    }

    fun openFolder(id: String) {
        folderId.value = id
        query.value = ""
        savedState[KEY_FOLDER] = id
        savedState.remove<String>(KEY_QUERY)
    }

    /** Goes up to the parent folder, or to the root when already inside a top-level folder. */
    fun goUp(): Boolean {
        val current = folderId.value ?: return false
        val parent =
            content.value
                ?.writings
                ?.firstOrNull { it.id == current }
                ?.parentId
        folderId.value = parent
        if (parent == null) {
            savedState.remove<String>(KEY_FOLDER)
        } else {
            savedState[KEY_FOLDER] = parent
        }
        return true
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

    private fun buildState(
        current: DocumentsContent?,
        view: DocumentsView,
        flags: DocumentsFlags,
    ): DocumentsUiState {
        if (current == null) {
            return DocumentsUiState(
                loaded = false,
                loading = flags.loaded == false,
                query = view.query,
                folderId = view.folderId,
                offline = flags.offline,
            )
        }
        if (!current.supported) {
            return DocumentsUiState(
                supported = false,
                loaded = true,
                query = view.query,
                failures = emptyList(),
            )
        }
        val all = current.writings
        val currentFolder = view.folderId?.let { id -> all.firstOrNull { it.id == id && it.isFolder } }
        val effectiveFolderId = currentFolder?.id
        val needle = view.query.trim().lowercase(Locale.ROOT)
        val searching = needle.isNotEmpty()
        val inScope =
            if (searching) {
                all
            } else {
                all.filter { it.parentId == effectiveFolderId }
            }
        val folders =
            inScope
                .filter { it.isFolder }
                .filter { !searching || it.name.lowercase(Locale.ROOT).contains(needle) }
                .sortedWith(compareBy<Writing> { it.name.lowercase(Locale.ROOT) }.thenBy { it.id })
        val documents =
            inScope
                .filter { it.type == WritingType.Document }
                .filter { !searching || it.name.lowercase(Locale.ROOT).contains(needle) }
                .sortedWith(
                    compareByDescending<Writing> { it.updatedAtMillis }
                        .thenBy { it.name.lowercase(Locale.ROOT) }
                        .thenBy { it.id },
                )
        return DocumentsUiState(
            supported = true,
            loaded = true,
            loading = false,
            offline = flags.offline,
            query = view.query,
            folderId = effectiveFolderId,
            folderName = currentFolder?.name,
            folders = folders,
            documents = documents,
            searching = searching,
            hasAny = all.any { it.type == WritingType.Document || it.isFolder },
            pendingCount = current.pendingCount,
            failures = current.failures,
            hasParentFolder = currentFolder?.parentId != null,
        )
    }

    companion object {
        private const val KEY_QUERY = "documents_query"
        private const val KEY_FOLDER = "documents_folder"
    }
}
