package page.nostos.app.ui.assistant

import android.Manifest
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
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import page.nostos.app.R
import page.nostos.app.testing.TestScreenshotSurface
import page.nostos.app.ui.theme.ThemeMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-mdpi", application = Application::class)
class AskVoiceSemanticsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val application: Application = RuntimeEnvironment.getApplication()
    private val strings = application

    private fun buttonMatcher() = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)

    private fun availableState(
        voiceFeature: Boolean = true,
        voiceAvailable: Boolean = true,
        phase: AskVoicePhase = AskVoicePhase.Idle,
        elapsed: Int = 0,
        online: Boolean = true,
        sending: Boolean = false,
        error: AskVoiceError? = null,
        hidden: Boolean = false,
        draft: String = "",
    ): AskNostosUiState =
        AskNostosUiState(
            availability = AskNostosAvailability.Available,
            voiceFeatureAvailable = voiceFeature,
            voiceAvailable = voiceAvailable,
            voicePhase = phase,
            voiceElapsedSeconds = elapsed,
            online = online,
            transcriptSending = sending,
            voiceError = error,
            voiceHiddenForSession = hidden,
            draft = draft,
        )

    private var state by mutableStateOf(availableState())
    private var startCalls = 0
    private var stopCalls = 0
    private var cancelCalls = 0
    private var undoAlerts = 0
    private var dismissCalls = 0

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
                    onStartVoice = { startCalls += 1 },
                    onStopVoice = { stopCalls += 1 },
                    onCancelVoice = { cancelCalls += 1 },
                    onPermissionDenied = {},
                    onUndoTranscript = { undoAlerts += 1 },
                    onDismissVoiceError = { dismissCalls += 1 },
                )
            }
        }
    }

    @Before
    fun setUp() {
        startCalls = 0
        stopCalls = 0
        cancelCalls = 0
        undoAlerts = 0
        dismissCalls = 0
        state = availableState()
    }

    @Test
    fun microphoneShowsOnlyWhenFeatureAndVoiceAreAvailableAndRequestsOnTap() {
        shadowOf(application).grantPermissions(Manifest.permission.RECORD_AUDIO)
        setContent()
        val mic = strings.getString(R.string.ask_voice_mic)
        composeRule
            .onNodeWithContentDescription(mic)
            .assertIsDisplayed()
            .assert(buttonMatcher())
            .assertIsEnabled()
        composeRule.onNodeWithContentDescription(mic).performClick()
        composeRule.runOnIdle { assertEquals(1, startCalls) }

        composeRule.runOnIdle { state = availableState(voiceFeature = false) }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(mic).assertDoesNotExist()

        composeRule.runOnIdle { state = availableState(voiceAvailable = false) }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(mic).assertDoesNotExist()

        composeRule.runOnIdle { state = availableState(hidden = true) }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(mic).assertDoesNotExist()
    }

    @Test
    fun recordingShowsTimerStopAndDiscardAndCallsBack() {
        setContent()
        composeRule.runOnIdle { state = availableState(phase = AskVoicePhase.Recording, elapsed = 65) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("1:05").assertIsDisplayed()
        val stop = strings.getString(R.string.ask_voice_stop)
        val cancel = strings.getString(R.string.ask_voice_cancel)
        composeRule
            .onNodeWithContentDescription(stop)
            .assertIsDisplayed()
            .assert(buttonMatcher())
            .performClick()
        composeRule
            .onNodeWithContentDescription(cancel)
            .assertIsDisplayed()
            .assert(buttonMatcher())
            .performClick()
        composeRule.onNodeWithContentDescription(strings.getString(R.string.ask_voice_mic)).assertDoesNotExist()
        composeRule.runOnIdle {
            assertEquals(1, stopCalls)
            assertEquals(1, cancelCalls)
        }
    }

    @Test
    fun transcribingShowsStatusAndCancel() {
        setContent()
        composeRule.runOnIdle { state = availableState(phase = AskVoicePhase.Transcribing) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(strings.getString(R.string.ask_voice_transcribing)).assertIsDisplayed()
        val cancel = strings.getString(R.string.ask_voice_cancel_transcription)
        composeRule.onNodeWithContentDescription(cancel).assert(buttonMatcher()).performClick()
        composeRule.runOnIdle { assertEquals(1, cancelCalls) }
    }

    @Test
    fun transcriptSendingShowsUndoAndCancelsSend() {
        setContent()
        composeRule.runOnIdle {
            state = availableState(sending = true, draft = "spoken words")
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(strings.getString(R.string.ask_voice_sending)).assertIsDisplayed()
        composeRule.onNodeWithText(strings.getString(R.string.ask_voice_undo)).assert(buttonMatcher()).performClick()
        composeRule.runOnIdle { assertEquals(1, undoAlerts) }
    }

    @Test
    fun offlineButtonSaysWhyItCannotWork() {
        setContent()
        composeRule.runOnIdle { state = availableState(online = false) }
        composeRule.waitForIdle()
        val mic = strings.getString(R.string.ask_voice_mic)
        composeRule.onNodeWithContentDescription(mic).assertIsNotEnabled()
        val offlineNodes =
            composeRule
                .onAllNodesWithText(strings.getString(R.string.ask_voice_offline))
                .fetchSemanticsNodes()
        assertTrue(offlineNodes.isNotEmpty())
    }

    @Test
    fun serverNotSetUpMessageShowsAndDismisses() {
        setContent()
        composeRule.runOnIdle {
            state =
                availableState(
                    hidden = true,
                    error = AskVoiceError(AskVoiceErrorKind.NotSetUp, "Speech-to-text is disabled on this server."),
                )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Speech-to-text is disabled on this server.").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(strings.getString(R.string.ask_voice_mic)).assertDoesNotExist()
        composeRule.onNodeWithText(strings.getString(R.string.ask_voice_dismiss)).performClick()
        composeRule.runOnIdle { assertEquals(1, dismissCalls) }
    }

    @Test
    fun localVoiceErrorsUseTheirOwnWords() {
        setContent()
        composeRule.runOnIdle {
            state = availableState(error = AskVoiceError(AskVoiceErrorKind.PermissionDenied))
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(strings.getString(R.string.ask_voice_permission_denied)).assertIsDisplayed()
        assertTrue(state.voiceError?.kind == AskVoiceErrorKind.PermissionDenied)
    }
}
