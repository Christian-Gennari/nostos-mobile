package page.nostos.shared.util

import java.text.Normalizer
import java.util.Locale

internal actual fun normalizeNfc(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFC)

private val combiningMarks = Regex("\\p{M}+")

internal actual fun foldSearchText(text: String): String {
    if (text.isEmpty()) return text
    val decomposed = Normalizer.normalize(text, Normalizer.Form.NFD).replace(combiningMarks, "")
    val folded = StringBuilder(decomposed.length)
    for (char in decomposed) {
        when (char) {
            'ø', 'Ø' -> folded.append('o')
            'æ', 'Æ' -> folded.append("ae")
            'œ', 'Œ' -> folded.append("oe")
            'ß', 'ẞ' -> folded.append("ss")
            'ł', 'Ł' -> folded.append('l')
            'đ', 'Đ', 'ð', 'Ð' -> folded.append('d')
            'þ', 'Þ' -> folded.append("th")
            else -> folded.append(char)
        }
    }
    return folded.toString().lowercase(Locale.ROOT)
}
