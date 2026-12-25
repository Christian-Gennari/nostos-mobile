package page.nostos.app.readaloud

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import page.nostos.shared.protocol.NostosError

private class FakeDeviceEngine : DeviceSpeechEngine {
    class Spoken(
        val text: String,
        val rate: Double,
        val language: String?,
        val onStart: () -> Unit,
        val onDone: (ReadAloudOutcome) -> Unit,
    )

    val spoken = mutableListOf<Spoken>()
    var cancelled = 0
    var failImmediately = false

    override fun speak(
        text: String,
        rate: Double,
        language: String?,
        onStart: () -> Unit,
        onDone: (ReadAloudOutcome) -> Unit,
    ) {
        spoken += Spoken(text, rate, language, onStart, onDone)
        if (failImmediately) onDone(ReadAloudOutcome.Failed)
    }

    override fun cancel() {
        cancelled++
    }

    override fun shutdown() = Unit
}

private class FakeAudioPlayer : ReadAloudAudioPlayer {
    class Played(
        val audio: ByteArray,
        val rate: Double,
        val onStart: () -> Unit,
    )

    val plays = mutableListOf<Played>()
    var cancelled = 0
    var refuse = false
    var failureCode: String? = null
    private var pending: CompletableDeferred<ReadAloudOutcome>? = null

    override suspend fun play(
        audio: ByteArray,
        rate: Double,
        onStart: () -> Unit,
    ): ReadAloudOutcome {
        plays += Played(audio, rate, onStart)
        if (refuse) return ReadAloudOutcome.Failed
        val result = CompletableDeferred<ReadAloudOutcome>()
        pending = result
        onStart()
        return result.await()
    }

    fun finish(outcome: ReadAloudOutcome = ReadAloudOutcome.Ended) {
        val current = pending
        pending = null
        current?.complete(outcome)
    }

    override fun cancel() {
        cancelled++
        val current = pending
        pending = null
        current?.complete(ReadAloudOutcome.Cancelled)
    }

    override fun lastFailure(): String? = failureCode
}

@OptIn(ExperimentalCoroutinesApi::class)
class ReadAloudVoicesTest {
    @Test
    fun deviceVoiceSpeaksWithTheBooksLanguageAndAClampedSpeed() =
        runTest {
            val engine = FakeDeviceEngine()
            val voice = DeviceReadAloudVoice(engine, this)
            var started = 0
            val outcome = async { voice.speak("Quel ramo del lago di Como.", ReadAloudSpeakOptions("it", 5.0, onStart = { started++ })) }
            runCurrent()

            val spoken = engine.spoken.single()
            assertEquals("Quel ramo del lago di Como.", spoken.text)
            assertEquals("it", spoken.language)
            assertEquals(2.0, spoken.rate, 0.0001)
            spoken.onStart()
            assertEquals(1, started)
            spoken.onDone(ReadAloudOutcome.Ended)
            assertEquals(ReadAloudOutcome.Ended, outcome.await())
        }

    @Test
    fun deviceVoiceReportsCancelAsCancelledAndEngineErrorsAsFailed() =
        runTest {
            val engine = FakeDeviceEngine()
            val voice = DeviceReadAloudVoice(engine, this)
            val first = async { voice.speak("One.", ReadAloudSpeakOptions(null, 1.0)) }
            runCurrent()
            engine.cancelled = 0
            voice.cancel()
            engine.spoken.single().onDone(ReadAloudOutcome.Cancelled)
            assertEquals(ReadAloudOutcome.Cancelled, first.await())
            assertEquals(1, engine.cancelled)

            engine.failImmediately = true
            val second = async { voice.speak("Two.", ReadAloudSpeakOptions(null, 1.0)) }
            runCurrent()
            assertEquals(ReadAloudOutcome.Failed, second.await())
        }

    @Test
    fun deviceVoiceDoesNotStallTheBookWhenTheEngineNeverReportsTheEnd() =
        runTest {
            val engine = FakeDeviceEngine()
            val voice = DeviceReadAloudVoice(engine, this)
            val outcome = async { voice.speak("One.", ReadAloudSpeakOptions(null, 1.0)) }
            runCurrent()

            testScheduler.advanceTimeBy(60_000)
            runCurrent()

            assertEquals(ReadAloudOutcome.Ended, outcome.await())
        }

    @Test
    fun serverVoiceFetchesPlaysAtTheChosenSpeedAndResolvesWhenItEnds() =
        runTest {
            val player = FakeAudioPlayer()
            val requested = mutableListOf<String>()
            val voice =
                ServerReadAloudVoice(
                    scope = this,
                    fetchAudio = { text, _, _ ->
                        requested += text
                        byteArrayOf(1, 2, 3)
                    },
                    voiceId = { "bf_emma" },
                    player = player,
                )
            var started = 0
            val outcome = async { voice.speak("One.", ReadAloudSpeakOptions("en", 1.5, onStart = { started++ })) }
            runCurrent()

            assertEquals(listOf("One."), requested)
            assertEquals(1.5, player.plays.single().rate, 0.0001)
            assertEquals(1, started)
            player.finish()
            assertEquals(ReadAloudOutcome.Ended, outcome.await())
        }

    @Test
    fun serverVoiceGetsAheadOfPlaybackAndDoesNotFetchAPreparedSentenceTwice() =
        runTest {
            val player = FakeAudioPlayer()
            val requested = mutableListOf<String>()
            val voice =
                ServerReadAloudVoice(
                    scope = this,
                    fetchAudio = { text, _, _ ->
                        requested += text
                        byteArrayOf(1)
                    },
                    voiceId = { null },
                    player = player,
                )
            val options = ReadAloudSpeakOptions("en", 1.0)
            voice.prepare(listOf("Two.", "Three."), options)
            runCurrent()
            val outcome = async { voice.speak("Two.", options) }
            runCurrent()

            assertEquals(listOf("Two.", "Three."), requested)
            player.finish()
            assertEquals(ReadAloudOutcome.Ended, outcome.await())
        }

    @Test
    fun serverVoiceKeepsRecentSentencesWithinABound() =
        runTest {
            val player = FakeAudioPlayer()
            val requested = mutableListOf<String>()
            val voice =
                ServerReadAloudVoice(
                    scope = this,
                    fetchAudio = { text, _, _ ->
                        requested += text
                        byteArrayOf(1)
                    },
                    voiceId = { null },
                    player = player,
                )
            val options = ReadAloudSpeakOptions("en", 1.0)
            voice.prepare((0 until 20).map { "Sentence $it." }, options)
            runCurrent()
            val last = async { voice.speak("Sentence 19.", options) }
            runCurrent()
            assertEquals(20, requested.size)

            voice.cancel()
            val first = async { voice.speak("Sentence 0.", options) }
            runCurrent()
            assertEquals(21, requested.size)
            first.cancel()
            last.cancel()
        }

    @Test
    fun serverVoiceFetchesAgainAfterForgettingSoANewVoiceIsHeard() =
        runTest {
            val player = FakeAudioPlayer()
            val requested = mutableListOf<String>()
            val voice =
                ServerReadAloudVoice(
                    scope = this,
                    fetchAudio = { text, _, _ ->
                        requested += text
                        byteArrayOf(1)
                    },
                    voiceId = { null },
                    player = player,
                )
            val options = ReadAloudSpeakOptions("en", 1.0)
            voice.prepare(listOf("One.", "Two."), options)
            runCurrent()
            val first = async { voice.speak("One.", options) }
            runCurrent()
            assertEquals(listOf("One.", "Two."), requested)

            voice.cancel()
            voice.forget()
            val second = async(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) { voice.speak("One.", options) }
            voice.prepare(listOf("Two."), options)
            runCurrent()
            assertEquals(listOf("One.", "Two.", "One.", "Two."), requested)
            second.cancel()
            first.cancel()
        }

    @Test
    fun serverVoiceReportsARefusalWithTheServersCodeAndAsksAgainNextTime() =
        runTest {
            val player = FakeAudioPlayer()
            val requested = mutableListOf<String>()
            var fail = true
            val voice =
                ServerReadAloudVoice(
                    scope = this,
                    fetchAudio = { text, _, _ ->
                        requested += text
                        if (fail) throw NostosError.ServerError(429, "slow down", "ai_usage_limit_reached")
                        byteArrayOf(1)
                    },
                    voiceId = { null },
                    player = player,
                )
            val options = ReadAloudSpeakOptions("en", 1.0)

            assertEquals(ReadAloudOutcome.Failed, voice.speak("One.", options))
            assertEquals("ai_usage_limit_reached", voice.lastFailure())

            fail = false
            val outcome = async { voice.speak("One.", options) }
            runCurrent()
            assertEquals(listOf("One.", "One."), requested)
            assertNull(voice.lastFailure())
            player.finish()
            assertEquals(ReadAloudOutcome.Ended, outcome.await())
        }

    @Test
    fun serverVoiceFailsSoTheReaderCanFallBackWhenPlaybackIsRefused() =
        runTest {
            val player = FakeAudioPlayer().apply { refuse = true }
            val voice =
                ServerReadAloudVoice(
                    scope = this,
                    fetchAudio = { _, _, _ -> byteArrayOf(1) },
                    voiceId = { null },
                    player = player,
                )

            assertEquals(ReadAloudOutcome.Failed, voice.speak("One.", ReadAloudSpeakOptions("en", 1.0)))
            assertEquals("read_aloud_playback_failed", voice.lastFailure())
        }

    @Test
    fun serverVoiceStopsAtOnceWhenCancelledWhilePlaying() =
        runTest {
            val player = FakeAudioPlayer()
            val voice =
                ServerReadAloudVoice(
                    scope = this,
                    fetchAudio = { _, _, _ -> byteArrayOf(1) },
                    voiceId = { null },
                    player = player,
                )
            val outcome = async { voice.speak("One.", ReadAloudSpeakOptions("en", 1.0)) }
            runCurrent()

            voice.cancel()

            assertEquals(ReadAloudOutcome.Cancelled, outcome.await())
            assertEquals(1, player.cancelled)
        }

    @Test
    fun serverVoiceDoesNotStartASentenceWhoseAudioArrivesAfterCancellation() =
        runTest {
            val player = FakeAudioPlayer()
            val gate = CompletableDeferred<Unit>()
            val voice =
                ServerReadAloudVoice(
                    scope = this,
                    fetchAudio = { _, _, _ ->
                        gate.await()
                        byteArrayOf(1)
                    },
                    voiceId = { null },
                    player = player,
                )
            val outcome = async { voice.speak("One.", ReadAloudSpeakOptions("en", 1.0)) }
            runCurrent()

            voice.cancel()
            gate.complete(Unit)
            runCurrent()

            assertEquals(ReadAloudOutcome.Cancelled, outcome.await())
            assertTrue(player.plays.isEmpty())
        }
}
