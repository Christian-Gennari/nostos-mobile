package page.nostos.app.ui.capture

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import page.nostos.app.R
import page.nostos.app.ui.components.LocalReducedMotion
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.shared.repository.PageWord
import page.nostos.shared.repository.pageText
import page.nostos.shared.repository.sentences
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val CROP_MILLIS = 320
private const val MARK_MILLIS = 700

/** Room around the text, as a part of the photo. */
private const val TEXT_MARGIN = 0.03f

/** How far under the top edge the marked passage comes to rest. */
private const val MARK_REST = 0.2f

/** A pen stroke is a little taller than the letters, and starts a little before them. */
private const val STROKE_HEIGHT = 1.25f
private const val STROKE_END = 0.25f

/**
 * The photographed page. It closes in on the text once that is read, and the
 * marked words carry the highlight the way a pen would leave it on paper. With
 * [onTapWord] the page itself is where the reader marks.
 */
@Composable
internal fun PagePhoto(
    photo: Bitmap,
    words: List<PageWord>,
    marked: IntRange?,
    modifier: Modifier = Modifier,
    drawMark: Boolean = false,
    onTapWord: ((Int) -> Unit)? = null,
    onMarkWords: (Int, Int) -> Unit = { _, _ -> },
) {
    val pen = NostosTheme.colors.pens.sage
    val reducedMotion = LocalReducedMotion.current
    val image = remember(photo) { photo.asImageBitmap() }
    val description = stringResource(R.string.page_capture_photo_description)
    val scroll = rememberScrollState()
    BoxWithConstraints(modifier.clipToBounds(), contentAlignment = Alignment.Center) {
        val density = LocalDensity.current
        val width = constraints.maxWidth.toFloat()
        val height = constraints.maxHeight.toFloat()
        val widest = with(density) { NostosSizes.pageTextMaxWidth.toPx() }
        val target = remember(words, photo, width, height, widest) { visiblePart(words, photo, width, height, widest) }

        @Composable
        fun eased(value: Float): Float {
            val now by animateFloatAsState(
                value,
                tween(if (reducedMotion) 0 else CROP_MILLIS, easing = FastOutSlowInEasing),
                label = "page",
            )
            return now
        }
        val part = Rect(eased(target.left), eased(target.top), eased(target.right), eased(target.bottom))
        // One scale for both directions; a photo that is narrow for the space is fitted by its height.
        val scale = width / (part.width * photo.width)
        val view = PageView(part, photo.width * scale, photo.height * scale)
        val drawn = remember(photo) { Animatable(if (drawMark && !reducedMotion) 0f else 1f) }
        LaunchedEffect(photo, drawMark, marked != null) {
            if (!drawMark || marked == null) return@LaunchedEffect
            if (!reducedMotion) drawn.snapTo(0f)
            words.getOrNull(marked.first)?.takeIf { it.placed }?.let { first ->
                scroll.scrollTo((view.rect(first).top - height * MARK_REST).roundToInt().coerceAtLeast(0))
            }
            drawn.animateTo(1f, tween(if (reducedMotion) 0 else MARK_MILLIS, easing = FastOutSlowInEasing))
        }
        val reach = with(density) { NostosSizes.pageTapReach.toPx() }
        val currentView by rememberUpdatedState(view)
        val currentTap by rememberUpdatedState(onTapWord)
        val currentMark by rememberUpdatedState(onMarkWords)
        val gestures =
            if (onTapWord == null) {
                Modifier
            } else {
                Modifier
                    .pointerInput(words) {
                        detectTapGestures { at -> currentView.wordAt(words, at, reach)?.let { currentTap?.invoke(it) } }
                    }.pointerInput(words) {
                        var from: Int? = null
                        detectDragGesturesAfterLongPress(
                            onDragStart = { at ->
                                from = currentView.wordAt(words, at, reach)
                                from?.let { currentMark(it, it) }
                            },
                        ) { change, _ ->
                            val start = from ?: return@detectDragGesturesAfterLongPress
                            currentView.wordAt(words, change.position, Float.MAX_VALUE)?.let { currentMark(start, it) }
                        }
                    }
            }
        Box(Modifier.fillMaxWidth().verticalScroll(scroll), contentAlignment = Alignment.TopCenter) {
            val pageHeight = with(density) { (part.height * view.height).toDp() }
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(pageHeight)
                    .semantics { contentDescription = description }
                    .then(gestures),
            ) {
                drawImage(
                    image = image,
                    dstOffset = IntOffset((-part.left * view.width).roundToInt(), (-part.top * view.height).roundToInt()),
                    dstSize = IntSize(view.width.roundToInt(), view.height.roundToInt()),
                    filterQuality = FilterQuality.Medium,
                )
                // One shape for all lines, so two that touch do not darken each other.
                drawPath(view.highlight(words, marked ?: return@Canvas, drawn.value), pen, blendMode = BlendMode.Multiply)
            }
            if (onTapWord != null) SentenceNodes(words, marked, view, density, onTapWord)
        }
    }
}

/** The page for a screen reader: every sentence can be found and kept. */
@Composable
private fun SentenceNodes(
    words: List<PageWord>,
    marked: IntRange?,
    view: PageView,
    density: Density,
    onTapWord: (Int) -> Unit,
) {
    val all = remember(words) { sentences(words) }
    Box(Modifier.fillMaxWidth()) {
        all.forEach { sentence ->
            val edges = sentence.map { words[it] }.filter { it.placed }.map(view::rect)
            if (edges.isEmpty()) return@forEach
            val box = edges.reduce { one, other -> Rect(min(one.left, other.left), one.top, max(one.right, other.right), other.bottom) }
            val text = pageText(words, sentence)
            Box(
                Modifier
                    .offset { IntOffset(box.left.roundToInt(), box.top.roundToInt()) }
                    .size(with(density) { box.width.coerceAtLeast(1f).toDp() }, with(density) { box.height.coerceAtLeast(1f).toDp() })
                    .semantics {
                        contentDescription = text
                        role = Role.Checkbox
                        selected = marked != null && sentence.first in marked
                        onClick {
                            onTapWord(sentence.first)
                            true
                        }
                    },
            )
        }
    }
}

/** Where the words of a page are on the screen. [width] and [height] are the whole photo's, in pixels. */
private class PageView(
    val part: Rect,
    val width: Float,
    val height: Float,
) {
    fun rect(word: PageWord): Rect =
        Rect(
            (word.left - part.left) * width,
            (word.top - part.top) * height,
            (word.right - part.left) * width,
            (word.bottom - part.top) * height,
        )

    fun wordAt(
        words: List<PageWord>,
        at: Offset,
        reach: Float,
    ): Int? =
        words.indices
            .filter { words[it].placed }
            .map { index ->
                val box = rect(words[index])
                val across = max(0f, max(box.left - at.x, at.x - box.right))
                val down = max(0f, max(box.top - at.y, at.y - box.bottom))
                index to hypot(across, down)
            }.minByOrNull { it.second }
            ?.takeIf { it.second <= reach }
            ?.first

    /** The pen's way over the marked words, line by line and as level as the lines are; [drawn] of it, 0 to 1. */
    fun highlight(
        words: List<PageWord>,
        marked: IntRange,
        drawn: Float,
    ): Path {
        val lines =
            marked
                .mapNotNull { words.getOrNull(it)?.takeIf(PageWord::placed) }
                .groupBy { it.line }
                .values
                .map { line -> line.map(::rect) }
        var ink = lines.sumOf { (it.last().right - it.first().left).toDouble() }.toFloat() * drawn
        val path = Path()
        for (boxes in lines) {
            if (ink <= 0f) break
            val length = boxes.last().right - boxes.first().left
            val half = boxes.map { it.height }.sorted()[boxes.size / 2] * STROKE_HEIGHT / 2f
            val slope = slope(boxes)
            val middle = boxes.map { it.center.y }.average().toFloat()
            val centre = boxes.map { it.center.x }.average().toFloat()
            val from = boxes.first().left - half * STROKE_END
            val to = boxes.first().left + min(length, ink) + half * STROKE_END
            val fromY = middle + slope * (from - centre)
            val toY = middle + slope * (to - centre)
            path.moveTo(from, fromY - half)
            path.lineTo(to, toY - half)
            path.lineTo(to, toY + half)
            path.lineTo(from, fromY + half)
            path.close()
            ink -= length
        }
        return path
    }

    /** How much a line rises or falls: a hand-held photo is never quite level. */
    private fun slope(boxes: List<Rect>): Float {
        val x = boxes.map { it.center.x }.average().toFloat()
        val y = boxes.map { it.center.y }.average().toFloat()
        val spread = boxes.sumOf { ((it.center.x - x) * (it.center.x - x)).toDouble() }.toFloat()
        if (boxes.size < 3 || spread == 0f) return 0f
        return boxes.sumOf { ((it.center.x - x) * (it.center.y - y)).toDouble() }.toFloat() / spread
    }
}

/**
 * The part of the photo to show: as wide as the text and at least as tall as
 * the space for it, so the table and the facing page stay out of view.
 */
private fun visiblePart(
    words: List<PageWord>,
    photo: Bitmap,
    width: Float,
    height: Float,
    widest: Float,
): Rect {
    val placed = words.filter { it.placed }
    val text =
        if (placed.isEmpty()) {
            Rect(0f, 0f, 1f, 1f)
        } else {
            Rect(
                max(0f, placed.minOf { it.left } - TEXT_MARGIN),
                max(0f, placed.minOf { it.top } - TEXT_MARGIN),
                min(1f, placed.maxOf { it.right } + TEXT_MARGIN),
                min(1f, placed.maxOf { it.bottom } + TEXT_MARGIN),
            )
        }
    // On a wide screen the lines stay as wide as a book's, not as wide as the screen.
    val wide = min(1f, text.width * max(1f, width / widest))
    val left = (text.center.x - wide / 2f).coerceIn(0f, 1f - wide)
    val needed = height / (width / (wide * photo.width)) / photo.height
    if (text.height >= needed) return Rect(left, text.top, left + wide, text.bottom)
    val tall = min(1f, needed)
    val top = (text.center.y - tall / 2f).coerceIn(0f, 1f - tall)
    return Rect(left, top, left + wide, top + tall)
}
