package page.nostos.app.data

import android.app.Application
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import page.nostos.app.AppContainer
import page.nostos.app.testing.DownloadTestKit
import page.nostos.app.testing.FakeDownloadBook
import page.nostos.app.testing.FakeDownloadServer
import page.nostos.app.testing.createDownloadKit
import page.nostos.app.testing.resetDownloadTestEnvironment
import page.nostos.shared.repository.LocalFileState
import page.nostos.shared.repository.ReadingStatus
import page.nostos.shared.sync.SyncResult
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AudiobookDownloadTest {
    private lateinit var context: Application
    private lateinit var kit: DownloadTestKit

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        resetDownloadTestEnvironment(context)
    }

    @After
    fun tearDown() {
        if (::kit.isInitialized) kit.cancel()
        File(context.filesDir, AppContainer.BOOK_FILES_DIR).deleteRecursively()
    }

    @Test
    fun multiTrackAudiobookDownloadsEachTrackAndRemovesCleanly(): Unit =
        runBlocking {
            val server = FakeDownloadServer()
            val book =
                FakeDownloadBook(
                    id = "019b6f3e-4444-7000-8000-000000000880",
                    title = "Tracked Audio",
                    format = "mp3",
                )
            server.addBook(book)
            server.setTracks(book.id, listOf(ByteArray(120) { 1 }, ByteArray(180) { 2 }))
            kit = createDownloadKit(context, server = server)
            val sync = kit.container.runWorkerSync()
            assertTrue("expected sync success, got $sync", sync is SyncResult.Success)
            val completed = kit.container.downloadBookFile(book.id)
            assertTrue(completed)
            val fileRow =
                withTimeout(10_000) {
                    kit.container.libraryRepository
                        .observeLocalFile(book.id)
                        .first { it?.state == LocalFileState.Done }
                }!!
            assertEquals(300L, fileRow.bytes)
            val tracks = kit.container.audioRepository.tracks(book.id)
            assertEquals(2, tracks.size)
            tracks.forEach { track ->
                assertEquals(LocalFileState.Done, track.state)
                assertTrue(File(track.localPath.orEmpty()).isFile)
            }
            assertEquals(120L, File(tracks.first().localPath!!).length())
            assertEquals(180L, File(tracks.last().localPath!!).length())
            assertTrue(
                tracks
                    .first()
                    .localPath
                    .orEmpty()
                    .startsWith(File(context.filesDir, AppContainer.BOOK_FILES_DIR).absolutePath),
            )

            val source =
                kit.container.audioRepository.resolveSource(
                    origin = "https://nostos.test",
                    token = "tok-1",
                    book = kit.container.libraryRepository.book(book.id)!!,
                    track =
                        kit.container.libraryRepository
                            .book(book.id)!!
                            .tracks
                            .first(),
                )
            assertTrue(source is page.nostos.shared.repository.AudioPlaybackSource.Local)

            kit.container.removeDownload(book.id)
            withTimeout(10_000) {
                kit.container.libraryRepository
                    .observeLocalFile(book.id)
                    .first { it == null }
            }
            assertTrue(
                kit.container.audioRepository
                    .tracks(book.id)
                    .isEmpty(),
            )
            tracks.forEach { track -> assertFalse(File(track.localPath.orEmpty()).exists()) }
            // Notes and progress are never touched by removing a download.
            assertEquals(
                ReadingStatus.Unread,
                kit.container.progressRepository
                    .get(book.id)
                    ?.readingStatus ?: ReadingStatus.Unread,
            )
        }
}
