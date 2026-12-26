package page.nostos.app.chaos

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import page.nostos.app.data.SharedFileKind
import page.nostos.app.data.stageBookFile
import page.nostos.app.data.stageSharedFile
import page.nostos.app.ui.reader.pdf.PdfAssetServer
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AlphaChaosAndroidRuntimeTest {
    class ChaosFileProvider : ContentProvider() {
        override fun onCreate(): Boolean = true

        override fun getType(uri: Uri): String? =
            when (uri.lastPathSegment) {
                "drive-pdf-no-ext" -> "application/pdf"
                "drive-epub-no-ext" -> "application/epub+zip"
                "huge-name" -> "application/pdf"
                else -> "application/octet-stream"
            }

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor {
            val cursor = MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME))
            val name =
                when (uri.lastPathSegment) {
                    "drive-pdf-no-ext" -> "Quarterly Report"
                    "drive-epub-no-ext" -> "492817492"
                    "huge-name" -> "a".repeat(290) + "\u0000/bad\\name.pdf"
                    else -> "book.bin"
                }
            cursor.addRow(arrayOf(name))
            return cursor
        }

        override fun openFile(
            uri: Uri,
            mode: String,
        ): ParcelFileDescriptor {
            val dir = context!!.cacheDir
            val backing = File(dir, "chaos-source-${uri.lastPathSegment}.bin")
            backing.writeBytes("%PDF-1.7\nhello world\n".toByteArray())
            return ParcelFileDescriptor.open(backing, ParcelFileDescriptor.MODE_READ_ONLY)
        }

        override fun insert(
            uri: Uri,
            values: ContentValues?,
        ): Uri? = null

        override fun delete(
            uri: Uri,
            selection: String?,
            selectionArgs: Array<out String>?,
        ): Int = 0

        override fun update(
            uri: Uri,
            values: ContentValues?,
            selection: String?,
            selectionArgs: Array<out String>?,
        ): Int = 0
    }

    @Test
    fun persona4_stageSharedFileHandlesExtensionlessMimeAndOverlongFilenames(): Unit =
        runBlocking {
            Robolectric.buildContentProvider(ChaosFileProvider::class.java).create("page.nostos.chaos.provider")
            val context = RuntimeEnvironment.getApplication()

            // Sharing a PDF from Drive/Gmail where displayName has no ".pdf" extension
            // MUST succeed using ContentResolver.getType(uri)!
            val pdfUri = Uri.parse("content://page.nostos.chaos.provider/drive-pdf-no-ext")
            val stagedPdf = stageSharedFile(context, pdfUri, displayName = "Quarterly Report")
            assertNotNull("Extensionless PDF shared via MIME type should stage cleanly", stagedPdf)
            assertEquals(SharedFileKind.Pdf, stagedPdf!!.kind)
            assertTrue(File(stagedPdf.stagingPath).isFile)
            File(stagedPdf.stagingPath).delete()

            // Sharing an EPUB without ".epub" extension
            val epubUri = Uri.parse("content://page.nostos.chaos.provider/drive-epub-no-ext")
            val stagedEpub = stageSharedFile(context, epubUri, displayName = "492817492")
            assertNotNull("Extensionless EPUB shared via MIME type should stage cleanly", stagedEpub)
            assertEquals(SharedFileKind.Epub, stagedEpub!!.kind)
            File(stagedEpub.stagingPath).delete()

            // Picking a book with a >255-char filename containing NUL and slashes MUST NOT crash with FileNotFoundException!
            val hugeUri = Uri.parse("content://page.nostos.chaos.provider/huge-name")
            val stagedBook = stageBookFile(context, hugeUri)
            assertNotNull("Overlong filename with NUL/slashes should be clamped and staged cleanly", stagedBook)
            val stagedFile = File(stagedBook!!.stagingPath)
            assertTrue(stagedFile.isFile)
            assertTrue("Staged filename length must stay <= 255 bytes", stagedFile.name.toByteArray().size <= 255)
            stagedFile.delete()
        }

    @Test
    fun persona4_pdfAssetServerRejectsTraversalAndSurvivesMalformedRanges() {
        val context = RuntimeEnvironment.getApplication()
        val pdf = File(context.cacheDir, "chaos-test.pdf").apply { writeBytes("%PDF-1.7\n1234567890".toByteArray()) }
        try {
            val server = PdfAssetServer(pdf)
            val badUrls =
                listOf(
                    "https://evil.example/book.pdf",
                    "http://appassets.androidplatform.net/book.pdf",
                    "https://appassets.androidplatform.net/../etc/passwd",
                    "https://appassets.androidplatform.net/%2e%2e/etc/passwd",
                    "https://appassets.androidplatform.net/assets/%00evil",
                    "https://appassets.androidplatform.net/assets//double",
                )
            for (u in badUrls) {
                val res = server.respond(Uri.parse(u))
                assertTrue("Expected 403/404 for $u, got ${res.statusCode}", res.statusCode in setOf(403, 404))
            }
            val weirdRanges =
                listOf(
                    "bytes=0-0",
                    "bytes=0-99999999999999999999",
                    "bytes=999999-1000000",
                    "bytes=-0",
                    "bytes=-5",
                    "bytes=5-2",
                    "bytes=abc-def",
                    "items=0-5",
                    "bytes=0-1, 2-3",
                    "",
                )
            for (r in weirdRanges) {
                val res = server.respond(Uri.parse("https://appassets.androidplatform.net/book.pdf"), mapOf("Range" to r))
                assertTrue("Unexpected status ${res.statusCode} for Range: $r", res.statusCode in setOf(200, 206, 416))
            }
        } finally {
            pdf.delete()
        }
    }
}
