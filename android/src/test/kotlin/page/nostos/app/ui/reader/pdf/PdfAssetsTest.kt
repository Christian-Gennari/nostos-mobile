package page.nostos.app.ui.reader.pdf

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PdfAssetsTest {
    private val pdfjs: File = File("src/main/assets/pdfjs")

    @Test
    fun shipsLegacyPdfJsBuildMatchingTheWebAppVersion() {
        val version = File(pdfjs, "pdfjs-version.json").readText()
        assertTrue(version.contains("\"ngxExtendedPdfViewer\": \"32.1.4\""))
        assertTrue(version.contains("\"pdfjs\": \"6.5.1534\""))
        assertTrue(version.contains("\"bundle\": \"legacy-es5\""))

        assertTrue(File(pdfjs, "viewer-6.5.1534-es5.mjs").length() > 2_000_000L)
        assertTrue(File(pdfjs, "pdf.worker-6.5.1534-es5.mjs").length() > 2_000_000L)
        assertTrue(File(pdfjs, "standard_fonts/FoxitSerif.pfb").length() > 0L)
        assertTrue(File(pdfjs, "cmaps/Adobe-GB1-UCS2.bcmap").length() > 0L)
        assertTrue(File(pdfjs, "wasm/jbig2.wasm").length() > 0L)
        assertTrue(File(pdfjs, "LICENSE-ngx-extended-pdf-viewer.txt").length() > 0L)
        assertTrue(File(pdfjs, "NOTICE-ngx-extended-pdf-viewer.txt").length() > 0L)
    }

    @Test
    fun shipsLocalReaderShellThatStartsTheWorkerExplicitly() {
        val html = File(pdfjs, "reader.html").readText()
        assertTrue(html.contains("pdf-rects.js"))
        assertTrue(html.contains("pdf-reader.js"))
        assertTrue(html.contains("Content-Security-Policy"))
        val script = File(pdfjs, "pdf-reader.js").readText()
        assertTrue(script.contains("viewer-6.5.1534-es5.mjs"))
        assertTrue(script.contains("pdf.worker-6.5.1534-es5.mjs"))
        assertTrue(script.contains("new Worker("))
        assertTrue(script.contains("new PDF.PDFWorker"))
        assertTrue(script.contains("standard_fonts/"))
        assertTrue(script.contains("cmaps/"))
        assertTrue(script.contains("wasm/"))
        assertTrue(script.contains("dark-reading"))
        assertTrue(File(pdfjs, "reader.css").readText().contains("--highlight-amber"))
    }
}
