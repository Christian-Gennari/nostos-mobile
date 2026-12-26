package page.nostos.app.ui.screens.search

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import page.nostos.app.R
import page.nostos.app.testing.SampleData
import page.nostos.app.testing.TestScreenshotSurface
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.shared.repository.Collection

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class SearchCommandsSemanticsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val strings = RuntimeEnvironment.getApplication()

    private var state by mutableStateOf(SearchUiState())
    private var assistantAvailable by mutableStateOf(true)
    private val commands = mutableListOf<SearchCommandId>()
    private val collections = mutableListOf<String>()
    private val asks = mutableListOf<String>()

    /** A lone ">" lists every command. */
    private val everyCommand = SearchUiState(query = ">", scope = SearchScope.Commands, term = "", searched = true)

    private fun buttonMatcher() = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)

    private fun setContent() {
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                SearchScreen(
                    state = state,
                    onQueryChange = {},
                    onSubmitSearch = {},
                    onRecordSearch = {},
                    onClearRecent = {},
                    onRetry = {},
                    onOpenBook = {},
                    onOpenNote = { _, _ -> },
                    onOpenTopic = {},
                    onAskQuery = { asks += it },
                    onOpenCollection = { collections += it },
                    onCommand = { commands += it },
                    assistantAvailable = assistantAvailable,
                )
            }
        }
    }

    @Test
    fun emptyBoxStaysShortAndTheCommandPrefixListsEveryCommand() {
        state = SearchUiState(query = "", recentSearches = listOf("Middlemarch"))
        setContent()
        composeRule.onNodeWithText(strings.getString(R.string.search_recent_heading)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.search_shortcuts_heading)).assertIsDisplayed()
        composeRule.onNodeWithText("Middlemarch").assert(buttonMatcher())
        composeRule.onNodeWithText(strings.getString(R.string.search_command_add_book)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.search_command_theme_dark)).assertDoesNotExist()

        composeRule.runOnIdle { state = everyCommand }
        composeRule.waitForIdle()

        val expected =
            listOf(
                strings.getString(R.string.search_command_add_book) to SearchCommandId.AddBook,
                strings.getString(R.string.search_command_capture) to SearchCommandId.CaptureThought,
                strings.getString(R.string.search_command_theme_dark) to SearchCommandId.SwitchTheme,
                strings.getString(R.string.nav_home) to SearchCommandId.GoHome,
                strings.getString(R.string.nav_library) to SearchCommandId.GoLibrary,
                strings.getString(R.string.nav_notes) to SearchCommandId.GoBrain,
                strings.getString(R.string.toread_title) to SearchCommandId.GoToRead,
                strings.getString(R.string.settings_title) to SearchCommandId.GoSettings,
                strings.getString(R.string.search_command_downloads) to SearchCommandId.GoDownloads,
            )
        val list = composeRule.onNode(hasScrollAction())
        for ((label, id) in expected) {
            list.performScrollToNode(hasText(label))
            val node = composeRule.onNodeWithText(label)
            node.assert(buttonMatcher())
            node.performClick()
            composeRule.runOnIdle { assertEquals(id, commands.last()) }
        }
        composeRule.runOnIdle { assertEquals(expected.map { it.second }, commands) }
    }

    @Test
    fun captureThoughtIsHiddenWithoutTheAssistant() {
        assistantAvailable = false
        state = everyCommand
        setContent()
        composeRule.onNodeWithText(strings.getString(R.string.search_command_add_book)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.search_command_capture)).assertDoesNotExist()
    }

    @Test
    fun prefixScopesShowOnlyCommandsTopicsOrBooks() {
        state = SearchUiState(query = "> theme", scope = SearchScope.Commands, term = "theme", searched = true)
        setContent()
        composeRule.onNodeWithText(strings.getString(R.string.search_command_theme_dark)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.search_command_add_book)).assertDoesNotExist()
        composeRule.onNodeWithText(strings.getString(R.string.search_command_theme_dark)).performClick()
        composeRule.runOnIdle { assertEquals(listOf(SearchCommandId.SwitchTheme), commands) }

        composeRule.runOnIdle {
            state =
                SearchUiState(
                    query = "# att",
                    scope = SearchScope.Topics,
                    term = "att",
                    searched = true,
                    topics = listOf(SampleData.topics.first { it.name == "Attention" }),
                )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(strings.getString(R.string.search_group_topics)).assertIsDisplayed()
        composeRule.onNodeWithText("Attention").assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.search_group_books)).assertDoesNotExist()
        composeRule.onNodeWithText(strings.getString(R.string.search_group_notes)).assertDoesNotExist()
        composeRule.onNodeWithText(strings.getString(R.string.search_group_commands)).assertDoesNotExist()

        composeRule.runOnIdle {
            state =
                SearchUiState(
                    query = "@ med",
                    scope = SearchScope.Books,
                    term = "med",
                    searched = true,
                    books = listOf(SampleData.summaries.first { it.title == "Meditations" }),
                )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(strings.getString(R.string.search_group_books)).assertIsDisplayed()
        composeRule.onNodeWithText("Meditations").assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.search_group_topics)).assertDoesNotExist()
        composeRule.onNodeWithText(strings.getString(R.string.search_group_commands)).assertDoesNotExist()
    }

    @Test
    fun noMatchingCommandsShowsItsOwnEmptyMessage() {
        state =
            SearchUiState(
                query = "> zzzz",
                scope = SearchScope.Commands,
                term = "zzzz",
                searched = true,
            )
        setContent()
        composeRule
            .onNodeWithText(strings.getString(R.string.search_no_matches_commands_body, "zzzz"))
            .assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.search_ask_nostos, "zzzz")).assertDoesNotExist()
    }

    @Test
    fun collectionsAppearAndOpenTheLibraryWithThatCollection() {
        state =
            SearchUiState(
                query = "classics",
                term = "classics",
                searched = true,
                collections = listOf(Collection(SampleData.COLLECTION_CLASSICS, "Classics", null)),
            )
        setContent()
        composeRule.onNodeWithText(strings.getString(R.string.search_group_collections)).assertIsDisplayed()
        val row = composeRule.onNodeWithText("Classics")
        row.assertIsDisplayed()
        row.performClick()
        composeRule.runOnIdle { assertEquals(listOf(SampleData.COLLECTION_CLASSICS), collections) }
        composeRule.onNodeWithText(strings.getString(R.string.search_group_commands)).assertDoesNotExist()
    }

    @Test
    fun askFallbackAppearsOnlyForAllScopeNoMatches() {
        state = SearchUiState(query = "zzzz", term = "zzzz", searched = true)
        setContent()
        val ask = composeRule.onNodeWithText(strings.getString(R.string.search_ask_nostos, "zzzz"))
        ask.assertIsDisplayed().performClick()
        composeRule.runOnIdle { assertEquals(listOf("zzzz"), asks) }

        composeRule.runOnIdle {
            state =
                SearchUiState(
                    query = "# zzzz",
                    scope = SearchScope.Topics,
                    term = "zzzz",
                    searched = true,
                )
        }
        composeRule.waitForIdle()
        composeRule
            .onNodeWithText(strings.getString(R.string.search_no_matches_topics_body, "zzzz"))
            .assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.search_ask_nostos, "zzzz")).assertDoesNotExist()
        assertTrue(asks.size == 1)
    }
}
