package page.nostos.app.ui.reader

/** A rectangle in view pixels, kept independent of Android classes for unit tests. */
data class PixelBounds(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
)

/** Where the selection bar sits, in navigator-view pixels. */
data class SelectionBarPosition(
    val x: Float,
    val y: Float,
    val aboveSelection: Boolean,
)

/**
 * Places the selection bar above the selected words when there is room, else
 * below them and clear of the selection handles that hang there. It is centred
 * on the words, and never paints over the selection when either side fits.
 */
object SelectionBarPlacement {
    fun compute(
        selection: PixelBounds,
        viewportWidth: Float,
        viewportHeight: Float,
        barWidth: Float,
        barHeight: Float,
        margin: Float,
        topInset: Float,
        bottomInset: Float,
        handleGap: Float = margin,
    ): SelectionBarPosition {
        val safeTop = topInset + margin
        val safeBottom = viewportHeight - bottomInset - margin
        val aboveSpace = selection.top - margin - safeTop
        val belowSpace = safeBottom - selection.bottom - handleGap
        val above =
            when {
                aboveSpace >= barHeight -> true
                belowSpace >= barHeight -> false
                else -> aboveSpace >= belowSpace
            }
        val rawY =
            if (above) {
                selection.top - margin - barHeight
            } else {
                selection.bottom + handleGap
            }
        val minY = safeTop
        val maxY = (safeBottom - barHeight).coerceAtLeast(minY)
        val y = rawY.coerceIn(minY, maxY)
        val maxX = (viewportWidth - margin - barWidth).coerceAtLeast(margin)
        val x = ((selection.left + selection.right - barWidth) / 2f).coerceIn(margin, maxX)
        return SelectionBarPosition(x = x, y = y, aboveSelection = above)
    }
}
