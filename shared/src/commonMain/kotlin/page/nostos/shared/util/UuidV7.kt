package page.nostos.shared.util

import kotlin.random.Random

/** RFC 9562 UUID version 7 identifiers made on the device. */
object UuidV7 {
    private const val HEX = "0123456789abcdef"

    /** A new UUIDv7 in canonical lowercase form. */
    fun newId(
        nowMillis: Long = LocalClock.System.nowMillis(),
        random: Random = Random.Default,
    ): String {
        val bytes = ByteArray(16)
        bytes[0] = (nowMillis ushr 40).toByte()
        bytes[1] = (nowMillis ushr 32).toByte()
        bytes[2] = (nowMillis ushr 24).toByte()
        bytes[3] = (nowMillis ushr 16).toByte()
        bytes[4] = (nowMillis ushr 8).toByte()
        bytes[5] = nowMillis.toByte()
        random.nextBytes(bytes, 6, 16)
        bytes[6] = ((bytes[6].toInt() and 0x0F) or 0x70).toByte()
        bytes[8] = ((bytes[8].toInt() and 0x3F) or 0x80).toByte()
        return format(bytes)
    }

    private fun format(bytes: ByteArray): String =
        buildString(36) {
            for (index in bytes.indices) {
                if (index == 4 || index == 6 || index == 8 || index == 10) append('-')
                val value = bytes[index].toInt() and 0xFF
                append(HEX[value ushr 4])
                append(HEX[value and 0x0F])
            }
        }
}
