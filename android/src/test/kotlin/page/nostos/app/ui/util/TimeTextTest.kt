package page.nostos.app.ui.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset
import java.util.Locale

class TimeTextTest {
    private val utc = ZoneOffset.UTC

    @Test
    fun dayPartSplitsTheDayAtFiveNoonAndSix() {
        fun partAt(hour: Int) = dayPart(Instant.parse("2026-12-22T%02d:00:00Z".format(hour)).toEpochMilli(), utc)
        assertEquals(DayPart.Night, partAt(0))
        assertEquals(DayPart.Night, partAt(4))
        assertEquals(DayPart.Morning, partAt(5))
        assertEquals(DayPart.Morning, partAt(11))
        assertEquals(DayPart.Afternoon, partAt(12))
        assertEquals(DayPart.Afternoon, partAt(17))
        assertEquals(DayPart.Evening, partAt(18))
        assertEquals(DayPart.Evening, partAt(23))
    }

    @Test
    fun formatsDayMonthAndDayKeyInTheGivenLocale() {
        val millis = Instant.parse("2026-12-22T18:30:00Z").toEpochMilli()
        assertEquals("Tuesday", dayName(millis, Locale.US, utc))
        assertEquals("Tisdag", dayName(millis, Locale.forLanguageTag("sv-SE"), utc))
        val october = Instant.parse("2026-10-12T10:00:00Z").toEpochMilli()
        assertEquals("October", monthName(october, Locale.US, utc))
        assertEquals("oktober", monthName(october, Locale.forLanguageTag("sv-SE"), utc))
        assertEquals("2026-12-22", dayKey(millis, utc))
        assertEquals(
            Instant.parse("2026-12-01T00:00:00Z").toEpochMilli(),
            startOfMonthMillis(millis, utc),
        )
    }

    @Test
    fun stableIndexIsDeterministicAndInsideTheList() {
        repeat(100) { index ->
            val value = stableIndex("2026-12-22", 7)
            assertEquals(value, stableIndex("2026-12-22", 7))
            assertTrue(value in 0..6)
        }
        assertEquals(0, stableIndex("a", 0))
        assertNotEquals(-1, stableIndex("something", 3))
    }
}
