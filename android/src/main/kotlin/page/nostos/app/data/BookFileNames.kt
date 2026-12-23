package page.nostos.app.data

import java.util.Locale

private val BOOK_ID_PATTERN =
    Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")

private val KNOWN_EXTENSIONS =
    setOf(
        "epub",
        "m4b",
        "m4a",
        "mp3",
        "aac",
        "ogg",
        "opus",
        "flac",
        "wav",
        "pdf",
        "mobi",
        "azw3",
        "kepub",
        "zip",
        "cbz",
    )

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

/**
 * The local file name of one track of a multi-track audiobook. The name is
 * built only from a checked book id, a non-negative track number and a known
 * extension; it shares the book id prefix so removing the book removes it.
 */
internal fun safeTrackFileName(
    bookId: String,
    trackIndex: Int,
    format: String?,
    mimeType: String?,
): String? {
    if (!BOOK_ID_PATTERN.matches(bookId)) return null
    if (trackIndex < 0) return null
    val extension =
        extensionForMime(mimeType)
            ?: format?.trim()?.lowercase(Locale.ROOT)?.takeIf { it in KNOWN_EXTENSIONS }
            ?: "bin"
    return "$bookId.track$trackIndex.$extension"
}

private fun extensionForMime(mimeType: String?): String? =
    when (mimeType?.trim()?.lowercase(Locale.ROOT)) {
        "audio/mpeg", "audio/mp3" -> "mp3"
        "audio/mp4", "audio/x-m4a", "audio/m4a" -> "m4a"
        "audio/m4b", "audio/x-m4b" -> "m4b"
        "audio/aac", "audio/x-aac" -> "aac"
        "audio/ogg" -> "ogg"
        "audio/opus" -> "opus"
        "audio/flac", "audio/x-flac" -> "flac"
        "audio/wav", "audio/x-wav" -> "wav"
        else -> null
    }
