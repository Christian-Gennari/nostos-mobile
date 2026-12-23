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
 * Any other origin is refused with 403. The PDF supports single HTTP Range
 * requests so 500+ page files seek without loading the whole file into memory.
 */
class PdfAssetServer(
    private val pdfFile: File,
    private val assetOpener: (String) -> InputStream? = { null },
) {
    fun isLocalUrl(url: Uri): Boolean = url.scheme.equals(HTTPS, ignoreCase = true) && url.host.equals(HOST, ignoreCase = true)

    fun respond(
        url: Uri,
        headers: Map<String, String> = emptyMap(),
    ): WebResourceResponse {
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
        val range = headers.entries.firstOrNull { it.key.equals(HEADER_RANGE, ignoreCase = true) }?.value
        return when {
            path == PDF_PATH -> pdfResponse(range)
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

    private fun pdfResponse(rangeHeader: String?): WebResourceResponse {
        if (!pdfFile.isFile) return errorResponse(404, "Not Found")
        val length = pdfFile.length()
        if (length <= 0L) return errorResponse(404, "Not Found")
        return when (val parsed = parseRange(rangeHeader, length)) {
            is PdfRangeResult.Full -> {
                val stream = openRange(0, length) ?: return errorResponse(404, "Not Found")
                WebResourceResponse(
                    MIME_PDF,
                    null,
                    200,
                    "OK",
                    pdfHeaders(
                        contentLength = length,
                        contentRange = null,
                    ),
                    stream,
                )
            }

            is PdfRangeResult.Partial -> {
                val count = parsed.endInclusive - parsed.start + 1L
                val stream = openRange(parsed.start, count) ?: return errorResponse(404, "Not Found")
                WebResourceResponse(
                    MIME_PDF,
                    null,
                    206,
                    "Partial Content",
                    pdfHeaders(
                        contentLength = count,
                        contentRange = "bytes ${parsed.start}-${parsed.endInclusive}/$length",
                    ),
                    stream,
                )
            }

            PdfRangeResult.Unsatisfiable -> {
                WebResourceResponse(
                    "text/plain",
                    CHARSET,
                    416,
                    "Range Not Satisfiable",
                    mapOf(
                        "Content-Range" to "bytes */$length",
                        "Accept-Ranges" to "bytes",
                        "Content-Length" to "0",
                    ),
                    ByteArrayInputStream(ByteArray(0)),
                )
            }
        }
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

    private fun pdfHeaders(
        contentLength: Long,
        contentRange: String?,
    ): Map<String, String> =
        buildMap {
            putAll(assetHeaders())
            put("Accept-Ranges", "bytes")
            put("Content-Length", contentLength.toString())
            if (contentRange != null) put("Content-Range", contentRange)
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
        private const val HEADER_RANGE = "Range"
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

/** The parsed result of one HTTP Range request against a file length. */
internal sealed interface PdfRangeResult {
    data class Full(
        val length: Long,
    ) : PdfRangeResult

    data class Partial(
        val start: Long,
        val endInclusive: Long,
    ) : PdfRangeResult

    data object Unsatisfiable : PdfRangeResult
}

/** Parses a single `bytes=` range; malformed or multi-range headers ignore the range. */
internal fun parseRange(
    rangeHeader: String?,
    fileLength: Long,
): PdfRangeResult {
    if (fileLength <= 0L) return PdfRangeResult.Unsatisfiable
    val raw = rangeHeader?.trim().orEmpty()
    if (raw.isEmpty()) return PdfRangeResult.Full(fileLength)
    if (!raw.startsWith("bytes=", ignoreCase = true)) return PdfRangeResult.Full(fileLength)
    val spec = raw.substring("bytes=".length).trim()
    if (spec.isEmpty() || spec.contains(',')) return PdfRangeResult.Full(fileLength)
    val dash = spec.indexOf('-')
    if (dash < 0) return PdfRangeResult.Full(fileLength)
    val startText = spec.substring(0, dash).trim()
    val endText = spec.substring(dash + 1).trim()
    if (startText.isEmpty()) {
        val suffix = endText.toLongOrNull() ?: return PdfRangeResult.Full(fileLength)
        if (suffix <= 0L) return PdfRangeResult.Unsatisfiable
        val length = minOf(suffix, fileLength)
        return PdfRangeResult.Partial(fileLength - length, fileLength - 1L)
    }
    val start = startText.toLongOrNull() ?: return PdfRangeResult.Full(fileLength)
    if (start < 0L || start >= fileLength) return PdfRangeResult.Unsatisfiable
    val requestedEnd =
        if (endText.isEmpty()) {
            fileLength - 1L
        } else {
            val parsed = endText.toLongOrNull() ?: return PdfRangeResult.Full(fileLength)
            if (parsed < start) return PdfRangeResult.Unsatisfiable
            minOf(parsed, fileLength - 1L)
        }
    return PdfRangeResult.Partial(start, requestedEnd)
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
