package page.nostos.app.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.CreationExtras
import page.nostos.app.AppContainer
import page.nostos.app.ui.screens.connect.ConnectViewModel
import page.nostos.app.ui.screens.home.HomeViewModel
import page.nostos.app.ui.screens.pairing.PairingViewModel
import page.nostos.app.ui.screens.settings.SettingsViewModel
import page.nostos.app.ui.screens.sync.SyncProgressViewModel

/** One hand-wired factory; ViewModels take explicit, testable dependencies. */
class AppViewModelFactory(
    private val container: AppContainer,
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(
        modelClass: Class<T>,
        extras: CreationExtras,
    ): T {
        val savedState: SavedStateHandle = extras.createSavedStateHandle()
        val viewModel: ViewModel =
            when {
                modelClass.isAssignableFrom(ConnectViewModel::class.java) -> {
                    ConnectViewModel(
                        gateway = container.pairingGateway,
                        savedState = savedState,
                        currentSessionOrigin = { container.currentSessionOrigin() },
                        noticeProvider = { container.currentReconnectReason() },
                    )
                }

                modelClass.isAssignableFrom(PairingViewModel::class.java) -> {
                    PairingViewModel(
                        gateway = container.pairingGateway,
                        savedState = savedState,
                        deviceNameProvider = container.deviceNames,
                        completePairing = { origin, name, token, replace, accountId ->
                            container.completePairing(origin, name, token, replace, accountId)
                        },
                        returnEvents = container.pairingReturns.events,
                        storedSession = { container.sessionStore.load() },
                        pendingChanges = { container.pendingChangesCount() },
                    )
                }

                modelClass.isAssignableFrom(SyncProgressViewModel::class.java) -> {
                    SyncProgressViewModel(
                        statusFlow = container.syncStatus,
                        onRetry = { container.requestSync() },
                    )
                }

                modelClass.isAssignableFrom(HomeViewModel::class.java) -> {
                    HomeViewModel(
                        launchState = container.launchState,
                        syncStatus = container.syncStatus,
                        onRefresh = { container.requestSync() },
                    )
                }

                modelClass.isAssignableFrom(SettingsViewModel::class.java) -> {
                    SettingsViewModel(
                        accountFlow = container.accountRepository.observeAccount(),
                        pendingFlow = container.accountRepository.observePendingChanges(),
                        syncStatusFlow = container.syncStatus,
                        launchStateFlow = container.launchState,
                        themeFlow = container.themeStore.themeMode,
                        onSyncNow = { container.requestSync() },
                        onThemeSelect = { container.themeStore.setTheme(it) },
                        onUnpair = { container.unpair() },
                    )
                }

                else -> {
                    error("Unknown ViewModel: ${modelClass.name}")
                }
            }
        @Suppress("UNCHECKED_CAST")
        return viewModel as T
    }
}
