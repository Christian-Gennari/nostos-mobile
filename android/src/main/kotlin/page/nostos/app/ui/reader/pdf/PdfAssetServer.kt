package page.nostos.app.ui.reader.pdf

import android.content.res.AssetManager
import android.net.Uri
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.util.Locale

/**
 * Serves the bundled pdf.js shell and the one local PDF file to the reader's
 * WebView from the synthetic origin `https://appassets.androidplatform.net/`.
 * Any other origin is refused with 403. A 500+ page file is read in parts, so
 * it never has to be in memory as a whole. A part is named in the address
 * (`/book.pdf?part=65536-131072`, end not included) and not in a Range header:
 * Android's WebView skips into an intercepted Range response once more by
 * itself, so every part after the first one failed to load.
 */
class PdfAssetServer(
    private val pdfFile: File,
    private val assetOpener: (String) -> InputStream? = { null },
) {
    fun isLocalUrl(url: Uri): Boolean = url.scheme.equals(HTTPS, ignoreCase = true) && url.host.equals(HOST, ignoreCase = true)

    fun respond(url: Uri): WebResourceResponse {
        if (!isLocalUrl(url)) return errorResponse(403, "Forbidden")
        val rawPath = url.encodedPath ?: return errorResponse(404, "Not Found")
        if (rawPath.contains("..") || rawPath.contains('\\')) return errorResponse(403, "Forbidden")
        val path =
            runCatching { Uri.decode(rawPath) }.getOrElse {
                return errorResponse(403, "Forbidden")
            }
        if (path.contains("..") || path.contains('\\') || path.contains('\u0000')) {
            return errorResponse(403, "Forbidden")
        }
        return when {
            path == PDF_PATH -> pdfResponse(url.getQueryParameter(PART))
            path.startsWith(ASSET_PREFIX) -> assetResponse(path.removePrefix(ASSET_PREFIX))
            else -> errorResponse(404, "Not Found")
        }
    }

    private fun assetResponse(relative: String): WebResourceResponse {
        if (relative.isEmpty() || relative.startsWith("/") || relative.contains("//")) {
            return errorResponse(404, "Not Found")
        }
        val assetPath = "$ASSET_ROOT/$relative"
        val stream =
            try {
                assetOpener(assetPath)
            } catch (_: IOException) {
                null
            } ?: return errorResponse(404, "Not Found")
        val mime = mimeTypeFor(assetPath)
        val encoding = if (isTextAsset(assetPath)) CHARSET else null
        return WebResourceResponse(
            mime,
            encoding,
            200,
            "OK",
            assetHeaders(),
            stream,
        )
    }

    private fun pdfResponse(partName: String?): WebResourceResponse {
        val length = pdfFile.length()
        if (!pdfFile.isFile || length <= 0L) return errorResponse(404, "Not Found")
        val part =
            if (partName == null) {
                0L until length
            } else {
                parsePart(partName, length) ?: return errorResponse(400, "Bad Request")
            }
        val count = part.last - part.first + 1L
        val stream = openRange(part.first, count) ?: return errorResponse(404, "Not Found")
        return WebResourceResponse(
            MIME_PDF,
            null,
            200,
            "OK",
            assetHeaders() + mapOf("Content-Length" to count.toString(), HEADER_FILE_LENGTH to length.toString()),
            stream,
        )
    }

    private fun openRange(
        start: Long,
        count: Long,
    ): InputStream? =
        try {
            PdfFileRangeInputStream(pdfFile, start, count)
        } catch (_: IOException) {
            null
        }

    private fun assetHeaders(): Map<String, String> =
        mapOf(
            "Cache-Control" to "no-store",
            "X-Content-Type-Options" to "nosniff",
        )

    private fun errorResponse(
        status: Int,
        reason: String,
    ): WebResourceResponse =
        WebResourceResponse(
            "text/plain",
            CHARSET,
            status,
            reason,
            mapOf("Cache-Control" to "no-store"),
            ByteArrayInputStream(ByteArray(0)),
        )

    companion object {
        const val HOST = "appassets.androidplatform.net"
        const val ORIGIN = "https://$HOST"
        const val ASSET_ROOT = "pdfjs"
        const val ASSET_PREFIX = "/pdfjs/"
        const val PDF_PATH = "/book.pdf"
        const val READER_URL = "$ORIGIN/pdfjs/reader.html"

        private const val HTTPS = "https"
        private const val PART = "part"

        /** The size of the whole file, also on a part of it. */
        const val HEADER_FILE_LENGTH = "X-File-Length"
        private const val CHARSET = "utf-8"
        private const val MIME_PDF = "application/pdf"

        /** Serves assets from the Android asset manager. */
        fun fromAssets(
            assets: AssetManager,
            pdfFile: File,
        ): PdfAssetServer = PdfAssetServer(pdfFile) { path -> assets.open(path) }

        fun mimeTypeFor(path: String): String =
            when (path.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
                "html", "htm" -> "text/html"
                "css" -> "text/css"
                "js", "mjs" -> "text/javascript"
                "json" -> "application/json"
                "wasm" -> "application/wasm"
                "pdf" -> MIME_PDF
                "ttf" -> "font/ttf"
                "otf" -> "font/otf"
                "txt" -> "text/plain"
                else -> "application/octet-stream"
            }

        private fun isTextAsset(path: String): Boolean =
            when (path.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
                "html", "htm", "css", "js", "mjs", "json", "txt" -> true
                else -> false
            }
    }
}

/** Parses `start-end`, end not included, and cuts it to the file; null when it names nothing. */
internal fun parsePart(
    name: String,
    fileLength: Long,
): LongRange? {
    val start = name.substringBefore('-').toLongOrNull() ?: return null
    val end = name.substringAfter('-', "").toLongOrNull()?.coerceAtMost(fileLength) ?: return null
    return (start until end).takeIf { start >= 0L && !it.isEmpty() }
}

/** Reads only [length] bytes from [start] in a local file, without buffering the whole PDF. */
internal class PdfFileRangeInputStream(
    file: File,
    start: Long,
    private val length: Long,
) : InputStream() {
    private val source = RandomAccessFile(file, "r").apply { seek(start) }
    private var remaining = length.coerceAtLeast(0L)
    private var closed = false

    override fun read(): Int {
        if (remaining <= 0L) return -1
        val value = source.read()
        if (value >= 0) remaining -= 1L
        return value
    }

    override fun read(
        buffer: ByteArray,
        offset: Int,
        byteCount: Int,
    ): Int {
        if (byteCount == 0) return 0
        if (remaining <= 0L) return -1
        val wanted = minOf(byteCount.toLong(), remaining).toInt()
        val read = source.read(buffer, offset, wanted)
        if (read > 0) remaining -= read.toLong()
        return read
    }

    override fun available(): Int = minOf(remaining, Int.MAX_VALUE.toLong()).toInt()

    override fun close() {
        if (closed) return
        closed = true
        source.close()
    }
}
