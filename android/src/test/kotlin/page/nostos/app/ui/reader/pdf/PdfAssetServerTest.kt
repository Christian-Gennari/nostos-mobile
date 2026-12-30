package page.nostos.app.ui.reader.pdf

import android.app.Application
import android.net.Uri
import android.webkit.WebResourceResponse
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PdfAssetServerTest {
    private lateinit var directory: File
    private lateinit var pdfFile: File
    private val assetBytes =
        mapOf(
            "pdfjs/reader.html" to "<!doctype html><title>reader</title>".toByteArray(),
            "pdfjs/pdf-reader.js" to "window.NostosPdfReader = {};".toByteArray(),
            "pdfjs/wasm/jbig2.wasm" to byteArrayOf(0x00, 0x61, 0x73, 0x6d),
            "pdfjs/standard_fonts/FoxitSerif.pfb" to byteArrayOf(1, 2, 3, 4),
        )
    private lateinit var server: PdfAssetServer

    @Before
    fun setUp() {
        directory = Files.createTempDirectory("pdf-asset-server").toFile()
        pdfFile = File(directory, "book.pdf").apply { writeBytes("0123456789".toByteArray()) }
        server =
            PdfAssetServer(pdfFile) { path ->
                assetBytes[path]?.let { ByteArrayInputStream(it) }
            }
    }

    @After
    fun tearDown() {
        directory.deleteRecursively()
    }

    private fun local(path: String): Uri = Uri.parse("${PdfAssetServer.ORIGIN}$path")

    private fun read(response: WebResourceResponse): ByteArray = response.data.use(InputStream::readBytes)

    @Test
    fun acceptsOnlyHttpsAppAssetsHost() {
        assertTrue(server.isLocalUrl(local("/pdfjs/reader.html")))
        assertFalse(server.isLocalUrl(Uri.parse("https://example.com/pdfjs/reader.html")))
        assertFalse(server.isLocalUrl(Uri.parse("http://appassets.androidplatform.net/pdfjs/reader.html")))
        assertFalse(server.isLocalUrl(Uri.parse("file:///book.pdf")))

        assertEquals(403, server.respond(Uri.parse("https://example.com/pdfjs/reader.html")).statusCode)
        assertEquals(403, server.respond(Uri.parse("http://appassets.androidplatform.net/book.pdf")).statusCode)
        assertEquals(
            403,
            server.respond(Uri.parse("https://appassets.androidplatform.net.evil.test/book.pdf")).statusCode,
        )
    }

    @Test
    fun rejectsTraversalAndUnknownPaths() {
        assertEquals(403, server.respond(local("/pdfjs/../other")).statusCode)
        assertEquals(403, server.respond(local("/pdfjs/%2e%2e/other")).statusCode)
        assertEquals(403, server.respond(local("/pdfjs/%2E%2E%5Cother")).statusCode)
        assertEquals(404, server.respond(local("/other.txt")).statusCode)
        assertEquals(404, server.respond(local("/pdfjs/")).statusCode)
        assertEquals(404, server.respond(local("/pdfjs/missing.js")).statusCode)
        assertEquals(404, server.respond(local("/book.pdf.extra")).statusCode)
    }

    @Test
    fun servesBundledAssetsWithLocalMimeTypes() {
        val page = server.respond(local("/pdfjs/reader.html"))
        assertEquals(200, page.statusCode)
        assertEquals("text/html", page.mimeType)
        assertEquals("utf-8", page.encoding)
        assertEquals("no-store", page.responseHeaders?.get("Cache-Control"))
        assertEquals(assetBytes.getValue("pdfjs/reader.html").decodeToString(), read(page).decodeToString())

        val script = server.respond(local("/pdfjs/pdf-reader.js"))
        assertEquals("text/javascript", script.mimeType)
        assertEquals("utf-8", script.encoding)
        assertEquals(assetBytes.getValue("pdfjs/pdf-reader.js").decodeToString(), read(script).decodeToString())

        val wasm = server.respond(local("/pdfjs/wasm/jbig2.wasm"))
        assertEquals("application/wasm", wasm.mimeType)
        assertNull(wasm.encoding)
        assertTrue(assetBytes.getValue("pdfjs/wasm/jbig2.wasm").contentEquals(read(wasm)))

        val font = server.respond(local("/pdfjs/standard_fonts/FoxitSerif.pfb"))
        assertEquals("application/octet-stream", font.mimeType)
        assertTrue(assetBytes.getValue("pdfjs/standard_fonts/FoxitSerif.pfb").contentEquals(read(font)))
    }

    @Test
    fun servesWholePdfWhenNoPartIsAsked() {
        val response = server.respond(local("/book.pdf"))
        assertEquals(200, response.statusCode)
        assertEquals("application/pdf", response.mimeType)
        assertNull(response.encoding)
        assertEquals("10", response.responseHeaders?.get("Content-Length"))
        assertEquals("0123456789", read(response).decodeToString())
    }

    @Test
    fun servesOnePartWithTheLengthOfTheWholeFile() {
        val response = server.respond(local("/book.pdf?part=2-6"))
        assertEquals("a plain 200, so the WebView does not skip into the part again", 200, response.statusCode)
        assertEquals("application/pdf", response.mimeType)
        assertEquals("4", response.responseHeaders?.get("Content-Length"))
        assertEquals("10", response.responseHeaders?.get(PdfAssetServer.HEADER_FILE_LENGTH))
        assertEquals("2345", read(response).decodeToString())

        assertEquals("89", read(server.respond(local("/book.pdf?part=8-999"))).decodeToString())
    }

    @Test
    fun refusesAPartThatNamesNothing() {
        for (part in listOf("", "5", "5-", "-3", "5-2", "5-5", "10-20", "abc-def")) {
            assertEquals(part, 400, server.respond(local("/book.pdf?part=$part")).statusCode)
        }
    }

    @Test
    fun missingPdfIsNotFound() {
        val missing = PdfAssetServer(File(directory, "missing.pdf")) { null }
        assertEquals(404, missing.respond(local("/book.pdf")).statusCode)
    }
}
