package page.nostos.app.navigation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import page.nostos.app.R

/** The four places at the bottom of the app. */
enum class TopLevelDestination(
    val route: Any,
    @StringRes val label: Int,
    @DrawableRes val icon: Int,
    @DrawableRes val selectedIcon: Int,
    val matches: (NavDestination) -> Boolean,
) {
    Home(HomeRoute, R.string.nav_home, R.drawable.ic_home, R.drawable.ic_home_filled, { it.hasRoute<HomeRoute>() }),
    Library(
        LibraryRoute,
        R.string.nav_library,
        R.drawable.ic_library,
        R.drawable.ic_library_filled,
        { it.hasRoute<LibraryRoute>() || it.hasRoute<BookRoute>() },
    ),
    Notes(
        NotesRoute(),
        R.string.nav_notes,
        R.drawable.ic_notes,
        R.drawable.ic_notes_filled,
        { it.hasRoute<NotesRoute>() },
    ),
    Search(
        SearchRoute,
        R.string.nav_search,
        R.drawable.ic_search,
        R.drawable.ic_search_filled,
        { it.hasRoute<SearchRoute>() },
    ),
}
