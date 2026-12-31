package page.nostos.app.ui

import android.app.Activity
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import page.nostos.app.AppContainer
import page.nostos.app.AppLaunchTarget
import page.nostos.app.LaunchState
import page.nostos.app.R
import page.nostos.app.ReconnectReason
import page.nostos.app.data.BOOK_FILE_TYPES
import page.nostos.app.data.NOSTOS_CLOUD_ACCOUNT_URL
import page.nostos.app.data.isNostosCloudOrigin
import page.nostos.app.data.saveLocalCoverJpeg
import page.nostos.app.data.stageBookFile
import page.nostos.app.navigation.AddFileBookRoute
import page.nostos.app.navigation.BookRoute
import page.nostos.app.navigation.BooksRootView
import page.nostos.app.navigation.CaptureRoute
import page.nostos.app.navigation.ConnectRoute
import page.nostos.app.navigation.DiscoverBookRoute
import page.nostos.app.navigation.DiscoverRoute
import page.nostos.app.navigation.DocumentRoute
import page.nostos.app.navigation.DocumentsRoute
import page.nostos.app.navigation.DownloadsRoute
import page.nostos.app.navigation.HomeRoute
import page.nostos.app.navigation.LibraryRoute
import page.nostos.app.navigation.NotesRoute
import page.nostos.app.navigation.PairingRoute
import page.nostos.app.navigation.PlayerRoute
import page.nostos.app.navigation.SearchRoute
import page.nostos.app.navigation.SettingsRoute
import page.nostos.app.navigation.SyncProgressRoute
import page.nostos.app.navigation.ToReadRoute
import page.nostos.app.navigation.TopLevelDestination
import page.nostos.app.navigation.TopLevelTapAction
import page.nostos.app.navigation.resolveTopLevelTap
import page.nostos.app.player.AudioPlayerScreen
import page.nostos.app.player.AudioPlayerViewModel
import page.nostos.app.player.ClipPlayerBar
import page.nostos.app.player.MiniPlayerBar
import page.nostos.app.ui.assistant.AskNostosAvailability
import page.nostos.app.ui.assistant.AskNostosContext
import page.nostos.app.ui.assistant.AskNostosHost
import page.nostos.app.ui.assistant.AskNostosViewModel
import page.nostos.app.ui.capture.AddFileBookHost
import page.nostos.app.ui.capture.CaptureHost
import page.nostos.app.ui.capture.CaptureMode
import page.nostos.app.ui.components.AccountDockProfile
import page.nostos.app.ui.components.AccountMenuSheet
import page.nostos.app.ui.components.AccountSignOutDialog
import page.nostos.app.ui.components.AdaptiveWidthClass
import page.nostos.app.ui.components.CoverSharedTransition
import page.nostos.app.ui.components.LocalBorrowedCovers
import page.nostos.app.ui.components.LocalCoverImageProvider
import page.nostos.app.ui.components.LocalCoverSharedTransition
import page.nostos.app.ui.components.LocalReducedMotion
import page.nostos.app.ui.components.NostosNavigationBar
import page.nostos.app.ui.components.NostosNavigationRail
import page.nostos.app.ui.components.ScreenMotion
import page.nostos.app.ui.components.rememberAdaptiveWidthClass
import page.nostos.app.ui.components.rememberReducedMotion
import page.nostos.app.ui.discover.DiscoverBookScreen
import page.nostos.app.ui.discover.DiscoverBookViewModel
import page.nostos.app.ui.discover.DiscoverScreen
import page.nostos.app.ui.discover.DiscoverViewModel
import page.nostos.app.ui.reader.ReaderLauncher
import page.nostos.app.ui.reader.ReaderLookupActions
import page.nostos.app.ui.reader.ReaderOpenIntent
import page.nostos.app.ui.reader.SwitchEditionOutcome
import page.nostos.app.ui.screens.book.BookPageUiActions
import page.nostos.app.ui.screens.book.BookScreen
import page.nostos.app.ui.screens.book.BookViewModel
import page.nostos.app.ui.screens.brain.BrainScreen
import page.nostos.app.ui.screens.connect.ConnectEvent
import page.nostos.app.ui.screens.connect.ConnectScreen
import page.nostos.app.ui.screens.connect.ConnectViewModel
import page.nostos.app.ui.screens.document.DocumentScreen
import page.nostos.app.ui.screens.document.DocumentViewModel
import page.nostos.app.ui.screens.document.openDocumentWebPage
import page.nostos.app.ui.screens.document.writingStudioUrl
import page.nostos.app.ui.screens.documents.DocumentActions
import page.nostos.app.ui.screens.documents.DocumentPickerHost
import page.nostos.app.ui.screens.documents.DocumentPickerViewModel
import page.nostos.app.ui.screens.documents.DocumentsScreen
import page.nostos.app.ui.screens.documents.DocumentsViewModel
import page.nostos.app.ui.screens.documents.LocalDocumentActions
import page.nostos.app.ui.screens.downloads.DownloadsScreen
import page.nostos.app.ui.screens.downloads.DownloadsViewModel
import page.nostos.app.ui.screens.home.HomeScreen
import page.nostos.app.ui.screens.home.HomeViewModel
import page.nostos.app.ui.screens.library.AdaptiveLibraryScreen
import page.nostos.app.ui.screens.library.LibraryScreen
import page.nostos.app.ui.screens.library.LibraryViewModel
import page.nostos.app.ui.screens.notes.NoteSelectionActions
import page.nostos.app.ui.screens.notes.NotesViewModel
import page.nostos.app.ui.screens.pairing.PairingEvent
import page.nostos.app.ui.screens.pairing.PairingScreen
import page.nostos.app.ui.screens.pairing.PairingViewModel
import page.nostos.app.ui.screens.pairing.openPairingPage
import page.nostos.app.ui.screens.search.SearchCommandId
import page.nostos.app.ui.screens.search.SearchScreen
import page.nostos.app.ui.screens.search.SearchViewModel
import page.nostos.app.ui.screens.settings.SettingsEvent
import page.nostos.app.ui.screens.settings.SettingsScreen
import page.nostos.app.ui.screens.settings.SettingsViewModel
import page.nostos.app.ui.screens.sync.SyncProgressScreen
import page.nostos.app.ui.screens.sync.SyncProgressViewModel
import page.nostos.app.ui.screens.toread.ToReadScreen
import page.nostos.app.ui.screens.toread.ToReadViewModel
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.app.ui.theme.isDark
import page.nostos.app.update.availableVersionName
import page.nostos.shared.auth.AccountState
import page.nostos.shared.lookup.LookupIntent
import page.nostos.shared.protocol.AssistantEvidenceReferenceWire
import page.nostos.shared.protocol.AssistantSourceReferenceWire
import page.nostos.shared.repository.BookType
import page.nostos.shared.repository.ServerFeatures
import android.graphics.Color as AndroidColor

@Composable
fun NostosApp(container: AppContainer) {
    val themeMode by container.themeStore.themeMode.collectAsStateWithLifecycle()
    val launchState by container.launchState.collectAsStateWithLifecycle()
    LaunchedEffect(container) {
        container.languageStore.refresh()
    }
    val dark = themeMode.isDark()
    val reducedMotion = rememberReducedMotion()
    val borrowedCovers by container.borrowedCovers.collectAsStateWithLifecycle()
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
        CompositionLocalProvider(
            LocalCoverImageProvider provides container.coverImageProvider,
            LocalBorrowedCovers provides borrowedCovers,
            LocalReducedMotion provides reducedMotion,
        ) {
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
}

/** Gives every screen the document actions, inside the shared cover transition. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun DocumentActionsLayout(
    actions: DocumentActions,
    content: @Composable SharedTransitionScope.() -> Unit,
) {
    CompositionLocalProvider(LocalDocumentActions provides actions) {
        SharedTransitionLayout(content = content)
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun AppNavHost(
    container: AppContainer,
    launchState: LaunchState,
) {
    val reducedMotion = LocalReducedMotion.current
    val adaptiveWidth = rememberAdaptiveWidthClass()
    val useRail = adaptiveWidth != AdaptiveWidthClass.Compact
    val navController = rememberNavController()
    val factory = remember(container) { AppViewModelFactory(container) }
    val launchTarget by container.launchTarget.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val playerState by container.playerController.state.collectAsStateWithLifecycle()
    val pendingPlayer by container.pendingPlayer.collectAsStateWithLifecycle()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    LaunchedEffect(launchTarget, launchState) {
        if (launchState !is LaunchState.Home) return@LaunchedEffect
        val target = launchTarget
        if (target == AppLaunchTarget.None) return@LaunchedEffect
        when (target) {
            AppLaunchTarget.None -> {
                return@LaunchedEffect
            }

            AppLaunchTarget.QuickNote -> {
                navController.navigate(CaptureRoute()) { launchSingleTop = true }
            }

            AppLaunchTarget.Search -> {
                navController.navigate(SearchRoute) { launchSingleTop = true }
            }

            is AppLaunchTarget.ContinueBook -> {
                val openedReader =
                    target.openReader &&
                        ReaderLauncher.isSupportedFormat(target.format) &&
                        ReaderLauncher.open(
                            context,
                            target.bookId,
                            format = target.format,
                            openIntent = target.openIntent,
                        )
                if (!openedReader) {
                    navController.navigate(BookRoute(target.bookId)) { launchSingleTop = true }
                }
            }
        }
        container.consumeLaunchTarget()
    }
    LaunchedEffect(pendingPlayer, launchState) {
        val pending = pendingPlayer ?: return@LaunchedEffect
        if (launchState !is LaunchState.Home) return@LaunchedEffect
        navController.navigate(
            PlayerRoute(
                bookId = pending.bookId,
                startSeconds = pending.startSeconds,
                openIntent = pending.openIntent.wire,
            ),
        ) { launchSingleTop = true }
        container.consumePendingPlayer()
    }
    val session by container.sessionStore.state.collectAsStateWithLifecycle()
    val writingsSupported by
        remember(container) {
            container.serverFeatures.observeSupports(ServerFeatures.WRITINGS)
        }.collectAsStateWithLifecycle(initialValue = false)
    val discoverSupported by
        remember(container) {
            container.serverFeatures.observeSupports(ServerFeatures.DISCOVER)
        }.collectAsStateWithLifecycle(initialValue = false)
    val isSignedIn = launchState is LaunchState.Home
    val visibleDestinations =
        remember(writingsSupported) {
            TopLevelDestination.visible(showStudio = writingsSupported)
        }
    val showBottomBar =
        isSignedIn &&
            currentDestination != null &&
            visibleDestinations.any { currentDestination.isIn(it) }
    val onPlayerScreen = currentDestination?.hierarchy?.any { it.hasRoute<PlayerRoute>() } == true
    val showMiniPlayer = isSignedIn && playerState.bookId != null && playerState.loaded && !onPlayerScreen
    val askViewModel: AskNostosViewModel =
        viewModel(factory = remember(container) { AskNostosViewModel.factory(container) })
    val askState by askViewModel.state.collectAsStateWithLifecycle()
    val currentTheme by container.themeStore.themeMode.collectAsStateWithLifecycle()
    val currentThemeIsDark = currentTheme.isDark()
    var askOpen by rememberSaveable { mutableStateOf(false) }
    var accountMenuOpen by rememberSaveable { mutableStateOf(false) }
    var lastBooksView by rememberSaveable { mutableStateOf(BooksRootView.Home) }
    var pickerIdsCsv by rememberSaveable { mutableStateOf("") }
    var signOutPromptPending by remember { mutableStateOf<Int?>(null) }
    var signOutBusy by remember { mutableStateOf(false) }
    val accountProfile =
        remember(session, launchState) {
            AccountDockProfile(
                origin = session?.origin,
                deviceName = session?.deviceName,
                isCloud = isNostosCloudOrigin(session?.origin),
                signedOutByServer =
                    session?.accountState == AccountState.SignedOutByServer ||
                        (launchState as? LaunchState.Home)?.reconnect == ReconnectReason.SignedOutByServer,
            )
        }
    val isHomeRoute = currentDestination?.hierarchy?.any { it.hasRoute<HomeRoute>() } == true
    val isLibraryRoute = currentDestination?.hierarchy?.any { it.hasRoute<LibraryRoute>() } == true
    val isNotesRoute = currentDestination?.hierarchy?.any { it.hasRoute<NotesRoute>() } == true
    val isSearchRoute = currentDestination?.hierarchy?.any { it.hasRoute<SearchRoute>() } == true
    val isBookRoute = currentDestination?.hierarchy?.any { it.hasRoute<BookRoute>() } == true
    LaunchedEffect(isHomeRoute, isLibraryRoute) {
        when {
            isHomeRoute -> lastBooksView = BooksRootView.Home
            isLibraryRoute -> lastBooksView = BooksRootView.Library
        }
    }
    val bookRoute =
        if (isBookRoute) {
            runCatching { backStackEntry?.toRoute<BookRoute>() }.getOrNull()
        } else {
            null
        }
    val notesRoute =
        if (isNotesRoute) {
            runCatching { backStackEntry?.toRoute<NotesRoute>() }.getOrNull()
        } else {
            null
        }
    var routeBook by remember { mutableStateOf<AskRouteBook?>(null) }
    LaunchedEffect(bookRoute?.bookId) {
        val id = bookRoute?.bookId
        routeBook =
            if (id == null) {
                null
            } else {
                container.libraryRepository.book(id)?.let { book ->
                    AskRouteBook(id = book.id, title = book.title, format = book.type.wire)
                }
            }
    }
    val showAskInDock = isSignedIn
    val askContext =
        remember(isHomeRoute, isLibraryRoute, isNotesRoute, isSearchRoute, isBookRoute, bookRoute?.bookId, routeBook, notesRoute?.topicId) {
            when {
                isBookRoute -> {
                    AskNostosContext(
                        surface = "book-detail",
                        route = "/books/${bookRoute?.bookId.orEmpty()}",
                        bookId = bookRoute?.bookId ?: routeBook?.id,
                        bookTitle = routeBook?.title,
                        bookFormat = routeBook?.format,
                    )
                }

                isNotesRoute -> {
                    val topicId = notesRoute?.topicId
                    AskNostosContext(
                        surface = "brain",
                        route = if (topicId != null) "/brain/topics/$topicId" else "/brain",
                    )
                }

                isLibraryRoute -> {
                    AskNostosContext(surface = "library", route = "/library")
                }

                isSearchRoute -> {
                    AskNostosContext(surface = "search", route = "/search")
                }

                else -> {
                    AskNostosContext(surface = "home", route = "/home")
                }
            }
        }
    val openAskNostos: (() -> Unit)? =
        if (showAskInDock) {
            {
                accountMenuOpen = false
                askViewModel.updateContext(askContext)
                askOpen = true
            }
        } else {
            null
        }
    val openAskEvidence: (AssistantEvidenceReferenceWire) -> Unit = { evidence ->
        val handle = evidence.handle
        val noteId = handle.noteId
        val bookId = handle.bookId
        when {
            bookId != null -> {
                navController.navigate(BookRoute(bookId, noteId)) { launchSingleTop = true }
            }

            noteId != null -> {
                scope.launch {
                    val annotation = runCatching { container.annotationRepository.get(noteId) }.getOrNull()
                    if (annotation != null) {
                        navController.navigate(BookRoute(annotation.bookId, noteId)) { launchSingleTop = true }
                    } else {
                        navController.navigate(NotesRoute()) { launchSingleTop = true }
                    }
                }
            }

            handle.topicId != null -> {
                navController.navigate(NotesRoute(topicId = handle.topicId)) { launchSingleTop = true }
            }

            else -> {
                navController.navigate(NotesRoute()) { launchSingleTop = true }
            }
        }
    }
    val openAskSource: (AssistantSourceReferenceWire) -> Unit = { source ->
        if (source.bookId.isNotBlank()) {
            navController.navigate(BookRoute(source.bookId)) { launchSingleTop = true }
        }
    }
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
    val openBooksView: (BooksRootView) -> Unit = { view ->
        askOpen = false
        accountMenuOpen = false
        lastBooksView = view
        when (view) {
            BooksRootView.Home -> {
                // Keep the place in a tab the reader leaves, but not a search or player opened over it.
                val leavingTab = visibleDestinations.any { currentDestination.isIn(it) }
                if (!navController.popBackStack<HomeRoute>(inclusive = false, saveState = leavingTab)) {
                    navController.navigateToRoot(HomeRoute)
                }
            }

            BooksRootView.Library -> {
                if (!navController.popBackStack<LibraryRoute>(inclusive = false, saveState = false)) {
                    navController.navigateToRoot(LibraryRoute)
                }
            }
        }
    }
    val selectTopLevel: (TopLevelDestination) -> Unit = { destination ->
        val overlayWasOpen = askOpen || accountMenuOpen
        askOpen = false
        accountMenuOpen = false
        when (
            val action =
                resolveTopLevelTap(
                    destination = destination,
                    currentDestination = currentDestination,
                    lastBooksView = lastBooksView,
                    overlayWasOpen = overlayWasOpen,
                )
        ) {
            TopLevelTapAction.Stay -> {}

            TopLevelTapAction.PopBooksToHome -> {
                lastBooksView = BooksRootView.Home
                if (!navController.popBackStack<HomeRoute>(inclusive = false, saveState = false)) {
                    navController.navigateToRoot(HomeRoute)
                }
            }

            is TopLevelTapAction.OpenBooks -> {
                openBooksView(action.view)
            }

            TopLevelTapAction.PopStudioToDocuments -> {
                if (!navController.popBackStack<DocumentsRoute>(inclusive = false, saveState = false)) {
                    navController.navigateToRoot(DocumentsRoute)
                }
            }

            is TopLevelTapAction.SwitchTo -> {
                navController.navigateToRoot(action.destination.route)
            }
        }
    }
    val navigateToHome = {
        openBooksView(BooksRootView.Home)
    }
    val navigateToLibrary = {
        openBooksView(BooksRootView.Library)
    }

    val openPlayer: () -> Unit = {
        val bookId = playerState.bookId
        if (bookId != null) {
            navController.navigate(PlayerRoute(bookId)) { launchSingleTop = true }
        }
    }
    val togglePlay = { container.playerController.togglePlayPause() }
    val closeMiniPlayer = {
        container.readAlongSession.stop()
        container.playerController.close()
    }
    val openAccountMenu: () -> Unit = {
        askOpen = false
        accountMenuOpen = true
    }
    val documentActions =
        DocumentActions(
            onOpenDocument = { id ->
                navController.navigate(DocumentRoute(id)) { launchSingleTop = true }
            },
            onKeepNotes =
                if (writingsSupported) {
                    { noteIds ->
                        if (noteIds.isNotEmpty()) pickerIdsCsv = noteIds.joinToString(",")
                    }
                } else {
                    null
                },
        )
    DocumentActionsLayout(documentActions) {
        val sharedTransitionScope = this
        Scaffold(
            containerColor = NostosTheme.colors.background,
            bottomBar = {
                if (!useRail) {
                    Column(
                        modifier = if (showBottomBar) Modifier else Modifier.navigationBarsPadding(),
                    ) {
                        if (isSignedIn) {
                            ClipPlayerBar(controller = container.clipPlayerController)
                        }
                        if (showMiniPlayer) {
                            MiniPlayerBar(
                                state = playerState,
                                onOpen = openPlayer,
                                onTogglePlay = togglePlay,
                                onClose = closeMiniPlayer,
                            )
                        }
                        AnimatedVisibility(
                            visible = showBottomBar,
                            enter = ScreenMotion.barEnter(reducedMotion),
                            exit = ScreenMotion.barExit(reducedMotion),
                        ) {
                            NostosNavigationBar(
                                currentDestination = currentDestination,
                                onSelect = selectTopLevel,
                                showStudio = writingsSupported,
                                askSelected = askOpen,
                                onAskClick = openAskNostos,
                                accountProfile = accountProfile,
                                accountSelected = accountMenuOpen,
                                onAccountClick = openAccountMenu,
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(modifier = Modifier.fillMaxSize()) {
                if (useRail && showBottomBar) {
                    NostosNavigationRail(
                        currentDestination = currentDestination,
                        onSelect = selectTopLevel,
                        showStudio = writingsSupported,
                        askSelected = askOpen,
                        onAskClick = openAskNostos,
                        accountProfile = accountProfile,
                        accountSelected = accountMenuOpen,
                        onAccountClick = openAccountMenu,
                    )
                }
                Column(
                    modifier =
                        Modifier
                            .weight(1f)
                            .fillMaxSize()
                            .padding(innerPadding),
                ) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        NavHost(
                            navController = navController,
                            startDestination = startDestination,
                            modifier = Modifier.fillMaxSize(),
                            enterTransition = { ScreenMotion.enter(reducedMotion) },
                            exitTransition = { ScreenMotion.exit(reducedMotion) },
                            popEnterTransition = { ScreenMotion.popEnter(reducedMotion) },
                            popExitTransition = { ScreenMotion.popExit(reducedMotion) },
                            predictivePopEnterTransition = { ScreenMotion.popEnter(reducedMotion) },
                            predictivePopExitTransition = { ScreenMotion.popExit(reducedMotion) },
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
                                val context = LocalContext.current
                                WithCoverTransition(sharedTransitionScope, this) {
                                    val viewModel: HomeViewModel = viewModel(factory = factory)
                                    val state by viewModel.state.collectAsStateWithLifecycle()
                                    HomeScreen(
                                        state = state,
                                        onConnectAgain = navigateConnectAgain,
                                        onRefresh = viewModel::refresh,
                                        onRetry = viewModel::retry,
                                        onOpenLibrary = navigateToLibrary,
                                        onOpenBook = { bookId, highlightId ->
                                            navController.navigate(BookRoute(bookId, highlightId))
                                        },
                                        onForeground = viewModel::onAppForeground,
                                        onContinue = { book ->
                                            if (book.type == BookType.Audiobook) {
                                                navController.navigate(PlayerRoute(book.id))
                                            } else if (book.downloaded && ReaderLauncher.isSupportedFormat(book.format)) {
                                                ReaderLauncher.open(context, book.id, format = book.format)
                                            } else {
                                                navController.navigate(BookRoute(book.id, null))
                                            }
                                        },
                                        onOpenToRead = { navController.navigate(ToReadRoute) },
                                        discoverSupported = discoverSupported,
                                        onOpenDiscover = {
                                            navController.navigate(DiscoverRoute) { launchSingleTop = true }
                                        },
                                    )
                                }
                            }

                            composable<LibraryRoute> {
                                WithCoverTransition(sharedTransitionScope, this) {
                                    val viewModel: LibraryViewModel = viewModel(factory = factory)
                                    val state by viewModel.state.collectAsStateWithLifecycle()
                                    AdaptiveLibraryScreen(
                                        onOpenBookCompact = { bookId -> navController.navigate(BookRoute(bookId)) },
                                        startPane = { paneModifier, openBook ->
                                            LibraryScreen(
                                                state = state,
                                                onQueryChange = viewModel::updateQuery,
                                                onToggleView = viewModel::toggleView,
                                                onToggleOptions = viewModel::toggleOptions,
                                                onSortSelect = viewModel::setSort,
                                                onTypeToggle = viewModel::toggleType,
                                                onStatusToggle = viewModel::toggleStatus,
                                                onDownloadedToggle = viewModel::toggleDownloaded,
                                                onCollectionToggle = viewModel::toggleCollection,
                                                onClearFilters = viewModel::clearFilters,
                                                onClearSearchAndFilters = viewModel::clearSearchAndFilters,
                                                onSync = viewModel::sync,
                                                onRetry = viewModel::retry,
                                                onOpenBook = openBook,
                                                onOpenDownloads = { navController.navigate(DownloadsRoute) },
                                                onDownloadCollection = viewModel::downloadCollection,
                                                onRemoveCollectionDownloads = viewModel::removeCollectionDownloads,
                                                onOpenToRead = { navController.navigate(ToReadRoute) },
                                                discoverSupported = discoverSupported,
                                                onOpenDiscover = {
                                                    navController.navigate(DiscoverRoute) { launchSingleTop = true }
                                                },
                                                onFavouritesToggle = viewModel::toggleFavourites,
                                                onUnsortedToggle = viewModel::toggleUnsorted,
                                                onFormatToggle = viewModel::toggleFormat,
                                                onQuickActions = viewModel::openQuickActions,
                                                onDismissQuickActions = viewModel::dismissQuickActions,
                                                onOpenQuickActionsCollections = viewModel::openBookCollections,
                                                onFavouriteChange = viewModel::setFavourite,
                                                onRatingChange = viewModel::setRating,
                                                onStatusSelect = viewModel::setReadingStatus,
                                                onSelectBook = viewModel::startSelection,
                                                onDeleteBook = viewModel::requestDeleteBook,
                                                onDismissBookCollections = viewModel::dismissBookCollections,
                                                onToggleBookCollection = viewModel::toggleBookCollection,
                                                onFinishAllEditions = viewModel::confirmFinishAllEditions,
                                                onFinishOnlyEdition = viewModel::confirmFinishOnlyEdition,
                                                onDismissFinishPrompt = viewModel::dismissFinishPrompt,
                                                onEnterSelection = viewModel::enterSelection,
                                                onToggleSelection = viewModel::toggleSelection,
                                                onLeaveSelection = viewModel::leaveSelection,
                                                onSelectAll = viewModel::selectAll,
                                                onAddSelectionToCollection = viewModel::addSelectionToCollection,
                                                onRemoveSelectionFromCollection = viewModel::removeSelectionFromCollection,
                                                onMarkSelectionFinished = viewModel::markSelectionFinished,
                                                onDeleteSelection = viewModel::requestDeleteSelection,
                                                onManageCollections = viewModel::openCollectionsSheet,
                                                onCloseCollectionsSheet = viewModel::closeCollectionsSheet,
                                                onNewCollection = { viewModel.startCreateCollection() },
                                                onAddCollectionInside = { id ->
                                                    viewModel.startCreateCollection(id)
                                                },
                                                onRenameCollection = viewModel::startRenameCollection,
                                                onMoveCollection = viewModel::startMoveCollection,
                                                onDeleteCollection = viewModel::requestDeleteCollection,
                                                onCollectionEditorNameChange = viewModel::updateCollectionEditorName,
                                                onConfirmCollectionEditor = viewModel::confirmCollectionEditor,
                                                onDismissCollectionEditor = viewModel::dismissCollectionEditor,
                                                onDismissCollectionMove = viewModel::dismissCollectionMove,
                                                onSelectCollectionMove = viewModel::confirmMoveCollection,
                                                onDismissCollectionError = viewModel::dismissCollectionError,
                                                onChooseFile = { uri ->
                                                    navController.navigate(AddFileBookRoute(uri.toString()))
                                                },
                                                onCreatePaperBook = {
                                                    navController.navigate(
                                                        CaptureRoute(initialMode = CaptureMode.Book.name),
                                                    )
                                                },
                                                onScanIsbn = {
                                                    navController.navigate(
                                                        CaptureRoute(
                                                            initialMode = CaptureMode.Book.name,
                                                            openScanner = true,
                                                        ),
                                                    )
                                                },
                                                onDismissFailure = viewModel::dismissFailure,
                                                onDismissDialog = viewModel::dismissDialog,
                                                onConfirmDialog = viewModel::confirmDialog,
                                                modifier = paneModifier,
                                            )
                                        },
                                        endPane = { bookId, onBack, openBook ->
                                            BookDestination(
                                                container = container,
                                                navController = navController,
                                                scope = scope,
                                                sharedTransitionScope = sharedTransitionScope,
                                                visibility = this,
                                                bookId = bookId,
                                                highlightId = null,
                                                onBack = onBack,
                                                onSwitchEdition = openBook,
                                                useSharedCover = false,
                                                showBack = false,
                                            )
                                        },
                                    )
                                }
                            }

                            composable<DownloadsRoute> {
                                val viewModel: DownloadsViewModel = viewModel(factory = factory)
                                val state by viewModel.state.collectAsStateWithLifecycle()
                                DownloadsScreen(
                                    state = state,
                                    onBack = { navController.popBackStack() },
                                    onWifiOnlyChange = viewModel::setWifiOnly,
                                    onDownload = viewModel::download,
                                    onPause = viewModel::pause,
                                    onResume = viewModel::resume,
                                    onCancel = viewModel::cancel,
                                    onDownloadAnyway = viewModel::downloadAnyway,
                                    onRemove = viewModel::remove,
                                    onRequestClearAll = viewModel::requestClearAll,
                                    onRequestRemoveCollection = viewModel::requestRemoveCollection,
                                    onConfirmPrompt = viewModel::confirmPrompt,
                                    onCancelPrompt = viewModel::cancelPrompt,
                                    onOpenBook = { bookId -> navController.navigate(BookRoute(bookId)) },
                                )
                            }

                            composable<DocumentsRoute> {
                                val viewModel: DocumentsViewModel = viewModel(factory = factory)
                                val state by viewModel.state.collectAsStateWithLifecycle()
                                LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
                                    viewModel.refresh()
                                }
                                DocumentsScreen(
                                    state = state,
                                    onBack = { navController.popBackStack() },
                                    onRetry = viewModel::retry,
                                    onQueryChange = viewModel::updateQuery,
                                    onClearQuery = viewModel::clearQuery,
                                    onOpenFolder = viewModel::openFolder,
                                    onOpenDocument = { id ->
                                        navController.navigate(DocumentRoute(id)) { launchSingleTop = true }
                                    },
                                    onFolderUp = { viewModel.goUp() },
                                    onDismissFailure = viewModel::dismissFailure,
                                    showRootBack = !writingsSupported,
                                )
                            }

                            composable<DocumentRoute> { entry ->
                                val route = entry.toRoute<DocumentRoute>()
                                val documentFactory =
                                    remember(container, route.writingId) {
                                        AppViewModelFactory(container, documentWritingId = route.writingId)
                                    }
                                val viewModel: DocumentViewModel =
                                    viewModel(key = "document:${route.writingId}", factory = documentFactory)
                                val state by viewModel.state.collectAsStateWithLifecycle()
                                val origin = container.currentSessionOrigin()
                                DocumentScreen(
                                    state = state,
                                    onBack = { navController.popBackStack() },
                                    onRetry = viewModel::refresh,
                                    onRemoveNote = viewModel::removeNote,
                                    onDismissFailure = viewModel::dismissFailure,
                                    onOpenNote = { note -> navController.navigate(BookRoute(note.bookId, note.noteId)) },
                                    onOpenCitation = { citation ->
                                        scope.launch {
                                            val note =
                                                citation.noteId?.let { id ->
                                                    runCatching { container.annotationRepository.get(id) }.getOrNull()
                                                }
                                            if (note != null) {
                                                navController.navigate(BookRoute(note.bookId, note.id))
                                            } else if (
                                                runCatching { container.libraryRepository.book(citation.bookId) }.getOrNull() != null
                                            ) {
                                                navController.navigate(BookRoute(citation.bookId))
                                            }
                                        }
                                    },
                                    onOpenLink = { url -> openDocumentWebPage(context, url) },
                                    onContinueInWeb =
                                        origin?.let { base ->
                                            {
                                                openDocumentWebPage(
                                                    context,
                                                    writingStudioUrl(base, route.writingId),
                                                )
                                            }
                                        },
                                )
                            }

                            composable<ToReadRoute> {
                                val viewModel: ToReadViewModel = viewModel(factory = factory)
                                val state by viewModel.state.collectAsStateWithLifecycle()
                                ToReadScreen(
                                    state = state,
                                    onBack = { navController.popBackStack() },
                                    onRetry = viewModel::retry,
                                    onAdd = viewModel::openAdd,
                                    onEdit = viewModel::openEdit,
                                    onSaveEdit = viewModel::saveEdit,
                                    onCancelEdit = viewModel::cancelEdit,
                                    onTitleChange = viewModel::updateEditTitle,
                                    onAuthorChange = viewModel::updateEditAuthor,
                                    onNotesChange = viewModel::updateEditNotes,
                                    onRecommendedByChange = viewModel::updateEditRecommendedBy,
                                    onIsbnChange = viewModel::updateEditIsbn,
                                    onNextUpChange = viewModel::updateEditNextUp,
                                    onSelectBook = viewModel::selectEditBook,
                                    onToggleNextUp = viewModel::toggleNextUp,
                                    onMoveUp = viewModel::moveUp,
                                    onMoveDown = viewModel::moveDown,
                                    onOpenEntry = { entry ->
                                        val bookId = entry.entry.bookId ?: entry.entry.linkedBookId
                                        if (bookId != null) {
                                            navController.navigate(BookRoute(bookId))
                                        } else {
                                            viewModel.openEdit(entry.entry.id)
                                        }
                                    },
                                    onDelete = viewModel::delete,
                                    onCheckOff = viewModel::checkOff,
                                    onUndoDelete = viewModel::undoDelete,
                                    onLinkSuggested = viewModel::linkSuggested,
                                    onDismissSuggestion = viewModel::dismissSuggestion,
                                    onUnlink = viewModel::unlink,
                                    onDismissFailure = viewModel::dismissFailure,
                                    onOpenAcquire = viewModel::openAcquire,
                                    onCloseAcquire = viewModel::closeAcquire,
                                    onAcquireBook = viewModel::acquireWithBook,
                                    onOpenScanner = viewModel::openEditScanner,
                                    onCloseScanner = viewModel::closeEditScanner,
                                    onBarcodeScanned = viewModel::onEditBarcodeScanned,
                                    onOpenLibraryPicker = viewModel::openLibraryPicker,
                                    onCloseLibraryPicker = viewModel::closeLibraryPicker,
                                    onPickLibraryBook = viewModel::addFromLibrary,
                                    discoverSupported = discoverSupported,
                                    onOpenDiscover = {
                                        navController.navigate(DiscoverRoute) { launchSingleTop = true }
                                    },
                                    onAddBookForAcquire = { acquire ->
                                        viewModel.closeAcquire()
                                        navController.navigate(
                                            CaptureRoute(
                                                bookTitle = acquire.title,
                                                bookAuthor = acquire.author,
                                                bookIsbn = acquire.isbn,
                                                bookPublishedDate = acquire.publishedDate,
                                                acquireEntryId = acquire.entryId,
                                            ),
                                        )
                                    },
                                )
                            }

                            composable<DiscoverRoute> {
                                if (discoverSupported) {
                                    val viewModel: DiscoverViewModel = viewModel(factory = factory)
                                    val state by viewModel.state.collectAsStateWithLifecycle()
                                    DiscoverScreen(
                                        state = state,
                                        onBack = { navController.popBackStack() },
                                        onRetry = viewModel::retry,
                                        onShowOthers = viewModel::showOthers,
                                        onOpenPick = { pick ->
                                            navController.navigate(DiscoverBookRoute(pick.title, pick.author)) {
                                                launchSingleTop = true
                                            }
                                        },
                                        onOpenCollections = viewModel::openCollections,
                                        onCloseCollections = viewModel::closeCollections,
                                        onToggleCollection = viewModel::toggleCollection,
                                        onStartOver = viewModel::startOver,
                                    )
                                } else {
                                    LaunchedEffect(Unit) { navController.popBackStack() }
                                }
                            }

                            composable<DiscoverBookRoute> { entry ->
                                val route = entry.toRoute<DiscoverBookRoute>()
                                val viewModel: DiscoverBookViewModel =
                                    viewModel(factory = discoverBookViewModelFactory(container, route))
                                val state by viewModel.state.collectAsStateWithLifecycle()
                                val context = LocalContext.current
                                DiscoverBookScreen(
                                    state = state,
                                    onBack = { navController.popBackStack() },
                                    onRetry = viewModel::refresh,
                                    onSave = viewModel::save,
                                    onOpenToRead = {
                                        navController.navigate(ToReadRoute) { launchSingleTop = true }
                                    },
                                    onFindCopy = viewModel::findCopy,
                                    onCloseCopies = viewModel::closeCopies,
                                    onGetCopy = viewModel::getCopy,
                                    onAddOwnCopy = {
                                        navController.navigate(
                                            CaptureRoute(
                                                bookTitle = state.title,
                                                bookAuthor = state.author,
                                                bookIsbn = state.ui.pick.isbn,
                                                bookPublishedDate = state.ui.pick.publishedDate,
                                            ),
                                        )
                                    },
                                    onNotForMe = { viewModel.notForMe { navController.popBackStack() } },
                                    onOpenBook = { bookId ->
                                        navController.navigate(BookRoute(bookId)) { launchSingleTop = true }
                                    },
                                    onOpenSource = { url -> openDocumentWebPage(context, url) },
                                )
                            }

                            composable<AddFileBookRoute> { entry ->
                                val route = entry.toRoute<AddFileBookRoute>()
                                AddFileBookHost(
                                    container = container,
                                    uri = route.uri.toUri(),
                                    title = stringResource(R.string.add_file_title),
                                    onBack = { navController.popBackStack() },
                                    // The new book's page shows its upload.
                                    onAdded = { bookId ->
                                        navController.navigate(BookRoute(bookId)) {
                                            popUpTo<AddFileBookRoute> { inclusive = true }
                                        }
                                    },
                                )
                            }

                            composable<CaptureRoute> { entry ->
                                val route = entry.toRoute<CaptureRoute>()
                                CaptureHost(
                                    container = container,
                                    initialText = route.initialText,
                                    initialBookTitle = route.bookTitle,
                                    initialBookAuthor = route.bookAuthor,
                                    initialBookIsbn = route.bookIsbn,
                                    initialBookPublishedDate = route.bookPublishedDate,
                                    acquireEntryId = route.acquireEntryId,
                                    initialBookId = route.initialBookId,
                                    initialPage = route.initialPage,
                                    initialMode = route.initialMode,
                                    openScanner = route.openScanner,
                                    editionOfBookId = route.editionOfBookId,
                                    onBack = { navController.popBackStack() },
                                    onSaved =
                                        if (route.acquireEntryId != null || route.editionOfBookId != null) {
                                            { navController.popBackStack() }
                                        } else {
                                            {}
                                        },
                                )
                            }

                            composable<BookRoute> { entry ->
                                val route = entry.toRoute<BookRoute>()
                                BookDestination(
                                    container = container,
                                    navController = navController,
                                    scope = scope,
                                    sharedTransitionScope = sharedTransitionScope,
                                    visibility = this,
                                    bookId = route.bookId,
                                    highlightId = route.highlightId,
                                    onBack = { navController.popBackStack() },
                                    // The book page is one place: switching editions replaces it, so Back leaves the book.
                                    onSwitchEdition = { editionId ->
                                        navController.navigate(BookRoute(editionId)) {
                                            popUpTo<BookRoute> { inclusive = true }
                                        }
                                    },
                                )
                            }

                            composable<PlayerRoute> { entry ->
                                val route = entry.toRoute<PlayerRoute>()
                                val context = LocalContext.current
                                val viewModel: AudioPlayerViewModel = viewModel(factory = factory)
                                val state by viewModel.state.collectAsStateWithLifecycle()
                                LaunchedEffect(route.bookId, route.startSeconds, route.openIntent) {
                                    // Going back to a closed player must not start the book again.
                                    if (viewModel.wasClosed()) {
                                        navController.popBackStack()
                                        return@LaunchedEffect
                                    }
                                    viewModel.open(
                                        route.bookId,
                                        route.startSeconds,
                                        if (ReaderOpenIntent.fromWire(route.openIntent) == ReaderOpenIntent.LOOKUP) {
                                            LookupIntent.Lookup
                                        } else {
                                            LookupIntent.Continue
                                        },
                                    )
                                }

                                suspend fun openEbookEdition(
                                    targetId: String,
                                    lookupLocator: String? = null,
                                    lookupPercent: Double? = null,
                                ) {
                                    container.playerController.pause()
                                    val target = container.libraryRepository.book(targetId)
                                    val local = container.libraryRepository.localFile(targetId)
                                    val lookup = state.player.lookup.isActive
                                    val openIntent =
                                        if (lookup) {
                                            ReaderOpenIntent.LOOKUP
                                        } else {
                                            ReaderOpenIntent.CONTINUE
                                        }
                                    if (local?.state == page.nostos.shared.repository.LocalFileState.Done &&
                                        target != null &&
                                        ReaderLauncher.isSupportedFormat(target.format)
                                    ) {
                                        ReaderLauncher.open(
                                            context,
                                            targetId,
                                            format = target.format,
                                            openIntent = openIntent,
                                            lookupLocator = if (lookup) lookupLocator else null,
                                            lookupPercent = if (lookup) lookupPercent else null,
                                        )
                                    } else {
                                        navController.navigate(BookRoute(targetId))
                                    }
                                }

                                suspend fun openPairedEbookFromPlayer(targetId: String) {
                                    val audioBookId = state.player.bookId ?: return
                                    val lookup = state.player.lookup.isActive
                                    val handoff =
                                        container.openPairedEbookFromPlayer(audioBookId, targetId, lookupMode = lookup)
                                            ?: return
                                    val target = container.libraryRepository.book(targetId) ?: return
                                    val local = container.libraryRepository.localFile(targetId)
                                    val openIntent =
                                        if (lookup) {
                                            ReaderOpenIntent.LOOKUP
                                        } else {
                                            ReaderOpenIntent.CONTINUE
                                        }
                                    if (local?.state == page.nostos.shared.repository.LocalFileState.Done &&
                                        ReaderLauncher.isSupportedFormat(target.format)
                                    ) {
                                        container.requestReadAlongAttach(audioBookId)
                                        if (!ReaderLauncher.open(
                                                context,
                                                targetId,
                                                format = target.format,
                                                openIntent = openIntent,
                                                lookupLocator = if (lookup) handoff.locator else null,
                                                lookupPercent = if (lookup) handoff.percent else null,
                                            )
                                        ) {
                                            container.consumePendingReadAlongAudio()
                                            navController.navigate(BookRoute(targetId))
                                        }
                                    } else {
                                        container.consumePendingReadAlongAudio()
                                        navController.navigate(BookRoute(targetId))
                                    }
                                }
                                AudioPlayerScreen(
                                    state = state,
                                    onBack = { navController.popBackStack() },
                                    onRetry = viewModel::retry,
                                    onTogglePlay = viewModel::togglePlayPause,
                                    onSeek = viewModel::seekTo,
                                    onSkipBackward = viewModel::skipBackward,
                                    onSkipForward = viewModel::skipForward,
                                    onPreviousChapter = viewModel::previousChapter,
                                    onNextChapter = viewModel::nextChapter,
                                    onChapterSelect = viewModel::selectChapter,
                                    onSpeedSelect = viewModel::setSpeed,
                                    onSleepTimerSelect = viewModel::setSleepTimer,
                                    onSleepAtChapterEnd = viewModel::setSleepAtChapterEnd,
                                    onPlayClip = { annotation ->
                                        container.playerController.pause()
                                        container.clipPlayerController.play(annotation.bookId, annotation)
                                    },
                                    onEditClip = { annotation, start, end, content, topicIds ->
                                        viewModel.editClip(annotation, start, end, content, topicIds)
                                    },
                                    onContinueReading = { targetId ->
                                        val sourceId = state.player.bookId
                                        if (sourceId != null) {
                                            scope.launch {
                                                val lookup = state.player.lookup.isActive
                                                val handoff =
                                                    container.continueInEdition(sourceId, targetId, lookupMode = lookup)
                                                if (handoff != null) {
                                                    openEbookEdition(
                                                        targetId,
                                                        lookupLocator = if (lookup) handoff.locator else null,
                                                        lookupPercent = if (lookup) handoff.percent else null,
                                                    )
                                                }
                                            }
                                        }
                                    },
                                    onChooseEdition = chooseEdition@{ targetId ->
                                        val sourceId =
                                            state.player.bookId
                                                ?: return@chooseEdition SwitchEditionOutcome.Failed
                                        val lookup = state.player.lookup.isActive
                                        val handoff =
                                            container.continueInEdition(sourceId, targetId, lookupMode = lookup)
                                                ?: return@chooseEdition SwitchEditionOutcome.PlaceNotFound
                                        if (handoff.targetType == BookType.Audiobook) {
                                            navController.navigate(
                                                PlayerRoute(
                                                    bookId = handoff.targetBookId,
                                                    startSeconds = handoff.positionSeconds,
                                                    openIntent =
                                                        if (lookup) {
                                                            ReaderOpenIntent.LOOKUP.wire
                                                        } else {
                                                            ReaderOpenIntent.CONTINUE.wire
                                                        },
                                                ),
                                            ) { launchSingleTop = true }
                                        } else {
                                            openEbookEdition(
                                                targetId,
                                                lookupLocator = if (lookup) handoff.locator else null,
                                                lookupPercent = if (lookup) handoff.percent else null,
                                            )
                                        }
                                        SwitchEditionOutcome.Opened
                                    },
                                    onOpenEditionWhereLeft = { targetId ->
                                        scope.launch {
                                            val target = container.libraryRepository.book(targetId) ?: return@launch
                                            if (target.type == BookType.Audiobook) {
                                                navController.navigate(
                                                    PlayerRoute(
                                                        bookId = targetId,
                                                        openIntent =
                                                            if (state.player.lookup.isActive) {
                                                                ReaderOpenIntent.LOOKUP.wire
                                                            } else {
                                                                ReaderOpenIntent.CONTINUE.wire
                                                            },
                                                    ),
                                                ) {
                                                    launchSingleTop = true
                                                }
                                            } else {
                                                openEbookEdition(targetId)
                                            }
                                        }
                                    },
                                    onClearClipError = viewModel::clearClipEditFailed,
                                    onDeleteClip = { annotation -> viewModel.deleteClip(annotation.id) },
                                    onOpenNote = viewModel::openNoteEditor,
                                    onNoteContentChange = viewModel::updateNoteDraftContent,
                                    onToggleNoteTopic = viewModel::toggleNoteDraftTopic,
                                    onSaveNote = viewModel::saveNoteDraft,
                                    onDismissNote = viewModel::dismissNoteEditor,
                                    onStartTimeEdit = viewModel::startTimeEdit,
                                    onTimeEditChange = viewModel::updateTimeEdit,
                                    onConfirmTimeEdit = viewModel::confirmTimeEdit,
                                    onCancelTimeEdit = viewModel::cancelTimeEdit,
                                    onRepin = viewModel::repinAtCurrentTime,
                                    onOpenPairedEbook = {
                                        val targetId =
                                            (state.ebookEdition ?: state.editions.firstOrNull { it.type == BookType.Ebook })
                                                ?.id
                                        if (targetId != null) {
                                            scope.launch { openPairedEbookFromPlayer(targetId) }
                                        }
                                    },
                                    lookupActions =
                                        ReaderLookupActions(
                                            onGoBack = viewModel::lookupGoBack,
                                            onReadFromHere = viewModel::lookupReadFromHere,
                                            onUndo = viewModel::lookupUndo,
                                            onDismissUndo = viewModel::lookupDismissUndo,
                                            onRequestReadAgain = viewModel::lookupRequestReadAgain,
                                            onCancelReadAgain = viewModel::lookupCancelReadAgain,
                                            onConfirmReadAgain = viewModel::lookupConfirmReadAgain,
                                            onContinueResumeOffer = viewModel::lookupContinueResumeOffer,
                                            onDismissResumeOffer = viewModel::lookupDismissResumeOffer,
                                        ),
                                )
                            }

                            composable<NotesRoute> { entry ->
                                val route = entry.toRoute<NotesRoute>()
                                val context = LocalContext.current
                                val notesFactory =
                                    remember(container, route) { AppViewModelFactory(container, notesTopicId = route.topicId) }
                                val viewModel: NotesViewModel = viewModel(factory = notesFactory)
                                val state by viewModel.state.collectAsStateWithLifecycle()
                                LaunchedEffect(route.topicId) {
                                    route.topicId?.let(viewModel::openTopic)
                                }
                                BrainScreen(
                                    state = state,
                                    onPlaceSelect = viewModel::setPlace,
                                    onOrderSelect = viewModel::setOrder,
                                    onGroupingSelect = viewModel::setGrouping,
                                    onBookFilterSelect = viewModel::setBookFilter,
                                    onClearListFilters = {
                                        viewModel.updateQuery("")
                                        viewModel.setBookFilter(null)
                                        viewModel.clearTopicFocus()
                                    },
                                    onQueryChange = viewModel::updateQuery,
                                    onOpenNote = { bookId, annotationId ->
                                        val entry =
                                            state.allEntries.firstOrNull { it.annotation.id == annotationId }
                                        if (
                                            entry != null &&
                                            entry.bookDownloaded &&
                                            ReaderLauncher.isSupportedFormat(entry.bookFormat)
                                        ) {
                                            ReaderLauncher.open(
                                                context,
                                                bookId,
                                                annotationId,
                                                format = entry.bookFormat,
                                                openIntent = ReaderOpenIntent.LOOKUP,
                                            )
                                        } else {
                                            navController.navigate(BookRoute(bookId, annotationId))
                                        }
                                    },
                                    onEditNote = viewModel::beginEdit,
                                    onDeleteNote = viewModel::delete,
                                    onUndoDelete = viewModel::undoDelete,
                                    onEditTextChange = viewModel::updateEditText,
                                    onUpdateEditColour = viewModel::updateEditColour,
                                    onApplyEditTopicSuggestion = viewModel::applyEditTopicSuggestion,
                                    onAddEditTopic = viewModel::addEditTopic,
                                    onRemoveEditTopic = viewModel::removeEditTopic,
                                    onSaveEdit = viewModel::saveEdit,
                                    onCancelEdit = viewModel::cancelEdit,
                                    onOpenTopic = viewModel::openTopic,
                                    onCloseTopic = viewModel::closeTopicDetail,
                                    onPlayClip = { annotation ->
                                        container.playerController.pause()
                                        container.clipPlayerController.play(annotation.bookId, annotation)
                                    },
                                    onOpenCapture = { navController.navigate(CaptureRoute()) },
                                    onOpenLibrary = navigateToLibrary,
                                    onRetry = viewModel::retry,
                                    onTopicQueryChange = viewModel::updateTopicQuery,
                                    onTopicSortSelect = viewModel::setTopicSort,
                                    onTopicKindFilterSelect = viewModel::setTopicKindFilter,
                                    onClearTopicFilters = {
                                        viewModel.updateTopicQuery("")
                                        viewModel.setTopicKindFilter(null)
                                    },
                                    onSaveTopicDescription = viewModel::saveTopicDescription,
                                    onSetTopicKind = viewModel::setTopicKind,
                                    onSelectTopicWith = viewModel::setTopicWith,
                                    onStartTriage = viewModel::startTriage,
                                    onTriageToggleTopic = viewModel::triageToggleTopic,
                                    onTriageAddTopic = viewModel::triageAddTopic,
                                    onTriageSaveAndNext = viewModel::triageSaveAndNext,
                                    onTriageSkip = viewModel::triageSkipNext,
                                    onTriagePrevious = viewModel::triagePrevious,
                                    onTriageExit = viewModel::triageExit,
                                    selection =
                                        NoteSelectionActions(
                                            onToggleSelecting = viewModel::toggleSelecting,
                                            onStartSelecting = viewModel::startSelecting,
                                            onSetSelected = viewModel::setSelected,
                                            onSelectAll = viewModel::selectAll,
                                            onAddTopic = viewModel::addTopicToSelection,
                                            onCreateTopic = viewModel::createTopicForSelection,
                                            onDeleteSelected = viewModel::deleteSelected,
                                            onLeaveSelection = viewModel::leaveSelection,
                                            onKeepInDocument =
                                                if (writingsSupported) {
                                                    {
                                                        val ids = state.selectedIds
                                                        if (ids.isNotEmpty()) pickerIdsCsv = ids.joinToString(",")
                                                    }
                                                } else {
                                                    null
                                                },
                                        ),
                                    onNoteDetailShown = viewModel::showNoteContext,
                                    onCreateEditTopic = viewModel::createEditTopic,
                                    onRenameTopic = viewModel::renameTopic,
                                    onMergeTopic = viewModel::mergeTopic,
                                    onDeleteTopic = viewModel::deleteTopic,
                                    onClearTopicFailure = viewModel::clearTopicFailure,
                                    onCreateKind = viewModel::createKind,
                                    onUpdateKind = viewModel::updateKind,
                                    onReorderKinds = viewModel::reorderKinds,
                                    onDeleteKind = viewModel::deleteKind,
                                    onSetTopicKinds = viewModel::setTopicKinds,
                                )
                            }

                            composable<SearchRoute> { entry ->
                                WithCoverTransition(sharedTransitionScope, this) {
                                    val viewModel: SearchViewModel = viewModel(factory = factory)
                                    val state by viewModel.state.collectAsStateWithLifecycle()
                                    SearchScreen(
                                        state = state,
                                        onQueryChange = viewModel::updateQuery,
                                        onSubmitSearch = viewModel::recordSearch,
                                        onRecordSearch = viewModel::recordSearch,
                                        onClearRecent = viewModel::clearRecentSearches,
                                        onRetry = viewModel::retry,
                                        onOpenBook = { bookId -> navController.navigate(BookRoute(bookId)) },
                                        onOpenNote = { bookId, annotationId ->
                                            val result =
                                                state.notes.firstOrNull {
                                                    it.hit.bookId == bookId && it.hit.id == annotationId
                                                }
                                            if (
                                                result != null &&
                                                result.bookDownloaded &&
                                                ReaderLauncher.isSupportedFormat(result.bookFormat)
                                            ) {
                                                ReaderLauncher.open(
                                                    context,
                                                    bookId,
                                                    annotationId,
                                                    format = result.bookFormat,
                                                    openIntent = ReaderOpenIntent.LOOKUP,
                                                )
                                            } else {
                                                navController.navigate(BookRoute(bookId, annotationId))
                                            }
                                        },
                                        onOpenTopic = { topicId ->
                                            navController.navigate(NotesRoute(topicId)) { launchSingleTop = true }
                                        },
                                        onBack = { navController.popBackStack() },
                                        onAskQuery =
                                            if (showAskInDock) {
                                                { query ->
                                                    accountMenuOpen = false
                                                    askViewModel.updateContext(askContext)
                                                    askViewModel.sendMessage(query)
                                                    askOpen = true
                                                }
                                            } else {
                                                null
                                            },
                                        onOpenCollection = { collectionId ->
                                            val choices = container.libraryChoicesStore.load()
                                            container.libraryChoicesStore.save(
                                                choices.copy(
                                                    filter = choices.filter.copy(collectionId = collectionId),
                                                ),
                                            )
                                            lastBooksView = BooksRootView.Library
                                            navController.navigate(LibraryRoute) {
                                                popUpTo<HomeRoute>()
                                                launchSingleTop = true
                                            }
                                        },
                                        onCommand = { command ->
                                            when (command) {
                                                SearchCommandId.AddBook -> {
                                                    navController.navigate(CaptureRoute(initialMode = "book"))
                                                }

                                                SearchCommandId.CaptureThought -> {
                                                    openAskNostos?.invoke()
                                                }

                                                SearchCommandId.SwitchTheme -> {
                                                    container.themeStore.setTheme(
                                                        if (currentThemeIsDark) ThemeMode.Light else ThemeMode.Dark,
                                                    )
                                                }

                                                SearchCommandId.GoHome -> {
                                                    navigateToHome()
                                                }

                                                SearchCommandId.GoLibrary -> {
                                                    navigateToLibrary()
                                                }

                                                SearchCommandId.GoBrain -> {
                                                    selectTopLevel(TopLevelDestination.Notes)
                                                }

                                                SearchCommandId.GoToRead -> {
                                                    navController.navigate(ToReadRoute) { launchSingleTop = true }
                                                }

                                                SearchCommandId.GoSettings -> {
                                                    navController.navigate(SettingsRoute) { launchSingleTop = true }
                                                }

                                                SearchCommandId.GoDownloads -> {
                                                    navController.navigate(DownloadsRoute) { launchSingleTop = true }
                                                }
                                            }
                                        },
                                        assistantAvailable =
                                            showAskInDock && askState.availability == AskNostosAvailability.Available,
                                    )
                                }
                            }

                            composable<SettingsRoute> {
                                val viewModel: SettingsViewModel = viewModel(factory = factory)
                                val state by viewModel.state.collectAsStateWithLifecycle()
                                LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
                                    viewModel.refreshInstallPermission()
                                }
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
                                    onOpenDownloads = { navController.navigate(DownloadsRoute) },
                                    onWifiOnlyChange = viewModel::setWifiOnlyDownloads,
                                    onPagePhotosToAiChange = viewModel::setPagePhotosToAi,
                                    onSkipBackwardSecondsSelect = viewModel::setSkipBackwardSeconds,
                                    onSkipForwardSecondsSelect = viewModel::setSkipForwardSeconds,
                                    onLanguageSelect = { language ->
                                        val changed = state.language != language
                                        viewModel.selectLanguage(language)
                                        if (changed && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                                            (context as? Activity)?.recreate()
                                        }
                                    },
                                    onOpenBilling = { openPairingPage(context, NOSTOS_CLOUD_ACCOUNT_URL) },
                                    onOpenWebSettings = { url -> openPairingPage(context, url) },
                                    onCheckForUpdates = viewModel::checkForUpdates,
                                    onDownloadUpdate = viewModel::downloadUpdate,
                                    onCancelUpdateDownload = viewModel::cancelUpdateDownload,
                                    onInstallUpdate = viewModel::installUpdate,
                                )
                            }
                        }
                    }
                    if (useRail) {
                        if (isSignedIn) {
                            ClipPlayerBar(controller = container.clipPlayerController)
                        }
                        if (showMiniPlayer) {
                            MiniPlayerBar(
                                state = playerState,
                                onOpen = openPlayer,
                                onTogglePlay = togglePlay,
                                onClose = closeMiniPlayer,
                            )
                        }
                    }
                }
            }
        }
        if (pickerIdsCsv.isNotEmpty()) {
            val ids = remember(pickerIdsCsv) { pickerIdsCsv.split(',').filter { it.isNotBlank() } }
            val pickerFactory =
                remember(container, ids) {
                    AppViewModelFactory(container, pickerNoteIds = ids)
                }
            val pickerViewModel: DocumentPickerViewModel =
                viewModel(key = "document-picker:$pickerIdsCsv", factory = pickerFactory)
            DocumentPickerHost(
                viewModel = pickerViewModel,
                onDismiss = { pickerIdsCsv = "" },
                onOpenDocument = { id ->
                    pickerIdsCsv = ""
                    navController.navigate(DocumentRoute(id)) { launchSingleTop = true }
                },
            )
        }
        if (askOpen) {
            AskNostosHost(
                viewModel = askViewModel,
                context = askContext,
                onDismiss = { askOpen = false },
                onOpenEvidence = openAskEvidence,
                onOpenSource = openAskSource,
            )
        }
        if (accountMenuOpen) {
            val updateState by container.appUpdateController.state.collectAsStateWithLifecycle()
            AccountMenuSheet(
                profile = accountProfile,
                onDismiss = { accountMenuOpen = false },
                onOpenSearch = {
                    navController.navigate(SearchRoute) { launchSingleTop = true }
                },
                onOpenSettings = {
                    navController.navigate(SettingsRoute) { launchSingleTop = true }
                },
                onOpenDownloads = {
                    navController.navigate(DownloadsRoute) { launchSingleTop = true }
                },
                onOpenBilling = {
                    openPairingPage(context, NOSTOS_CLOUD_ACCOUNT_URL)
                },
                onConnectAgain = navigateConnectAgain,
                onSignOut = {
                    scope.launch {
                        signOutPromptPending = container.pendingChangesCount()
                    }
                },
                availableUpdateVersion = updateState.availableVersionName(),
            )
        }
        val pendingForSignOut = signOutPromptPending
        if (pendingForSignOut != null) {
            AccountSignOutDialog(
                pendingChanges = pendingForSignOut,
                busy = signOutBusy,
                onDismiss = { signOutPromptPending = null },
                onOpenSettingsToSync = {
                    signOutPromptPending = null
                    navController.navigate(SettingsRoute) { launchSingleTop = true }
                },
                onConfirmSignOut = {
                    scope.launch {
                        signOutBusy = true
                        try {
                            container.unpair()
                            signOutPromptPending = null
                            navController.navigate(ConnectRoute) {
                                popUpTo(navController.graph.id) { inclusive = true }
                                launchSingleTop = true
                            }
                        } finally {
                            signOutBusy = false
                        }
                    }
                },
            )
        }
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun BookDestination(
    container: AppContainer,
    navController: NavController,
    scope: CoroutineScope,
    sharedTransitionScope: SharedTransitionScope,
    visibility: AnimatedVisibilityScope,
    bookId: String,
    highlightId: String?,
    onBack: () -> Unit,
    onSwitchEdition: (String) -> Unit,
    useSharedCover: Boolean = true,
    showBack: Boolean = true,
) {
    val context = LocalContext.current
    val route = remember(bookId, highlightId) { BookRoute(bookId, highlightId) }
    val bookFactory = remember(container, route) { AppViewModelFactory(container, bookRoute = route) }
    val viewModel: BookViewModel =
        viewModel(key = "book:$bookId:${highlightId.orEmpty()}", factory = bookFactory)
    val state by viewModel.state.collectAsStateWithLifecycle()
    val coverPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) {
                scope.launch {
                    val saved =
                        withContext(Dispatchers.IO) {
                            runCatching { saveLocalCoverJpeg(context, bookId, uri) }.getOrNull()
                        }
                    if (saved != null) viewModel.coverChosen(saved) else viewModel.coverFailed()
                }
            }
        }
    val filePicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                scope.launch {
                    val staged =
                        withContext(Dispatchers.IO) {
                            runCatching { stageBookFile(context, uri) }.getOrNull()
                        }
                    if (staged != null) viewModel.startReplaceFile(staged) else viewModel.fileStagingFailed()
                }
            }
        }
    val editionFilePicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) viewModel.addFileEdition(uri.toString())
        }
    LaunchedEffect(state.deleted) {
        if (state.deleted) onBack()
    }
    // A book added on this phone gets the server's id once it is created there.
    LaunchedEffect(state.serverBookId) {
        state.serverBookId?.let(onSwitchEdition)
    }
    val addPaperEdition = { scan: Boolean ->
        viewModel.closeAddEdition()
        state.detail?.book?.let { book ->
            navController.navigate(
                CaptureRoute(
                    bookTitle = book.title,
                    bookAuthor = book.author,
                    initialMode = CaptureMode.Book.name,
                    openScanner = scan,
                    editionOfBookId = book.id,
                ),
            ) { launchSingleTop = true }
        }
        Unit
    }
    val pageActions =
        BookPageUiActions(
            onRequestReadingStatus = viewModel::requestReadingStatus,
            onDismissReset = viewModel::dismissResetConfirm,
            onConfirmReset = viewModel::confirmResetProgress,
            onConfirmFinishAll = viewModel::confirmFinishAllEditions,
            onFinishOnly = viewModel::chooseFinishOnlyThisEdition,
            onCancelFinishPrompt = viewModel::cancelFinishPrompt,
            onSetFinishedDate = viewModel::setFinishedDate,
            onStepPaperPage = viewModel::stepPaperPage,
            onCommitPaperPage = viewModel::commitPaperPageText,
            onOpenEditDetails = viewModel::openEditDetails,
            onRate = viewModel::rate,
            onRateEdition = viewModel::rateEdition,
            onToggleFavourite = viewModel::toggleFavourite,
            onOpenReview = viewModel::openReviewEditor,
            onReviewDraftChange = viewModel::updateReviewDraft,
            onDismissReview = viewModel::dismissReviewEditor,
            onSaveReview = viewModel::saveReview,
            onClearReview = viewModel::clearReview,
            onRemoveEditionReview = viewModel::removeEditionReview,
            onEditDraftChange = viewModel::updateEditDraft,
            onSelectEditTab = viewModel::selectEditTab,
            onRevealEditField = viewModel::revealEditField,
            onRequestCloseEdit = viewModel::requestCloseEdit,
            onCancelDiscardEdit = viewModel::cancelDiscardEdit,
            onConfirmDiscardEdit = viewModel::confirmDiscardEdit,
            onSaveEdit = viewModel::saveEdit,
            onToggleEditCollection = viewModel::toggleEditCollection,
            onNewCollectionNameChange = viewModel::updateNewCollectionName,
            onCreateEditCollection = viewModel::createEditCollection,
            onFillIsbn = viewModel::fillEditFromIsbn,
            onOpenEditions = viewModel::openEditions,
            onCloseEditions = viewModel::closeEditions,
            onEditionsQueryChange = viewModel::updateEditionsQuery,
            onRetryEditionSuggestions = viewModel::retryEditionSuggestions,
            onRequestLinkEdition = viewModel::requestLinkEdition,
            onRequestUnlinkEdition = viewModel::requestUnlinkEdition,
            onCancelEditionAction = viewModel::cancelEditionAction,
            onConfirmLinkEdition = viewModel::confirmLinkEdition,
            onConfirmUnlinkEdition = viewModel::confirmUnlinkEdition,
            onDismissEditionsFailure = viewModel::dismissEditionsFailure,
            onOpenAddEdition = viewModel::openAddEdition,
            onCloseAddEdition = viewModel::closeAddEdition,
            onPickEditionFile = { editionFilePicker.launch(BOOK_FILE_TYPES) },
            onAddPaperEdition = { addPaperEdition(false) },
            onScanEdition = { addPaperEdition(true) },
            onLinkLibraryEdition = {
                viewModel.closeAddEdition()
                viewModel.openEditions()
            },
            onRequestDelete = viewModel::requestDeleteBook,
            onDismissDelete = viewModel::dismissDeleteConfirm,
            onConfirmDelete = viewModel::confirmDeleteBook,
            onRequestRemoveCover = viewModel::requestRemoveCover,
            onDismissRemoveCover = viewModel::dismissRemoveCover,
            onConfirmRemoveCover = viewModel::confirmRemoveCover,
            onChangeCover = {
                coverPicker.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                )
            },
            onRequestReplaceFile = viewModel::requestReplaceFile,
            onDismissReplaceFile = viewModel::dismissReplaceFileConfirm,
            onPickBookFile = { filePicker.launch(arrayOf("*/*")) },
            onRetryReplaceFile = viewModel::retryReplaceFile,
            onDismissLocalError = viewModel::dismissLocalError,
            onDismissFailure = viewModel::dismissFailure,
            onShowNotesFrom = viewModel::showNotesFrom,
            onEditNote = viewModel::editNote,
            onNoteTextChange = viewModel::updateNoteEditText,
            onNoteColourChange = viewModel::updateNoteEditColour,
            onNoteTopicSuggestion = viewModel::applyNoteEditTopicSuggestion,
            onNoteAddTopic = viewModel::addNoteEditTopic,
            onNoteRemoveTopic = viewModel::removeNoteEditTopic,
            onSaveNoteEdit = viewModel::saveNoteEdit,
            onCancelNoteEdit = viewModel::cancelNoteEdit,
            onDeleteNote = viewModel::deleteNote,
            onUndoNoteDelete = viewModel::undoNoteDelete,
            onAddNote = {
                navController.navigate(
                    CaptureRoute(
                        initialBookId = bookId,
                        initialPage = state.paperPage?.toString(),
                        initialMode = "note",
                    ),
                ) { launchSingleTop = true }
            },
            onAddPhotoQuote = {
                navController.navigate(
                    CaptureRoute(
                        initialBookId = bookId,
                        initialPage = state.paperPage?.toString(),
                        initialMode = "photo",
                    ),
                ) { launchSingleTop = true }
            },
        )
    val content: @Composable () -> Unit = {
        BookScreen(
            state = state,
            onBack = onBack,
            onRetry = viewModel::retry,
            onDownload = viewModel::download,
            onRead = {
                val book = state.detail?.book
                if (book != null && ReaderLauncher.isSupportedFormat(book.format)) {
                    ReaderLauncher.open(context, book.id, format = book.format)
                } else {
                    viewModel.read()
                }
            },
            onOpenBook = onSwitchEdition,
            onOpenTopic = { topicId ->
                navController.navigate(NotesRoute(topicId)) { launchSingleTop = true }
            },
            onPauseDownload = viewModel::pauseDownload,
            onResumeDownload = viewModel::resumeDownload,
            onCancelDownload = viewModel::cancelDownload,
            onRemoveDownload = viewModel::removeDownload,
            onDownloadOnMobileData = viewModel::downloadOnMobileData,
            onOpenDownloads = { navController.navigate(DownloadsRoute) },
            onListen = { id ->
                navController.navigate(PlayerRoute(id))
            },
            onPlayClip = { annotation ->
                container.playerController.pause()
                container.clipPlayerController.play(annotation.bookId, annotation)
            },
            onRepin = { annotation ->
                // The note opens in the edition it was made in, which may not be the one on screen.
                val detail = state.detail
                val format =
                    if (annotation.bookId == detail?.book?.id) {
                        detail.book.format
                    } else {
                        detail?.editions?.firstOrNull { it.id == annotation.bookId }?.format
                    }
                if (ReaderLauncher.isSupportedFormat(format)) {
                    ReaderLauncher.open(
                        context,
                        annotation.bookId,
                        annotation.id,
                        format = format,
                        openIntent = ReaderOpenIntent.LOOKUP,
                    )
                } else if (detail != null) {
                    navController.navigate(
                        PlayerRoute(bookId = annotation.bookId, openIntent = ReaderOpenIntent.LOOKUP.wire),
                    )
                }
            },
            showBack = showBack,
            actions = pageActions,
        )
    }
    if (useSharedCover) {
        WithCoverTransition(sharedTransitionScope, visibility, content)
    } else {
        content()
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun WithCoverTransition(
    sharedTransitionScope: SharedTransitionScope,
    visibility: AnimatedVisibilityScope,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalCoverSharedTransition provides CoverSharedTransition(sharedTransitionScope, visibility),
    ) {
        content()
    }
}

private fun NavDestination?.isIn(destination: TopLevelDestination): Boolean = this?.hierarchy?.any(destination.matches) == true

private data class AskRouteBook(
    val id: String,
    val title: String,
    val format: String,
)

private fun NavController.navigateToRoot(route: Any) {
    navigate(route) {
        popUpTo<HomeRoute> {
            saveState = true
        }
        launchSingleTop = true
        restoreState = true
    }
}
