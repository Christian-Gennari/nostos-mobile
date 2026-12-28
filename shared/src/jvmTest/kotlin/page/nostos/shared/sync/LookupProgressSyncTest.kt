package page.nostos.shared.sync

import kotlinx.coroutines.runBlocking
import page.nostos.shared.lookup.LookupEffect
import page.nostos.shared.lookup.LookupIntent
import page.nostos.shared.lookup.LookupMedia
import page.nostos.shared.lookup.LookupOpenRequest
import page.nostos.shared.lookup.LookupPageTurn
import page.nostos.shared.lookup.LookupPlace
import page.nostos.shared.lookup.LookupSession
import page.nostos.shared.protocol.NostosJson
import page.nostos.shared.protocol.ProgressSyncRequest
import page.nostos.shared.repository.ReadingStatus
import page.nostos.shared.store.OutboxKinds
import page.nostos.shared.support.FakeBook
import page.nostos.shared.support.FakeNostosServer
import page.nostos.shared.support.MutableClock
import page.nostos.shared.support.createTestDevice
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LookupProgressSyncTest {
    private val bookId = "019b6f3e-4444-7000-8000-000000000841"

    @Test
    fun ordinarySaveAndSaveAudioPreserveFinishedStatusAndFinishedDate(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            server.addBook(FakeBook(id = bookId, title = "Finished Book"))
            val device = createTestDevice(server, clock)
            assertIs<SyncResult.Success>(device.engine.syncNow())

            device.progress.save(bookId, "phone:90", 90.0, ReadingStatus.Finished)
            val finishedAt = assertNotNull(device.library.book(bookId)!!.finishedAtMillis)
            assertIs<SyncResult.Success>(device.engine.syncNow())

            clock.advance(10_000)
            device.progress.save(bookId, "phone:95", 95.0)
            var progress = device.database.progressDao().get(bookId)!!
            assertEquals(ReadingStatus.Finished.wire, progress.readingStatus)
            assertFalse(progress.reopenPending)
            val afterSave = device.library.book(bookId)!!
            assertEquals(ReadingStatus.Finished, afterSave.readingStatus)
            assertEquals(finishedAt, afterSave.finishedAtMillis)

            clock.advance(10_000)
            device.progress.saveAudio(bookId, positionSeconds = 12.0, durationSeconds = 100.0)
            progress = device.database.progressDao().get(bookId)!!
            assertEquals(ReadingStatus.Finished.wire, progress.readingStatus)
            val afterAudio = device.library.book(bookId)!!
            assertEquals(ReadingStatus.Finished, afterAudio.readingStatus)
            assertEquals(finishedAt, afterAudio.finishedAtMillis)
            device.close()
        }

    @Test
    fun readAgainReopenSetsPendingSendsReopenTrueAndClearsAfterSync(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            server.addBook(FakeBook(id = bookId, title = "Reopen Book"))
            val device = createTestDevice(server, clock)
            assertIs<SyncResult.Success>(device.engine.syncNow())
            device.progress.save(bookId, "phone:99", 99.0, ReadingStatus.Finished)
            assertIs<SyncResult.Success>(device.engine.syncNow())
            assertNotNull(device.library.book(bookId)!!.finishedAtMillis)

            clock.advance(10_000)
            device.progress.reopen(
                bookId = bookId,
                locator = "phone:1",
                percent = 1.0,
            )
            val local = device.database.progressDao().get(bookId)!!
            assertEquals(ReadingStatus.Reading.wire, local.readingStatus)
            assertTrue(local.reopenPending)
            assertNull(device.library.book(bookId)!!.finishedAtMillis)
            assertEquals(ReadingStatus.Reading, device.library.book(bookId)!!.readingStatus)
            assertNotNull(device.database.outboxDao().get(OutboxKinds.PROGRESS, bookId))

            server.resetRequestLog()
            assertIs<SyncResult.Success>(device.engine.syncNow())
            val progressRequest =
                NostosJson.decodeFromString(
                    ProgressSyncRequest.serializer(),
                    server.requestLog
                        .single { it.path == "/mobile/v1/progress/sync" }
                        .body
                        .decodeToString(),
                )
            val entry = assertNotNull(progressRequest.entries?.singleOrNull { it.bookId == bookId })
            assertEquals(true, entry.reopen)
            assertEquals("reading", entry.readingStatus)
            assertEquals("phone:1", entry.locator)
            assertEquals(1.0, entry.percent)

            val afterSync = device.database.progressDao().get(bookId)!!
            assertFalse(afterSync.reopenPending, "server confirmation clears reopenPending")
            assertFalse(afterSync.readingStatus == ReadingStatus.Finished.wire)
            assertNull(server.progressOf(bookId)?.finishedAt)
            assertEquals(1, server.progressOf(bookId)?.percent)
            device.close()
        }

    @Test
    fun restoreProgressRestoresStatusFinishedDateAndReopenFlagExplicitly(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            server.addBook(FakeBook(id = bookId, title = "Restore Book"))
            val device = createTestDevice(server, clock)
            assertIs<SyncResult.Success>(device.engine.syncNow())
            device.progress.save(bookId, "phone:99", 99.0, ReadingStatus.Finished)
            assertIs<SyncResult.Success>(device.engine.syncNow())
            val finishedAt = assertNotNull(device.library.book(bookId)!!.finishedAtMillis)

            // Undo restores Reading without saveLocked forcing Finished back on.
            device.progress.restoreProgress(
                bookId = bookId,
                locator = "phone:40",
                percent = 40.0,
                readingStatus = ReadingStatus.Reading,
                finishedAtMillis = null,
                reopenPending = true,
            )
            val restored = assertNotNull(device.progress.get(bookId))
            assertEquals(ReadingStatus.Reading, restored.readingStatus)
            assertEquals("phone:40", restored.locator)
            assertEquals(40.0, restored.percent)
            assertTrue(restored.reopenPending)
            val book = device.library.book(bookId)!!
            assertEquals(ReadingStatus.Reading, book.readingStatus)
            assertNull(book.finishedAtMillis)
            assertNotNull(device.database.outboxDao().get(OutboxKinds.PROGRESS, bookId))

            // An explicit finished date is restored verbatim too.
            device.progress.restoreProgress(
                bookId = bookId,
                locator = "phone:99",
                percent = 100.0,
                readingStatus = ReadingStatus.Finished,
                finishedAtMillis = finishedAt,
                reopenPending = false,
            )
            assertEquals(finishedAt, device.library.book(bookId)!!.finishedAtMillis)
            assertEquals(ReadingStatus.Finished, device.library.book(bookId)!!.readingStatus)

            // NotStarted undo clears the place and returns to Unread.
            device.progress.restoreProgress(
                bookId = bookId,
                locator = "",
                percent = 0.0,
                readingStatus = ReadingStatus.Unread,
                finishedAtMillis = null,
                reopenPending = false,
            )
            val unread = assertNotNull(device.progress.get(bookId))
            assertEquals(ReadingStatus.Unread, unread.readingStatus)
            assertEquals("", unread.locator)
            assertEquals(0.0, unread.percent)
            assertFalse(unread.reopenPending)
            assertEquals(ReadingStatus.Unread, device.library.book(bookId)!!.readingStatus)
            device.close()
        }

    @Test
    fun readAgainClearsFinishedSiblingEditionsOfTheWork(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            val siblingId = "019b6f3e-4444-7000-8000-000000000842"
            server.addBook(FakeBook(id = bookId, workId = "work-1", title = "Ebook"))
            server.addBook(FakeBook(id = siblingId, workId = "work-1", type = "audiobook", title = "Audiobook"))
            val device = createTestDevice(server, clock)
            assertIs<SyncResult.Success>(device.engine.syncNow())
            device.progress.save(bookId, "phone:99", 99.0, ReadingStatus.Finished)
            device.progress.saveAudio(siblingId, positionSeconds = 100.0, durationSeconds = 100.0, readingStatus = ReadingStatus.Finished)
            assertIs<SyncResult.Success>(device.engine.syncNow())
            val siblingFinishedAt = assertNotNull(device.library.book(siblingId)!!.finishedAtMillis)

            device.progress.reopen(
                bookId = bookId,
                locator = "phone:1",
                percent = 1.0,
            )
            val reopened = assertNotNull(device.progress.get(bookId))
            assertEquals(ReadingStatus.Reading, reopened.readingStatus)
            assertTrue(reopened.reopenPending)
            assertNull(device.library.book(bookId)!!.finishedAtMillis)

            val siblingProgress = assertNotNull(device.progress.get(siblingId))
            assertEquals(ReadingStatus.Reading, siblingProgress.readingStatus)
            assertTrue(siblingProgress.reopenPending, "the sibling reopen is queued for sync")
            val sibling = device.library.book(siblingId)!!
            assertEquals(ReadingStatus.Reading, sibling.readingStatus)
            assertNull(sibling.finishedAtMillis)
            assertNotNull(siblingFinishedAt)
            assertTrue(
                device.library.editions(bookId).none { it.readingStatus == ReadingStatus.Finished },
                "a reopened work has no finished sibling for the next lookup open",
            )
            assertNotNull(device.database.outboxDao().get(OutboxKinds.PROGRESS, siblingId))

            // The next sync clears both reopen flags after the server confirms.
            assertIs<SyncResult.Success>(device.engine.syncNow())
            assertFalse(assertNotNull(device.progress.get(bookId)).reopenPending)
            assertFalse(assertNotNull(device.progress.get(siblingId)).reopenPending)
            device.close()
        }

    @Test
    fun offlineLookupCreatesNoProgressOutboxEntriesAndPushesNoProgressEntries(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            server.addBook(FakeBook(id = bookId, title = "Lookup Book"))
            val device = createTestDevice(server, clock)
            assertIs<SyncResult.Success>(device.engine.syncNow())

            device.progress.save(bookId, "phone:30", 30.0, ReadingStatus.Reading)
            assertIs<SyncResult.Success>(device.engine.syncNow())
            val saved = device.progress.get(bookId)!!
            assertEquals(
                0,
                device.database
                    .outboxDao()
                    .forKind(OutboxKinds.PROGRESS)
                    .size,
            )

            // A lookup session gates every caller save while active.
            val session = LookupSession()
            session.open(
                LookupOpenRequest(
                    media = LookupMedia.Epub,
                    intent = LookupIntent.Lookup,
                    savedPlace = LookupPlace(saved.locator, saved.percent),
                ),
            )
            val lookedUp = listOf("phone:70" to 70.0, "phone:90" to 90.0)
            for ((locator, percent) in lookedUp) {
                session.onPageTurn(LookupPageTurn.Next, LookupPlace(locator, percent))
                if (session.canSaveProgress()) {
                    device.progress.save(bookId, locator, percent)
                }
            }
            assertEquals(
                0,
                device.database
                    .outboxDao()
                    .forKind(OutboxKinds.PROGRESS)
                    .size,
                "lookup never queues a PROGRESS outbox row",
            )
            val closed = assertIs<LookupEffect.Closed>(session.goBack())
            assertEquals(saved.locator, closed.restore?.locator)

            server.resetRequestLog()
            assertIs<SyncResult.Success>(device.engine.syncNow())
            val progressRequest =
                NostosJson.decodeFromString(
                    ProgressSyncRequest.serializer(),
                    server.requestLog
                        .single { it.path == "/mobile/v1/progress/sync" }
                        .body
                        .decodeToString(),
                )
            assertNull(progressRequest.entries, "offline lookup pushes zero progress entries")
            assertEquals(saved.locator, device.progress.get(bookId)!!.locator)
            assertEquals(30, server.progressOf(bookId)?.percent)
            device.close()
        }

    @Test
    fun restoreProgressRestoresAudioPositionSeconds(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            val audioBookId = "019b6f3e-4444-7000-8000-000000000501"
            server.addBook(FakeBook(id = audioBookId, title = "Meditations Audio"))
            val device = createTestDevice(server, clock)
            assertIs<SyncResult.Success>(device.engine.syncNow())

            device.progress.saveAudio(audioBookId, positionSeconds = 120.0, durationSeconds = 1000.0)
            clock.advance(10_000)
            device.progress.saveAudio(audioBookId, positionSeconds = 600.0, durationSeconds = 1000.0)
            assertEquals(600.0, device.progress.get(audioBookId)!!.positionSeconds!!, 0.001)

            // Restoring without explicit seconds still parses audio:120 instead of keeping 600.
            clock.advance(10_000)
            device.progress.restoreProgress(
                bookId = audioBookId,
                locator = "audio:120",
                percent = 12.0,
                readingStatus = ReadingStatus.Reading,
            )
            assertEquals(120.0, device.progress.get(audioBookId)!!.positionSeconds!!, 0.001)

            // Explicit positionSeconds also overrides a newer committed playhead.
            clock.advance(10_000)
            device.progress.saveAudio(audioBookId, positionSeconds = 750.0, durationSeconds = 1000.0)
            clock.advance(10_000)
            device.progress.restoreProgress(
                bookId = audioBookId,
                locator = "audio:125",
                percent = 12.5,
                readingStatus = ReadingStatus.Reading,
                positionSeconds = 125.5,
            )
            assertEquals(125.5, device.progress.get(audioBookId)!!.positionSeconds!!, 0.001)
            device.close()
        }
}
