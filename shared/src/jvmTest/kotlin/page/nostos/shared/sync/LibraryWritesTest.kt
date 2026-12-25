package page.nostos.shared.sync

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import page.nostos.shared.auth.AccountState
import page.nostos.shared.auth.Session
import page.nostos.shared.protocol.NostosError
import page.nostos.shared.repository.AccountRepository
import page.nostos.shared.repository.BookPatch
import page.nostos.shared.repository.BookType
import page.nostos.shared.repository.EditionSuggestionsResult
import page.nostos.shared.repository.LibraryFilter
import page.nostos.shared.repository.LibrarySort
import page.nostos.shared.repository.LibraryWriteKind
import page.nostos.shared.repository.LibraryWriteResult
import page.nostos.shared.repository.ReadingStatus
import page.nostos.shared.repository.ServerFeatures
import page.nostos.shared.store.LocalFileStates
import page.nostos.shared.store.LocalTrackEntity
import page.nostos.shared.store.OutboxKinds
import page.nostos.shared.store.writeTransaction
import page.nostos.shared.support.FakeBook
import page.nostos.shared.support.FakeCollection
import page.nostos.shared.support.FakeNostosServer
import page.nostos.shared.support.FakeResponse
import page.nostos.shared.support.MutableClock
import page.nostos.shared.support.assertDeviceMatchesServer
import page.nostos.shared.support.createTestDevice
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LibraryWritesTest {
    private val bookA = "019b6f3e-4444-7000-8000-000000000011"
    private val bookB = "019b6f3e-4444-7000-8000-000000000012"
    private val bookC = "019b6f3e-4444-7000-8000-000000000013"
    private val work1 = "019b6f3e-5555-7000-8000-000000000001"
    private val work2 = "019b6f3e-5555-7000-8000-000000000002"

    private suspend fun syncOk(device: page.nostos.shared.support.TestDevice): SyncResult.Success {
        val result = device.engine.syncNow()
        assertIs<SyncResult.Success>(result, "expected success, got $result")
        return result
    }

    private fun jsonError(
        status: Int,
        message: String = "test error",
    ): FakeResponse =
        FakeResponse(
            status = status,
            headers = mapOf("Content-Type" to "application/json"),
            body = """{"error":"$message"}""".encodeToByteArray(),
        )

    private fun tempFile(
        name: String,
        bytes: ByteArray,
    ): File {
        val dir =
            kotlin.io.path
                .createTempDirectory("nostos-cover")
                .toFile()
        val file = File(dir, name)
        file.writeBytes(bytes)
        return file
    }

    @Test
    fun editBookMergesRepeatedEditsAndUpdatesEveryEditionOfWork(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            server.addBook(FakeBook(id = bookA, workId = work1, title = "Original", author = "Author"))
            server.addBook(FakeBook(id = bookB, workId = work1, type = "audiobook", title = "Original Audio"))
            val device = createTestDevice(server, clock)
            syncOk(device)
            assertTrue(device.serverFeatures.supports(ServerFeatures.BOOK_EDIT))
            assertTrue(device.serverFeatures.observeSupports(ServerFeatures.BOOK_EDIT).first())

            assertEquals(
                LibraryWriteResult.Queued(bookA),
                device.bookEdit.editBook(bookA, BookPatch(title = "Edited Title", rating = 4)),
            )
            val afterFirst =
                device.library
                    .observeLibrary(limit = 10)
                    .first()
                    .associateBy { it.id }
            assertEquals("Edited Title", afterFirst.getValue(bookA).title)
            assertEquals(4, afterFirst.getValue(bookA).rating)
            val siblingAfterFirst =
                device.library.book(bookB)
                    ?: error("sibling missing")
            assertEquals(4, siblingAfterFirst.rating)
            assertEquals(
                1,
                device.database
                    .outboxDao()
                    .forKind(OutboxKinds.BOOK_EDIT)
                    .size,
            )
            assertEquals(
                1L,
                device.database
                    .outboxDao()
                    .get(OutboxKinds.BOOK_EDIT, bookA)!!
                    .generation,
            )

            assertEquals(
                LibraryWriteResult.Queued(bookA),
                device.bookEdit.editBook(
                    bookA,
                    BookPatch(
                        description = "New blurb",
                        rating = 5,
                        personalReview = "Loved it",
                        favourite = true,
                    ),
                ),
            )
            val rows = device.database.outboxDao().forKind(OutboxKinds.BOOK_EDIT)
            assertEquals(1, rows.size, "repeated edits merge into one pending patch")
            assertEquals(2L, rows.single().generation)
            val merged = device.bookEdit.pendingPatch(bookA)!!
            assertEquals("Edited Title", merged.title)
            assertEquals("New blurb", merged.description)
            assertEquals(5, merged.rating)
            assertEquals("Loved it", merged.personalReview)
            assertEquals(true, merged.favourite)
            val sibling = device.library.book(bookB)!!
            assertEquals(5, sibling.rating)
            assertEquals(true, sibling.favourite)
            assertEquals("Loved it", sibling.personalReview)

            syncOk(device)
            val mainOnServer = server.booksSnapshot().first { it.id == bookA }
            assertEquals("Edited Title", mainOnServer.title)
            assertEquals("New blurb", mainOnServer.description)
            assertEquals(5, mainOnServer.rating)
            assertEquals(true, mainOnServer.favourite)
            assertEquals("Loved it", mainOnServer.personalReview)
            val siblingOnServer = server.booksSnapshot().first { it.id == bookB }
            assertEquals(5, siblingOnServer.rating)
            assertEquals(true, siblingOnServer.favourite)
            assertEquals("Loved it", siblingOnServer.personalReview)
            assertTrue(
                device.database
                    .outboxDao()
                    .forKind(OutboxKinds.BOOK_EDIT)
                    .isEmpty(),
            )
            assertTrue(
                device.bookEdit
                    .observeFailures()
                    .first()
                    .isEmpty(),
            )
            device.close()
        }

    @Test
    fun pendingEditBeatsLibrarySnapshotUntilConfirmed(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            val serverBook = server.addBook(FakeBook(id = bookA, title = "Original"))
            val device = createTestDevice(server, clock)
            syncOk(device)

            assertIs<LibraryWriteResult.Queued>(
                device.bookEdit.editBook(bookA, BookPatch(title = "Local Title", description = "Local blurb")),
            )
            assertEquals("Local Title", device.library.book(bookA)!!.title)

            // Another device changes the same book on the server while our edit is still pending.
            serverBook.title = "Server Title"
            serverBook.description = "Server blurb"
            val refreshed =
                LibrarySync(device.database, clock, device.openBooks)
                    .syncLibraryStep(device.api, force = true)
            assertTrue(refreshed)
            assertEquals(
                "Local Title",
                device.library.book(bookA)!!.title,
                "the pending edit wins over the library snapshot",
            )
            assertEquals("Local blurb", device.library.book(bookA)!!.description)

            // Once the server confirms the edit, the server value is what remains.
            serverBook.title = "Original"
            serverBook.description = null
            syncOk(device)
            assertEquals("Local Title", server.booksSnapshot().first { it.id == bookA }.title)
            assertEquals("Local Title", device.library.book(bookA)!!.title)
            assertTrue(
                device.database
                    .outboxDao()
                    .forKind(OutboxKinds.BOOK_EDIT)
                    .isEmpty(),
            )
            device.close()
        }

    @Test
    fun syncSendsCollectionsProgressEditsCoversAndDeletesInThatOrder(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            server.addBook(FakeBook(id = bookA, title = "Edited Book"))
            server.addBook(FakeBook(id = bookB, title = "Deleted Book"))
            val device = createTestDevice(server, clock)
            syncOk(device)

            val coverBytes = byteArrayOf(1, 2, 3, 4, 5)
            val coverFile = tempFile("cover.png", coverBytes)
            assertIs<LibraryWriteResult.Queued>(device.bookEdit.createCollection("Shelf"))
            device.progress.setReadingStatus(bookA, ReadingStatus.Finished)
            val finishedAt = clock.nowMillis() - 86_400_000L
            assertIs<LibraryWriteResult.Queued>(device.bookEdit.setFinishedAt(bookA, finishedAt))
            assertIs<LibraryWriteResult.Queued>(device.bookEdit.setCover(bookA, coverFile.absolutePath))
            assertIs<LibraryWriteResult.Queued>(device.bookEdit.deleteBook(bookB))
            assertEquals(5, AccountRepository(device.database).observePendingChanges().first())

            server.resetRequestLog()
            syncOk(device)

            val paths = server.requestLog.map { it.path }

            fun indexOf(
                method: String,
                path: String,
            ): Int =
                server.requestLog
                    .indexOfFirst { it.method == method && it.path == path }
                    .also { assertTrue(it >= 0, "missing $method $path in $paths") }
            val collectionIndex = indexOf("POST", "/mobile/v1/collections")
            val progressIndex = indexOf("POST", "/mobile/v1/progress/sync")
            val editIndex = indexOf("PATCH", "/mobile/v1/books/$bookA")
            val coverIndex = indexOf("PUT", "/mobile/v1/books/$bookA/cover")
            val deleteIndex = indexOf("DELETE", "/mobile/v1/books/$bookB")
            assertTrue(collectionIndex < progressIndex, "collections go before progress")
            assertTrue(progressIndex < editIndex, "progress goes before book edits")
            assertTrue(editIndex < coverIndex, "book edits go before covers")
            assertTrue(coverIndex < deleteIndex, "covers go before deletes")

            assertEquals(finishedAt, server.progressOf(bookA)?.finishedAt)
            assertEquals(100, server.progressOf(bookA)?.percent)
            assertEquals(
                finishedAt,
                device.library
                    .observeLibrary(limit = 10)
                    .first()
                    .first { it.id == bookA }
                    .finishedAtMillis,
            )
            assertContentEquals(coverBytes, server.coverOf(bookA))
            assertEquals("image/png", server.requestLog.first { it.method == "PUT" }.header("content-type"))
            assertEquals(listOf("Shelf"), server.collectionsSnapshot().map { it.name })
            assertTrue(server.bookIds().none { it == bookB })
            assertEquals(0, device.database.outboxDao().count())
            assertDeviceMatchesServer(device, server)
            device.close()
            coverFile.parentFile?.deleteRecursively()
        }

    @Test
    fun definiteRejectionDropsRowShowsFailureContinuesQueueAndRevertsAtNextSnapshot(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            server.addBook(FakeBook(id = bookA, title = "Original A"))
            server.addBook(FakeBook(id = bookB, title = "Original B"))
            val device = createTestDevice(server, clock)
            syncOk(device)

            assertIs<LibraryWriteResult.Queued>(device.bookEdit.editBook(bookA, BookPatch(title = "Rejected Title")))
            assertIs<LibraryWriteResult.Queued>(device.bookEdit.editBook(bookB, BookPatch(title = "Good Title")))
            server.forcedError = { request ->
                if (request.method == "PATCH" && request.path == "/mobile/v1/books/$bookA") {
                    jsonError(400, "Title is invalid")
                } else {
                    null
                }
            }
            syncOk(device)

            assertTrue(
                device.database
                    .outboxDao()
                    .forKind(OutboxKinds.BOOK_EDIT)
                    .isEmpty(),
            )
            assertEquals("Good Title", server.booksSnapshot().first { it.id == bookB }.title)
            assertEquals("Good Title", device.library.book(bookB)!!.title)
            assertEquals(
                "Original A",
                device.library.book(bookA)!!.title,
                "the rejected optimistic edit is replaced by the server version at the next sync",
            )
            val failures = device.bookEdit.observeFailures().first()
            assertEquals(1, failures.size)
            assertEquals(LibraryWriteKind.BookEdit, failures.single().kind)
            assertEquals(bookA, failures.single().entityId)
            assertEquals(400, failures.single().status)
            assertEquals("Title is invalid", failures.single().message)

            device.bookEdit.clearFailure(LibraryWriteKind.BookEdit, bookA)
            assertTrue(
                device.bookEdit
                    .observeFailures()
                    .first()
                    .isEmpty(),
            )
            device.close()
        }

    @Test
    fun networkErrorKeepsTheQueuedWriteForTheNextSync(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            server.addBook(FakeBook(id = bookA, title = "Original"))
            val device = createTestDevice(server, clock)
            syncOk(device)

            assertIs<LibraryWriteResult.Queued>(device.bookEdit.editBook(bookA, BookPatch(title = "Retry Title")))
            server.forcedError = { request ->
                if (request.method == "PATCH" && request.path == "/mobile/v1/books/$bookA") {
                    jsonError(503, "busy")
                } else {
                    null
                }
            }
            val failed = device.engine.syncNow()
            val error = assertIs<SyncResult.Failed>(failed).error
            assertIs<NostosError.ServerError>(error)
            assertEquals(503, error.status)
            assertNotNull(device.database.outboxDao().get(OutboxKinds.BOOK_EDIT, bookA))
            assertTrue(
                device.bookEdit
                    .observeFailures()
                    .first()
                    .isEmpty(),
            )
            assertEquals("Retry Title", device.library.book(bookA)!!.title)

            server.forcedError = null
            syncOk(device)
            assertEquals("Retry Title", server.booksSnapshot().first { it.id == bookA }.title)
            assertNull(device.database.outboxDao().get(OutboxKinds.BOOK_EDIT, bookA))
            device.close()
        }

    @Test
    fun accountIsolationNeverSendsAnotherAccountsQueuedWrites(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            server.addBook(FakeBook(id = bookA, title = "Account Book"))
            val device =
                createTestDevice(
                    server,
                    clock,
                    accountId = "account-a",
                )
            syncOk(device)
            assertIs<LibraryWriteResult.Queued>(device.bookEdit.editBook(bookA, BookPatch(title = "Local")))
            assertIs<LibraryWriteResult.Queued>(device.bookEdit.createCollection("Local Shelf"))
            device.progress.setReadingStatus(bookA, ReadingStatus.Reading)
            val queued = device.database.outboxDao().count()
            assertEquals(3, queued)

            device.sessionStore.save(
                Session(
                    origin = "https://nostos.test",
                    deviceName = device.name,
                    accountState = AccountState.SignedIn,
                    accountId = "account-b",
                ),
            )
            server.resetRequestLog()
            val refused = device.engine.syncNow()
            assertFalse(refused is SyncResult.Success)
            assertEquals(0, server.requestCount, "no queued write may leave for another account")
            assertEquals(queued, device.database.outboxDao().count())

            device.sessionStore.save(
                Session(
                    origin = "https://nostos.test",
                    deviceName = device.name,
                    accountState = AccountState.SignedIn,
                    accountId = "account-a",
                ),
            )
            syncOk(device)
            assertEquals(0, device.database.outboxDao().count())
            assertEquals("Local", server.booksSnapshot().first { it.id == bookA }.title)
            device.close()
        }

    @Test
    fun coverWriteUploadsAndRemovesAndRejectsWrongTypes(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            server.addBook(FakeBook(id = bookA, title = "Cover Book"))
            val device = createTestDevice(server, clock)
            syncOk(device)

            val imageBytes = byteArrayOf(9, 8, 7, 6)
            val imageFile = tempFile("cover.png", imageBytes)
            assertIs<LibraryWriteResult.Queued>(device.bookEdit.setCover(bookA, imageFile.absolutePath))
            assertTrue(
                device.library
                    .book(bookA)!!
                    .coverVersion!!
                    .startsWith("local-cover:"),
            )
            syncOk(device)
            assertContentEquals(imageBytes, server.coverOf(bookA))
            assertFalse(imageFile.exists(), "the private copy is removed after the upload")
            val serverVersion = server.booksSnapshot().first { it.id == bookA }.coverVersion
            assertNotNull(serverVersion)
            assertEquals(serverVersion, device.library.book(bookA)!!.coverVersion)
            assertFalse(
                device.library
                    .book(bookA)!!
                    .coverVersion!!
                    .startsWith("local-cover:"),
            )

            assertIs<LibraryWriteResult.Queued>(device.bookEdit.removeCover(bookA))
            assertNull(device.library.book(bookA)!!.coverVersion)
            syncOk(device)
            assertNull(server.coverOf(bookA))
            assertNull(device.library.book(bookA)!!.coverVersion)

            val textFile = tempFile("cover.txt", "not an image".encodeToByteArray())
            val mismatch =
                device.bookEdit.setCover(bookA, textFile.absolutePath, contentType = "text/plain")
            assertIs<LibraryWriteResult.Invalid>(mismatch)
            assertEquals(0, device.database.outboxDao().count())
            device.close()
            imageFile.parentFile?.deleteRecursively()
            textFile.parentFile?.deleteRecursively()
        }

    @Test
    fun missingFeatureRefusesToQueueAndReturnsUnsupported(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            server.capabilitiesFeatures = listOf("pairing", "topics", "annotations", "progress", "files", "library", "collections")
            server.addBook(FakeBook(id = bookA, title = "Old Server Book"))
            val device = createTestDevice(server, clock)
            syncOk(device)
            assertEquals(
                setOf("pairing", "topics", "annotations", "progress", "files", "library", "collections"),
                device.serverFeatures.current(),
            )
            assertFalse(device.serverFeatures.supports(ServerFeatures.BOOK_EDIT))
            assertFalse(device.serverFeatures.observeSupports(ServerFeatures.BOOK_EDIT).first())

            assertEquals(
                LibraryWriteResult.Unsupported(ServerFeatures.BOOK_EDIT),
                device.bookEdit.editBook(bookA, BookPatch(title = "Nope")),
            )
            assertEquals(
                LibraryWriteResult.Unsupported(ServerFeatures.COVER_WRITE),
                device.bookEdit.removeCover(bookA),
            )
            assertEquals(
                LibraryWriteResult.Unsupported(ServerFeatures.BOOK_DELETE),
                device.bookEdit.deleteBook(bookA),
            )
            assertEquals(
                LibraryWriteResult.Unsupported(ServerFeatures.COLLECTIONS_WRITE),
                device.bookEdit.createCollection("Nope"),
            )
            assertEquals(
                LibraryWriteResult.Unsupported(ServerFeatures.EDITIONS_WRITE),
                device.bookEdit.linkEditions(bookA, bookB),
            )
            assertIs<EditionSuggestionsResult.Unsupported>(device.bookEdit.editionSuggestions(bookA))
            assertEquals("Old Server Book", device.library.book(bookA)!!.title)
            assertEquals(0, device.database.outboxDao().count())
            device.close()
        }

    @Test
    fun deleteBookRemovesLocalDataBlocksSnapshotAndDeletesOnServer(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            server.addBook(FakeBook(id = bookA, title = "To Delete", author = "Author"))
            val device = createTestDevice(server, clock)
            syncOk(device)

            val bookFile = tempFile("book.epub", byteArrayOf(1, 2, 3))
            val trackFile = tempFile("track.mp3", byteArrayOf(4, 5, 6))
            device.library.saveLocalFile(
                page.nostos.shared.repository.LocalFileInfo(
                    bookId = bookA,
                    state = page.nostos.shared.repository.LocalFileState.Done,
                    bytes = 3,
                    totalBytes = 3,
                    localPath = bookFile.absolutePath,
                ),
            )
            device.database.writeTransaction {
                device.database.localTrackDao().upsert(
                    LocalTrackEntity(
                        bookId = bookA,
                        trackIndex = 0,
                        state = LocalFileStates.DONE,
                        localPath = trackFile.absolutePath,
                    ),
                )
            }
            device.progress.setReadingStatus(bookA, ReadingStatus.Reading)
            assertIs<LibraryWriteResult.Queued>(device.bookEdit.editBook(bookA, BookPatch(rating = 3)))

            assertIs<LibraryWriteResult.Queued>(device.bookEdit.deleteBook(bookA))
            assertNull(device.database.bookDao().get(bookA))
            assertNull(device.database.localFileDao().get(bookA))
            assertTrue(
                device.database
                    .localTrackDao()
                    .getForBook(bookA)
                    .isEmpty(),
            )
            assertFalse(bookFile.exists())
            assertFalse(trackFile.exists())
            assertNull(device.database.progressDao().get(bookA))
            assertTrue(
                device.search
                    .search("To Delete")
                    .books
                    .isEmpty(),
            )
            assertEquals(
                listOf(OutboxKinds.BOOK_DELETE),
                device.database
                    .outboxDao()
                    .forKind(OutboxKinds.BOOK_DELETE)
                    .map { it.kind },
            )
            assertEquals(1, device.database.outboxDao().count())

            // A snapshot while the delete is pending must not bring the book back.
            server.booksSnapshot().first { it.id == bookA }.title = "Server Changed"
            LibrarySync(device.database, clock, device.openBooks).syncLibraryStep(device.api, force = true)
            assertNull(device.library.book(bookA))

            syncOk(device)
            assertTrue(server.bookIds().none { it == bookA })
            assertEquals(0, device.database.outboxDao().count())
            device.close()
            bookFile.parentFile?.deleteRecursively()
            trackFile.parentFile?.deleteRecursively()
        }

    @Test
    fun collectionWritesMergeQueueAndDeleteUnlinksBooks(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            server.addBook(FakeBook(id = bookA, title = "Collection Book"))
            val device = createTestDevice(server, clock)
            syncOk(device)

            val rootResult = assertIs<LibraryWriteResult.Queued>(device.bookEdit.createCollection("Shelf"))
            val rootId = rootResult.id
            assertEquals(
                "Shelf",
                device.library
                    .observeCollections()
                    .first()
                    .first { it.id == rootId }
                    .name,
            )
            assertEquals(
                OutboxKinds.COLLECTION,
                device.database
                    .outboxDao()
                    .forKind(OutboxKinds.COLLECTION)
                    .single()
                    .kind,
            )

            assertIs<LibraryWriteResult.Queued>(device.bookEdit.updateCollection(rootId, "Shelf Renamed", null))
            val childResult = assertIs<LibraryWriteResult.Queued>(device.bookEdit.createCollection("Child", rootId))
            val childId = childResult.id
            assertEquals(
                "create",
                device.bookEdit.let {
                    val row = device.database.outboxDao().get(OutboxKinds.COLLECTION, rootId)!!
                    page_nostos_payload_op(row.payload)
                },
                "a pending create stays a create after an edit",
            )
            // A move under its own descendant and deleting a parent with children are refused locally.
            assertIs<LibraryWriteResult.Invalid>(device.bookEdit.updateCollection(rootId, "Shelf", childId))
            assertIs<LibraryWriteResult.Invalid>(device.bookEdit.deleteCollection(rootId))
            assertEquals(
                "Shelf Renamed",
                device.library
                    .observeCollections()
                    .first()
                    .first { it.id == rootId }
                    .name,
            )
            assertEquals(
                2,
                device.database
                    .outboxDao()
                    .forKind(OutboxKinds.COLLECTION)
                    .size,
            )

            assertIs<LibraryWriteResult.Queued>(device.bookEdit.setCollections(bookA, listOf(childId)))
            assertIs<LibraryWriteResult.Queued>(device.bookEdit.deleteCollection(childId))
            assertEquals(
                emptyList(),
                device.library
                    .observeBookDetail(bookA)
                    .first()!!
                    .collections
                    .map { it.id },
            )
            syncOk(device)

            val collectionsOnServer = server.collectionsSnapshot().associateBy { it.id }
            assertEquals(setOf(rootId), collectionsOnServer.keys)
            assertEquals("Shelf Renamed", collectionsOnServer.getValue(rootId).name)
            assertEquals(null, collectionsOnServer.getValue(rootId).parentId)
            val detail = device.library.observeBookDetail(bookA).first()!!
            assertTrue(detail.collections.isEmpty())
            val bookOnServer = server.booksSnapshot().first { it.id == bookA }
            assertTrue(bookOnServer.collectionIds.isEmpty())

            // Delete a pending create: only the delete goes to the server.
            val temp = assertIs<LibraryWriteResult.Queued>(device.bookEdit.createCollection("Temp"))
            assertIs<LibraryWriteResult.Queued>(device.bookEdit.deleteCollection(temp.id))
            val pendingRow = device.database.outboxDao().get(OutboxKinds.COLLECTION, temp.id)!!
            assertEquals("delete", page_nostos_payload_op(pendingRow.payload))
            server.resetRequestLog()
            syncOk(device)
            assertTrue(server.collectionsSnapshot().none { it.id == temp.id })
            assertTrue(server.requestLog.none { it.method == "POST" && it.path == "/mobile/v1/collections" })
            assertTrue(server.requestLog.any { it.method == "DELETE" && it.path == "/mobile/v1/collections/${temp.id}" })
            assertEquals(0, device.database.outboxDao().count())
            device.close()
        }

    @Test
    fun aCollectionThatAlreadyExistsOnTheServerTakesOverTheLocalOne(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            server.addBook(FakeBook(id = bookA, workId = work1, title = "Book"))
            val device = createTestDevice(server, clock)
            syncOk(device)

            val serverId = "019b6f3e-6666-7000-8000-000000000031"
            server.addCollection(FakeCollection(serverId, "Classics"))
            val localId = assertIs<LibraryWriteResult.Queued>(device.bookEdit.createCollection("Classics")).id
            val childId = assertIs<LibraryWriteResult.Queued>(device.bookEdit.createCollection("Greek", localId)).id
            device.bookEdit.setCollections(bookA, listOf(localId, childId))
            server.forcedError = { request ->
                if (request.method == "POST" &&
                    request.path == "/mobile/v1/collections" &&
                    request.body
                        ?.decodeToString()
                        .orEmpty()
                        .contains(localId) &&
                    !request.body
                        ?.decodeToString()
                        .orEmpty()
                        .contains("parent_id\":\"")
                ) {
                    FakeResponse(
                        status = 201,
                        headers = mapOf("Content-Type" to "application/json"),
                        body = """{"id":"$serverId","name":"Classics","parent_id":null}""".encodeToByteArray(),
                    )
                } else {
                    null
                }
            }
            syncOk(device)

            assertEquals(0, device.database.outboxDao().count())
            val collections =
                device.library
                    .observeCollections()
                    .first()
                    .associateBy { it.id }
            assertEquals(setOf(serverId, childId), collections.keys)
            assertEquals(serverId, collections.getValue(childId).parentId)
            assertEquals(
                setOf(serverId, childId),
                device.database
                    .bookCollectionDao()
                    .collectionsOf(bookA)
                    .toSet(),
            )
            assertTrue(
                device.bookEdit
                    .observeFailures()
                    .first()
                    .isEmpty(),
            )
            device.close()
        }

    @Test
    fun aRenamedWaitingParentIsStillSentBeforeItsChild(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            val device = createTestDevice(server, clock)
            syncOk(device)

            val parentId = assertIs<LibraryWriteResult.Queued>(device.bookEdit.createCollection("Parent")).id
            clock.advance(1_000)
            val childId = assertIs<LibraryWriteResult.Queued>(device.bookEdit.createCollection("Child", parentId)).id
            clock.advance(1_000)
            device.bookEdit.updateCollection(parentId, "Renamed", null)
            syncOk(device)

            assertTrue(
                device.bookEdit
                    .observeFailures()
                    .first()
                    .isEmpty(),
            )
            assertEquals(
                mapOf(parentId to "Renamed", childId to "Child"),
                server.collectionsSnapshot().associate { it.id to it.name },
            )
            device.close()
        }

    @Test
    fun rejectedCollectionUpdateIsDroppedShownAndReverted(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            val collectionId = "019b6f3e-6666-7000-8000-000000000009"
            server.addCollection(FakeCollection(collectionId, "Original Shelf"))
            val device = createTestDevice(server, clock)
            syncOk(device)

            assertIs<LibraryWriteResult.Queued>(
                device.bookEdit.updateCollection(collectionId, "Moved", parentId = null),
            )
            server.forcedError = { request ->
                if (request.method == "PUT" && request.path == "/mobile/v1/collections/$collectionId") {
                    jsonError(409, "A collection cannot move under its own descendant.")
                } else {
                    null
                }
            }
            syncOk(device)
            assertEquals(0, device.database.outboxDao().count())
            assertEquals(
                "Original Shelf",
                device.library
                    .observeCollections()
                    .first()
                    .single()
                    .name,
            )
            val failure =
                device.bookEdit
                    .observeFailures()
                    .first()
                    .single()
            assertEquals(LibraryWriteKind.Collection, failure.kind)
            assertEquals(collectionId, failure.entityId)
            assertEquals(409, failure.status)
            device.close()
        }

    @Test
    fun editionsLinkUnlinkAndSuggestionsUseTheNetworkAndRefreshTheLibrary(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            server.addBook(FakeBook(id = bookA, workId = work1, title = "Shared Title", author = "Author", type = "ebook"))
            server.addBook(FakeBook(id = bookB, workId = work2, title = "Shared Title", author = "Author", type = "audiobook"))
            val device = createTestDevice(server, clock)
            syncOk(device)

            val suggestions = assertIs<EditionSuggestionsResult.Found>(device.bookEdit.editionSuggestions(bookA))
            assertEquals(listOf(bookB), suggestions.books.map { it.id })

            assertEquals(LibraryWriteResult.Applied(bookB), device.bookEdit.linkEditions(bookB, bookA))
            assertEquals(
                server.booksSnapshot().first { it.id == bookA }.let { it.workId ?: it.id },
                server.booksSnapshot().first { it.id == bookB }.let { it.workId ?: it.id },
            )
            val grouped = device.library.observeLibrary(sort = LibrarySort.Title, limit = 10).first()
            assertEquals(1, grouped.size)
            assertEquals(2, grouped.single().editionCount)
            assertEquals(2, grouped.single().editionTypes.size)

            assertEquals(LibraryWriteResult.Applied(bookB), device.bookEdit.unlinkEdition(bookB))
            assertFalse(
                server.booksSnapshot().first { it.id == bookA }.let { it.workId ?: it.id } ==
                    server.booksSnapshot().first { it.id == bookB }.let { it.workId ?: it.id },
            )
            assertEquals(
                2,
                device.library
                    .observeLibrary(sort = LibrarySort.Title, limit = 10)
                    .first()
                    .size,
            )
            assertEquals(0, device.database.outboxDao().count())

            server.forcedError = { request ->
                if (request.method == "POST" && request.path == "/mobile/v1/books/$bookB/work/link") {
                    jsonError(404, "Target book not found.")
                } else {
                    null
                }
            }
            val rejected = assertIs<LibraryWriteResult.Rejected>(device.bookEdit.linkEditions(bookB, bookA))
            assertEquals(404, rejected.status)
            assertEquals("Target book not found.", rejected.message)
            device.close()
        }

    @Test
    fun librarySortsFiltersCountsAndNewBookFields(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            val work3 = "019b6f3e-5555-7000-8000-000000000003"
            val work4 = "019b6f3e-5555-7000-8000-000000000004"
            val alpha =
                server.addBook(
                    FakeBook(
                        id = bookA,
                        workId = work1,
                        title = "Alpha",
                        author = "Ann",
                        rating = 3,
                        collectionIds = listOf("019b6f3e-6666-7000-8000-000000000001"),
                        pageCount = 320,
                        personalReview = "Alpha review",
                        editionRating = 2,
                        editionReview = "Edition review",
                        publisher = "Publisher",
                        placeOfPublication = "Stockholm",
                        isbn = "9780143127741",
                        asin = "B000",
                        edition = "2nd",
                        editor = "Editor",
                        translator = "Translator",
                        categories = "Fiction",
                        firstPublished = "1850",
                        editionDescription = "Edition blurb",
                        editionSubtitle = "Edition subtitle",
                    ),
                )
            server.addBook(
                FakeBook(
                    id = bookB,
                    workId = work1,
                    type = "audiobook",
                    title = "Alpha Audio",
                    author = "Ann",
                    rating = 3,
                    collectionIds = listOf("019b6f3e-6666-7000-8000-000000000001"),
                ),
            )
            server.setServerProgress(bookB, "audio:10", 100, clock.nowMillis(), "finished")
            val beta =
                server.addBook(
                    FakeBook(
                        id = bookC,
                        workId = work2,
                        type = "physical",
                        title = "Beta",
                        author = "Bob",
                        rating = 5,
                        favourite = true,
                    ),
                )
            val gammaId = "019b6f3e-4444-7000-8000-000000000014"
            val gamma =
                server.addBook(
                    FakeBook(
                        id = gammaId,
                        workId = work3,
                        title = "Gamma",
                        author = "Cid",
                        rating = 4,
                        favourite = true,
                    ),
                )
            server.setBookFile(gamma.id, byteArrayOf(1, 2, 3), fileName = "gamma.pdf")
            val deltaId = "019b6f3e-4444-7000-8000-000000000015"
            server.addBook(
                FakeBook(
                    id = deltaId,
                    workId = work4,
                    type = "audiobook",
                    title = "Delta",
                    author = "Dan",
                    rating = 5,
                    collectionIds = listOf("019b6f3e-6666-7000-8000-000000000001"),
                ),
            )
            server.addCollection(FakeCollection("019b6f3e-6666-7000-8000-000000000001", "Favorites"))
            server.setServerProgress(alpha.id, "epubcfi(/6/2!/4/2,/1:0)", 100, clock.nowMillis(), "finished")
            clock.advance(1000)
            server.setServerProgress(gamma.id, "{\"page\":50}", 50, clock.nowMillis(), "reading")
            clock.advance(1000)
            server.setServerProgress(deltaId, "audio:10", 100, clock.nowMillis(), "finished")

            val device = createTestDevice(server, clock)
            syncOk(device)

            val book = device.library.book(alpha.id)!!
            assertEquals(320, book.pageCount)
            assertEquals("Alpha review", book.personalReview)
            assertEquals(2, book.editionRating)
            assertEquals("Edition review", book.editionReview)
            assertEquals("Publisher", book.publisher)
            assertEquals("Stockholm", book.placeOfPublication)
            assertEquals("9780143127741", book.isbn)
            assertEquals("B000", book.asin)
            assertEquals("2nd", book.edition)
            assertEquals("Editor", book.editor)
            assertEquals("Translator", book.translator)
            assertEquals("Fiction", book.categories)
            assertEquals("1850", book.firstPublished)
            assertEquals("Edition blurb", book.editionDescription)
            assertEquals("Edition subtitle", book.editionSubtitle)
            val summary =
                device.library
                    .observeBookDetail(alpha.id)
                    .first()!!
                    .book
            assertEquals(320, summary.pageCount)
            assertEquals("Alpha review", summary.personalReview)
            val listSummary =
                device.library
                    .observeLibrary(limit = 10)
                    .first()
                    .first { it.workId == work1 }
            assertEquals(320, listSummary.pageCount)
            assertEquals("Alpha review", listSummary.personalReview)
            assertEquals(2, listSummary.editionRating)
            assertEquals("Publisher", listSummary.publisher)
            assertEquals("1850", listSummary.firstPublished)

            val highestRated = device.library.observeLibrary(sort = LibrarySort.HighestRated, limit = 10).first()
            assertEquals(listOf(beta.id, deltaId, gammaId, bookA), highestRated.map { it.id })

            val recentlyFinished =
                device.library.observeLibrary(sort = LibrarySort.RecentlyFinished, limit = 10).first()
            assertEquals(listOf(deltaId, bookA), recentlyFinished.take(2).map { it.id })
            assertEquals(setOf(beta.id, gammaId), recentlyFinished.drop(2).map { it.id }.toSet())

            assertEquals(
                setOf(beta.id, gammaId),
                device.library
                    .observeLibrary(LibraryFilter(favourites = true), limit = 10)
                    .first()
                    .map { it.id }
                    .toSet(),
            )
            assertEquals(
                setOf(beta.id, gammaId),
                device.library
                    .observeLibrary(LibraryFilter(unsorted = true), limit = 10)
                    .first()
                    .map { it.id }
                    .toSet(),
            )
            assertEquals(
                setOf(bookA, deltaId),
                device.library
                    .observeLibrary(LibraryFilter(unsorted = false), limit = 10)
                    .first()
                    .map { it.id }
                    .toSet(),
            )
            assertEquals(
                listOf(gammaId),
                device.library
                    .observeLibrary(LibraryFilter(format = LibraryFilter.FORMAT_PDF), limit = 10)
                    .first()
                    .map { it.id },
            )
            assertEquals(
                listOf(gammaId),
                device.library
                    .observeLibrary(LibraryFilter(favourites = true, unsorted = true, format = "PDF"), limit = 10)
                    .first()
                    .map { it.id },
            )

            val counts = device.library.observeCounts().first()
            assertEquals(4, counts.all)
            assertEquals(1, counts.notStarted)
            assertEquals(1, counts.reading)
            assertEquals(2, counts.favourites)
            assertEquals(2, counts.finished)
            assertEquals(2, counts.unsorted)
            assertEquals(2, counts.audiobooks)
            assertEquals(1, counts.ebooks)
            assertEquals(1, counts.pdfs)
            assertEquals(1, counts.physical)
            assertEquals(2, counts.collections["019b6f3e-6666-7000-8000-000000000001"])
            assertEquals(counts, device.library.counts())
            assertEquals(
                listOf(alpha.id),
                device.library
                    .observeLibrary(LibraryFilter(type = BookType.Ebook), limit = 10)
                    .first()
                    .map { it.id },
            )
            device.close()
        }

    @Test
    fun batchCollectionAndDeleteMethodsWriteEachBookInOneCall(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            val c1 = "019b6f3e-6666-7000-8000-000000000001"
            val c2 = "019b6f3e-6666-7000-8000-000000000002"
            server.addCollection(FakeCollection(c1, "One"))
            server.addCollection(FakeCollection(c2, "Two"))
            server.addBook(FakeBook(id = bookA, title = "Alpha"))
            server.addBook(FakeBook(id = bookB, title = "Beta"))
            server.addBook(FakeBook(id = bookC, title = "Gamma"))
            val device = createTestDevice(server, clock)
            syncOk(device)

            assertIs<LibraryWriteResult.Queued>(device.bookEdit.addBooksToCollection(listOf(bookA, bookB, bookA), c1))
            assertEquals(listOf(c1), device.library.observeBookCollectionIds(bookA).first())
            assertEquals(listOf(c1), device.library.observeBookCollectionIds(bookB).first())
            assertEquals(
                2,
                device.database
                    .outboxDao()
                    .forKind(OutboxKinds.BOOK_EDIT)
                    .size,
            )
            assertIs<LibraryWriteResult.Invalid>(device.bookEdit.addBooksToCollection(listOf(bookA, bookB), c1))
            syncOk(device)
            assertEquals(
                setOf(c1),
                server
                    .booksSnapshot()
                    .first { it.id == bookA }
                    .collectionIds
                    .toSet(),
            )
            assertEquals(
                setOf(c1),
                server
                    .booksSnapshot()
                    .first { it.id == bookB }
                    .collectionIds
                    .toSet(),
            )

            assertIs<LibraryWriteResult.Queued>(device.bookEdit.removeBooksFromCollection(listOf(bookA, bookB), c1))
            assertEquals(emptyList<String>(), device.library.observeBookCollectionIds(bookA).first())
            assertEquals(emptyList<String>(), device.library.observeBookCollectionIds(bookB).first())
            syncOk(device)
            assertTrue(
                server
                    .booksSnapshot()
                    .first { it.id == bookA }
                    .collectionIds
                    .isEmpty(),
            )

            assertIs<LibraryWriteResult.Queued>(device.bookEdit.addBooksToCollection(listOf(bookA, bookB), c2))
            assertIs<LibraryWriteResult.Queued>(device.bookEdit.deleteBooks(listOf(bookA, bookB, bookA)))
            assertNull(device.library.book(bookA))
            assertNull(device.library.book(bookB))
            assertNotNull(device.library.book(bookC))
            assertEquals(
                2,
                device.database
                    .outboxDao()
                    .forKind(OutboxKinds.BOOK_DELETE)
                    .size,
            )
            syncOk(device)
            assertTrue(server.bookIds().none { it == bookA || it == bookB })
            assertTrue(server.bookIds().any { it == bookC })
            assertIs<LibraryWriteResult.Invalid>(device.bookEdit.deleteBooks(listOf(bookA)))
            device.close()
        }
}

private fun page_nostos_payload_op(payload: String?): String? =
    page.nostos.shared.repository
        .decodeCollectionPayload(payload)
        ?.op
