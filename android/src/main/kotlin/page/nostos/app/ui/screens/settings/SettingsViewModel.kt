package page.nostos.app.ui.screens.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import page.nostos.app.LaunchState
import page.nostos.app.ReconnectReason
import page.nostos.app.data.AppLanguage
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.app.update.AppReleaseInfo
import page.nostos.app.update.AppUpdateState
import page.nostos.shared.protocol.NostosError
import page.nostos.shared.repository.AccountInfo
import page.nostos.shared.sync.SyncStatus

sealed interface UnpairPrompt {
    data object Confirm : UnpairPrompt

    data class PendingChanges(
        val count: Int,
    ) : UnpairPrompt

    data object Syncing : UnpairPrompt

    data class SyncFailed(
        val error: NostosError,
        val count: Int,
    ) : UnpairPrompt

    data object Unpairing : UnpairPrompt
}

/** One immutable state for the Settings screen. */
data class SettingsUiState(
    val account: AccountInfo? = null,
    val pendingChanges: Int = 0,
    val syncing: Boolean = false,
    val lastSyncError: NostosError? = null,
    val reconnect: ReconnectReason? = null,
    val theme: ThemeMode = ThemeMode.System,
    val language: AppLanguage = AppLanguage.System,
    val wifiOnlyDownloads: Boolean = true,
    val skipBackwardSeconds: Int = 30,
    val skipForwardSeconds: Int = 30,
    /** Whether page photos may go to the AI service; null when the server cannot read them. */
    val pagePhotosToAi: Boolean? = null,
    val prompt: UnpairPrompt? = null,
    val webSettings: List<WebSettingsLink> = emptyList(),
    val feedbackUrl: String? = null,
    val showUpdates: Boolean = false,
    val updateState: AppUpdateState = AppUpdateState.Idle,
)

sealed interface SettingsEvent {
    data object Unpaired : SettingsEvent
}

class SettingsViewModel(
    accountFlow: Flow<AccountInfo?>,
    pendingFlow: Flow<Int>,
    syncStatusFlow: StateFlow<SyncStatus>,
    private val launchStateFlow: StateFlow<LaunchState>,
    private val themeFlow: StateFlow<ThemeMode>,
    private val onSyncNow: () -> Unit,
    private val onThemeSelect: (ThemeMode) -> Unit,
    private val onUnpair: suspend () -> Unit,
    private val wifiOnlyFlow: StateFlow<Boolean> = MutableStateFlow(true),
    private val onWifiOnlyChange: (Boolean) -> Unit = {},
    private val skipBackwardFlow: StateFlow<Int> = MutableStateFlow(30),
    private val onSkipBackwardChange: (Int) -> Unit = {},
    private val skipForwardFlow: StateFlow<Int> = MutableStateFlow(30),
    private val onSkipForwardChange: (Int) -> Unit = {},
    private val languageFlow: StateFlow<AppLanguage> = MutableStateFlow(AppLanguage.System),
    private val onLanguageSelect: (AppLanguage) -> Unit = {},
    private val updateStateFlow: StateFlow<AppUpdateState>? = null,
    private val onCheckForUpdates: () -> Unit = {},
    private val onDownloadUpdate: (AppReleaseInfo) -> Unit = {},
    private val onCancelUpdateDownload: () -> Unit = {},
    private val onInstallUpdate: () -> Unit = {},
    private val onRefreshInstallPermission: () -> Unit = {},
    pagePhotosFlow: Flow<Boolean?> = flowOf(null),
    private val onPagePhotosChange: (Boolean) -> Unit = {},
) : ViewModel() {
    private val prompt = MutableStateFlow<UnpairPrompt?>(null)
    private val mutableEvents = MutableSharedFlow<SettingsEvent>(extraBufferCapacity = 1)
    val events: SharedFlow<SettingsEvent> = mutableEvents.asSharedFlow()

    private var awaitingUnpairSync = false
    private var sawSyncRunning = false
    private var latestPending = 0
    private var latestStatus = syncStatusFlow.value

    val state: StateFlow<SettingsUiState> =
        combine(
            accountFlow,
            pendingFlow,
            syncStatusFlow,
            launchStateFlow,
            prompt,
        ) { account, pending, status, launch, promptNow ->
            SettingsUiState(
                account = account,
                pendingChanges = pending,
                syncing = status.running,
                lastSyncError = status.lastError,
                reconnect = (launch as? LaunchState.Home)?.reconnect,
                theme = themeFlow.value,
                prompt = promptNow,
                webSettings = webSettingsLinks(account?.origin),
                feedbackUrl = feedbackUrl(account?.origin),
            )
        }.combine(themeFlow) { settingsState, theme ->
            settingsState.copy(theme = theme)
        }.combine(wifiOnlyFlow) { settingsState, wifiOnly ->
            settingsState.copy(wifiOnlyDownloads = wifiOnly)
        }.combine(skipBackwardFlow) { settingsState, seconds ->
            settingsState.copy(skipBackwardSeconds = seconds)
        }.combine(skipForwardFlow) { settingsState, seconds ->
            settingsState.copy(skipForwardSeconds = seconds)
        }.combine(languageFlow) { settingsState, language ->
            settingsState.copy(language = language)
        }.combine(pagePhotosFlow) { settingsState, allowed ->
            settingsState.copy(pagePhotosToAi = allowed)
        }.combine(updateStateFlow ?: MutableStateFlow(AppUpdateState.Idle)) { settingsState, updateState ->
            settingsState.copy(
                showUpdates = updateStateFlow != null,
                updateState = updateState,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue =
                SettingsUiState(
                    theme = themeFlow.value,
                    language = languageFlow.value,
                    wifiOnlyDownloads = wifiOnlyFlow.value,
                    skipBackwardSeconds = skipBackwardFlow.value,
                    skipForwardSeconds = skipForwardFlow.value,
                    reconnect = (launchStateFlow.value as? LaunchState.Home)?.reconnect,
                    syncing = syncStatusFlow.value.running,
                    lastSyncError = syncStatusFlow.value.lastError,
                    prompt = prompt.value,
                    showUpdates = updateStateFlow != null,
                    updateState = updateStateFlow?.value ?: AppUpdateState.Idle,
                ),
        )

    init {
        viewModelScope.launch {
            combine(syncStatusFlow, pendingFlow) { status, pending -> status to pending }
                .collect { (status, pending) ->
                    latestStatus = status
                    latestPending = pending
                    if (!awaitingUnpairSync) return@collect
                    if (status.running) {
                        sawSyncRunning = true
                    } else if (sawSyncRunning) {
                        finishSyncBeforeUnpair(status, pending)
                    }
                }
        }
    }

    fun syncNow() {
        onSyncNow()
    }

    fun selectTheme(mode: ThemeMode) {
        onThemeSelect(mode)
    }

    fun selectLanguage(language: AppLanguage) {
        if (languageFlow.value == language) return
        onLanguageSelect(language)
    }

    fun setWifiOnlyDownloads(enabled: Boolean) {
        onWifiOnlyChange(enabled)
    }

    fun setPagePhotosToAi(allowed: Boolean) {
        onPagePhotosChange(allowed)
    }

    fun setSkipBackwardSeconds(seconds: Int) {
        onSkipBackwardChange(seconds)
    }

    fun setSkipForwardSeconds(seconds: Int) {
        onSkipForwardChange(seconds)
    }

    fun checkForUpdates() {
        onCheckForUpdates()
    }

    fun downloadUpdate(release: AppReleaseInfo) {
        onDownloadUpdate(release)
    }

    fun cancelUpdateDownload() {
        onCancelUpdateDownload()
    }

    fun installUpdate() {
        onInstallUpdate()
    }

    fun refreshInstallPermission() {
        onRefreshInstallPermission()
    }

    fun unpairClicked() {
        if (prompt.value is UnpairPrompt.Unpairing) return
        prompt.value =
            if (latestPending > 0) {
                UnpairPrompt.PendingChanges(latestPending)
            } else {
                UnpairPrompt.Confirm
            }
    }

    fun cancelUnpair() {
        if (prompt.value == UnpairPrompt.Unpairing) return
        awaitingUnpairSync = false
        sawSyncRunning = false
        prompt.value = null
    }

    fun syncFirstClicked() {
        if (prompt.value !is UnpairPrompt.PendingChanges && prompt.value !is UnpairPrompt.SyncFailed) return
        val launch = launchStateFlow.value
        if (launch !is LaunchState.Home || launch.reconnect != null) {
            prompt.value = UnpairPrompt.SyncFailed(NostosError.Unauthorised, latestPending)
            return
        }
        awaitingUnpairSync = true
        sawSyncRunning = false
        prompt.value = UnpairPrompt.Syncing
        onSyncNow()
    }

    fun unpairAnywayClicked() {
        if (prompt.value == UnpairPrompt.Unpairing) return
        awaitingUnpairSync = false
        sawSyncRunning = false
        prompt.value = UnpairPrompt.Unpairing
        performUnpair()
    }

    private fun finishSyncBeforeUnpair(
        status: SyncStatus,
        pending: Int,
    ) {
        if (!awaitingUnpairSync) return
        awaitingUnpairSync = false
        sawSyncRunning = false
        if (pending == 0 && status.lastError == null) {
            prompt.value = UnpairPrompt.Unpairing
            performUnpair()
        } else {
            prompt.value =
                UnpairPrompt.SyncFailed(
                    error = status.lastError ?: NostosError.LocalFailure(),
                    count = pending,
                )
        }
    }

    private fun performUnpair() {
        viewModelScope.launch {
            try {
                onUnpair()
                mutableEvents.emit(SettingsEvent.Unpaired)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Throwable) {
                awaitingUnpairSync = false
                prompt.value = UnpairPrompt.SyncFailed(NostosError.LocalFailure(error), latestPending)
            }
        }
    }
}
