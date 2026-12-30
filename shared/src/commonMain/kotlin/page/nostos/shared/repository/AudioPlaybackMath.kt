package page.nostos.shared.repository

/** Where a whole-book playhead sits in a list of tracks. */
data class TrackLocation(
    /** Index in the track list, not the server track number. */
    val listIndex: Int,
    val track: AudioTrack,
    val positionInTrackSeconds: Double,
    val absoluteSeconds: Double,
)

/** Pure audio timeline and playback helpers shared by the player and its tests. */
object AudioPlaybackMath {
    /** The track and local offset for a whole-book position in seconds. */
    fun locate(
        tracks: List<AudioTrack>,
        absoluteSeconds: Double,
    ): TrackLocation? {
        if (tracks.isEmpty()) return null
        val target =
            when {
                absoluteSeconds.isNaN() || absoluteSeconds < 0.0 -> 0.0
                !absoluteSeconds.isFinite() -> Double.MAX_VALUE
                else -> absoluteSeconds
            }
        for ((listIndex, track) in tracks.withIndex()) {
            val start = track.startOffsetSeconds
            val end = start + track.durationSeconds.coerceAtLeast(0.0)
            val isLast = listIndex == tracks.lastIndex
            if (target >= start && (target < end || isLast || track.durationSeconds <= 0.0)) {
                val rawLocal = (target - start).coerceAtLeast(0.0)
                val local =
                    if (!absoluteSeconds.isFinite() && track.durationSeconds > 0.0) {
                        track.durationSeconds
                    } else if (rawLocal.isFinite()) {
                        rawLocal
                    } else {
                        track.durationSeconds.coerceAtLeast(0.0)
                    }
                return TrackLocation(
                    listIndex = listIndex,
                    track = track,
                    positionInTrackSeconds = local,
                    absoluteSeconds = start + local,
                )
            }
        }
        val first = tracks.first()
        return TrackLocation(
            listIndex = 0,
            track = first,
            positionInTrackSeconds = 0.0,
            absoluteSeconds = first.startOffsetSeconds,
        )
    }

    /** The whole-book seconds for a position inside one track. */
    fun absoluteSeconds(
        tracks: List<AudioTrack>,
        listIndex: Int,
        positionInTrackSeconds: Double,
    ): Double {
        val safePosition =
            if (positionInTrackSeconds.isFinite()) {
                positionInTrackSeconds.coerceAtLeast(0.0)
            } else {
                0.0
            }
        val track = tracks.getOrNull(listIndex) ?: return safePosition
        val local =
            track.durationSeconds
                .takeIf { it.isFinite() && it > 0.0 }
                ?.let { safePosition.coerceIn(0.0, it) }
                ?: safePosition
        return track.startOffsetSeconds + local
    }

    /** The index of the chapter that contains [seconds], or -1 without chapters. */
    fun chapterIndexAt(
        chapters: List<AudioChapter>,
        seconds: Double,
    ): Int {
        if (chapters.isEmpty()) return -1
        val target =
            when {
                seconds.isNaN() || seconds < 0.0 -> 0.0
                !seconds.isFinite() -> Double.MAX_VALUE
                else -> seconds
            }
        var found = 0
        for ((index, chapter) in chapters.withIndex()) {
            if (chapter.startSeconds <= target + 0.001) found = index
        }
        return found
    }

    /** The end of a chapter, falling back to the next chapter or the book length. */
    fun chapterEndSeconds(
        chapters: List<AudioChapter>,
        index: Int,
        durationSeconds: Double?,
    ): Double {
        val safeDuration = durationSeconds?.takeIf { it.isFinite() && it >= 0.0 }
        val chapter = chapters.getOrNull(index) ?: return safeDuration ?: 0.0
        chapter.endSeconds?.takeIf { it.isFinite() && it > chapter.startSeconds }?.let { return it }
        chapters.getOrNull(index + 1)?.let { next ->
            if (next.startSeconds.isFinite() && next.startSeconds > chapter.startSeconds) return next.startSeconds
        }
        return safeDuration?.takeIf { it > chapter.startSeconds } ?: chapter.startSeconds
    }

    /** Clamps a playback speed to the allowed range and quarter steps. */
    fun clampSpeed(speed: Float): Float {
        if (!speed.isFinite()) return 1.0f
        val clamped = speed.coerceIn(AudioDefaults.MIN_SPEED, AudioDefaults.MAX_SPEED)
        // Dividing whole steps gives the float nearest to 1.15; multiplying by 0.05 drifts.
        return kotlin.math.round(clamped * AudioDefaults.SPEED_STEPS_PER_UNIT) / AudioDefaults.SPEED_STEPS_PER_UNIT
    }

    /** The speed [steps] fine steps faster (or slower, when negative), within the offered range. */
    fun nudgeSpeed(
        speed: Float,
        steps: Int,
    ): Float = clampSpeed(clampSpeed(speed) + steps.toFloat() / AudioDefaults.SPEED_STEPS_PER_UNIT)

    /** The smart rewind after a pause, in seconds. */
    fun smartRewindSeconds(pauseMillis: Long): Double =
        when {
            pauseMillis > AudioDefaults.SMART_REWIND_LONG_MILLIS -> AudioDefaults.SMART_REWIND_LONG_SECONDS
            pauseMillis > AudioDefaults.SMART_REWIND_MEDIUM_MILLIS -> AudioDefaults.SMART_REWIND_MEDIUM_SECONDS
            pauseMillis > AudioDefaults.SMART_REWIND_SHORT_MILLIS -> AudioDefaults.SMART_REWIND_SHORT_SECONDS
            else -> 0.0
        }

    /** The clip bounds captured for a playhead: the last [lengthSeconds] ending there. */
    fun clipBounds(
        positionSeconds: Double,
        lengthSeconds: Double = AudioDefaults.CLIP_SECONDS,
    ): Pair<Double, Double> {
        val position = if (positionSeconds.isFinite()) positionSeconds.coerceAtLeast(0.0) else 0.0
        val length = if (lengthSeconds.isFinite()) lengthSeconds.coerceAtLeast(0.0) else 0.0
        val start = (position - length).coerceAtLeast(0.0)
        val end = maxOf(position, start + 0.001)
        return start to end
    }

    /** Formats a playback speed without trailing zeros, for example `1`, `1.25`, `2`. */
    fun formatSpeed(speed: Float): String {
        val clamped = clampSpeed(speed)
        val whole = clamped.toInt()
        return if (clamped == whole.toFloat()) {
            whole.toString()
        } else {
            clamped.toString().trimEnd('0').trimEnd('.')
        }
    }

    /** Formats whole-book seconds as `m:ss` or `h:mm:ss`. */
    fun formatTime(seconds: Double): String {
        val total = if (seconds.isFinite()) seconds.coerceAtLeast(0.0).toLong() else 0L
        val hours = total / 3600
        val minutes = (total % 3600) / 60
        val secs = total % 60
        return if (hours > 0) {
            "$hours:${minutes.toString().padStart(2, '0')}:${secs.toString().padStart(2, '0')}"
        } else {
            "$minutes:${secs.toString().padStart(2, '0')}"
        }
    }
}
