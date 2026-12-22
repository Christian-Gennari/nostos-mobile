package page.nostos.app.data

import java.util.Locale

private val BOOK_ID_PATTERN =
    Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")

private val KNOWN_EXTENSIONS =
    setOf("epub", "m4b", "mp3", "pdf", "mobi", "azw3", "kepub", "zip", "cbz")

/**
 * The local file name for a book, built only from a checked id and a known
 * extension. Server text never reaches a path; an unknown format gets `bin`.
 */
internal fun safeBookFileName(
    bookId: String,
    format: String?,
): String? {
    if (!BOOK_ID_PATTERN.matches(bookId)) return null
    val extension =
        format
            ?.trim()
            ?.lowercase(Locale.ROOT)
            ?.takeIf { it in KNOWN_EXTENSIONS } ?: "bin"
    return "$bookId.$extension"
}
