package page.nostos.app.data

import android.app.Application
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpResponseData
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteChannel
import io.ktor.utils.io.writeFully
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import page.nostos.app.AppContainer
import page.nostos.app.testing.DownloadTestKit
import page.nostos.app.testing.FakeDiskSpaceChecker
import page.nostos.app.testing.FakeDownloadBook
import page.nostos.app.testing.FakeDownloadNetworkChecker
import page.nostos.app.testing.FakeDownloadServer
import page.nostos.app.testing.InMemoryDownloadPreferences
import page.nostos.app.testing.createDownloadKit
import page.nostos.app.testing.resetDownloadTestEnvironment
import page.nostos.shared.repository.AnnotationDraft
import page.nostos.shared.repository.LocalFileFailureReasons
import page.nostos.shared.repository.LocalFileInfo
import page.nostos.shared.repository.LocalFileState
import page.nostos.shared.repository.ReadingStatus
import page.nostos.shared.sync.SyncResult
import page.nostos.shared.util.LocalClock
import java.io.File
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class BookDownloadManagerTest {
    private lateinit var context: Application
    private val kits = mutableListOf<DownloadTestKit>()

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        resetDownloadTestEnvironment(context)
    }

    @After
    fun tearDown() {
        kits.forEach { it.cancel() }
        kits.clear()
        File(context.filesDir, AppContainer.BOOK_FILES_DIR).deleteRecursively()
    }

    private fun kit(
        server: FakeDownloadServer = FakeDownloadServer(),
        network: FakeDownloadNetworkChecker = FakeDownloadNetworkChecker(),
        disk: FakeDiskSpaceChecker = FakeDiskSpaceChecker(),
        prefs: InMemoryDownloadPreferences = InMemoryDownloadPreferences(),
    ): DownloadTestKit = createDownloadKit(context, server, network, disk, prefs).also { kits += it }

    private suspend fun DownloadTestKit.sync(): SyncResult {
        val result = container.runWorkerSync()
        assertTrue("expected sync success, got $result", result is SyncResult.Success)
        return result!!
    }

    private suspend fun DownloadTestKit.awaitLocalFile(
        bookId: String,
        predicate: (LocalFileInfo?) -> Boolean,
    ): LocalFileInfo =
        withTimeout(10_000) {
            container.libraryRepository.observeLocalFile(bookId).first(predicate)
        }!!

    private fun DownloadTestKit.bookFile(book: FakeDownloadBook): File =
        File(File(context.filesDir, AppContainer.BOOK_FILES_DIR), "${book.id}.${book.format}")

    private fun DownloadTestKit.partFile(bookId: String): File = File(File(context.filesDir, AppContainer.BOOK_FILES_DIR), "$bookId.part")

    private suspend fun DownloadTestKit.fingerprintOf(bookId: String): String? =
        container.libraryRepository
            .observeBookDetail(bookId)
            .first()
            ?.book
            ?.fileFingerprint

    private val clock = LocalClock { 1_790_000_000_000L }

    @Test
    fun rangeResumeUsesSavedPartWith206AndAtomicallyFinishes(): Unit =
        runBlocking {
            val server = FakeDownloadServer()
            val bytes = ByteArray(4000) { (it % 251).toByte() }
            val book =
                FakeDownloadBook(id = "019b6f3e-4444-7000-8000-000000000601", title = "Range Book").also {
                    server.addBook(it)
                    server.setFile(it.id, bytes, "f1")
                }
            val kit = kit(server)
            kit.sync()
            val part = kit.partFile(book.id)
            part.parentFile?.mkdirs()
            part.writeBytes(bytes.copyOfRange(0, 1000))
            val fingerprint = kit.fingerprintOf(book.id)
            kit.container.libraryRepository.saveLocalFile(
                LocalFileInfo(
                    bookId = book.id,
                    state = LocalFileState.Paused,
                    bytes = 1000,
                    totalBytes = 4000,
                    version = fingerprint,
                    etag = "\"f1\"",
                    updatedAtMillis = clock.nowMillis(),
                    partialPath = part.absolutePath,
                ),
            )

            withTimeout(10_000) { kit.container.requestBookDownload(book.id).join() }

            val done = kit.awaitLocalFile(book.id) { it?.state == LocalFileState.Done }
            assertEquals(4000L, done.bytes)
            assertEquals(4000L, done.totalBytes)
            assertNull(done.partialPath)
            assertFalse(part.exists())
            assertArrayEquals(bytes, kit.bookFile(book).readBytes())
            val request = server.fileRequests.single()
            assertEquals("bytes=1000-", request.range)
            assertEquals("\"f1\"", request.ifRange)
        }

    @Test
    fun staleIfRangeFallsBackTo200AndReplacesPartialFromZero(): Unit =
        runBlocking {
            val server = FakeDownloadServer()
            val bytes = ByteArray(3000) { (it % 200).toByte() }
            val book =
                FakeDownloadBook(id = "019b6f3e-4444-7000-8000-000000000602", title = "Stale Part").also {
                    server.addBook(it)
                    server.setFile(it.id, bytes, "f2")
                }
            val kit = kit(server)
            kit.sync()
            val part = kit.partFile(book.id)
            part.parentFile?.mkdirs()
            part.writeBytes(ByteArray(1000) { 9 })
            kit.container.libraryRepository.saveLocalFile(
                LocalFileInfo(
                    bookId = book.id,
                    state = LocalFileState.Failed,
                    bytes = 1000,
                    totalBytes = 3000,
                    version = kit.fingerprintOf(book.id),
                    etag = "\"old-etag\"",
                    failureReason = LocalFileFailureReasons.OFFLINE,
                    updatedAtMillis = clock.nowMillis(),
                    partialPath = part.absolutePath,
                ),
            )

            withTimeout(10_000) { kit.container.requestBookDownload(book.id).join() }

            val done = kit.awaitLocalFile(book.id) { it?.state == LocalFileState.Done }
            assertEquals(3000L, done.bytes)
            assertArrayEquals(bytes, kit.bookFile(book).readBytes())
            assertFalse(part.exists())
            val request = server.fileRequests.single()
            assertEquals("bytes=1000-", request.range)
            assertEquals("\"old-etag\"", request.ifRange)
        }

    @Test
    fun rangedAnswer416FallsBackToAFreshDownload(): Unit =
        runBlocking {
            val server = FakeDownloadServer()
            val bytes = ByteArray(2500) { (it % 99).toByte() }
            val book =
                FakeDownloadBook(
                    id = "019b6f3e-4444-7000-8000-000000000603",
                    title = "416 Book",
                    sendFingerprint = false,
                ).also {
                    server.addBook(it)
                    server.setFile(it.id, bytes, "f1")
                }
            val kit = kit(server)
            kit.sync()
            val part = kit.partFile(book.id)
            part.parentFile?.mkdirs()
            part.writeBytes(ByteArray(5000) { 1 })
            kit.container.libraryRepository.saveLocalFile(
                LocalFileInfo(
                    bookId = book.id,
                    state = LocalFileState.Paused,
                    bytes = 5000,
                    totalBytes = null,
                    etag = "\"f1\"",
                    updatedAtMillis = clock.nowMillis(),
                    partialPath = part.absolutePath,
                ),
            )

            withTimeout(10_000) { kit.container.requestBookDownload(book.id).join() }

            val done = kit.awaitLocalFile(book.id) { it?.state == LocalFileState.Done }
            assertEquals(2500L, done.bytes)
            assertArrayEquals(bytes, kit.bookFile(book).readBytes())
            assertFalse(part.exists())
            assertEquals(2, server.fileRequests.size)
            assertEquals("bytes=5000-", server.fileRequests[0].range)
            assertNull(server.fileRequests[1].range)
        }

    @Test
    fun restartRecoveryRequeuesRunningDownloadAndResumesFromPart(): Unit =
        runBlocking {
            val server = FakeDownloadServer()
            val bytes = ByteArray(3600) { (it % 201).toByte() }
            val book =
                FakeDownloadBook(id = "019b6f3e-4444-7000-8000-000000000604", title = "Restart Book").also {
                    server.addBook(it)
                    server.setFile(it.id, bytes, "f1")
                }
            val kit = kit(server)
            kit.sync()
            val part = kit.partFile(book.id)
            part.parentFile?.mkdirs()
            part.writeBytes(bytes.copyOfRange(0, 1200))
            kit.container.libraryRepository.saveLocalFile(
                LocalFileInfo(
                    bookId = book.id,
                    state = LocalFileState.Running,
                    bytes = 1200,
                    totalBytes = 3600,
                    version = kit.fingerprintOf(book.id),
                    etag = "\"f1\"",
                    updatedAtMillis = clock.nowMillis(),
                    partialPath = part.absolutePath,
                ),
            )

            kit.container.downloadManager.recover()
            val done = kit.awaitLocalFile(book.id) { it?.state == LocalFileState.Done }
            assertEquals(3600L, done.bytes)
            assertArrayEquals(bytes, kit.bookFile(book).readBytes())
            assertEquals("bytes=1200-", server.fileRequests.single().range)
        }

    @Test
    fun pauseKeepsPartialAndResumeContinuesTheStream(): Unit =
        runBlocking {
            val server = FakeDownloadServer()
            val bytes = ByteArray(4000) { (it % 177).toByte() }
            val book =
                FakeDownloadBook(id = "019b6f3e-4444-7000-8000-000000000605", title = "Paused Book").also {
                    server.addBook(it)
                    server.setFile(it.id, bytes, "f1")
                }
            val kit = kit(server)
            kit.sync()
            val channel = ByteChannel(autoFlush = true)
            server.fileResponder = { _, _ ->
                server.fileResponder = null
                channel.writeFully(bytes, 0, 2000)
                channel.flush()
                respond(
                    channel,
                    HttpStatusCode.OK,
                    headersOf(
                        HttpHeaders.ContentType to listOf("application/octet-stream"),
                        HttpHeaders.ETag to listOf("\"f1\""),
                        HttpHeaders.ContentLength to listOf("4000"),
                    ),
                )
            }

            val job = kit.container.requestBookDownload(book.id)
            val partial = kit.awaitLocalFile(book.id) { it?.state == LocalFileState.Running && it.bytes >= 2000L }
            assertTrue(partial.bytes >= 2000L)

            withTimeout(10_000) { kit.container.downloadManager.pause(book.id) }
            val paused = kit.awaitLocalFile(book.id) { it?.state == LocalFileState.Paused }
            assertTrue(paused.bytes >= 2000L)
            val part = kit.partFile(book.id)
            assertTrue(part.isFile)
            val partialLength = part.length()

            withTimeout(10_000) { kit.container.requestBookDownload(book.id).join() }
            val done = kit.awaitLocalFile(book.id) { it?.state == LocalFileState.Done }
            assertEquals(4000L, done.bytes)
            assertArrayEquals(bytes, kit.bookFile(book).readBytes())
            assertFalse(part.exists())
            assertEquals(2, server.fileRequests.size)
            assertEquals("bytes=$partialLength-", server.fileRequests[1].range)
            job.cancel()
        }

    @Test
    fun cancelDeletesPartialAndRemoveKeepsBookMetadataAndNotes(): Unit =
        runBlocking {
            val server = FakeDownloadServer()
            val bytes = ByteArray(1500) { (it % 77).toByte() }
            val book =
                FakeDownloadBook(id = "019b6f3e-4444-7000-8000-000000000606", title = "Remove Book").also {
                    server.addBook(it)
                    server.setFile(it.id, bytes, "f1")
                }
            val kit = kit(server)
            kit.sync()
            val part = kit.partFile(book.id)
            part.parentFile?.mkdirs()
            part.writeBytes(bytes.copyOfRange(0, 500))
            kit.container.libraryRepository.saveLocalFile(
                LocalFileInfo(
                    bookId = book.id,
                    state = LocalFileState.Paused,
                    bytes = 500,
                    totalBytes = 1500,
                    version = kit.fingerprintOf(book.id),
                    etag = "\"f1\"",
                    partialPath = part.absolutePath,
                ),
            )
            kit.container.downloadManager.cancel(book.id)
            assertFalse(part.exists())
            assertNull(kit.container.libraryRepository.localFile(book.id))
            assertFalse(kit.bookFile(book).exists())

            val noteId =
                kit.container.annotationRepository.save(
                    AnnotationDraft(bookId = book.id, content = "Kept note", selectedText = "Quote"),
                )
            withTimeout(10_000) { kit.container.requestBookDownload(book.id).join() }
            assertTrue(kit.bookFile(book).isFile)
            kit.container.downloadManager.remove(book.id)
            assertFalse(kit.bookFile(book).exists())
            assertNull(kit.container.libraryRepository.localFile(book.id))
            assertNotNull(
                kit.container.libraryRepository
                    .observeBookDetail(book.id)
                    .first(),
            )
            assertEquals(
                "Kept note",
                kit.container.annotationRepository
                    .get(noteId)
                    ?.content,
            )
        }

    @Test
    fun collectionDownloadCoversChildCollectionsAndRemovalKeepsOtherBooks(): Unit =
        runBlocking {
            val server = FakeDownloadServer()
            server.addCollection("c-parent", "Parent")
            server.addCollection("c-child", "Child", parentId = "c-parent")
            server.addCollection("c-other", "Other")
            val first =
                FakeDownloadBook(
                    id = "019b6f3e-4444-7000-8000-000000000607",
                    title = "Parent Book",
                    collectionIds = mutableListOf("c-parent"),
                ).also {
                    server.addBook(it)
                    server.setFile(it.id, ByteArray(1100) { 1 }, "f1")
                }
            val second =
                FakeDownloadBook(
                    id = "019b6f3e-4444-7000-8000-000000000608",
                    title = "Child Book",
                    collectionIds = mutableListOf("c-child"),
                ).also {
                    server.addBook(it)
                    server.setFile(it.id, ByteArray(1200) { 2 }, "f1")
                }
            val other =
                FakeDownloadBook(
                    id = "019b6f3e-4444-7000-8000-000000000609",
                    title = "Other Book",
                    collectionIds = mutableListOf("c-other"),
                ).also {
                    server.addBook(it)
                    server.setFile(it.id, ByteArray(1300) { 3 }, "f1")
                }
            val kit = kit(server)
            kit.sync()

            withTimeout(10_000) { kit.container.requestCollectionDownload("c-parent").join() }
            assertEquals(
                LocalFileState.Done,
                kit.container.libraryRepository
                    .localFile(first.id)
                    ?.state,
            )
            assertEquals(
                LocalFileState.Done,
                kit.container.libraryRepository
                    .localFile(second.id)
                    ?.state,
            )
            assertNull(kit.container.libraryRepository.localFile(other.id))

            withTimeout(10_000) { kit.container.requestBookDownload(other.id).join() }
            assertTrue(kit.bookFile(other).isFile)

            kit.container.downloadManager.removeCollection("c-parent")
            assertNull(kit.container.libraryRepository.localFile(first.id))
            assertNull(kit.container.libraryRepository.localFile(second.id))
            assertFalse(kit.bookFile(first).exists())
            assertFalse(kit.bookFile(second).exists())
            assertEquals(
                LocalFileState.Done,
                kit.container.libraryRepository
                    .localFile(other.id)
                    ?.state,
            )
            assertTrue(kit.bookFile(other).isFile)
            assertNotNull(
                kit.container.libraryRepository
                    .observeBookDetail(first.id)
                    .first(),
            )
        }

    @Test
    fun wifiOnlyDefaultWaitsOnMeteredThenOverrideAndUnmeteredResume(): Unit =
        runBlocking {
            val server = FakeDownloadServer()
            val first =
                FakeDownloadBook(id = "019b6f3e-4444-7000-8000-000000000610", title = "Wifi One").also {
                    server.addBook(it)
                    server.setFile(it.id, ByteArray(900) { 4 }, "f1")
                }
            val second =
                FakeDownloadBook(id = "019b6f3e-4444-7000-8000-000000000611", title = "Wifi Two").also {
                    server.addBook(it)
                    server.setFile(it.id, ByteArray(950) { 5 }, "f1")
                }
            val third =
                FakeDownloadBook(id = "019b6f3e-4444-7000-8000-000000000612", title = "Wifi Three").also {
                    server.addBook(it)
                    server.setFile(it.id, ByteArray(980) { 6 }, "f1")
                }
            val network = FakeDownloadNetworkChecker(metered = true)
            val prefs = InMemoryDownloadPreferences()
            val kit = createDownloadKit(context, server, network, FakeDiskSpaceChecker(), prefs).also { kits += it }
            assertTrue("Wi-Fi only defaults to true", kit.container.downloadPreferences.wifiOnly.value)
            kit.sync()

            withTimeout(10_000) { kit.container.requestBookDownload(first.id).join() }
            assertEquals(
                LocalFileState.WaitingWifi,
                kit.container.libraryRepository
                    .localFile(first.id)
                    ?.state,
            )
            assertTrue(server.fileRequests.isEmpty())
            assertTrue(kit.scheduler.enqueued.contains(first.id to true))

            withTimeout(10_000) { kit.container.requestDownloadOnMobileData(first.id).join() }
            assertEquals(
                LocalFileState.Done,
                kit.container.libraryRepository
                    .localFile(first.id)
                    ?.state,
            )
            assertTrue(kit.scheduler.cancelled.contains(first.id))
            assertTrue(server.fileRequests.any { it.bookId == first.id })

            withTimeout(10_000) { kit.container.requestBookDownload(second.id).join() }
            assertEquals(
                LocalFileState.WaitingWifi,
                kit.container.libraryRepository
                    .localFile(second.id)
                    ?.state,
            )
            network.metered = false
            kit.container.downloadManager.onNetworkAvailable()
            val secondDone = kit.awaitLocalFile(second.id) { it?.state == LocalFileState.Done }
            assertEquals(950L, secondDone.bytes)

            // Turning Wi-Fi-only off lets a waiting download start on mobile data.
            kit.container.downloadPreferences.setWifiOnly(false)
            network.metered = true
            withTimeout(10_000) { kit.container.requestBookDownload(third.id).join() }
            assertEquals(
                LocalFileState.Done,
                kit.container.libraryRepository
                    .localFile(third.id)
                    ?.state,
            )
        }

    @Test
    fun lowDiskSpaceFailsCleanlyAndLeavesNoCorruptFile(): Unit =
        runBlocking {
            val server = FakeDownloadServer()
            val bytes = ByteArray(300_000) { (it % 251).toByte() }
            val book =
                FakeDownloadBook(id = "019b6f3e-4444-7000-8000-000000000613", title = "Big Book").also {
                    server.addBook(it)
                    server.setFile(it.id, bytes, "f1")
                }
            val disk = FakeDiskSpaceChecker(available = 10L)
            val kit = kit(server, disk = disk)
            kit.sync()
            withTimeout(10_000) { kit.container.requestBookDownload(book.id).join() }

            val failed = kit.container.libraryRepository.localFile(book.id)!!
            assertEquals(LocalFileState.Failed, failed.state)
            assertEquals(LocalFileFailureReasons.NO_SPACE, failed.failureReason)
            assertFalse(kit.bookFile(book).exists())
            assertFalse(kit.partFile(book.id).exists())
            assertFalse(DownloadOutcome.Failed(LocalFileFailureReasons.NO_SPACE).reason.isEmpty())
        }

    @Test
    fun diskFillingDuringDownloadStopsWithPlainNoSpaceReason(): Unit =
        runBlocking {
            val server = FakeDownloadServer()
            val bytes = ByteArray(300_000) { (it % 233).toByte() }
            val book =
                FakeDownloadBook(id = "019b6f3e-4444-7000-8000-000000000614", title = "Filling Disk").also {
                    server.addBook(it)
                    server.setFile(it.id, bytes, "f1")
                }
            val disk =
                FakeDiskSpaceChecker(
                    sequence = ArrayDeque(listOf(Long.MAX_VALUE / 4, 0L)),
                )
            val kit = kit(server, disk = disk)
            kit.sync()
            withTimeout(10_000) { kit.container.requestBookDownload(book.id).join() }

            val failed = kit.container.libraryRepository.localFile(book.id)!!
            assertEquals(LocalFileState.Failed, failed.state)
            assertEquals(LocalFileFailureReasons.NO_SPACE, failed.failureReason)
            assertFalse(kit.bookFile(book).exists())
            assertFalse(kit.partFile(book.id).exists())
            assertTrue(BookDownloadManager.isNoSpaceError(IOException("write failed: ENOSPC")))
        }

    @Test
    fun serverFileChangeReplacesFileAndKeepsAnnotationsAndProgress(): Unit =
        runBlocking {
            val server = FakeDownloadServer()
            val oldBytes = ByteArray(2000) { 1 }
            val newBytes = ByteArray(2400) { (it % 199).toByte() }
            val book =
                FakeDownloadBook(id = "019b6f3e-4444-7000-8000-000000000615", title = "Replaced Book").also {
                    server.addBook(it)
                    server.setFile(it.id, oldBytes, "f1")
                }
            val kit = kit(server)
            kit.sync()
            withTimeout(10_000) { kit.container.requestBookDownload(book.id).join() }
            assertArrayEquals(oldBytes, kit.bookFile(book).readBytes())

            val noteId =
                kit.container.annotationRepository.save(
                    AnnotationDraft(
                        bookId = book.id,
                        selectedText = "A quote that stays",
                        content = "A note that stays",
                        cfiRange = "epubcfi(/6/2!/4/2,/1:0,/1:19)",
                    ),
                )
            kit.container.progressRepository.save(
                book.id,
                "epubcfi(/6/4!/4/2,/1:0)",
                37.0,
                ReadingStatus.Reading,
            )

            server.setFile(book.id, newBytes, "f2")
            kit.sync()
            val newFingerprint = kit.fingerprintOf(book.id)
            val done =
                kit.awaitLocalFile(book.id) {
                    it?.state == LocalFileState.Done &&
                        it.version == newFingerprint &&
                        it.bytes == newBytes.size.toLong()
                }
            assertEquals(newBytes.size.toLong(), done.totalBytes)
            assertArrayEquals(newBytes, kit.bookFile(book).readBytes())
            assertFalse(kit.partFile(book.id).exists())
            assertEquals(
                "A note that stays",
                kit.container.annotationRepository
                    .get(noteId)
                    ?.content,
            )
            val progress = kit.container.progressRepository.get(book.id)!!
            assertEquals(37.0, progress.percent, 0.0001)
            assertEquals("epubcfi(/6/4!/4/2,/1:0)", progress.locator)
        }

    @Test
    fun refreshOutOfSpaceKeepsOldFileIntactAndReportsNoSpace(): Unit =
        runBlocking {
            val server = FakeDownloadServer()
            val oldBytes = ByteArray(1800) { 7 }
            val newBytes = ByteArray(2200) { 8 }
            val book =
                FakeDownloadBook(id = "019b6f3e-4444-7000-8000-000000000616", title = "Refresh Full").also {
                    server.addBook(it)
                    server.setFile(it.id, oldBytes, "f1")
                }
            val disk = FakeDiskSpaceChecker()
            val kit = kit(server, disk = disk)
            kit.sync()
            withTimeout(10_000) { kit.container.requestBookDownload(book.id).join() }
            assertArrayEquals(oldBytes, kit.bookFile(book).readBytes())

            disk.available = 5L
            server.setFile(book.id, newBytes, "f2")
            kit.sync()
            val row =
                kit.awaitLocalFile(book.id) {
                    it?.state == LocalFileState.Done &&
                        it.needsRefresh &&
                        it.failureReason == LocalFileFailureReasons.NO_SPACE
                }
            assertArrayEquals("old downloaded file stays usable", oldBytes, kit.bookFile(book).readBytes())
            assertEquals(oldBytes.size.toLong(), row.bytes)
            assertFalse(kit.partFile(book.id).exists())
        }
}
