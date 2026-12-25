package page.nostos.app.readaloud

import kotlinx.coroutines.flow.StateFlow

/*
 * Read-aloud building blocks, ported from the web app's `read-aloud.types.ts`.
 *
 * A reader owns the cursor: it knows where the visible page starts, which
 * sentence comes next and how to mark it. A voice says one segment at a time;
 * the controller asks for the next thing to say.
 */

/** The speeds read aloud offers: the web's common playback rates up to 1.5x. */
val READ_ALOUD_RATES: List<Double> = listOf(0.75, 1.0, 1.25, 1.5)

/** One spoken unit: a sentence, or a few short ones joined. */
data class ReadAloudSegment(
    val text: String,
)

/** How one call to [ReadAloudVoice.speak] finished. */
enum class ReadAloudOutcome {
    Ended,
    Cancelled,
    Failed,
}

/** What a voice needs to say one segment. */
data class ReadAloudSpeakOptions(
    val language: String?,
    /** Playback speed, 1 = normal. */
    val rate: Double,
    /** Called once sound is actually coming out. */
    val onStart: (() -> Unit)? = null,
)

/**
 * Something that can say one segment. A voice never queues: the controller
 * hands it one segment at a time and waits for the outcome.
 */
interface ReadAloudVoice {
    val id: String

    /** Resolves when the segment has been spoken, cancelled, or could not be spoken. */
    suspend fun speak(
        text: String,
        options: ReadAloudSpeakOptions,
    ): ReadAloudOutcome

    /** Stops speaking now. The pending [speak] resolves [ReadAloudOutcome.Cancelled]. */
    fun cancel()

    /** Called from the tap that starts or resumes reading. */
    fun prime() {}

    /** Lets a voice that fetches audio get ahead of playback. */
    fun prepare(
        texts: List<String>,
        options: ReadAloudSpeakOptions,
    ) {}

    /** Why the last [speak] failed, as a stable code, for choosing a fallback notice. */
    fun lastFailure(): String? = null
}

/**
 * What a text reader offers so its book can be read aloud. The reader owns the
 * position and the mark; the controller only asks for the next thing to say.
 */
interface ReaderReadAloud {
    /** The book's language tag when the file declares one. */
    fun language(): String?

    /**
     * Places the cursor on the first sentence of the visible page, marks it and
     * returns it. Null when nothing on this page or after it can be read.
     */
    suspend fun begin(): ReadAloudSegment?

    /**
     * Moves the cursor one sentence, marks it and brings it into view. Null at
     * the end (or start) of the book.
     */
    suspend fun step(direction: Int): ReadAloudSegment?

    /** Texts after the cursor that are already known, for a voice that prefetches. */
    fun upcoming(count: Int): List<String>

    /** Removes the mark and forgets the cursor. */
    fun end()

    /** Bumped when the person moves the book themselves while it is being read. */
    val userMoved: StateFlow<Int>
}
