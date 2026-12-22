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
    val matches: (NavDestination) -> Boolean,
) {
    Home(HomeRoute, R.string.nav_home, R.drawable.ic_home, { it.hasRoute<HomeRoute>() }),
    Library(LibraryRoute, R.string.nav_library, R.drawable.ic_library, { it.hasRoute<LibraryRoute>() }),
    Notes(NotesRoute, R.string.nav_notes, R.drawable.ic_notes, { it.hasRoute<NotesRoute>() }),
    Search(SearchRoute, R.string.nav_search, R.drawable.ic_search, { it.hasRoute<SearchRoute>() }),
}
