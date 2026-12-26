package page.nostos.app.ui.reader

/**
 * Splits a reading position into chapter index and within-chapter progression.
 * Used when a stored position has no CFI or only a whole-book percentage.
 */
data class ChapterPosition(
    val chapterIndex: Int,
    val withinChapter: Double,
)

object ReadingStartMath {
    fun chapterPositionForPercent(
        readingOrderSize: Int,
        percent: Double,
    ): ChapterPosition? {
        if (readingOrderSize <= 0) return null
        val safePercent = if (percent.isFinite()) percent.coerceIn(0.0, 100.0) else 0.0
        val fraction = safePercent / 100.0
        val exact = fraction * readingOrderSize
        val index = exact.toInt().coerceIn(0, readingOrderSize - 1)
        val within = (exact - index).coerceIn(0.0, 1.0)
        return ChapterPosition(chapterIndex = index, withinChapter = within)
    }
}
