package page.nostos.app.screenshots

import android.app.Application
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import page.nostos.app.testing.SampleData
import page.nostos.app.testing.TestScreenshotSurface
import page.nostos.app.ui.assistant.AskNostosItem
import page.nostos.app.ui.assistant.AskNostosPanel
import page.nostos.app.ui.assistant.AskNostosUiState
import page.nostos.app.ui.assistant.AskSuggestionOutcome
import page.nostos.app.ui.assistant.AskSuggestionStatus
import page.nostos.app.ui.assistant.AskVoiceError
import page.nostos.app.ui.assistant.AskVoiceErrorKind
import page.nostos.app.ui.assistant.AskVoicePhase
import page.nostos.app.ui.screens.search.SearchScope
import page.nostos.app.ui.screens.search.SearchScreen
import page.nostos.app.ui.screens.search.SearchUiState
import page.nostos.app.ui.screens.settings.SettingsScreen
import page.nostos.app.ui.screens.settings.SettingsUiState
import page.nostos.app.ui.screens.settings.WebSettingsSheetContent
import page.nostos.app.ui.screens.settings.feedbackUrl
import page.nostos.app.ui.screens.settings.webSettingsLinks
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.ThemeMode
import page.nostos.shared.auth.AccountState
import page.nostos.shared.protocol.AssistantSuggestionWire
import page.nostos.shared.repository.AccountInfo
import page.nostos.shared.repository.Collection

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class AskSearchSettingsScreenshotsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var theme by mutableStateOf(ThemeMode.Light)
    private var fontScale by mutableFloatStateOf(1f)
    private var askState by mutableStateOf(askVoiceState(AskVoicePhase.Idle))
    private var searchState by mutableStateOf(SearchUiState())
    private var settingsState by mutableStateOf(SettingsUiState())

    private fun askVoiceState(
        phase: AskVoicePhase,
        elapsed: Int = 0,
        draft: String = "",
        sending: Boolean = false,
        error: AskVoiceError? = null,
        online: Boolean = true,
        hidden: Boolean = false,
    ): AskNostosUiState =
        AskNostosUiState(
            availability = page.nostos.app.ui.assistant.AskNostosAvailability.Available,
            voiceFeatureAvailable = true,
            voiceAvailable = true,
            voicePhase = phase,
            voiceElapsedSeconds = elapsed,
            draft = draft,
            transcriptSending = sending,
            voiceError = error,
            online = online,
            voiceHiddenForSession = hidden,
        )

    private fun showSettings() {
        composeRule.setContent {
            TestScreenshotSurface(themeMode = theme, fontScale = fontScale) {
                SettingsScreen(
                    state = settingsState,
                    onBack = {},
                    onConnectAgain = {},
                    onSyncNow = {},
                    onThemeSelect = {},
                    onUnpairClicked = {},
                    onCancelUnpair = {},
                    onSyncFirst = {},
                    onUnpairAnyway = {},
                )
            }
        }
    }

    private fun settingsStateFor(origin: String): SettingsUiState =
        SettingsUiState(
            account =
                AccountInfo(
                    origin = origin,
                    deviceName = "Pixel 10",
                    serverVersion = "1.4.2",
                    state = AccountState.SignedIn,
                    pairedAtMillis = 1L,
                    lastSyncAtMillis = SampleData.FIXED_NOW,
                ),
            webSettings = webSettingsLinks(origin),
            feedbackUrl = feedbackUrl(origin),
        )

    private fun showAsk() {
        composeRule.setContent {
            TestScreenshotSurface(themeMode = theme, fontScale = fontScale) {
                AskNostosPanel(
                    state = askState,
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
                )
            }
        }
    }

    private fun showSearch() {
        composeRule.setContent {
            TestScreenshotSurface(themeMode = theme, fontScale = fontScale) {
                SearchScreen(
                    state = searchState,
                    onQueryChange = {},
                    onSubmitSearch = {},
                    onRecordSearch = {},
                    onClearRecent = {},
                    onRetry = {},
                    onOpenBook = {},
                    onOpenNote = { _, _ -> },
                    onOpenTopic = {},
                    onAskQuery = {},
                    onOpenCollection = {},
                    onCommand = {},
                    assistantAvailable = true,
                )
            }
        }
    }

    private fun capture(
        name: String,
        themeMode: ThemeMode,
        scale: Float = 1f,
    ) {
        composeRule.runOnIdle {
            theme = themeMode
            fontScale = scale
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("screenshots/$name")
    }

    @Test
    fun askVoiceScreenshots() {
        showAsk()
        composeRule.runOnIdle { askState = askVoiceState(AskVoicePhase.Idle, draft = "") }
        capture("ask-voice-idle-light.png", ThemeMode.Light)
        capture("ask-voice-idle-dark.png", ThemeMode.Dark)

        composeRule.runOnIdle { askState = askVoiceState(AskVoicePhase.Recording, elapsed = 42) }
        capture("ask-voice-recording-light.png", ThemeMode.Light)
        capture("ask-voice-recording-dark.png", ThemeMode.Dark)
        capture("ask-voice-recording-200-light.png", ThemeMode.Light, 2f)

        composeRule.runOnIdle { askState = askVoiceState(AskVoicePhase.Transcribing) }
        capture("ask-voice-transcribing-light.png", ThemeMode.Light)
        capture("ask-voice-transcribing-dark.png", ThemeMode.Dark)

        composeRule.runOnIdle {
            askState = askVoiceState(AskVoicePhase.Idle, draft = "What did I note?", sending = true)
        }
        capture("ask-voice-undo-light.png", ThemeMode.Light)
        capture("ask-voice-undo-dark.png", ThemeMode.Dark)

        composeRule.runOnIdle { askState = askVoiceState(AskVoicePhase.Idle, online = false) }
        capture("ask-voice-offline-light.png", ThemeMode.Light)
        capture("ask-voice-offline-dark.png", ThemeMode.Dark)

        composeRule.runOnIdle {
            askState =
                askVoiceState(
                    AskVoicePhase.Idle,
                    hidden = true,
                    error = AskVoiceError(AskVoiceErrorKind.NotSetUp, "Speech-to-text is disabled on this server."),
                )
        }
        capture("ask-voice-error-light.png", ThemeMode.Light)
        capture("ask-voice-error-dark.png", ThemeMode.Dark)

        composeRule.runOnIdle {
            askState = askVoiceState(AskVoicePhase.Idle, error = AskVoiceError(AskVoiceErrorKind.PermissionDenied))
        }
        capture("ask-voice-denied-light.png", ThemeMode.Light)
        capture("ask-voice-denied-dark.png", ThemeMode.Dark)
    }

    private val solitude = AssistantSuggestionWire("topic", "Solitude", "Repeated in this note", "topic-1", "note-1")
    private val memory = AssistantSuggestionWire("topic", "Memory", "Also appears in this note", "topic-2", "note-1")

    private fun suggestionState(outcome: AskSuggestionOutcome? = null): AskNostosUiState =
        AskNostosUiState(
            availability = page.nostos.app.ui.assistant.AskNostosAvailability.Available,
            items =
                listOf(
                    AskNostosItem.Assistant(
                        id = "a1",
                        turnId = "t1",
                        reply = "Where does this note belong?",
                        suggestions = if (outcome?.status == AskSuggestionStatus.Done) emptyList() else listOf(solitude, memory),
                        suggestionOutcome = outcome,
                        isStreaming = false,
                    ),
                ),
        )

    @Test
    fun askSuggestionScreenshots() {
        showAsk()
        composeRule.runOnIdle { askState = suggestionState() }
        capture("ask-suggestions-light.png", ThemeMode.Light)
        capture("ask-suggestions-dark.png", ThemeMode.Dark)
        capture("ask-suggestions-200-light.png", ThemeMode.Light, 2f)

        composeRule.runOnIdle {
            askState = suggestionState(AskSuggestionOutcome("topic-1", AskSuggestionStatus.Busy, "Solitude"))
        }
        capture("ask-suggestions-busy-light.png", ThemeMode.Light)
        capture("ask-suggestions-busy-dark.png", ThemeMode.Dark)

        composeRule.runOnIdle {
            askState = suggestionState(AskSuggestionOutcome("topic-1", AskSuggestionStatus.Done, "Solitude"))
        }
        capture("ask-suggestions-done-light.png", ThemeMode.Light)
        capture("ask-suggestions-done-dark.png", ThemeMode.Dark)

        composeRule.runOnIdle {
            askState =
                suggestionState(
                    AskSuggestionOutcome(
                        key = "topic-1",
                        status = AskSuggestionStatus.Failed,
                        label = "Solitude",
                        serverMessage = "That topic no longer exists.",
                    ),
                )
        }
        capture("ask-suggestions-failed-light.png", ThemeMode.Light)
        capture("ask-suggestions-failed-dark.png", ThemeMode.Dark)
    }

    @Test
    fun searchCommandScreenshots() {
        showSearch()
        composeRule.runOnIdle {
            searchState =
                SearchUiState(
                    query = "",
                    recentSearches = listOf("Middlemarch", "attention", "Meditations"),
                )
        }
        capture("search-commands-light.png", ThemeMode.Light)
        capture("search-commands-dark.png", ThemeMode.Dark)
        capture("search-commands-200-light.png", ThemeMode.Light, 2f)

        composeRule.runOnIdle {
            searchState =
                SearchUiState(
                    query = "> theme",
                    scope = SearchScope.Commands,
                    term = "theme",
                    searched = true,
                )
        }
        capture("search-scope-commands-light.png", ThemeMode.Light)
        capture("search-scope-commands-dark.png", ThemeMode.Dark)

        composeRule.runOnIdle {
            searchState =
                SearchUiState(
                    query = "# attention",
                    scope = SearchScope.Topics,
                    term = "attention",
                    searched = true,
                    topics =
                        listOf(
                            page.nostos.app.testing.SampleData.topics
                                .first { it.name == "Attention" },
                        ),
                )
        }
        capture("search-scope-topics-light.png", ThemeMode.Light)
        capture("search-scope-topics-dark.png", ThemeMode.Dark)

        composeRule.runOnIdle {
            searchState =
                SearchUiState(
                    query = "@ med",
                    scope = SearchScope.Books,
                    term = "med",
                    searched = true,
                    books =
                        listOf(
                            page.nostos.app.testing.SampleData.summaries
                                .first { it.title == "Meditations" },
                        ),
                )
        }
        capture("search-scope-books-light.png", ThemeMode.Light)
        capture("search-scope-books-dark.png", ThemeMode.Dark)

        composeRule.runOnIdle {
            searchState =
                SearchUiState(
                    query = "classics",
                    term = "classics",
                    searched = true,
                    collections =
                        listOf(
                            Collection("collection-1", "Classics", null),
                            Collection("collection-2", "Victorian classics", null),
                        ),
                )
        }
        capture("search-collections-light.png", ThemeMode.Light)
        capture("search-collections-dark.png", ThemeMode.Dark)
    }

    private fun scrollSettingsToBottom() {
        composeRule
            .onAllNodes(hasScrollAction())
            .onFirst()
            .performSemanticsAction(SemanticsActions.ScrollBy) { action ->
                action(0f, 10_000f)
            }
        composeRule.waitForIdle()
    }

    @Test
    fun settingsWebLinkScreenshots() {
        var links by mutableStateOf(webSettingsLinks("https://app.nostos.page"))
        composeRule.setContent {
            TestScreenshotSurface(themeMode = theme, fontScale = fontScale) {
                WebSettingsSheetContent(
                    links = links,
                    onOpenUrl = {},
                    modifier = Modifier.padding(top = NostosSpacing.large),
                )
            }
        }
        capture("settings-web-cloud-light.png", ThemeMode.Light)
        capture("settings-web-cloud-dark.png", ThemeMode.Dark)
        composeRule.runOnIdle {
            theme = ThemeMode.Light
            fontScale = 2f
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("screenshots/settings-web-cloud-200-light.png")

        composeRule.runOnIdle {
            fontScale = 1f
            links = webSettingsLinks("https://nostos.example.com")
        }
        composeRule.waitForIdle()
        capture("settings-web-selfhosted-light.png", ThemeMode.Light)
        capture("settings-web-selfhosted-dark.png", ThemeMode.Dark)
    }

    @Test
    fun settingsSelfHostedScreenshots() {
        showSettings()
        composeRule.runOnIdle {
            settingsState = settingsStateFor("https://nostos.example.com").copy(pendingChanges = 3)
        }
        composeRule.waitForIdle()
        capture("settings-selfhosted-light.png", ThemeMode.Light)
        capture("settings-selfhosted-dark.png", ThemeMode.Dark)
        scrollSettingsToBottom()
        capture("settings-selfhosted-bottom-light.png", ThemeMode.Light)
        capture("settings-selfhosted-bottom-dark.png", ThemeMode.Dark)
    }
}
