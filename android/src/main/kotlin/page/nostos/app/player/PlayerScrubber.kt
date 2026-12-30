package page.nostos.app.player

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import page.nostos.app.R
import page.nostos.app.ui.components.LocalReducedMotion
import page.nostos.app.ui.components.rememberNostosHaptics
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.shared.repository.AudioChapter
import page.nostos.shared.repository.AudioPlaybackMath
import kotlin.math.roundToInt

/**
 * The place shown by the progress bar: the finger's while it is on the bar,
 * and the player's the rest of the time.
 */
@Stable
internal class PlayerScrubState {
    /** The place under the finger, kept after release until the player reports its new place. */
    var target by mutableStateOf<Float?>(null)
        private set

    /** True while the finger is on the bar. */
    var scrubbing by mutableStateOf(false)
        private set

    fun moveTo(seconds: Float) {
        target = seconds
        scrubbing = true
    }

    /** Ends the drag and returns the place to seek to, or null when nothing moved. */
    fun release(): Float? {
        if (!scrubbing) return null
        scrubbing = false
        return target
    }

    fun onPlayerMoved() {
        if (!scrubbing) target = null
    }
}

/** The chapter starts to mark on the bar, as fractions. Empty when the marks would crowd it. */
internal fun chapterMarks(
    chapters: List<AudioChapter>,
    durationSeconds: Double,
    maxMarks: Int,
): List<Float> {
    if (durationSeconds <= 0.0 || chapters.size > maxMarks) return emptyList()
    return chapters
        .map { it.startSeconds }
        .filter { it > 0.0 && it < durationSeconds }
        .distinct()
        .sorted()
        .map { (it / durationSeconds).toFloat() }
}

/**
 * The audiobook progress bar: the whole book, with a small gap where a chapter
 * starts. A bubble above the finger shows the time and chapter it would go to.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlayerScrubber(
    player: PlayerUiState,
    scrub: PlayerScrubState,
    onSeek: (Double) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NostosTheme.colors
    val haptics = rememberNostosHaptics()
    val duration = player.durationSeconds.coerceAtLeast(0.0)
    val enabled = duration > 0.0
    val max = if (enabled) duration.toFloat() else 1f
    val position = (scrub.target ?: player.positionSeconds.toFloat()).coerceIn(0f, max)
    val chapterIndex = AudioPlaybackMath.chapterIndexAt(player.chapters, position.toDouble())
    val chapterTitle =
        player.chapters
            .getOrNull(chapterIndex)
            ?.title
            ?.takeIf { it.isNotBlank() }
    val timeLabel = AudioPlaybackMath.formatTime(position.toDouble())
    val description = stringResource(R.string.player_progress_description)
    val spokenPlace =
        stringResource(R.string.player_progress_state, timeLabel, AudioPlaybackMath.formatTime(duration))
    val spokenState = if (chapterTitle == null) spokenPlace else "$spokenPlace, $chapterTitle"

    LaunchedEffect(player.positionSeconds) { scrub.onPlayerMoved() }

    val sliderState = remember(player.bookId, max) { SliderState(value = position, trackRange = 0f..max) }
    LaunchedEffect(sliderState, position) { sliderState.value = position }

    val animation = if (LocalReducedMotion.current) snap<Dp>() else tween(NostosSizes.PLAYER_SCRUB_ANIMATION_MILLIS)
    val thumbSize by animateDpAsState(
        targetValue = if (scrub.scrubbing) NostosSizes.playerSliderThumbActiveSize else NostosSizes.playerSliderThumbSize,
        animationSpec = animation,
        label = "player-thumb",
    )
    val trackHeight by animateDpAsState(
        targetValue = if (scrub.scrubbing) NostosSizes.playerSliderTrackActiveHeight else NostosSizes.playerSliderTrackHeight,
        animationSpec = animation,
        label = "player-track",
    )
    val playedColor = if (enabled) colors.accent else colors.lightText
    val marks =
        remember(player.chapters, duration) {
            chapterMarks(player.chapters, duration, NostosSizes.PLAYER_CHAPTER_MARKS_MAX)
        }

    Box(modifier = modifier.fillMaxWidth()) {
        Slider(
            state = sliderState,
            // Material 3 leaves the state alone when this is set, so the thumb moves only if we move it.
            onValueChange = { value ->
                val before = AudioPlaybackMath.chapterIndexAt(player.chapters, sliderState.value.toDouble())
                sliderState.value = value
                scrub.moveTo(value)
                if (AudioPlaybackMath.chapterIndexAt(player.chapters, value.toDouble()) != before) {
                    haptics.tapSelection()
                }
            },
            onValueChangeFinished = { scrub.release()?.let { onSeek(it.toDouble()) } },
            enabled = enabled,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = NostosSizes.playerSliderHeight)
                    .testTag("player-scrubber")
                    .semantics {
                        contentDescription = description
                        stateDescription = spokenState
                    },
            thumb = {
                Box(
                    modifier = Modifier.size(NostosSizes.playerSliderThumbActiveSize),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.size(thumbSize).background(playedColor, CircleShape))
                }
            },
            track = { state ->
                ScrubberTrack(
                    fraction = { state.coercedValueAsFraction },
                    marks = marks,
                    height = trackHeight,
                    playedColor = playedColor,
                    restColor = colors.border,
                )
            },
        )
        if (scrub.scrubbing) {
            ScrubBubble(
                fraction = { sliderState.coercedValueAsFraction },
                time = timeLabel,
                chapter = chapterTitle,
            )
        }
    }
}

/** Draws past its own bounds by half a thumb, so the bar ends where the times and the cover do. */
@Composable
private fun ScrubberTrack(
    fraction: () -> Float,
    marks: List<Float>,
    height: Dp,
    playedColor: Color,
    restColor: Color,
) {
    val mirrored = LocalLayoutDirection.current == LayoutDirection.Rtl
    Canvas(modifier = Modifier.fillMaxWidth().height(NostosSizes.playerSliderHeight)) {
        val inset = NostosSizes.playerSliderThumbActiveSize.toPx() / 2f
        val gap = NostosSizes.playerChapterGap.toPx()
        val thickness = height.toPx()
        val top = (size.height - thickness) / 2f
        val played = size.width * fraction()
        val edges = listOf(-inset) + marks.map { it * size.width } + (size.width + inset)
        scale(scaleX = if (mirrored) -1f else 1f, scaleY = 1f) {
            edges.zipWithNext().forEachIndexed { index, (from, to) ->
                val start = if (index == 0) from else from + gap / 2f
                val end = if (index == edges.lastIndex - 1) to else to - gap / 2f
                if (end <= start) return@forEachIndexed
                val corner = CornerRadius(minOf(thickness, end - start) / 2f)

                fun segment(color: Color) =
                    drawRoundRect(
                        color = color,
                        topLeft = Offset(start, top),
                        size = Size(end - start, thickness),
                        cornerRadius = corner,
                    )
                segment(restColor)
                if (played > start) clipRect(left = start, right = minOf(played, end)) { segment(playedColor) }
            }
        }
    }
}

/** The time and chapter under the finger, above it so that the hand does not cover them. */
@Composable
private fun ScrubBubble(
    fraction: () -> Float,
    time: String,
    chapter: String?,
) {
    val colors = NostosTheme.colors
    val shape = RoundedCornerShape(NostosSizes.corner)
    Column(
        modifier =
            Modifier
                .layout { measurable, constraints ->
                    val bubble = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                    val inset = NostosSizes.playerSliderThumbActiveSize.toPx() / 2f
                    val centre = inset + (constraints.maxWidth - 2 * inset) * fraction()
                    val x = (centre - bubble.width / 2f).roundToInt()
                    // No size of its own: showing it never moves the page.
                    layout(constraints.maxWidth, 0) {
                        bubble.placeRelative(
                            x = x.coerceIn(0, (constraints.maxWidth - bubble.width).coerceAtLeast(0)),
                            y = -bubble.height,
                        )
                    }
                }.testTag("player-scrub-bubble")
                .clearAndSetSemantics {}
                .widthIn(max = NostosSizes.playerScrubBubbleMaxWidth)
                .background(colors.surface, shape)
                .border(NostosSpacing.hairline, colors.border, shape)
                .padding(horizontal = NostosSpacing.medium, vertical = NostosSpacing.small),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = time,
            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
            color = colors.text,
        )
        if (chapter != null) {
            Text(
                text = chapter,
                style = NostosType.detailMuted,
                color = colors.muted,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
