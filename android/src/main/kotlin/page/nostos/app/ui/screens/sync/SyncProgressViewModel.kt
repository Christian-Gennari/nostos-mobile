package page.nostos.app.ui.screens.sync

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import page.nostos.shared.protocol.NostosError
import page.nostos.shared.sync.SyncStatus

/** One immutable state for the first-sync progress screen. */
data class SyncProgressUiState(
    val running: Boolean = false,
    val fetchedBooks: Int = 0,
    val totalBooks: Int? = null,
    val error: NostosError? = null,
    val done: Boolean = false,
    /** The screen stays blank for the first 300 ms, so a fast sync never flashes. */
    val showContent: Boolean = false,
    /** True when the sync finished within two seconds; the app goes to Home by itself. */
    val autoHome: Boolean = false,
)

class SyncProgressViewModel(
    statusFlow: StateFlow<SyncStatus>,
    private val onRetry: () -> Unit,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val contentDelayMillis: Long = CONTENT_DELAY_MILLIS,
    private val autoHomeWindowMillis: Long = AUTO_HOME_WINDOW_MILLIS,
) : ViewModel() {
    private val openedAt = clock()
    private val contentVisible = MutableStateFlow(false)
    private val autoHome = MutableStateFlow(false)

    init {
        viewModelScope.launch {
            delay(contentDelayMillis)
            contentVisible.value = true
        }
        viewModelScope.launch {
            statusFlow.collect { status ->
                val done = isDone(status)
                autoHome.value =
                    done &&
                    clock() - openedAt <= autoHomeWindowMillis
            }
        }
    }

    val state: StateFlow<SyncProgressUiState> =
        combine(statusFlow, contentVisible, autoHome) { status, visible, goHome ->
            val done = isDone(status)
            SyncProgressUiState(
                running = status.running,
                fetchedBooks = status.libraryBooksFetched,
                totalBooks = status.libraryBooksTotal,
                error = status.lastError?.takeIf { !status.running && it !is NostosError.Unauthorised },
                done = done,
                showContent = visible || (status.lastError != null && !status.running),
                autoHome = goHome && done,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = toInitial(statusFlow.value),
        )

    fun retry() {
        onRetry()
    }

    private fun toInitial(status: SyncStatus): SyncProgressUiState =
        SyncProgressUiState(
            running = status.running,
            fetchedBooks = status.libraryBooksFetched,
            totalBooks = status.libraryBooksTotal,
            error = status.lastError?.takeIf { !status.running && it !is NostosError.Unauthorised },
            done = isDone(status),
            showContent = status.lastError != null && !status.running,
        )

    private fun isDone(status: SyncStatus): Boolean =
        !status.running &&
            status.lastError == null &&
            status.lastSuccessAtMillis != null

    companion object {
        const val CONTENT_DELAY_MILLIS = 300L
        const val AUTO_HOME_WINDOW_MILLIS = 2_000L
    }
}
