package page.nostos.app.data

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import java.io.File
import java.util.UUID

/** One recorded clip read from the private cache, ready to upload. */
class RecordedAudio(
    val bytes: ByteArray,
    val fileName: String,
    val contentType: String,
)

/**
 * Records one push-to-talk clip into the app's private cache and deletes it
 * when the clip is read or discarded. Never logs audio or its path.
 */
interface VoiceRecorder {
    /** Starts a new recording. Returns false when the microphone could not start. */
    fun start(): Boolean

    /** Stops the recording, reads the bytes and deletes the cache file. */
    fun stop(): RecordedAudio?

    /** Stops the recording and deletes the cache file without uploading anything. */
    fun cancel()

    /** Deletes any leftover clip in the cache, called once at app start. */
    fun clearCache()
}

/** Android MediaRecorder voice notes in the app cache (AAC in an M4A container). */
class AndroidVoiceRecorder(
    context: Context,
    private val beforeStart: () -> Unit = {},
) : VoiceRecorder {
    private val appContext = context.applicationContext
    private val cacheDir = File(appContext.cacheDir, VOICE_CACHE_DIR)
    private var recorder: MediaRecorder? = null
    private var file: File? = null

    override fun start(): Boolean {
        cancel()
        if (!cacheDir.exists() && !cacheDir.mkdirs()) return false
        val target = File(cacheDir, "recording-${UUID.randomUUID()}.m4a")
        val next = createRecorder()
        return try {
            beforeStart()
            next.setAudioSource(MediaRecorder.AudioSource.MIC)
            next.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            next.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            next.setAudioChannels(1)
            next.setAudioSamplingRate(AUDIO_SAMPLE_RATE)
            next.setAudioEncodingBitRate(AUDIO_BIT_RATE)
            next.setOutputFile(target.absolutePath)
            next.prepare()
            next.start()
            recorder = next
            file = target
            true
        } catch (_: Throwable) {
            runCatching { next.release() }
            target.delete()
            false
        }
    }

    override fun stop(): RecordedAudio? {
        val active = recorder ?: return null
        val target = file
        recorder = null
        file = null
        return try {
            active.stop()
            val bytes = target?.takeIf { it.isFile && it.length() > 0 }?.readBytes()
            runCatching { active.release() }
            if (bytes == null || bytes.isEmpty()) {
                null
            } else {
                RecordedAudio(bytes = bytes, fileName = FILE_NAME, contentType = CONTENT_TYPE)
            }
        } catch (_: Throwable) {
            runCatching { active.release() }
            null
        } finally {
            target?.delete()
        }
    }

    override fun cancel() {
        val active = recorder
        recorder = null
        if (active != null) {
            runCatching { active.stop() }
            runCatching { active.release() }
        }
        file?.delete()
        file = null
    }

    override fun clearCache() {
        runCatching { cacheDir.deleteRecursively() }
    }

    private fun createRecorder(): MediaRecorder =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(appContext)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }

    companion object {
        const val VOICE_CACHE_DIR = "voice"
        const val FILE_NAME = "voice-note.m4a"
        const val CONTENT_TYPE = "audio/mp4"
        private const val AUDIO_SAMPLE_RATE = 44_100
        private const val AUDIO_BIT_RATE = 64_000
    }
}
