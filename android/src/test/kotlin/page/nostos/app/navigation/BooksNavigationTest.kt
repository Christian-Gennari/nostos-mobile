package page.nostos.app.navigation

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.navigation.NavDestination
import androidx.navigation.NavDestinationBuilder
import androidx.navigation.Navigator
import androidx.navigation.NavigatorProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import page.nostos.app.R
import page.nostos.app.data.LibraryView
import page.nostos.app.testing.SampleData
import page.nostos.app.testing.TestScreenshotSurface
import page.nostos.app.ui.components.NostosNavigationBar
import page.nostos.app.ui.components.NostosNavigationRail
import page.nostos.app.ui.screens.home.HomeScreen
import page.nostos.app.ui.screens.home.HomeUiState
import page.nostos.app.ui.screens.library.LibraryScreen
import page.nostos.app.ui.screens.library.LibraryUiState
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.app.ui.util.DayPart
import page.nostos.shared.repository.LibraryFilter
import page.nostos.shared.repository.LibrarySort
import kotlin.reflect.KClass

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class BooksNavigationTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val strings: Application = RuntimeEnvironment.getApplication()

    @Navigator.Name("fake")
    private class FakeNavigator : Navigator<NavDestination>() {
        override fun createDestination(): NavDestination = NavDestination(this)
    }

    private fun destinationFor(routeClass: KClass<*>): NavDestination {
        val navigator = FakeNavigator()
        val provider = NavigatorProvider().apply { addNavigator(navigator) }
        return NavDestinationBuilder(provider.getNavigator<FakeNavigator>("fake"), routeClass, emptyMap()).build()
    }

    @Test
    fun visibleDestinationsMatchWritingsSupport() {
        assertEquals(
            listOf(TopLevelDestination.Books, TopLevelDestination.Notes, TopLevelDestination.Studio),
            TopLevelDestination.visible(showStudio = true),
        )
        assertEquals(
            listOf(TopLevelDestination.Books, TopLevelDestination.Notes),
            TopLevelDestination.visible(showStudio = false),
        )
    }

    @Test
    fun routeMatchingGroupsBooksAndStudioWithoutSubScreens() {
        val home = destinationFor(HomeRoute::class)
        val library = destinationFor(LibraryRoute::class)
        val book = destinationFor(BookRoute::class)
        val notes = destinationFor(NotesRoute::class)
        val documents = destinationFor(DocumentsRoute::class)
        val document = destinationFor(DocumentRoute::class)
        val toRead = destinationFor(ToReadRoute::class)
        val downloads = destinationFor(DownloadsRoute::class)

        assertTrue(TopLevelDestination.Books.matches(home))
        assertTrue(TopLevelDestination.Books.matches(library))
        assertTrue(TopLevelDestination.Books.matches(book))
        assertFalse(TopLevelDestination.Books.matches(notes))
        assertFalse(TopLevelDestination.Books.matches(toRead))
        assertFalse(TopLevelDestination.Books.matches(downloads))

        assertTrue(TopLevelDestination.Notes.matches(notes))
        assertFalse(TopLevelDestination.Notes.matches(home))

        assertTrue(TopLevelDestination.Studio.matches(documents))
        assertTrue(TopLevelDestination.Studio.matches(document))
        assertFalse(TopLevelDestination.Studio.matches(home))
        assertFalse(TopLevelDestination.Studio.matches(notes))
    }

    @Test
    fun resolveTopLevelTapRemembersBooksViewAndPopsOnRetap() {
        val home = destinationFor(HomeRoute::class)
        val library = destinationFor(LibraryRoute::class)
        val book = destinationFor(BookRoute::class)
        val notes = destinationFor(NotesRoute::class)
        val documents = destinationFor(DocumentsRoute::class)
        val document = destinationFor(DocumentRoute::class)

        // Entering Books from Brain restores whichever Books root view was last active.
        assertEquals(
            TopLevelTapAction.OpenBooks(BooksRootView.Library),
            resolveTopLevelTap(TopLevelDestination.Books, notes, BooksRootView.Library, overlayWasOpen = false),
        )
        assertEquals(
            TopLevelTapAction.OpenBooks(BooksRootView.Home),
            resolveTopLevelTap(TopLevelDestination.Books, notes, BooksRootView.Home, overlayWasOpen = false),
        )

        // Re-tapping Books while in Books pops Library or Book detail cleanly back to Home.
        assertEquals(
            TopLevelTapAction.Stay,
            resolveTopLevelTap(TopLevelDestination.Books, home, BooksRootView.Home, overlayWasOpen = false),
        )
        assertEquals(
            TopLevelTapAction.PopBooksToHome,
            resolveTopLevelTap(TopLevelDestination.Books, library, BooksRootView.Library, overlayWasOpen = false),
        )
        assertEquals(
            TopLevelTapAction.PopBooksToHome,
            resolveTopLevelTap(TopLevelDestination.Books, book, BooksRootView.Library, overlayWasOpen = false),
        )

        // When Ask or You was open over Library/Book/Document, tapping the active tab only dismisses it.
        assertEquals(
            TopLevelTapAction.Stay,
            resolveTopLevelTap(TopLevelDestination.Books, library, BooksRootView.Library, overlayWasOpen = true),
        )
        assertEquals(
            TopLevelTapAction.Stay,
            resolveTopLevelTap(TopLevelDestination.Books, book, BooksRootView.Home, overlayWasOpen = true),
        )
        assertEquals(
            TopLevelTapAction.Stay,
            resolveTopLevelTap(TopLevelDestination.Studio, document, BooksRootView.Home, overlayWasOpen = true),
        )

        // Re-tapping Studio while on a document pops back to Documents root.
        assertEquals(
            TopLevelTapAction.Stay,
            resolveTopLevelTap(TopLevelDestination.Studio, documents, BooksRootView.Home, overlayWasOpen = false),
        )
        assertEquals(
            TopLevelTapAction.PopStudioToDocuments,
            resolveTopLevelTap(TopLevelDestination.Studio, document, BooksRootView.Home, overlayWasOpen = false),
        )
        assertEquals(
            TopLevelTapAction.SwitchTo(TopLevelDestination.Studio),
            resolveTopLevelTap(TopLevelDestination.Studio, home, BooksRootView.Home, overlayWasOpen = false),
        )
    }

    @Test
    fun homeOffersNativeOpenLibraryLinkAndNeitherBooksScreenRendersASwitcher() {
        var openedLibrary = false
        var showLibrary by mutableStateOf(false)
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                if (!showLibrary) {
                    HomeScreen(
                        state =
                            HomeUiState(
                                loaded = true,
                                greetingDay = "Tuesday",
                                greetingPart = DayPart.Evening,
                                current = SampleData.summaries.first(),
                                hasAnyBooks = true,
                            ),
                        onConnectAgain = {},
                        onRefresh = {},
                        onOpenLibrary = {
                            openedLibrary = true
                            showLibrary = true
                        },
                        onOpenBook = { _, _ -> },
                    )
                } else {
                    LibraryScreen(
                        state =
                            LibraryUiState(
                                loaded = true,
                                books = SampleData.summaries,
                                totalCount = SampleData.summaries.size,
                                view = LibraryView.Grid,
                                sort = LibrarySort.Recent,
                                filter = LibraryFilter(),
                            ),
                        onQueryChange = {},
                        onToggleView = {},
                        onToggleOptions = {},
                        onSortSelect = {},
                        onTypeToggle = {},
                        onStatusToggle = {},
                        onDownloadedToggle = {},
                        onCollectionToggle = {},
                        onClearFilters = {},
                        onClearSearchAndFilters = {},
                        onSync = {},
                        onRetry = {},
                        onOpenBook = {},
                    )
                }
            }
        }
        composeRule.onNodeWithTag("books-view-switch").assertDoesNotExist()
        val openLibraryNode = composeRule.onNodeWithTag("home-open-library")
        openLibraryNode
            .assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        val bounds = openLibraryNode.fetchSemanticsNode().boundsInRoot
        assertTrue("Open Library link touch target must be >= 48dp", bounds.height >= 47.5f)

        openLibraryNode.performClick()
        composeRule.waitForIdle()
        assertTrue(openedLibrary)
        composeRule.onNodeWithTag("books-view-switch").assertDoesNotExist()
        composeRule.onNodeWithText(strings.getString(R.string.nav_library)).assertIsDisplayed()
    }

    @Test
    fun compactBottomBarCentersAskInFiveSlotLayoutAndHandlesHiddenStudio() {
        var showStudio by mutableStateOf(true)
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                NostosNavigationBar(
                    currentDestination = destinationFor(HomeRoute::class),
                    onSelect = {},
                    showStudio = showStudio,
                    onAskClick = {},
                    onAccountClick = {},
                )
            }
        }
        val rootCenter =
            composeRule
                .onRoot()
                .fetchSemanticsNode()
                .boundsInRoot.center.x
        val askBounds = composeRule.onNodeWithTag("nostos-nav-ask").fetchSemanticsNode().boundsInRoot
        assertEquals("Ask must sit in the center of the 5-slot phone bar", rootCenter, askBounds.center.x, 1.5f)

        composeRule.onNodeWithTag("nostos-nav-books").assertIsDisplayed()
        composeRule.onNodeWithTag("nostos-nav-notes").assertIsDisplayed()
        composeRule.onNodeWithTag("nostos-nav-ask").assertIsDisplayed()
        composeRule.onNodeWithTag("nostos-nav-studio").assertIsDisplayed()
        composeRule.onNodeWithTag("nostos-nav-account").assertIsDisplayed()

        composeRule.runOnIdle { showStudio = false }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nostos-nav-studio").assertDoesNotExist()
        composeRule.onNodeWithTag("nostos-nav-books").assertIsDisplayed()
        composeRule.onNodeWithTag("nostos-nav-notes").assertIsDisplayed()
        composeRule.onNodeWithTag("nostos-nav-ask").assertIsDisplayed()
        composeRule.onNodeWithTag("nostos-nav-account").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w840dp-h900dp-mdpi", application = Application::class)
    fun navigationRailHidesStudioWhenUnsupported() {
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                Column(modifier = Modifier.fillMaxSize()) {
                    NostosNavigationRail(
                        currentDestination = destinationFor(LibraryRoute::class),
                        onSelect = {},
                        showStudio = false,
                        onAskClick = {},
                        onAccountClick = {},
                    )
                }
            }
        }
        composeRule.onNodeWithTag("nostos-nav-books").assertIsDisplayed()
        composeRule.onNodeWithTag("nostos-nav-notes").assertIsDisplayed()
        composeRule.onNodeWithTag("nostos-nav-studio").assertDoesNotExist()
        composeRule.onNodeWithText(strings.getString(R.string.nav_books)).assertIsDisplayed()
    }
}
