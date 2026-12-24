package page.nostos.app.ui.screens.downloads

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import page.nostos.shared.repository.Collection
import page.nostos.shared.repository.DownloadedBook
import page.nostos.shared.repository.DownloadedCollectionLink
import page.nostos.shared.repository.LocalFileState
import java.util.Locale

/** One collection with a count of downloaded books, for removal actions. */
data class DownloadCollectionSummary(
    val id: String,
    val name: String,
    val downloadedCount: Int,
)

/** A confirmation the downloads screen asks before removing files. */
sealed interface DownloadsPrompt {
    data object ClearAll : DownloadsPrompt

    data class RemoveCollection(
        val collectionId: String,
        val name: String,
    ) : DownloadsPrompt
}

/** One immutable state for the Downloads and storage screen. */
data class DownloadsUiState(
    val loaded: Boolean = false,
    val active: List<DownloadedBook> = emptyList(),
    val downloaded: List<DownloadedBook> = emptyList(),
    val collections: List<DownloadCollectionSummary> = emptyList(),
    val totalBytesUsed: Long = 0L,
    val downloadedCount: Int = 0,
    val freeBytes: Long = 0L,
    val wifiOnly: Boolean = true,
    val prompt: DownloadsPrompt? = null,
)

class DownloadsViewModel(
    observeDownloads: () -> Flow<List<DownloadedBook>>,
    wifiOnlyFlow: StateFlow<Boolean>,
    private val availableBytes: () -> Long,
    observeCollections: () -> Flow<List<Collection>> = { flowOf(emptyList()) },
    observeCollectionLinks: () -> Flow<List<DownloadedCollectionLink>> = { flowOf(emptyList()) },
    private val onSetWifiOnly: (Boolean) -> Unit = {},
    private val onDownload: (String) -> Unit = {},
    private val onPause: (String) -> Unit = {},
    private val onResume: (String) -> Unit = {},
    private val onCancel: (String) -> Unit = {},
    private val onDownloadAnyway: (String) -> Unit = {},
    private val onRemove: (String) -> Unit = {},
    private val onClearAll: () -> Unit = {},
    private val onRemoveCollection: (String) -> Unit = {},
) : ViewModel() {
    private val freeBytes = MutableStateFlow(availableBytes())
    private val prompt = MutableStateFlow<DownloadsPrompt?>(null)

    init {
        viewModelScope.launch {
            runCatching {
                observeDownloads().collect {
                    freeBytes.value = availableBytes()
                }
            }
        }
    }

    private val collectionData =
        combine(
            observeCollections(),
            observeCollectionLinks(),
        ) { collections, links -> collections to links }

    val state: StateFlow<DownloadsUiState> =
        combine(
            observeDownloads(),
            wifiOnlyFlow,
            freeBytes,
            prompt,
            collectionData,
        ) { downloads, wifiOnly, free, currentPrompt, (collections, links) ->
            val active = downloads.filter { it.file.state != LocalFileState.Done }
            val downloaded = downloads.filter { it.file.state == LocalFileState.Done }
            val countsByCollection = links.groupingBy { it.collectionId }.eachCount()
            val summaries =
                collections
                    .filter { (countsByCollection[it.id] ?: 0) > 0 }
                    .sortedWith(compareBy<Collection>({ it.name.lowercase(Locale.ROOT) }, { it.id }))
                    .map { collection ->
                        DownloadCollectionSummary(
                            id = collection.id,
                            name = collection.name,
                            downloadedCount = countsByCollection[collection.id] ?: 0,
                        )
                    }
            DownloadsUiState(
                loaded = true,
                active = active,
                downloaded = downloaded,
                collections = summaries,
                totalBytesUsed = downloaded.sumOf { it.file.bytes.coerceAtLeast(0L) },
                downloadedCount = downloaded.size,
                freeBytes = free,
                wifiOnly = wifiOnly,
                prompt = currentPrompt,
            )
        }.catch {
            emit(
                DownloadsUiState(
                    loaded = true,
                    freeBytes = freeBytes.value,
                    wifiOnly = wifiOnlyFlow.value,
                    prompt = prompt.value,
                ),
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue =
                DownloadsUiState(
                    freeBytes = freeBytes.value,
                    wifiOnly = wifiOnlyFlow.value,
                    prompt = prompt.value,
                ),
        )

    fun refreshStorage() {
        freeBytes.value = availableBytes()
    }

    fun setWifiOnly(enabled: Boolean) {
        onSetWifiOnly(enabled)
    }

    fun download(bookId: String) {
        onDownload(bookId)
        refreshStorage()
    }

    fun pause(bookId: String) {
        onPause(bookId)
    }

    fun resume(bookId: String) {
        onResume(bookId)
        refreshStorage()
    }

    fun cancel(bookId: String) {
        onCancel(bookId)
        refreshStorage()
    }

    fun downloadAnyway(bookId: String) {
        onDownloadAnyway(bookId)
        refreshStorage()
    }

    fun remove(bookId: String) {
        onRemove(bookId)
        refreshStorage()
    }

    fun requestClearAll() {
        prompt.value = DownloadsPrompt.ClearAll
    }

    fun requestRemoveCollection(
        collectionId: String,
        name: String,
    ) {
        prompt.value = DownloadsPrompt.RemoveCollection(collectionId, name)
    }

    fun cancelPrompt() {
        prompt.value = null
    }

    fun confirmPrompt() {
        when (val current = prompt.value) {
            null -> return
            DownloadsPrompt.ClearAll -> onClearAll()
            is DownloadsPrompt.RemoveCollection -> onRemoveCollection(current.collectionId)
        }
        prompt.value = null
        refreshStorage()
    }
}
