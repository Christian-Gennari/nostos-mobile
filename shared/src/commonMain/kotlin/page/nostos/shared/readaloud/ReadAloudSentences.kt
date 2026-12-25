/*
 * Splits a book's text into the units read aloud, keeping each unit's offset
 * so the reader can mark the words being spoken.
 *
 * A newline is a hard break: the text readers put one between blocks
 * (paragraphs, headings, list items), and a heading has no full stop to end it.
 *
 * Ported from the web app's `read-aloud-sentences.ts`, so the phone marks and
 * speaks the same sentences as the web reader.
 */
package page.nostos.shared.readaloud

/** One spoken unit with its offset in the text that was split. */
data class SentenceSpan(
    /** Offset of the first character in the text that was split. */
    val start: Int,
    val length: Int,
    /** What is said for this span: the words, without note numbers or line references. */
    val text: String,
)

/** Shorter than this, a fragment such as “No.” joins its neighbour. */
private const val MIN_LENGTH = 24

/** Longer than this, a sentence is cut at a pause so no single request is huge. */
private const val MAX_LENGTH = 420

/** Titles and initials whose full stop does not end a sentence. */
private val ABBREVIATIONS =
    setOf(
        "mr",
        "mrs",
        "ms",
        "dr",
        "st",
        "sr",
        "jr",
        "prof",
        "mme",
        "mlle",
        "hr",
        "fr",
        "vs",
        "no",
        "sig",
        "dott",
        "sra",
        "srta",
        "ca",
        "etc",
        "cf",
        "vol",
        "fig",
        "bzw",
        "nr",
        "m",
    )

private const val SPACE_CLASS = "\\s\\u00A0\\u2007\\u202F\\uFEFF"

private data class Piece(
    val index: Int,
    val segment: String,
)

/** Sentence boundaries without a platform segmenter: a terminator, closers, then whitespace. */
private val BOUNDARY =
    Regex("[.!?…。！？]+[\"'”’)»」』】]*(?:[$SPACE_CLASS]+|$)")

private val ABBREVIATION_END =
    Regex("(^|[$SPACE_CLASS(\"“‘'«])([\\p{L}]{1,5})\\.[$SPACE_CLASS]*$")

private val NOTE_NUMBER =
    Regex("\\p{L}[.!?…,;:\u201D\"\u2019'»)]{1,2}(\\d{1,3})(?=[$SPACE_CLASS]|$)")

private val BRACKET_REFERENCE = Regex("\\[\\d{1,4}[A-Za-z]?\\]")

private val WHITESPACE_RUN = Regex("[$SPACE_CLASS]+")

private val HAS_SPOKEN_CHAR = Regex("[\\p{L}\\p{N}]")

private fun isSpace(character: Char): Boolean =
    character.isWhitespace() ||
        character == '\u00A0' ||
        character == '\u2007' ||
        character == '\u202F' ||
        character == '\uFEFF'

private fun fallbackPieces(block: String): List<Piece> {
    val pieces = mutableListOf<Piece>()
    var from = 0
    for (match in BOUNDARY.findAll(block)) {
        val end = match.range.last + 1
        pieces += Piece(index = from, segment = block.substring(from, end))
        from = end
    }
    if (from < block.length) pieces += Piece(index = from, segment = block.substring(from))
    return pieces
}

/** True when [text] stops at an abbreviation or an initial, not at a sentence end. */
private fun endsWithAbbreviation(text: String): Boolean {
    val match = ABBREVIATION_END.find(text) ?: return false
    val word = match.groupValues[2]
    if (word.length == 1 && word == word.uppercase()) return true
    return word.lowercase() in ABBREVIATIONS
}

private fun trimmedSpan(
    source: String,
    startIn: Int,
    endIn: Int,
): SentenceSpan? {
    var start = startIn
    var end = endIn
    while (start < end && isSpace(source[start])) start++
    while (end > start && isSpace(source[end - 1])) end--
    if (end <= start) return null
    return SentenceSpan(
        start = start,
        length = end - start,
        text = source.substring(start, end),
    )
}

/** Cuts an over-long sentence at the pause nearest the limit. */
private fun splitLong(
    source: String,
    span: SentenceSpan,
): List<SentenceSpan> {
    val out = mutableListOf<SentenceSpan>()
    var start = span.start
    val end = span.start + span.length

    while (end - start > MAX_LENGTH) {
        val window = source.substring(start, start + MAX_LENGTH)
        var cut = maxOf(window.lastIndexOf("; "), window.lastIndexOf(": "), window.lastIndexOf(", "))
        if (cut < MAX_LENGTH / 3) cut = window.lastIndexOf(' ')
        if (cut < MAX_LENGTH / 3) cut = MAX_LENGTH - 1
        val piece = trimmedSpan(source, start, start + cut + 1)
        if (piece != null) out += piece
        start = start + cut + 1
    }

    val rest = trimmedSpan(source, start, end)
    if (rest != null) out += rest
    return out
}

/**
 * Blanks out what is printed but never said: a note number glued to the word
 * before it ("drunk.185 So") and a bracketed line or page reference ("[1147A]").
 * Each is replaced by spaces of the same length, so every offset still points
 * at the same place in the original text.
 */
fun maskUnspokenMarkers(text: String): String {
    val numbersBlanked =
        NOTE_NUMBER.replace(text) { match ->
            val digits = match.groupValues[1]
            match.value.dropLast(digits.length) + " ".repeat(digits.length)
        }
    return BRACKET_REFERENCE.replace(numbersBlanked) { match -> " ".repeat(match.value.length) }
}

/** A span's text as it should be spoken: markers gone, whitespace collapsed. */
private fun spokenText(
    masked: String,
    start: Int,
    end: Int,
): String {
    val collapsed = WHITESPACE_RUN.replace(masked.substring(start, end), " ")
    var first = 0
    var last = collapsed.length
    while (first < last && isSpace(collapsed[first])) first++
    while (last > first && isSpace(collapsed[last - 1])) last--
    return collapsed.substring(first, last)
}

/** Splits [text] into the sentences read aloud, in reading order. */
@Suppress("UNUSED_PARAMETER")
fun splitReadAloudSentences(
    text: String,
    language: String? = null,
): List<SentenceSpan> {
    val spans = mutableListOf<SentenceSpan>()
    var blockStart = 0
    val masked = maskUnspokenMarkers(text)
    // The block split is on the masked text, which has the same length and
    // newlines as the original: blanking never removes a newline.
    for (block in masked.split('\n')) {
        val pieces = fallbackPieces(block)
        val blockSpans = mutableListOf<SentenceSpan>()
        var pendingStart: Int? = null

        for ((i, piece) in pieces.withIndex()) {
            val start = pendingStart ?: (blockStart + piece.index)
            val end = blockStart + piece.index + piece.segment.length
            val soFar = masked.substring(start, end)
            val isLast = i == pieces.size - 1

            // "Mr. Bennet" and "J. R. R. Tolkien" are one sentence.
            if (!isLast && endsWithAbbreviation(soFar)) {
                pendingStart = start
                continue
            }
            pendingStart = null

            val span = trimmedSpan(masked, start, end) ?: continue
            val previous = blockSpans.lastOrNull()
            if (previous != null && previous.length < MIN_LENGTH) {
                // A fragment is spoken together with what follows it.
                val joinedEnd = span.start + span.length
                blockSpans[blockSpans.lastIndex] =
                    SentenceSpan(
                        start = previous.start,
                        length = joinedEnd - previous.start,
                        text = masked.substring(previous.start, joinedEnd),
                    )
            } else {
                blockSpans += span
            }
        }

        // A trailing fragment has nothing after it in the block: it joins the
        // sentence before it instead.
        if (blockSpans.size > 1 && blockSpans.last().length < MIN_LENGTH) {
            val last = blockSpans.removeAt(blockSpans.lastIndex)
            val previous = blockSpans.last()
            val joinedEnd = last.start + last.length
            blockSpans[blockSpans.lastIndex] =
                SentenceSpan(
                    start = previous.start,
                    length = joinedEnd - previous.start,
                    text = masked.substring(previous.start, joinedEnd),
                )
        }

        for (span in blockSpans) {
            if (span.length > MAX_LENGTH) spans += splitLong(masked, span) else spans += span
        }

        blockStart += block.length + 1
    }

    return spans
        .map { span -> span.copy(text = spokenText(masked, span.start, span.start + span.length)) }
        .filter { span -> HAS_SPOKEN_CHAR.containsMatchIn(span.text) }
}

/** Index of the sentence containing [offset], or the first one after it. */
fun sentenceIndexAtOffset(
    spans: List<SentenceSpan>,
    offset: Int,
): Int {
    for (i in spans.indices) {
        if (spans[i].start + spans[i].length > offset) return i
    }
    return spans.size
}
