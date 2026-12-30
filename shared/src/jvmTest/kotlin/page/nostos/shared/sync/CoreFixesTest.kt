package page.nostos.shared.sync

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import page.nostos.shared.protocol.AnnotationDto
import page.nostos.shared.protocol.AnnotationsSyncRequest
import page.nostos.shared.protocol.NostosApi
import page.nostos.shared.protocol.NostosJson
import page.nostos.shared.protocol.ProgressEntryDto
import page.nostos.shared.protocol.ProgressSyncRequest
import page.nostos.shared.repository.AnnotationDraft
import page.nostos.shared.repository.AnnotationRepository
import page.nostos.shared.repository.PlacedState
import page.nostos.shared.repository.ReadingStatus
import page.nostos.shared.repository.TopicDraft
import page.nostos.shared.store.OutboxKinds
import page.nostos.shared.support.Cut
import page.nostos.shared.support.CutKind
import page.nostos.shared.support.FakeBook
import page.nostos.shared.support.FakeNostosServer
import page.nostos.shared.support.FakeNote
import page.nostos.shared.support.FakeResponse
import page.nostos.shared.support.FakeTopic
import page.nostos.shared.support.MutableClock
import page.nostos.shared.support.TestDevice
import page.nostos.shared.support.assertDeviceMatchesServer
import page.nostos.shared.support.createTestDevice
import page.nostos.shared.util.IsoTime
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CoreFixesTest {
    private val bookId = "019b6f3e-4444-7000-8000-000000000001"
    private val noteId = "019b6f3e-3333-7000-8000-000000000001"
    private val topicId = "019b6f3e-1111-7000-8000-000000000001"
    private val cfi = "epubcfi(/6/2!/4/2,/1:0,/1:10)"

    private suspend fun syncOk(device: TestDevice): SyncResult.Success {
        val result = device.engine.syncNow()
        assertIs<SyncResult.Success>(result, "expected success on ${device.name}, got $result")
        return result
    }

    private fun jsonError(
        status: Int,
        headers: Map<String, String> = emptyMap(),
    ): FakeResponse =
        FakeResponse(
            status = status,
            headers = mapOf("Content-Type" to "application/json") + headers,
            body = """{"error":"test error"}""".encodeToByteArray(),
        )

    @Test
    fun annotationContextAndReaderPlacedStateSurviveSyncWhenTextAndAnchorStayTheSame(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            val book = server.addBook(FakeBook(id = bookId, title = "Context Book"))
            val a = createTestDevice(server, clock, name = "Phone A", token = server.issueToken())
            val b = createTestDevice(server, clock, name = "Phone B", token = server.issueToken())
            syncOk(a)
            syncOk(b)

            val id =
                a.annotations.save(
                    AnnotationDraft(
                        bookId = book.id,
                        selectedText = "Some quote",
                        content = "My note",
                        highlightColour = "sage",
                        cfiRange = cfi,
                        sourceAnchorKind = "epub_cfi",
                        sourceAnchorValue = "epubcfi(/6/2!/4/2,/1:0)",
                        contextBefore = "Before words",
                        contextAfter = "After words",
                    ),
                )
            assertTrue(a.annotations.setPlacedState(id, PlacedState.NotPlaced))
            syncOk(a)

            // The server always answers with null contexts.
            val answer = a.api.syncAnnotations(AnnotationsSyncRequest())
            val dto = answer.annotations.single { it.noteId == id }
            assertNull(dto.contextBefore)
            assertNull(dto.contextAfter)

            val afterSync = a.annotations.get(id)!!
            assertEquals("Before words", afterSync.contextBefore)
            assertEquals("After words", afterSync.contextAfter)
            assertEquals(PlacedState.NotPlaced, afterSync.placedState)

            // Phone B changes only the note body: text and anchor are unchanged.
            syncOk(b)
            b.annotations.save(
                AnnotationDraft(
                    id = id,
                    bookId = book.id,
                    selectedText = "Some quote",
                    content = "B changed the note body",
                    highlightColour = "blue",
                    cfiRange = cfi,
                ),
            )
            syncOk(b)
            syncOk(a)
            val editedOnA = a.annotations.get(id)!!
            assertEquals("B changed the note body", editedOnA.content)
            assertEquals("Before words", editedOnA.contextBefore)
            assertEquals("After words", editedOnA.contextAfter)
            assertEquals(PlacedState.NotPlaced, editedOnA.placedState)

            // A changed quote and anchor replaces the contexts and placed state.
            b.annotations.save(
                AnnotationDraft(
                    id = id,
                    bookId = book.id,
                    selectedText = "Different quote",
                    content = "B changed the quote too",
                    highlightColour = "blue",
                    cfiRange = "epubcfi(/6/2!/4/2,/1:0,/1:12)",
                    sourceAnchorKind = "epub_cfi",
                    sourceAnchorValue = "epubcfi(/6/2!/4/2,/1:0)",
                ),
            )
            syncOk(b)
            syncOk(a)
            val changedOnA = a.annotations.get(id)!!
            assertNull(changedOnA.contextBefore)
            assertNull(changedOnA.contextAfter)
            assertEquals(PlacedState.Placed, changedOnA.placedState)
            a.close()
            b.close()
        }

    @Test
    fun editWhileFirstPushIsInFlightAdvancesBaseOnlyWhenServerTookOurContent(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            val book = server.addBook(FakeBook(id = bookId, title = "Book"))
            val a = createTestDevice(server, clock, name = "Phone A", token = server.issueToken())
            syncOk(a)
            val id =
                a.annotations.save(
                    AnnotationDraft(
                        bookId = book.id,
                        selectedText = "Quote",
                        content = "v0",
                        cfiRange = cfi,
                    ),
                )
            syncOk(a)
            val baseBefore =
                a.database
                    .annotationDao()
                    .get(id)!!
                    .serverUpdatedAtMillis!!

            clock.advance(2_000)
            a.annotations.save(AnnotationDraft(id = id, bookId = book.id, selectedText = "Quote", content = "v1", cfiRange = cfi))
            val gate = CompletableDeferred<Unit>()
            val inFlight = CompletableDeferred<Unit>()
            var blockOnce = true
            server.beforeHandle = { request ->
                if (blockOnce && request.path == "/mobile/v1/annotations/sync") {
                    blockOnce = false
                    inFlight.complete(Unit)
                    gate.await()
                }
            }
            val job = async(Dispatchers.Default) { a.engine.syncNow() }
            withTimeout(5_000) { inFlight.await() }
            clock.advance(2_000)
            a.annotations.save(AnnotationDraft(id = id, bookId = book.id, selectedText = "Quote", content = "v2", cfiRange = cfi))
            gate.complete(Unit)
            assertIs<SyncResult.Success>(withTimeout(5_000) { job.await() })
            server.beforeHandle = null

            val serverAfterFirst = server.notesSnapshot().single()
            assertEquals("v1", serverAfterFirst.content)
            val localAfterFirst = a.annotations.get(id)!!
            assertEquals("v2", localAfterFirst.content)
            val sentBase =
                a.database
                    .annotationDao()
                    .get(id)!!
                    .serverUpdatedAtMillis!!
            assertTrue(sentBase > baseBefore, "base advances to the server's version of v1")
            assertEquals(IsoTime.formatUtc(serverAfterFirst.updatedAt), IsoTime.formatUtc(sentBase))

            syncOk(a)
            val serverFinal = server.notesSnapshot().single()
            assertEquals("v2", serverFinal.content)
            assertFalse(serverFinal.content.contains("Merged"), "no false conflict: ${serverFinal.content}")
            assertEquals("v2", a.annotations.get(id)!!.content)
            a.close()
        }

    @Test
    fun editWhileFirstPushIsInFlightKeepsOldBaseWhenServerMergedAnotherEdit(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            val book = server.addBook(FakeBook(id = bookId, title = "Book"))
            val a = createTestDevice(server, clock, name = "Phone A", token = server.issueToken())
            val b = createTestDevice(server, clock, name = "Phone B", token = server.issueToken())
            syncOk(a)
            syncOk(b)
            val id =
                a.annotations.save(
                    AnnotationDraft(
                        bookId = book.id,
                        selectedText = "Quote",
                        content = "base",
                        cfiRange = cfi,
                    ),
                )
            syncOk(a)
            syncOk(b)
            val oldBase =
                a.database
                    .annotationDao()
                    .get(id)!!
                    .serverUpdatedAtMillis!!

            clock.advance(2_000)
            a.annotations.save(AnnotationDraft(id = id, bookId = book.id, selectedText = "Quote", content = "A first", cfiRange = cfi))
            val gate = CompletableDeferred<Unit>()
            val inFlight = CompletableDeferred<Unit>()
            var blockOnce = true
            server.beforeHandle = { request ->
                if (blockOnce && request.path == "/mobile/v1/annotations/sync") {
                    blockOnce = false
                    inFlight.complete(Unit)
                    gate.await()
                }
            }
            val job = async(Dispatchers.Default) { a.engine.syncNow() }
            withTimeout(5_000) { inFlight.await() }

            clock.advance(2_000)
            b.annotations.save(AnnotationDraft(id = id, bookId = book.id, selectedText = "Quote", content = "B edit", cfiRange = cfi))
            syncOk(b)
            clock.advance(2_000)
            a.annotations.save(AnnotationDraft(id = id, bookId = book.id, selectedText = "Quote", content = "A second", cfiRange = cfi))
            gate.complete(Unit)
            assertIs<SyncResult.Success>(withTimeout(5_000) { job.await() })
            server.beforeHandle = null

            assertEquals(
                oldBase,
                a.database
                    .annotationDao()
                    .get(id)!!
                    .serverUpdatedAtMillis,
                "base stays old because the returned content differs from what we sent",
            )
            syncOk(a)
            val finalContent = server.notesSnapshot().single().content
            assertTrue(finalContent.contains("B edit"), finalContent)
            assertTrue(finalContent.contains("A first"), finalContent)
            assertTrue(finalContent.contains("A second"), finalContent)
            assertEquals(finalContent, a.annotations.get(id)!!.content)
            a.close()
            b.close()
        }

    @Test
    fun deletedUnconfirmedAnnotationAndTopicKeepTombstonesAndAreSent(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            server.addBook(FakeBook(id = bookId, title = "Book"))
            val device = createTestDevice(server, clock)
            syncOk(device)

            // Delete a note that never reached the server: tombstone stays queued.
            val unsentNote =
                device.annotations.save(
                    AnnotationDraft(bookId = bookId, selectedText = "Quote", content = "Never sent", cfiRange = cfi),
                )
            assertNull(
                device.database
                    .annotationDao()
                    .get(unsentNote)!!
                    .serverUpdatedAtMillis,
            )
            assertTrue(device.annotations.delete(unsentNote))
            assertNotNull(
                device.database
                    .annotationDao()
                    .get(unsentNote)
                    ?.deletedAtMillis,
            )
            assertNull(device.annotations.get(unsentNote))
            assertNotNull(device.database.outboxDao().get(OutboxKinds.ANNOTATION, unsentNote))
            clock.advance(AnnotationRepository.UNDO_WINDOW_MILLIS)
            syncOk(device)
            assertNull(device.database.annotationDao().get(unsentNote))
            assertNull(device.database.outboxDao().get(OutboxKinds.ANNOTATION, unsentNote))
            assertTrue(server.notesSnapshot().none { it.id == unsentNote })
            assertTrue(server.noteTombstonesSnapshot().any { it.noteId == unsentNote })

            // Delete after a create whose answer was lost.
            val lostCreateNote =
                device.annotations.save(
                    AnnotationDraft(bookId = bookId, selectedText = "Quote", content = "Create answer lost", cfiRange = cfi),
                )
            val annotationsRequestIndex = server.requestCount + 2
            server.cut = Cut(annotationsRequestIndex, CutKind.AfterSave)
            assertIs<SyncResult.Failed>(device.engine.syncNow())
            assertTrue(server.notesSnapshot().any { it.id == lostCreateNote }, "server saved the create before the cut")
            assertNull(
                device.database
                    .annotationDao()
                    .get(lostCreateNote)!!
                    .serverUpdatedAtMillis,
            )
            assertTrue(device.annotations.delete(lostCreateNote))
            assertNotNull(
                device.database
                    .annotationDao()
                    .get(lostCreateNote)
                    ?.deletedAtMillis,
                "delete after lost create keeps a tombstone",
            )
            clock.advance(AnnotationRepository.UNDO_WINDOW_MILLIS)
            syncOk(device)
            assertNull(device.database.annotationDao().get(lostCreateNote))
            assertTrue(server.notesSnapshot().none { it.id == lostCreateNote })
            assertTrue(server.noteTombstonesSnapshot().any { it.noteId == lostCreateNote })
            assertEquals(0, device.database.outboxDao().count())

            // Topic that never reached the server keeps its tombstone too.
            val unsentTopic = device.topics.save(TopicDraft(name = "Never synced"))
            assertTrue(device.topics.delete(unsentTopic))
            assertNotNull(
                device.database
                    .topicDao()
                    .get(unsentTopic)
                    ?.deletedAtMillis,
            )
            assertNotNull(device.database.outboxDao().get(OutboxKinds.TOPIC, unsentTopic))
            assertNull(device.topics.get(unsentTopic))
            syncOk(device)
            assertNull(device.database.topicDao().get(unsentTopic))
            assertTrue(server.topicsSnapshot().none { it.id == unsentTopic })
            assertTrue(server.topicTombstonesSnapshot().any { it.id == unsentTopic })

            // Topic delete after a create whose answer was lost.
            val lostCreateTopic = device.topics.save(TopicDraft(name = "Lost create topic"))
            server.cut = Cut(server.requestCount + 1, CutKind.AfterSave)
            assertIs<SyncResult.Failed>(device.engine.syncNow())
            assertTrue(server.topicsSnapshot().any { it.id == lostCreateTopic })
            assertNull(
                device.database
                    .topicDao()
                    .get(lostCreateTopic)!!
                    .serverUpdatedAtMillis,
            )
            assertTrue(device.topics.delete(lostCreateTopic))
            assertNotNull(
                device.database
                    .topicDao()
                    .get(lostCreateTopic)
                    ?.deletedAtMillis,
            )
            syncOk(device)
            assertNull(device.database.topicDao().get(lostCreateTopic))
            assertTrue(server.topicsSnapshot().none { it.id == lostCreateTopic })
            assertTrue(server.topicTombstonesSnapshot().any { it.id == lostCreateTopic })
            assertEquals(0, device.database.outboxDao().count())
            device.close()
        }

    @Test
    fun progressAppliesDirectlyWhenClosedOffersWhenOpenAndKeepsOfferUntilConfirmed(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            val book = server.addBook(FakeBook(id = bookId, title = "Progress Book"))
            val device = createTestDevice(server, clock)
            syncOk(device)
            device.progress.save(book.id, "phone:10", 10.0, ReadingStatus.Reading)
            syncOk(device)

            // The book is on the desk (closed): a newer server position applies directly.
            clock.advance(60_000)
            server.setServerProgress(book.id, "web:60", 60, clock.nowMillis(), "reading")
            syncOk(device)
            val closed = device.progress.get(book.id)!!
            assertEquals("web:60", closed.locator)
            assertEquals(60.0, closed.percent)
            assertEquals(ReadingStatus.Reading, closed.readingStatus)
            assertNull(closed.remotePosition, "a closed book applies the server position directly")
            val closedSummary =
                device.library
                    .observeLibrary(limit = 10)
                    .first()
                    .single()
            assertEquals("web:60", closedSummary.location)
            assertEquals(60.0, closedSummary.progressPercent)
            assertEquals(
                60.0,
                device.library
                    .observeHomeDesk()
                    .first()
                    .current
                    ?.progressPercent,
            )

            // With the reader open, a newer server position is offered only.
            device.progress.openBook(book.id)
            clock.advance(60_000)
            server.setServerProgress(book.id, "web:80", 80, clock.nowMillis(), "reading")
            syncOk(device)
            val openState = device.progress.get(book.id)!!
            assertEquals("web:60", openState.locator)
            assertEquals(60.0, openState.percent)
            val offer = assertNotNull(openState.remotePosition)
            assertEquals("web:80", offer.locator)
            assertEquals(80.0, offer.percent)
            val openSummary =
                device.library
                    .observeLibrary(limit = 10)
                    .first()
                    .single()
            assertEquals("web:60", openSummary.location, "book row uses the merged progress, not the wire row")
            assertEquals(60.0, openSummary.progressPercent)

            // A page turn keeps the offer; only accepting, dismissing or the
            // server confirming our newer position clears it.
            clock.advance(10_000)
            device.progress.save(book.id, "phone:70", 70.0, ReadingStatus.Reading)
            val turned = device.progress.get(book.id)!!
            assertEquals("phone:70", turned.locator)
            assertEquals(70.0, turned.percent)
            assertEquals("web:80", turned.remotePosition?.locator, "a page turn keeps the offer")
            assertEquals(
                70.0,
                device.library
                    .observeLibrary(limit = 10)
                    .first()
                    .single()
                    .progressPercent,
            )
            syncOk(device)
            val confirmed = device.progress.get(book.id)!!
            assertEquals("phone:70", confirmed.locator)
            assertNull(confirmed.remotePosition, "server confirmation of our newer position clears the offer")
            assertEquals(70, server.progressOf(book.id)?.percent)
            assertEquals("phone:70", server.progressOf(book.id)?.locator)
            assertEquals(
                70.0,
                device.library
                    .observeLibrary(limit = 10)
                    .first()
                    .single()
                    .progressPercent,
            )

            // Closing the book lets the next server position apply directly again.
            device.progress.closeBook(book.id)
            clock.advance(60_000)
            server.setServerProgress(book.id, "web:90", 90, clock.nowMillis(), "reading")
            syncOk(device)
            val closedAgain = device.progress.get(book.id)!!
            assertEquals("web:90", closedAgain.locator)
            assertEquals(90.0, closedAgain.percent)
            assertNull(closedAgain.remotePosition)
            device.close()
        }

    @Test
    fun webStartOverResetsConfirmedLocalProgressToUnreadInSnapshot(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            val book = server.addBook(FakeBook(id = bookId, title = "Reset Book"))
            val device = createTestDevice(server, clock)
            syncOk(device)
            clock.advance(10_000)
            device.progress.save(book.id, "phone:30", 30.0, ReadingStatus.Reading, positionSeconds = 90.0)
            syncOk(device)
            assertEquals(ReadingStatus.Reading, device.progress.get(book.id)!!.readingStatus)

            // Start over on the web sets last_read_at to null.
            clock.advance(10_000)
            server.setServerProgress(book.id, "", 0, clock.nowMillis(), "unread")
            assertNull(server.progressOf(book.id))
            syncOk(device)
            val state = device.progress.get(book.id)!!
            assertEquals(ReadingStatus.Unread, state.readingStatus)
            assertEquals(0.0, state.percent)
            assertEquals("", state.locator)
            assertNull(state.positionSeconds)
            assertNull(state.remotePosition)
            val summary =
                device.library
                    .observeLibrary(limit = 10)
                    .first()
                    .single()
            assertEquals(ReadingStatus.Unread, summary.readingStatus)
            assertEquals(0.0, summary.progressPercent)
            assertNull(summary.location)
            assertNull(summary.lastReadAtMillis)
            assertEquals(0, device.database.outboxDao().count())
            assertDeviceMatchesServer(device, server)

            // While the book is open in the reader, the snapshot does not reset it.
            clock.advance(10_000)
            device.progress.save(book.id, "phone:40", 40.0, ReadingStatus.Reading)
            syncOk(device)
            device.progress.openBook(book.id)
            clock.advance(10_000)
            server.setServerProgress(book.id, "", 0, clock.nowMillis(), "unread")
            syncOk(device)
            val openState = device.progress.get(book.id)!!
            assertEquals(ReadingStatus.Reading, openState.readingStatus)
            assertEquals(40.0, openState.percent)
            assertEquals(
                40.0,
                device.library
                    .observeLibrary(limit = 10)
                    .first()
                    .single()
                    .progressPercent,
            )
            device.close()
        }

    @Test
    fun cursorOverlapSendsTwoMinuteMarginAndUnchangedRowsAreNotRewritten(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            server.addBook(FakeBook(id = bookId, title = "Overlap Book"))
            server.addTopic(FakeTopic(id = topicId, name = "Stoic", normalizedName = "STOIC"))
            val base = clock.nowMillis()
            server.addNote(
                FakeNote(
                    id = noteId,
                    bookId = bookId,
                    selectedText = "Quote",
                    content = "Recent note",
                    cfiRange = cfi,
                    sourceAnchorKind = "epub_cfi",
                    sourceAnchorValue = "epubcfi(/6/2!/4/2,/1:0)",
                    topicIds = mutableSetOf(topicId),
                    createdAt = base,
                    updatedAt = base,
                ),
            )
            server.setServerProgress(bookId, "epubcfi(/6/2!/4/2,/1:0)", 42, base, "reading")
            val device = createTestDevice(server, clock)
            syncOk(device)

            clock.advance(5_000)
            val annotationEmissions = AtomicInteger()
            val libraryEmissions = AtomicInteger()
            val progressEmissions = AtomicInteger()
            val topicEmissions = AtomicInteger()
            val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
            val jobs =
                listOf(
                    scope.launch { device.annotations.observeRecent(limit = 50).collect { annotationEmissions.incrementAndGet() } },
                    scope.launch { device.library.observeLibrary(limit = 10).collect { libraryEmissions.incrementAndGet() } },
                    scope.launch { device.progress.observe(bookId).collect { progressEmissions.incrementAndGet() } },
                    scope.launch { device.topics.observeAll().collect { topicEmissions.incrementAndGet() } },
                )
            try {
                withTimeout(5_000) {
                    while (
                        annotationEmissions.get() == 0 ||
                        libraryEmissions.get() == 0 ||
                        progressEmissions.get() == 0 ||
                        topicEmissions.get() == 0
                    ) {
                        delay(10)
                    }
                }
                delay(100)
                val before = listOf(annotationEmissions.get(), libraryEmissions.get(), progressEmissions.get(), topicEmissions.get())
                server.resetRequestLog()
                syncOk(device)
                delay(300)

                val annotationsRequest =
                    NostosJson.decodeFromString(
                        AnnotationsSyncRequest.serializer(),
                        server.requestLog
                            .single { it.path == "/mobile/v1/annotations/sync" }
                            .body
                            .decodeToString(),
                    )
                val progressRequest =
                    NostosJson.decodeFromString(
                        ProgressSyncRequest.serializer(),
                        server.requestLog
                            .single { it.path == "/mobile/v1/progress/sync" }
                            .body
                            .decodeToString(),
                    )
                val expectedSince = IsoTime.formatUtc(base - 120_000L)
                assertEquals(expectedSince, annotationsRequest.since, "annotations since overlaps by two minutes")
                assertEquals(expectedSince, progressRequest.since, "progress since overlaps by two minutes")
                assertEquals(
                    before,
                    listOf(annotationEmissions.get(), libraryEmissions.get(), progressEmissions.get(), topicEmissions.get()),
                    "unchanged rows are not rewritten, so no list Flow emits",
                )
                assertEquals(
                    1,
                    device.annotations
                        .observeRecent(limit = 50)
                        .first()
                        .size,
                )
                assertEquals(
                    1,
                    device.topics
                        .observeAll()
                        .first()
                        .size,
                )
                assertDeviceMatchesServer(device, server)
            } finally {
                jobs.forEach { it.cancel() }
                scope.cancel()
                device.close()
            }
        }

    @Test
    fun anyExceptionMarksNotRunningReportsFailureAndDoesNotCancelScope(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            server.addBook(FakeBook(id = bookId, title = "Book"))
            val scope = CoroutineScope(Dispatchers.Default + Job())
            val device = createTestDevice(server, clock, name = "Phone", scope = scope)
            syncOk(device)
            device.database.close()
            try {
                val result = device.engine.syncNow()
                assertIs<SyncResult.Failed>(result)
                assertFalse(device.engine.status.value.running)
                assertNotNull(device.engine.status.value.lastError)
                assertTrue(scope.isActive)

                val job = device.engine.requestSync()
                assertNotNull(job)
                withTimeout(5_000) { job.join() }
                assertIs<SyncResult.Failed>(device.engine.syncNow())
                assertFalse(device.engine.status.value.running)
                assertNotNull(device.engine.status.value.lastError)
                assertTrue(scope.isActive, "the background worker must not crash the scope")
            } finally {
                scope.cancel()
                device.api.close()
            }
        }

    @Test
    fun requestDuringBackoffSleepStartsRoundAtOnce(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            server.addBook(FakeBook(id = bookId, title = "Book"))
            val delays = mutableListOf<Long>()
            val sleeping = CompletableDeferred<Unit>()
            val gate = CompletableDeferred<Unit>()
            val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
            val device =
                createTestDevice(
                    server,
                    clock,
                    name = "Phone",
                    scope = scope,
                    sleeper = { delayMs ->
                        delays += delayMs
                        sleeping.complete(Unit)
                        gate.await()
                    },
                )
            var failFirst = true
            server.forcedError = { request ->
                if (request.path == "/mobile/v1/topics/sync" && failFirst) {
                    failFirst = false
                    jsonError(503)
                } else {
                    null
                }
            }
            try {
                val job = device.engine.requestSync()
                assertNotNull(job)
                withTimeout(5_000) { sleeping.await() }
                assertEquals(1, delays.size)
                assertNull(device.engine.status.value.lastSuccessAtMillis)
                val requestsWhileSleeping = server.requestCount

                val second = device.engine.requestSync()
                assertNotNull(second)
                withTimeout(5_000) {
                    device.engine.status.first { !it.running && it.lastSuccessAtMillis != null }
                }
                assertFalse(gate.isCompleted, "the backoff sleep is interrupted, not waited out")
                assertTrue(server.requestCount > requestsWhileSleeping)
                withTimeout(5_000) {
                    job.join()
                    second.join()
                }
                assertNull(device.engine.status.value.lastError)
            } finally {
                scope.cancel()
                device.close()
            }
        }

    @Test
    fun requestDuringRateLimitedRetryAfterDoesNotStartEarly(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            server.addBook(FakeBook(id = bookId, title = "Book"))
            val delays = mutableListOf<Long>()
            val sleeping = CompletableDeferred<Unit>()
            val gate = CompletableDeferred<Unit>()
            val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
            val device =
                createTestDevice(
                    server,
                    clock,
                    name = "Phone",
                    scope = scope,
                    sleeper = { delayMs ->
                        delays += delayMs
                        sleeping.complete(Unit)
                        gate.await()
                    },
                )
            var failFirst = true
            server.forcedError = { request ->
                if (request.path == "/mobile/v1/topics/sync" && failFirst) {
                    failFirst = false
                    jsonError(429, mapOf("Retry-After" to "3"))
                } else {
                    null
                }
            }
            try {
                val job = device.engine.requestSync()
                assertNotNull(job)
                withTimeout(5_000) { sleeping.await() }
                assertEquals(listOf(3_000L), delays, "Retry-After is honored")
                val requestsWhileSleeping = server.requestCount
                val second = device.engine.requestSync()
                assertNotNull(second)
                delay(200)
                assertEquals(
                    requestsWhileSleeping,
                    server.requestCount,
                    "Retry-After must finish before a new round starts",
                )
                assertNull(device.engine.status.value.lastSuccessAtMillis)
                assertFalse(gate.isCompleted)
                gate.complete(Unit)
                withTimeout(5_000) {
                    job.join()
                    second.join()
                }
                assertNotNull(device.engine.status.value.lastSuccessAtMillis)
                assertTrue(server.requestCount > requestsWhileSleeping)
            } finally {
                scope.cancel()
                device.close()
            }
        }

    @Test
    fun clockOffsetUsesRequestMidpointAndIgnoresSamplesOverFiveSeconds(): Unit =
        runBlocking {
            val serverClock = MutableClock()
            val server = FakeNostosServer(serverClock)
            server.addBook(FakeBook(id = bookId, title = "Clock Book"))
            val phoneClock = MutableClock(serverClock.nowMillis() + 10_000L)
            val device = createTestDevice(server, serverClock, name = "Phone", localClock = phoneClock)
            syncOk(device)
            assertEquals(
                -10_000L,
                device.database
                    .serverAccountDao()
                    .get()!!
                    .clockOffsetMillis,
            )

            var advanceOnce = true
            var failAnnotations = false
            server.afterHandle = { request ->
                if (advanceOnce && request.path == "/mobile/v1/topics/sync") {
                    advanceOnce = false
                    phoneClock.advance(2_000L)
                    failAnnotations = true
                }
            }
            server.forcedError = { request ->
                if (request.path == "/mobile/v1/annotations/sync" && failAnnotations) {
                    failAnnotations = false
                    jsonError(500)
                } else {
                    null
                }
            }
            assertIs<SyncResult.Failed>(device.engine.syncNow())
            assertEquals(
                -11_000L,
                device.database
                    .serverAccountDao()
                    .get()!!
                    .clockOffsetMillis,
                "a 2 s response is measured from the middle of the request",
            )

            server.afterHandle = null
            server.forcedError = null
            val slowPhoneClock = MutableClock(serverClock.nowMillis() + 10_000L)
            val slowDevice = createTestDevice(server, serverClock, name = "Slow Phone", localClock = slowPhoneClock)
            syncOk(slowDevice)
            assertEquals(
                -10_000L,
                slowDevice.database
                    .serverAccountDao()
                    .get()!!
                    .clockOffsetMillis,
            )
            var slowOnce = true
            var failSlowAnnotations = false
            server.afterHandle = { request ->
                if (slowOnce && request.path == "/mobile/v1/topics/sync") {
                    slowOnce = false
                    slowPhoneClock.advance(6_000L)
                    failSlowAnnotations = true
                }
            }
            server.forcedError = { request ->
                if (request.path == "/mobile/v1/annotations/sync" && failSlowAnnotations) {
                    failSlowAnnotations = false
                    jsonError(500)
                } else {
                    null
                }
            }
            assertIs<SyncResult.Failed>(slowDevice.engine.syncNow())
            assertEquals(
                -10_000L,
                slowDevice.database
                    .serverAccountDao()
                    .get()!!
                    .clockOffsetMillis,
                "a sample over 5 s is ignored",
            )
            device.close()
            slowDevice.close()
        }

    @Test
    fun fakeServerMatchesRuelleForNewNoteTimeContextsSinceBoundaryAndUnknownBooks(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            server.addBook(FakeBook(id = bookId, title = "Book"))
            val api =
                NostosApi(
                    baseUrl = "https://nostos.test",
                    engine = server.createEngine(),
                    tokenProvider = { server.issueToken() },
                    clock = clock,
                )
            try {
                val now = clock.nowMillis()
                val old = now - 3_600_000L
                val pushed =
                    api.syncAnnotations(
                        AnnotationsSyncRequest(
                            annotations =
                                listOf(
                                    AnnotationDto(
                                        noteId = noteId,
                                        bookId = bookId,
                                        kind = "note",
                                        selectedText = "Quote",
                                        content = "Late note",
                                        contextBefore = "Before",
                                        contextAfter = "After",
                                        createdAt = IsoTime.formatUtc(old),
                                        updatedAt = IsoTime.formatUtc(old),
                                    ),
                                ),
                        ),
                    )
                val dto = pushed.annotations.single { it.noteId == noteId }
                assertEquals(IsoTime.formatUtc(now), dto.updatedAt, "a new note gets UpdatedAt = max(incoming, now)")
                assertNull(dto.contextBefore, "answers always carry null contexts")
                assertNull(dto.contextAfter)

                val sinceCursor = pushed.cursor
                val equal = api.syncAnnotations(AnnotationsSyncRequest(since = sinceCursor))
                assertTrue(equal.annotations.any { it.noteId == noteId }, "updated >= since includes the boundary")

                val unknownNote = "019b6f3e-3333-7000-8000-000000000042"
                val unknownBook = "019b6f3e-4444-7000-8000-000000000099"
                val skipped =
                    api.syncAnnotations(
                        AnnotationsSyncRequest(
                            annotations =
                                listOf(
                                    AnnotationDto(
                                        noteId = unknownNote,
                                        bookId = unknownBook,
                                        kind = "note",
                                        content = "Ignored",
                                        createdAt = IsoTime.formatUtc(now),
                                        updatedAt = IsoTime.formatUtc(now),
                                    ),
                                ),
                        ),
                    )
                assertTrue(skipped.annotations.none { it.noteId == unknownNote })
                assertTrue(server.notesSnapshot().none { it.id == unknownNote }, "unknown books are skipped")

                val progressPushed =
                    api.syncProgress(
                        ProgressSyncRequest(
                            entries =
                                listOf(
                                    ProgressEntryDto(
                                        bookId = bookId,
                                        locator = "loc",
                                        percent = 10.0,
                                        readingStatus = "reading",
                                        updatedAt = IsoTime.formatUtc(now),
                                    ),
                                ),
                        ),
                    )
                val progressEqual = api.syncProgress(ProgressSyncRequest(since = progressPushed.cursor))
                assertTrue(
                    progressEqual.entries.any { it.bookId == bookId },
                    "progress updated >= since includes the boundary",
                )
                val unknownProgressBook = "019b6f3e-4444-7000-8000-000000000098"
                api.syncProgress(
                    ProgressSyncRequest(
                        entries =
                            listOf(
                                ProgressEntryDto(
                                    bookId = unknownProgressBook,
                                    locator = "loc",
                                    percent = 50.0,
                                    readingStatus = "reading",
                                    updatedAt = IsoTime.formatUtc(now),
                                ),
                            ),
                    ),
                )
                assertNull(server.progressOf(unknownProgressBook), "progress for unknown books is skipped")
            } finally {
                api.close()
            }
        }

    @Test
    fun deletedNoteWaitsForUndoWindowAndUndoKeepsItOnBothSides(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            server.addBook(FakeBook(id = bookId, title = "Undo Book"))
            val device = createTestDevice(server, clock)
            syncOk(device)
            val id =
                device.annotations.save(
                    AnnotationDraft(
                        bookId = bookId,
                        selectedText = "A kept quote",
                        content = "A kept note",
                    ),
                )
            syncOk(device)
            assertTrue(server.notesSnapshot().any { it.id == id })

            assertTrue(device.annotations.delete(id))
            assertEquals(10_000L, AnnotationRepository.UNDO_WINDOW_MILLIS)
            assertEquals(10_000L, device.annotations.nextDeferredDeleteDelayMillis())
            assertEquals(1, device.database.outboxDao().count(), "the tombstone stays in the outbox")

            clock.advance(3_000)
            syncOk(device)
            assertTrue(server.notesSnapshot().any { it.id == id }, "server still has the note at 3 s")
            assertTrue(server.noteTombstonesSnapshot().none { it.noteId == id })
            assertNull(device.annotations.get(id))
            assertEquals(1, device.database.outboxDao().count(), "the tombstone is still waiting")
            assertEquals(7_000L, device.annotations.nextDeferredDeleteDelayMillis())

            assertTrue(device.annotations.restore(id))
            syncOk(device)
            assertTrue(server.notesSnapshot().any { it.id == id }, "the restored note is live on the server")
            assertTrue(server.noteTombstonesSnapshot().none { it.noteId == id })
            val restored = device.annotations.get(id)!!
            assertEquals("A kept note", restored.content)
            assertEquals(0, device.database.outboxDao().count())
            device.close()
        }

    @Test
    fun deletedNoteWithoutUndoSyncsAfterTheWindowAndSurvivesRestart(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            server.addBook(FakeBook(id = bookId, title = "Undo Book"))
            val device = createTestDevice(server, clock)
            syncOk(device)
            val id =
                device.annotations.save(
                    AnnotationDraft(
                        bookId = bookId,
                        selectedText = "A quote",
                        content = "A note to remove",
                    ),
                )
            syncOk(device)
            assertTrue(device.annotations.delete(id))
            assertEquals(1, device.database.outboxDao().count(), "sign-out checks count the tombstone")
            clock.advance(11_000)

            // A new engine on the same database behaves like a fresh process.
            val restarted =
                SyncEngine(
                    db = device.database,
                    api = device.api,
                    tokenStore = device.tokenStore,
                    sessionStore = device.sessionStore,
                    clock = clock,
                )
            assertIs<SyncResult.Success>(restarted.syncNow())
            assertTrue(server.notesSnapshot().none { it.id == id }, "the server removed the note")
            assertTrue(server.noteTombstonesSnapshot().any { it.noteId == id })
            assertNull(device.annotations.get(id))
            assertEquals(0, device.database.outboxDao().count())
            device.close()
        }

    @Test
    fun deleteDuringInFlightSyncKeepsTombstoneForUndo(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            server.addBook(FakeBook(id = bookId, title = "In Flight Book"))
            val device = createTestDevice(server, clock)
            syncOk(device)
            val id =
                device.annotations.save(
                    AnnotationDraft(bookId = bookId, selectedText = "Quote", content = "In flight note"),
                )
            syncOk(device)

            val inFlight = CompletableDeferred<Unit>()
            val gate = CompletableDeferred<Unit>()
            var blockOnce = true
            server.beforeHandle = { request ->
                if (blockOnce && request.path == "/mobile/v1/annotations/sync") {
                    blockOnce = false
                    inFlight.complete(Unit)
                    gate.await()
                }
            }
            val job = async(Dispatchers.Default) { device.engine.syncNow() }
            withTimeout(5_000) { inFlight.await() }
            assertTrue(device.annotations.delete(id))
            gate.complete(Unit)
            assertIs<SyncResult.Success>(withTimeout(5_000) { job.await() })
            server.beforeHandle = null

            assertTrue(server.notesSnapshot().any { it.id == id }, "the in-flight sync did not delete the note")
            assertEquals(1, device.database.outboxDao().count(), "the new tombstone outbox entry survives")
            assertTrue(device.annotations.restore(id), "undo still works after an in-flight sync")
            syncOk(device)
            assertTrue(server.notesSnapshot().any { it.id == id })
            device.close()
        }
}
