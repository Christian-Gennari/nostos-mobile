package page.nostos.app

import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import page.nostos.app.data.BookMetadataReader
import page.nostos.app.data.SharedFileKind
import page.nostos.app.data.classifySharedFile
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ShareAndCaptureManifestTest {
    private val context: Application = RuntimeEnvironment.getApplication()

    @Test
    fun shareIntentFiltersResolveToShareReceiveActivity() {
        val types = listOf("text/plain", "application/epub+zip", "application/pdf", "application/octet-stream")
        for (type in types) {
            val intent =
                Intent(Intent.ACTION_SEND).apply {
                    this.type = type
                    putExtra(Intent.EXTRA_TEXT, "shared text")
                    setPackage(context.packageName)
                }
            val resolved =
                context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
            assertNotNull("$type must resolve", resolved)
            assertTrue(
                "$type resolved to ${resolved!!.activityInfo.name}",
                resolved.activityInfo.name.endsWith("ShareReceiveActivity"),
            )
        }
    }

    @Test
    fun manifestDeclaresFileProviderAndCameraFeatureOptional() {
        val manifest = File("src/main/AndroidManifest.xml").readText()
        assertTrue(manifest.contains("androidx.core.content.FileProvider"))
        assertTrue(manifest.contains("\${applicationId}.fileprovider"))
        assertTrue(manifest.contains("android.hardware.camera.any"))
        assertTrue(manifest.contains("android:required=\"false\""))
    }

    @Test
    fun readsTitleAndAuthorFromEpubContainerAndOpf() {
        val file = File.createTempFile("book", ".epub")
        try {
            ZipOutputStream(file.outputStream()).use { zip ->
                zip.putNextEntry(ZipEntry("META-INF/container.xml"))
                zip.write(
                    """<?xml version="1.0"?><container><rootfiles><rootfile full-path="OEBPS/content.opf"/></rootfiles></container>"""
                        .toByteArray(),
                )
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("OEBPS/content.opf"))
                zip.write(
                    """<?xml version="1.0"?><package><metadata><dc:title>Title &amp; More</dc:title><dc:creator>Jane Doe</dc:creator></metadata></package>"""
                        .toByteArray(),
                )
                zip.closeEntry()
            }
            val metadata = BookMetadataReader.read(file, SharedFileKind.Epub)
            assertEquals("Title & More", metadata.title)
            assertEquals("Jane Doe", metadata.author)
        } finally {
            file.delete()
        }
    }

    @Test
    fun readsTitleAndAuthorFromPdfInfoDictionary() {
        val file = File.createTempFile("book", ".pdf")
        try {
            file.writeBytes(
                "%PDF-1.4\n1 0 obj << /Title (The Paper Book) /Author (Sam Writer) >> endobj\n%%EOF\n".toByteArray(),
            )
            val metadata = BookMetadataReader.read(file, SharedFileKind.Pdf)
            assertEquals("The Paper Book", metadata.title)
            assertEquals("Sam Writer", metadata.author)
            assertEquals("My Book", BookMetadataReader.titleFromFileName("My_Book.epub"))
        } finally {
            file.delete()
        }
    }

    @Test
    fun classifySharedFileRecognizesEpubPdfAndAudioTypes() {
        assertEquals(SharedFileKind.Epub, classifySharedFile("application/epub+zip", "book.epub"))
        assertEquals(SharedFileKind.Epub, classifySharedFile("application/octet-stream", "book.EPUB"))
        assertEquals(SharedFileKind.Pdf, classifySharedFile("application/pdf", "paper.pdf"))
        assertEquals(SharedFileKind.Pdf, classifySharedFile(null, "paper.pdf"))
        assertEquals(SharedFileKind.Mp3, classifySharedFile("audio/mpeg", "novel.mp3"))
        assertEquals(SharedFileKind.Mp3, classifySharedFile("application/octet-stream", "novel.mp3"))
        assertEquals(SharedFileKind.M4a, classifySharedFile("audio/mp4", "novel.m4a"))
        assertEquals(SharedFileKind.M4a, classifySharedFile("audio/x-m4a", null))
        assertEquals(SharedFileKind.M4b, classifySharedFile("audio/mp4", "novel.m4b"))
        assertEquals(SharedFileKind.M4b, classifySharedFile("audio/x-m4b", null))
        assertEquals(SharedFileKind.M4b, classifySharedFile("application/octet-stream", "novel.m4b"))
        assertEquals(null, classifySharedFile("image/png", "cover.png"))
    }
}
