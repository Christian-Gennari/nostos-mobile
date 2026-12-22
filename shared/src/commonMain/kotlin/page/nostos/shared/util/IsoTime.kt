package page.nostos.shared.util

/**
 * Formats and parses the UTC timestamps the Nostos wire uses
 * (`yyyy-MM-dd'T'HH:mm:ss'Z'`), without a platform date library.
 */
object IsoTime {
    private const val SECOND_MILLIS = 1_000L
    private const val DAY_MILLIS = 86_400_000L

    /** The instant as `yyyy-MM-dd'T'HH:mm:ss'Z'`, truncated to whole seconds. */
    fun formatUtc(epochMillis: Long): String {
        val seconds = floorDiv(epochMillis, SECOND_MILLIS)
        val day = floorDiv(seconds, 86_400L)
        val secondOfDay = (seconds - day * 86_400L).toInt()
        val (year, month, dayOfMonth) = civilFromDays(day)
        return buildString(20) {
            appendPadded(year, 4)
            append('-')
            appendPadded(month, 2)
            append('-')
            appendPadded(dayOfMonth, 2)
            append('T')
            appendPadded(secondOfDay / 3600, 2)
            append(':')
            appendPadded((secondOfDay / 60) % 60, 2)
            append(':')
            appendPadded(secondOfDay % 60, 2)
            append('Z')
        }
    }

    /** The UTC day as `yyyy-MM-dd`. */
    fun formatDayUtc(epochMillis: Long): String {
        val day = floorDiv(floorDiv(epochMillis, SECOND_MILLIS), 86_400L)
        val (year, month, dayOfMonth) = civilFromDays(day)
        return buildString(10) {
            appendPadded(year, 4)
            append('-')
            appendPadded(month, 2)
            append('-')
            appendPadded(dayOfMonth, 2)
        }
    }

    /**
     * Parses an ISO-8601 timestamp with a date, time and optional fraction and
     * zone (`Z` or `±HH:MM`) into epoch milliseconds. Returns null when the
     * text is not a timestamp.
     */
    fun parseOrNull(text: String?): Long? {
        if (text.isNullOrBlank()) return null
        val value = text.trim()
        if (value.length < 20 || (value[4] != '-' || value[7] != '-' || value[10] != 'T')) return null
        val year = value.substring(0, 4).toIntOrNull() ?: return null
        val month = value.substring(5, 7).toIntOrNull() ?: return null
        val day = value.substring(8, 10).toIntOrNull() ?: return null
        val hour = value.substring(11, 13).toIntOrNull() ?: return null
        val minute = value.substring(14, 16).toIntOrNull() ?: return null
        val second = value.substring(17, 19).toIntOrNull() ?: return null
        if (value[13] != ':' || value[16] != ':') return null
        if (month !in 1..12 || day !in 1..31 || hour !in 0..23 || minute !in 0..59 || second !in 0..60) {
            return null
        }

        var index = 19
        var millis = 0
        if (index < value.length && (value[index] == '.' || value[index] == ',')) {
            index++
            val start = index
            var scale = 100
            while (index < value.length && value[index] in '0'..'9') {
                if (scale > 0) {
                    millis += (value[index] - '0') * scale
                    scale /= 10
                }
                index++
            }
            if (index == start) return null
        }

        val offsetMillis: Long =
            when {
                index >= value.length -> {
                    0L
                }

                value[index] == 'Z' || value[index] == 'z' -> {
                    if (index != value.length - 1) return null
                    0L
                }

                value[index] == '+' || value[index] == '-' -> {
                    val sign = if (value[index] == '+') 1 else -1
                    val rest = value.substring(index + 1)
                    val hours: Int
                    val minutes: Int
                    if (rest.length == 5 && rest[2] == ':') {
                        hours = rest.substring(0, 2).toIntOrNull() ?: return null
                        minutes = rest.substring(3, 5).toIntOrNull() ?: return null
                    } else {
                        return null
                    }
                    if (hours !in 0..23 || minutes !in 0..59) return null
                    sign * (hours * 3_600_000L + minutes * 60_000L)
                }

                else -> {
                    return null
                }
            }

        val days = daysFromCivil(year, month, day)
        val localMillis =
            days * DAY_MILLIS +
                hour * 3_600_000L +
                minute * 60_000L +
                second * SECOND_MILLIS +
                millis
        return localMillis - offsetMillis
    }

    /** Parses an HTTP `Retry-After` value: delta seconds or an IMF-fixdate. */
    fun parseRetryAfterSeconds(
        text: String?,
        nowMillis: Long,
    ): Long? {
        if (text.isNullOrBlank()) return null
        val value = text.trim()
        value.toLongOrNull()?.let { seconds ->
            return if (seconds >= 0) seconds else null
        }
        val parsed = parseHttpDateOrNull(value) ?: return null
        val delta = parsed - nowMillis
        return if (delta <= 0) 0 else (delta + 999) / 1000
    }

    private val months = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

    private fun parseHttpDateOrNull(value: String): Long? {
        // IMF-fixdate: Sun, 06 Nov 1994 08:49:37 GMT
        val parts =
            value
                .split(' ', ',')
                .filter { it.isNotEmpty() }
        if (parts.size != 6) return null
        val day = parts[1].toIntOrNull() ?: return null
        val month = months.indexOf(parts[2]) + 1
        if (month == 0) return null
        val year = parts[3].toIntOrNull() ?: return null
        val time = parts[4].split(':')
        if (time.size != 3) return null
        val hour = time[0].toIntOrNull() ?: return null
        val minute = time[1].toIntOrNull() ?: return null
        val second = time[2].toIntOrNull() ?: return null
        if (day !in 1..31 || hour !in 0..23 || minute !in 0..59 || second !in 0..60) return null
        return daysFromCivil(year, month, day) * DAY_MILLIS +
            hour * 3_600_000L +
            minute * 60_000L +
            second * SECOND_MILLIS
    }

    private fun floorDiv(
        value: Long,
        divisor: Long,
    ): Long {
        val quotient = value / divisor
        return if ((value xor divisor) < 0 && quotient * divisor != value) quotient - 1 else quotient
    }

    private fun daysFromCivil(
        year: Int,
        month: Int,
        day: Int,
    ): Long {
        val y = year - if (month <= 2) 1 else 0
        val era = (if (y >= 0) y else y - 399) / 400
        val yearOfEra = y - era * 400
        val dayOfYear = (153 * (month + if (month > 2) -3 else 9) + 2) / 5 + day - 1
        val dayOfEra = yearOfEra * 365 + yearOfEra / 4 - yearOfEra / 100 + dayOfYear
        return era * 146_097L + dayOfEra - 719_468L
    }

    private fun civilFromDays(days: Long): Triple<Int, Int, Int> {
        val z = days + 719_468L
        val era = (if (z >= 0) z else z - 146_096L) / 146_097L
        val dayOfEra = z - era * 146_097L
        val yearOfEra = (dayOfEra - dayOfEra / 1460 + dayOfEra / 36_524 - dayOfEra / 146_096) / 365
        val y = yearOfEra + era * 400
        val dayOfYear = dayOfEra - (365 * yearOfEra + yearOfEra / 4 - yearOfEra / 100)
        val mp = (5 * dayOfYear + 2) / 153
        val day = (dayOfYear - (153 * mp + 2) / 5 + 1).toInt()
        val month = (mp + if (mp < 10) 3 else -9).toInt()
        val year = (y + if (month <= 2) 1 else 0).toInt()
        return Triple(year, month, day)
    }

    private fun StringBuilder.appendPadded(
        value: Int,
        width: Int,
    ) {
        val text = value.toString()
        repeat(width - text.length) { append('0') }
        append(text)
    }
}
