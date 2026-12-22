package page.nostos.app.ui.screens.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import page.nostos.app.LaunchState
import page.nostos.app.ReconnectReason
import page.nostos.shared.sync.SyncStatus

/** One immutable state for the Home screen. */
data class HomeUiState(
    val reconnect: ReconnectReason? = null,
    val syncing: Boolean = false,
    val refreshing: Boolean = false,
)

class HomeViewModel(
    launchState: StateFlow<LaunchState>,
    private val syncStatus: StateFlow<SyncStatus>,
    private val onRefresh: () -> Unit,
) : ViewModel() {
    private val pulled = MutableStateFlow(false)

    init {
        viewModelScope.launch {
            syncStatus.collect { status ->
                if (!status.running) pulled.value = false
            }
        }
    }

    val state: StateFlow<HomeUiState> =
        combine(launchState, syncStatus, pulled) { launch, status, isPulled ->
            HomeUiState(
                reconnect = (launch as? LaunchState.Home)?.reconnect,
                syncing = status.running,
                refreshing = status.running && isPulled,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue =
                HomeUiState(
                    reconnect = (launchState.value as? LaunchState.Home)?.reconnect,
                    syncing = syncStatus.value.running,
                    refreshing = syncStatus.value.running && pulled.value,
                ),
        )

    /** Pull to refresh: shows the pull spinner and asks the container for a sync now. */
    fun refresh() {
        pulled.value = true
        onRefresh()
    }
}
