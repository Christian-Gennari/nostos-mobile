package page.nostos.app.player

import androidx.media3.session.SessionCommand

/** Custom MediaSession commands and media id helpers shared by the player and Android Auto. */
object AudioCommands {
    /** Lock-screen and notification command: save a 30-second clip at the playhead. */
    const val SAVE_CLIP_30S = "SAVE_CLIP_30S"

    /** The media id of the Android Auto library root. */
    const val ROOT_ID = "nostos:root"

    /** Android Auto folder of audiobooks in progress. */
    const val CONTINUE_LISTENING_ID = "nostos:continue"

    /** Android Auto folder of downloaded audiobooks. */
    const val DOWNLOADED_ID = "nostos:downloaded"

    const val BOOK_PREFIX = "nostos:book:"
    const val PLAY_PREFIX = "nostos:play:"

    val saveClipCommand: SessionCommand = SessionCommand(SAVE_CLIP_30S, android.os.Bundle.EMPTY)

    fun bookId(bookId: String): String = BOOK_PREFIX + bookId

    /** A playable Auto item for [bookId], starting at whole-book [startMs]. */
    fun playId(
        bookId: String,
        startMs: Long?,
    ): String = "$PLAY_PREFIX$bookId:${startMs ?: -1L}"
}
