package page.nostos.shared.util

import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/** A clock the app can replace in tests. */
fun interface LocalClock {
    /** Milliseconds since the Unix epoch. */
    fun nowMillis(): Long

    companion object {
        /** The device clock. */
        val System: LocalClock =
            LocalClock {
                platformNowMillis()
            }
    }
}

@OptIn(ExperimentalTime::class)
internal fun platformNowMillis(): Long = Clock.System.now().toEpochMilliseconds()
