package page.nostos.shared.repository

/**
 * One word read on a photographed page. The edges are parts of the photo, 0 to
 * 1, so they hold at any size it is drawn. A word without a place has none.
 */
data class PageWord(
    val text: String,
    val line: Int = 0,
    val paragraph: Int = 0,
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 0f,
    val bottom: Float = 0f,
) {
    val placed: Boolean get() = right > left && bottom > top
}

/** Words without a place on the photo, for an engine that only gives lines. */
fun pageWordsFromLines(lines: List<String>): List<PageWord> =
    lines.flatMapIndexed { index, line ->
        line.split(whitespace).filter { it.isNotEmpty() }.map { PageWord(text = it, line = index) }
    }

/**
 * The words without what is not text: the shadow of the fold and the edge of
 * the facing page read as a stray letter or sign at some distance from a line.
 * A number stays, since a page number stands apart too. [shape] is the photo's
 * height over its width, as each edge is a part of its own side.
 */
fun withoutSpecks(
    words: List<PageWord>,
    shape: Float,
): List<PageWord> =
    words.groupBy { it.line }.values.flatMap { line ->
        if (line.all { plain(it.text).isEmpty() }) return@flatMap emptyList()
        val heights = line.filter { it.placed }.map { it.bottom - it.top }.sorted()
        val gap = (heights.getOrNull(heights.size / 2) ?: 0f) * shape * SPECK_GAP

        fun isShort(word: PageWord): Boolean {
            val letters = plain(word.text)
            return letters.length <= 2 && (letters.isEmpty() || !letters.all { it.isDigit() })
        }

        fun isApart(
            left: PageWord,
            right: PageWord,
        ): Boolean = left.placed && right.placed && right.left - left.right > gap

        val head = line.indices.takeWhile { it < line.lastIndex && isShort(line[it]) }
        val first = head.lastOrNull { isApart(line[it], line[it + 1]) }?.plus(1) ?: 0
        val tail = line.indices.reversed().takeWhile { it > first && isShort(line[it]) }
        val last = tail.lastOrNull { isApart(line[it - 1], line[it]) }?.minus(1) ?: line.lastIndex
        line.subList(first, last + 1)
    }

/**
 * The words as the book has them: lines run on, a word broken at the end of a
 * line is joined, and paragraphs stay apart.
 */
fun pageText(
    words: List<PageWord>,
    range: IntRange = words.indices,
): String =
    buildString {
        for (index in range) {
            val word = words.getOrNull(index) ?: continue
            val previous = words.getOrNull(index - 1)
            if (previous != null && index > range.first) {
                when {
                    word.paragraph != previous.paragraph -> append("\n\n")
                    isBroken(previous, word) -> deleteAt(lastIndex)
                    else -> append(' ')
                }
            }
            append(word.text)
        }
    }

/** The sentence that holds the word at [index]. */
fun sentenceAt(
    words: List<PageWord>,
    index: Int,
): IntRange {
    var first = index
    while (first > 0 && !endsSentence(words, first - 1)) first--
    var last = index
    while (last < words.lastIndex && !endsSentence(words, last)) last++
    return first..last
}

/** Every sentence of the page, in order. */
fun sentences(words: List<PageWord>): List<IntRange> {
    val found = mutableListOf<IntRange>()
    var next = 0
    while (next < words.size) {
        val sentence = sentenceAt(words, next)
        found += sentence
        next = sentence.last + 1
    }
    return found
}

/**
 * Where [quote] stands among the words of the page, or null when it does not
 * stand there. The quote can come from an ebook while the words were read from
 * a photo, so a few that differ do not matter.
 */
fun findOnPage(
    words: List<PageWord>,
    quote: String,
): IntRange? {
    // A word broken over two lines counts as one, held by both halves.
    val page = mutableListOf<Pair<String, IntRange>>()
    var index = 0
    while (index < words.size) {
        val broken = index < words.lastIndex && isBroken(words[index], words[index + 1])
        val text = if (broken) words[index].text + words[index + 1].text else words[index].text
        val last = if (broken) index + 1 else index
        plain(text).takeIf { it.isNotEmpty() }?.let { page += it to index..last }
        index = last + 1
    }
    val wanted = quote.split(whitespace).map(::plain).filter { it.isNotEmpty() }
    if (page.isEmpty() || wanted.isEmpty()) return null

    // Smith-Waterman: the stretch of the page that agrees with the quote best.
    var scores = IntArray(wanted.size + 1)
    var starts = IntArray(wanted.size + 1) { -1 }
    var heads = IntArray(wanted.size + 1)
    var agreed = IntArray(wanted.size + 1)
    var best = 0
    var bestAgreed = 0
    var found: IntRange? = null
    for (row in page.indices) {
        val nextScores = IntArray(wanted.size + 1)
        val nextStarts = IntArray(wanted.size + 1) { -1 }
        val nextHeads = IntArray(wanted.size + 1)
        val nextAgreed = IntArray(wanted.size + 1)
        for (column in 1..wanted.size) {
            val same = alike(page[row].first, wanted[column - 1])
            val across = scores[column - 1] + if (same) MATCH else MISS
            val skipQuote = nextScores[column - 1] + MISS
            val skipPage = scores[column] + MISS
            val score = maxOf(across, skipQuote, skipPage, 0)
            if (score == 0) continue
            nextScores[column] = score
            when (score) {
                across -> {
                    nextStarts[column] = if (scores[column - 1] == 0) row else starts[column - 1]
                    nextHeads[column] = if (scores[column - 1] == 0) column - 1 else heads[column - 1]
                    nextAgreed[column] = (if (scores[column - 1] == 0) 0 else agreed[column - 1]) + if (same) 1 else 0
                }

                skipPage -> {
                    nextStarts[column] = starts[column]
                    nextHeads[column] = heads[column]
                    nextAgreed[column] = agreed[column]
                }

                else -> {
                    nextStarts[column] = nextStarts[column - 1]
                    nextHeads[column] = nextHeads[column - 1]
                    nextAgreed[column] = nextAgreed[column - 1]
                }
            }
            if (score > best) {
                best = score
                bestAgreed = nextAgreed[column]
                // A misread word at either end belongs to the quote all the same.
                val before = nextHeads[column].takeIf { it <= MAX_LOST } ?: 0
                val after = (wanted.size - column).takeIf { it <= MAX_LOST } ?: 0
                val first = (nextStarts[column] - before).coerceAtLeast(0)
                val last = (row + after).coerceAtMost(page.lastIndex)
                found = page[first].second.first..page[last].second.last
            }
        }
        scores = nextScores
        starts = nextStarts
        heads = nextHeads
        agreed = nextAgreed
    }
    return found?.takeIf { bestAgreed * 2 >= wanted.size }
}

/** In line heights. Words of a justified line stand closer. */
private const val SPECK_GAP = 1.2f
private const val MATCH = 2
private const val MISS = -1
private const val MAX_LOST = 2
private const val MIN_FUZZY_LENGTH = 4
private val whitespace = Regex("\\s+")
private val sentenceEnd = Regex("[.!?…][\"'”’»)\\]]*$")
private val initial = Regex("^[\"'“‘«(]*\\p{Lu}\\.$")
private val titles =
    setOf("mr.", "mrs.", "ms.", "dr.", "st.", "prof.", "hr.", "fr.", "nr.", "no.", "vol.", "cf.", "t.ex.", "bl.a.", "e.g.", "i.e.")

private fun isBroken(
    word: PageWord,
    next: PageWord,
): Boolean =
    next.line != word.line &&
        next.paragraph == word.paragraph &&
        word.text.length > 1 &&
        word.text.last() in "-\u00AD‐" &&
        word.text[word.text.lastIndex - 1].isLetter() &&
        next.text.first().isLowerCase()

private fun endsSentence(
    words: List<PageWord>,
    index: Int,
): Boolean {
    val next = words.getOrNull(index + 1) ?: return true
    val word = words[index]
    if (next.paragraph != word.paragraph) return true
    if (!sentenceEnd.containsMatchIn(word.text)) return false
    if (initial.matches(word.text) || word.text.lowercase() in titles) return false
    // "Oh!" she said: the sentence goes on in lower case.
    return !next.text.first { it.isLetterOrDigit() || it == next.text.last() }.isLowerCase()
}

private fun plain(text: String): String = text.lowercase().filter { it.isLetterOrDigit() }

/** Equal, or one letter apart when the word is long enough for a misread. */
private fun alike(
    one: String,
    other: String,
): Boolean {
    if (one == other) return true
    val (short, long) = if (one.length <= other.length) one to other else other to one
    if (short.length < MIN_FUZZY_LENGTH || long.length - short.length > 1) return false
    val same = short.commonPrefixWith(long).length
    val rest = if (short.length == long.length) short.drop(same + 1) else short.drop(same)
    return rest == long.drop(same + 1)
}
