package page.nostos.shared.readaloud

import page.nostos.shared.protocol.SyncMapCueDto
import kotlin.math.abs
import kotlin.math.floor

/*
 * Pure read-along lookups, ported from the web app so the phone answers from a
 * prepared sync map without a network call: audio time to text cue, text
 * position to audio time, and the sentence around a text position.
 */

/** A span of normalized text: where it starts and how many characters it has. */
data class TextSpan(
    val start: Int,
    val length: Int,
)

/** A span inside one PDF page's local text layer. */
data class PdfCueSpan(
    val start: Int,
    val length: Int,
)

/**
 * Binary-search lookup for the active sentence cue at [audioMs].
 *
 * Cues are ordered by `startMs`. Holds the finished cue across short natural
 * pauses up to [pauseToleranceMs] and lights the next one slightly early, but
 * returns null inside real gaps such as an intro or an unaligned chapter.
 */
fun lookupSyncCueAtMs(
    cues: List<SyncMapCueDto>,
    audioMs: Double,
    pauseToleranceMs: Double = 750.0,
): SyncMapCueDto? {
    if (cues.isEmpty() || !audioMs.isFinite() || audioMs < 0.0) return null

    var lo = 0
    var hi = cues.lastIndex
    var candidate = -1
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        if (cues[mid].startMs <= audioMs) {
            candidate = mid
            lo = mid + 1
        } else {
            hi = mid - 1
        }
    }

    if (candidate >= 0) {
        val cue = cues[candidate]
        if (audioMs <= cue.endMs) return cue

        val next = cues.getOrNull(candidate + 1)
        if (
            next != null &&
            next.startMs - cue.endMs <= pauseToleranceMs * 2 &&
            audioMs - cue.endMs <= pauseToleranceMs
        ) {
            return cue
        }
        if (next != null && next.startMs - audioMs <= minOf(250.0, pauseToleranceMs)) {
            return next
        }
        return null
    }

    if (cues.first().startMs - audioMs <= minOf(250.0, pauseToleranceMs)) {
        return cues.first()
    }
    return null
}

/**
 * Nearest cue to [audioMs], even inside a long pause or unaligned gap.
 * Used when the reader explicitly returns to the audio position.
 */
fun lookupNearestSyncCueAtMs(
    cues: List<SyncMapCueDto>,
    audioMs: Double,
): SyncMapCueDto? {
    if (cues.isEmpty() || !audioMs.isFinite()) return null
    if (audioMs <= 0.0) return cues.first()

    var lo = 0
    var hi = cues.lastIndex
    var candidate = -1
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        if (cues[mid].startMs <= audioMs) {
            candidate = mid
            lo = mid + 1
        } else {
            hi = mid - 1
        }
    }
    val before = cues.getOrNull(candidate)
    val after = cues.getOrNull(candidate + 1)
    if (before == null) return after
    if (after == null) return before
    if (audioMs <= before.endMs) return before
    val distBefore = abs(audioMs - before.endMs)
    val distAfter = abs(after.startMs - audioMs)
    return if (distBefore <= distAfter) before else after
}

/** Stable identity of one cue, for deduplicating highlights. */
fun syncCueKey(cue: SyncMapCueDto): String = "${cue.spineIndex}:${cue.startOffset}:${cue.endOffset}:${cue.startMs}"

/** Longest excerpt sent to the server's on-demand alignment lookup. */
const val READ_ALONG_EXCERPT_MAX_CHARS = 800

/**
 * The visible prose excerpt starting at [offset], trimmed and cut cleanly at a
 * word boundary to at most [maxChars] characters. Never logged by callers.
 */
fun excerptFromVisibleProse(
    prose: String,
    offset: Int,
    maxChars: Int = READ_ALONG_EXCERPT_MAX_CHARS,
): String? {
    if (prose.isEmpty() || maxChars <= 0) return null
    val start = offset.coerceIn(0, prose.length)
    val visible = prose.substring(start).trimStart()
    if (visible.isEmpty()) return null
    if (visible.length <= maxChars) return visible
    val candidate = visible.substring(0, maxChars)
    val lastBreak = candidate.indexOfLast { it == ' ' || it == '\n' || it == '\t' || it == '\r' }
    val cut = if (lastBreak >= maxChars / 2) lastBreak else maxChars
    return visible.substring(0, cut).trimEnd().takeIf { it.isNotEmpty() }
}

/**
 * The alignment service's audio-time to cue lookup: holds the previous cue
 * across pauses up to [gapToleranceMs] and lights the next one slightly early.
 */
fun lookupByAudioMs(
    cues: List<SyncMapCueDto>,
    audioMs: Long,
    gapToleranceMs: Long = 1500L,
): SyncMapCueDto? {
    if (cues.isEmpty() || audioMs < 0L) return null

    var lo = 0
    var hi = cues.lastIndex
    var candidate = -1
    while (lo <= hi) {
        val mid = lo + ((hi - lo) shr 1)
        if (cues[mid].startMs <= audioMs) {
            candidate = mid
            lo = mid + 1
        } else {
            hi = mid - 1
        }
    }

    if (candidate >= 0) {
        val cue = cues[candidate]
        if (audioMs <= cue.endMs) return cue
        if (audioMs - cue.endMs <= gapToleranceMs) return cue
    }

    val next = cues.getOrNull(candidate + 1)
    if (next != null && next.startMs - audioMs <= gapToleranceMs) return next
    return null
}

/**
 * The alignment service's text-to-audio lookup: the audio timestamp in
 * seconds for a global text offset, or null when no cue is near it.
 */
fun lookupByGlobalTextOffset(
    cues: List<SyncMapCueDto>,
    globalTextOffset: Int,
    maxDistanceChars: Int = 400,
): Double? {
    if (cues.isEmpty() || globalTextOffset < 0) return null

    var lo = 0
    var hi = cues.lastIndex
    var candidate = -1
    while (lo <= hi) {
        val mid = lo + ((hi - lo) shr 1)
        if (cues[mid].globalStartOffset <= globalTextOffset) {
            candidate = mid
            lo = mid + 1
        } else {
            hi = mid - 1
        }
    }

    if (candidate >= 0) {
        val cue = cues[candidate]
        if (globalTextOffset <= cue.globalEndOffset) return cue.startMs / 1000.0
        if (globalTextOffset - cue.globalEndOffset <= maxDistanceChars) return cue.startMs / 1000.0
    }

    val next = cues.getOrNull(candidate + 1)
    if (next != null && next.globalStartOffset - globalTextOffset <= maxDistanceChars) {
        return next.startMs / 1000.0
    }
    return null
}

/**
 * The first cue on the visible page: the cue that contains [offset] in the
 * section, or the next one after it, or the last cue when the page is past it.
 */
fun epubCueAtOffset(
    sectionCues: List<SyncMapCueDto>,
    offset: Int?,
): SyncMapCueDto? {
    if (sectionCues.isEmpty()) return null
    if (offset == null) return sectionCues.first()

    var lo = 0
    var hi = sectionCues.size
    while (lo < hi) {
        val mid = (lo + hi) ushr 1
        if (sectionCues[mid].endOffset < offset) lo = mid + 1 else hi = mid
    }
    return sectionCues[minOf(lo, sectionCues.lastIndex)]
}

private val SENTENCE_ABBREVIATIONS =
    setOf("mr", "mrs", "ms", "dr", "st", "sr", "jr", "prof", "mme", "mlle", "hr", "fr", "vs", "no")
private const val SENTENCE_TERMINATORS = ".!?…。！？"
private const val SENTENCE_CLOSERS = "\"'”’)»」』】"
private const val SENTENCE_SPAN_MAX = 600

private fun isSpace(char: Char): Boolean =
    char.isWhitespace() || char == '\u00A0' || char == '\u2007' || char == '\u202F' || char == '\uFEFF'

/** Where the sentence ending with the terminator at [index] stops, or null. */
private fun endsSentenceAt(
    text: String,
    index: Int,
): Int? {
    val char = text.getOrNull(index) ?: return null
    if (char !in SENTENCE_TERMINATORS) return null

    var after = index + 1
    while (after < text.length && text[after] in SENTENCE_CLOSERS) after++

    val unspaced = char in "。！？"
    if (!unspaced && after < text.length && !isSpace(text[after])) return null

    var next = after
    while (next < text.length && isSpace(text[next])) next++
    if (next < text.length && text[next].isLowerCase()) return null

    if (char == '.') {
        val before = text.substring(maxOf(0, index - 12), index)
        val word =
            Regex("([\\p{L}]+)$")
                .find(before)
                ?.groupValues
                ?.get(1)
                .orEmpty()
        if (word.length == 1 || word.lowercase() in SENTENCE_ABBREVIATIONS) return null
    }
    return after
}

private fun sentenceEndBefore(
    text: String,
    start: Int,
): Boolean {
    var index = start - 1
    while (index >= 0 && isSpace(text[index])) index--
    while (index >= 0 && text[index] in SENTENCE_CLOSERS) index--
    if (index < 0) return false
    val after = endsSentenceAt(text, index)
    return after != null && after <= start
}

/**
 * The sentence around a position in one block's normalized text. [offset] is
 * the end of a word, so the sentence is the one that word belongs to. A line
 * break inside the block counts as a space. A sentence longer than a screenful
 * is cut to the part around the position rather than marking a whole page.
 */
fun sentenceSpanAt(
    text: String,
    offset: Int,
): TextSpan? {
    if (text.isEmpty()) return null
    var anchor = maxOf(0, minOf(text.length - 1, offset - 1))
    while (anchor > 0 && isSpace(text[anchor])) anchor--
    if (isSpace(text[anchor])) return null

    var start = anchor
    val earliest = maxOf(0, anchor - SENTENCE_SPAN_MAX)
    while (start > earliest && !sentenceEndBefore(text, start)) start--
    if (start == earliest && start > 0 && !sentenceEndBefore(text, start)) {
        val space = text.substring(start, anchor).indexOfFirst { isSpace(it) }
        if (space >= 0) start += space + 1
    }

    var end = anchor + 1
    val latest = minOf(text.length, anchor + SENTENCE_SPAN_MAX)
    var closed = false
    while (end < latest) {
        val after = endsSentenceAt(text, end)
        if (after != null) {
            end = after
            closed = true
            break
        }
        end++
    }
    if (!closed && end < text.length) {
        val slice = text.substring(anchor + 1, end)
        val space = slice.indexOfLast { isSpace(it) }
        if (space >= 0) end = anchor + 1 + space
    }

    while (start < end && isSpace(text[start])) start++
    while (end > start && isSpace(text[end - 1])) end--
    return if (end - start >= 2) TextSpan(start, end - start) else null
}

/** Normalize extracted EPUB source text the same way the book-text offsets do. */
fun normalizeEpubSourceText(value: String): String =
    value
        .replace(Regex("\\r\\n?"), "\n")
        .replace(Regex("[ \\t\\f\\v]+"), " ")
        .replace(Regex(" *\\n+ *"), "\n")
        .trim()

/**
 * The sentence around a normalized resource offset, as a span of the
 * resource's normalized text. Each entry of [blocks] is one text block; a
 * newline separates blocks, and a sentence never leaves its block.
 */
fun sentenceSpanInResource(
    blocks: List<String>,
    offset: Int,
): TextSpan? {
    var resourceOffset = 0
    for (block in blocks) {
        val normalized = normalizeEpubSourceText(block)
        if (normalized.isEmpty()) continue
        val end = resourceOffset + normalized.length
        if (offset <= end) {
            val span = sentenceSpanAt(normalized, maxOf(1, offset - resourceOffset)) ?: return null
            return TextSpan(resourceOffset + span.start, span.length)
        }
        resourceOffset = end + 1
    }
    return null
}

/**
 * The sentence being heard at [offset] in a chapter's reading [prose], one
 * line per block. The server answers with the start of a synced sentence or
 * the end of the words it heard, so an offset between two sentences belongs to
 * the one that starts there, and white space belongs to the one before it.
 */
fun heardSentenceSpan(
    prose: String,
    offset: Int,
): TextSpan? {
    if (prose.isEmpty() || offset < 0) return null
    val at = offset.coerceAtMost(prose.length)
    val startsWord = at < prose.length && !isSpace(prose[at])
    return sentenceSpanInResource(prose.split('\n'), if (startsWord) at + 1 else at)
}

/** Zero-based physical page index of a PDF sync cue. */
fun pdfCuePageIndex(cue: SyncMapCueDto): Int {
    val index = cue.pageIndex ?: cue.spineIndex
    return if (index >= 0) index else 0
}

/** One-based physical page number of a PDF sync cue. */
fun pdfCuePageNumber(cue: SyncMapCueDto): Int = pdfCuePageIndex(cue) + 1

/** Stable deduplication key for PDF cue highlights. */
fun pdfSyncCueKey(cue: SyncMapCueDto): String =
    "${pdfCuePageIndex(cue)}:${cue.normalizedOffset ?: cue.startOffset}:${cue.endOffset}:${cue.startMs}"

private class NormalizedText(
    val text: String,
    val rawIndex: IntArray,
)

private fun normalizeWithMap(input: String): NormalizedText {
    val text = StringBuilder()
    val raw = ArrayList<Int>(input.length)
    var pendingSpace = false
    for (index in input.indices) {
        val char = input[index]
        if (isSpace(char)) {
            if (text.isNotEmpty()) pendingSpace = true
            continue
        }
        if (pendingSpace) {
            text.append(' ')
            raw.add(index)
            pendingSpace = false
        }
        text.append(char)
        raw.add(index)
    }
    return NormalizedText(text.toString(), raw.toIntArray())
}

private class AnchorMatch(
    val rawStart: Int,
    val rawEnd: Int,
)

private fun findAnchor(
    pageText: String,
    anchorText: String,
): AnchorMatch? {
    val page = normalizeWithMap(pageText)
    val anchor = normalizeWithMap(anchorText)
    if (page.text.isEmpty() || anchor.text.isEmpty()) return null

    var index = page.text.indexOf(anchor.text)
    if (index < 0) index = page.text.lowercase().indexOf(anchor.text.lowercase())
    if (index < 0) {
        val words = anchor.text.split(' ')
        if (words.size >= 4) {
            for (count in words.size - 1 downTo 3) {
                val prefix = words.subList(0, count).joinToString(" ")
                if (prefix.length < 12) continue
                index = page.text.lowercase().indexOf(prefix.lowercase())
                if (index >= 0) {
                    val end = minOf(page.rawIndex.size - 1, index + prefix.length - 1)
                    return AnchorMatch(page.rawIndex[index], page.rawIndex[end] + 1)
                }
            }
        }
        return null
    }

    val endIndex = minOf(page.rawIndex.size - 1, index + anchor.text.length - 1)
    return AnchorMatch(page.rawIndex[index], page.rawIndex[endIndex] + 1)
}

/**
 * Resolve a PDF sync cue to an exact span in the local page text.
 *
 * The server anchors cues by `(pageIndex, normalizedOffset, anchorText)`. A
 * normalized offset is accepted when it agrees with the anchor text; when
 * local text differs slightly, the anchor text locates the sentence instead.
 */
fun resolvePdfCueSpan(
    rawText: String,
    cue: SyncMapCueDto,
): PdfCueSpan? {
    if (rawText.isEmpty()) return null

    val anchorText = cue.anchorText?.trim().orEmpty()
    val offset = cue.normalizedOffset ?: cue.startOffset
    val rawLength = cue.endOffset - cue.startOffset
    val fallbackLength = maxOf(1, minOf(if (rawLength > 0) rawLength else anchorText.length, rawText.length))
    val offsetStart = floor(offset.toDouble()).toInt()
    val offsetValid = offsetStart >= 0 && offsetStart < rawText.length

    if (offsetValid) {
        val length = maxOf(1, minOf(fallbackLength, rawText.length - offsetStart))
        if (anchorText.isEmpty()) return PdfCueSpan(offsetStart, length)

        val slice = rawText.substring(offsetStart, offsetStart + length)
        val normalizedSlice = normalizeWithMap(slice).text
        val normalizedAnchor = normalizeWithMap(anchorText).text
        if (normalizedSlice.equals(normalizedAnchor, ignoreCase = true)) {
            return PdfCueSpan(offsetStart, length)
        }

        val later = findAnchor(rawText, anchorText)
        if (later != null && abs(later.rawStart - offsetStart) <= 4) {
            return PdfCueSpan(later.rawStart, later.rawEnd - later.rawStart)
        }
    }

    if (anchorText.isNotEmpty()) {
        val found = findAnchor(rawText, anchorText)
        if (found != null && found.rawEnd > found.rawStart) {
            return PdfCueSpan(found.rawStart, found.rawEnd - found.rawStart)
        }
        return null
    }
    return null
}

/** The web reader's companion timestamp: `m:ss`, or `h:mm:ss` with [withHours]. */
fun formatCompanionTime(
    seconds: Double,
    withHours: Boolean = false,
): String {
    if (!seconds.isFinite() || seconds <= 0.0) return if (withHours) "0:00:00" else "0:00"
    val total = floor(seconds).toLong()
    val hours = total / 3600
    val minutes = (total % 3600) / 60
    val secs = total % 60
    return if (withHours) {
        "$hours:${minutes.toString().padStart(2, '0')}:${secs.toString().padStart(2, '0')}"
    } else {
        "$minutes:${secs.toString().padStart(2, '0')}"
    }
}
