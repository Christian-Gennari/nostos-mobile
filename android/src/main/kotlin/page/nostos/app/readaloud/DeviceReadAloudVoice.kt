package page.nostos.app.readaloud

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * The phone's own text-to-speech engine, behind an interface so the voice can
 * be unit tested without the Android service.
 */
interface DeviceSpeechEngine {
    /**
     * Says [text] once. [onStart] fires when sound starts; [onDone] fires once
     * with [ReadAloudOutcome.Ended], [ReadAloudOutcome.Cancelled] or
     * [ReadAloudOutcome.Failed].
     */
    fun speak(
        text: String,
        rate: Double,
        language: String?,
        onStart: () -> Unit,
        onDone: (ReadAloudOutcome) -> Unit,
    )

    /** Stops speaking now. */
    fun cancel()

    /** Called from the tap that starts or resumes reading. */
    fun prime() {}

    fun shutdown()
}

/**
 * Reads with the phone's own TextToSpeech. It costs nothing, needs no server
 * and works offline. Like the web's `BrowserVoice`, each utterance has a
 * generous deadline: an engine that never reports its end must not stall the
 * book, and pausing is a stop followed by speaking the sentence again.
 */
class DeviceReadAloudVoice(
    private val engine: DeviceSpeechEngine,
    private val scope: CoroutineScope,
) : ReadAloudVoice {
    override val id: String = ID

    private var settle: ((ReadAloudOutcome) -> Unit)? = null
    private var deadline: Job? = null

    override fun prime() {
        try {
            engine.prime()
        } catch (_: Throwable) {
            // Speaking is attempted anyway.
        }
    }

    override suspend fun speak(
        text: String,
        options: ReadAloudSpeakOptions,
    ): ReadAloudOutcome {
        cancel()
        val rate = clampRate(options.rate)
        val result = CompletableDeferred<ReadAloudOutcome>()

        // The completion callback needs to identify itself so an old engine
        // callback can never settle a newer sentence.
        lateinit var finish: (ReadAloudOutcome) -> Unit
        finish = { outcome ->
            if (settle === finish) {
                settle = null
                deadline?.cancel()
                deadline = null
                if (!result.isCompleted) result.complete(outcome)
            }
        }
        settle = finish

        // About 3x a slow reading of the text, plus time to start.
        val deadlineMillis = ((text.length * 240.0) / rate + 8000.0).toLong().coerceAtLeast(0L)
        deadline =
            scope.launch {
                delay(deadlineMillis)
                finish(ReadAloudOutcome.Ended)
            }

        try {
            engine.speak(
                text = text,
                rate = rate,
                language = options.language,
                onStart = {
                    if (settle === finish) options.onStart?.invoke()
                },
                onDone = { outcome -> finish(outcome) },
            )
        } catch (_: Throwable) {
            finish(ReadAloudOutcome.Failed)
        }
        return result.await()
    }

    override fun cancel() {
        val current = settle
        try {
            engine.cancel()
        } catch (_: Throwable) {
            // Nothing to stop.
        }
        current?.invoke(ReadAloudOutcome.Cancelled)
    }

    private fun clampRate(rate: Double): Double = if (!rate.isFinite()) 1.0 else rate.coerceIn(0.5, 2.0)

    companion object {
        const val ID = "device"
    }
}

/**
 * TextToSpeech on this phone. One utterance is active at a time; callbacks
 * arrive on a binder thread and are posted to the main thread.
 */
class AndroidDeviceSpeechEngine(
    context: Context,
) : DeviceSpeechEngine {
    private val appContext = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var ready = false
    private var failed = false
    private var queued: (() -> Unit)? = null
    private var utteranceId = 0L
    private var activeId: String? = null
    private var onStart: (() -> Unit)? = null
    private var onDone: ((ReadAloudOutcome) -> Unit)? = null

    private fun ensureEngine() {
        if (tts != null) return
        tts =
            TextToSpeech(appContext) { status ->
                main.post {
                    if (status == TextToSpeech.SUCCESS) {
                        ready = true
                        configureListener()
                        val run = queued
                        queued = null
                        run?.invoke()
                    } else {
                        failed = true
                        val run = queued
                        queued = null
                        run?.invoke()
                    }
                }
            }
    }

    private fun configureListener() {
        tts?.setOnUtteranceProgressListener(
            object : UtteranceProgressListener() {
                override fun onStart(id: String?) {
                    main.post {
                        if (id != null && id == activeId) onStart?.invoke()
                    }
                }

                override fun onDone(id: String?) {
                    main.post {
                        if (id != null && id == activeId) finish(ReadAloudOutcome.Ended)
                    }
                }

                @Deprecated("Deprecated in Java")
                override fun onError(id: String?) {
                    main.post {
                        if (id != null && id == activeId) finish(ReadAloudOutcome.Failed)
                    }
                }

                override fun onError(
                    id: String?,
                    errorCode: Int,
                ) {
                    main.post {
                        if (id != null && id == activeId) finish(ReadAloudOutcome.Failed)
                    }
                }

                override fun onStop(
                    id: String?,
                    interrupted: Boolean,
                ) {
                    main.post {
                        if (id != null && id == activeId) finish(ReadAloudOutcome.Cancelled)
                    }
                }
            },
        )
    }

    private fun finish(outcome: ReadAloudOutcome) {
        activeId = null
        val done = onDone
        onStart = null
        onDone = null
        done?.invoke(outcome)
    }

    override fun speak(
        text: String,
        rate: Double,
        language: String?,
        onStart: () -> Unit,
        onDone: (ReadAloudOutcome) -> Unit,
    ) {
        ensureEngine()
        if (ready) {
            performSpeak(text, rate, language, onStart, onDone)
        } else if (failed) {
            onDone(ReadAloudOutcome.Failed)
        } else {
            queued = { performSpeak(text, rate, language, onStart, onDone) }
        }
    }

    private fun performSpeak(
        text: String,
        rate: Double,
        language: String?,
        onStart: () -> Unit,
        onDone: (ReadAloudOutcome) -> Unit,
    ) {
        val engine = tts
        if (engine == null || failed) {
            onDone(ReadAloudOutcome.Failed)
            return
        }
        activeId = null
        this.onStart = onStart
        this.onDone = onDone
        val id = "nostos-read-aloud-${++utteranceId}"
        activeId = id
        val tag = language?.trim()?.takeIf { it.isNotEmpty() }
        if (tag != null) {
            runCatching { engine.setLanguage(Locale.forLanguageTag(tag)) }
        }
        runCatching { engine.setSpeechRate(rate.toFloat()) }
        val result = engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, id)
        if (result == TextToSpeech.ERROR) finish(ReadAloudOutcome.Failed)
    }

    override fun cancel() {
        queued = null
        activeId = null
        onStart = null
        onDone = null
        runCatching { tts?.stop() }
    }

    override fun shutdown() {
        cancel()
        runCatching { tts?.shutdown() }
        tts = null
        ready = false
    }
}
