package page.nostos.app.ui.reader

/**
 * Why a reader or player is being opened. Lookup launches from a note,
 * highlight, citation, search result or annotation never move the saved place.
 */
enum class ReaderOpenIntent(
    val wire: String,
) {
    LOOKUP("lookup"),
    CONTINUE("continue"),
    ;

    companion object {
        fun fromWire(value: String?): ReaderOpenIntent =
            if (value?.trim()?.equals(LOOKUP.wire, ignoreCase = true) == true) {
                LOOKUP
            } else {
                CONTINUE
            }
    }
}
