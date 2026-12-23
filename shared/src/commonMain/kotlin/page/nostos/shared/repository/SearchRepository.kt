package page.nostos.shared.repository

import page.nostos.shared.store.AnnotationSearchRow
import page.nostos.shared.store.BookSearchRow
import page.nostos.shared.store.NostosDatabase
import page.nostos.shared.store.SearchQueryTokens
import page.nostos.shared.store.TopicEntity
import page.nostos.shared.store.buildFtsQuery
import page.nostos.shared.store.searchQueryTokens
import page.nostos.shared.store.toSummary
import page.nostos.shared.store.toTopic
import kotlin.math.abs

/**
 * Offline full-text search over books, annotations and topics.
 *
 * The fast path uses SQLite FTS4 prefix matching over the original text and a
 * diacritic-folded copy kept beside it in the index, so Swedish letters and
 * accents match while exact Swedish matches rank first. When the prefix path
 * finds nothing, a bounded Damerau-Levenshtein fallback lets small spelling
 * mistakes through (distance 1 for 3-6 letter tokens, 2 for 7 or more). Input
 * is split into Unicode letter and digit tokens, so FTS operators can never
 * break the query.
 */
class SearchRepository(
    private val db: NostosDatabase,
) {
    /** Searches every area; an input without letters or digits returns an empty result. */
    suspend fun search(
        query: String,
        limit: Int = 20,
    ): SearchResults {
        val match = buildFtsQuery(query) ?: return SearchResults(emptyList(), emptyList(), emptyList())
        val safeLimit = limit.coerceIn(1, 100)
        val tokens = searchQueryTokens(query)
        if (tokens.folded.isEmpty()) return SearchResults(emptyList(), emptyList(), emptyList())
        val fetchLimit = (safeLimit * 4).coerceAtMost(200)

        val bookRows = db.searchDao().searchBooks(match, fetchLimit)
        val annotationRows = db.searchDao().searchAnnotations(match, fetchLimit)
        val topicRows = db.searchDao().searchTopics(match, fetchLimit)
        val scratch = SearchScratch(tokens)
        if (bookRows.isNotEmpty() || annotationRows.isNotEmpty() || topicRows.isNotEmpty()) {
            return SearchResults(
                books =
                    rankBookRows(
                        bookRows,
                        tokens,
                        safeLimit,
                        scratch,
                    ) { listOf(it.title, it.author, it.subtitle, it.series, it.description) },
                annotations = rankAnnotationRows(annotationRows, tokens, safeLimit, scratch),
                topics = rankTopicRows(topicRows, tokens, safeLimit, scratch),
            )
        }

        // The exact prefix path found nothing: try a fast short-prefix FTS candidate pass first
        // so common mid/late-word typos stay in single-digit milliseconds even with 10,000+ notes.
        val candidateMatch = buildTypoCandidateFtsQuery(tokens.folded)
        if (candidateMatch != null && candidateMatch != match) {
            val candidateLimit = 400
            val candidateBooks =
                rankBookRows(
                    db.searchDao().searchBooks(candidateMatch, candidateLimit),
                    tokens,
                    safeLimit,
                    scratch,
                ) { listOf(it.title, it.author, it.subtitle, it.series, it.description) }
            val candidateAnnotations =
                rankAnnotationRows(
                    db.searchDao().searchAnnotations(candidateMatch, candidateLimit),
                    tokens,
                    safeLimit,
                    scratch,
                )
            val candidateTopics =
                rankTopicRows(
                    db.searchDao().searchTopics(candidateMatch, candidateLimit),
                    tokens,
                    safeLimit,
                    scratch,
                )
            if (candidateBooks.isNotEmpty() || candidateAnnotations.isNotEmpty() || candidateTopics.isNotEmpty()) {
                return SearchResults(
                    books = candidateBooks,
                    annotations = candidateAnnotations,
                    topics = candidateTopics,
                )
            }
        }

        // Fall back to a full scan when the typo is in the first characters.
        val fallbackBooks =
            rankBookRows(
                db.searchDao().allBooksForSearch(),
                tokens,
                safeLimit,
                scratch,
            ) { listOf(it.title, it.author, it.subtitle, it.series, it.description) }
        val fallbackAnnotations =
            rankAnnotationRows(db.searchDao().allAnnotationsForSearch(), tokens, safeLimit, scratch)
        val fallbackTopics = rankTopicRows(db.searchDao().allTopicsForSearch(), tokens, safeLimit, scratch)
        return SearchResults(
            books = fallbackBooks,
            annotations = fallbackAnnotations,
            topics = fallbackTopics,
        )
    }

    private fun buildTypoCandidateFtsQuery(foldedTokens: List<String>): String? {
        if (foldedTokens.isEmpty()) return null
        val prefixes =
            foldedTokens.take(12).map { token ->
                val prefixLen =
                    when {
                        token.length >= 4 -> 3
                        token.length >= 2 -> 2
                        else -> token.length
                    }
                "${token.take(prefixLen)}*"
            }
        return prefixes.joinToString(" AND ")
    }

    private fun rankBookRows(
        rows: List<BookSearchRow>,
        tokens: SearchQueryTokens,
        limit: Int,
        scratch: SearchScratch,
        fieldsOf: (BookSearchRow) -> List<String?>,
    ): List<BookSummary> =
        rows
            .map { row ->
                val score = scoreTokens(tokens, fieldsOf(row), scratch) ?: return@map null
                row to score
            }.filterNotNull()
            .sortedWith(compareBy({ it.second.tier }, { it.second.distance }))
            .take(limit)
            .map { it.first.toSummary() }

    private fun rankAnnotationRows(
        rows: List<AnnotationSearchRow>,
        tokens: SearchQueryTokens,
        limit: Int,
        scratch: SearchScratch,
    ): List<AnnotationSearchHit> =
        rows
            .map { row ->
                val score =
                    scoreTokens(
                        tokens,
                        listOf(row.passageTitle, row.selectedText, row.content, row.contextBefore, row.contextAfter),
                        scratch,
                    ) ?: return@map null
                row to score
            }.filterNotNull()
            .sortedWith(compareBy({ it.second.tier }, { it.second.distance }))
            .take(limit)
            .map { (row, _) ->
                AnnotationSearchHit(
                    id = row.id,
                    bookId = row.bookId,
                    kind = AnnotationKind.fromWire(row.kind),
                    selectedText = row.selectedText,
                    content = row.content,
                    passageTitle = row.passageTitle,
                    updatedAtMillis = row.updatedAtMillis,
                    highlightColour = row.highlightColour,
                )
            }

    private fun rankTopicRows(
        rows: List<TopicEntity>,
        tokens: SearchQueryTokens,
        limit: Int,
        scratch: SearchScratch,
    ): List<Topic> =
        rows
            .map { row ->
                val score = scoreTokens(tokens, listOf(row.name, row.description), scratch) ?: return@map null
                row to score
            }.filterNotNull()
            .sortedWith(compareBy({ it.second.tier }, { it.second.distance }))
            .take(limit)
            .map { it.first.toTopic() }

    internal data class MatchScore(
        val tier: Int,
        val distance: Int,
    )

    private class SearchScratch(
        query: SearchQueryTokens,
    ) {
        val rawPrefix = BooleanArray(query.folded.size)
        val foldedPrefix = BooleanArray(query.folded.size)
        val bestDistance = IntArray(query.folded.size)
        val maxDistance =
            IntArray(query.folded.size) { index ->
                val token = query.folded[index]
                if (token.any { it.isLetter() }) maxTypoDistance(token.length) else 0
            }
        val queryMask = LongArray(query.folded.size)
        val queryMaskComplete = BooleanArray(query.folded.size)
        var rawBuf = CharArray(64)
        var foldedBuf = CharArray(64)
        var prev2 = IntArray(32)
        var prev = IntArray(32)
        var current = IntArray(32)

        init {
            for (index in query.folded.indices) {
                var mask = 0L
                var complete = true
                for (char in query.folded[index]) {
                    val bit = charBit(char)
                    if (bit == 0L) {
                        complete = false
                        break
                    }
                    mask = mask or bit
                }
                queryMask[index] = mask
                queryMaskComplete[index] = complete
            }
        }

        fun reset() {
            rawPrefix.fill(false)
            foldedPrefix.fill(false)
            bestDistance.fill(Int.MAX_VALUE)
        }

        fun ensureWords(size: Int) {
            if (rawBuf.size < size) {
                rawBuf = rawBuf.copyOf(maxOf(size, rawBuf.size * 2))
                foldedBuf = foldedBuf.copyOf(maxOf(size * 2, foldedBuf.size * 2))
            }
        }

        fun ensureEdit(size: Int) {
            if (prev.size < size) {
                val next = maxOf(size, prev.size * 2)
                prev2 = IntArray(next)
                prev = IntArray(next)
                current = IntArray(next)
            }
        }
    }

    private fun scoreTokens(
        query: SearchQueryTokens,
        fields: List<String?>,
        scratch: SearchScratch,
    ): MatchScore? {
        val queryCount = query.folded.size
        if (queryCount == 0) return null
        scratch.reset()
        val rawPrefix = scratch.rawPrefix
        val foldedPrefix = scratch.foldedPrefix
        val bestDistance = scratch.bestDistance
        val maxDistance = scratch.maxDistance
        var sawWord = false
        for (field in fields) {
            if (field.isNullOrBlank()) continue
            val fieldLength = field.length
            scratch.ensureWords(fieldLength + 2)
            var index = 0
            while (index < fieldLength) {
                var char = field[index]
                if (isCombiningMark(char)) {
                    index++
                    continue
                }
                if (!char.isLetterOrDigit()) {
                    index++
                    continue
                }
                var rawLength = 0
                var foldedLength = 0
                while (index < fieldLength) {
                    char = field[index]
                    if (isCombiningMark(char)) {
                        index++
                        continue
                    }
                    if (!char.isLetterOrDigit()) break
                    if (rawLength == scratch.rawBuf.size || foldedLength + 2 > scratch.foldedBuf.size) {
                        scratch.ensureWords(scratch.rawBuf.size * 2)
                    }
                    scratch.rawBuf[rawLength++] = char.lowercaseChar()
                    foldedLength = appendFoldedChar(char, scratch.foldedBuf, foldedLength)
                    index++
                }
                if (rawLength == 0) continue
                sawWord = true
                var wordMask = 0L
                var wordMaskComplete = true
                for (position in 0 until foldedLength) {
                    val bit = charBit(scratch.foldedBuf[position])
                    if (bit == 0L) {
                        wordMaskComplete = false
                        break
                    }
                    wordMask = wordMask or bit
                }
                val foldedBuffer = scratch.foldedBuf
                val rawBuffer = scratch.rawBuf
                for (tokenIndex in 0 until queryCount) {
                    if (!rawPrefix[tokenIndex] && startsWithIgnoreCase(rawBuffer, rawLength, query.raw[tokenIndex])) {
                        rawPrefix[tokenIndex] = true
                    }
                    if (!foldedPrefix[tokenIndex] && startsWith(foldedBuffer, foldedLength, query.folded[tokenIndex])) {
                        foldedPrefix[tokenIndex] = true
                    }
                    if (!rawPrefix[tokenIndex] && !foldedPrefix[tokenIndex]) {
                        val allowed = maxDistance[tokenIndex]
                        if (allowed > 0 && abs(foldedLength - query.folded[tokenIndex].length) <= allowed) {
                            if (scratch.queryMaskComplete[tokenIndex] && wordMaskComplete) {
                                val common = bitCount(scratch.queryMask[tokenIndex] and wordMask)
                                val uniqueQuery = bitCount(scratch.queryMask[tokenIndex])
                                val uniqueWord = bitCount(wordMask)
                                if (uniqueQuery - common > allowed || uniqueWord - common > allowed) continue
                            }
                            val distance =
                                page.nostos.shared.repository.SearchRepository.Companion.boundedEditDistance(
                                    query.folded[tokenIndex],
                                    foldedBuffer,
                                    0,
                                    foldedLength,
                                    allowed,
                                    scratch,
                                )
                            if (distance < bestDistance[tokenIndex]) bestDistance[tokenIndex] = distance
                        }
                    }
                }
            }
        }
        if (!sawWord) return null
        var tier = 0
        var distance = 0
        for (tokenIndex in 0 until queryCount) {
            if (rawPrefix[tokenIndex]) continue
            if (foldedPrefix[tokenIndex]) {
                if (tier == 0) tier = 1
                continue
            }
            val best = bestDistance[tokenIndex]
            if (best > maxDistance[tokenIndex]) return null
            tier = 2
            distance += best
        }
        return MatchScore(tier, distance)
    }

    private fun startsWithIgnoreCase(
        buffer: CharArray,
        length: Int,
        prefix: String,
    ): Boolean {
        if (length < prefix.length) return false
        for (index in prefix.indices) {
            if (buffer[index] != prefix[index]) return false
        }
        return true
    }

    private fun startsWith(
        buffer: CharArray,
        length: Int,
        prefix: String,
    ): Boolean {
        if (length < prefix.length) return false
        for (index in prefix.indices) {
            if (buffer[index] != prefix[index]) return false
        }
        return true
    }

    private fun isCombiningMark(char: Char): Boolean =
        char in '\u0300'..'\u036F' ||
            char in '\u1AB0'..'\u1AFF' ||
            char in '\u1DC0'..'\u1DFF' ||
            char in '\u20D0'..'\u20FF' ||
            char in '\uFE20'..'\uFE2F'

    private fun appendFoldedChar(
        char: Char,
        buffer: CharArray,
        start: Int,
    ): Int {
        var offset = start
        val lower = char.lowercaseChar()
        when (lower) {
            'å', 'ä', 'á', 'à', 'â', 'ã', 'ā', 'ă', 'ą' -> {
                buffer[offset++] = 'a'
            }

            'ö', 'ó', 'ò', 'ô', 'õ', 'ø', 'ō', 'ő' -> {
                buffer[offset++] = 'o'
            }

            'é', 'è', 'ê', 'ë', 'ē', 'ė', 'ę' -> {
                buffer[offset++] = 'e'
            }

            'ü', 'ú', 'ù', 'û', 'ū', 'ů', 'ű' -> {
                buffer[offset++] = 'u'
            }

            'í', 'ì', 'î', 'ï', 'ī', 'į', 'ı' -> {
                buffer[offset++] = 'i'
            }

            'ñ', 'ń', 'ň' -> {
                buffer[offset++] = 'n'
            }

            'ç', 'ć', 'č', 'ĉ', 'ċ' -> {
                buffer[offset++] = 'c'
            }

            'ý', 'ÿ', 'ŷ' -> {
                buffer[offset++] = 'y'
            }

            'ž', 'ź', 'ż' -> {
                buffer[offset++] = 'z'
            }

            'š', 'ś', 'ş', 'ŝ' -> {
                buffer[offset++] = 's'
            }

            'ľ', 'ł', 'ĺ', 'ļ' -> {
                buffer[offset++] = 'l'
            }

            'ď', 'đ', 'ð' -> {
                buffer[offset++] = 'd'
            }

            'ť', 'ţ', 'ŧ' -> {
                buffer[offset++] = 't'
            }

            'ř', 'ŕ' -> {
                buffer[offset++] = 'r'
            }

            'æ' -> {
                buffer[offset++] = 'a'
                buffer[offset++] = 'e'
            }

            'œ' -> {
                buffer[offset++] = 'o'
                buffer[offset++] = 'e'
            }

            'ß' -> {
                buffer[offset++] = 's'
                buffer[offset++] = 's'
            }

            'þ' -> {
                buffer[offset++] = 't'
                buffer[offset++] = 'h'
            }

            else -> {
                buffer[offset++] = lower
            }
        }
        return offset
    }

    companion object {
        internal val wordRegex = Regex("[\\p{L}\\p{N}]+")

        /**
         * Optimal string alignment (Damerau-Levenshtein with adjacent
         * transposition) returning `maxDistance + 1` when the distance is
         * above [maxDistance].
         */
        internal fun boundedEditDistance(
            first: String,
            second: String,
            maxDistance: Int,
        ): Int {
            if (first == second) return 0
            val n = first.length
            val m = second.length
            if (abs(n - m) > maxDistance) return maxDistance + 1
            if (n == 0) return m
            if (m == 0) return n
            return boundedEditDistance(first, second.toCharArray(), 0, m, maxDistance, null)
        }

        private fun boundedEditDistance(
            first: String,
            second: CharArray,
            secondOffset: Int,
            secondLength: Int,
            maxDistance: Int,
            scratch: SearchScratch?,
        ): Int {
            val n = first.length
            val m = secondLength
            if (abs(n - m) > maxDistance) return maxDistance + 1
            if (n == 0) return m
            if (m == 0) return n
            val firstArray: IntArray
            val secondArray: IntArray
            val thirdArray: IntArray
            if (scratch != null) {
                scratch.ensureEdit(m + 1)
                firstArray = scratch.prev2
                secondArray = scratch.prev
                thirdArray = scratch.current
            } else {
                firstArray = IntArray(m + 1)
                secondArray = IntArray(m + 1)
                thirdArray = IntArray(m + 1)
            }
            var prev2 = firstArray
            var prev = secondArray
            var current = thirdArray
            for (j in 0..m) {
                prev[j] = j
                prev2[j] = j
            }
            for (i in 1..n) {
                current[0] = i
                for (j in 1..m) {
                    val secondChar = second[secondOffset + j - 1]
                    val cost = if (first[i - 1] == secondChar) 0 else 1
                    var value =
                        minOf(
                            prev[j] + 1,
                            current[j - 1] + 1,
                            prev[j - 1] + cost,
                        )
                    if (
                        i > 1 &&
                        j > 1 &&
                        first[i - 1] == second[secondOffset + j - 2] &&
                        first[i - 2] == secondChar
                    ) {
                        value = minOf(value, prev2[j - 2] + 1)
                    }
                    current[j] = value
                }
                val reclaimed = prev2
                prev2 = prev
                prev = current
                current = reclaimed
            }
            return prev[m]
        }
    }
}

private fun maxTypoDistance(length: Int): Int =
    when {
        length >= 7 -> 2
        length >= 3 -> 1
        else -> 0
    }

private fun charBit(char: Char): Long {
    val lower = char.lowercaseChar()
    return when (lower) {
        in 'a'..'z' -> 1L shl (lower - 'a')
        in '0'..'9' -> 1L shl (26 + (lower - '0'))
        else -> 0L
    }
}

private fun bitCount(value: Long): Int {
    var remaining = value
    var count = 0
    while (remaining != 0L) {
        remaining = remaining and (remaining - 1)
        count++
    }
    return count
}
