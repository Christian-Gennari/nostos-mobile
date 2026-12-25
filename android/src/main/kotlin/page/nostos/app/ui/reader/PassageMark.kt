package page.nostos.app.ui.reader

import kotlinx.serialization.Serializable
import page.nostos.app.ui.reader.epub.EpubCfiBridge

/**
 * One end of a passage being marked: the reader it belongs to, where the
 * marked selection starts and ends, a few words to recognise it by, and the
 * chapter or page label when known. Mirrors `passage-mark.ts`.
 */
@Serializable
data class PassageMark(
    val format: String,
    val start: String,
    val end: String,
    val excerpt: String = "",
    val label: String? = null,
) {
    val isValid: Boolean
        get() =
            (format == FORMAT_EPUB || format == FORMAT_PDF) &&
                start.isNotBlank() &&
                end.isNotBlank()

    companion object {
        const val FORMAT_EPUB = "epub"
        const val FORMAT_PDF = "pdf"
    }
}

/** Local storage for the open passage mark, one per book, surviving reader visits. */
interface PassageMarkStore {
    fun read(bookId: String): PassageMark?

    fun write(
        bookId: String,
        mark: PassageMark?,
    )

    data object None : PassageMarkStore {
        override fun read(bookId: String): PassageMark? = null

        override fun write(
            bookId: String,
            mark: PassageMark?,
        ) = Unit
    }
}

/** The two-ended passage being reviewed on the save sheet. */
data class PassageDraftState(
    val format: String,
    val anchorKind: String,
    val start: String,
    val end: String,
    val title: String,
    val opening: String,
    val closing: String,
    val selectedText: String? = null,
    val note: String = "",
    val selectedTopicIds: Set<String> = emptySet(),
    val saving: Boolean = false,
    val failed: Boolean = false,
)

/** A few words from the start of a text, for a mark's label. */
fun passageExcerpt(
    text: String,
    length: Int = 60,
): String {
    val flat = text.replace(Regex("\\s+"), " ").trim()
    if (flat.length <= length) return flat
    val cut = flat.lastIndexOf(' ', length)
    val end = if (cut > length / 2) cut else length
    return flat.substring(0, end).trimEnd() + "…"
}

/** A range CFI's two ends as point CFIs, or a point CFI as both ends. */
fun cfiPointEnds(cfi: String): Pair<String, String>? {
    val trimmed = cfi.trim()
    if (!trimmed.startsWith("epubcfi(") || !trimmed.endsWith(")")) return null
    val body = trimmed.substring("epubcfi(".length, trimmed.length - 1)
    val parts = splitCfiCommas(body)
    return when (parts.size) {
        1 -> trimmed to trimmed
        3 -> "epubcfi(${parts[0]}${parts[1]})" to "epubcfi(${parts[0]}${parts[2]})"
        else -> null
    }
}

/**
 * Combines two point CFI ends into a range CFI when they live in the same
 * spine section, or returns null when no single range CFI can express them.
 */
fun cfiRangeFromEnds(
    start: String,
    end: String,
): String? {
    val a = start.trim()
    val b = end.trim()
    if (a == b) return a.takeIf { it.startsWith("epubcfi(") && it.endsWith(")") }
    if (!a.startsWith("epubcfi(") || !a.endsWith(")")) return null
    if (!b.startsWith("epubcfi(") || !b.endsWith(")")) return null
    if (EpubCfiBridge.parseSpineIndex(a) != EpubCfiBridge.parseSpineIndex(b)) return null
    val bodyA = a.substring("epubcfi(".length, a.length - 1)
    val bodyB = b.substring("epubcfi(".length, b.length - 1)
    var common = 0
    while (common < bodyA.length && common < bodyB.length && bodyA[common] == bodyB[common]) common++
    val slash = bodyA.substring(0, common).lastIndexOf('/')
    if (slash <= 0) return null
    val parent = bodyA.substring(0, slash)
    val startSuffix = bodyA.substring(slash)
    val endSuffix = bodyB.substring(slash)
    if (!startSuffix.startsWith("/") || !endSuffix.startsWith("/")) return null
    return "epubcfi($parent,$startSuffix,$endSuffix)"
}

/** Negative, zero or positive as [a] comes before, at or after [b] in the book. */
fun compareCfi(
    a: String,
    b: String,
): Int {
    val spineA = EpubCfiBridge.parseSpineIndex(a)
    val spineB = EpubCfiBridge.parseSpineIndex(b)
    if (spineA != null && spineB != null && spineA != spineB) return spineA.compareTo(spineB)
    val tokensA = cfiTokens(a)
    val tokensB = cfiTokens(b)
    for (index in 0 until minOf(tokensA.size, tokensB.size)) {
        val tokenA = tokensA[index]
        val tokenB = tokensB[index]
        val numberA = tokenA.toIntOrNull()
        val numberB = tokenB.toIntOrNull()
        val compared =
            if (numberA != null && numberB != null) {
                numberA.compareTo(numberB)
            } else {
                tokenA.compareTo(tokenB)
            }
        if (compared != 0) return compared
    }
    return tokensA.size.compareTo(tokensB.size)
}

/** The passage spanned by two marks, whichever was made first and in book order. */
fun orderedPassageEnds(
    a: PassageMark,
    b: PassageMark,
): Pair<String, String>? =
    when (a.format) {
        PassageMark.FORMAT_EPUB -> {
            val start = if (compareCfi(a.start, b.start) <= 0) a.start else b.start
            val end = if (compareCfi(a.end, b.end) >= 0) a.end else b.end
            start to end
        }

        PassageMark.FORMAT_PDF -> {
            val pages =
                listOf(a.start, a.end, b.start, b.end)
                    .mapNotNull { it.trim().toIntOrNull() }
                    .filter { it > 0 }
            if (pages.size != 4) return null
            pages.min().toString() to pages.max().toString()
        }

        else -> {
            null
        }
    }

private fun splitCfiCommas(body: String): List<String> {
    val parts = mutableListOf<String>()
    val current = StringBuilder()
    var escaped = false
    for (character in body) {
        if (character == ',' && !escaped) {
            parts += current.toString()
            current.setLength(0)
        } else {
            current.append(character)
        }
        escaped = character == '^' && !escaped
    }
    parts += current.toString()
    return parts
}

private fun cfiTokens(cfi: String): List<String> {
    var body = cfi.trim()
    if (body.startsWith("epubcfi(") && body.endsWith(")")) {
        body = body.substring("epubcfi(".length, body.length - 1)
    }
    body = body.substringAfter('!', body)
    return body.split('/', ':', '[', ']').filter { it.isNotBlank() }
}
