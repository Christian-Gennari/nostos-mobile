package page.nostos.app.ui.reader.pdf

import kotlin.math.abs

/*
 * Turns a PDF page's text fragments into text that can be read aloud, and
 * remembers where each fragment sits so the sentence being spoken can be
 * marked on the page.
 *
 * A PDF has no paragraphs or sentences, only positioned runs of glyphs. Three
 * things make the raw run order unpleasant to listen to, and are handled here:
 * a word hyphenated across a line break, a page number or running header in
 * the margin, and the missing space between two runs on one line.
 *
 * Ported from the web app's `pdf-read-aloud-text.ts`.
 */

/** One text run as pdf.js reports it (`getTextContent().items`). */
data class PdfTextItem(
    val str: String,
    /** [a, b, c, d, e, f]; e and f are the baseline's left end in PDF units. */
    val transform: List<Double>,
    val width: Double,
    val height: Double,
    val hasEol: Boolean = false,
)

/** The page's viewport at scale 1: its size and the PDF-to-viewport transform. */
data class PdfPageGeometry(
    val width: Double,
    val height: Double,
    val transform: List<Double>,
)

/** A rectangle as fractions (0 to 1) of the page, like a saved PDF highlight's. */
data class PageRect(
    val left: Double,
    val top: Double,
    val width: Double,
    val height: Double,
)

/** A stretch of [PdfPageText.text] and the rectangle of the page it occupies. */
data class PdfTextRun(
    val start: Int,
    var end: Int,
    val left: Double,
    val top: Double,
    val width: Double,
    val height: Double,
)

/** One line in the top or bottom margin and its type size against the page's text. */
data class MarginLine(
    /** The line's letters, without its page number. */
    val key: String,
    /** Its type size against the page's text. */
    val size: Double,
    /** How far down the page it stands, from 0 at the top to 1 at the bottom. */
    val at: Double,
)

/** One page's reading text and where each run sits. */
data class PdfPageText(
    /** The page's reading text. A newline separates blocks (a heading, a paragraph gap). */
    val text: String,
    val runs: List<PdfTextRun>,
    /** The lines at the top and bottom of the page, for spotting a running header on the pages nearby. */
    val marginLines: List<MarginLine>,
)

private data class Piece(
    var str: String,
    var left: Double,
    var top: Double,
    var width: Double,
    var height: Double,
)

private data class Line(
    val pieces: MutableList<Piece>,
    var text: String,
    var top: Double,
    var bottom: Double,
    var height: Double,
    /** The line opens a paragraph with a drop cap: it starts a block whatever the spacing says. */
    var opensParagraph: Boolean = false,
)

/** How much of the page, at the top and at the bottom, counts as margin. */
private const val MARGIN_ZONE = 0.075

/** A line that is only a number is a page number this close to the top or bottom. */
private const val PAGE_NUMBER_ZONE = 0.12

private val PAGE_NUMBER = Regex("^[\\s\\W]*(\\d{1,4}|[ivxlcdm]{1,7})[\\s\\W]*$", RegexOption.IGNORE_CASE)

/**
 * The page number at either end is left out, as are spaces and punctuation: a
 * scan sets "The U ncontrollability" on one page and "The Uncontrollability"
 * on the next. Other digits stay, so the dated entries of a diary
 * ("January 22nd", "January 23rd") are not taken for a running header.
 */
private fun marginKey(text: String): String =
    text
        .replace(Regex("^[\\s\\d.,:;·•|–—-]+|[\\s\\d.,:;·•|–—-]+$"), "")
        .replace(Regex("[^\\p{L}\\p{N}]"), "")
        .lowercase()

/** True when two margin lines are the same running header, allowing for a few misread letters in a scan. */
private fun sameMarginLine(
    key: String,
    other: String,
): Boolean {
    if (key == other) return true
    if (key.replace(Regex("\\D"), "") != other.replace(Regex("\\D"), "")) return false
    val longest = maxOf(key.length, other.length)
    if (minOf(key.length, other.length) < 8) return false
    return editDistance(key, other) <= (longest * 0.2).toInt()
}

private fun editDistance(
    a: String,
    b: String,
): Int {
    var previous = IntArray(b.length + 1) { it }
    for (i in 1..a.length) {
        val row = IntArray(b.length + 1)
        row[0] = i
        for (j in 1..b.length) {
            row[j] =
                minOf(
                    previous[j] + 1,
                    row[j - 1] + 1,
                    previous[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1,
                )
        }
        previous = row
    }
    return previous[b.length]
}

private val ENTITIES = mapOf("quot" to "\"", "apos" to "'", "amp" to "&", "lt" to "<", "gt" to ">")

private val LIGATURES =
    mapOf(
        '\uFB00' to "ff",
        '\uFB01' to "fi",
        '\uFB02' to "fl",
        '\uFB03' to "ffi",
        '\uFB04' to "ffl",
        '\uFB05' to "st",
        '\uFB06' to "st",
    )

private val ENTITY = Regex("&(quot|apos|amp|lt|gt|#\\d{2,5});")
private val PRIVATE_USE = Regex("[\\uF720-\\uF7FF]")
private val LIGATURE = Regex("[\\uFB00-\\uFB06]")
private val CONTROL = Regex("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F]")

/**
 * What a run says, as a voice can read it.
 *
 * Fonts set in small capitals or old-style figures often map those glyphs to
 * Adobe's private-use letters (U+F761 is a small-capital "a", U+F731 an
 * old-style "1"); a voice skips them, and "Tiberius" is heard as "T". Some
 * scans carry HTML entities ("&quot;") into their text, which a voice spells.
 */
private fun speakableRun(str: String): String =
    ENTITY
        .replace(str) { match ->
            val name = match.groupValues[1]
            if (name.startsWith("#")) {
                name.substring(1).toIntOrNull()?.let { codePoint -> String(Character.toChars(codePoint)) } ?: match.value
            } else {
                ENTITIES[name] ?: match.value
            }
        }.let { text -> PRIVATE_USE.replace(text) { match -> (match.value[0].code - 0xf700).toChar().toString() } }
        .let { text -> LIGATURE.replace(text) { match -> LIGATURES[match.value[0]] ?: match.value } }
        .let { text -> CONTROL.replace(text, "") }

private fun toLines(
    items: List<PdfTextItem>,
    page: PdfPageGeometry,
): List<Line> {
    val a = page.transform[0]
    val b = page.transform[1]
    val c = page.transform[2]
    val d = page.transform[3]
    val e = page.transform[4]
    val f = page.transform[5]
    val lines = mutableListOf<Line>()
    var current: Line? = null
    var previousBaseline = Double.NaN
    var breakNext = false

    for (item in items) {
        val str = speakableRun(item.str)
        if (str.isBlank()) {
            if (item.hasEol) breakNext = true
            continue
        }

        val x = item.transform[4]
        val y = item.transform[5]
        val height = abs(item.height).takeIf { it != 0.0 } ?: abs(item.transform[3]).takeIf { it != 0.0 } ?: 10.0
        // The viewport transform maps PDF space (origin bottom-left) to the page
        // as drawn (origin top-left). (x, y) is the left end of the baseline.
        val left = (a * x + c * y + e) / page.width
        val baseline = (b * x + d * y + f) / page.height
        val piece =
            Piece(
                str = str,
                left = left,
                top = baseline - height / page.height,
                width = abs(item.width) / page.width,
                height = height / page.height,
            )

        // A note number set small and raised beside a word ("civil17") is printed
        // but not read, and must not start a line of its own.
        val lastPiece = current?.pieces?.lastOrNull()
        if (
            lastPiece != null &&
            Regex("^\\d{1,3}$").matches(str.trim()) &&
            piece.height < lastPiece.height * 0.8 &&
            baseline < previousBaseline &&
            previousBaseline - baseline < lastPiece.height
        ) {
            if (item.hasEol) breakNext = true
            continue
        }

        // Next to a drop cap, a capital more than twice the height of the text,
        // the text's own size measures the line: the cap's would take in the lines
        // below it.
        val lastHeight = if (lastPiece != null) lastPiece.height * page.height else height
        val capital = { text: String -> Regex("^\\p{Lu}$").matches(text.trim()) }
        val dropCap =
            (capital(str) && height > 2 * lastHeight) ||
                (lastPiece != null && capital(lastPiece.str) && lastHeight > 2 * height)
        val tolerance = if (dropCap) minOf(height, lastHeight) else height
        val onBaseline = abs(baseline - previousBaseline) < (0.5 * tolerance) / page.height
        // Some OCR text layers mark every word as ending a line. A run that
        // carries on along the same baseline, a word space to the right, is still
        // the same line whatever the flag says.
        val continues =
            lastPiece != null &&
                piece.left >= lastPiece.left + lastPiece.width - (0.5 * height) / page.width &&
                piece.left - (lastPiece.left + lastPiece.width) < (2 * height) / page.width
        val sameLine = current != null && onBaseline && (!breakNext || continues)

        if (current == null || !sameLine) {
            current = Line(mutableListOf(), "", piece.top, baseline, piece.height)
            lines += current
        }

        current.pieces += piece
        current.top = minOf(current.top, piece.top)
        current.bottom = maxOf(current.bottom, baseline)
        previousBaseline = baseline
        breakNext = item.hasEol
    }

    for (line in lines) {
        closeUpLetterSpacing(line)
        line.text = line.pieces.joinToString("") { it.str }
        // The typical run height, not the tallest: a scanned page reports a
        // different height for every word, and one tall word is not a heading.
        line.height = median(line.pieces.map { it.height })
    }
    return joinDropCaps(lines, page)
}

/**
 * A line set letter-spaced through its runs ("b u t" " " "r a t h e r") has
 * its letters closed up; the spaces between runs still part the words.
 */
private fun closeUpLetterSpacing(line: Line) {
    val closeUp = { text: String ->
        Regex("(?<=\\p{L}) (?=[\\p{L},.;:!?])").replace(text, "")
    }
    val letters = { text: String ->
        val words = text.split(Regex("\\s+")).filter { it.isNotEmpty() }
        words.size to words.count { Regex("^\\p{L}$").matches(it) }
    }

    val whole = letters(line.pieces.joinToString(" ") { it.str })
    if (whole.first >= 6 && whole.second >= whole.first * 0.7) {
        for (piece in line.pieces) piece.str = closeUp(piece.str)
        return
    }
    // One run spaced out on an otherwise ordinary line ("d e p th s ,").
    for (piece in line.pieces) {
        val run = letters(piece.str)
        if (run.second >= 3 && run.second >= run.first * 0.6) piece.str = closeUp(piece.str)
    }
}

/**
 * A drop cap, the large first letter of a chapter, is its own run, often
 * listed before everything else on the page. It is put back in front of the
 * line beside it: "T" and "here are" are read as "There are".
 */
private fun joinDropCaps(
    lines: List<Line>,
    page: PdfPageGeometry,
): List<Line> {
    val typical = median(lines.map { it.height })
    return lines.filter { cap ->
        if (cap.pieces.size != 1 || !Regex("^\\p{Lu}$").matches(cap.text.trim())) return@filter true
        if (cap.height < typical * 2) return@filter true

        val piece = cap.pieces[0]
        val right = piece.left + piece.width
        val beside =
            lines
                .filter { line ->
                    if (line === cap || !Regex("^\\p{L}").containsMatchIn(line.text.trimStart())) return@filter false
                    val reach = (line.height * page.height) / page.width
                    val left = line.pieces[0].left
                    left > right - reach &&
                        left < right + reach &&
                        line.bottom > cap.top &&
                        line.bottom <= cap.bottom + line.height
                }.sortedBy { it.top }
                .firstOrNull()
        if (beside == null) return@filter true

        val first = beside.pieces[0]
        first.str = cap.text.trim() + first.str.trimStart()
        first.width += first.left - piece.left
        first.left = piece.left
        beside.text = beside.pieces.joinToString("") { it.str }
        beside.opensParagraph = true
        false
    }
}

/** The lower median: with few lines on a page, a paragraph gap must not pass for the usual spacing. */
private fun median(values: List<Double>): Double {
    if (values.isEmpty()) return 0.0
    val sorted = values.sorted()
    return sorted[(sorted.size - 1) shr 1]
}

/**
 * Builds the reading text of one page.
 *
 * [neighbourMargins] are the margin lines of nearby pages: a margin line that
 * also stands there (apart from its number) is a running header or footer and
 * is left out. A book often heads its left pages with its title and its right
 * pages with the chapter's, so the pages two away should be among them.
 */
fun buildPdfPageText(
    items: List<PdfTextItem>,
    page: PdfPageGeometry,
    neighbourMargins: List<MarginLine> = emptyList(),
): PdfPageText {
    val lines = toLines(items, page)
    val marginLines = mutableListOf<MarginLine>()
    val kept = mutableListOf<Line>()

    // A scan often sits well inside its page, its header far from the edge; the
    // header is still the line nearest the top.
    val topmost = lines.minOfOrNull { it.top } ?: 0.0
    val bottommost = lines.maxOfOrNull { it.bottom } ?: 0.0
    val bodyHeight = median(lines.map { it.height })

    for (line in lines) {
        // A line that only reaches into the margin counts: a page number set a
        // little low sits half in it.
        val outermost = line.top == topmost || line.bottom == bottommost
        val inMargin = outermost || line.top < MARGIN_ZONE || line.bottom > 1 - MARGIN_ZONE
        val nearEdge = line.top < PAGE_NUMBER_ZONE || line.bottom > 1 - PAGE_NUMBER_ZONE
        // Away from the edge, "(1970)" alone under a title is a year.
        val year = Regex("\\d{4}").containsMatchIn(line.text)
        if ((nearEdge || (outermost && !year)) && PAGE_NUMBER.matches(line.text)) continue
        if (inMargin && line.text.trim().length <= 80) {
            val key = marginKey(line.text)
            val size = line.pieces.maxOf { it.height } / (if (bodyHeight != 0.0) bodyHeight else 1.0)
            val at = line.top
            if (key.length >= 3) {
                marginLines += MarginLine(key = key, size = size, at = at)
                // A chapter's title is read even when the pages after it repeat it as
                // their running header: unlike the header there, it stands lower on the
                // page and is set larger. A scan's sizes vary from page to page, so a
                // line in the header's place is the header whatever its size.
                val repeated =
                    neighbourMargins.any { other ->
                        sameMarginLine(key, other.key) && (abs(at - other.at) < 0.04 || size < other.size * 1.15)
                    }
                if (repeated) continue
            }
        }
        kept += line
    }

    val spacing =
        median(
            kept.drop(1).mapIndexed { index, line -> line.bottom - kept[index].bottom }.filter { it > 0 },
        )

    var text = ""
    val runs = mutableListOf<PdfTextRun>()

    kept.forEachIndexed { index, line ->
        if (index > 0) {
            val previous = kept[index - 1]
            val gap = line.bottom - previous.bottom
            val newBlock =
                line.opensParagraph ||
                    (spacing > 0 && gap > spacing * 1.8) ||
                    // The text jumped back up the page: the next column.
                    gap < -spacing ||
                    // A clearly different type size: a heading, or the text after one.
                    abs(line.height - previous.height) > maxOf(line.height, previous.height) * 0.3

            val hyphenated =
                Regex("\\p{L}[-‐]$").containsMatchIn(text) &&
                    Regex("^\\p{Ll}").containsMatchIn(line.text.trimStart())
            if (newBlock) {
                text += "\n"
            } else if (hyphenated) {
                // "philo-" + "sophy": the hyphen only marked the line break.
                text = text.dropLast(1)
                val last = runs.lastOrNull()
                if (last != null && last.end > text.length) last.end = text.length
            } else if (!Regex("\\s$").containsMatchIn(text)) {
                text += " "
            }
        }

        line.pieces.forEachIndexed { position, piece ->
            var str = piece.str
            if (position == 0) str = str.trimStart()
            if (position == line.pieces.lastIndex) str = str.trimEnd()
            if (str.isEmpty()) return@forEachIndexed

            // Two runs on one line with a visible gap between them are two words.
            val previousPiece = line.pieces.getOrNull(position - 1)
            if (
                previousPiece != null &&
                !Regex("\\s$").containsMatchIn(text) &&
                !Regex("^\\s").containsMatchIn(str) &&
                piece.left - (previousPiece.left + previousPiece.width) > piece.height * 0.15
            ) {
                text += " "
            }

            val start = text.length
            text += str
            runs +=
                PdfTextRun(
                    start = start,
                    end = text.length,
                    left = piece.left,
                    top = piece.top,
                    width = piece.width,
                    height = piece.height,
                )
        }
    }

    return PdfPageText(text = text, runs = runs, marginLines = marginLines)
}

/** Where the characters `[start, start + length)` of the page text are drawn. */
fun rectsForPdfSpan(
    page: PdfPageText,
    start: Int,
    length: Int,
): List<PageRect> {
    val end = start + length
    val rects = mutableListOf<PageRect>()

    for (run in page.runs) {
        if (run.end <= start || run.start >= end) continue

        val size = (run.end - run.start).takeIf { it != 0 } ?: 1
        val from = (maxOf(start, run.start) - run.start).toDouble() / size
        val to = (minOf(end, run.end) - run.start).toDouble() / size
        val rect =
            PageRect(
                left = run.left + run.width * from,
                top = run.top,
                width = run.width * (to - from),
                height = run.height,
            )

        // Runs on one line become one rectangle, so the mark reads as a line of
        // text and not as a row of tiles.
        val previous = rects.lastOrNull()
        if (
            previous != null &&
            abs(previous.top - rect.top) < rect.height * 0.5 &&
            rect.left >= previous.left
        ) {
            val right = maxOf(previous.left + previous.width, rect.left + rect.width)
            val top = minOf(previous.top, rect.top)
            val bottom = maxOf(previous.top + previous.height, rect.top + rect.height)
            rects[rects.lastIndex] =
                PageRect(left = previous.left, top = top, width = right - previous.left, height = bottom - top)
        } else {
            rects += rect
        }
    }

    return rects
}
