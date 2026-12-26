package page.nostos.app.navigation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import page.nostos.app.R

/** Root views inside the unified Books destination. */
enum class BooksRootView {
    Home,
    Library,
    ;

    val route: Any
        get() =
            when (this) {
                Home -> HomeRoute
                Library -> LibraryRoute
            }
}

/**
 * The primary tab places in the dock, alongside Ask and You:
 * Books (Home + Library), Brain (Notes), and Studio (Documents when supported).
 */
enum class TopLevelDestination(
    val route: Any,
    @StringRes val label: Int,
    @DrawableRes val icon: Int,
    @DrawableRes val selectedIcon: Int,
    val matches: (NavDestination) -> Boolean,
) {
    Books(
        route = HomeRoute,
        label = R.string.nav_books,
        icon = R.drawable.ic_library,
        selectedIcon = R.drawable.ic_library_filled,
        matches = {
            it.hasRoute<HomeRoute>() ||
                it.hasRoute<LibraryRoute>() ||
                it.hasRoute<BookRoute>()
        },
    ),
    Notes(
        route = NotesRoute(),
        label = R.string.nav_notes,
        icon = R.drawable.ic_brain,
        selectedIcon = R.drawable.ic_brain_filled,
        matches = { it.hasRoute<NotesRoute>() },
    ),
    Studio(
        route = DocumentsRoute,
        label = R.string.nav_studio,
        icon = R.drawable.ic_pen_nib,
        selectedIcon = R.drawable.ic_pen_nib_filled,
        matches = {
            it.hasRoute<DocumentsRoute>() ||
                it.hasRoute<DocumentRoute>()
        },
    ),
    ;

    companion object {
        /** Visible dock destinations, omitting Studio when the paired server lacks writings. */
        fun visible(showStudio: Boolean): List<TopLevelDestination> =
            if (showStudio) {
                entries
            } else {
                entries.filter { it != Studio }
            }
    }
}

/** The concrete navigation action produced by tapping a top-level dock destination. */
sealed interface TopLevelTapAction {
    /** Overlay dismissed or already at the destination's root. */
    data object Stay : TopLevelTapAction

    /** Re-tap inside Books (Library or a deeper book screen): return cleanly to Home. */
    data object PopBooksToHome : TopLevelTapAction

    /** Enter Books from another section using the user's last remembered Books view. */
    data class OpenBooks(
        val view: BooksRootView,
    ) : TopLevelTapAction

    /** Re-tap inside Studio (a deeper document screen): return cleanly to Documents. */
    data object PopStudioToDocuments : TopLevelTapAction

    /** Switch to another top-level destination root. */
    data class SwitchTo(
        val destination: TopLevelDestination,
    ) : TopLevelTapAction
}

/** Resolves what tapping [destination] in the dock should do given the current destination. */
fun resolveTopLevelTap(
    destination: TopLevelDestination,
    currentDestination: NavDestination?,
    lastBooksView: BooksRootView,
    overlayWasOpen: Boolean,
): TopLevelTapAction {
    val inBooks = currentDestination?.hierarchy?.any(TopLevelDestination.Books.matches) == true
    val onHome = currentDestination?.hierarchy?.any { it.hasRoute<HomeRoute>() } == true
    val inStudio = currentDestination?.hierarchy?.any(TopLevelDestination.Studio.matches) == true
    val onDocuments = currentDestination?.hierarchy?.any { it.hasRoute<DocumentsRoute>() } == true
    val inNotes = currentDestination?.hierarchy?.any(TopLevelDestination.Notes.matches) == true

    return when (destination) {
        TopLevelDestination.Books -> {
            when {
                inBooks && overlayWasOpen -> TopLevelTapAction.Stay
                inBooks && onHome -> TopLevelTapAction.Stay
                inBooks -> TopLevelTapAction.PopBooksToHome
                else -> TopLevelTapAction.OpenBooks(lastBooksView)
            }
        }

        TopLevelDestination.Studio -> {
            when {
                inStudio && overlayWasOpen -> TopLevelTapAction.Stay
                inStudio && onDocuments -> TopLevelTapAction.Stay
                inStudio -> TopLevelTapAction.PopStudioToDocuments
                else -> TopLevelTapAction.SwitchTo(TopLevelDestination.Studio)
            }
        }

        TopLevelDestination.Notes -> {
            if (inNotes) {
                TopLevelTapAction.Stay
            } else {
                TopLevelTapAction.SwitchTo(TopLevelDestination.Notes)
            }
        }
    }
}
