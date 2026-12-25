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

/** A book of sentences with a cursor, as a reader would expose it. */
private class FakeSource(
    private val sentences: List<String>,
) : ReaderReadAloud {
    private val moved = MutableStateFlow(0)
    override val userMoved: StateFlow<Int> = moved
    var index = -1
    var ended = 0
    var pageStart = 0

    override fun language(): String? = "en"

    override suspend fun begin(): ReadAloudSegment? {
        index = pageStart
        return at()
    }

    override suspend fun step(direction: Int): ReadAloudSegment? {
        val target = index + direction
        if (target < 0 || target >= sentences.size) return null
        index = target
        return at()
    }

    override fun upcoming(count: Int): List<String> = sentences.drop(index + 1).take(count)

    override fun end() {
        ended++
    }

    fun moveTo(newPageStart: Int) {
        pageStart = newPageStart
        moved.value += 1
    }

    private fun at(): ReadAloudSegment? = sentences.getOrNull(index)?.let { ReadAloudSegment(it) }
}

/** A voice the test finishes by hand, so the order of events is explicit. */
private class FakeVoice(
    override val id: String,
) : ReadAloudVoice {
    val spoken = mutableListOf<Pair<String, Double>>()
    val prepared = mutableListOf<List<String>>()
    var failAll = false
    var failure: String? = null
    var primed = 0
    private var settle: ((ReadAloudOutcome) -> Unit)? = null
    private var onStart: (() -> Unit)? = null

    override suspend fun speak(
        text: String,
        options: ReadAloudSpeakOptions,
    ): ReadAloudOutcome {
        spoken += text to options.rate
        onStart = options.onStart
        if (failAll) return ReadAloudOutcome.Failed
        val result = kotlinx.coroutines.CompletableDeferred<ReadAloudOutcome>()
        settle = { outcome -> result.complete(outcome) }
        return result.await()
    }

    fun started() {
        onStart?.invoke()
    }

    fun finish(outcome: ReadAloudOutcome = ReadAloudOutcome.Ended) {
        val current = settle
        settle = null
        current?.invoke(outcome)
    }

    override fun prepare(
        texts: List<String>,
        options: ReadAloudSpeakOptions,
    ) {
        prepared += texts
    }

    override fun prime() {
        primed++
    }

    override fun lastFailure(): String? = failure

    override fun cancel() {
        finish(ReadAloudOutcome.Cancelled)
    }

    val texts: List<String>
        get() = spoken.map { it.first }
}

@OptIn(ExperimentalCoroutinesApi::class)
class ReadAloudControllerTest {
    private lateinit var source: FakeSource
    private lateinit var voice: FakeVoice

    private fun TestScope.newController(
        sentences: List<String> = listOf("One.", "Two.", "Three."),
        initialRate: Double = 1.0,
    ): Pair<ReadAloudController, FakeVoice> {
        source = FakeSource(sentences)
        voice = FakeVoice("device")
        val controller = ReadAloudController(scope = backgroundScope, initialRate = initialRate)
        controller.setVoices(voice)
        controller.attach(source)
        return controller to voice
    }

    @Test
    fun isOfferedOnlyWhileATextReaderIsAttached() =
        runTest {
            val (controller, _) = newController()
            assertTrue(controller.available)
            controller.attach(null)
            assertFalse(controller.available)
        }

    @Test
    fun readsSentenceAfterSentenceAndStopsAtTheEndOfTheBook() =
        runTest {
            val (controller, _) = newController()
            controller.start()
            runCurrent()
            assertEquals(ReadAloudStatus.Playing, controller.state.value.status)
            assertEquals(listOf("One."), voice.texts)

            voice.finish()
            runCurrent()
            voice.finish()
            runCurrent()
            assertEquals(listOf("One.", "Two.", "Three."), voice.texts)

            voice.finish()
            runCurrent()
            assertEquals(ReadAloudStatus.Idle, controller.state.value.status)
            assertEquals(1, source.ended)
        }

    @Test
    fun primesTheVoiceInsideTheTapThatStartsOrResumesReading() =
        runTest {
            val (controller, _) = newController()
            controller.start()
            runCurrent()
            assertEquals(1, voice.primed)

            controller.pause()
            controller.resume()
            runCurrent()
            assertEquals(2, voice.primed)
        }

    @Test
    fun tellsTheVoiceWhatComesNextSoItCanGetAhead() =
        runTest {
            val (controller, _) = newController()
            controller.start()
            runCurrent()
            assertEquals(listOf("Two.", "Three."), voice.prepared.first())
        }

    @Test
    fun showsItIsWaitingUntilTheVoiceActuallyStarts() =
        runTest {
            val (controller, _) = newController()
            controller.start()
            runCurrent()
            assertTrue(controller.state.value.buffering)

            voice.started()
            assertFalse(controller.state.value.buffering)

            voice.finish()
            runCurrent()
            assertTrue(controller.state.value.buffering)

            controller.pause()
            assertFalse(controller.state.value.buffering)
        }

    @Test
    fun pausesOnTheCurrentSentenceAndSaysItAgainOnResume() =
        runTest {
            val (controller, _) = newController()
            controller.start()
            runCurrent()
            voice.finish()
            runCurrent()

            controller.pause()
            runCurrent()
            assertEquals(ReadAloudStatus.Paused, controller.state.value.status)

            controller.resume()
            runCurrent()
            assertEquals(ReadAloudStatus.Playing, controller.state.value.status)
            assertEquals(listOf("One.", "Two.", "Two."), voice.texts)
        }

    @Test
    fun skipsForwardAndBackWhilePlaying() =
        runTest {
            val (controller, _) = newController()
            controller.start()
            runCurrent()

            controller.next()
            runCurrent()
            controller.next()
            runCurrent()
            controller.previous()
            runCurrent()

            assertEquals(listOf("One.", "Two.", "Three.", "Two."), voice.texts)
            assertEquals(ReadAloudStatus.Playing, controller.state.value.status)
        }

    @Test
    fun staysOnTheSentenceWhenThereIsNothingFurtherThatWay() =
        runTest {
            val (controller, _) = newController()
            controller.start()
            runCurrent()

            controller.previous()
            runCurrent()

            assertEquals(listOf("One.", "One."), voice.texts)
            assertEquals(ReadAloudStatus.Playing, controller.state.value.status)
        }

    @Test
    fun movesTheCursorWithoutSpeakingWhilePaused() =
        runTest {
            val (controller, _) = newController()
            controller.start()
            runCurrent()
            controller.pause()
            runCurrent()

            controller.next()
            runCurrent()
            assertEquals(listOf("One."), voice.texts)

            controller.resume()
            runCurrent()
            assertEquals(listOf("One.", "Two."), voice.texts)
        }

    @Test
    fun stopsClearsTheMarkAndCanStartAgain() =
        runTest {
            val (controller, _) = newController()
            controller.start()
            runCurrent()

            controller.stop()
            assertEquals(ReadAloudStatus.Idle, controller.state.value.status)
            assertEquals(1, source.ended)

            controller.start()
            runCurrent()
            assertEquals(listOf("One.", "One."), voice.texts)
        }

    @Test
    fun appliesANewSpeedToTheSentenceBeingSpokenAndRemembersIt() =
        runTest {
            var saved: Double? = null
            source = FakeSource(listOf("One.", "Two."))
            voice = FakeVoice("device")
            val controller =
                ReadAloudController(
                    scope = backgroundScope,
                    saveRate = { rate -> saved = rate },
                )
            controller.setVoices(voice)
            controller.attach(source)
            controller.start()
            runCurrent()

            controller.setRate(1.5)
            runCurrent()

            assertEquals(listOf("One." to 1.0, "One." to 1.5), voice.spoken)
            assertEquals(1.5, saved!!, 0.0001)
        }

    @Test
    fun cyclesThroughTheOfferedSpeeds() =
        runTest {
            val (controller, _) = newController()
            controller.cycleRate()
            assertEquals(1.25, controller.state.value.rate, 0.0001)
            controller.setRate(1.5)
            controller.cycleRate()
            assertEquals(0.75, controller.state.value.rate, 0.0001)
        }

    @Test
    fun bringsARememberedSpeedAboveTheFastestOneOfferedDownToIt() =
        runTest {
            val (controller, _) = newController(initialRate = 2.0)
            assertEquals(1.5, controller.state.value.rate, 0.0001)
        }

    @Test
    fun carriesOnFromTheNewPageWhenThePersonTurnsIt() =
        runTest {
            val (controller, _) = newController()
            controller.start()
            runCurrent()

            source.moveTo(2)
            runCurrent()

            assertEquals(listOf("One.", "Three."), voice.texts)
            assertEquals(ReadAloudStatus.Playing, controller.state.value.status)
        }

    @Test
    fun fallsBackToTheSecondVoiceWithANoticeWhenTheFirstCannotSpeak() =
        runTest {
            val server = FakeVoice("server")
            server.failAll = true
            server.failure = "ai_usage_limit_reached"
            val (controller, device) = newController()
            controller.setVoices(server, device)

            controller.start()
            runCurrent()

            assertEquals(listOf("One."), server.texts)
            assertEquals(listOf("One."), device.texts)
            assertEquals("device", controller.state.value.activeVoiceId)
            assertEquals(ReadAloudNotice.UsingDeviceVoice("ai_usage_limit_reached"), controller.state.value.notice)
            assertEquals(ReadAloudStatus.Playing, controller.state.value.status)
        }

    @Test
    fun stopsWithANoticeWhenNoVoiceCanSpeak() =
        runTest {
            val (controller, _) = newController()
            voice.failAll = true

            controller.start()
            runCurrent()

            assertEquals(ReadAloudStatus.Idle, controller.state.value.status)
            assertEquals(ReadAloudNotice.Unavailable, controller.state.value.notice)
        }

    @Test
    fun saysSoWhenThePageHasNothingToRead() =
        runTest {
            val (controller, _) = newController(sentences = emptyList())
            controller.start()
            runCurrent()

            assertEquals(ReadAloudStatus.Idle, controller.state.value.status)
            assertEquals(ReadAloudNotice.NothingToRead, controller.state.value.notice)
        }

    @Test
    fun stopsWhenTheReaderGoesAway() =
        runTest {
            val (controller, _) = newController()
            controller.start()
            runCurrent()

            controller.attach(null)

            assertEquals(ReadAloudStatus.Idle, controller.state.value.status)
            assertEquals(1, source.ended)
        }

    @Test
    fun dismissesANotice() =
        runTest {
            val (controller, _) = newController(sentences = emptyList())
            controller.start()
            runCurrent()
            controller.dismissNotice()
            assertNull(controller.state.value.notice)
        }
}
