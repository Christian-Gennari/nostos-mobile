package page.nostos.shared.sync

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import page.nostos.shared.auth.AccountState
import page.nostos.shared.auth.Session
import page.nostos.shared.protocol.NostosError
import page.nostos.shared.repository.AnnotationDraft
import page.nostos.shared.repository.AnnotationRepository
import page.nostos.shared.repository.ReadingStatus
import page.nostos.shared.repository.TopicDraft
import page.nostos.shared.store.AccountStates
import page.nostos.shared.store.OutboxKinds
import page.nostos.shared.support.Cut
import page.nostos.shared.support.CutKind
import page.nostos.shared.support.FakeBook
import page.nostos.shared.support.FakeCollection
import page.nostos.shared.support.FakeNostosServer
import page.nostos.shared.support.FakeNote
import page.nostos.shared.support.FakeResponse
import page.nostos.shared.support.FakeTopic
import page.nostos.shared.support.MutableClock
import page.nostos.shared.support.SkewedClock
import page.nostos.shared.support.TestDevice
import page.nostos.shared.support.assertDeviceMatchesServer
import page.nostos.shared.support.assertDevicesEqual
import page.nostos.shared.support.createTestDevice
import page.nostos.shared.util.IsoTime
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SyncEngineTest {
    private val bookId = "019b6f3e-4444-7000-8000-000000000001"
    private val noteId = "019b6f3e-3333-7000-8000-000000000001"
    private val topicId = "019b6f3e-1111-7000-8000-000000000001"

    private fun seedBook(server: FakeNostosServer): FakeBook =
        server.addBook(
            FakeBook(
                id = bookId,
                title = "Seed Book",
                author = "An Author",
            ),
        )

    private suspend fun syncOk(device: TestDevice): SyncResult.Success {
        val result = device.engine.syncNow()
        assertIs<SyncResult.Success>(result, "expected success on ${device.name}, got $result")
        return result
    }

    private suspend fun syncWithRetries(device: TestDevice): Int {
        var attempts = 0
        while (attempts < 6) {
            attempts++
            when (val result = device.engine.syncNow()) {
                is SyncResult.Success -> return attempts
                is SyncResult.Failed -> assertIs<NostosError.Offline>(result.error, "cut should look offline: ${result.error}")
                is SyncResult.SignedOut -> error("unexpected signed out")
            }
        }
        error("sync did not recover from the cut")
    }

    @Test
    fun libraryPagesStopWhenRevisionIsUnchangedAndRetryWhenItMoves(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            repeat(205) { index ->
                server.addBook(
                    FakeBook(
                        id = "019b6f3e-4444-7000-8000-${index.toString().padStart(12, '0')}",
                        title = "Book $index",
                        author = "Author ${index % 7}",
                    ),
                )
            }
            server.addCollection(FakeCollection("c1", "Shelf"))
            val device = createTestDevice(server, clock)
            syncOk(device)
            assertEquals(
                205,
                device.library
                    .observeLibrary(limit = 1000)
                    .first()
                    .size,
            )
            assertEquals(
                "Shelf",
                device.library
                    .observeCollections()
                    .first()
                    .single()
                    .name,
            )
            val firstSyncLibraryCalls =
                server.requestLog.count { it.path == "/mobile/v1/library" || it.path == "/mobile/v1/collections" }
            assertTrue(firstSyncLibraryCalls >= 3, "expected revision, pages and collections, got $firstSyncLibraryCalls")
            assertTrue(server.requestLog.count { it.path == "/mobile/v1/library" } == 2)

            server.resetRequestLog()
            syncOk(device)
            assertEquals(
                listOf(
                    "/mobile/v1/capabilities",
                    "/mobile/v1/topics/sync",
                    "/mobile/v1/annotations/sync",
                    "/mobile/v1/progress/sync",
                    "/mobile/v1/library/revision",
                ),
                server.requestLog.map { it.path },
                "an unchanged revision stops before reading pages or collections",
            )

            // A book added between two pages changes the revision: the client starts again.
            server.addBook(FakeBook(id = "019b6f3e-4444-7000-8000-000000000888", title = "Forces a new revision"))
            val nextId = "019b6f3e-4444-7000-8000-000000000999"
            var added = false
            server.resetRequestLog()
            server.afterHandle = { request ->
                if (!added && request.path == "/mobile/v1/library" && request.query["after"] == null) {
                    added = true
                    server.addBook(FakeBook(id = nextId, title = "Added between pages"))
                }
            }
            syncOk(device)
            assertTrue(added)
            assertTrue(
                device.library
                    .observeLibrary(limit = 1000)
                    .first()
                    .any { it.id == nextId },
            )
            assertTrue(server.requestLog.count { it.path == "/mobile/v1/library" } >= 4, "two full page passes")
            device.close()
        }

    @Test
    fun libraryRetriesAtMostThreeTimesAndKeepsTheOldSnapshotWhenRevisionKeepsMoving(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            repeat(205) { index ->
                server.addBook(
                    FakeBook(
                        id = "019b6f3e-4444-7000-8000-${index.toString().padStart(12, '0')}",
                        title = "Book $index",
                    ),
                )
            }
            val removedId = "019b6f3e-4444-7000-8000-000000000777"
            val removed = server.addBook(FakeBook(id = removedId, title = "Soon Removed"))
            val device = createTestDevice(server, clock)
            syncOk(device)
            assertTrue(
                device.library
                    .observeLibrary(limit = 1000)
                    .first()
                    .any { it.id == removed.id },
            )

            server.deleteBook(removedId)
            var firstPages = 0
            server.resetRequestLog()
            server.afterHandle = { request ->
                if (request.path == "/mobile/v1/library" && request.query["after"] == null) {
                    firstPages += 1
                    server.addBook(
                        FakeBook(
                            id = "019b6f3e-4444-7000-8000-${(1000 + firstPages).toString().padStart(12, '0')}",
                            title = "Moving $firstPages",
                        ),
                    )
                }
            }
            val result = syncOk(device)
            assertFalse(result.libraryChanged)
            assertEquals(3, firstPages, "at most three attempts, each with two pages")
            assertEquals(6, server.requestLog.count { it.path == "/mobile/v1/library" })
            // Old snapshot is kept because the first and last revisions never matched.
            assertTrue(
                device.library
                    .observeLibrary(limit = 1000)
                    .first()
                    .any { it.id == removedId },
            )
            // The next sync with a stable revision removes the book.
            server.afterHandle = null
            val next = syncOk(device)
            assertTrue(next.libraryChanged)
            assertTrue(
                device.library
                    .observeLibrary(limit = 1000)
                    .first()
                    .none { it.id == removedId },
            )
            device.close()
        }

    @Test
    fun removedBookKeepsUnsentLocalAnnotation(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            val book = seedBook(server)
            val device = createTestDevice(server, clock)
            syncOk(device)
            val localId =
                device.annotations.save(
                    AnnotationDraft(
                        bookId = book.id,
                        content = "Local note for a removed book",
                        selectedText = "Local quote",
                        cfiRange = "epubcfi(/6/2!/4/2,/1:0,/1:4)",
                    ),
                )
            server.deleteBook(book.id)
            syncOk(device)
            assertTrue(
                device.library
                    .observeLibrary(limit = 10)
                    .first()
                    .isEmpty(),
            )
            assertNotNull(device.database.annotationDao().get(localId), "local annotation row is kept after the book is removed")
            assertEquals("Local note for a removed book", device.annotations.get(localId)?.content)
            device.close()
        }

    @Test
    fun twoDevicesEditingOneNoteKeepBothTextsAndDeleteWinsOverStaleEdit(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            seedBook(server)
            val tokenA = server.issueToken()
            val tokenB = server.issueToken()
            val a = createTestDevice(server, clock, name = "Phone A", token = tokenA)
            val b = createTestDevice(server, clock, name = "Phone B", token = tokenB)
            syncOk(a)
            syncOk(b)

            val id =
                a.annotations.save(
                    AnnotationDraft(
                        bookId = bookId,
                        selectedText = "Quote",
                        content = "Original note",
                        cfiRange = "epubcfi(/6/2!/4/2,/1:0,/1:5)",
                    ),
                )
            syncOk(a)
            syncOk(b)
            assertNotNull(b.annotations.get(id))

            // Both phones edit offline, for days, against the same base version.
            clock.advance(3L * 86_400_000L)
            b.annotations.save(
                AnnotationDraft(
                    id = id,
                    bookId = bookId,
                    selectedText = "Quote",
                    content = "Phone B edit",
                    cfiRange = "epubcfi(/6/2!/4/2,/1:0,/1:5)",
                ),
            )
            clock.advance(2000)
            a.annotations.save(
                AnnotationDraft(
                    id = id,
                    bookId = bookId,
                    selectedText = "Quote",
                    content = "Phone A edit",
                    cfiRange = "epubcfi(/6/2!/4/2,/1:0,/1:5)",
                ),
            )
            clock.advance(2000)
            syncOk(a)
            clock.advance(2000)
            syncOk(b)
            clock.advance(2000)
            syncOk(a)
            val mergedContent = a.annotations.get(id)!!.content
            assertTrue(mergedContent.contains("Phone A edit"), mergedContent)
            assertTrue(mergedContent.contains("Phone B edit"), mergedContent)
            assertTrue(mergedContent.contains("--- Merged from Ruelle ("), mergedContent)
            assertEquals(mergedContent, b.annotations.get(id)!!.content)
            assertEquals(1, server.notesSnapshot().size, "no duplicate note on the server")
            assertEquals(
                1,
                a.annotations
                    .observeRecent(limit = 50)
                    .first()
                    .size,
            )
            assertEquals(
                1,
                b.annotations
                    .observeRecent(limit = 50)
                    .first()
                    .size,
            )
            assertDeviceMatchesServer(a, server)
            assertDeviceMatchesServer(b, server)
            assertDevicesEqual(a, b)

            // Delete on one phone, then a stale edit on the other: delete wins.
            clock.advance(2000)
            assertTrue(a.annotations.delete(id))
            clock.advance(AnnotationRepository.UNDO_WINDOW_MILLIS)
            syncOk(a)
            clock.advance(2000)
            b.annotations.save(
                AnnotationDraft(
                    id = id,
                    bookId = bookId,
                    selectedText = "Quote",
                    content = "Stale edit after delete",
                    cfiRange = "epubcfi(/6/2!/4/2,/1:0,/1:5)",
                ),
            )
            syncOk(b)
            syncOk(a)
            assertNull(a.annotations.get(id))
            assertNull(b.annotations.get(id))
            assertTrue(server.notesSnapshot().isEmpty())
            assertTrue(server.noteTombstonesSnapshot().any { it.noteId == id })
            assertTrue(
                a.annotations
                    .observeRecent(limit = 50)
                    .first()
                    .isEmpty(),
            )
            assertTrue(
                b.annotations
                    .observeRecent(limit = 50)
                    .first()
                    .isEmpty(),
            )
            assertDeviceMatchesServer(a, server)
            assertDeviceMatchesServer(b, server)
            assertDevicesEqual(a, b)
            a.close()
            b.close()
        }

    @Test
    fun scenarioSurvivesACutAtEveryRequestAndEveryCutPoint(): Unit =
        runBlocking {
            fun seed(clock: MutableClock): FakeNostosServer {
                val server = FakeNostosServer(clock)
                seedBook(server)
                server.addTopic(
                    FakeTopic(
                        id = topicId,
                        name = "Ataraxia",
                        normalizedName = "ATARAXIA",
                        description = "Calm",
                        kindId = "11111111-0000-0000-0000-000000000002",
                        kindSource = "reader",
                    ),
                )
                server.addNote(
                    FakeNote(
                        id = noteId,
                        bookId = bookId,
                        kind = "note",
                        selectedText = "Quote",
                        content = "Original in [[Ataraxia]]",
                        highlightColour = "sage",
                        cfiRange = "epubcfi(/6/2!/4/2,/1:0,/1:5)",
                        sourceAnchorKind = "epub_cfi",
                        sourceAnchorValue = "epubcfi(/6/2!/4/2,/1:0)",
                        topicIds = mutableSetOf(topicId),
                        createdAt = clock.nowMillis(),
                        updatedAt = clock.nowMillis(),
                    ),
                )
                server.setServerProgress(bookId, "epubcfi(/6/2!/4/2,/1:0)", 30, clock.nowMillis(), "reading")
                return server
            }

            data class ScenarioOutcome(
                val a: TestDevice,
                val b: TestDevice,
                val editedId: String,
                val offlineId: String,
                val deletedId: String,
            )

            suspend fun scenario(
                server: FakeNostosServer,
                clock: MutableClock,
            ): ScenarioOutcome {
                val a = createTestDevice(server, clock, name = "Phone A", token = server.issueToken())
                val b = createTestDevice(server, clock, name = "Phone B", token = server.issueToken())
                syncWithRetries(a)
                syncWithRetries(b)

                // Edit on phone A, edit on phone B, then sync both.
                a.annotations.save(
                    AnnotationDraft(
                        id = noteId,
                        bookId = bookId,
                        selectedText = "Quote",
                        content = "Edited on phone A",
                        highlightColour = "amber",
                        cfiRange = "epubcfi(/6/2!/4/2,/1:0,/1:5)",
                    ),
                )
                b.annotations.save(
                    AnnotationDraft(
                        id = noteId,
                        bookId = bookId,
                        selectedText = "Quote",
                        content = "Edited on phone B",
                        highlightColour = "blue",
                        cfiRange = "epubcfi(/6/2!/4/2,/1:0,/1:5)",
                    ),
                )
                clock.advance(2000)
                syncWithRetries(a)
                clock.advance(2000)
                syncWithRetries(b)

                // Delete on phone A.
                clock.advance(2000)
                assertTrue(a.annotations.delete(noteId))
                clock.advance(AnnotationRepository.UNDO_WINDOW_MILLIS)
                syncWithRetries(a)

                // Edit after the delete on phone B, then create a new note on phone A.
                clock.advance(2000)
                b.annotations.save(
                    AnnotationDraft(
                        id = noteId,
                        bookId = bookId,
                        selectedText = "Quote",
                        content = "Edited on phone B after the delete",
                        cfiRange = "epubcfi(/6/2!/4/2,/1:0,/1:5)",
                    ),
                )
                syncWithRetries(b)
                clock.advance(2000)
                val editedId =
                    a.annotations.save(
                        AnnotationDraft(
                            bookId = bookId,
                            selectedText = "New quote",
                            content = "New note after delete",
                            cfiRange = "epubcfi(/6/2!/4/2,/1:6,/1:9)",
                        ),
                    )
                syncWithRetries(a)
                syncWithRetries(b)

                // Edit after a lost answer: try once, edit again, then sync.
                clock.advance(2000)
                a.annotations.save(
                    AnnotationDraft(
                        id = editedId,
                        bookId = bookId,
                        selectedText = "New quote",
                        content = "Edit before lost answer",
                        highlightColour = "amber",
                        cfiRange = "epubcfi(/6/2!/4/2,/1:6,/1:9)",
                    ),
                )
                a.engine.syncNow()
                clock.advance(2000)
                a.annotations.save(
                    AnnotationDraft(
                        id = editedId,
                        bookId = bookId,
                        selectedText = "New quote",
                        content = "Edit after lost answer",
                        highlightColour = "blue",
                        cfiRange = "epubcfi(/6/2!/4/2,/1:6,/1:9)",
                    ),
                )
                syncWithRetries(a)
                clock.advance(2000)
                syncWithRetries(b)

                // Delete after a lost create: try once, delete, then sync.
                clock.advance(2000)
                val deletedId =
                    a.annotations.save(
                        AnnotationDraft(
                            bookId = bookId,
                            selectedText = "Transient quote",
                            content = "Delete after lost create",
                            cfiRange = "epubcfi(/6/2!/4/2,/1:10,/1:14)",
                        ),
                    )
                a.engine.syncNow()
                assertTrue(a.annotations.delete(deletedId))
                clock.advance(AnnotationRepository.UNDO_WINDOW_MILLIS)
                syncWithRetries(a)
                clock.advance(2000)
                syncWithRetries(b)

                // A new highlight made offline on A before B's last sync; B's
                // last cursor is older than the upload by more than the overlap.
                clock.advance(2000)
                val offlineId =
                    a.annotations.save(
                        AnnotationDraft(
                            bookId = bookId,
                            selectedText = "Offline quote",
                            content = "Highlight made offline on A",
                            highlightColour = "sage",
                            cfiRange = "epubcfi(/6/2!/4/2,/1:20,/1:25)",
                        ),
                    )
                clock.advance(3 * 60_000L)
                syncWithRetries(b)
                clock.advance(3 * 60_000L)
                syncWithRetries(a)
                clock.advance(2000)
                syncWithRetries(b)
                return ScenarioOutcome(a, b, editedId, offlineId, deletedId)
            }

            suspend fun verify(
                server: FakeNostosServer,
                outcome: ScenarioOutcome,
            ) {
                val a = outcome.a
                val b = outcome.b
                val serverNotes = server.notesSnapshot()
                assertEquals(2, serverNotes.size, "nothing doubled on the server")
                val edited = serverNotes.single { it.id == outcome.editedId }
                assertTrue(edited.content.contains("Edit after lost answer"), edited.content)
                val offline = serverNotes.single { it.id == outcome.offlineId }
                assertEquals("Highlight made offline on A", offline.content)
                assertTrue(server.noteTombstonesSnapshot().any { it.noteId == noteId })
                assertTrue(server.noteTombstonesSnapshot().any { it.noteId == outcome.deletedId })
                assertEquals(listOf(topicId), server.topicsSnapshot().map { it.id })
                assertEquals(
                    2,
                    a.annotations
                        .observeRecent(limit = 50)
                        .first()
                        .size,
                )
                assertEquals(
                    2,
                    b.annotations
                        .observeRecent(limit = 50)
                        .first()
                        .size,
                )
                assertEquals("Highlight made offline on A", a.annotations.get(outcome.offlineId)?.content)
                assertEquals("Highlight made offline on A", b.annotations.get(outcome.offlineId)?.content)
                assertNull(a.annotations.get(outcome.deletedId))
                assertNull(b.annotations.get(outcome.deletedId))
                assertEquals(0, a.database.outboxDao().count())
                assertEquals(0, b.database.outboxDao().count())
                assertDeviceMatchesServer(a, server)
                assertDeviceMatchesServer(b, server)
                assertDevicesEqual(a, b)
                a.close()
                b.close()
            }

            // Count the requests of one clean scenario first.
            val countClock = MutableClock()
            val countServer = seed(countClock)
            val countOutcome = scenario(countServer, countClock)
            verify(countServer, countOutcome)
            val totalRequests = countServer.requestLog.size
            assertTrue(totalRequests > 20, "scenario should exercise many requests, got $totalRequests")
            println("Scenario uses $totalRequests requests; testing every cut point")

            var runs = 0
            for (index in 0 until totalRequests) {
                for (kind in CutKind.entries) {
                    val clock = MutableClock()
                    val server = seed(clock)
                    server.cut = Cut(index, kind)
                    val outcome = scenario(server, clock)
                    verify(server, outcome)
                    runs += 1
                }
            }
            assertEquals(totalRequests * CutKind.entries.size, runs)
        }

    @Test
    fun progressExposesRemotePositionAndWrongPhoneClockUsesServerTimeDifference(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            val book = seedBook(server)
            val phoneA = createTestDevice(server, clock, name = "Phone A", token = server.issueToken())
            syncOk(phoneA)
            phoneA.progress.save(book.id, "phone:10", 10.0, ReadingStatus.Reading)
            syncOk(phoneA)
            phoneA.progress.openBook(book.id)

            // Another device (the web reader) moves ahead while the book is open.
            clock.advance(10 * 60_000L)
            server.setServerProgress(book.id, "web:42", 42, clock.nowMillis(), "reading")
            syncOk(phoneA)
            val state = phoneA.progress.get(book.id)!!
            assertEquals("phone:10", state.locator, "the local position is never replaced silently")
            assertEquals(10.0, state.percent)
            val remote = assertNotNull(state.remotePosition)
            assertEquals("web:42", remote.locator)
            assertEquals(42.0, remote.percent)
            assertEquals(ReadingStatus.Reading, remote.readingStatus)
            assertTrue(phoneA.progress.get(book.id)!!.remotePosition != null)
            assertEquals(
                10.0,
                phoneA.library
                    .observeLibrary(limit = 10)
                    .first()
                    .single()
                    .progressPercent,
                "the book row keeps the local position while the offer is open",
            )

            // Accepting the remote position jumps and queues it.
            assertTrue(phoneA.progress.acceptRemote(book.id))
            val accepted = phoneA.progress.get(book.id)!!
            assertEquals("web:42", accepted.locator)
            assertNull(accepted.remotePosition)
            assertEquals(
                1,
                phoneA.database
                    .outboxDao()
                    .forKind(OutboxKinds.PROGRESS)
                    .size,
            )
            syncOk(phoneA)
            assertEquals(0, phoneA.database.outboxDao().count())
            assertEquals(42, server.progressOf(book.id)?.percent)

            // Dismissing a newer remote position leaves the local one.
            clock.advance(60_000)
            server.setServerProgress(book.id, "web:60", 60, clock.nowMillis(), "reading")
            syncOk(phoneA)
            assertEquals(
                "web:60",
                phoneA.progress
                    .get(book.id)
                    ?.remotePosition
                    ?.locator,
            )
            phoneA.progress.dismissRemote(book.id)
            val dismissed = phoneA.progress.get(book.id)!!
            assertEquals("web:42", dismissed.locator)
            assertNull(dismissed.remotePosition)

            // Phone B has a clock three days fast; its edit still wins by server time.
            val phoneB =
                createTestDevice(
                    server,
                    clock,
                    name = "Phone B",
                    localClock = SkewedClock(clock, 3L * 86_400_000L),
                    token = server.issueToken(),
                )
            syncOk(phoneB)
            clock.advance(60_000)
            phoneB.progress.save(book.id, "phoneB:55", 55.0, ReadingStatus.Reading)
            syncOk(phoneB)
            val serverProgress = server.progressOf(book.id)!!
            assertEquals(55, serverProgress.percent)
            assertEquals("phoneB:55", serverProgress.locator)
            val serverTime = IsoTime.parseOrNull(IsoTime.formatUtc(serverProgress.lastReadAt!!))!!
            assertEquals(serverTime, phoneB.progress.get(book.id)!!.updatedAtMillis)
            assertTrue(phoneB.progress.get(book.id)!!.updatedAtMillis > clock.nowMillis() - 3L * 86_400_000L)

            // Phone A sees B's newer position as a remote offer, not an auto-jump.
            syncOk(phoneA)
            val aState = phoneA.progress.get(book.id)!!
            assertEquals("web:42", aState.locator)
            assertEquals("phoneB:55", aState.remotePosition?.locator)
            assertEquals(55, server.progressOf(book.id)?.percent)
            phoneA.close()
            phoneB.close()
        }

    @Test
    fun unauthorisedMarksAccountSignedOutByServerAndKeepsDataAndOutbox(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            val book = seedBook(server)
            val token = server.issueToken()
            val device = createTestDevice(server, clock, name = "Phone", token = token)
            syncOk(device)
            val localId =
                device.annotations.save(
                    AnnotationDraft(
                        bookId = book.id,
                        selectedText = "Quote",
                        content = "Unsent after revoke",
                        cfiRange = "epubcfi(/6/2!/4/2,/1:0,/1:5)",
                    ),
                )
            server.revokeToken(token)
            val requestsBefore = server.requestCount
            val result = device.engine.syncNow()
            assertIs<SyncResult.SignedOut>(result)
            assertTrue(device.engine.status.value.signedOutByServer)
            assertIs<NostosError.Unauthorised>(device.engine.status.value.lastError)
            assertEquals(AccountState.SignedOutByServer, device.sessionStore.load()?.accountState)
            assertEquals(
                AccountStates.SIGNED_OUT_BY_SERVER,
                device.database
                    .serverAccountDao()
                    .get()
                    ?.state,
            )
            assertNull(device.tokenStore.load())
            assertEquals("Unsent after revoke", device.annotations.get(localId)?.content)
            assertEquals(1, device.database.outboxDao().count())
            assertEquals(
                1,
                device.library
                    .observeLibrary(limit = 10)
                    .first()
                    .size,
            )

            val requestsAfterSignedOut = server.requestCount
            assertTrue(requestsAfterSignedOut >= requestsBefore)
            assertIs<SyncResult.SignedOut>(device.engine.syncNow())
            assertEquals(requestsAfterSignedOut, server.requestCount, "a signed out account makes no new requests")

            // Pairing again with a fresh token keeps the outbox and syncs it.
            val newToken = server.issueToken()
            device.tokenStore.save(newToken)
            device.sessionStore.save(Session("https://nostos.test", "Phone", AccountState.SignedIn))
            val resumed = device.engine.syncNow()
            assertIs<SyncResult.Success>(resumed)
            assertFalse(device.engine.status.value.signedOutByServer)
            assertEquals(0, device.database.outboxDao().count())
            assertEquals("Unsent after revoke", server.notesSnapshot().single().content)
            assertEquals(localId, server.notesSnapshot().single().id)
            device.close()
        }

    @Test
    fun backoffWithJitterAndRateLimitedRetryAfter(): Unit =
        runBlocking {
            val backoff = Backoff(baseDelayMillis = 1000, maxDelayMillis = 8000, jitterFraction = 0.5)
            val random = Random(123)
            val first = backoff.delayMillis(1, random)
            assertTrue(first in 500..1000, "first delay $first")
            assertTrue(backoff.delayMillis(2, random) in 1000..2000)
            assertTrue(backoff.delayMillis(3, random) in 2000..4000)
            assertTrue(backoff.delayMillis(4, random) in 4000..8000)
            assertTrue(backoff.delayMillis(20, random) in 4000..8000)
            assertEquals(backoff.delayMillis(1, Random(9)), backoff.delayMillis(1, Random(9)))
            val noJitter = Backoff(baseDelayMillis = 1000, maxDelayMillis = 5000, jitterFraction = 0.0)
            assertEquals(1000, noJitter.delayMillis(1, random))
            assertEquals(4000, noJitter.delayMillis(3, random))
            assertEquals(5000, noJitter.delayMillis(10, random))

            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            seedBook(server)
            val delays = mutableListOf<Long>()
            val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
            val device = createTestDevice(server, clock, name = "Phone", scope = scope, sleeper = { delays += it })
            syncOk(device)
            assertEquals(0, delays.size)
            var failures = 1
            server.resetRequestLog()
            server.forcedError = { request ->
                if (request.path == "/mobile/v1/topics/sync" && failures > 0) {
                    failures -= 1
                    FakeResponse(
                        status = 429,
                        headers = mapOf("Content-Type" to "application/json", "Retry-After" to "3"),
                        body = """{"error":"slow down"}""".encodeToByteArray(),
                    )
                } else {
                    null
                }
            }
            val job = device.engine.requestSync()
            assertNotNull(job)
            withTimeout(5_000) { job.join() }
            assertEquals(listOf(3000L), delays, "Retry-After is honored exactly")
            assertEquals(0, device.engine.status.value.retryAttempt)
            assertIs<SyncResult.Success>(device.engine.syncNow())
            scope.cancel()
            device.close()
        }

    @Test
    fun oneSyncAtATimeAndARequestDuringSyncCausesOneMoreRound(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            seedBook(server)
            val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
            val device = createTestDevice(server, clock, name = "Phone", scope = scope)
            syncOk(device)

            val gate = CompletableDeferred<Unit>()
            val started = CompletableDeferred<Unit>()
            var blockFirst = true
            server.resetRequestLog()
            server.beforeHandle = {
                if (blockFirst) {
                    blockFirst = false
                    started.complete(Unit)
                    gate.await()
                }
            }
            val firstSync = async(Dispatchers.Default) { device.engine.syncNow() }
            withTimeout(5_000) { started.await() }
            val extra = device.engine.requestSync()
            gate.complete(Unit)
            val firstResult = withTimeout(5_000) { firstSync.await() }
            assertIs<SyncResult.Success>(firstResult)
            withTimeout(5_000) { extra?.join() }
            // Wait for any follow-up round to finish.
            withTimeout(5_000) {
                while (device.engine.status.value.running) delay(5)
            }
            val paths = server.requestLog.map { it.path }
            assertEquals(2, paths.count { it == "/mobile/v1/topics/sync" }, "exactly one extra round: $paths")
            assertEquals(2, paths.count { it == "/mobile/v1/annotations/sync" })
            assertEquals(10, paths.size)
            scope.cancel()
            device.close()
        }
}
