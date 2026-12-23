package page.nostos.shared.util

/** Unicode NFC composition, matching the server's topic name folding. */
internal expect fun normalizeNfc(text: String): String

/**
 * Folds Latin letters and diacritics to plain ASCII lower case for tolerant
 * search matching: `å/ä -> a`, `ö -> o`, `é -> e`, `ü -> u`, and so on.
 * Original text is never replaced; it stays in the search index beside this
 * folded copy so exact Swedish matches rank ahead of folded ones.
 */
internal expect fun foldSearchText(text: String): String
