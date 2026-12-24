package page.nostos.app.ui.screens.book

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
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import page.nostos.app.ui.reader.ReaderLauncher
import page.nostos.app.ui.util.simpleHtmlToText
import page.nostos.app.ui.util.topicIdsByName
import page.nostos.shared.repository.Annotation
import page.nostos.shared.repository.BookDetail
import page.nostos.shared.repository.LocalFileFailureReasons
import page.nostos.shared.repository.LocalFileInfo
import page.nostos.shared.repository.LocalFileState
import page.nostos.shared.repository.Topic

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
    val annotations: List<Annotation> = emptyList(),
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
) : ViewModel() {
    private data class Content(
        val detail: BookDetail?,
        val annotations: List<Annotation>,
        val topics: List<Topic>,
    )

    private val content = MutableStateFlow<Content?>(null)
    private val error = MutableStateFlow(false)
    private val loadingVisible = MutableStateFlow(false)
    private val readNotice = MutableStateFlow(false)
    private var observeJob: Job? = null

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
                        observeBookDetail(bookId),
                        observeAnnotations(bookId),
                        observeTopics(),
                    ) { detail, annotations, topics -> Content(detail, annotations, topics) }
                        .collect { newContent ->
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

    private fun primaryAction(
        detail: BookDetail?,
        localFile: LocalFileInfo?,
    ): BookPrimaryAction {
        val book = detail?.book ?: return BookPrimaryAction.None
        return when {
            book.type == page.nostos.shared.repository.BookType.Audiobook -> {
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

    val state: StateFlow<BookUiState> =
        combine(
            content,
            error,
            loadingVisible,
            readNotice,
        ) { currentContent, hasError, showLoading, notice ->
            val detail = currentContent?.detail
            val book = detail?.book
            BookUiState(
                loaded = currentContent != null,
                loading = showLoading && currentContent == null && !hasError,
                error = hasError && currentContent == null,
                missing = currentContent != null && detail == null,
                detail = detail,
                annotations = currentContent?.annotations.orEmpty(),
                topicNames =
                    currentContent?.topics.orEmpty().associate { topic -> topic.id to topic.name },
                topicIdsByName = topicIdsByName(currentContent?.topics.orEmpty()),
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
                readNotice = notice,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = BookUiState(highlightId = highlightId),
        )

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

    companion object {
        const val LOADING_DELAY_MILLIS = 300L
    }
}
