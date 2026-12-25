package page.nostos.app.data

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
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

/** A shared file copied to app-private storage, ready to upload offline. */
data class StagedSharedFile(
    val stagingPath: String,
    val fileName: String,
    val kind: SharedFileKind,
    val totalBytes: Long,
    val sha256: String,
)

/** Metadata read from an EPUB or PDF file on this phone. */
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

/**
 * Copies a shared URI into app-private staging storage right away and computes
 * its SHA-256, so the upload survives if the source app closes its grant.
 */
suspend fun stageSharedFile(
    context: Context,
    uri: Uri,
    displayName: String?,
): StagedSharedFile? {
    val resolver = context.contentResolver
    val name = displayName?.takeIf { it.isNotBlank() } ?: displayNameOf(resolver, uri) ?: return null
    val kind = classifySharedFile(null, name) ?: return null
    val directory = File(context.filesDir, "capture_staging").apply { mkdirs() }
    val safeName = name.replace('/', '_').replace('\\', '_')
    val target = File(directory, "${System.currentTimeMillis()}-${safeName.hashCode().toUInt()}.${kind.format}")
    val digest = MessageDigest.getInstance("SHA-256")
    var total = 0L
    val input = resolver.openInputStream(uri) ?: return null
    try {
        input.use { source ->
            FileOutputStream(target).use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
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
