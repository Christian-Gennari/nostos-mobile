package page.nostos.app.data

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

/** What kind of shared document arrived. */
enum class SharedFileKind(
    val format: String,
    val mediaType: String,
    val contentType: String,
) {
    Epub("epub", "ebook", "application/epub+zip"),
    Pdf("pdf", "ebook", "application/pdf"),
    Mp3("mp3", "audiobook", "audio/mpeg"),
    M4a("m4a", "audiobook", "audio/mp4"),
    M4b("m4b", "audiobook", "audio/mp4"),
}

/** The file types the book upload accepts: EPUB, PDF and the audio formats it plays. */
internal val BOOK_FILE_TYPES =
    arrayOf(
        "application/epub+zip",
        "application/pdf",
        "audio/mpeg",
        "audio/mp4",
        "audio/x-m4a",
        "audio/m4a",
        "audio/x-m4b",
        "audio/m4b",
        "application/octet-stream",
    )

/** A shared file copied to app-private storage, ready to upload offline. */
data class StagedSharedFile(
    val stagingPath: String,
    val fileName: String,
    val kind: SharedFileKind,
    val totalBytes: Long,
    val sha256: String,
)

/**
 * Decodes a picked cover image, limits its long side to 2000 px, and writes a
 * private JPEG copy. Re-encoding drops EXIF metadata such as the location.
 */
suspend fun saveLocalCoverJpeg(
    context: Context,
    bookId: String,
    uri: Uri,
): String? {
    val bitmap = ImageDecode.decode(context, uri, maxSide = 2000) ?: return null
    val target = localCoverFile(context, bookId)
    val temp = File(target.parentFile, "${target.name}.tmp")
    val wrote =
        runCatching {
            FileOutputStream(temp).use { output ->
                bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, output)
            }
        }.getOrDefault(false)
    runCatching { bitmap.recycle() }
    if (!wrote) {
        temp.delete()
        return null
    }
    if (target.exists()) target.delete()
    return if (temp.renameTo(target)) target.absolutePath else null
}

/** Metadata read from a book file on this phone. */
data class BookFileMetadata(
    val title: String? = null,
    val author: String? = null,
)

/** Classifies a share or picker MIME type and file name as an EPUB, PDF or audiobook file. */
fun classifySharedFile(
    mimeType: String?,
    displayName: String?,
): SharedFileKind? {
    val name = displayName.orEmpty().lowercase()
    val mime = mimeType.orEmpty().lowercase()
    return when {
        mime == "application/pdf" || name.endsWith(".pdf") -> {
            SharedFileKind.Pdf
        }

        mime == "application/epub+zip" || name.endsWith(".epub") -> {
            SharedFileKind.Epub
        }

        mime == "audio/mpeg" || mime == "audio/mp3" || name.endsWith(".mp3") -> {
            SharedFileKind.Mp3
        }

        mime == "audio/mp4" && name.endsWith(".m4b") -> {
            SharedFileKind.M4b
        }

        mime == "audio/m4b" || mime == "audio/x-m4b" || name.endsWith(".m4b") -> {
            SharedFileKind.M4b
        }

        mime == "audio/mp4" || mime == "audio/m4a" || mime == "audio/x-m4a" || name.endsWith(".m4a") -> {
            SharedFileKind.M4a
        }

        else -> {
            null
        }
    }
}

/** The display name of a content URI, falling back to the last path segment. */
fun displayNameOf(
    resolver: ContentResolver,
    uri: Uri,
): String? {
    val fromQuery =
        runCatching {
            resolver
                .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        }.getOrNull()
    return fromQuery?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment?.substringAfterLast('/')
}

/** A book file copied to app-private storage, ready to upload or replace. */
data class StagedBookFile(
    val stagingPath: String,
    val fileName: String,
    val contentType: String,
    val totalBytes: Long,
    val sha256: String,
)

/** Copies any picked book file into app-private staging and computes its SHA-256. */
suspend fun stageBookFile(
    context: Context,
    uri: Uri,
    displayName: String? = null,
): StagedBookFile? {
    val resolver = context.contentResolver
    val name = displayName?.takeIf { it.isNotBlank() } ?: displayNameOf(resolver, uri) ?: "book.bin"
    val safeName = sanitizeStagingFileName(name, fallbackName = "book.bin")
    val contentType =
        resolver.getType(uri)?.takeIf { it.isNotBlank() && it != "application/octet-stream" }
            ?: mimeTypeForFileName(safeName)
            ?: "application/octet-stream"
    val directory = File(context.filesDir, "capture_staging").apply { mkdirs() }
    val target = File(directory, "${System.currentTimeMillis()}-${safeName.hashCode().toUInt()}-$safeName")
    val digest = MessageDigest.getInstance("SHA-256")
    var total = 0L
    val input = resolver.openInputStream(uri) ?: return null
    try {
        input.use { source ->
            FileOutputStream(target).use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = source.read(buffer)
                    if (read < 0) break
                    if (read == 0) continue
                    output.write(buffer, 0, read)
                    digest.update(buffer, 0, read)
                    total += read
                }
            }
        }
    } catch (failure: Throwable) {
        target.delete()
        throw failure
    }
    if (total <= 0L) {
        target.delete()
        return null
    }
    val sha = digest.digest().joinToString("") { byte -> "%02x".format(byte) }
    return StagedBookFile(
        stagingPath = target.absolutePath,
        fileName = safeName,
        contentType = contentType,
        totalBytes = total,
        sha256 = sha,
    )
}

/** The media type of a book file, from its extension when the picker gives none. */
fun mimeTypeForFileName(name: String): String? =
    when (name.substringAfterLast('.', "").lowercase()) {
        "epub" -> "application/epub+zip"
        "pdf" -> "application/pdf"
        "txt" -> "text/plain"
        "mobi" -> "application/x-mobipocket-ebook"
        "mp3" -> "audio/mpeg"
        "m4a" -> "audio/mp4"
        "m4b" -> "audio/mp4"
        "azw3" -> "application/vnd.amazon.ebook"
        "zip" -> "application/zip"
        else -> null
    }

/**
 * Copies a shared URI into app-private staging storage right away and computes
 * its SHA-256, so the upload survives if the source app closes its grant.
 */
suspend fun stageSharedFile(
    context: Context,
    uri: Uri,
    displayName: String?,
    mimeType: String? = null,
): StagedSharedFile? {
    val resolver = context.contentResolver
    val rawName = displayName?.takeIf { it.isNotBlank() } ?: displayNameOf(resolver, uri)
    val resolvedMime =
        mimeType?.takeIf { it.isNotBlank() && it != "*/*" }
            ?: resolver.getType(uri)?.takeIf { it.isNotBlank() && it != "*/*" }
    val kind = classifySharedFile(resolvedMime, rawName) ?: return null
    val fallback = "Shared book.${kind.format}"
    val withExtension =
        when {
            rawName.isNullOrBlank() -> fallback
            rawName.lowercase().endsWith(".${kind.format}") -> rawName
            else -> "$rawName.${kind.format}"
        }
    val safeName = sanitizeStagingFileName(withExtension, fallbackName = fallback)
    val directory = File(context.filesDir, "capture_staging").apply { mkdirs() }
    val target = File(directory, "${System.currentTimeMillis()}-${safeName.hashCode().toUInt()}.${kind.format}")
    val digest = MessageDigest.getInstance("SHA-256")
    var total = 0L
    val input = resolver.openInputStream(uri) ?: return null
    try {
        input.use { source ->
            FileOutputStream(target).use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = source.read(buffer)
                    if (read < 0) break
                    if (read == 0) continue
                    output.write(buffer, 0, read)
                    digest.update(buffer, 0, read)
                    total += read
                }
            }
        }
    } catch (failure: Throwable) {
        target.delete()
        throw failure
    }
    if (total <= 0L) {
        target.delete()
        return null
    }
    val sha = digest.digest().joinToString("") { byte -> "%02x".format(byte) }
    return StagedSharedFile(
        stagingPath = target.absolutePath,
        fileName = safeName,
        kind = kind,
        totalBytes = total,
        sha256 = sha,
    )
}

/** A picked file copied to this phone, with the title and author to offer for it. */
data class ReadyBookFile(
    val staged: StagedSharedFile,
    val details: BookFileMetadata,
)

/** Copies a picked or shared book file and reads its details; null when it is not a readable book file. */
suspend fun prepareBookFile(
    context: Context,
    uri: Uri,
    displayName: String? = null,
    mimeType: String? = null,
): ReadyBookFile? =
    withContext(Dispatchers.IO) {
        try {
            stageSharedFile(context, uri, displayName ?: displayNameOf(context.contentResolver, uri), mimeType)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            // The file is gone, or the app that shared it took its permission back.
            null
        }?.let { staged ->
            val metadata = BookMetadataReader.read(File(staged.stagingPath), staged.kind)
            ReadyBookFile(staged, BookMetadataReader.suggestedDetails(metadata, staged.fileName))
        }
    }

internal fun sanitizeStagingFileName(
    raw: String,
    fallbackName: String,
    maxBytes: Int = 120,
): String {
    val cleaned =
        buildString(raw.length) {
            for (ch in raw) {
                when {
                    ch.code < 0x20 || ch.code == 0x7F -> Unit
                    ch == '/' || ch == '\\' -> append('_')
                    else -> append(ch)
                }
            }
        }.trim().trimStart('.')
    if (cleaned.isEmpty()) return fallbackName
    val dot = cleaned.lastIndexOf('.')
    val hasExt = dot in 1 until cleaned.lastIndex && cleaned.length - dot - 1 in 1..10
    val ext = if (hasExt) cleaned.substring(dot) else ""
    val stem = if (hasExt) cleaned.substring(0, dot) else cleaned
    val extBytes = ext.toByteArray(Charsets.UTF_8).size
    val stemBudget = (maxBytes - extBytes).coerceAtLeast(16)
    val truncatedStem = truncateUtf8(stem, stemBudget).trimEnd('.', ' ')
    val finalStem = truncatedStem.ifEmpty { fallbackName.substringBeforeLast('.') }
    return finalStem + ext
}

private fun truncateUtf8(
    value: String,
    maxBytes: Int,
): String {
    if (value.toByteArray(Charsets.UTF_8).size <= maxBytes) return value
    val out = StringBuilder()
    var used = 0
    var index = 0
    while (index < value.length) {
        val codePoint = Character.codePointAt(value, index)
        val charCount = Character.charCount(codePoint)
        val chunk = value.substring(index, index + charCount)
        val bytes = chunk.toByteArray(Charsets.UTF_8).size
        if (used + bytes > maxBytes) break
        out.append(chunk)
        used += bytes
        index += charCount
    }
    return out.toString()
}
