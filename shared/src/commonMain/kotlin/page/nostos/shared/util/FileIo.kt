package page.nostos.shared.util

/** The lowercase SHA-256 hex digest of the file at [path], or null when it cannot be read. */
expect fun sha256HexOfFile(path: String): String?

/** The byte length of the file at [path], or 0 when it cannot be read. */
expect fun fileLength(path: String): Long

/** Reads up to [length] bytes from [offset] of the file at [path], or null on failure. */
expect fun readFileChunk(
    path: String,
    offset: Long,
    length: Int,
): ByteArray?

/** Reads the whole file at [path], or null when it cannot be read. */
expect fun readFileBytes(path: String): ByteArray?

/** Deletes the file at [path] when it exists. */
expect fun deleteFilePath(path: String)
