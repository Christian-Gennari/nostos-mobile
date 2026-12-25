package page.nostos.app.readaloud

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.PowerManager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import java.io.File

/** Plays one rendered sentence of audio and resolves when it ends, stops or fails. */
interface ReadAloudAudioPlayer {
    suspend fun play(
        audio: ByteArray,
        rate: Double,
        onStart: () -> Unit,
    ): ReadAloudOutcome

    fun cancel()

    fun release() {}

    /** Why the last playback failed, as a stable code. */
    fun lastFailure(): String? = null
}

/**
 * Reads with audio the server renders, one sentence per request, like the
 * web's `ServerVoice`.
 *
 * Renderings are kept by their text so a sentence fetched ahead is ready when
 * it is reached, and the previous sentence is replayed at a new speed without
 * asking the server again. A failed request is not remembered.
 *
 * Speed is applied on playback, so one rendering serves every speed. Audio
 * bytes are kept in memory only; the book's text is never logged.
 */
class ServerReadAloudVoice(
    private val scope: CoroutineScope,
    private val fetchAudio: suspend (text: String, voiceId: String?, language: String?) -> ByteArray,
    private val voiceId: () -> String?,
    private val player: ReadAloudAudioPlayer,
) : ReadAloudVoice {
    override val id: String = ID

    private val rendered = LinkedHashMap<String, Deferred<Result<ByteArray>>>()
    private var turn = 0L
    private var failure: String? = null
    private var playing = false

    /** Fetches sentences ahead while the current one plays. */
    override fun prepare(
        texts: List<String>,
        options: ReadAloudSpeakOptions,
    ) {
        for (text in texts) render(text, options.language)
    }

    override suspend fun speak(
        text: String,
        options: ReadAloudSpeakOptions,
    ): ReadAloudOutcome {
        cancel()
        val currentTurn = ++turn
        failure = null

        val result = render(text, options.language).await()
        if (currentTurn != turn) return ReadAloudOutcome.Cancelled
        val audio =
            result.getOrElse { error ->
                failure = codeOf(error)
                return ReadAloudOutcome.Failed
            }

        playing = true
        val outcome = player.play(audio, options.rate, onStart = { options.onStart?.invoke() })
        playing = false
        if (currentTurn != turn) return ReadAloudOutcome.Cancelled
        if (outcome == ReadAloudOutcome.Failed) {
            failure = player.lastFailure() ?: PLAYBACK_FAILED
        }
        return outcome
    }

    override fun cancel() {
        turn++
        if (playing) {
            playing = false
            player.cancel()
        }
    }

    override fun lastFailure(): String? = failure

    /**
     * Drops every sentence rendered so far. A new voice must call this, or the
     * sentences already heard would play again in the old voice.
     */
    fun forget() {
        rendered.clear()
    }

    private fun render(
        text: String,
        language: String?,
    ): Deferred<Result<ByteArray>> {
        val known = rendered.remove(text)
        if (known != null) {
            // Most recently used last, so trimming drops what is furthest behind.
            rendered[text] = known
            return known
        }

        lateinit var request: Deferred<Result<ByteArray>>
        request =
            scope.async(start = CoroutineStart.DEFAULT) {
                val result =
                    try {
                        Result.success(fetchAudio(text, voiceId(), language))
                    } catch (cancellation: kotlinx.coroutines.CancellationException) {
                        throw cancellation
                    } catch (error: Throwable) {
                        Result.failure(error)
                    }
                // A failed request is not remembered: the next attempt asks again.
                if (result.isFailure && rendered[text] === request) rendered.remove(text)
                result
            }
        rendered[text] = request
        while (rendered.size > KEEP) {
            val oldest = rendered.keys.first()
            rendered.remove(oldest)
        }
        return request
    }

    private fun codeOf(error: Throwable): String? =
        when (error) {
            is page.nostos.shared.protocol.NostosError.ServerError -> error.code
            else -> null
        }

    companion object {
        const val ID = "server"

        /** How many rendered sentences are kept: the one playing, those ahead, and a few behind. */
        const val KEEP = 12
        const val PLAYBACK_FAILED = "read_aloud_playback_failed"
    }
}

/**
 * Plays rendered audio bytes with Android's MediaPlayer. Bytes go to a private
 * cache file (the system player needs a file or descriptor); the file is
 * deleted as soon as the sentence ends or is cancelled.
 */
class AndroidReadAloudAudioPlayer(
    context: Context,
) : ReadAloudAudioPlayer {
    private val appContext = context.applicationContext
    private var active: ActivePlay? = null
    private var failure: String? = null

    private class ActivePlay(
        val result: CompletableDeferred<ReadAloudOutcome> = CompletableDeferred(),
    ) {
        var player: MediaPlayer? = null
        var file: File? = null
        var finished = false
    }

    override suspend fun play(
        audio: ByteArray,
        rate: Double,
        onStart: () -> Unit,
    ): ReadAloudOutcome {
        cancel()
        failure = null
        val play = ActivePlay()
        active = play
        val file = withContext(Dispatchers.IO) { writeTempFile(audio) }
        play.file = file
        if (active !== play || play.finished) {
            withContext(Dispatchers.IO) { file.delete() }
            return ReadAloudOutcome.Cancelled
        }

        try {
            val player = MediaPlayer()
            play.player = player
            player.setAudioAttributes(
                AudioAttributes
                    .Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            runCatching { player.setWakeMode(appContext, PowerManager.PARTIAL_WAKE_LOCK) }
            withContext(Dispatchers.IO) {
                player.setDataSource(file.absolutePath)
                player.prepare()
            }
            val clampedRate = if (rate.isFinite()) rate.coerceIn(0.5, 2.0) else 1.0
            runCatching { player.playbackParams = player.playbackParams.setSpeed(clampedRate.toFloat()) }
            player.setOnCompletionListener { finish(play, ReadAloudOutcome.Ended) }
            player.setOnErrorListener { _, _, _ ->
                failure = PLAYBACK_FAILED
                finish(play, ReadAloudOutcome.Failed)
                true
            }
            if (active !== play || play.finished) {
                release(play)
                return ReadAloudOutcome.Cancelled
            }
            player.start()
            onStart()
        } catch (_: Throwable) {
            finish(play, ReadAloudOutcome.Failed)
        }
        return play.result.await()
    }

    override fun cancel() {
        val play = active ?: return
        finish(play, ReadAloudOutcome.Cancelled)
    }

    override fun release() {
        cancel()
    }

    override fun lastFailure(): String? = failure

    private fun finish(
        play: ActivePlay,
        outcome: ReadAloudOutcome,
    ) {
        if (play.finished) return
        play.finished = true
        if (active === play) active = null
        release(play)
        play.result.complete(outcome)
    }

    private fun release(play: ActivePlay) {
        val player = play.player
        play.player = null
        if (player != null) {
            runCatching { player.setOnCompletionListener(null) }
            runCatching { player.setOnErrorListener(null) }
            runCatching { player.stop() }
            runCatching { player.release() }
        }
        val file = play.file
        play.file = null
        if (file != null) {
            runCatching { file.delete() }
        }
    }

    private fun writeTempFile(audio: ByteArray): File {
        val file = File.createTempFile("nostos-read-aloud-", ".audio", appContext.cacheDir)
        file.outputStream().use { it.write(audio) }
        return file
    }

    private companion object {
        const val PLAYBACK_FAILED = "read_aloud_playback_failed"
    }
}
