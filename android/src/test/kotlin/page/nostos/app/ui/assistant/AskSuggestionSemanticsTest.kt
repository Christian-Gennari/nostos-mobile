package page.nostos.app.ui.assistant

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
import page.nostos.app.testing.TestScreenshotSurface
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.shared.protocol.AssistantSuggestionWire

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class AskSuggestionSemanticsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val strings = RuntimeEnvironment.getApplication()
    private val solitude = AssistantSuggestionWire("topic", "Solitude", "Repeated in this note", "topic-1", "note-1")
    private val memory = AssistantSuggestionWire("topic", "Memory", "Also appears", "topic-2", "note-1")

    private fun assistant(
        suggestions: List<AssistantSuggestionWire> = listOf(solitude, memory),
        outcome: AskSuggestionOutcome? = null,
    ): AskNostosItem.Assistant =
        AskNostosItem.Assistant(
            id = "a1",
            turnId = "t1",
            reply = "Where does this belong?",
            suggestions = suggestions,
            suggestionOutcome = outcome,
            isStreaming = false,
        )

    private var state by mutableStateOf(
        AskNostosUiState(
            availability = AskNostosAvailability.Available,
            items = listOf(assistant()),
        ),
    )
    private var applied = mutableListOf<Pair<String, AssistantSuggestionWire>>()
    private var dismissed = mutableListOf<String>()

    private fun setContent() {
        composeRule.setContent {
            TestScreenshotSurface(ThemeMode.Light) {
                AskNostosPanel(
                    state = state,
                    onDismiss = {},
                    onSend = { true },
                    onAnswerContinuation = { _, _ -> true },
                    onStop = {},
                    onRetry = {},
                    onNewConversation = {},
                    onRetryAvailability = {},
                    onApplyChangeset = {},
                    onDiscardChangeset = {},
                    onUndoChangeset = {},
                    onEvidenceClick = {},
                    onSourceClick = {},
                    onApplySuggestion = { id, suggestion -> applied += id to suggestion },
                    onDismissSuggestions = { dismissed += it },
                )
            }
        }
    }

    @Test
    fun suggestionsShowTitleCardsAndNoneOfTheseAndApplyTheTappedCard() {
        setContent()
        composeRule.onNodeWithText(strings.getString(R.string.ask_suggestions_topics)).assertIsDisplayed()
        composeRule.onNodeWithText("Repeated in this note").assertIsDisplayed()
        val card = composeRule.onNodeWithContentDescription("Solitude")
        card.assertIsDisplayed().assertIsEnabled().assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        card.performClick()
        composeRule.onNodeWithText(strings.getString(R.string.ask_suggestion_none)).assertIsEnabled().performClick()
        composeRule.runOnIdle {
            assertEquals(listOf("a1" to solitude), applied)
            assertEquals(listOf("a1"), dismissed)
        }
    }

    @Test
    fun busySuggestionShowsLinkingDisablesCardsAndNoneOfThese() {
        setContent()
        composeRule.runOnIdle {
            state =
                state.copy(
                    items =
                        listOf(
                            assistant(
                                outcome = AskSuggestionOutcome("topic-1", AskSuggestionStatus.Busy, "Solitude"),
                            ),
                        ),
                )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(strings.getString(R.string.ask_suggestion_linking)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Solitude").assertIsNotEnabled()
        composeRule.onNodeWithText(strings.getString(R.string.ask_suggestion_none)).assertIsNotEnabled()
    }

    @Test
    fun doneSuggestionShowsLinkedAndHidesTheCards() {
        setContent()
        composeRule.runOnIdle {
            state =
                state.copy(
                    items =
                        listOf(
                            assistant(
                                suggestions = emptyList(),
                                outcome = AskSuggestionOutcome("topic-1", AskSuggestionStatus.Done, "Solitude"),
                            ),
                        ),
                )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Linked to “Solitude”").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Solitude").assertDoesNotExist()
        composeRule.onNodeWithText(strings.getString(R.string.ask_suggestion_none)).assertDoesNotExist()
    }

    @Test
    fun failedSuggestionShowsServerOrLocalMessageAndStaysTappable() {
        setContent()
        composeRule.runOnIdle {
            state =
                state.copy(
                    items =
                        listOf(
                            assistant(
                                outcome =
                                    AskSuggestionOutcome(
                                        key = "topic-1",
                                        status = AskSuggestionStatus.Failed,
                                        label = "Solitude",
                                        serverMessage = "That topic no longer exists.",
                                    ),
                            ),
                        ),
                )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("That topic no longer exists.").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Solitude").assertIsEnabled().performClick()
        composeRule.runOnIdle { assertEquals(1, applied.size) }

        composeRule.runOnIdle {
            state =
                state.copy(
                    items =
                        listOf(
                            assistant(
                                outcome =
                                    AskSuggestionOutcome(
                                        key = "topic-1",
                                        status = AskSuggestionStatus.Failed,
                                        label = "Solitude",
                                        contextMissing = true,
                                    ),
                            ),
                        ),
                )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(strings.getString(R.string.ask_suggestion_open_in_brain)).assertIsDisplayed()
        assertTrue(applied.isNotEmpty())
    }
}
