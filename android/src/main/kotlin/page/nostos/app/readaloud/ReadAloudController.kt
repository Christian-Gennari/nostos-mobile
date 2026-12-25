package page.nostos.app.readaloud

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Where read aloud is: idle, starting the first sentence, playing or paused. */
enum class ReadAloudStatus {
    Idle,
    Starting,
    Playing,
    Paused,
}

/** A short message for the person: why the voice changed, or why it stopped. */
sealed interface ReadAloudNotice {
    /** Nothing on this page or after it can be read. */
    data object NothingToRead : ReadAloudNotice

    /** Neither the chosen voice nor the device's voice could speak. */
    data object Unavailable : ReadAloudNotice

    /** The server voice failed and the device's voice took over. */
    data class UsingDeviceVoice(
        val code: String?,
    ) : ReadAloudNotice
}

/** One immutable snapshot of the read-aloud controller. */
data class ReadAloudControllerState(
    val status: ReadAloudStatus = ReadAloudStatus.Idle,
    /** Playback speed, 1 = normal. */
    val rate: Double = 1.0,
    val notice: ReadAloudNotice? = null,
    /** True while a sentence has been asked for and no sound has started yet. */
    val buffering: Boolean = false,
    /** Which voice is speaking, by its id. */
    val activeVoiceId: String? = null,
) {
    val active: Boolean
        get() = status != ReadAloudStatus.Idle

    val playing: Boolean
        get() = status == ReadAloudStatus.Playing || status == ReadAloudStatus.Starting
}

/**
 * Drives read aloud for one open book: asks the reader for the next sentence,
 * hands it to a voice, and moves on when the voice is done.
 *
 * One sentence is in flight at a time. Every command that changes what should
 * be heard bumps [generation], which makes the loop that was waiting on the old
 * sentence step aside without touching the state the new command has set.
 *
 * Ported from the web app's `read-aloud-controller.ts`.
 */
class ReadAloudController(
    private val scope: CoroutineScope,
    initialRate: Double = 1.0,
    private val saveRate: (Double) -> Unit = {},
) {
    private val mutableState = MutableStateFlow(ReadAloudControllerState(rate = normaliseRate(initialRate)))
    val state: StateFlow<ReadAloudControllerState> = mutableState.asStateFlow()

    private var source: ReaderReadAloud? = null
    private var voice: ReadAloudVoice? = null
    private var fallback: ReadAloudVoice? = null
    private var speaking: ReadAloudVoice? = null
    private var current: ReadAloudSegment? = null
    private var generation = 0L
    private var moveJob: Job? = null

    /** True while a text reader is attached. */
    val available: Boolean
        get() = source != null

    internal val attachedSource: ReaderReadAloud?
        get() = source

    /**
     * @param voice tried first. When it cannot speak a sentence, [fallback]
     * takes over for the rest of the session with a notice saying why.
     */
    fun setVoices(
        voice: ReadAloudVoice?,
        fallback: ReadAloudVoice? = null,
    ) {
        this.voice = voice
        this.fallback = if (fallback != null && fallback !== voice) fallback else null
    }

    /** The reader whose book is read, or null while no text reader is mounted. */
    fun attach(newSource: ReaderReadAloud?) {
        if (source === newSource) return
        stop()
        moveJob?.cancel()
        moveJob = null
        source = newSource
        if (newSource != null) {
            moveJob =
                scope.launch {
                    var seen: Int? = null
                    newSource.userMoved.collect { moved ->
                        if (seen == null) {
                            seen = moved
                        } else if (moved != seen) {
                            seen = moved
                            // The person turned the page while the book was being read:
                            // carry on from where they went.
                            restartFromPage()
                        }
                    }
                }
        }
    }

    fun toggle() {
        when (mutableState.value.status) {
            ReadAloudStatus.Idle -> {
                scope.launch { start() }
            }

            ReadAloudStatus.Paused -> {
                resume()
            }

            else -> {
                pause()
            }
        }
    }

    suspend fun start() {
        val src = source ?: return
        val chosen = voice ?: return

        val startGeneration = ++generation
        mutableState.update { it.copy(notice = null) }
        speaking = chosen
        chosen.prime()
        mutableState.update { it.copy(activeVoiceId = chosen.id, status = ReadAloudStatus.Starting) }

        val segment = safely { src.begin() }
        if (startGeneration != generation) return
        if (segment == null) {
            finish(ReadAloudNotice.NothingToRead)
            return
        }

        scope.launch { run(segment, startGeneration) }
    }

    fun pause() {
        if (!mutableState.value.playing) return
        generation++
        speaking?.cancel()
        mutableState.update { it.copy(buffering = false, status = ReadAloudStatus.Paused) }
    }

    fun resume() {
        if (mutableState.value.status != ReadAloudStatus.Paused) return
        val segment = current ?: return
        speaking?.prime()
        val nextGeneration = ++generation
        scope.launch { run(segment, nextGeneration) }
    }

    fun stop() {
        if (mutableState.value.status == ReadAloudStatus.Idle) return
        generation++
        speaking?.cancel()
        source?.end()
        current = null
        mutableState.update { it.copy(buffering = false, status = ReadAloudStatus.Idle) }
    }

    fun next() {
        scope.launch { skip(1) }
    }

    fun previous() {
        scope.launch { skip(-1) }
    }

    fun setRate(rate: Double) {
        mutableState.update { it.copy(rate = rate) }
        try {
            saveRate(rate)
        } catch (_: Throwable) {
            // The speed still applies for this session.
        }

        // A sentence already being spoken keeps its speed, so say it again.
        if (mutableState.value.status == ReadAloudStatus.Playing) {
            val segment = current ?: return
            speaking?.cancel()
            val nextGeneration = ++generation
            scope.launch { run(segment, nextGeneration) }
        }
    }

    fun cycleRate() {
        val rates = READ_ALOUD_RATES
        val index = rates.indexOf(mutableState.value.rate)
        setRate(rates[(index + 1) % rates.size])
    }

    fun dismissNotice() {
        mutableState.update { it.copy(notice = null) }
    }

    private suspend fun skip(direction: Int) {
        val src = source ?: return
        val status = mutableState.value.status
        if (status == ReadAloudStatus.Idle || status == ReadAloudStatus.Starting) return

        val skipGeneration = ++generation
        speaking?.cancel()

        val segment = safely { src.step(direction) }
        if (skipGeneration != generation) return
        if (segment == null) {
            // Nothing that way: stay on the sentence we were on.
            val currentSegment = current
            if (status == ReadAloudStatus.Playing && currentSegment != null) {
                scope.launch { run(currentSegment, skipGeneration) }
            }
            return
        }

        if (status == ReadAloudStatus.Playing) {
            scope.launch { run(segment, skipGeneration) }
        } else {
            current = segment
        }
    }

    private suspend fun restartFromPage() {
        val src = source ?: return
        val status = mutableState.value.status
        if (status == ReadAloudStatus.Idle || status == ReadAloudStatus.Starting) return

        val pageGeneration = ++generation
        speaking?.cancel()

        val segment = safely { src.begin() }
        if (pageGeneration != generation) return
        if (segment == null) {
            finish(null)
            return
        }

        if (status == ReadAloudStatus.Playing) {
            scope.launch { run(segment, pageGeneration) }
        } else {
            current = segment
        }
    }

    private suspend fun run(
        first: ReadAloudSegment,
        startGeneration: Long,
    ) {
        var activeGeneration = startGeneration
        val src = source ?: return

        mutableState.update { it.copy(status = ReadAloudStatus.Playing) }
        var segment: ReadAloudSegment? = first

        while (segment != null) {
            val spokenSegment = segment
            current = spokenSegment
            val activeVoice = speaking ?: break

            val options = ReadAloudSpeakOptions(language = src.language(), rate = mutableState.value.rate)
            mutableState.update { it.copy(buffering = true) }
            // The sentence to say now is asked for first. A speech server that
            // renders one request at a time would otherwise make it wait behind
            // the ones that are only being fetched ahead.
            val speakingOptions =
                options.copy(
                    onStart = {
                        if (activeGeneration == generation) mutableState.update { it.copy(buffering = false) }
                    },
                )
            val outcomeJob =
                scope.async(start = CoroutineStart.UNDISPATCHED) {
                    activeVoice.speak(spokenSegment.text, speakingOptions)
                }
            activeVoice.prepare(src.upcoming(2), options)

            val outcome = outcomeJob.await()
            if (activeGeneration != generation) return
            mutableState.update { it.copy(buffering = false) }
            when (outcome) {
                ReadAloudOutcome.Cancelled -> {
                    return
                }

                ReadAloudOutcome.Failed -> {
                    val second = fallback
                    if (second != null && activeVoice !== second) {
                        speaking = second
                        mutableState.update {
                            it.copy(
                                activeVoiceId = second.id,
                                notice = ReadAloudNotice.UsingDeviceVoice(activeVoice.lastFailure()),
                            )
                        }
                        continue
                    }
                    finish(ReadAloudNotice.Unavailable)
                    return
                }

                ReadAloudOutcome.Ended -> {
                    segment = safely { src.step(1) }
                    if (activeGeneration != generation) return
                }
            }
        }

        finish(null)
    }

    private fun finish(notice: ReadAloudNotice?) {
        generation++
        source?.end()
        current = null
        mutableState.update {
            it.copy(
                buffering = false,
                status = ReadAloudStatus.Idle,
                notice = notice ?: it.notice,
            )
        }
    }

    private suspend fun <T> safely(work: suspend () -> T?): T? =
        try {
            work()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Throwable) {
            null
        }

    private fun normaliseRate(rate: Double): Double {
        if (!rate.isFinite()) return 1.0
        val fastest = READ_ALOUD_RATES.last()
        if (rate > fastest) return fastest
        return if (rate in READ_ALOUD_RATES) rate else 1.0
    }
}
