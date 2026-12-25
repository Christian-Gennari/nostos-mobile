package page.nostos.app.readaloud

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import page.nostos.app.data.ReadAloudPreferencesStore
import page.nostos.shared.protocol.NostosError
import page.nostos.shared.protocol.ReadAloudStatusDto
import page.nostos.shared.protocol.ReadAloudVoiceDto

private class MemoryReadAloudPreferences(
    var storedVoice: String? = null,
    var storedRate: Double = 1.0,
) : ReadAloudPreferencesStore {
    override fun voice(): String? = storedVoice

    override fun setVoice(choice: String) {
        storedVoice = choice
    }

    override fun rate(): Double = storedRate

    override fun setRate(rate: Double) {
        storedRate = rate
    }
}

private class FakeSessionSource(
    private val sentences: List<String>,
    private val language: String? = "en-GB",
) : ReaderReadAloud {
    private val moved = MutableStateFlow(0)
    override val userMoved: StateFlow<Int> = moved
    private var index = -1
    var ended = 0

    override fun language(): String? = language

    override suspend fun begin(): ReadAloudSegment? {
        index = 0
        return at()
    }

    override suspend fun step(direction: Int): ReadAloudSegment? {
        index += direction
        return at()
    }

    override fun upcoming(count: Int): List<String> = sentences.drop(index + 1).take(count)

    override fun end() {
        ended++
    }

    private fun at(): ReadAloudSegment? = sentences.getOrNull(index)?.let { ReadAloudSegment(it) }
}

private class SessionEngine : DeviceSpeechEngine {
    class Spoken(
        val text: String,
        val language: String?,
        val onStart: () -> Unit,
        val onDone: (ReadAloudOutcome) -> Unit,
    )

    val spoken = mutableListOf<Spoken>()
    var cancelled = 0

    override fun speak(
        text: String,
        rate: Double,
        language: String?,
        onStart: () -> Unit,
        onDone: (ReadAloudOutcome) -> Unit,
    ) {
        spoken += Spoken(text, language, onStart, onDone)
    }

    override fun cancel() {
        cancelled++
    }

    override fun shutdown() = Unit

    fun finish(outcome: ReadAloudOutcome = ReadAloudOutcome.Ended) {
        spoken.lastOrNull()?.onDone?.invoke(outcome)
    }
}

private class SessionPlayer : ReadAloudAudioPlayer {
    val bytes = mutableListOf<ByteArray>()
    val rates = mutableListOf<Double>()
    var cancelled = 0
    private var pending: ((ReadAloudOutcome) -> Unit)? = null

    override suspend fun play(
        audio: ByteArray,
        rate: Double,
        onStart: () -> Unit,
    ): ReadAloudOutcome {
        bytes += audio
        rates += rate
        val result = kotlinx.coroutines.CompletableDeferred<ReadAloudOutcome>()
        pending = { outcome -> result.complete(outcome) }
        onStart()
        return result.await()
    }

    fun finish(outcome: ReadAloudOutcome = ReadAloudOutcome.Ended) {
        val current = pending
        pending = null
        current?.invoke(outcome)
    }

    override fun cancel() {
        cancelled++
        finish(ReadAloudOutcome.Cancelled)
    }

    override fun lastFailure(): String? = null
}

private val SERVER_STATUS =
    ReadAloudStatusDto(
        available = true,
        managed = true,
        defaultVoice = "bf_emma",
        voices =
            listOf(
                ReadAloudVoiceDto("bf_emma", "Emma", "en-GB"),
                ReadAloudVoiceDto("af_heart", "Heart", "en-US"),
            ),
        maxCharacters = 1200,
        reason = null,
    )

@OptIn(ExperimentalCoroutinesApi::class)
class ReadAloudSessionTest {
    private class Harness(
        val session: ReadAloudSession,
        val source: FakeSessionSource,
        val engine: SessionEngine,
        val player: SessionPlayer,
        val preferences: MemoryReadAloudPreferences,
        val statusRequests: MutableList<String?>,
        val speechRequests: MutableList<Triple<String, String?, String?>>,
    )

    private fun TestScope.harness(
        status: ReadAloudStatusDto = SERVER_STATUS,
        featureOn: Boolean = true,
        voice: String? = null,
        speakFailure: NostosError? = null,
        sentences: List<String> = listOf("One.", "Two.", "Three."),
        language: String? = "en-GB",
    ): Harness {
        val preferences = MemoryReadAloudPreferences(storedVoice = voice)
        val engine = SessionEngine()
        val player = SessionPlayer()
        val statusRequests = mutableListOf<String?>()
        val speechRequests = mutableListOf<Triple<String, String?, String?>>()
        var paused = 0
        val session =
            ReadAloudSession(
                scope = backgroundScope,
                preferences = preferences,
                featureEnabled = { featureOn },
                readStatus = { asked ->
                    statusRequests += asked
                    status
                },
                fetchSpeech = { text, voiceId, speechLanguage ->
                    speechRequests += Triple(text, voiceId, speechLanguage)
                    if (speakFailure != null) throw speakFailure
                    byteArrayOf(1, 2, 3)
                },
                audioPlayer = player,
                speechEngine = engine,
                pauseAudiobook = { paused++ },
            )
        val source = FakeSessionSource(sentences, language)
        session.attach(source, "Moby-Dick")
        return Harness(session, source, engine, player, preferences, statusRequests, speechRequests)
    }

    @Test
    fun deviceVoiceStartsOfflineWithoutAskingTheServerAndPausesTheAudiobook() =
        runTest {
            val h = harness(featureOn = false)
            h.session.toggle()
            runCurrent()

            assertEquals(listOf("One."), h.engine.spoken.map { it.text })
            assertEquals(
                "en-GB",
                h.engine.spoken
                    .single()
                    .language,
            )
            assertTrue(h.statusRequests.isEmpty())
            assertTrue(h.speechRequests.isEmpty())
            assertEquals(ReadAloudStatus.Playing, h.session.state.value.status)
            assertEquals(ReadAloudUiState.DEVICE_VOICE, h.session.state.value.selectedVoice)
            assertTrue(
                h.session.state.value.voices
                    .isEmpty(),
            )

            h.engine.finish()
            runCurrent()
            assertEquals(listOf("One.", "Two."), h.engine.spoken.map { it.text })
        }

    @Test
    fun aReaderThatClosesLateDoesNotDetachTheNextOne() =
        runTest {
            val h = harness(featureOn = false)
            val next = FakeSessionSource(listOf("Next edition."))
            h.session.attach(next, "Next")

            h.session.detach(h.source)
            runCurrent()
            assertTrue(h.session.state.value.available)
            assertEquals("Next", h.session.currentTitle.value)

            h.session.detach(next)
            runCurrent()
            assertFalse(h.session.state.value.available)
        }

    @Test
    fun togglePausesTheAudiobookWhenReadingStarts() =
        runTest {
            val preferences = MemoryReadAloudPreferences()
            var paused = 0
            val session =
                ReadAloudSession(
                    scope = backgroundScope,
                    preferences = preferences,
                    featureEnabled = { false },
                    readStatus = { ReadAloudStatusDto() },
                    fetchSpeech = { _, _, _ -> byteArrayOf(1) },
                    audioPlayer = SessionPlayer(),
                    speechEngine = SessionEngine(),
                    pauseAudiobook = { paused++ },
                )
            session.attach(FakeSessionSource(listOf("One.")), "Moby-Dick")
            session.toggle()
            runCurrent()
            assertEquals(1, paused)
        }

    @Test
    fun serverVoiceReadsWithTheNaturalVoiceWhenTheFeatureIsOnAndStatusIsAvailable() =
        runTest {
            val h = harness()
            h.session.toggle()
            runCurrent()

            assertEquals(listOf("en-GB"), h.statusRequests)
            assertEquals(Triple("One.", "bf_emma", "en-GB"), h.speechRequests.first())
            assertTrue(h.speechRequests.drop(1).all { it.first in listOf("Two.", "Three.") })
            assertEquals(1, h.player.bytes.size)
            assertTrue(h.engine.spoken.isEmpty())
            val state = h.session.state.value
            assertEquals(listOf("bf_emma", "af_heart"), state.voices.map { it.id })
            assertEquals("bf_emma", state.selectedVoice)
            assertTrue(state.managed)
            assertNull(state.voiceNote)
            assertEquals("server", state.activeVoiceId)
            assertEquals(ReadAloudStatus.Playing, state.status)

            h.player.finish()
            runCurrent()
            assertEquals(2, h.player.bytes.size)
        }

    @Test
    fun serverVoiceFailureFallsBackToTheDeviceVoiceWithTheWebsNoticeCode() =
        runTest {
            val h = harness(speakFailure = NostosError.ServerError(429, "slow down", "ai_usage_limit_reached"))
            h.session.toggle()
            runCurrent()

            assertEquals(listOf("One."), h.engine.spoken.map { it.text })
            val state = h.session.state.value
            assertEquals("device", state.activeVoiceId)
            assertEquals(ReadAloudNotice.UsingDeviceVoice("ai_usage_limit_reached"), state.notice)
            assertEquals(ReadAloudStatus.Playing, state.status)
        }

    @Test
    fun rememberedDeviceChoiceUsesTheDeviceEvenWhenServerVoicesAreAvailable() =
        runTest {
            val h = harness(voice = "device")
            h.session.toggle()
            runCurrent()

            assertEquals(listOf("en-GB"), h.statusRequests)
            assertEquals(listOf("One."), h.engine.spoken.map { it.text })
            assertTrue(h.speechRequests.isEmpty())
            assertEquals("device", h.session.state.value.selectedVoice)
        }

    @Test
    fun choosingTheDeviceVoicePersistsAndRestartsReadingWithIt() =
        runTest {
            val h = harness()
            h.session.toggle()
            runCurrent()
            assertEquals("server", h.session.state.value.activeVoiceId)

            h.session.setVoice("device")
            runCurrent()

            assertEquals("device", h.preferences.voice())
            assertEquals("device", h.session.state.value.selectedVoice)
            assertEquals("device", h.session.state.value.activeVoiceId)
            assertEquals(listOf("One."), h.engine.spoken.map { it.text })
        }

    @Test
    fun changingBackToTheServerVoiceForgetsItsCacheAndReadsAgain() =
        runTest {
            val h = harness(voice = "device")
            h.session.toggle()
            runCurrent()
            assertEquals(1, h.engine.spoken.size)

            h.session.setVoice("bf_emma")
            runCurrent()

            assertEquals("bf_emma", h.preferences.voice())
            assertEquals("server", h.session.state.value.activeVoiceId)
            assertEquals(Triple("One.", "bf_emma", "en-GB"), h.speechRequests.first())
        }

    @Test
    fun voiceNotesExplainWhyNoNaturalVoiceIsOffered() =
        runTest {
            val cases =
                listOf(
                    ReadAloudStatusDto(available = false, managed = false, reason = "read_aloud_access_denied") to
                        ReadAloudVoiceNote.PlanExcludesNaturalVoices,
                    ReadAloudStatusDto(available = false, managed = false, reason = "read_aloud_unsupported_language") to
                        ReadAloudVoiceNote.NoNaturalVoiceForLanguage,
                    ReadAloudStatusDto(available = false, managed = false, reason = "read_aloud_not_configured") to
                        ReadAloudVoiceNote.NoSpeechServer,
                    ReadAloudStatusDto(available = false, managed = true, reason = "read_aloud_disabled") to
                        ReadAloudVoiceNote.NaturalVoiceUnavailable,
                    ReadAloudStatusDto(available = false, managed = false, reason = null) to ReadAloudVoiceNote.NaturalVoiceUnavailable,
                    ReadAloudStatusDto(
                        available = true,
                        managed = false,
                        defaultVoice = null,
                        voices = listOf(ReadAloudVoiceDto("af_heart", "Heart", "en-US")),
                        reason = "read_aloud_language_unknown",
                    ) to ReadAloudVoiceNote.ChooseNaturalVoiceLanguage,
                )
            for ((status, expectedNote) in cases) {
                val h = harness(status = status)
                h.session.toggle()
                runCurrent()
                assertEquals(expectedNote, h.session.state.value.voiceNote)
                assertEquals(ReadAloudUiState.DEVICE_VOICE, h.session.state.value.selectedVoice)
                h.session.stop()
            }
        }

    @Test
    fun aNewBookResetsTheServerStatusAndAsksAgainForItsLanguage() =
        runTest {
            val h = harness()
            h.session.toggle()
            runCurrent()
            assertEquals(2, h.session.state.value.voices.size)
            h.session.stop()

            h.session.attach(FakeSessionSource(listOf("Bonjour."), language = "fr"), "Another book")
            runCurrent()
            assertTrue(
                h.session.state.value.voices
                    .isEmpty(),
            )
            assertNull(h.session.state.value.voiceNote)

            h.session.toggle()
            runCurrent()
            assertEquals(listOf("en-GB", "fr"), h.statusRequests)
        }

    @Test
    fun speedIsRememberedAndCyclesThroughTheOfferedRates() =
        runTest {
            val h = harness()
            h.session.setRate(1.25)
            runCurrent()
            assertEquals(1.25, h.preferences.rate(), 0.0001)
            assertEquals(1.25, h.session.state.value.rate, 0.0001)
            h.session.cycleRate()
            assertEquals(1.5, h.preferences.rate(), 0.0001)
        }

    @Test
    fun interruptsPauseAndTheAudiobookStartingStopsReading() =
        runTest {
            val h = harness()
            h.session.toggle()
            runCurrent()
            assertEquals(ReadAloudStatus.Playing, h.session.state.value.status)

            h.session.pauseForInterruption()
            runCurrent()
            assertEquals(ReadAloudStatus.Paused, h.session.state.value.status)

            h.session.resume()
            runCurrent()
            assertEquals(ReadAloudStatus.Playing, h.session.state.value.status)

            h.session.stopForAudiobook()
            runCurrent()
            assertEquals(ReadAloudStatus.Idle, h.session.state.value.status)
        }

    @Test
    fun voiceLabelsFollowTheWeb() {
        val heart = ReadAloudVoiceInfo("af_heart", "Heart", "en-US")
        val emma = ReadAloudVoiceInfo("bf_emma", "Emma", "en-GB")
        val sara = ReadAloudVoiceInfo("if_sara", "Sara", "it")
        assertEquals("Heart", ReadAloudSession.readAloudVoiceLabel(heart, listOf(heart)))
        assertEquals("Emma · British", ReadAloudSession.readAloudVoiceLabel(emma, listOf(heart, emma)))
        assertEquals("Sara · Italian", ReadAloudSession.readAloudVoiceLabel(sara, listOf(heart, emma, sara)))
        assertEquals("Emma · British English", ReadAloudSession.readAloudVoiceLabel(emma, listOf(heart, emma, sara)))
    }
}
