package page.nostos.shared.store

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import page.nostos.shared.repository.ReadingStatus
import page.nostos.shared.repository.clampPaperPage
import page.nostos.shared.repository.paperPagePercent
import page.nostos.shared.repository.readPaperPage
import page.nostos.shared.repository.writePaperPage
import page.nostos.shared.support.FakeBook
import page.nostos.shared.support.FakeNostosServer
import page.nostos.shared.support.MutableClock
import page.nostos.shared.support.createTestDevice
import page.nostos.shared.sync.SyncResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProgressHelpersTest {
    private val bookId = "019b6f3e-4444-7000-8000-000000000021"
    private val otherId = "019b6f3e-4444-7000-8000-000000000022"
    private val workId = "019b6f3e-5555-7000-8000-000000000021"

    @Test
    fun paperPageHelpersMatchTheWebAndServerRules() {
        assertEquals(33.0, paperPagePercent(1, 3))
        assertEquals(66.0, paperPagePercent(2, 3))
        assertEquals(100.0, paperPagePercent(3, 3))
        assertEquals(100.0, paperPagePercent(5, 3))
        assertEquals(1.0, paperPagePercent(1, 1000))
        assertEquals(0.0, paperPagePercent(42, null))
        assertEquals(0.0, paperPagePercent(42, 0))
        assertEquals(1, clampPaperPage(0, 100))
        assertEquals(100, clampPaperPage(101, 100))
        assertEquals(42, clampPaperPage(42, null))
        assertEquals("{\"page\":42}", writePaperPage(42))
        assertEquals(42, readPaperPage("{\"page\":42}"))
        assertNull(readPaperPage("epubcfi(/6/2)"))
        assertNull(readPaperPage("{\"page\":0}"))
    }

    @Test
    fun setPaperPageWritesLocatorPercentAndFinishesOnTheLastPage(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            server.addBook(FakeBook(id = bookId, title = "Paper Book", type = "physical", pageCount = 300))
            val device = createTestDevice(server, clock)
            assertIs<SyncResult.Success>(device.engine.syncNow())

            device.progress.setPaperPage(bookId, 150)
            var progress = device.progress.get(bookId)!!
            assertEquals("{\"page\":150}", progress.locator)
            assertEquals(50.0, progress.percent)
            assertEquals(ReadingStatus.Reading, progress.readingStatus)
            assertEquals(
                1,
                device.database
                    .outboxDao()
                    .forKind(OutboxKinds.PROGRESS)
                    .size,
            )

            device.progress.setPaperPage(bookId, 0)
            progress = device.progress.get(bookId)!!
            assertEquals("{\"page\":1}", progress.locator)
            assertEquals(1.0, progress.percent)
            assertEquals(ReadingStatus.Reading, progress.readingStatus)

            device.progress.setPaperPage(bookId, 999)
            progress = device.progress.get(bookId)!!
            assertEquals("{\"page\":300}", progress.locator)
            assertEquals(100.0, progress.percent)
            assertEquals(ReadingStatus.Finished, progress.readingStatus)
            val summary =
                device.library
                    .observeLibrary(limit = 10)
                    .first()
                    .single()
            assertEquals(ReadingStatus.Finished, summary.readingStatus)
            assertNotNull(summary.finishedAtMillis)

            device.progress.setPaperPage(bookId, 150)
            progress = device.progress.get(bookId)!!
            assertEquals(ReadingStatus.Reading, progress.readingStatus)
            assertNull(
                device.library
                    .observeLibrary(limit = 10)
                    .first()
                    .single()
                    .finishedAtMillis,
            )

            val noCountId = "019b6f3e-4444-7000-8000-000000000023"
            server.addBook(FakeBook(id = noCountId, title = "No Count Paper", type = "physical"))
            assertIs<SyncResult.Success>(device.engine.syncNow())
            device.progress.setPaperPage(noCountId, 42)
            val noCount = device.progress.get(noCountId)!!
            assertEquals("{\"page\":42}", noCount.locator)
            assertEquals(0.0, noCount.percent)
            assertEquals(ReadingStatus.Reading, noCount.readingStatus)
            device.close()
        }

    @Test
    fun setReadingStatusResetsUnreadAndFinishesEachEdition(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            server.addBook(FakeBook(id = bookId, workId = workId, title = "Work", type = "ebook"))
            server.addBook(FakeBook(id = otherId, workId = workId, title = "Work Audio", type = "audiobook"))
            val device = createTestDevice(server, clock)
            assertIs<SyncResult.Success>(device.engine.syncNow())

            device.progress.save(bookId, "epubcfi(/6/2!/4/2,/1:0)", 42.0, ReadingStatus.Reading)
            assertEquals(ReadingStatus.Reading, device.progress.get(bookId)!!.readingStatus)

            device.progress.setReadingStatus(listOf(bookId, otherId), ReadingStatus.Finished)
            for (id in listOf(bookId, otherId)) {
                val state = device.progress.get(id)!!
                assertEquals(ReadingStatus.Finished, state.readingStatus)
                assertEquals(100.0, state.percent)
                assertNotNull(device.library.book(id)!!.finishedAtMillis)
            }
            assertEquals(
                2,
                device.database
                    .outboxDao()
                    .forKind(OutboxKinds.PROGRESS)
                    .size,
            )
            assertIs<SyncResult.Success>(device.engine.syncNow())
            for (id in listOf(bookId, otherId)) {
                assertEquals("finished", server.progressOf(id)?.let { serverBookStatus(device, id) } ?: "")
            }

            device.progress.setReadingStatus(bookId, ReadingStatus.Reading)
            assertEquals(ReadingStatus.Reading, device.progress.get(bookId)!!.readingStatus)
            assertNull(device.library.book(bookId)!!.finishedAtMillis)

            device.progress.setReadingStatus(bookId, ReadingStatus.Unread)
            val unread = device.progress.get(bookId)!!
            assertEquals(ReadingStatus.Unread, unread.readingStatus)
            assertEquals("", unread.locator)
            assertEquals(0.0, unread.percent)
            assertEquals(
                0,
                device.progress
                    .get(bookId)!!
                    .percent
                    .toInt(),
            )
            val summary = device.library.book(bookId)!!
            assertEquals(ReadingStatus.Unread, summary.readingStatus)
            assertEquals(0.0, summary.progressPercent)
            assertNull(summary.location)
            assertNull(summary.lastReadAtMillis)
            assertNull(summary.finishedAtMillis)
            assertTrue(device.database.outboxDao().get(OutboxKinds.PROGRESS, bookId) != null)

            device.progress.setReadingStatusForWork(bookId, ReadingStatus.Finished)
            assertEquals(ReadingStatus.Finished, device.progress.get(otherId)!!.readingStatus)
            device.close()
        }

    @Test
    fun batchReadingStatusFinishesManyBooksOnceEach(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            val thirdId = "019b6f3e-4444-7000-8000-000000000024"
            server.addBook(FakeBook(id = bookId, title = "One"))
            server.addBook(FakeBook(id = otherId, title = "Two"))
            server.addBook(FakeBook(id = thirdId, title = "Three"))
            val device = createTestDevice(server, clock)
            assertIs<SyncResult.Success>(device.engine.syncNow())

            device.progress.save(bookId, "epubcfi(/6/2)", 30.0, ReadingStatus.Reading)
            device.progress.setReadingStatus(emptyList(), ReadingStatus.Unread)
            assertEquals(ReadingStatus.Reading, device.progress.get(bookId)!!.readingStatus)

            device.progress.setReadingStatus(listOf(bookId, otherId, thirdId, otherId), ReadingStatus.Finished)
            for (id in listOf(bookId, otherId, thirdId)) {
                val state = device.progress.get(id)!!
                assertEquals(ReadingStatus.Finished, state.readingStatus)
                assertEquals(100.0, state.percent)
                assertNotNull(device.library.book(id)!!.finishedAtMillis)
            }
            assertEquals(
                3,
                device.database
                    .outboxDao()
                    .forKind(OutboxKinds.PROGRESS)
                    .size,
            )
            assertIs<SyncResult.Success>(device.engine.syncNow())
            for (id in listOf(bookId, otherId, thirdId)) {
                assertEquals("finished", serverBookStatus(device, id))
            }
            device.close()
        }

    private suspend fun serverBookStatus(
        device: page.nostos.shared.support.TestDevice,
        bookId: String,
    ): String {
        val books = device.api.libraryPage(limit = 200)
        val dto = (books as page.nostos.shared.protocol.LibraryPageResult.Modified).books.first { it.id == bookId }
        return dto.readingStatus
    }
}
