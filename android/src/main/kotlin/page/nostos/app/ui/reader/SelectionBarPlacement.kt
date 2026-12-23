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
 * below them. It never paints over the selection when either side fits.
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
    ): SelectionBarPosition {
        val safeTop = topInset + margin
        val safeBottom = viewportHeight - bottomInset - margin
        val aboveSpace = selection.top - safeTop
        val belowSpace = safeBottom - selection.bottom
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
                selection.bottom + margin
            }
        val minY = safeTop
        val maxY = (safeBottom - barHeight).coerceAtLeast(minY)
        val y = rawY.coerceIn(minY, maxY)
        val maxX = (viewportWidth - margin - barWidth).coerceAtLeast(margin)
        val x = ((viewportWidth - barWidth) / 2f).coerceIn(margin, maxX)
        return SelectionBarPosition(x = x, y = y, aboveSelection = above)
    }
}
