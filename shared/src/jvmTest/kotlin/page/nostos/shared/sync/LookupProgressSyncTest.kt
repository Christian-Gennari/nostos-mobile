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
}
