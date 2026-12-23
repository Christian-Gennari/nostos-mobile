package page.nostos.app.perf

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import page.nostos.app.data.LibraryView
import page.nostos.app.testing.SampleData
import page.nostos.app.ui.screens.home.HomeHighlight
import page.nostos.app.ui.screens.home.HomeScreen
import page.nostos.app.ui.screens.home.HomeUiState
import page.nostos.app.ui.screens.library.LibraryScreen
import page.nostos.app.ui.screens.library.LibraryUiState
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.app.ui.util.DayPart
import page.nostos.shared.repository.BookSummary
import page.nostos.shared.repository.LibrarySort
import java.io.File
import java.lang.management.ManagementFactory

/**
 * Guards the 1.0 startup and interaction speed budget in CI:
 * - the Baseline Profile is present and valid ART Human-Readable Profile syntax,
 * - profileinstaller is on the release classpath,
 * - Home and Library compose 1,000 books within a CI-safe budget,
 * - rapid page-turn and scroll state updates stay within budget.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class StartupAndScrollBudgetTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun thousandBooks(): List<BookSummary> =
        (1..1_000).map { index ->
            SampleData.summaries[index % SampleData.summaries.size].copy(
                id = "book-%04d".format(index),
                title = "Performance Book %04d".format(index),
                author = "Author ${index % 37}",
                coverVersion = null,
            )
        }

    private fun homeState(books: List<BookSummary>): HomeUiState =
        HomeUiState(
            loaded = true,
            greetingDay = "Tuesday",
            greetingPart = DayPart.Evening,
            current = books.first(),
            openBooks = books.take(20),
            hasAnyBooks = true,
            highlight =
                HomeHighlight(
                    annotationId = SampleData.ANNOTATION_SILENCE,
                    bookId = books.first().id,
                    bookTitle = books.first().title,
                    author = books.first().author,
                    quote = "The growing good of the world is partly dependent on unhistoric acts.",
                    pen = "sage",
                    passage = "Finale",
                    monthName = "October",
                ),
        )

    private fun libraryState(books: List<BookSummary>): LibraryUiState =
        LibraryUiState(
            loaded = true,
            books = books,
            totalCount = books.size,
            view = LibraryView.Grid,
            sort = LibrarySort.Recent,
        )

    @Test
    fun baselineProfileIsPresentAndValidArtHrf() {
        val file = File("src/main/baseline-prof.txt")
        assertTrue("baseline profile at ${file.absolutePath}", file.isFile)
        val text = file.readText()
        assertTrue("baseline profile must not be empty", text.isNotBlank())

        val classDescriptor = Regex("^L[A-Za-z0-9_$/]+(?:\\*\\*)?;$")
        val packageWildcard = Regex("^L[A-Za-z0-9_$/]+/\\*\\*;$")
        val methodWildcard = Regex("^\\*\\*\\(\\*\\*\\)(?:\\*\\*)?$")
        val typeDescriptor = "(?:\\[*(?:[ZBSCIJFD]|L[A-Za-z0-9_$/]+;))"
        val methodDescriptor =
            Regex("^(?:<init>|<clinit>|[A-Za-z0-9_$]+)\\($typeDescriptor*\\)(?:V|$typeDescriptor)$")

        var rules = 0
        var flaggedRules = 0
        val lines = text.lines()
        for ((lineNumber, rawLine) in lines.withIndex()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val match = Regex("^([HSP]*)(L.*)$").matchEntire(line)
            assertTrue("line ${lineNumber + 1} must start with H/S/P flags and an L descriptor: $line", match != null)
            val flags = match!!.groupValues[1]
            val descriptor = match.groupValues[2]
            assertTrue("line ${lineNumber + 1} has invalid flags: $line", flags.all { it in "HSP" })
            if (flags.isNotEmpty()) flaggedRules += 1
            val arrow = descriptor.indexOf("->")
            if (arrow < 0) {
                assertTrue(
                    "line ${lineNumber + 1} is not a valid class descriptor: $line",
                    classDescriptor.matches(descriptor) || packageWildcard.matches(descriptor),
                )
            } else {
                val classPart = descriptor.substring(0, arrow)
                val methodPart = descriptor.substring(arrow + 2)
                assertTrue("line ${lineNumber + 1} has invalid class descriptor: $line", classDescriptor.matches(classPart))
                assertTrue(
                    "line ${lineNumber + 1} has invalid method descriptor: $line",
                    methodWildcard.matches(methodPart) || methodDescriptor.matches(methodPart),
                )
            }
            rules += 1
        }
        assertTrue("baseline profile needs rules", rules > 50)
        assertTrue("baseline profile needs H/S/P flagged rules", flaggedRules > 20)
        val requiredCoverage =
            listOf(
                "page/nostos/app/MainActivity",
                "page/nostos/app/ui/screens/home/HomeScreen",
                "page/nostos/app/ui/screens/library/LibraryScreen",
                "page/nostos/shared/store/NostosDatabase",
                "page/nostos/shared/repository/SearchRepository",
                "androidx/compose/runtime",
                "androidx/compose/material3",
                "androidx/room",
                "androidx/sqlite/driver/bundled",
                "okhttp3",
                "io/ktor",
                "coil3",
                "androidx/media3",
                "org/readium/r2",
            )
        for (required in requiredCoverage) {
            assertTrue("baseline profile must cover $required", text.contains(required))
        }
    }

    @Test
    fun profileInstallerIsOnTheReleaseClasspath() {
        val installer = Class.forName("androidx.profileinstaller.ProfileInstaller")
        assertTrue(installer.name.endsWith("ProfileInstaller"))
    }

    private fun measureCpuMillis(block: () -> Unit): Long {
        val threadBean = ManagementFactory.getThreadMXBean()
        val useCpuTime = threadBean.isCurrentThreadCpuTimeSupported && threadBean.isThreadCpuTimeEnabled
        val start = if (useCpuTime) threadBean.currentThreadCpuTime else System.nanoTime()
        block()
        val end = if (useCpuTime) threadBean.currentThreadCpuTime else System.nanoTime()
        return (end - start) / 1_000_000
    }

    @Test
    fun homeScreenFirstCompositionWithThousandBooksFitsBudget() {
        val books = thousandBooks()
        var state by
            mutableStateOf(
                HomeUiState(
                    loaded = true,
                    greetingDay = "Tuesday",
                    greetingPart = DayPart.Evening,
                ),
            )
        composeRule.setContent {
            NostosTheme(themeMode = ThemeMode.Light) {
                HomeScreen(
                    state = state,
                    onOpenSettings = {},
                    onConnectAgain = {},
                    onRefresh = {},
                    onOpenLibrary = {},
                    onOpenBook = { _, _ -> },
                )
            }
        }
        composeRule.waitForIdle()
        val millis =
            measureCpuMillis {
                composeRule.runOnUiThread { state = homeState(books) }
                composeRule.waitForIdle()
            }
        println("Home first composition with 1,000 books: $millis ms CPU (budget < 1000 ms)")
        assertTrue("Home first composition took $millis ms CPU, expected below 1000 ms", millis < 1_000)
    }

    @Test
    fun libraryScreenFirstCompositionWithThousandBooksFitsBudget() {
        val books = thousandBooks()
        var state by mutableStateOf(libraryState(emptyList()))
        composeRule.setContent {
            NostosTheme(themeMode = ThemeMode.Light) {
                LibraryScreen(
                    state = state,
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
        composeRule.waitForIdle()
        val millis =
            measureCpuMillis {
                composeRule.runOnUiThread { state = libraryState(books) }
                composeRule.waitForIdle()
            }
        println("Library first composition with 1,000 books: $millis ms CPU (budget < 1000 ms)")
        assertTrue("Library first composition took $millis ms CPU, expected below 1000 ms", millis < 1_000)
    }

    @Test
    fun rapidPageTurnStateUpdatesFitBudget() {
        val books = thousandBooks()
        var state by mutableStateOf(homeState(books))
        composeRule.setContent {
            NostosTheme(themeMode = ThemeMode.Light) {
                HomeScreen(
                    state = state,
                    onOpenSettings = {},
                    onConnectAgain = {},
                    onRefresh = {},
                    onOpenLibrary = {},
                    onOpenBook = { _, _ -> },
                )
            }
        }
        composeRule.waitForIdle()
        val millis =
            measureCpuMillis {
                repeat(2) { turn ->
                    val next = books[turn + 1]
                    composeRule.runOnUiThread {
                        state =
                            state.copy(
                                current = next,
                                openBooks = books.drop(turn + 2).take(20),
                                highlight = state.highlight?.copy(bookId = next.id, bookTitle = next.title),
                            )
                    }
                    composeRule.waitForIdle()
                }
            }
        println("2 rapid page-turn state updates: $millis ms CPU (budget < 500 ms)")
        assertTrue("2 page-turn updates took $millis ms CPU, expected below 500 ms", millis < 500)
    }

    @Test
    fun rapidLibraryScrollStateUpdatesFitBudget() {
        val books = thousandBooks()
        var state by mutableStateOf(libraryState(books))
        composeRule.setContent {
            NostosTheme(themeMode = ThemeMode.Light) {
                LibraryScreen(
                    state = state,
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
        composeRule.waitForIdle()
        // Warm up List/Grid composition paths so cold Robolectric classloading is outside the budget.
        composeRule.runOnUiThread { state = state.copy(view = LibraryView.List) }
        composeRule.waitForIdle()
        composeRule.runOnUiThread { state = state.copy(view = LibraryView.Grid) }
        composeRule.waitForIdle()
        val millis =
            measureCpuMillis {
                repeat(3) { step ->
                    composeRule.runOnUiThread {
                        state =
                            state.copy(
                                sort = LibrarySort.entries[step % LibrarySort.entries.size],
                                query = if (step % 2 == 0) "Performance Book 0" else "",
                                view = if (step % 3 == 0) LibraryView.List else LibraryView.Grid,
                            )
                    }
                    composeRule.waitForIdle()
                }
            }
        println("3 rapid library scroll/filter state updates: $millis ms CPU (budget < 500 ms)")
        assertTrue("3 library state updates took $millis ms CPU, expected below 500 ms", millis < 500)
    }
}
