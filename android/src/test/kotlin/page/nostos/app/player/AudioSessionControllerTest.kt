package page.nostos.app.player

import android.app.Application
import android.os.Bundle
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@androidx.annotation.OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AudioSessionControllerTest {
    private val context: Application = RuntimeEnvironment.getApplication()

    private fun accept(trusted: Boolean): MediaSession.ConnectionResult {
        val player = ExoPlayer.Builder(context).build()
        val session = MediaSession.Builder(context, player).build()
        try {
            val controller =
                MediaSession.ControllerInfo.createTestOnlyControllerInfo(
                    "page.nostos.test",
                    1,
                    1,
                    1,
                    1,
                    trusted,
                    Bundle.EMPTY,
                    false,
                )
            return acceptController(session, controller)
        } finally {
            session.release()
            player.release()
        }
    }

    @Test
    fun theNotificationControllerSeesThePlaylistAndCanControlPlayback() {
        val result = accept(trusted = true)

        assertTrue(result.isAccepted)
        assertTrue(result.availablePlayerCommands.contains(Player.COMMAND_GET_TIMELINE))
        assertTrue(result.availablePlayerCommands.contains(Player.COMMAND_PLAY_PAUSE))
        assertTrue(result.customLayout.isNullOrEmpty())
    }
}
