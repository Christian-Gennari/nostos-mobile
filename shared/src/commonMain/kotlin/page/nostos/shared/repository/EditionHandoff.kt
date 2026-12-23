package page.nostos.shared.repository

/** The target position and saved progress when moving between two editions. */
data class EditionHandoffTarget(
    val targetBookId: String,
    val targetType: BookType,
    val percent: Double,
    /** Audiobook playhead seconds for an audiobook target; null for an ebook. */
    val positionSeconds: Double? = null,
    /** The locator to store on the target progress row. */
    val locator: String,
)

/**
 * Maps reading progress between an ebook and an audiobook edition of the
 * same work. Ebook percent is the whole-work fraction; audiobook playhead is
 * that fraction times the audiobook length.
 */
object EditionHandoff {
    /** Converts an ebook percentage to an audiobook playhead in seconds. */
    fun ebookPercentToAudioSeconds(
        percent: Double,
        audioDurationSeconds: Double?,
    ): Double? {
        val duration = audioDurationSeconds?.takeIf { it.isFinite() && it > 0.0 } ?: return null
        val clamped = if (percent.isFinite()) percent.coerceIn(0.0, 100.0) else 0.0
        return duration * clamped / 100.0
    }

    /** Converts an audiobook playhead in seconds to an ebook percentage. */
    fun audioSecondsToEbookPercent(
        positionSeconds: Double,
        audioDurationSeconds: Double?,
    ): Double? {
        val duration = audioDurationSeconds?.takeIf { it.isFinite() && it > 0.0 } ?: return null
        val position = if (positionSeconds.isFinite()) positionSeconds.coerceIn(0.0, duration) else 0.0
        return (position / duration * 100.0).coerceIn(0.0, 100.0)
    }

    /** Intuitive aliases for the two directions. */
    fun percentToSeconds(
        percent: Double,
        durationSeconds: Double?,
    ): Double? = ebookPercentToAudioSeconds(percent, durationSeconds)

    fun secondsToPercent(
        seconds: Double,
        durationSeconds: Double?,
    ): Double? = audioSecondsToEbookPercent(seconds, durationSeconds)

    /** Builds the target state when continuing from an ebook into its audiobook. */
    fun toAudiobook(
        targetBookId: String,
        ebookPercent: Double,
        audiobookDurationSeconds: Double?,
    ): EditionHandoffTarget {
        val percent = if (ebookPercent.isFinite()) ebookPercent.coerceIn(0.0, 100.0) else 0.0
        val seconds = ebookPercentToAudioSeconds(percent, audiobookDurationSeconds) ?: 0.0
        return EditionHandoffTarget(
            targetBookId = targetBookId,
            targetType = BookType.Audiobook,
            percent = percent,
            positionSeconds = seconds,
            locator = "audio:${formatAudioSeconds(seconds)}",
        )
    }

    /** Builds the target state when continuing from an audiobook into its ebook. */
    fun toEbook(
        targetBookId: String,
        audioSeconds: Double?,
        audioDurationSeconds: Double?,
        fallbackPercent: Double? = null,
    ): EditionHandoffTarget {
        val mapped =
            audioSeconds?.let { seconds ->
                audioSecondsToEbookPercent(seconds, audioDurationSeconds)
            }
        val percent =
            when {
                mapped != null -> mapped
                fallbackPercent != null && fallbackPercent.isFinite() -> fallbackPercent.coerceIn(0.0, 100.0)
                else -> 0.0
            }
        return EditionHandoffTarget(
            targetBookId = targetBookId,
            targetType = BookType.Ebook,
            percent = percent,
            positionSeconds = null,
            // A blank locator lets the EPUB reader start from the mapped percent.
            locator = "",
        )
    }
}
