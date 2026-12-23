package page.nostos.app.ui.util

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.Month
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/** The part of the day in the desk heading. */
enum class DayPart {
    Morning,
    Afternoon,
    Evening,
    Night,
}

/** The local calendar day key used for the daily highlight. */
fun dayKey(
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
): String =
    Instant
        .ofEpochMilli(nowMillis)
        .atZone(zone)
        .toLocalDate()
        .toString()

/** First millisecond of the current month in the phone's time zone. */
fun startOfMonthMillis(
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
): Long {
    val date =
        Instant
            .ofEpochMilli(nowMillis)
            .atZone(zone)
            .toLocalDate()
            .withDayOfMonth(1)
    return date.atStartOfDay(zone).toInstant().toEpochMilli()
}

/** The part of the day for the desk heading. */
fun dayPart(
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
): DayPart {
    val hour = Instant.ofEpochMilli(nowMillis).atZone(zone).hour
    return when {
        hour < 5 -> DayPart.Night
        hour < 12 -> DayPart.Morning
        hour < 18 -> DayPart.Afternoon
        else -> DayPart.Evening
    }
}

/** The day name in [locale], capitalised, for example "Tuesday". */
fun dayName(
    nowMillis: Long,
    locale: Locale,
    zone: ZoneId = ZoneId.systemDefault(),
): String {
    val day: DayOfWeek = Instant.ofEpochMilli(nowMillis).atZone(zone).dayOfWeek
    val name = day.getDisplayName(TextStyle.FULL, locale)
    return name.replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }
}

/** The next time the local time of day moves into another part of the day (or the next day). */
fun nextDayPartChangeMillis(
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
): Long {
    val zoned = Instant.ofEpochMilli(nowMillis).atZone(zone)
    val date = zoned.toLocalDate()
    val boundaries = listOf(0, 5, 12, 18)
    for (hour in boundaries) {
        val candidate =
            date
                .atTime(hour, 0)
                .atZone(zone)
                .toInstant()
                .toEpochMilli()
        if (candidate > nowMillis) return candidate
    }
    return date
        .plusDays(1)
        .atStartOfDay(zone)
        .toInstant()
        .toEpochMilli()
}

/** The month name in [locale], for example "October". */
fun monthName(
    millis: Long,
    locale: Locale,
    zone: ZoneId = ZoneId.systemDefault(),
): String {
    val month: Month = Instant.ofEpochMilli(millis).atZone(zone).month
    return month.getDisplayName(TextStyle.FULL, locale)
}

/** A stable, non-negative index chosen from [seed] and [size]. */
fun stableIndex(
    seed: String,
    size: Int,
): Int {
    if (size <= 0) return 0
    val hash = seed.fold(7) { acc, char -> acc * 31 + char.code }
    return Math.floorMod(hash, size)
}

/** Number of days in the month of [millis], used by tests and labels. */
internal fun LocalDate.isInMonth(month: Month): Boolean = this.month == month
