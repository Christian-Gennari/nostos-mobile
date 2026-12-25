package page.nostos.app.screenshots

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import page.nostos.app.testing.TestScreenshotSurface
import page.nostos.app.ui.assistant.AskNostosPanel
import page.nostos.app.ui.assistant.AskNostosUiState
import page.nostos.app.ui.assistant.AskVoiceError
import page.nostos.app.ui.assistant.AskVoiceErrorKind
import page.nostos.app.ui.assistant.AskVoicePhase
import page.nostos.app.ui.theme.ThemeMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class AskSearchSettingsScreenshotsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var theme by mutableStateOf(ThemeMode.Light)
    private var fontScale by mutableFloatStateOf(1f)
    private var askState by mutableStateOf(askVoiceState(AskVoicePhase.Idle))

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
}
