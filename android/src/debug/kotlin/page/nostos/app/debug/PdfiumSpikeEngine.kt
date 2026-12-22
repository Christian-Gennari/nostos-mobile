package page.nostos.app.debug

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import androidx.core.graphics.createBitmap
import io.legere.pdfiumandroid.PdfDocument
import io.legere.pdfiumandroid.PdfPage
import io.legere.pdfiumandroid.PdfTextPage
import io.legere.pdfiumandroid.PdfiumCore
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

/*
 * Route (c) of spike #7: PDFium through io.legere:pdfiumandroid 2.0.3, which
 * exposes FPDFText_CountChars / FPDFText_GetUnicode / FPDFText_GetCharBox.
 * This engine maps PDFium's user-space character boxes to the web format
 * (page fractions, origin top left, 5 decimals) for the page's CropBox and
 * /Rotate, and compares them with the web reference highlights.
 */
class PdfiumSpikeEngine(
    private val context: Context,
) {
    data class FracRect(
        val left: Double,
        val top: Double,
        val width: Double,
        val height: Double,
    ) {
        fun toJson(): JSONObject =
            JSONObject()
                .put("left", left)
                .put("top", top)
                .put("width", width)
                .put("height", height)
    }

    data class ReferenceHighlight(
        val id: String,
        val pageNumber: Int,
        val category: String,
        val selectedText: String,
        val rects: List<FracRect>,
    )

    var demoBitmap: Bitmap? = null
        private set
    var demoRects: List<FracRect> = emptyList()
        private set

    private class NormalizedText(
        val text: String,
        val starts: IntArray,
        val ends: IntArray,
    )

    private class PageData(
        val pageNumber: Int,
        val page: PdfPage,
        val textPage: PdfTextPage,
        val bbox: RectF,
        val rotationDegrees: Int,
        val chars: CharArray,
        val boxes: Array<RectF?>,
        val normalized: NormalizedText,
        val bitmap: Bitmap,
    ) {
        fun close() {
            runCatching { textPage.close() }
            runCatching { page.close() }
            runCatching { bitmap.recycle() }
        }
    }

    private class Bucket {
        var count = 0
        var phoneFound = 0
        var phoneSameWords = 0
        var painted = 0
        var boxes = 0
        var readbackSameWords = 0
        val overlaps = ArrayList<Double>()

        fun toJson(): JSONObject =
            JSONObject()
                .put("count", count)
                .put("phoneFound", phoneFound)
                .put("phoneSameWords", phoneSameWords)
                .put("painted", painted)
                .put("boxes", boxes)
                .put("readbackSameWords", readbackSameWords)
                .put(
                    "phoneOverlapMin",
                    overlaps.minOrNull()?.let { PdfiumSpikeEngine.round5(it) } ?: JSONObject.NULL,
                ).put(
                    "phoneOverlapMedian",
                    PdfiumSpikeEngine.median(overlaps)?.let { PdfiumSpikeEngine.round5(it) } ?: JSONObject.NULL,
                )
    }

    private data class LineGroup(
        var left: Double,
        var bottom: Double,
        var right: Double,
        var top: Double,
        var centerY: Double,
        var height: Double,
    )

    fun loadReferences(json: JSONObject): List<ReferenceHighlight> {
        val array = json.getJSONArray("highlights")
        val list = ArrayList<ReferenceHighlight>(array.length())
        for (index in 0 until array.length()) {
            val item = array.getJSONObject(index)
            val rectArray = item.getJSONArray("rects")
            val rects = ArrayList<FracRect>(rectArray.length())
            for (r in 0 until rectArray.length()) {
                val rect = rectArray.getJSONObject(r)
                rects.add(
                    FracRect(
                        left = rect.getDouble("left"),
                        top = rect.getDouble("top"),
                        width = rect.getDouble("width"),
                        height = rect.getDouble("height"),
                    ),
                )
            }
            list.add(
                ReferenceHighlight(
                    id = item.getString("id"),
                    pageNumber = item.getInt("pageNumber"),
                    category = item.getString("category"),
                    selectedText = item.getString("selectedText"),
                    rects = rects,
                ),
            )
        }
        return list
    }

    fun runFixture(
        fixtureFile: String,
        references: List<ReferenceHighlight>,
    ): JSONObject {
        val bytes =
            try {
                context.assets.open("fixtures/$fixtureFile").use { it.readBytes() }
            } catch (error: IOException) {
                return JSONObject().put("ok", false).put("error", "asset: ${error.message}")
            }
        val core = PdfiumCore(context)
        val pages = LinkedHashMap<Int, PageData>()
        val pageRenderMs = JSONObject()
        val startNs = System.nanoTime()
        val doc =
            try {
                core.newDocument(bytes)
            } catch (error: Throwable) {
                return JSONObject()
                    .put("ok", false)
                    .put("error", error::class.java.simpleName + ": " + (error.message ?: ""))
            }
        try {
            val openMs = elapsedMs(startNs)
            var firstPageMs: Double? = null
            var numPages = 0
            try {
                numPages = doc.getPageCount()
            } catch (error: Throwable) {
                return failure("pageCount", error)
            }

            fun pageData(pageNumber: Int): PageData {
                pages[pageNumber]?.let { return it }
                val pageStart = System.nanoTime()
                val page = doc.openPage(pageNumber - 1) ?: error("openPage($pageNumber) returned null")
                val textPage = page.openTextPage()
                val bbox = page.getPageBoundingBox()
                check(bbox.right > bbox.left && bbox.top > bbox.bottom) { "invalid page bounding box" }
                val rotationRaw = page.getPageRotation()
                val rotation = if (rotationRaw in 0..3) rotationRaw * 90 else 0
                val count = textPage.textPageCountChars()
                val chars = CharArray(count) { textPage.textPageGetUnicode(it) }
                val boxes = Array<RectF?>(count) { textPage.textPageGetCharBox(it) }
                val normalized = normalize(chars)
                val widthPt = max(1, page.getPageWidthPoint())
                val heightPt = max(1, page.getPageHeightPoint())
                val bitmapWidth = (widthPt * RENDER_SCALE).toInt().coerceAtLeast(1)
                val bitmapHeight = (heightPt * RENDER_SCALE).toInt().coerceAtLeast(1)
                val bitmap = createBitmap(bitmapWidth, bitmapHeight, Bitmap.Config.ARGB_8888)
                page.renderPageBitmap(bitmap, 0, 0, bitmapWidth, bitmapHeight)
                val data =
                    PageData(
                        pageNumber = pageNumber,
                        page = page,
                        textPage = textPage,
                        bbox = bbox,
                        rotationDegrees = rotation,
                        chars = chars,
                        boxes = boxes,
                        normalized = normalized,
                        bitmap = bitmap,
                    )
                pages[pageNumber] = data
                pageRenderMs.put(pageNumber.toString(), round1(elapsedMs(pageStart)))
                if (firstPageMs == null) {
                    firstPageMs = elapsedMs(startNs)
                }
                return data
            }

            val total = Bucket()
            val byCategory = LinkedHashMap<String, Bucket>()
            val byPage = LinkedHashMap<Int, Bucket>()
            var demoRecorded = false

            for (ref in references) {
                val page = pageData(ref.pageNumber)
                val categoryBucket = byCategory.getOrPut(ref.category) { Bucket() }
                val pageBucket = byPage.getOrPut(ref.pageNumber) { Bucket() }
                total.count++
                categoryBucket.count++
                pageBucket.count++

                // Phone to web: find the same words on the phone's text page,
                // select them, and produce the web highlight format.
                val quote = normalizeWords(ref.selectedText)
                val occurrences = occurrences(page.normalized.text, quote)
                if (occurrences.size == 1) {
                    val startPos = occurrences[0]
                    val endPos = startPos + quote.length
                    val rawStart = page.normalized.starts[startPos]
                    val rawEnd = page.normalized.ends[endPos - 1]
                    val phoneRects = rectsForRange(page, rawStart, rawEnd)
                    val phoneText =
                        buildString {
                            for (index in rawStart until rawEnd) {
                                append(if (page.chars[index] == HYPHEN_MARKER) '-' else page.chars[index])
                            }
                        }
                    total.phoneFound++
                    categoryBucket.phoneFound++
                    pageBucket.phoneFound++
                    if (sameWords(phoneText, ref.selectedText)) {
                        total.phoneSameWords++
                        categoryBucket.phoneSameWords++
                        pageBucket.phoneSameWords++
                    }
                    val overlap = rectOverlap(phoneRects, ref.rects)
                    total.overlaps.add(overlap)
                    categoryBucket.overlaps.add(overlap)
                    pageBucket.overlaps.add(overlap)
                }

                // Web to phone: draw the stored web highlight and read back
                // the words under its rectangles.
                if (ref.rects.isNotEmpty()) {
                    total.painted++
                    categoryBucket.painted++
                    pageBucket.painted++
                    total.boxes += ref.rects.size
                    categoryBucket.boxes += ref.rects.size
                    pageBucket.boxes += ref.rects.size
                    if (!demoRecorded) {
                        demoRecorded = true
                        demoBitmap = drawHighlight(page.bitmap, ref.rects)
                        demoRects = ref.rects
                    }
                }
                val readback = readWordsUnderRects(page, ref.rects)
                if (sameWords(readback, ref.selectedText)) {
                    total.readbackSameWords++
                    categoryBucket.readbackSameWords++
                    pageBucket.readbackSameWords++
                }
            }

            val categoriesJson = JSONObject()
            for ((key, bucket) in byCategory) categoriesJson.put(key, bucket.toJson())
            val pagesJson = JSONObject()
            for ((key, bucket) in byPage) pagesJson.put(key.toString(), bucket.toJson())
            val timings =
                JSONObject()
                    .put("openMs", PdfiumSpikeEngine.round1(openMs))
                    .put("firstPageMs", PdfiumSpikeEngine.round1(firstPageMs ?: 0.0))
                    .put("pageRenderMs", pageRenderMs)
            return JSONObject()
                .put("ok", true)
                .put("numPages", numPages)
                .put("renderScale", RENDER_SCALE)
                .put("count", total.count)
                .put("phoneFound", total.phoneFound)
                .put("phoneSameWords", total.phoneSameWords)
                .put(
                    "phoneOverlapMin",
                    total.overlaps.minOrNull()?.let { PdfiumSpikeEngine.round5(it) } ?: JSONObject.NULL,
                ).put(
                    "phoneOverlapMedian",
                    PdfiumSpikeEngine.median(total.overlaps)?.let { PdfiumSpikeEngine.round5(it) } ?: JSONObject.NULL,
                ).put("painted", total.painted)
                .put("boxes", total.boxes)
                .put("readbackSameWords", total.readbackSameWords)
                .put("byCategory", categoriesJson)
                .put("byPage", pagesJson)
                .put("timings", timings)
        } catch (error: Throwable) {
            return failure("run", error)
        } finally {
            if (demoBitmap == null && pages.isNotEmpty()) {
                val first = pages.values.first()
                demoBitmap = first.bitmap.copy(Bitmap.Config.ARGB_8888, true)
            }
            for (page in pages.values) {
                runCatching { page.close() }
            }
            pages.clear()
            runCatching { doc.close() }
        }
    }

    private fun failure(
        stage: String,
        error: Throwable,
    ): JSONObject =
        JSONObject()
            .put("ok", false)
            .put("error", "$stage: " + error::class.java.simpleName + ": " + (error.message ?: ""))

    private fun normalize(chars: CharArray): NormalizedText {
        val builder = StringBuilder(chars.size)
        val starts = ArrayList<Int>(chars.size)
        val ends = ArrayList<Int>(chars.size)

        fun append(
            ch: Char,
            start: Int,
            end: Int,
        ) {
            builder.append(ch)
            starts.add(start)
            ends.add(end)
        }
        var index = 0
        while (index < chars.size) {
            val ch = chars[index]
            when {
                ch == HYPHEN_MARKER -> {
                    append('-', index, index + 1)
                    if (builder.last() != ' ') append(' ', index, index + 1)
                    index++
                }

                ch.isWhitespace() -> {
                    var next = index + 1
                    while (next < chars.size && chars[next].isWhitespace()) next++
                    if (builder.isNotEmpty() && builder.last() != ' ') {
                        append(' ', index, next)
                    }
                    index = next
                }

                else -> {
                    append(ch, index, index + 1)
                    index++
                }
            }
        }
        while (builder.isNotEmpty() && builder.last() == ' ') {
            builder.setLength(builder.length - 1)
            starts.removeAt(starts.size - 1)
            ends.removeAt(ends.size - 1)
        }
        return NormalizedText(
            text = builder.toString(),
            starts = starts.toIntArray(),
            ends = ends.toIntArray(),
        )
    }

    private fun occurrences(
        haystack: String,
        needle: String,
    ): List<Int> {
        val result = ArrayList<Int>()
        if (needle.isEmpty()) return result
        var from = 0
        while (true) {
            val found = haystack.indexOf(needle, from)
            if (found < 0) break
            result.add(found)
            from = found + 1
        }
        return result
    }

    private fun rectsForRange(
        page: PageData,
        rawStart: Int,
        rawEnd: Int,
    ): List<FracRect> {
        val groups = ArrayList<LineGroup>()
        for (index in rawStart until rawEnd) {
            val ch = page.chars[index]
            if (ch.isWhitespace()) continue
            val box = page.boxes[index] ?: continue
            if (box.right <= box.left || box.top <= box.bottom) continue
            val centerY = (box.top + box.bottom) / 2.0
            val height = max((box.top - box.bottom).toDouble(), 1e-6)
            var placed = false
            for (group in groups) {
                if (abs(centerY - group.centerY) <= 0.75 * max(height, group.height)) {
                    group.left = min(group.left, box.left.toDouble())
                    group.bottom = min(group.bottom, box.bottom.toDouble())
                    group.right = max(group.right, box.right.toDouble())
                    group.top = max(group.top, box.top.toDouble())
                    group.centerY = (group.centerY + centerY) / 2.0
                    group.height = max(group.height, height)
                    placed = true
                    break
                }
            }
            if (!placed) {
                groups.add(
                    LineGroup(
                        left = box.left.toDouble(),
                        bottom = box.bottom.toDouble(),
                        right = box.right.toDouble(),
                        top = box.top.toDouble(),
                        centerY = centerY,
                        height = height,
                    ),
                )
            }
        }
        return groups.map { group ->
            val union =
                RectF(
                    group.left.toFloat(),
                    group.top.toFloat(),
                    group.right.toFloat(),
                    group.bottom.toFloat(),
                )
            toFraction(union, page.bbox, page.rotationDegrees)
        }
    }

    private fun toFraction(
        box: RectF,
        bbox: RectF,
        rotationDegrees: Int,
    ): FracRect {
        val xl = box.left.toDouble()
        val xr = box.right.toDouble()
        val yb = box.bottom.toDouble()
        val yt = box.top.toDouble()
        val cl = bbox.left.toDouble()
        val cb = bbox.bottom.toDouble()
        val cr = bbox.right.toDouble()
        val ct = bbox.top.toDouble()
        val cropWidth = cr - cl
        val cropHeight = ct - cb
        val xRange: Pair<Double, Double>
        val yRange: Pair<Double, Double>
        val outWidth: Double
        val outHeight: Double
        when (rotationDegrees) {
            90 -> {
                xRange = (yb - cb) to (yt - cb)
                yRange = (xl - cl) to (xr - cl)
                outWidth = cropHeight
                outHeight = cropWidth
            }

            180 -> {
                xRange = (cr - xr) to (cr - xl)
                yRange = (yt - cb) to (yb - cb)
                outWidth = cropWidth
                outHeight = cropHeight
            }

            270 -> {
                xRange = (ct - yt) to (ct - yb)
                yRange = (cr - xr) to (cr - xl)
                outWidth = cropHeight
                outHeight = cropWidth
            }

            else -> {
                xRange = (xl - cl) to (xr - cl)
                yRange = (ct - yt) to (ct - yb)
                outWidth = cropWidth
                outHeight = cropHeight
            }
        }
        return FracRect(
            left = round5(xRange.first / outWidth),
            top = round5(yRange.first / outHeight),
            width = round5((xRange.second - xRange.first) / outWidth),
            height = round5((yRange.second - yRange.first) / outHeight),
        )
    }

    private fun readWordsUnderRects(
        page: PageData,
        storedRects: List<FracRect>,
    ): String {
        if (storedRects.isEmpty()) return ""
        val builder = StringBuilder()
        var lastIndex = -1
        for (index in page.chars.indices) {
            val ch = page.chars[index]
            if (ch.isWhitespace()) continue
            val box = page.boxes[index] ?: continue
            if (box.right <= box.left || box.top <= box.bottom) continue
            val fraction = toFraction(box, page.bbox, page.rotationDegrees)
            val cx = fraction.left + fraction.width / 2.0
            val cy = fraction.top + fraction.height / 2.0
            val inside =
                storedRects.any { rect ->
                    cx >= rect.left && cx <= rect.left + rect.width &&
                        cy >= rect.top && cy <= rect.top + rect.height
                }
            if (!inside) continue
            if (lastIndex != -1 && index - lastIndex > 1) builder.append(' ')
            builder.append(if (ch == HYPHEN_MARKER) '-' else ch)
            lastIndex = index
        }
        return builder.toString()
    }

    private fun drawHighlight(
        bitmap: Bitmap,
        rects: List<FracRect>,
    ): Bitmap {
        val copy = bitmap.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(copy)
        val paint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(102, 240, 180, 41)
                style = Paint.Style.FILL
            }
        for (rect in rects) {
            canvas.drawRect(
                (rect.left * copy.width).toFloat(),
                (rect.top * copy.height).toFloat(),
                ((rect.left + rect.width) * copy.width).toFloat(),
                ((rect.top + rect.height) * copy.height).toFloat(),
                paint,
            )
        }
        return copy
    }

    companion object {
        private const val HYPHEN_MARKER = '\uFFFE'
        private const val RENDER_SCALE = 2.0

        fun round5(value: Double): Double = (value * 100000.0).roundToLong() / 100000.0

        fun round1(value: Double): Double = (value * 10.0).roundToLong() / 10.0

        fun normalizeWords(text: String): String = text.replace(Regex("\\s+"), " ").trim()

        fun sameWords(
            a: String,
            b: String,
        ): Boolean {
            val na = normalizeWords(a)
            val nb = normalizeWords(b)
            if (na == nb) return true
            return na.replace("- ", "-") == nb.replace("- ", "-")
        }

        fun median(values: List<Double>): Double? {
            if (values.isEmpty()) return null
            val sorted = values.sorted()
            val mid = sorted.size / 2
            return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2.0
        }

        fun rectOverlap(
            first: List<FracRect>,
            second: List<FracRect>,
        ): Double {
            var intersection = 0.0
            for (a in first) {
                val ax1 = a.left
                val ay1 = a.top
                val ax2 = a.left + a.width
                val ay2 = a.top + a.height
                for (b in second) {
                    val bx1 = b.left
                    val by1 = b.top
                    val bx2 = b.left + b.width
                    val by2 = b.top + b.height
                    val width = min(ax2, bx2) - max(ax1, bx1)
                    val height = min(ay2, by2) - max(ay1, by1)
                    if (width > 0 && height > 0) intersection += width * height
                }
            }
            val areaFirst = first.sumOf { max(0.0, it.width) * max(0.0, it.height) }
            val areaSecond = second.sumOf { max(0.0, it.width) * max(0.0, it.height) }
            val union = areaFirst + areaSecond - intersection
            return when {
                union > 0 -> intersection / union
                first.isEmpty() && second.isEmpty() -> 1.0
                else -> 0.0
            }
        }

        private fun elapsedMs(startNs: Long): Double = (System.nanoTime() - startNs) / 1_000_000.0
    }
}
