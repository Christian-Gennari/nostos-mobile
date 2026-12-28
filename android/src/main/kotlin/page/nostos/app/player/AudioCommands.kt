package page.nostos.app.player

/** Media id helpers shared by the player and Android Auto. */
object AudioCommands {
    /** The media id of the Android Auto library root. */
    const val ROOT_ID = "nostos:root"

    /** Android Auto folder of audiobooks in progress. */
    const val CONTINUE_LISTENING_ID = "nostos:continue"

    /** Android Auto folder of downloaded audiobooks. */
    const val DOWNLOADED_ID = "nostos:downloaded"

    const val BOOK_PREFIX = "nostos:book:"
    const val PLAY_PREFIX = "nostos:play:"

    fun bookId(bookId: String): String = BOOK_PREFIX + bookId

    /** A playable Auto item for [bookId], starting at whole-book [startMs]. */
    fun playId(
        bookId: String,
        startMs: Long?,
    ): String = "$PLAY_PREFIX$bookId:${startMs ?: -1L}"
}
