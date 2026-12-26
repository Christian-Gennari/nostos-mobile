package page.nostos.shared.util

/**
 * Cleans an ISBN typed by a person or scanned from an EAN-13 barcode. Returns
 * the digits (ISBN-10 may end in X) when the checksum is valid, or null.
 */
fun normalizeIsbn(raw: String?): String? {
    if (raw == null) return null
    val cleaned = raw.trim().uppercase().filter { it.isAsciiDigit() || it == 'X' }
    if (cleaned.length == 10) return cleaned.takeIf { isValidIsbn10(it) }
    if (cleaned.length == 13) return cleaned.takeIf { isValidIsbn13(it) }
    return null
}

/** Whether [isbn] is a 10-character ISBN with a valid checksum. */
fun isValidIsbn10(isbn: String): Boolean {
    if (isbn.length != 10) return false
    if (!isbn.take(9).all { it.isAsciiDigit() }) return false
    if (!isbn.last().let { it.isAsciiDigit() || it == 'X' }) return false
    var sum = 0
    for (index in 0 until 9) sum += (isbn[index] - '0') * (10 - index)
    val check = if (isbn[9] == 'X') 10 else isbn[9] - '0'
    return (sum + check) % 11 == 0
}

/** Whether [isbn] is a 13-digit ISBN/EAN with a valid checksum. */
fun isValidIsbn13(isbn: String): Boolean {
    if (isbn.length != 13 || !isbn.all { it.isAsciiDigit() }) return false
    var sum = 0
    for (index in 0 until 12) {
        val digit = isbn[index] - '0'
        sum += if (index % 2 == 0) digit else digit * 3
    }
    val check = (10 - (sum % 10)) % 10
    return isbn[12] - '0' == check
}

/** Turns a scanned EAN-13 book barcode (978/979 prefix) or ISBN-10 into an ISBN. */
fun isbnFromBarcode(code: String?): String? {
    val cleaned = code?.trim()?.uppercase()?.filter { it.isAsciiDigit() || it == 'X' } ?: return null
    if (cleaned.length == 13 && (cleaned.startsWith("978") || cleaned.startsWith("979")) && isValidIsbn13(cleaned)) {
        return cleaned
    }
    if (cleaned.length == 10 && isValidIsbn10(cleaned)) return cleaned
    return null
}

private fun Char.isAsciiDigit(): Boolean = this in '0'..'9'

/** Converts a valid ISBN-10 to its 978-prefixed ISBN-13 form. */
fun isbn13FromIsbn10(isbn10: String): String? {
    if (!isValidIsbn10(isbn10)) return null
    val core = "978" + isbn10.take(9)
    var sum = 0
    for (index in 0 until 12) {
        val digit = core[index] - '0'
        sum += if (index % 2 == 0) digit else digit * 3
    }
    val check = (10 - (sum % 10)) % 10
    return core + check
}
