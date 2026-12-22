package page.nostos.app.ui.screens.sync

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import page.nostos.shared.protocol.NostosError
import page.nostos.shared.sync.SyncStatus

/** One immutable state for the first-sync progress screen. */
data class SyncProgressUiState(
    val running: Boolean = false,
    val fetchedBooks: Int = 0,
    val totalBooks: Int? = null,
    val error: NostosError? = null,
    val done: Boolean = false,
)

class SyncProgressViewModel(
    statusFlow: StateFlow<SyncStatus>,
    private val onRetry: () -> Unit,
) : ViewModel() {
    val state: StateFlow<SyncProgressUiState> =
        statusFlow
            .map { status ->
                SyncProgressUiState(
                    running = status.running,
                    fetchedBooks = status.libraryBooksFetched,
                    totalBooks = status.libraryBooksTotal,
                    error = status.lastError?.takeIf { !status.running && it !is NostosError.Unauthorised },
                    done = !status.running && status.lastError == null && status.lastSuccessAtMillis != null,
                )
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = toState(statusFlow.value),
            )

    fun retry() {
        onRetry()
    }

    private fun toState(status: SyncStatus): SyncProgressUiState =
        SyncProgressUiState(
            running = status.running,
            fetchedBooks = status.libraryBooksFetched,
            totalBooks = status.libraryBooksTotal,
            error = status.lastError?.takeIf { !status.running && it !is NostosError.Unauthorised },
            done = !status.running && status.lastError == null && status.lastSuccessAtMillis != null,
        )
}
