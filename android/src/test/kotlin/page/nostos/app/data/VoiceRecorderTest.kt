package page.nostos.app.data

import android.app.Application
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class VoiceRecorderTest {
    @Test
    fun clearCacheDeletesLeftoverVoiceFilesOnly() {
        val context: Application = RuntimeEnvironment.getApplication()
        val voiceDir = File(context.cacheDir, AndroidVoiceRecorder.VOICE_CACHE_DIR).apply { mkdirs() }
        val leftover = File(voiceDir, "recording-leftover.m4a").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val other = File(context.cacheDir, "keep.txt").apply { writeText("keep") }
        val recorder = AndroidVoiceRecorder(context)

        recorder.clearCache()

        assertFalse(voiceDir.exists())
        assertFalse(leftover.exists())
        assertTrue(other.isFile)
        other.delete()
    }

    @Test
    fun stopWithoutRecordingReturnsNullAndCancelIsSafe() {
        val recorder = AndroidVoiceRecorder(RuntimeEnvironment.getApplication())
        assertTrue(recorder.stop() == null)
        recorder.cancel()
        recorder.cancel()
    }
}
