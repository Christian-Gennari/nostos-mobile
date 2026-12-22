package page.nostos.app.ui.screens.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import page.nostos.app.LaunchState
import page.nostos.app.ReconnectReason
import page.nostos.shared.sync.SyncStatus

/** One immutable state for the Home screen. */
data class HomeUiState(
    val reconnect: ReconnectReason? = null,
    val syncing: Boolean = false,
)

class HomeViewModel(
    launchState: StateFlow<LaunchState>,
    syncStatus: StateFlow<SyncStatus>,
    private val onRefresh: () -> Unit,
) : ViewModel() {
    val state: StateFlow<HomeUiState> =
        combine(launchState, syncStatus) { launch, status ->
            HomeUiState(
                reconnect = (launch as? LaunchState.Home)?.reconnect,
                syncing = status.running,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue =
                HomeUiState(
                    reconnect = (launchState.value as? LaunchState.Home)?.reconnect,
                    syncing = syncStatus.value.running,
                ),
        )

    /** Pull to refresh: asks the container for a sync now. */
    fun refresh() {
        onRefresh()
    }
}
