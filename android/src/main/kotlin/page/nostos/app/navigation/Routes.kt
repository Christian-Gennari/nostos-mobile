package page.nostos.app.navigation

import kotlinx.serialization.Serializable

@Serializable
data object ConnectRoute

@Serializable
data class PairingRoute(
    val originUrl: String,
    val replaceLocalData: Boolean = false,
    val httpOnly: Boolean = false,
)

@Serializable
data object SyncProgressRoute

@Serializable
data object HomeRoute

@Serializable
data object LibraryRoute

@Serializable
data object NotesRoute

@Serializable
data object SearchRoute

@Serializable
data object SettingsRoute
