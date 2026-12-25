package page.nostos.app.player

import android.app.Application
import android.os.Bundle
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
            val button =
                CommandButton
                    .Builder(CommandButton.ICON_UNDEFINED)
                    .setSessionCommand(AudioCommands.saveClipCommand)
                    .setDisplayName("Save clip")
                    .build()
            return acceptController(session, controller, button)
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
        assertTrue(result.availableSessionCommands.contains(AudioCommands.saveClipCommand))
        assertEquals(1, result.customLayout?.size)
    }

    @Test
    fun anUntrustedControllerCannotSaveClips() {
        assertFalse(accept(trusted = false).availableSessionCommands.contains(AudioCommands.saveClipCommand))
    }
}
