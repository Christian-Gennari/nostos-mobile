package page.nostos.app.data

import android.media.MediaMetadataRetriever
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.zip.ZipFile

/** Reads the title and author from a book file without network access. */
object BookMetadataReader {
    fun read(
        file: File,
        kind: SharedFileKind,
    ): BookFileMetadata =
        runCatching {
            when (kind) {
                SharedFileKind.Epub -> readEpub(file)
                SharedFileKind.Pdf -> readPdf(file)
                SharedFileKind.Mp3, SharedFileKind.M4a, SharedFileKind.M4b -> readAudio(file)
            }
        }.getOrDefault(BookFileMetadata())

    fun titleFromFileName(fileName: String): String =
        fileName
            .substringBeforeLast('.')
            .replace('_', ' ')
            .trim()
            .ifEmpty { fileName }

    /**
     * The title and author to offer for a file: its own details first, then its
     * name. Audiobook files are often called "Author - Title" and carry no tags.
     */
    fun suggestedDetails(
        metadata: BookFileMetadata,
        fileName: String,
    ): BookFileMetadata {
        val ownTitle = metadata.title?.trim()?.takeIf { it.isNotEmpty() }
        val author = metadata.author?.trim()?.takeIf { it.isNotEmpty() }
        val title = ownTitle ?: titleFromFileName(fileName)
        val parts = title.split(NAME_SEPARATOR, limit = 2).map { it.trim() }
        if (parts.size < 2 || parts.any { it.isEmpty() }) return BookFileMetadata(title, author)
        val (first, second) = parts
        return when {
            author != null && first.equals(author, ignoreCase = true) -> BookFileMetadata(second, author)
            author != null && second.equals(author, ignoreCase = true) -> BookFileMetadata(first, author)
            author != null || ownTitle != null -> BookFileMetadata(title, author)
            first.all { it.isDigit() } -> BookFileMetadata(second, null)
            else -> BookFileMetadata(second, first)
        }
    }

    private val NAME_SEPARATOR = Regex("""\s+[-–—]\s+""")

    /** An audiobook's album is the book; its track title is often only a chapter. */
    private fun readAudio(file: File): BookFileMetadata {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)

            fun tag(vararg keys: Int): String? =
                keys.asSequence().firstNotNullOfOrNull { key -> retriever.extractMetadata(key)?.trim()?.takeIf { it.isNotEmpty() } }
            BookFileMetadata(
                title = tag(MediaMetadataRetriever.METADATA_KEY_ALBUM, MediaMetadataRetriever.METADATA_KEY_TITLE),
                author =
                    tag(
                        MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST,
                        MediaMetadataRetriever.METADATA_KEY_ARTIST,
                        MediaMetadataRetriever.METADATA_KEY_AUTHOR,
                    ),
            )
        } finally {
            retriever.release()
        }
    }

    private fun readEpub(file: File): BookFileMetadata {
        ZipFile(file).use { zip ->
            val container = zip.getEntry("META-INF/container.xml") ?: return BookFileMetadata()
            val containerText = zip.getInputStream(container).bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
            val rootPath =
                Regex("""full-path\s*=\s*"([^"]+)"""").find(containerText)?.groupValues?.get(1)
                    ?: Regex("""full-path\s*=\s*'([^']+)'""").find(containerText)?.groupValues?.get(1)
                    ?: return BookFileMetadata()
            val opf = zip.getEntry(rootPath) ?: zip.getEntry(rootPath.removePrefix("/")) ?: return BookFileMetadata()
            val opfText =
                zip.getInputStream(opf).bufferedReader(StandardCharsets.UTF_8).use { reader ->
                    val buffer = CharArray(512 * 1024)
                    val read = reader.read(buffer)
                    if (read <= 0) "" else String(buffer, 0, read)
                }

            fun firstTag(localName: String): String? {
                val pattern =
                    Regex(
                        """<(?:[A-Za-z0-9_-]+:)?$localName(?:\s[^>]*)?>(.*?)</(?:[A-Za-z0-9_-]+:)?$localName>""",
                        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
                    )
                return pattern
                    .find(opfText)
                    ?.groupValues
                    ?.get(1)
                    ?.replace(Regex("<[^>]+>"), "")
                    ?.let(::decodeXmlEntities)
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
            }
            return BookFileMetadata(
                title = firstTag("title"),
                author = firstTag("creator"),
            )
        }
    }

    private fun readPdf(file: File): BookFileMetadata {
        val maxBytes = 512 * 1024
        val bytes = ByteArray(minOf(file.length(), maxBytes.toLong()).toInt())
        file.inputStream().use { input ->
            var offset = 0
            while (offset < bytes.size) {
                val read = input.read(bytes, offset, bytes.size - offset)
                if (read <= 0) break
                offset += read
            }
        }
        val text = String(bytes, StandardCharsets.ISO_8859_1)
        val xmpTitle = xmpField(text, "title")
        val xmpCreator = xmpField(text, "creator")
        val title = xmpTitle ?: pdfInfoField(text, "Title")
        val author = xmpCreator ?: pdfInfoField(text, "Author")
        return BookFileMetadata(
            title = title?.trim()?.takeIf { it.isNotEmpty() },
            author = author?.trim()?.takeIf { it.isNotEmpty() },
        )
    }

    private fun xmpField(
        text: String,
        field: String,
    ): String? {
        val pattern =
            Regex(
                """<dc:$field>.*?<rdf:li[^>]*>(.*?)</rdf:li>""",
                setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
            )
        val raw = pattern.find(text)?.groupValues?.get(1) ?: return null
        return decodeXmlEntities(raw.replace(Regex("<[^>]+>"), "")).trim().takeIf { it.isNotEmpty() }
    }

    private fun pdfInfoField(
        text: String,
        field: String,
    ): String? {
        val literal =
            Regex("""/$field\s*\(((?:\\.|[^\\()])*)\)""").find(text)?.groupValues?.get(1)
        if (literal != null) return decodePdfLiteral(literal)
        val hex =
            Regex("""/$field\s*<([0-9A-Fa-f\s]+)>""")
                .find(text)
                ?.groupValues
                ?.get(1)
                ?.replace(Regex("\\s+"), "") ?: return null
        val raw = hexToBytes(hex)
        return when {
            raw.size >= 2 && raw[0] == 0xFE.toByte() && raw[1] == 0xFF.toByte() -> {
                String(raw, 2, raw.size - 2, StandardCharsets.UTF_16BE)
            }

            raw.size >= 2 && raw[0] == 0xFF.toByte() && raw[1] == 0xFE.toByte() -> {
                String(raw, 2, raw.size - 2, StandardCharsets.UTF_16LE)
            }

            raw.size >= 3 && raw[0] == 0xEF.toByte() && raw[1] == 0xBB.toByte() && raw[2] == 0xBF.toByte() -> {
                String(raw, 3, raw.size - 3, StandardCharsets.UTF_8)
            }

            else -> {
                String(raw, StandardCharsets.UTF_8)
            }
        }
    }

    private fun hexToBytes(hex: String): ByteArray {
        val clean = if (hex.length % 2 == 0) hex else "${hex}0"
        return ByteArray(clean.length / 2) { index ->
            clean.substring(index * 2, index * 2 + 2).toInt(16).toByte()
        }
    }

    private fun decodePdfLiteral(raw: String): String {
        val out = StringBuilder()
        var index = 0
        while (index < raw.length) {
            val char = raw[index]
            if (char == '\\' && index + 1 < raw.length) {
                val next = raw[index + 1]
                when (next) {
                    'n' -> {
                        out.append('\n')
                    }

                    'r' -> {
                        out.append('\r')
                    }

                    't' -> {
                        out.append('\t')
                    }

                    'b' -> {
                        out.append('\b')
                    }

                    'f' -> {
                        out.append('\u000C')
                    }

                    '(', ')', '\\' -> {
                        out.append(next)
                    }

                    '\r', '\n' -> {
                        // A line continuation adds no character.
                    }

                    in '0'..'7' -> {
                        var value = 0
                        var count = 0
                        var digitIndex = index + 1
                        while (digitIndex < raw.length && count < 3 && raw[digitIndex] in '0'..'7') {
                            value = value * 8 + (raw[digitIndex] - '0')
                            digitIndex += 1
                            count += 1
                        }
                        out.append(value.toChar())
                        index = digitIndex - 2
                    }

                    else -> {
                        out.append(next)
                    }
                }
                index += 2
            } else {
                out.append(char)
                index += 1
            }
        }
        val decoded = out.toString()
        return when {
            decoded.startsWith("\u00FE\u00FF") -> {
                val bytes = ByteArray(decoded.length - 2) { idx -> decoded[idx + 2].code.toByte() }
                String(bytes, Charsets.UTF_16BE)
            }

            decoded.startsWith("\u00FF\u00FE") -> {
                val bytes = ByteArray(decoded.length - 2) { idx -> decoded[idx + 2].code.toByte() }
                String(bytes, Charsets.UTF_16LE)
            }

            else -> {
                decoded
            }
        }
    }

    private fun decodeXmlEntities(value: String): String =
        value
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&amp;", "&")
            .replace(Regex("""&#x([0-9A-Fa-f]+);""")) { match ->
                match.groupValues[1].toIntOrNull(16)?.let(::safeCodePoint) ?: match.value
            }.replace(Regex("""&#(\d+);""")) { match ->
                match.groupValues[1].toIntOrNull()?.let(::safeCodePoint) ?: match.value
            }

    private fun safeCodePoint(codePoint: Int): String? =
        if (codePoint in 1..0x10FFFF && codePoint !in 0xD800..0xDFFF) {
            String(Character.toChars(codePoint))
        } else {
            null
        }
}
