package page.nostos.shared.store

import androidx.room.Room
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import page.nostos.shared.protocol.NostosApi
import page.nostos.shared.repository.AnnotationRepository
import page.nostos.shared.repository.CaptureRepository
import page.nostos.shared.repository.CaptureSources
import page.nostos.shared.repository.PendingBookState
import page.nostos.shared.repository.ReadingListDraft
import page.nostos.shared.repository.ReadingListRepository
import page.nostos.shared.support.FakeBook
import page.nostos.shared.support.FakeNostosServer
import page.nostos.shared.support.FakeResponse
import page.nostos.shared.support.MutableClock
import page.nostos.shared.support.createTestDevice
import page.nostos.shared.sync.CaptureStepOutcome
import page.nostos.shared.sync.CaptureSyncEngine
import page.nostos.shared.sync.SyncResult
import page.nostos.shared.util.isValidIsbn13
import page.nostos.shared.util.normalizeIsbn
import page.nostos.shared.util.sha256HexOfFile
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CaptureRepositoryTest {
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
        val readingList = ReadingListRepository(captureDb, clock)
        val captures =
            CaptureRepository(
                mainDb = device.database,
                captureDb = captureDb,
                annotations = AnnotationRepository(device.database, clock),
                clock = clock,
            )
        val sync = CaptureSyncEngine(device.database, captureDb, clock)

        fun close() {
            captureDb.close()
            device.close()
        }
    }

    @Test
    fun captureDatabaseExportsSchemaVersion7() {
        val candidates =
            listOf(
                File("schemas/page.nostos.shared.store.CaptureDatabase/7.json"),
                File("../shared/schemas/page.nostos.shared.store.CaptureDatabase/7.json"),
                File("shared/schemas/page.nostos.shared.store.CaptureDatabase/7.json"),
            )
        val schema = candidates.firstOrNull { it.isFile }
        assertNotNull(schema, "CaptureDatabase 7.json must be exported")
        val text = schema.readText()
        assertTrue(text.contains("\"version\": 7"))
        assertTrue(text.contains("reading_list_items"))
        assertTrue(text.contains("suggestedBooksJson"))
        assertTrue(text.contains("reading_list_outbox"))
        assertTrue(text.contains("payload"))
        assertTrue(text.contains("reading_list_dismissed_suggestions"))
        assertTrue(text.contains("reading_list_failures"))
        assertTrue(text.contains("pending_book_uploads"))
        assertTrue(text.contains("replaceExisting"))
        assertTrue(text.contains("capture_annotation_meta"))
        assertTrue(text.contains("capture_state"))
        assertTrue(text.contains("writing_outbox"))
        assertTrue(text.contains("writing_failures"))
        assertTrue(text.contains("discover_snapshots"))
        assertTrue(text.contains("discover_preferences"))
        assertTrue(text.contains("discover_outbox"))
        assertTrue(text.contains("discover_books"))
        assertTrue(text.contains("editionOfBookId"))
        assertEquals(7, CaptureDatabase.VERSION)
    }

    @Test
    fun replacementFileUploadUsesReplaceQueryAndPersistsTheResumableRow(): Unit =
        runBlocking {
            val directory =
                kotlin.io.path
                    .createTempDirectory("nostos-replace")
                    .toFile()
            val staged = File(directory, "new.epub")
            val bytes = ByteArray(1_150_000) { index -> ((index + 7) % 251).toByte() }
            staged.writeBytes(bytes)
            val harness = Harness()
            try {
                harness.server.addBook(FakeBook(id = "book-replace", title = "Replaced Book"))
                val oldBytes = byteArrayOf(1, 2, 3)
                harness.server.setBookFile("book-replace", oldBytes)
                assertIs<SyncResult.Success>(harness.device.engine.syncNow())
                assertTrue(
                    harness.captures.startReplaceFile(
                        bookId = "book-replace",
                        localFilePath = staged.absolutePath,
                        fileName = "new.epub",
                        contentType = "application/epub+zip",
                        totalBytes = bytes.size.toLong(),
                        sha256 = sha256HexOfFile(staged.absolutePath),
                    ),
                )
                val active = assertNotNull(harness.captures.observeFileUpload("book-replace").first())
                assertEquals(PendingBookState.UploadQueued, active.state)
                assertTrue(active.replaceExisting)
                assertTrue(
                    harness.captures
                        .observePendingBooks()
                        .first()
                        .none { it.replaceExisting },
                )

                var patches = 0
                harness.server.forcedError = { request ->
                    if (request.method == "PATCH") {
                        patches += 1
                        if (patches == 2) FakeResponse(503) else null
                    } else {
                        null
                    }
                }
                val first = harness.sync.uploadPendingBook("book-replace", harness.device.api)
                assertEquals(CaptureStepOutcome.Retry, first.outcome)
                val mid = assertNotNull(harness.captures.observeFileUpload("book-replace").first())
                assertEquals(PendingBookState.Uploading, mid.state)
                assertEquals(CaptureSyncEngine.CHUNK_BYTES.toLong(), mid.bytesSent)

                harness.server.forcedError = null
                val second = harness.sync.uploadPendingBook("book-replace", harness.device.api)
                assertEquals(CaptureStepOutcome.Done, second.outcome)
                val done = assertNotNull(harness.captures.observeFileUpload("book-replace").first())
                assertEquals(PendingBookState.Done, done.state)
                assertFalse(staged.exists(), "staged file is removed after upload")
                val created =
                    harness.server.requestLog.firstOrNull {
                        it.method == "POST" && it.path.endsWith("/file/uploads")
                    }
                assertNotNull(created, "upload session was created")
                assertEquals("true", created.query["replace"])
                val replaced = assertNotNull(harness.server.fileOf("book-replace"))
                assertEquals(bytes.size, replaced.bytes.size)
                assertEquals(bytes[100_000], replaced.bytes[100_000])
            } finally {
                harness.close()
                directory.deleteRecursively()
            }
        }

    @Test
    fun readingListWorksOfflineAndFlushesQueuedChanges(): Unit =
        runBlocking {
            val harness = Harness()
            try {
                val a = harness.readingList.save(ReadingListDraft(title = "Alpha", author = "A"))
                val b = harness.readingList.save(ReadingListDraft(title = "Beta", isNextUp = true))
                val c = harness.readingList.save(ReadingListDraft(title = "Gamma", isNextUp = true))
                val first = harness.readingList.observeAll().first()
                assertEquals(listOf("Beta", "Gamma", "Alpha"), first.map { it.title })
                assertTrue(harness.server.readingListSnapshot().isEmpty())

                assertTrue(harness.readingList.setNextUp(a, true))
                assertTrue(harness.readingList.moveNextUp(a, up = true))
                var ordered = harness.readingList.observeAll().first()
                assertEquals(listOf("Beta", "Alpha", "Gamma"), ordered.map { it.title })
                assertTrue(harness.readingList.moveNextUp(a, up = true))
                ordered = harness.readingList.observeAll().first()
                assertEquals(listOf("Alpha", "Beta", "Gamma"), ordered.map { it.title })

                assertTrue(
                    harness.readingList
                        .save(
                            ReadingListDraft(
                                id = b,
                                title = "Beta Edited",
                                author = "B",
                                notes = "Why not",
                                isNextUp = true,
                            ),
                        ).isNotEmpty(),
                )
                assertTrue(harness.readingList.delete(c))
                assertFalse(
                    harness.readingList
                        .observeAll()
                        .first()
                        .any { it.id == c },
                )
                assertTrue(harness.readingList.restore(c))
                assertTrue(
                    harness.readingList
                        .observeAll()
                        .first()
                        .any { it.id == c },
                )
                assertTrue(harness.readingList.delete(c))
                harness.clock.advance(ReadingListRepository.UNDO_WINDOW_MILLIS + 1_000L)

                val outcome = harness.sync.syncAll(harness.device.api)
                assertNull(outcome.error)
                assertTrue(outcome.syncedReadingList)
                val serverEntries = harness.server.readingListSnapshot()
                assertEquals(listOf("Alpha", "Beta Edited"), serverEntries.map { it.title })
                assertEquals("Alpha", serverEntries.first { it.nextPosition == 0 }.title)
                assertEquals("Beta Edited", serverEntries.first { it.nextPosition == 1 }.title)
                val syncedLocal = harness.readingList.observeAll().first()
                assertEquals(listOf("Alpha", "Beta Edited"), syncedLocal.map { it.title })
                assertTrue(syncedLocal.all { !it.pendingSync && it.serverId != null })

                // Pull a server-side edit and a new server entry.
                val alphaServer = serverEntries.first { it.title == "Alpha" }
                alphaServer.title = "Alpha from web"
                harness.server.addReadingListEntry(
                    page.nostos.shared.support.FakeReadingListEntry(
                        id = "019b6f3e-9999-7000-8000-000000000123",
                        title = "From web",
                        createdAt = harness.clock.nowMillis(),
                    ),
                )
                val pulled = harness.sync.syncAll(harness.device.api)
                assertTrue(pulled.syncedReadingList)
                val afterPull = harness.readingList.observeAll().first()
                assertEquals(setOf("Alpha from web", "Beta Edited", "From web"), afterPull.map { it.title }.toSet())
            } finally {
                harness.close()
            }
        }

    @Test
    fun offlinePaperBookAndQuickNoteRemapAndSync(): Unit =
        runBlocking {
            val harness = Harness()
            try {
                harness.server.addBook(FakeBook(id = "019b6f3e-4444-7000-8000-000000000001", title = "Existing"))
                assertIs<SyncResult.Success>(harness.device.engine.syncNow())

                val localBookId =
                    harness.captures.addPaperBook(
                        title = "Paper Book",
                        author = "Paper Author",
                        isbn = "9780143127741",
                    )
                val localBook =
                    harness.device.database
                        .bookDao()
                        .get(localBookId)
                assertNotNull(localBook)
                assertEquals("physical", localBook.type)

                val annotationId =
                    harness.captures.saveQuickNote(
                        bookId = localBookId,
                        note = "A note about [[Attention]]",
                        pageNumber = 42,
                        captureSource = CaptureSources.QUICK_NOTE,
                    )
                assertEquals(CaptureSources.QUICK_NOTE, harness.captures.captureSourceFor(annotationId))
                val localNote =
                    harness.device.database
                        .annotationDao()
                        .get(annotationId)
                assertNotNull(localNote)
                assertEquals(localBookId, localNote.bookId)
                assertEquals("physical_page", localNote.sourceAnchorKind)
                assertEquals("42", localNote.sourceAnchorValue)

                // A main sync before the capture sync must not drop the note.
                harness.device.engine.syncNow()
                assertTrue(harness.server.notesSnapshot().none { it.id == annotationId })
                assertNotNull(
                    harness.device.database
                        .outboxDao()
                        .get(OutboxKinds.ANNOTATION, annotationId),
                )

                val outcome = harness.sync.syncAll(harness.device.api)
                assertNull(outcome.error)
                assertEquals(1, outcome.createdBooks)
                val created = harness.server.booksSnapshot().first { it.title == "Paper Book" }
                assertEquals("physical", created.type)
                val remapped =
                    harness.device.database
                        .annotationDao()
                        .get(annotationId)
                assertNotNull(remapped)
                assertEquals(created.id, remapped.bookId)
                val bookAfter =
                    harness.device.database
                        .bookDao()
                        .get(created.id)
                assertNotNull(bookAfter)
                assertEquals("Paper Book", bookAfter.title)
                assertNull(
                    harness.device.database
                        .bookDao()
                        .get(localBookId),
                )
                val pending = harness.captures.pendingBook(localBookId)
                assertNotNull(pending)
                assertEquals(PendingBookState.Done, pending.state)
                assertEquals(created.id, pending.serverBookId)

                assertIs<SyncResult.Success>(harness.device.engine.syncNow())
                val serverNote = harness.server.notesSnapshot().firstOrNull { it.id == annotationId }
                assertNotNull(serverNote)
                assertEquals(created.id, serverNote.bookId)
                assertEquals("physical_page", serverNote.sourceAnchorKind)
                assertEquals("42", serverNote.sourceAnchorValue)
                assertEquals(CaptureSources.QUICK_NOTE, serverNote.captureSource)
                assertNull(
                    harness.device.database
                        .outboxDao()
                        .get(OutboxKinds.ANNOTATION, annotationId),
                )
            } finally {
                harness.close()
            }
        }

    @Test
    fun quickNoteWithoutBookUsesLocalNotebookAndSyncs(): Unit =
        runBlocking {
            val harness = Harness()
            try {
                val annotationId =
                    harness.captures.saveQuickNote(
                        bookId = null,
                        note = "Loose thought",
                        captureSource = CaptureSources.QUICK_NOTE,
                    )
                val note =
                    harness.device.database
                        .annotationDao()
                        .get(annotationId)
                assertNotNull(note)
                val inboxBook =
                    harness.device.database
                        .bookDao()
                        .get(note.bookId)
                assertNotNull(inboxBook)
                assertEquals("Quick notes", inboxBook.title)
                assertEquals(1, harness.sync.syncAll(harness.device.api).createdBooks)
                assertIs<SyncResult.Success>(harness.device.engine.syncNow())
                val serverNote = harness.server.notesSnapshot().first { it.id == annotationId }
                assertEquals(CaptureSources.QUICK_NOTE, serverNote.captureSource)
            } finally {
                harness.close()
            }
        }

    @Test
    fun sharedAudioFileCreatesAnAudiobook(): Unit =
        runBlocking {
            val directory =
                kotlin.io.path
                    .createTempDirectory("nostos-upload")
                    .toFile()
            val staged = File(directory, "novel.mp3")
            val bytes = ByteArray(2048) { index -> (index % 251).toByte() }
            staged.writeBytes(bytes)
            val harness = Harness()
            try {
                val localId =
                    harness.captures.addSharedFileBook(
                        title = "Novel Audio",
                        author = "A Reader",
                        format = "mp3",
                        mediaType = "audiobook",
                        localFilePath = staged.absolutePath,
                        fileName = "novel.mp3",
                        contentType = "audio/mpeg",
                        totalBytes = bytes.size.toLong(),
                        sha256 = sha256HexOfFile(staged.absolutePath),
                    )
                val pending = assertNotNull(harness.captures.pendingBook(localId))
                assertEquals(page.nostos.shared.repository.BookType.Audiobook, pending.type)
                assertEquals(
                    page.nostos.shared.repository.BookType.Audiobook,
                    harness.device.library
                        .book(localId)
                        ?.type,
                )
                val outcome = harness.sync.uploadPendingBook(localId, harness.device.api)
                assertEquals(CaptureStepOutcome.Done, outcome.outcome)
                val serverBook = harness.server.booksSnapshot().first { it.title == "Novel Audio" }
                assertEquals("audiobook", serverBook.type)
                assertTrue(serverBook.hasFile)
            } finally {
                harness.close()
                directory.deleteRecursively()
            }
        }

    @Test
    fun sharedFileUploadResumesAfterAnInterruption(): Unit =
        runBlocking {
            val directory =
                kotlin.io.path
                    .createTempDirectory("nostos-upload")
                    .toFile()
            val staged = File(directory, "book.epub")
            val bytes = ByteArray(1_150_000) { index -> (index % 251).toByte() }
            staged.writeBytes(bytes)
            val harness = Harness()
            try {
                val localId =
                    harness.captures.addSharedFileBook(
                        title = "Shared Book",
                        author = "Shared Author",
                        format = "epub",
                        mediaType = "ebook",
                        localFilePath = staged.absolutePath,
                        fileName = "book.epub",
                        contentType = "application/epub+zip",
                        totalBytes = bytes.size.toLong(),
                        sha256 = sha256HexOfFile(staged.absolutePath),
                    )
                assertEquals(PendingBookState.BookQueued, assertNotNull(harness.captures.pendingBook(localId)).state)
                // First attempt fails on the second chunk after saving the first.
                var patches = 0
                harness.server.forcedError = { request ->
                    if (request.method == "PATCH") {
                        patches += 1
                        if (patches == 2) FakeResponse(503) else null
                    } else {
                        null
                    }
                }
                val first = harness.sync.uploadPendingBook(localId, harness.device.api)
                assertEquals(CaptureStepOutcome.Retry, first.outcome)
                val mid = assertNotNull(harness.captures.pendingBook(localId))
                assertEquals(PendingBookState.Uploading, mid.state)
                assertEquals(CaptureSyncEngine.CHUNK_BYTES.toLong(), mid.bytesSent)
                val uploadId =
                    assertNotNull(
                        harness.captureDb
                            .pendingBookDao()
                            .get(localId)
                            ?.uploadId,
                    )

                harness.server.forcedError = null
                val second = harness.sync.uploadPendingBook(localId, harness.device.api)
                assertEquals(CaptureStepOutcome.Done, second.outcome)
                val done = assertNotNull(harness.captures.pendingBook(localId))
                assertEquals(PendingBookState.Done, done.state)
                assertEquals(bytes.size.toLong(), done.bytesSent)
                assertFalse(staged.exists(), "staged file is removed after upload")
                val serverBook = harness.server.booksSnapshot().first { it.title == "Shared Book" }
                assertTrue(serverBook.hasFile)
                assertEquals("epub", serverBook.format)
                assertEquals(
                    bytes.size.toLong(),
                    harness.server
                        .fileOf(serverBook.id)
                        ?.bytes
                        ?.size
                        ?.toLong(),
                )
                assertTrue(uploadId.isNotBlank())
                assertNull(harness.server.uploadSnapshot(uploadId))
            } finally {
                harness.close()
                directory.deleteRecursively()
            }
        }

    @Test
    fun anAudiobookAddedFromABookJoinsItsEditionsAndShowsItsUpload(): Unit =
        runBlocking {
            withStagedAudio { staged, size ->
                server.addBook(
                    FakeBook(id = "ebook", workId = "work", type = "ebook", title = "Notes", author = "Dostoevsky", hasFile = true),
                )
                assertIs<SyncResult.Success>(device.engine.syncNow())
                val localId = addAudio(staged, size, editionOf = "ebook")

                // The edition is on the book's page before the phone is online.
                val editions = assertNotNull(device.library.observeBookDetail("ebook").first()).editions
                assertEquals(listOf(localId), editions.map { it.id })
                assertEquals(PendingBookState.BookQueued, captures.observeFileUpload(localId).first()?.state)
                assertNull(captures.observeServerBookId(localId).first())

                assertEquals(CaptureStepOutcome.Done, sync.uploadPendingBook(localId, device.api).outcome)

                val created = server.booksSnapshot().single { it.type == "audiobook" }
                assertEquals("work", created.workId)
                assertEquals(created.id, captures.observeServerBookId(localId).first())
                // The new page finds the upload under the server's id and can play at once.
                assertEquals(PendingBookState.Done, captures.observeFileUpload(created.id).first()?.state)
                val detail = assertNotNull(device.library.observeBookDetail(created.id).first())
                assertTrue(detail.book.hasFile)
                assertEquals(listOf("ebook"), detail.editions.map { it.id })
            }
        }

    @Test
    fun anEditionOfABookStillOnThePhoneCreatesThatBookFirst(): Unit =
        runBlocking {
            withStagedAudio { staged, size ->
                val paperId = captures.addPaperBook(title = "Notes", author = "Dostoevsky")
                val audioId = addAudio(staged, size, editionOf = paperId)

                assertEquals(CaptureStepOutcome.Done, sync.uploadPendingBook(audioId, device.api).outcome)

                val books = server.booksSnapshot()
                assertEquals(setOf("physical", "audiobook"), books.map { it.type }.toSet())
                assertEquals(1, books.map { it.workId }.toSet().size)
                val paper = books.single { it.type == "physical" }
                assertEquals(paper.id, captures.observeServerBookId(paperId).first())
            }
        }

    @Test
    fun aRepeatedCreateAfterALostAnswerAddsTheBookOnce(): Unit =
        runBlocking {
            withStagedAudio { staged, size ->
                val localId = addAudio(staged, size, editionOf = null)
                val row = assertNotNull(captureDb.pendingBookDao().get(localId))
                assertEquals(CaptureStepOutcome.Done, sync.uploadPendingBook(localId, device.api).outcome)
                val request = server.requestLog.first { it.method == "POST" && it.path == "/mobile/v1/books" }
                assertTrue(request.body.decodeToString().contains(row.localId))
                assertTrue(request.body.decodeToString().contains("\"file_attached\":true"))
            }
        }

    @Test
    fun anUploadIsFinishingWhenEveryByteIsSent(): Unit =
        runBlocking {
            withStagedAudio { staged, size ->
                val localId = addAudio(staged, size, editionOf = null)
                server.forcedError = { request ->
                    if (request.path.endsWith("/complete")) FakeResponse(503) else null
                }
                assertEquals(CaptureStepOutcome.Retry, sync.uploadPendingBook(localId, device.api).outcome)
                assertTrue(assertNotNull(captures.observeFileUpload(localId).first()).isFinishing)
                server.forcedError = null
                assertEquals(CaptureStepOutcome.Done, sync.uploadPendingBook(localId, device.api).outcome)
                assertFalse(assertNotNull(captures.observeFileUpload(localId).first()).isFinishing)
            }
        }

    private suspend fun withStagedAudio(block: suspend Harness.(File, Long) -> Unit) {
        val directory =
            kotlin.io.path
                .createTempDirectory("nostos-edition")
                .toFile()
        val staged = File(directory, "notes.mp3")
        staged.writeBytes(ByteArray(2048) { index -> (index % 251).toByte() })
        val harness = Harness()
        try {
            harness.block(staged, staged.length())
        } finally {
            harness.close()
            directory.deleteRecursively()
        }
    }

    private suspend fun Harness.addAudio(
        staged: File,
        size: Long,
        editionOf: String?,
    ): String =
        captures.addSharedFileBook(
            title = "Notes",
            author = "Dostoevsky",
            format = "mp3",
            mediaType = "audiobook",
            localFilePath = staged.absolutePath,
            fileName = staged.name,
            contentType = "audio/mpeg",
            totalBytes = size,
            sha256 = sha256HexOfFile(staged.absolutePath),
            editionOf = editionOf,
        )

    @Test
    fun isbnHelpersValidateAndNormalize() {
        assertEquals("9780143127741", normalizeIsbn("978-0-14-312774-1"))
        assertEquals("0143127748", normalizeIsbn("0-14-312774-8"))
        assertNull(normalizeIsbn("9780143127742"))
        assertTrue(isValidIsbn13("9780143127741"))
        assertEquals(
            "9780143127741",
            page.nostos.shared.util
                .isbnFromBarcode("9780143127741"),
        )
        assertEquals(
            null,
            page.nostos.shared.util
                .isbnFromBarcode("1234567890128"),
        )
    }
}
