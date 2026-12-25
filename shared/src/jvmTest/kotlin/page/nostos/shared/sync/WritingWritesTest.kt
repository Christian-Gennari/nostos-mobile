package page.nostos.shared.sync

import androidx.room.Room
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import page.nostos.shared.protocol.NostosError
import page.nostos.shared.repository.AnnotationDraft
import page.nostos.shared.repository.LibraryWriteKind
import page.nostos.shared.repository.LibraryWriteResult
import page.nostos.shared.repository.ServerFeatures
import page.nostos.shared.repository.TopicDraft
import page.nostos.shared.repository.WritingRepository
import page.nostos.shared.store.CaptureDatabase
import page.nostos.shared.store.WritingOutboxKinds
import page.nostos.shared.store.configureCaptureDatabase
import page.nostos.shared.support.Cut
import page.nostos.shared.support.CutKind
import page.nostos.shared.support.FakeBook
import page.nostos.shared.support.FakeNostosServer
import page.nostos.shared.support.FakeNote
import page.nostos.shared.support.FakeWriting
import page.nostos.shared.support.MutableClock
import page.nostos.shared.support.createTestDevice
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WritingWritesTest {
    private val bookId = "019b6f3e-4444-7000-8000-000000000051"
    private val noteA = "019b6f3e-4444-7000-8000-000000000061"
    private val noteB = "019b6f3e-4444-7000-8000-000000000062"
    private val writingId = "019b6f3e-4444-7000-8000-000000000071"

    private fun newCaptureDatabase(): CaptureDatabase =
        Room
            .inMemoryDatabaseBuilder<CaptureDatabase>()
            .configureCaptureDatabase()
            .build()

    private inner class Harness(
        val clock: MutableClock = MutableClock(),
        val server: FakeNostosServer = FakeNostosServer(clock),
    ) {
        val captureDb = newCaptureDatabase()
        val device =
            createTestDevice(
                server = server,
                sharedClock = clock,
                captureSourceFor = { annotationId -> captureDb.captureMetaDao().captureSource(annotationId) },
                pendingBookLocalIds = { captureDb.pendingBookDao().localIdsAwaitingServer().toSet() },
            )
        val repository =
            WritingRepository(
                db = device.database,
                captureDb = captureDb,
                clock = clock,
                serverFeatures = device.serverFeatures,
            )
        val sync = CaptureSyncEngine(device.database, captureDb, clock)

        suspend fun connect() {
            assertIs<SyncResult.Success>(device.engine.syncNow())
            assertTrue(device.serverFeatures.supports(ServerFeatures.WRITINGS))
        }

        suspend fun seedBookAndNote(
            noteId: String = noteA,
            content: String = "The soul is immortal.",
        ) {
            server.addBook(FakeBook(id = bookId, title = "Phaedrus", author = "Plato"))
            server.addNote(
                FakeNote(
                    id = noteId,
                    bookId = bookId,
                    content = content,
                    selectedText = "ever in motion is immortal",
                    cfiRange = "epubcfi(/6/12)",
                    sourceAnchorKind = "epub_cfi",
                    sourceAnchorValue = "epubcfi(/6/12)",
                    createdAt = clock.nowMillis(),
                    updatedAt = clock.nowMillis(),
                    anchorVerified = true,
                ),
            )
            connect()
        }

        fun close() {
            captureDb.close()
            device.close()
        }
    }

    @Test
    fun listRefreshCachesTheDocumentAndItsNotesForOfflineReading(): Unit =
        runBlocking {
            val harness = Harness()
            try {
                harness.seedBookAndNote()
                val serverWriting =
                    harness.server.addWriting(
                        FakeWriting(
                            id = writingId,
                            name = "First Draft",
                            content = "<p>Hello <strong>world</strong></p>",
                            updatedAt = harness.clock.nowMillis(),
                        ),
                    )
                harness.server.addKeptNote(writingId, noteA, harness.clock.nowMillis())

                val outcome = harness.sync.syncWritings(harness.device.api)
                assertNull(outcome.error)
                assertTrue(outcome.syncedWritings)
                val listed =
                    harness.repository
                        .observeAll()
                        .first()
                        .single()
                assertEquals("First Draft", listed.name)
                assertNull(listed.content)
                assertFalse(listed.pendingSync)

                assertTrue(harness.sync.refreshWriting(harness.device.api, writingId))
                val cached = assertNotNull(harness.repository.observe(writingId).first())
                assertEquals("<p>Hello <strong>world</strong></p>", cached.content)
                assertEquals(
                    serverWriting.updatedAt,
                    cached.contentUpdatedAt?.let {
                        page.nostos.shared.util.IsoTime
                            .parseOrNull(it)
                    },
                )
                val notes = harness.repository.observeKeptNotes(writingId).first()
                val kept = notes.single()
                assertEquals(noteA, kept.noteId)
                assertEquals("Phaedrus", kept.bookTitle)
                assertEquals("Plato", kept.bookAuthor)
                assertEquals("epubcfi(/6/12)", kept.cfiRange)
                assertFalse(kept.pendingSync)

                // Offline, the cached tree, content and kept notes still read back.
                harness.server.cut = Cut(harness.server.requestCount, CutKind.BeforeRequest)
                assertFalse(harness.sync.refreshWriting(harness.device.api, writingId))
                assertEquals(
                    "<p>Hello <strong>world</strong></p>",
                    harness.repository
                        .observe(writingId)
                        .first()
                        ?.content,
                )
                assertEquals(
                    1,
                    harness.repository
                        .observeKeptNotes(writingId)
                        .first()
                        .size,
                )
                harness.server.cut = Cut(harness.server.requestCount, CutKind.BeforeRequest)
                assertFalse(harness.sync.syncWritings(harness.device.api).syncedWritings)
                assertEquals(
                    "First Draft",
                    harness.repository
                        .observeAll()
                        .first()
                        .single()
                        .name,
                )
            } finally {
                harness.close()
            }
        }

    @Test
    fun createOfflineQueuesOnceAndRetryNeverMakesADuplicate(): Unit =
        runBlocking {
            val harness = Harness()
            try {
                harness.seedBookAndNote()
                harness.server.resetRequestLog()
                harness.server.cut = Cut(0, CutKind.BeforeRequest)
                val created = harness.repository.createDocument("  New Essay  ")
                val id = assertIs<LibraryWriteResult.Queued>(created).id
                assertTrue(id.isNotBlank())
                val local = assertNotNull(harness.repository.observe(id).first())
                assertEquals("New Essay", local.name)
                assertTrue(local.pendingSync)
                assertEquals("", local.content)
                assertNotNull(harness.captureDb.writingOutboxDao().get(WritingOutboxKinds.CREATE, id))
                assertTrue(harness.server.writingsSnapshot().isEmpty())

                // First attempt saves on the server, then the connection cuts before the answer.
                harness.server.resetRequestLog()
                harness.server.cut = Cut(0, CutKind.AfterSave)
                val cutRun = harness.sync.syncWritings(harness.device.api)
                assertFalse(cutRun.syncedWritings)
                assertNotNull(cutRun.error)
                assertEquals(listOf(id), harness.server.writingsSnapshot().map { it.id })
                assertNotNull(harness.captureDb.writingOutboxDao().get(WritingOutboxKinds.CREATE, id))

                // Retrying with the same id answers 200 with the existing writing.
                harness.server.resetRequestLog()
                val retried = harness.sync.syncWritings(harness.device.api)
                assertNull(retried.error)
                assertTrue(retried.syncedWritings)
                assertEquals(1, harness.server.writingsSnapshot().size)
                assertEquals(
                    "New Essay",
                    harness.server
                        .writingsSnapshot()
                        .single()
                        .name,
                )
                assertNull(harness.captureDb.writingOutboxDao().get(WritingOutboxKinds.CREATE, id))
                val synced = assertNotNull(harness.repository.observe(id).first())
                assertFalse(synced.pendingSync)
                val postCreate = harness.server.requestLog.indexOfFirst { it.method == "POST" && it.path == "/mobile/v1/writings" }
                assertTrue(postCreate >= 0)
                assertTrue(
                    harness.server.requestLog[postCreate]
                        .body
                        .decodeToString()
                        .contains("\"id\":\"$id\""),
                )
            } finally {
                harness.close()
            }
        }

    @Test
    fun offlineAttachShowsAtOnceSyncsAndRetriesIdempotently(): Unit =
        runBlocking {
            val harness = Harness()
            try {
                harness.seedBookAndNote()
                harness.server.addWriting(
                    FakeWriting(id = writingId, name = "Essay", content = "<p>Text</p>", updatedAt = harness.clock.nowMillis()),
                )
                assertTrue(harness.sync.syncWritings(harness.device.api).syncedWritings)
                assertTrue(harness.sync.refreshWriting(harness.device.api, writingId))

                // Offline: attach saves the kept note and queues the request.
                harness.server.resetRequestLog()
                harness.server.cut = Cut(0, CutKind.BeforeRequest)
                val attached = harness.repository.attachNote(writingId, noteA)
                assertEquals(LibraryWriteResult.Queued(writingId), attached)
                val pending =
                    harness.repository
                        .observeKeptNotes(writingId)
                        .first()
                        .single()
                assertEquals(noteA, pending.noteId)
                assertTrue(pending.pendingSync)
                assertTrue(harness.server.keptNotesSnapshot(writingId).isEmpty())

                // Answer lost after save: retry is idempotent and clears the outbox.
                harness.server.resetRequestLog()
                harness.server.cut = Cut(0, CutKind.AfterSave)
                val cutRun = harness.sync.syncWritings(harness.device.api)
                assertFalse(cutRun.syncedWritings)
                assertEquals(setOf(noteA), harness.server.keptNotesSnapshot(writingId).keys)
                assertNotNull(
                    harness.captureDb.writingOutboxDao().get(
                        WritingOutboxKinds.ATTACH,
                        WritingRepository.noteEntityId(writingId, noteA),
                    ),
                )

                harness.server.resetRequestLog()
                val retried = harness.sync.syncWritings(harness.device.api)
                assertNull(retried.error)
                assertTrue(retried.syncedWritings)
                assertEquals(setOf(noteA), harness.server.keptNotesSnapshot(writingId).keys)
                assertTrue(
                    harness.captureDb
                        .writingOutboxDao()
                        .all()
                        .isEmpty(),
                )
                val kept =
                    harness.repository
                        .observeKeptNotes(writingId)
                        .first()
                        .single()
                assertFalse(kept.pendingSync)
                assertTrue(
                    harness.repository
                        .observeFailures()
                        .first()
                        .isEmpty(),
                )
            } finally {
                harness.close()
            }
        }

    @Test
    fun aNoteMadeOfflineWaitsForItsOwnSyncBeforeItIsKept(): Unit =
        runBlocking {
            val harness = Harness()
            try {
                harness.seedBookAndNote()
                harness.server.addWriting(
                    FakeWriting(id = writingId, name = "Essay", content = "<p>Text</p>", updatedAt = harness.clock.nowMillis()),
                )
                assertTrue(harness.sync.syncWritings(harness.device.api).syncedWritings)
                val newNote = harness.device.annotations.save(AnnotationDraft(bookId = bookId, content = "Made on the train"))
                assertEquals(LibraryWriteResult.Queued(writingId), harness.repository.attachNote(writingId, newNote))

                // The server does not know the note yet: nothing is sent, refused or lost.
                assertTrue(harness.sync.syncWritings(harness.device.api).syncedWritings)
                assertTrue(harness.server.keptNotesSnapshot(writingId).isEmpty())
                assertTrue(
                    harness.repository
                        .observeFailures()
                        .first()
                        .isEmpty(),
                )
                assertEquals(setOf(newNote), harness.repository.keptNoteIds(writingId))

                assertIs<SyncResult.Success>(harness.device.engine.syncNow())
                assertTrue(harness.sync.syncWritings(harness.device.api).syncedWritings)
                assertEquals(setOf(newNote), harness.server.keptNotesSnapshot(writingId).keys)
            } finally {
                harness.close()
            }
        }

    @Test
    fun offlineDetachRemovesAtOnceAndSyncsIdempotently(): Unit =
        runBlocking {
            val harness = Harness()
            try {
                harness.seedBookAndNote()
                harness.server.addWriting(
                    FakeWriting(id = writingId, name = "Essay", content = "<p>Text</p>", updatedAt = harness.clock.nowMillis()),
                )
                harness.server.addKeptNote(writingId, noteA, harness.clock.nowMillis())
                assertTrue(harness.sync.syncWritings(harness.device.api).syncedWritings)
                assertTrue(harness.sync.refreshWriting(harness.device.api, writingId))
                assertEquals(
                    1,
                    harness.repository
                        .observeKeptNotes(writingId)
                        .first()
                        .size,
                )

                harness.server.resetRequestLog()
                harness.server.cut = Cut(0, CutKind.BeforeRequest)
                val detached = harness.repository.detachNote(writingId, noteA)
                assertEquals(LibraryWriteResult.Queued(writingId), detached)
                assertTrue(
                    harness.repository
                        .observeKeptNotes(writingId)
                        .first()
                        .isEmpty(),
                )
                assertEquals(setOf(noteA), harness.server.keptNotesSnapshot(writingId).keys)
                assertNotNull(
                    harness.captureDb.writingOutboxDao().get(
                        WritingOutboxKinds.DETACH,
                        WritingRepository.noteEntityId(writingId, noteA),
                    ),
                )

                harness.server.resetRequestLog()
                harness.server.cut = Cut(0, CutKind.AfterSave)
                val cutRun = harness.sync.syncWritings(harness.device.api)
                assertFalse(cutRun.syncedWritings)
                assertTrue(harness.server.keptNotesSnapshot(writingId).isEmpty())

                harness.server.resetRequestLog()
                val retried = harness.sync.syncWritings(harness.device.api)
                assertNull(retried.error)
                assertTrue(retried.syncedWritings)
                assertTrue(
                    harness.captureDb
                        .writingOutboxDao()
                        .all()
                        .isEmpty(),
                )
                assertTrue(
                    harness.repository
                        .observeFailures()
                        .first()
                        .isEmpty(),
                )
            } finally {
                harness.close()
            }
        }

    @Test
    fun attachAfterTheDocumentWasDeletedOnTheWebRecords404AndDropsLocalCopy(): Unit =
        runBlocking {
            val harness = Harness()
            try {
                harness.seedBookAndNote()
                harness.seedBookAndNote(noteId = noteB, content = "Second note")
                harness.server.addWriting(
                    FakeWriting(id = writingId, name = "Essay", content = "<p>Text</p>", updatedAt = harness.clock.nowMillis()),
                )
                assertTrue(harness.sync.syncWritings(harness.device.api).syncedWritings)
                assertTrue(harness.sync.refreshWriting(harness.device.api, writingId))

                assertTrue(harness.server.removeWriting(writingId))
                assertTrue(harness.repository.detachNote(writingId, noteA) is LibraryWriteResult.Invalid)
                assertIs<LibraryWriteResult.Queued>(harness.repository.attachNote(writingId, noteB))
                val outcome = harness.sync.syncWritings(harness.device.api)
                assertNull(outcome.error)
                assertTrue(outcome.syncedWritings)

                assertNull(harness.repository.observe(writingId).first())
                assertTrue(
                    harness.repository
                        .observeKeptNotes(writingId)
                        .first()
                        .isEmpty(),
                )
                assertTrue(
                    harness.captureDb
                        .writingOutboxDao()
                        .all()
                        .isEmpty(),
                )
                val failure =
                    harness.repository
                        .observeFailuresFor(writingId)
                        .first()
                        .single()
                assertEquals(LibraryWriteKind.Writing, failure.kind)
                assertEquals(404, failure.status)
                assertEquals("writing not found", failure.message)
                assertEquals(WritingRepository.noteEntityId(writingId, noteB), failure.entityId)

                harness.repository.clearFailuresFor(writingId)
                assertTrue(
                    harness.repository
                        .observeFailures()
                        .first()
                        .isEmpty(),
                )
            } finally {
                harness.close()
            }
        }

    @Test
    fun refresh404AfterDeletionOnTheWebRemovesTheCachedDocumentAndRecordsFailure(): Unit =
        runBlocking {
            val harness = Harness()
            try {
                harness.seedBookAndNote()
                harness.server.addWriting(
                    FakeWriting(id = writingId, name = "Essay", content = "<p>Text</p>", updatedAt = harness.clock.nowMillis()),
                )
                assertTrue(harness.sync.syncWritings(harness.device.api).syncedWritings)
                assertTrue(harness.sync.refreshWriting(harness.device.api, writingId))
                assertTrue(harness.server.removeWriting(writingId))

                assertTrue(harness.sync.refreshWriting(harness.device.api, writingId))
                assertNull(harness.repository.observe(writingId).first())
                assertTrue(
                    harness.repository
                        .observeAll()
                        .first()
                        .isEmpty(),
                )
                val failure =
                    harness.repository
                        .observeFailuresFor(writingId)
                        .first()
                        .single()
                assertEquals(404, failure.status)
                assertEquals("writing not found", failure.message)
                assertEquals(writingId, failure.entityId)
            } finally {
                harness.close()
            }
        }

    @Test
    fun writesAndSyncAreRefusedWithoutTheWritingsFeature(): Unit =
        runBlocking {
            val harness = Harness()
            try {
                harness.server.capabilitiesFeatures =
                    listOf("pairing", "topics", "annotations", "progress", "files", "library", "collections")
                harness.server.addBook(FakeBook(id = bookId, title = "Phaedrus", author = "Plato"))
                harness.server.addNote(FakeNote(id = noteA, bookId = bookId, content = "A note"))
                assertIs<SyncResult.Success>(harness.device.engine.syncNow())
                assertFalse(harness.device.serverFeatures.supports(ServerFeatures.WRITINGS))

                assertEquals(
                    LibraryWriteResult.Unsupported(ServerFeatures.WRITINGS),
                    harness.repository.createDocument("Nope"),
                )
                assertEquals(
                    LibraryWriteResult.Unsupported(ServerFeatures.WRITINGS),
                    harness.repository.attachNote(writingId, noteA),
                )
                assertEquals(
                    LibraryWriteResult.Unsupported(ServerFeatures.WRITINGS),
                    harness.repository.detachNote(writingId, noteA),
                )
                assertTrue(
                    harness.repository
                        .observeAll()
                        .first()
                        .isEmpty(),
                )
                assertTrue(
                    harness.captureDb
                        .writingOutboxDao()
                        .all()
                        .isEmpty(),
                )

                harness.server.resetRequestLog()
                val outcome = harness.sync.syncWritings(harness.device.api)
                assertNull(outcome.error)
                assertTrue(outcome.syncedWritings)
                assertTrue(harness.server.requestLog.none { it.path.startsWith("/mobile/v1/writings") })
            } finally {
                harness.close()
            }
        }

    @Test
    fun topicUsageCountsDocumentsCitingANoteWithTheTopicOrNamingIt(): Unit =
        runBlocking {
            val harness = Harness()
            try {
                harness.seedBookAndNote()
                harness.seedBookAndNote(noteId = noteB, content = "A note naming [[Optimism]] in words")
                val topicId = harness.device.topics.save(TopicDraft(name = "Optimism"))
                // Local note A gets the topic link; a third note has no topic.
                harness.device.annotations.save(
                    AnnotationDraft(
                        id = noteA,
                        bookId = bookId,
                        content = "Linked to the topic",
                        topicIds = listOf(topicId),
                    ),
                )
                harness.clock.advance(1_000)
                val older = "019b6f3e-4444-7000-8000-000000000081"
                val newer = "019b6f3e-4444-7000-8000-000000000082"
                val unrelated = "019b6f3e-4444-7000-8000-000000000083"
                harness.server.addWriting(
                    FakeWriting(
                        id = older,
                        name = "Older Essay",
                        content = "Claim [(Plato, 370 BC)](nostos:cite/$bookId?p=4&as=quote&src=$noteB).",
                        updatedAt = harness.clock.nowMillis(),
                    ),
                )
                harness.clock.advance(1_000)
                harness.server.addWriting(
                    FakeWriting(
                        id = unrelated,
                        name = "Unrelated",
                        content = "Cites a note without the topic [(Plato)](nostos:cite/$bookId?src=019b6f3e-4444-7000-8000-0000000000ff).",
                        updatedAt = harness.clock.nowMillis(),
                    ),
                )
                harness.clock.advance(1_000)
                harness.server.addWriting(
                    FakeWriting(
                        id = newer,
                        name = "Newer Essay",
                        content =
                            "<p>Linked [(Plato)](nostos:cite/$bookId?p=12&amp;as=quote&amp;src=$noteA) " +
                                "and bib [(Plato)](nostos:cite/$bookId?as=bib&amp;src=$noteB).</p>",
                        updatedAt = harness.clock.nowMillis(),
                    ),
                )
                assertTrue(harness.sync.syncWritings(harness.device.api).syncedWritings)
                for (id in listOf(older, newer, unrelated)) {
                    assertTrue(harness.sync.refreshWriting(harness.device.api, id))
                }
                val usage = harness.repository.observeTopicUsage(topicId).first()
                assertEquals(listOf(newer, older), usage.map { it.id })
                assertTrue(usage.all { it.name.isNotBlank() })
            } finally {
                harness.close()
            }
        }
}
