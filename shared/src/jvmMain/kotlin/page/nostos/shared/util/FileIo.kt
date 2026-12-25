package page.nostos.shared.util

import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest

actual fun sha256HexOfFile(path: String): String? =
    runCatching {
        val digest = MessageDigest.getInstance("SHA-256")
        File(path).inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                if (read > 0) digest.update(buffer, 0, read)
            }
        }
        digest.digest().joinToString("") { byte -> "%02x".format(byte) }
    }.getOrNull()

actual fun fileLength(path: String): Long = runCatching { File(path).length() }.getOrDefault(0L)

actual fun readFileChunk(
    path: String,
    offset: Long,
    length: Int,
): ByteArray? =
    runCatching {
        if (offset < 0 || length <= 0) return@runCatching null
        RandomAccessFile(path, "r").use { file ->
            if (offset >= file.length()) return@runCatching null
            file.seek(offset)
            val size = minOf(length.toLong(), file.length() - offset).toInt()
            val buffer = ByteArray(size)
            file.readFully(buffer)
            buffer
        }
    }.getOrNull()

actual fun readFileBytes(path: String): ByteArray? = runCatching { File(path).readBytes() }.getOrNull()

actual fun deleteFilePath(path: String) {
    runCatching { File(path).delete() }
}
