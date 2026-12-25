package page.nostos.shared.readaloud

/**
 * The language rule for read-aloud: a book's declared language becomes a BCP 47
 * tag for the server's voices and the device's voice, or null when it cannot be
 * known. Ported from the web app's `read-aloud-language.ts`.
 */
private val LANGUAGE_NAMES: Map<String, String> =
    mapOf(
        "english" to "en",
        "italian" to "it",
        "italiano" to "it",
        "spanish" to "es",
        "español" to "es",
        "french" to "fr",
        "français" to "fr",
        "german" to "de",
        "deutsch" to "de",
        "portuguese" to "pt",
        "português" to "pt",
        "swedish" to "sv",
        "svenska" to "sv",
        "dutch" to "nl",
        "russian" to "ru",
        "polish" to "pl",
        "japanese" to "ja",
        "chinese" to "zh",
        "hindi" to "hi",
        "danish" to "da",
        "norwegian" to "no",
        "finnish" to "fi",
        "greek" to "el",
        "latin" to "la",
    )

/**
 * Three-letter ISO 639-2 codes, bibliographic and terminology forms, for the
 * languages above. Some EPUBs and catalogues write "eng" where the voices are
 * tagged "en".
 */
private val THREE_LETTER_CODES: Map<String, String> =
    mapOf(
        "eng" to "en",
        "ita" to "it",
        "spa" to "es",
        "fra" to "fr",
        "fre" to "fr",
        "deu" to "de",
        "ger" to "de",
        "por" to "pt",
        "swe" to "sv",
        "nld" to "nl",
        "dut" to "nl",
        "rus" to "ru",
        "pol" to "pl",
        "jpn" to "ja",
        "zho" to "zh",
        "chi" to "zh",
        "hin" to "hi",
        "dan" to "da",
        "nor" to "no",
        "fin" to "fi",
        "ell" to "el",
        "gre" to "el",
        "lat" to "la",
    )

private val LANGUAGE_TAG = Regex("^[a-z]{2,3}([-_][a-z0-9]{2,8})*$", RegexOption.IGNORE_CASE)

/**
 * A language tag from a book's declared language, which may be a tag ("en",
 * "pt-BR", "eng") or a name ("English"). Null when it is none of these, or is
 * "und" (undetermined): guessing would have a voice for the wrong language
 * read the book.
 */
fun languageTagFromCatalogue(language: String?): String? {
    val value = (language ?: "").trim()
    if (value.isEmpty()) return null
    if (LANGUAGE_TAG.matches(value)) {
        val parts = value.split('-', '_')
        val primary = parts.first()
        val rest = parts.drop(1)
        val lower = primary.lowercase()
        if (lower == "und") return null
        return (THREE_LETTER_CODES[lower] ?: primary) + rest.joinToString("") { "-$it" }
    }
    return LANGUAGE_NAMES[value.lowercase()]
}
