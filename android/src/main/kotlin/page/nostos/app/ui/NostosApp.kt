package page.nostos.app.ui

import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import page.nostos.app.AppContainer
import page.nostos.app.LaunchState
import page.nostos.app.navigation.ConnectRoute
import page.nostos.app.navigation.HomeRoute
import page.nostos.app.navigation.LibraryRoute
import page.nostos.app.navigation.NotesRoute
import page.nostos.app.navigation.PairingRoute
import page.nostos.app.navigation.SearchRoute
import page.nostos.app.navigation.SettingsRoute
import page.nostos.app.navigation.SyncProgressRoute
import page.nostos.app.navigation.TopLevelDestination
import page.nostos.app.ui.screens.EmptyScreen
import page.nostos.app.ui.screens.connect.ConnectEvent
import page.nostos.app.ui.screens.connect.ConnectScreen
import page.nostos.app.ui.screens.connect.ConnectViewModel
import page.nostos.app.ui.screens.home.HomeScreen
import page.nostos.app.ui.screens.home.HomeViewModel
import page.nostos.app.ui.screens.pairing.PairingEvent
import page.nostos.app.ui.screens.pairing.PairingScreen
import page.nostos.app.ui.screens.pairing.PairingViewModel
import page.nostos.app.ui.screens.pairing.openPairingPage
import page.nostos.app.ui.screens.settings.SettingsEvent
import page.nostos.app.ui.screens.settings.SettingsScreen
import page.nostos.app.ui.screens.settings.SettingsViewModel
import page.nostos.app.ui.screens.sync.SyncProgressScreen
import page.nostos.app.ui.screens.sync.SyncProgressViewModel
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.app.ui.theme.isDark
import android.graphics.Color as AndroidColor

@Composable
fun NostosApp(container: AppContainer) {
    val themeMode by container.themeStore.themeMode.collectAsStateWithLifecycle()
    val launchState by container.launchState.collectAsStateWithLifecycle()
    val dark = themeMode.isDark()
    val view = LocalView.current
    SideEffect {
        val activity = view.context as? ComponentActivity
        if (activity != null) {
            val style =
                if (dark) {
                    SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                } else {
                    SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                }
            activity.enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
        }
    }
    NostosTheme(themeMode = themeMode) {
        when (val state = launchState) {
            LaunchState.Loading -> {
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .background(NostosTheme.colors.background),
                )
            }

            else -> {
                AppNavHost(container = container, launchState = state)
            }
        }
    }
}

@Composable
private fun AppNavHost(
    container: AppContainer,
    launchState: LaunchState,
) {
    val navController = rememberNavController()
    val factory = remember(container) { AppViewModelFactory(container) }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val showBottomBar =
        launchState is LaunchState.Home &&
            currentDestination != null &&
            TopLevelDestination.entries.any { currentDestination.isIn(it) }
    // The first real state fixes the graph's start destination; later launch
    // state changes navigate explicitly so a pairing/unpair never rebuilds it.
    val startDestination: Any =
        remember {
            if (launchState is LaunchState.Home) HomeRoute else ConnectRoute
        }
    val startedOnConnect = startDestination == ConnectRoute
    val navigateConnectAgain = {
        val origin = container.currentSessionOrigin()
        if (origin != null) {
            navController.navigate(
                PairingRoute(
                    originUrl = origin,
                    replaceLocalData = false,
                    httpOnly = origin.startsWith("http://", ignoreCase = true),
                ),
            )
        } else {
            navController.navigate(ConnectRoute)
        }
    }

    Scaffold(
        containerColor = NostosTheme.colors.background,
        bottomBar = {
            if (showBottomBar) {
                NostosBottomBar(
                    currentDestination = currentDestination,
                    onSelect = navController::navigateToTopLevel,
                )
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = startDestination,
            modifier = Modifier.padding(innerPadding),
        ) {
            composable<ConnectRoute> {
                val viewModel: ConnectViewModel = viewModel(factory = factory)
                val state by viewModel.state.collectAsStateWithLifecycle()
                LaunchedEffect(viewModel) {
                    viewModel.events.collect { event ->
                        when (event) {
                            is ConnectEvent.OpenPairing -> {
                                navController.navigate(
                                    PairingRoute(
                                        originUrl = event.originUrl,
                                        replaceLocalData = event.replaceLocalData,
                                        httpOnly = event.httpOnly,
                                    ),
                                )
                            }
                        }
                    }
                }
                ConnectScreen(
                    state = state,
                    onConnectCloud = viewModel::connectCloud,
                    onToggleOwnServer = viewModel::toggleOwnServer,
                    onAddressChange = viewModel::updateAddress,
                    onSubmitOwnServer = viewModel::submitAddress,
                    onContinueHttp = viewModel::confirmHttp,
                    onCancelHttp = viewModel::cancelHttp,
                    onConfirmRemoveData = viewModel::confirmRemoveData,
                    onCancelRemoveData = viewModel::cancelRemoveData,
                )
            }

            composable<PairingRoute> {
                val context = LocalContext.current
                val viewModel: PairingViewModel = viewModel(factory = factory)
                val state by viewModel.state.collectAsStateWithLifecycle()
                LaunchedEffect(viewModel) {
                    viewModel.events.collect { event ->
                        when (event) {
                            is PairingEvent.OpenPage -> {
                                openPairingPage(context, event.url)
                            }

                            PairingEvent.Approved -> {
                                navController.navigate(SyncProgressRoute) {
                                    if (startedOnConnect) {
                                        popUpTo<ConnectRoute> { inclusive = true }
                                    } else {
                                        popUpTo<HomeRoute>()
                                    }
                                }
                            }
                        }
                    }
                }
                LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
                    viewModel.onHostResumed()
                }
                PairingScreen(
                    state = state,
                    onBack = { navController.popBackStack() },
                    onDeviceNameChange = viewModel::updateDeviceName,
                    onGetCode = viewModel::startPairing,
                    onOpenPageAgain = viewModel::openPageAgain,
                    onToggleOtherDevice = viewModel::toggleOtherDevice,
                    onCheckAgain = viewModel::checkNow,
                    onRetryAccountCheck = viewModel::retryAccountCheck,
                    onRemoveDataAndContinue = viewModel::removeDataAndContinue,
                    onCancelAnotherAccount = viewModel::cancelAnotherAccount,
                    onUseAnotherServer = {
                        navController.navigate(ConnectRoute) { launchSingleTop = true }
                    },
                )
            }

            composable<SyncProgressRoute> {
                val viewModel: SyncProgressViewModel = viewModel(factory = factory)
                val state by viewModel.state.collectAsStateWithLifecycle()
                SyncProgressScreen(
                    state = state,
                    onGoHome = {
                        navController.navigate(HomeRoute) {
                            popUpTo(navController.graph.id) { inclusive = true }
                            launchSingleTop = true
                        }
                    },
                    onRetry = viewModel::retry,
                )
            }

            composable<HomeRoute> {
                val viewModel: HomeViewModel = viewModel(factory = factory)
                val state by viewModel.state.collectAsStateWithLifecycle()
                HomeScreen(
                    state = state,
                    onOpenSettings = { navController.navigate(SettingsRoute) },
                    onConnectAgain = navigateConnectAgain,
                    onRefresh = viewModel::refresh,
                )
            }

            composable<LibraryRoute> {
                EmptyScreen(
                    title = stringResource(page.nostos.app.R.string.nav_library),
                    message = stringResource(page.nostos.app.R.string.library_empty),
                )
            }

            composable<NotesRoute> {
                EmptyScreen(
                    title = stringResource(page.nostos.app.R.string.nav_notes),
                    message = stringResource(page.nostos.app.R.string.notes_empty),
                )
            }

            composable<SearchRoute> {
                EmptyScreen(
                    title = stringResource(page.nostos.app.R.string.nav_search),
                    message = stringResource(page.nostos.app.R.string.search_empty),
                )
            }

            composable<SettingsRoute> {
                val viewModel: SettingsViewModel = viewModel(factory = factory)
                val state by viewModel.state.collectAsStateWithLifecycle()
                LaunchedEffect(viewModel) {
                    viewModel.events.collect { event ->
                        when (event) {
                            SettingsEvent.Unpaired -> {
                                navController.navigate(ConnectRoute) {
                                    popUpTo(navController.graph.id) { inclusive = true }
                                    launchSingleTop = true
                                }
                            }
                        }
                    }
                }
                SettingsScreen(
                    state = state,
                    onBack = { navController.popBackStack() },
                    onConnectAgain = navigateConnectAgain,
                    onSyncNow = viewModel::syncNow,
                    onThemeSelect = viewModel::selectTheme,
                    onUnpairClicked = viewModel::unpairClicked,
                    onCancelUnpair = viewModel::cancelUnpair,
                    onSyncFirst = viewModel::syncFirstClicked,
                    onUnpairAnyway = viewModel::unpairAnywayClicked,
                )
            }
        }
    }
}

@Composable
private fun NostosBottomBar(
    currentDestination: NavDestination?,
    onSelect: (TopLevelDestination) -> Unit,
) {
    val colors = NostosTheme.colors
    Column {
        HorizontalDivider(thickness = NostosSpacing.hairline, color = colors.border)
        NavigationBar(
            containerColor = colors.surface,
            contentColor = colors.text,
        ) {
            TopLevelDestination.entries.forEach { destination ->
                val selected = currentDestination.isIn(destination)
                NavigationBarItem(
                    selected = selected,
                    onClick = { onSelect(destination) },
                    icon = {
                        Icon(
                            painter = painterResource(if (selected) destination.selectedIcon else destination.icon),
                            contentDescription = null,
                        )
                    },
                    label = {
                        Text(
                            text = stringResource(destination.label),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    },
                    colors =
                        NavigationBarItemDefaults.colors(
                            selectedIconColor = colors.text,
                            selectedTextColor = colors.text,
                            indicatorColor = colors.surfaceAlt,
                            unselectedIconColor = colors.muted,
                            unselectedTextColor = colors.muted,
                        ),
                )
            }
        }
    }
}

private fun NavDestination?.isIn(destination: TopLevelDestination): Boolean = this?.hierarchy?.any(destination.matches) == true

private fun NavController.navigateToTopLevel(destination: TopLevelDestination) {
    navigate(destination.route) {
        popUpTo(graph.findStartDestination().id) {
            saveState = true
        }
        launchSingleTop = true
        restoreState = true
    }
}
