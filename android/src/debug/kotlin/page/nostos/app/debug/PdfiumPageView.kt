package page.nostos.app.debug

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import kotlin.math.min

/**
 * Minimal debug-only page view for the PDFium route: draws one rendered page
 * bitmap and the stored web highlight rectangles over it. Production would
 * draw the same rectangles in Compose.
 */
@SuppressLint("ViewConstructor")
class PdfiumPageView(
    context: Context,
    private val bitmap: Bitmap,
    private val rects: List<PdfiumSpikeEngine.FracRect>,
) : View(context) {
    private val pagePaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val pageRect = RectF()
    private val highlightPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(102, 240, 180, 41)
            style = Paint.Style.FILL
        }

    var drawnBoxes: Int = 0
        private set

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(Color.rgb(233, 233, 238))
        if (width == 0 || height == 0 || bitmap.isRecycled) return
        val scale = min(width.toFloat() / bitmap.width, height.toFloat() / bitmap.height)
        val pageWidth = bitmap.width * scale
        val pageHeight = bitmap.height * scale
        val left = (width - pageWidth) / 2f
        val top = (height - pageHeight) / 2f
        pageRect.set(left, top, left + pageWidth, top + pageHeight)
        canvas.drawBitmap(bitmap, null, pageRect, pagePaint)
        drawnBoxes = 0
        for (rect in rects) {
            val boxLeft = left + rect.left.toFloat() * pageWidth
            val boxTop = top + rect.top.toFloat() * pageHeight
            val boxRight = left + (rect.left + rect.width).toFloat() * pageWidth
            val boxBottom = top + (rect.top + rect.height).toFloat() * pageHeight
            canvas.drawRect(boxLeft, boxTop, boxRight, boxBottom, highlightPaint)
            drawnBoxes++
        }
    }
}
