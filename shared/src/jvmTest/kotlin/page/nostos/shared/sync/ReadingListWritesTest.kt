package page.nostos.shared.sync

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import page.nostos.shared.protocol.NostosError
import page.nostos.shared.protocol.ReadingListSuggestedBookDto
import page.nostos.shared.repository.AnnotationDraft
import page.nostos.shared.repository.AnnotationRepository
import page.nostos.shared.repository.CaptureRepository
import page.nostos.shared.repository.LibraryWriteKind
import page.nostos.shared.repository.LibraryWriteResult
import page.nostos.shared.repository.ReadingListDraft
import page.nostos.shared.repository.ReadingListRepository
import page.nostos.shared.repository.ServerFeatures
import page.nostos.shared.repository.decodeReadingListAcquiredPayload
import page.nostos.shared.repository.decodeReadingListLinkPayload
import page.nostos.shared.store.CaptureDatabase
import page.nostos.shared.store.OutboxKinds
import page.nostos.shared.store.ReadingListOutboxKinds
import page.nostos.shared.store.configureCaptureDatabase
import page.nostos.shared.store.writeTransaction
import page.nostos.shared.support.FakeBook
import page.nostos.shared.support.FakeNostosServer
import page.nostos.shared.support.FakeReadingListEntry
import page.nostos.shared.support.FakeResponse
import page.nostos.shared.support.MutableClock
import page.nostos.shared.support.createTestDevice
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReadingListWritesTest {
    private val bookId = "019b6f3e-4444-7000-8000-000000000021"
    private val entryId = "019b6f3e-7777-7000-8000-000000000031"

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
        val readingList =
            ReadingListRepository(captureDb, clock, serverFeatures = device.serverFeatures)
        val captures =
            CaptureRepository(
                mainDb = device.database,
                captureDb = captureDb,
                annotations = AnnotationRepository(device.database, clock),
                clock = clock,
            )
        val sync = CaptureSyncEngine(device.database, captureDb, clock)

        suspend fun startWithBook() {
            server.addBook(FakeBook(id = bookId, title = "Library Book", author = "Author"))
            assertIs<SyncResult.Success>(device.engine.syncNow())
        }

        fun close() {
            captureDb.close()
            device.close()
        }
    }

    private fun jsonError(
        status: Int,
        message: String,
    ): FakeResponse =
        FakeResponse(
            status = status,
            headers = mapOf("Content-Type" to "application/json"),
            body = """{"error":"$message"}""".encodeToByteArray(),
        )

    @Test
    fun suggestedBooksComeFromTheWireAndDismissalsStayLocal(): Unit =
        runBlocking {
            val harness = Harness()
            try {
                harness.startWithBook()
                harness.server.addReadingListEntry(
                    FakeReadingListEntry(
                        id = entryId,
                        title = "Wanted",
                        suggestedBooks =
                            listOf(
                                ReadingListSuggestedBookDto(
                                    id = bookId,
                                    title = "Library Book",
                                    author = "Author",
                                ),
                            ),
                    ),
                )
                assertTrue(harness.sync.syncAll(harness.device.api).syncedReadingList)
                val entry = assertNotNull(harness.readingList.get(entryId))
                assertEquals(1, entry.suggestedBooks.size)
                assertEquals(bookId, entry.suggestedBooks.single().id)
                assertEquals("Library Book", entry.suggestedBooks.single().title)
                assertEquals(1, entry.visibleSuggestedBooks.size)
                assertTrue(entry.dismissedSuggestionBookIds.isEmpty())

                assertFalse(harness.readingList.dismissSuggestion(entryId, "unknown-book"))
                assertTrue(harness.readingList.dismissSuggestion(entryId, bookId))
                val dismissed = assertNotNull(harness.readingList.get(entryId))
                assertEquals(setOf(bookId), dismissed.dismissedSuggestionBookIds)
                assertTrue(dismissed.visibleSuggestedBooks.isEmpty())
                assertEquals(1, dismissed.suggestedBooks.size, "the wire suggestions are kept")

                // Pulling the same wire suggestions again keeps the local dismissal.
                assertTrue(harness.sync.syncAll(harness.device.api).syncedReadingList)
                val afterPull = assertNotNull(harness.readingList.get(entryId))
                assertEquals(setOf(bookId), afterPull.dismissedSuggestionBookIds)
                assertTrue(afterPull.visibleSuggestedBooks.isEmpty())

                assertTrue(harness.readingList.clearDismissedSuggestions(entryId))
                assertEquals(1, assertNotNull(harness.readingList.get(entryId)).visibleSuggestedBooks.size)
                assertTrue(harness.readingList.dismissSuggestions(entryId))
                assertTrue(assertNotNull(harness.readingList.get(entryId)).visibleSuggestedBooks.isEmpty())
            } finally {
                harness.close()
            }
        }

    @Test
    fun unlinkClearsLocallyAndSendsExplicitNullBookId(): Unit =
        runBlocking {
            val harness = Harness()
            try {
                harness.startWithBook()
                harness.server.addReadingListEntry(
                    FakeReadingListEntry(
                        id = entryId,
                        title = "Linked",
                        bookId = bookId,
                        linkedBookId = bookId,
                    ),
                )
                assertTrue(harness.sync.syncAll(harness.device.api).syncedReadingList)
                assertEquals(bookId, assertNotNull(harness.readingList.get(entryId)).bookId)

                assertEquals(LibraryWriteResult.Queued(entryId), harness.readingList.unlink(entryId))
                val local = assertNotNull(harness.readingList.get(entryId))
                assertNull(local.bookId)
                assertNull(local.linkedBookId)
                val queued = assertNotNull(harness.captureDb.readingListOutboxDao().get(ReadingListOutboxKinds.LINK, entryId))
                assertNull(decodeReadingListLinkPayload(queued.payload)?.bookId)
                assertTrue(
                    harness.server
                        .readingListSnapshot()
                        .single()
                        .linkedBookId == bookId,
                )

                harness.server.resetRequestLog()
                val outcome = harness.sync.syncAll(harness.device.api)
                assertNull(outcome.error)
                assertTrue(outcome.syncedReadingList)
                val request = harness.server.requestLog.single { it.path == "/mobile/v1/reading-list/$entryId/link" }
                assertEquals("PUT", request.method)
                assertTrue(request.body.decodeToString().contains("\"book_id\":null"), request.body.decodeToString())
                val serverEntry = harness.server.readingListSnapshot().single()
                assertNull(serverEntry.bookId)
                assertNull(serverEntry.linkedBookId)
                assertTrue(serverEntry.autoLinkSuppressed)
                assertNull(assertNotNull(harness.readingList.get(entryId)).bookId)
                assertTrue(
                    harness.captureDb
                        .readingListOutboxDao()
                        .all()
                        .isEmpty(),
                )
                assertTrue(
                    harness.readingList
                        .observeFailures()
                        .first()
                        .isEmpty(),
                )
            } finally {
                harness.close()
            }
        }

    @Test
    fun unlinkRejectionRecordsFailureAndNextPullRestoresTheServerLink(): Unit =
        runBlocking {
            val harness = Harness()
            try {
                harness.startWithBook()
                harness.server.addReadingListEntry(
                    FakeReadingListEntry(
                        id = entryId,
                        title = "Linked",
                        bookId = bookId,
                        linkedBookId = bookId,
                    ),
                )
                assertTrue(harness.sync.syncAll(harness.device.api).syncedReadingList)
                assertEquals(LibraryWriteResult.Queued(entryId), harness.readingList.unlink(entryId))
                harness.server.forcedError = { request ->
                    if (request.method == "PUT" && request.path == "/mobile/v1/reading-list/$entryId/link") {
                        jsonError(409, "Could not unlink.")
                    } else {
                        null
                    }
                }
                val outcome = harness.sync.syncAll(harness.device.api)
                assertNull(outcome.error)
                assertTrue(
                    harness.captureDb
                        .readingListOutboxDao()
                        .all()
                        .isEmpty(),
                )
                val failure =
                    harness.readingList
                        .observeFailures()
                        .first()
                        .single()
                assertEquals(LibraryWriteKind.ReadingList, failure.kind)
                assertEquals(entryId, failure.entityId)
                assertEquals(409, failure.status)
                assertEquals("Could not unlink.", failure.message)
                assertEquals(bookId, assertNotNull(harness.readingList.get(entryId)).bookId)
                harness.readingList.clearFailure(LibraryWriteKind.ReadingList, entryId)
                assertTrue(
                    harness.readingList
                        .observeFailures()
                        .first()
                        .isEmpty(),
                )
            } finally {
                harness.close()
            }
        }

    @Test
    fun unlinkAndAcquireRequireReadingListLinkFeature(): Unit =
        runBlocking {
            val harness = Harness()
            try {
                harness.server.capabilitiesFeatures =
                    listOf("pairing", "topics", "annotations", "progress", "files", "library", "collections")
                harness.startWithBook()
                val id = harness.readingList.save(ReadingListDraft(title = "Wish"))
                assertFalse(harness.device.serverFeatures.supports(ServerFeatures.READING_LIST_LINK))
                assertEquals(
                    LibraryWriteResult.Unsupported(ServerFeatures.READING_LIST_LINK),
                    harness.readingList.unlink(id),
                )
                assertEquals(
                    LibraryWriteResult.Unsupported(ServerFeatures.READING_LIST_LINK),
                    harness.readingList.markAcquired(id, bookId),
                )
                assertNotNull(harness.readingList.get(id))
                assertTrue(
                    harness.captureDb.readingListOutboxDao().all().none {
                        it.kind == ReadingListOutboxKinds.LINK ||
                            it.kind == ReadingListOutboxKinds.ACQUIRED
                    },
                )
            } finally {
                harness.close()
            }
        }

    @Test
    fun markAcquiredRemovesLocallyAtOnceThenSyncsEntryAndBookNote(): Unit =
        runBlocking {
            val harness = Harness()
            try {
                harness.startWithBook()
                harness.server.addReadingListEntry(
                    FakeReadingListEntry(
                        id = entryId,
                        title = "I Got This",
                        notes = "The premise sounded excellent.",
                        recommendedBy = "Anna",
                    ),
                )
                assertTrue(harness.sync.syncAll(harness.device.api).syncedReadingList)
                assertEquals(LibraryWriteResult.Queued(entryId), harness.readingList.markAcquired(entryId, bookId))
                assertNull(harness.readingList.get(entryId))
                assertTrue(
                    harness.readingList
                        .observeAll()
                        .first()
                        .none { it.id == entryId },
                )
                val queued = assertNotNull(harness.captureDb.readingListOutboxDao().get(ReadingListOutboxKinds.ACQUIRED, entryId))
                assertEquals(bookId, decodeReadingListAcquiredPayload(queued.payload)?.bookId)

                val outcome = harness.sync.syncAll(harness.device.api)
                assertNull(outcome.error)
                assertTrue(outcome.syncedReadingList)
                assertTrue(harness.server.readingListSnapshot().isEmpty())
                val note = harness.server.notesSnapshot().single()
                assertEquals(bookId, note.bookId)
                assertTrue(note.content.contains("The premise sounded excellent."))
                assertTrue(note.content.contains("Anna"))
                assertNull(harness.captureDb.readingListDao().get(entryId))
                assertTrue(
                    harness.captureDb
                        .readingListOutboxDao()
                        .all()
                        .isEmpty(),
                )
                assertTrue(
                    harness.readingList
                        .observeFailures()
                        .first()
                        .isEmpty(),
                )
            } finally {
                harness.close()
            }
        }

    @Test
    fun markAcquiredOnOfflineCreatedEntryCreatesItThenAcquires(): Unit =
        runBlocking {
            val harness = Harness()
            try {
                harness.startWithBook()
                val id =
                    harness.readingList.save(
                        ReadingListDraft(
                            title = "Offline Wish",
                            notes = "Why not",
                            recommendedBy = "Bob",
                        ),
                    )
                assertEquals(LibraryWriteResult.Queued(id), harness.readingList.markAcquired(id, bookId))
                assertNull(harness.readingList.get(id))

                harness.server.resetRequestLog()
                val outcome = harness.sync.syncAll(harness.device.api)
                assertNull(outcome.error)
                assertTrue(outcome.syncedReadingList)
                val createIndex =
                    harness.server.requestLog.indexOfFirst {
                        it.method == "POST" && it.path == "/mobile/v1/reading-list"
                    }
                val acquiredIndex =
                    harness.server.requestLog.indexOfFirst {
                        it.method == "POST" && it.path.contains("/acquired")
                    }
                assertTrue(createIndex >= 0 && acquiredIndex > createIndex)
                assertTrue(harness.server.readingListSnapshot().isEmpty())
                val note = harness.server.notesSnapshot().single()
                assertEquals(bookId, note.bookId)
                assertTrue(note.content.contains("Why not"))
                assertTrue(note.content.contains("Bob"))
                assertTrue(
                    harness.captureDb
                        .readingListOutboxDao()
                        .all()
                        .isEmpty(),
                )
                assertNull(harness.captureDb.readingListDao().get(id))
            } finally {
                harness.close()
            }
        }

    @Test
    fun refusedAcquireRecordsFailureAndRestoresTheServerEntry(): Unit =
        runBlocking {
            val harness = Harness()
            try {
                harness.startWithBook()
                harness.server.addReadingListEntry(
                    FakeReadingListEntry(
                        id = entryId,
                        title = "Wish",
                        notes = "Keep me",
                    ),
                )
                assertTrue(harness.sync.syncAll(harness.device.api).syncedReadingList)
                val missingBook = "019b6f3e-9999-7000-8000-000000009999"
                assertEquals(LibraryWriteResult.Queued(entryId), harness.readingList.markAcquired(entryId, missingBook))
                assertNull(harness.readingList.get(entryId))
                val outcome = harness.sync.syncAll(harness.device.api)
                assertNull(outcome.error)
                val failure =
                    harness.readingList
                        .observeFailures()
                        .first()
                        .single()
                assertEquals(LibraryWriteKind.ReadingList, failure.kind)
                assertEquals(entryId, failure.entityId)
                assertEquals(404, failure.status)
                val restored = assertNotNull(harness.readingList.get(entryId), "the next pull restores the server entry")
                assertEquals("Wish", restored.title)
                assertEquals(1, harness.server.readingListSnapshot().size)
                assertTrue(
                    harness.captureDb
                        .readingListOutboxDao()
                        .all()
                        .isEmpty(),
                )
                assertTrue(harness.server.notesSnapshot().isEmpty())
            } finally {
                harness.close()
            }
        }

    @Test
    fun markAcquiredRemapsAnOfflineBooksLocalIdBeforeSending(): Unit =
        runBlocking {
            val harness = Harness()
            try {
                harness.startWithBook()
                val localBookId = harness.captures.addPaperBook(title = "Paper Wish", author = "Writer")
                val id =
                    harness.readingList.save(
                        ReadingListDraft(
                            title = "Paper Wish",
                            notes = "Wanted on paper",
                            bookId = localBookId,
                        ),
                    )
                assertEquals(LibraryWriteResult.Queued(id), harness.readingList.markAcquired(id, localBookId))
                val outcome = harness.sync.syncAll(harness.device.api)
                assertNull(outcome.error)
                val createdBook = harness.server.booksSnapshot().single { it.title == "Paper Wish" }
                assertTrue(createdBook.id != localBookId)
                val note = harness.server.notesSnapshot().single()
                assertEquals(createdBook.id, note.bookId)
                assertTrue(note.content.contains("Wanted on paper"))
                assertTrue(harness.server.readingListSnapshot().isEmpty())
                assertTrue(
                    harness.captureDb
                        .readingListOutboxDao()
                        .all()
                        .isEmpty(),
                )
            } finally {
                harness.close()
            }
        }

    @Test
    fun linkingALibraryBookIsSentToTheServer(): Unit =
        runBlocking {
            val harness = Harness()
            try {
                harness.startWithBook()
                val id = harness.readingList.save(ReadingListDraft(title = "Linked Wish", bookId = bookId))
                assertNull(harness.sync.syncAll(harness.device.api).error)
                assertEquals(
                    bookId,
                    harness.server
                        .readingListSnapshot()
                        .single()
                        .bookId,
                )
                assertEquals(bookId, harness.readingList.get(id)?.bookId)
            } finally {
                harness.close()
            }
        }

    @Test
    fun acquireWaitsUntilThePhonesOwnBookExistsOnTheServer(): Unit =
        runBlocking {
            val harness = Harness()
            try {
                harness.startWithBook()
                val localBookId = harness.captures.addPaperBook(title = "Paper Wish", author = "Writer")
                val id =
                    harness.readingList.save(
                        ReadingListDraft(title = "Paper Wish", notes = "Wanted on paper", bookId = localBookId),
                    )
                harness.readingList.markAcquired(id, localBookId)

                // This run syncs only the list, so the book has no server id yet.
                assertNull(harness.sync.syncReadingList(harness.device.api).error)
                assertNotNull(harness.captureDb.readingListOutboxDao().get(ReadingListOutboxKinds.ACQUIRED, id))
                assertTrue(harness.server.notesSnapshot().isEmpty())

                assertNull(harness.sync.syncAll(harness.device.api).error)
                val createdBook = harness.server.booksSnapshot().single { it.title == "Paper Wish" }
                assertEquals(
                    createdBook.id,
                    harness.server
                        .notesSnapshot()
                        .single()
                        .bookId,
                )
                assertTrue(harness.server.readingListSnapshot().isEmpty())
            } finally {
                harness.close()
            }
        }

    @Test
    fun captureDatabaseMigratesVersion1ReadingListRowsAndOutbox(): Unit =
        runBlocking {
            val directory =
                kotlin.io.path
                    .createTempDirectory("nostos-capture-migrate")
                    .toFile()
            val path = File(directory, "nostos-capture.db").absolutePath
            val v1File =
                listOf(
                    File("schemas/page.nostos.shared.store.CaptureDatabase/1.json"),
                    File("../shared/schemas/page.nostos.shared.store.CaptureDatabase/1.json"),
                    File("shared/schemas/page.nostos.shared.store.CaptureDatabase/1.json"),
                ).first { it.isFile }
            val driver = BundledSQLiteDriver()
            val connection = driver.open(path)
            try {
                val root =
                    (
                        kotlinx.serialization.json.Json
                            .parseToJsonElement(v1File.readText()) as kotlinx.serialization.json.JsonObject
                    ).getValue("database") as kotlinx.serialization.json.JsonObject
                for (element in root.getValue("entities") as kotlinx.serialization.json.JsonArray) {
                    val entity = element as kotlinx.serialization.json.JsonObject
                    val table = (entity.getValue("tableName") as kotlinx.serialization.json.JsonPrimitive).content
                    val createSql =
                        (entity.getValue("createSql") as kotlinx.serialization.json.JsonPrimitive)
                            .content
                            .replace("\${TABLE_NAME}", table)
                    connection.prepare(createSql).use { it.step() }
                    (entity["indices"] as? kotlinx.serialization.json.JsonArray)?.forEach { index ->
                        val indexObject = index as kotlinx.serialization.json.JsonObject
                        val sql =
                            (indexObject.getValue("createSql") as kotlinx.serialization.json.JsonPrimitive)
                                .content
                                .replace("\${TABLE_NAME}", table)
                        connection.prepare(sql).use { it.step() }
                    }
                }
                for (element in root.getValue("setupQueries") as kotlinx.serialization.json.JsonArray) {
                    connection.prepare((element as kotlinx.serialization.json.JsonPrimitive).content).use { it.step() }
                }
                connection
                    .prepare(
                        "INSERT INTO reading_list_items (id, serverId, title, nextPosition, createdAtMillis, updatedAtMillis) " +
                            "VALUES ('local-1', 'server-1', 'Old Wish', NULL, 10, 20)",
                    ).use { it.step() }
                connection
                    .prepare(
                        "INSERT INTO reading_list_outbox (kind, entityId, generation, queuedAtMillis) " +
                            "VALUES ('ITEM', 'local-1', 2, 30)",
                    ).use { it.step() }
                connection.prepare("PRAGMA user_version = 1").use { it.step() }
            } finally {
                connection.close()
            }
            val migrated =
                Room
                    .databaseBuilder<CaptureDatabase>(name = path)
                    .setDriver(BundledSQLiteDriver())
                    .addMigrations(*CaptureDatabase.MIGRATIONS)
                    .build()
            try {
                val item = assertNotNull(migrated.readingListDao().get("local-1"))
                assertEquals("Old Wish", item.title)
                assertEquals("server-1", item.serverId)
                assertNull(item.suggestedBooksJson)
                val outbox = assertNotNull(migrated.readingListOutboxDao().get(ReadingListOutboxKinds.ITEM, "local-1"))
                assertEquals(2L, outbox.generation)
                assertNull(outbox.payload)
                migrated.writeTransaction {
                    migrated.readingListDao().upsert(item.copy(suggestedBooksJson = "[]"))
                    migrated.readingListOutboxDao().upsert(outbox.copy(payload = "{}"))
                }
                assertEquals("[]", migrated.readingListDao().get("local-1")?.suggestedBooksJson)
                assertEquals("{}", migrated.readingListOutboxDao().get(ReadingListOutboxKinds.ITEM, "local-1")?.payload)
                assertTrue(
                    migrated
                        .readingListFailureDao()
                        .observeAll()
                        .first()
                        .isEmpty(),
                )
            } finally {
                migrated.close()
                directory.deleteRecursively()
            }
        }
}
