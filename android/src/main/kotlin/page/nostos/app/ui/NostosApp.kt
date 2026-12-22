package page.nostos.app.ui

import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.navigation.NavController
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import page.nostos.app.navigation.HomeRoute
import page.nostos.app.navigation.LibraryRoute
import page.nostos.app.navigation.NotesRoute
import page.nostos.app.navigation.SearchRoute
import page.nostos.app.navigation.TopLevelDestination
import page.nostos.app.ui.screens.HomeScreen
import page.nostos.app.ui.screens.LibraryScreen
import page.nostos.app.ui.screens.NotesScreen
import page.nostos.app.ui.screens.SearchScreen
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme

@Composable
fun NostosApp() {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination

    Scaffold(
        bottomBar = {
            NostosBottomBar(
                currentDestination = currentDestination,
                onSelect = navController::navigateToTopLevel,
            )
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = HomeRoute,
            modifier = Modifier.padding(innerPadding),
        ) {
            composable<HomeRoute> { HomeScreen() }
            composable<LibraryRoute> { LibraryScreen() }
            composable<NotesRoute> { NotesScreen() }
            composable<SearchRoute> { SearchScreen() }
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
                            style =
                                MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                ),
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
