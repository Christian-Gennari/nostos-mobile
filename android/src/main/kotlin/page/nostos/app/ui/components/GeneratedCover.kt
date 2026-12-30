package page.nostos.app.ui.components

import page.nostos.app.ui.theme.NostosCoverCloth

/**
 * Which cloth a generated cover is bound in. It depends on the title alone,
 * which every surface knows, so a book has one colour everywhere. The web app
 * computes the same number (`coverCloth` in generated-cover.ts, 1-based there):
 * change the hash or the palette order in both.
 */
internal fun coverClothIndex(title: String): Int {
    val key = title.trim().lowercase().replace(Regex("\\s+"), " ")
    // FNV-1a over UTF-16 code units, 32 bit.
    var hash = 0x811c9dc5u
    for (char in key) {
        hash = (hash xor char.code.toUInt()) * 0x01000193u
    }
    return (hash % NostosCoverCloth.cloths.size.toUInt()).toInt()
}

/**
 * A leading article, with something left after it. The title's language is not
 * known here, so this is one list for the languages books most often come in.
 * `coverMonogram` in generated-cover.ts has the same list.
 */
private val leadingArticle =
    Regex(
        "^[^\\p{L}\\p{N}]*(?:(?:the|a|an|den|det|de|en|ett|der|die|das|ein|eine|het|een|" +
            "le|la|les|un|une|el|los|las|una|il|lo|gli)[\\s\\u00a0]+|l['’]\\s*)(?=.*[\\p{L}\\p{N}])",
        RegexOption.IGNORE_CASE,
    )

/**
 * The letter a thumbnail too small for a title shows: the first one after a
 * leading article, or half a shelf would read "T".
 */
internal fun coverMonogram(title: String): String {
    val filed = title.replaceFirst(leadingArticle, "")
    return (filed.firstOrNull { it.isLetterOrDigit() } ?: title.trim().firstOrNull())?.uppercase() ?: "?"
}

/**
 * The title's size as a fraction of the cover's width: smaller for a long
 * title, and small enough that its longest word fits on one line.
 */
internal fun coverTitleFraction(title: String): Float {
    val text = title.trim()
    val base =
        when {
            text.length > 80 -> 0.08f
            text.length > 45 -> 0.095f
            else -> 0.13f
        }
    val longest = text.split(Regex("\\s+")).maxOf { it.length }.coerceAtLeast(1)
    // 78% of the width is type area; a Newsreader letter averages 0.54em.
    return minOf(base, 0.78f / (longest * 0.54f)).coerceAtLeast(0.06f)
}
