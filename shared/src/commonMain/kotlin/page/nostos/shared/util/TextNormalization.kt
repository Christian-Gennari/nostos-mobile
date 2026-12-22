package page.nostos.shared.util

/** Unicode NFC composition, matching the server's topic name folding. */
internal expect fun normalizeNfc(text: String): String
