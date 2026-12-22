package page.nostos.shared.util

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class IsoTimeTest {
    @Test
    fun formatsAndParsesUtcSeconds() {
        val millis = IsoTime.parseOrNull("2026-12-07T05:10:00Z")
        assertEquals(1_796_620_200_000L, millis)
        assertEquals("2026-12-07T05:10:00Z", IsoTime.formatUtc(millis!!))
        assertEquals("2026-12-07", IsoTime.formatDayUtc(millis))
    }

    @Test
    fun truncatesFractionWhenFormattingAndParsesFractionsAndOffsets() {
        assertEquals(
            "2026-12-07T05:10:00Z",
            IsoTime.formatUtc(IsoTime.parseOrNull("2026-12-07T05:10:00.999Z")!!),
        )
        assertEquals(
            IsoTime.parseOrNull("2026-12-07T05:10:00Z"),
            IsoTime.parseOrNull("2026-12-07T07:10:00+02:00"),
        )
        assertEquals(
            IsoTime.parseOrNull("2026-12-07T05:10:00.500Z"),
            IsoTime.parseOrNull("2026-12-07T05:10:00.5Z"),
        )
    }

    @Test
    fun invalidTimestampsReturnNull() {
        listOf(null, "", "not a date", "2026-13-40T00:00:00Z", "2026-12-07 05:10:00Z", "2026-12-07T05:10:00+2")
            .forEach { assertNull(IsoTime.parseOrNull(it), it.toString()) }
    }

    @Test
    fun parsesRetryAfterSecondsAndHttpDate() {
        val now = IsoTime.parseOrNull("1994-11-06T08:49:37Z")!!
        assertEquals(7L, IsoTime.parseRetryAfterSeconds("7", now))
        assertEquals(0L, IsoTime.parseRetryAfterSeconds("0", now))
        assertEquals(null, IsoTime.parseRetryAfterSeconds("-3", now))
        assertEquals(30L, IsoTime.parseRetryAfterSeconds("Sun, 06 Nov 1994 08:50:07 GMT", now))
        assertEquals(0L, IsoTime.parseRetryAfterSeconds("Sun, 06 Nov 1994 08:49:00 GMT", now))
    }
}

class UuidV7Test {
    @Test
    fun makesRfc9562Version7Ids() {
        val random = Random(7)
        val id = UuidV7.newId(nowMillis = 1_796_620_200_000L, random = random)
        assertTrue(Regex("[0-9a-f]{8}-[0-9a-f]{4}-7[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}").matches(id))
        assertEquals("01a24ee8", id.substring(0, 8))
        val another = UuidV7.newId(1_796_620_200_000L, random)
        assertTrue(id != another)
    }
}
