package page.nostos.shared.sync

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import page.nostos.shared.protocol.NostosError
import page.nostos.shared.repository.AnnotationDraft
import page.nostos.shared.repository.LibraryWriteKind
import page.nostos.shared.repository.LibraryWriteResult
import page.nostos.shared.repository.ReadingStatus
import page.nostos.shared.repository.ServerFeatures
import page.nostos.shared.repository.TopicDraft
import page.nostos.shared.repository.TopicRepository
import page.nostos.shared.store.OutboxKinds
import page.nostos.shared.support.FakeBook
import page.nostos.shared.support.FakeNostosServer
import page.nostos.shared.support.FakeResponse
import page.nostos.shared.support.FakeTopic
import page.nostos.shared.support.MutableClock
import page.nostos.shared.support.TestDevice
import page.nostos.shared.support.createTestDevice
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TopicWritesTest {
    private val bookId = "019b6f3e-4444-7000-8000-000000000011"

    private fun jsonError(
        status: Int,
        message: String = "test error",
    ): FakeResponse =
        FakeResponse(
            status = status,
            headers = mapOf("Content-Type" to "application/json"),
            body = """{"error":"$message"}""".encodeToByteArray(),
        )

    private suspend fun syncOk(device: TestDevice): SyncResult.Success {
        val result = device.engine.syncNow()
        assertIs<SyncResult.Success>(result, "expected success, got $result")
        return result
    }

    private suspend fun setupBookAndTopic(
        server: FakeNostosServer,
        clock: MutableClock,
        name: String,
        description: String? = null,
    ): TestDevice {
        server.addBook(FakeBook(id = bookId, title = "Book"))
        val device = createTestDevice(server, clock)
        syncOk(device)
        val topicId = device.topics.save(TopicDraft(name = name, description = description))
        syncOk(device)
        return device
    }

    private suspend fun addNote(
        device: TestDevice,
        content: String,
        topicIds: List<String>,
    ): String {
        val id =
            device.annotations.save(
                AnnotationDraft(
                    bookId = bookId,
                    selectedText = "Quote",
                    content = content,
                    topicIds = topicIds,
                ),
            )
        syncOk(device)
        return id
    }

    private suspend fun topicIdByName(
        device: TestDevice,
        name: String,
    ): String =
        device.topics
            .observeAll()
            .first()
            .first { it.name == name }
            .id

    private suspend fun noTopicPhaseWrites(device: TestDevice): Boolean =
        OutboxKinds.TOPIC_WRITE_KINDS.all {
            device.database
                .outboxDao()
                .forKind(it)
                .isEmpty()
        }

    private suspend fun noKindWrites(device: TestDevice): Boolean =
        OutboxKinds.TOPIC_KIND_WRITE_KINDS.all {
            device.database
                .outboxDao()
                .forKind(it)
                .isEmpty()
        }

    @Test
    fun renameRewritesLinkedNotesWithoutQueueingNoteEdits(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            val device = setupBookAndTopic(server, clock, "Old Name", description = "Words")
            val topicId = topicIdByName(device, "Old Name")
            val syncedNote = addNote(device, "Keep [[Old Name]] here", listOf(topicId))
            val unsentNote =
                device.annotations.save(
                    AnnotationDraft(
                        bookId = bookId,
                        selectedText = "Quote",
                        content = "Draft [[Old Name]]",
                        topicIds = listOf(topicId),
                    ),
                )
            val annotationRowsBefore = device.database.outboxDao().forKind(OutboxKinds.ANNOTATION)
            assertEquals(1, annotationRowsBefore.size)
            val noteGenBefore = annotationRowsBefore.single().generation

            val result = device.topics.rename(topicId, "New Name")
            assertEquals(LibraryWriteResult.Queued(topicId), result)
            assertEquals("New Name", device.topics.get(topicId)?.name)
            assertEquals(
                "Keep [[New Name]] here",
                device.annotations.get(syncedNote)?.content,
            )
            assertEquals(
                "Draft [[New Name]]",
                device.annotations.get(unsentNote)?.content,
            )
            val annotationRowsAfter = device.database.outboxDao().forKind(OutboxKinds.ANNOTATION)
            assertEquals(1, annotationRowsAfter.size, "the topic rewrite must not queue a note edit")
            assertEquals(noteGenBefore, annotationRowsAfter.single().generation)
            assertEquals(
                "New Name",
                page.nostos.shared.repository
                    .decodeRenamePayload(
                        device.database
                            .outboxDao()
                            .get(OutboxKinds.TOPIC_RENAME, topicId)
                            ?.payload,
                    )?.name,
            )
            assertTrue(device.database.outboxDao().get(OutboxKinds.TOPIC, topicId) == null)

            server.resetRequestLog()
            syncOk(device)
            val paths = server.requestLog
            val topicsSyncIndex = paths.indexOfFirst { it.path == "/mobile/v1/topics/sync" }
            val renameIndex = paths.indexOfFirst { it.method == "PUT" && it.path == "/mobile/v1/topics/$topicId" }
            val annotationsIndex = paths.indexOfFirst { it.path == "/mobile/v1/annotations/sync" }
            assertTrue(topicsSyncIndex >= 0 && renameIndex > topicsSyncIndex)
            assertTrue(annotationsIndex > renameIndex, "renames go before annotations")
            val annotationsRequest =
                page.nostos.shared.protocol.NostosJson.decodeFromString(
                    page.nostos.shared.protocol.AnnotationsSyncRequest
                        .serializer(),
                    paths[annotationsIndex].body.decodeToString(),
                )
            assertTrue(
                annotationsRequest.annotations.orEmpty().none { it.noteId == syncedNote },
                "the server rewrote its own copy of the synced note",
            )
            assertEquals("New Name", server.topicsSnapshot().first { it.id == topicId }.name)
            assertEquals("Keep [[New Name]] here", server.notesSnapshot().first { it.id == syncedNote }.content)
            assertEquals("Draft [[New Name]]", server.notesSnapshot().first { it.id == unsentNote }.content)
            assertEquals("Keep [[New Name]] here", device.annotations.get(syncedNote)?.content)
            assertEquals("Draft [[New Name]]", device.annotations.get(unsentNote)?.content)
            assertTrue(noTopicPhaseWrites(device))
            device.close()
        }

    @Test
    fun renameToExistingNameMergesLocallyAndOnServer(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            val device = createTestDevice(server, clock)
            server.addBook(FakeBook(id = bookId, title = "Book"))
            syncOk(device)
            val ideaId = "11111111-0000-0000-0000-000000000002"
            val source = device.topics.save(TopicDraft(name = "Source", description = "Source words"))
            val target = device.topics.save(TopicDraft(name = "Target", description = "Target words"))
            syncOk(device)
            assertEquals(LibraryWriteResult.Queued(source), device.topics.setKind(listOf(source), ideaId))
            syncOk(device)
            val noteA = addNote(device, "[[Source]] first note", listOf(source))
            val noteB = addNote(device, "[[Source]] and [[Target]] second", listOf(source, target))

            val result = device.topics.rename(source, " target ")
            assertEquals(LibraryWriteResult.Queued(target), result)
            assertNull(device.topics.get(source), "the merged source is hidden at once")
            assertEquals(
                setOf(target),
                device.topics
                    .observeAll()
                    .first()
                    .map { it.id }
                    .toSet(),
            )
            val merged = device.topics.get(target)!!
            assertEquals("Target words\n\nSource words", merged.description)
            assertEquals(ideaId, merged.kindId)
            assertEquals("[[Target]] first note", device.annotations.get(noteA)?.content)
            assertEquals("[[Target]] and [[Target]] second", device.annotations.get(noteB)?.content)
            assertEquals(listOf(target), device.annotations.get(noteA)?.topicIds)
            assertEquals(listOf(target), device.annotations.get(noteB)?.topicIds)
            assertNotNull(
                device.database
                    .outboxDao()
                    .get(OutboxKinds.TOPIC_MERGE, source),
            )
            assertNull(device.database.outboxDao().get(OutboxKinds.TOPIC_RENAME, source))

            syncOk(device)
            assertTrue(server.topicsSnapshot().none { it.id == source })
            assertTrue(server.topicTombstonesSnapshot().any { it.id == source })
            val serverTarget = server.topicsSnapshot().first { it.id == target }
            assertEquals("Target words\n\nSource words", serverTarget.description)
            assertEquals(ideaId, serverTarget.kindId)
            assertEquals("[[Target]] first note", server.notesSnapshot().first { it.id == noteA }.content)
            assertEquals("[[Target]] and [[Target]] second", server.notesSnapshot().first { it.id == noteB }.content)
            assertTrue(
                server
                    .notesSnapshot()
                    .first { it.id == noteA }
                    .topicIds
                    .contains(target),
            )
            assertEquals(0, device.database.outboxDao().count())
            device.close()
        }

    @Test
    fun mergeMovesPendingDescriptionAndKindToTheSurvivor(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            val device = setupBookAndTopic(server, clock, "Source", description = "Server source")
            val source = topicIdByName(device, "Source")
            val target = device.topics.save(TopicDraft(name = "Survivor", description = "Server target"))
            syncOk(device)
            val note = addNote(device, "A [[Source]] note", listOf(source))
            val kindId = "11111111-0000-0000-0000-000000000003"

            assertEquals(LibraryWriteResult.Queued(source), device.topics.setDescription(source, "Local source words"))
            assertEquals(LibraryWriteResult.Queued(source), device.topics.setKind(listOf(source), kindId))
            val result = device.topics.merge(source, target)
            assertEquals(LibraryWriteResult.Queued(target), result)
            assertEquals("Server target\n\nLocal source words", device.topics.get(target)?.description)
            assertEquals(kindId, device.topics.get(target)?.kindId)
            assertEquals("A [[Survivor]] note", device.annotations.get(note)?.content)
            assertEquals(listOf(target), device.annotations.get(note)?.topicIds)
            assertNull(device.database.outboxDao().get(OutboxKinds.TOPIC_DESCRIPTION, source))
            assertNull(device.database.outboxDao().get(OutboxKinds.TOPIC_KIND, source))
            assertNotNull(device.database.outboxDao().get(OutboxKinds.TOPIC_DESCRIPTION, target))
            assertNotNull(device.database.outboxDao().get(OutboxKinds.TOPIC_KIND, target))
            assertEquals(
                LibraryWriteResult.Invalid("A topic cannot be merged into itself."),
                device.topics.merge(source, source),
            )

            syncOk(device)
            val serverTarget = server.topicsSnapshot().first { it.id == target }
            assertEquals("Server target\n\nLocal source words", serverTarget.description)
            assertEquals(kindId, serverTarget.kindId)
            assertTrue(server.topicsSnapshot().none { it.id == source })
            assertEquals("A [[Survivor]] note", server.notesSnapshot().first { it.id == note }.content)
            assertTrue(
                server
                    .notesSnapshot()
                    .first { it.id == note }
                    .topicIds
                    .contains(target),
            )
            assertEquals(0, device.database.outboxDao().count())
            device.close()
        }

    @Test
    fun createThenRenameOfflineSendsCreateThenRename(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            val device = createTestDevice(server, clock)
            server.addBook(FakeBook(id = bookId, title = "Book"))
            syncOk(device)

            val topicId = device.topics.save(TopicDraft(name = "Alpha"))
            assertEquals(LibraryWriteResult.Queued(topicId), device.topics.rename(topicId, "Beta"))
            assertEquals("Beta", device.topics.get(topicId)?.name)
            assertNotNull(device.database.outboxDao().get(OutboxKinds.TOPIC, topicId))
            assertNotNull(device.database.outboxDao().get(OutboxKinds.TOPIC_RENAME, topicId))

            server.resetRequestLog()
            syncOk(device)
            val paths = server.requestLog
            val syncIndex = paths.indexOfFirst { it.path == "/mobile/v1/topics/sync" }
            val renameIndex = paths.indexOfFirst { it.method == "PUT" && it.path == "/mobile/v1/topics/$topicId" }
            assertTrue(syncIndex >= 0 && renameIndex > syncIndex, "new topic goes before its rename")
            val serverTopic = server.topicsSnapshot().single { it.id == topicId }
            assertEquals("Beta", serverTopic.name)
            assertEquals("Beta", device.topics.get(topicId)?.name)
            assertEquals(0, device.database.outboxDao().count())
            assertTrue(
                device.topics
                    .observeFailures()
                    .first()
                    .isEmpty(),
            )
            device.close()
        }

    @Test
    fun renameThenMergeSendsRenameBeforeMerge(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            val device = setupBookAndTopic(server, clock, "Original")
            val source = topicIdByName(device, "Original")
            val target = device.topics.save(TopicDraft(name = "Destination"))
            syncOk(device)
            val note = addNote(device, "[[Original]] text", listOf(source))

            assertEquals(LibraryWriteResult.Queued(source), device.topics.rename(source, "Middle"))
            assertEquals(LibraryWriteResult.Queued(target), device.topics.merge(source, target))
            assertNull(device.topics.get(source))
            assertEquals("[[Destination]] text", device.annotations.get(note)?.content)

            server.resetRequestLog()
            syncOk(device)
            val renameIndex =
                server.requestLog.indexOfFirst {
                    it.method == "PUT" && it.path == "/mobile/v1/topics/$source"
                }
            val mergeIndex =
                server.requestLog.indexOfFirst {
                    it.method == "POST" && it.path == "/mobile/v1/topics/$source/merge"
                }
            assertTrue(renameIndex >= 0, "the pending rename is sent first")
            assertTrue(mergeIndex > renameIndex, "the merge follows the rename")
            assertTrue(server.topicsSnapshot().none { it.id == source })
            assertEquals("[[Destination]] text", server.notesSnapshot().first { it.id == note }.content)
            assertEquals("[[Destination]] text", device.annotations.get(note)?.content)
            assertEquals(0, device.database.outboxDao().count())
            device.close()
        }

    @Test
    fun mergeIntoLocalOnlyTargetCreatesItFirstAndAdoptsRemappedIds(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            val device = setupBookAndTopic(server, clock, "Source", description = "Source words")
            val source = topicIdByName(device, "Source")
            val note = addNote(device, "[[Source]] note", listOf(source))
            val canonicalId = "019b6f3e-aaaa-7000-8000-000000000099"
            // The server gets a matching target after this phone last synced,
            // so the phone creates a local-only target with the same name.
            server.addTopic(FakeTopic(canonicalId, "Local Target", "LOCAL TARGET"))
            val localTarget = device.topics.save(TopicDraft(name = "Local Target"))
            assertTrue(localTarget != canonicalId)
            assertEquals(LibraryWriteResult.Queued(localTarget), device.topics.setDescription(localTarget, "Local target words"))
            assertEquals(LibraryWriteResult.Queued(localTarget), device.topics.merge(source, localTarget))
            assertNull(device.topics.get(source))
            assertEquals("Local target words\n\nSource words", device.topics.get(localTarget)?.description)
            assertEquals("[[Local Target]] note", device.annotations.get(note)?.content)
            assertTrue(server.topicsSnapshot().none { it.id == canonicalId && it.description != null })

            server.resetRequestLog()
            syncOk(device)
            val paths = server.requestLog
            val topicsSyncIndex = paths.indexOfFirst { it.path == "/mobile/v1/topics/sync" }
            val mergeIndex =
                paths.indexOfFirst {
                    it.method == "POST" && it.path == "/mobile/v1/topics/$source/merge"
                }
            assertTrue(topicsSyncIndex >= 0 && mergeIndex > topicsSyncIndex)
            val mergeBody = paths[mergeIndex].body.decodeToString()
            assertTrue(mergeBody.contains(canonicalId), "the merge target follows remapped_ids: $mergeBody")
            val canonical = server.topicsSnapshot().single { it.id == canonicalId }
            assertEquals(
                canonicalId,
                device.topics
                    .observeAll()
                    .first()
                    .single { it.name == "Local Target" }
                    .id,
            )
            assertEquals("Local target words\n\nSource words", canonical.description)
            assertEquals("[[Local Target]] note", server.notesSnapshot().first { it.id == note }.content)
            assertTrue(
                server
                    .notesSnapshot()
                    .first { it.id == note }
                    .topicIds
                    .contains(canonicalId),
            )
            assertTrue(server.topicsSnapshot().none { it.id == source })
            assertTrue(
                device.topics
                    .observeFailures()
                    .first()
                    .isEmpty(),
            )
            assertEquals(0, device.database.outboxDao().count())
            device.close()
        }

    @Test
    fun deleteAfterRenameRewritesPlainWordsAndSendsRenameThenDelete(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            val device = setupBookAndTopic(server, clock, "Old Name")
            val topicId = topicIdByName(device, "Old Name")
            val note = addNote(device, "Keep [[Old Name]] words", listOf(topicId))

            assertEquals(LibraryWriteResult.Queued(topicId), device.topics.rename(topicId, "New Name"))
            assertTrue(device.topics.delete(topicId))
            assertNull(device.topics.get(topicId))
            assertEquals("Keep New Name words", device.annotations.get(note)?.content)
            assertTrue(
                device.annotations
                    .get(note)!!
                    .topicIds
                    .isEmpty(),
            )
            assertFalse(
                device.search
                    .search("New Name")
                    .topics
                    .any { it.id == topicId },
            )

            server.resetRequestLog()
            syncOk(device)
            val renameIndex =
                server.requestLog.indexOfFirst {
                    it.method == "PUT" && it.path == "/mobile/v1/topics/$topicId"
                }
            val deleteIndex =
                server.requestLog.indexOfFirst {
                    it.method == "DELETE" && it.path == "/mobile/v1/topics/$topicId"
                }
            assertTrue(renameIndex >= 0 && deleteIndex > renameIndex, "deletes go after renames")
            assertTrue(server.topicsSnapshot().none { it.id == topicId })
            assertTrue(server.topicTombstonesSnapshot().any { it.id == topicId })
            assertEquals("Keep New Name words", server.notesSnapshot().first { it.id == note }.content)
            assertTrue(
                server
                    .notesSnapshot()
                    .first { it.id == note }
                    .topicIds
                    .isEmpty(),
            )
            assertEquals("Keep New Name words", device.annotations.get(note)?.content)
            assertEquals(0, device.database.outboxDao().count())
            device.close()
        }

    @Test
    fun remappedIdAdoptsCanonicalTopicAndPendingWrites(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            val device = createTestDevice(server, clock)
            server.addBook(FakeBook(id = bookId, title = "Book"))
            syncOk(device)
            val canonicalId = "019b6f3e-bbbb-7000-8000-000000000088"
            server.addTopic(FakeTopic(canonicalId, "Stoic", "STOIC"))
            val ideaId = "11111111-0000-0000-0000-000000000002"
            val localId = device.topics.save(TopicDraft(name = "stoic"))
            assertTrue(localId != canonicalId)
            val note =
                device.annotations.save(
                    AnnotationDraft(
                        bookId = bookId,
                        selectedText = "Quote",
                        content = "[[stoic]] thought",
                        topicIds = listOf(localId),
                    ),
                )
            assertEquals(LibraryWriteResult.Queued(localId), device.topics.rename(localId, "Stoic"))
            assertEquals(LibraryWriteResult.Queued(localId), device.topics.setDescription(localId, "Calm words"))
            assertEquals(LibraryWriteResult.Queued(localId), device.topics.setKind(listOf(localId), ideaId))

            syncOk(device)
            assertEquals(
                setOf(canonicalId),
                device.topics
                    .observeAll()
                    .first()
                    .map { it.id }
                    .toSet(),
            )
            val synced = device.topics.get(canonicalId)!!
            assertEquals("Stoic", synced.name)
            assertEquals("Calm words", synced.description)
            assertEquals(ideaId, synced.kindId)
            assertEquals(listOf(canonicalId), device.annotations.get(note)?.topicIds)
            val serverTopic = server.topicsSnapshot().single { it.id == canonicalId }
            assertEquals("Stoic", serverTopic.name)
            assertEquals("Calm words", serverTopic.description)
            assertEquals(ideaId, serverTopic.kindId)
            assertTrue(server.topicsSnapshot().none { it.id == localId })
            assertEquals(setOf(canonicalId), server.notesSnapshot().first { it.id == note }.topicIds)
            assertTrue(noTopicPhaseWrites(device))
            assertTrue(
                device.topics
                    .observeFailures()
                    .first()
                    .isEmpty(),
            )
            device.close()
        }

    @Test
    fun descriptionAndKindUseRoutesWithTopicsWriteAndKeepLegacyPathOnOldServers(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            val device = setupBookAndTopic(server, clock, "Topic", description = "Old")
            val topicId = topicIdByName(device, "Topic")
            val ideaId = "11111111-0000-0000-0000-000000000002"

            assertEquals(LibraryWriteResult.Queued(topicId), device.topics.setDescription(topicId, "  New words  "))
            assertEquals("New words", device.topics.get(topicId)?.description)
            assertEquals(
                LibraryWriteResult.Invalid("At least one topic id is required."),
                device.topics.setKind(emptyList(), null),
            )
            assertEquals(LibraryWriteResult.Queued(topicId), device.topics.setKind(listOf(topicId), ideaId))
            server.resetRequestLog()
            syncOk(device)
            assertTrue(
                server.requestLog.any {
                    it.method == "PUT" && it.path == "/mobile/v1/topics/$topicId/description"
                },
            )
            assertTrue(
                server.requestLog.any {
                    it.method == "PUT" && it.path == "/mobile/v1/topics/kind"
                },
            )
            val serverTopic = server.topicsSnapshot().first { it.id == topicId }
            assertEquals("New words", serverTopic.description)
            assertEquals(ideaId, serverTopic.kindId)
            assertEquals("reader", serverTopic.kindSource)

            assertEquals(LibraryWriteResult.Queued(topicId), device.topics.setDescription(topicId, ""))
            assertEquals(LibraryWriteResult.Queued(topicId), device.topics.setKind(listOf(topicId), null))
            syncOk(device)
            assertNull(server.topicsSnapshot().first { it.id == topicId }.description)
            assertNull(server.topicsSnapshot().first { it.id == topicId }.kindId)

            // An old server keeps the /topics/sync upsert path for edits.
            val oldClock = MutableClock()
            val oldServer = FakeNostosServer(oldClock)
            oldServer.capabilitiesFeatures =
                listOf("pairing", "topics", "annotations", "progress", "files", "library", "collections")
            val oldDevice = setupBookAndTopic(oldServer, oldClock, "Legacy", description = "Before")
            val oldTopic = topicIdByName(oldDevice, "Legacy")
            assertEquals(LibraryWriteResult.Unsupported(ServerFeatures.TOPICS_WRITE), oldDevice.topics.rename(oldTopic, "Nope"))
            assertEquals(
                LibraryWriteResult.Unsupported(ServerFeatures.TOPICS_WRITE),
                oldDevice.topics.merge(oldTopic, oldTopic),
            )
            assertEquals(
                LibraryWriteResult.Unsupported(ServerFeatures.TOPICS_WRITE),
                oldDevice.topics.setDescription(oldTopic, "After"),
            )
            oldDevice.topics.save(
                TopicDraft(
                    id = oldTopic,
                    name = "Legacy",
                    description = "After",
                    kindId = null,
                ),
            )
            assertNotNull(oldDevice.database.outboxDao().get(OutboxKinds.TOPIC, oldTopic))
            assertNull(oldDevice.database.outboxDao().get(OutboxKinds.TOPIC_DESCRIPTION, oldTopic))
            oldServer.resetRequestLog()
            syncOk(oldDevice)
            assertTrue(oldServer.requestLog.any { it.path == "/mobile/v1/topics/sync" })
            assertTrue(
                oldServer.requestLog.none {
                    it.method == "PUT" && it.path.contains("/topics/$oldTopic")
                },
            )
            oldDevice.close()
            device.close()
        }

    @Test
    fun refusedTopicWriteRecordsFailureDropsRowAndRestoresServerVersion(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            val device = setupBookAndTopic(server, clock, "Old Name", description = "Words")
            val topicId = topicIdByName(device, "Old Name")

            assertEquals(LibraryWriteResult.Queued(topicId), device.topics.rename(topicId, "Refused"))
            server.forcedError = { request ->
                if (request.method == "PUT" && request.path == "/mobile/v1/topics/$topicId") {
                    jsonError(400, "Invalid topic name.")
                } else {
                    null
                }
            }
            syncOk(device)
            assertNull(device.database.outboxDao().get(OutboxKinds.TOPIC_RENAME, topicId))
            val failure =
                device.topics
                    .observeFailures()
                    .first()
                    .single()
            assertEquals(LibraryWriteKind.Topic, failure.kind)
            assertEquals(topicId, failure.entityId)
            assertEquals(400, failure.status)
            assertEquals("Invalid topic name.", failure.message)
            assertEquals("Old Name", device.topics.get(topicId)?.name)
            assertEquals("Old Name", server.topicsSnapshot().first { it.id == topicId }.name)
            device.topics.clearFailure(LibraryWriteKind.Topic, topicId)
            assertTrue(
                device.topics
                    .observeFailures()
                    .first()
                    .isEmpty(),
            )

            server.forcedError = { request ->
                if (request.method == "PUT" && request.path == "/mobile/v1/topics/$topicId") {
                    jsonError(503, "busy")
                } else {
                    null
                }
            }
            assertEquals(LibraryWriteResult.Queued(topicId), device.topics.rename(topicId, "Retry"))
            val failed = device.engine.syncNow()
            val error = assertIs<SyncResult.Failed>(failed).error
            assertIs<NostosError.ServerError>(error)
            assertEquals(503, error.status)
            assertNotNull(device.database.outboxDao().get(OutboxKinds.TOPIC_RENAME, topicId))
            assertEquals("Retry", device.topics.get(topicId)?.name)
            server.forcedError = null
            syncOk(device)
            assertEquals("Retry", server.topicsSnapshot().first { it.id == topicId }.name)
            assertEquals("Retry", device.topics.get(topicId)?.name)
            assertEquals(0, device.database.outboxDao().count())
            device.close()
        }

    @Test
    fun kindCreateAdoptsServerIdEverywhereAndSyncs(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            val device = createTestDevice(server, clock)
            server.addBook(FakeBook(id = bookId, title = "Book"))
            syncOk(device)
            val topicId = device.topics.save(TopicDraft(name = "Kindly"))
            syncOk(device)

            val created = assertIs<LibraryWriteResult.Queued>(device.topics.createKind("  Quote  ", "kind-7"))
            val localKindId = created.id
            assertEquals(
                "Quote",
                device.topics
                    .getKinds()
                    .first { it.id == localKindId }
                    .name,
            )
            assertEquals(
                7,
                device.topics
                    .getKinds()
                    .first { it.id == localKindId }
                    .sortOrder,
            )
            assertEquals(LibraryWriteResult.Queued(topicId), device.topics.setKind(listOf(topicId), localKindId))
            assertEquals(localKindId, device.topics.get(topicId)?.kindId)

            server.resetRequestLog()
            syncOk(device)
            val createIndex =
                server.requestLog.indexOfFirst {
                    it.method == "POST" && it.path == "/mobile/v1/topic-kinds"
                }
            val assignIndex =
                server.requestLog.indexOfFirst {
                    it.method == "PUT" && it.path == "/mobile/v1/topics/kind"
                }
            assertTrue(createIndex >= 0 && assignIndex > createIndex, "a kind is created before it is assigned")
            val serverKind = server.topicKindsSnapshot().single { it.name == "Quote" }
            assertTrue(serverKind.id != localKindId, "the server ignores a client kind id")
            val kinds = device.topics.getKinds()
            assertTrue(kinds.none { it.id == localKindId })
            assertEquals(serverKind.id, kinds.first { it.name == "Quote" }.id)
            assertEquals(serverKind.id, device.topics.get(topicId)?.kindId)
            assertEquals(serverKind.id, server.topicsSnapshot().first { it.id == topicId }.kindId)
            assertTrue(noTopicPhaseWrites(device))
            assertTrue(noKindWrites(device))
            assertTrue(
                device.topics
                    .observeFailures()
                    .first()
                    .isEmpty(),
            )

            assertEquals(
                LibraryWriteResult.Invalid("A topic kind with this name already exists."),
                device.topics.createKind("quote", "kind-8"),
            )
            assertEquals(
                LibraryWriteResult.Invalid("This color is already used by another topic kind."),
                device.topics.createKind("Unique", "kind-7"),
            )
            device.close()
        }

    @Test
    fun kindUpdateSwapReorderAndDeleteSyncAndValidate(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            val device = createTestDevice(server, clock)
            server.addBook(FakeBook(id = bookId, title = "Book"))
            syncOk(device)
            val kindId = assertIs<LibraryWriteResult.Queued>(device.topics.createKind("Quote", "kind-7")).id
            syncOk(device)
            val serverId =
                device.topics
                    .getKinds()
                    .first { it.name == "Quote" }
                    .id
            val person = device.topics.getKinds().first { it.name == "Person" }

            assertEquals(
                LibraryWriteResult.Invalid("This color is already used by another topic kind."),
                device.topics.updateKind(serverId, colorKey = person.colorKey),
            )
            assertEquals(LibraryWriteResult.Queued(serverId), device.topics.updateKind(serverId, name = "Quotation"))
            assertEquals(
                LibraryWriteResult.Queued(serverId),
                device.topics.updateKind(serverId, colorKey = person.colorKey, swapColor = true),
            )
            val localQuote = device.topics.getKinds().first { it.id == serverId }
            val localPerson = device.topics.getKinds().first { it.id == person.id }
            assertEquals("Quotation", localQuote.name)
            assertEquals(person.colorKey, localQuote.colorKey)
            assertEquals("kind-7", localPerson.colorKey)
            assertEquals(
                1,
                device.database
                    .outboxDao()
                    .forKind(OutboxKinds.TOPIC_KIND_UPDATE)
                    .size,
            )

            syncOk(device)
            val serverQuote = server.topicKindsSnapshot().first { it.id == serverId }
            val serverPerson = server.topicKindsSnapshot().first { it.id == person.id }
            assertEquals("Quotation", serverQuote.name)
            assertEquals(person.colorKey, serverQuote.colorKey)
            assertEquals("kind-7", serverPerson.colorKey)
            assertEquals(
                serverQuote,
                device.topics.getKinds().first { it.id == serverId }.let {
                    page.nostos.shared.support
                        .FakeTopicKind(it.id, it.name, it.colorKey, it.sortOrder)
                },
            )

            val reversed =
                device.topics
                    .getKinds()
                    .map { it.id }
                    .reversed()
            assertEquals(LibraryWriteResult.Queued(), device.topics.reorderKinds(reversed))
            assertEquals(
                reversed,
                device.topics
                    .getKinds()
                    .sortedBy { it.sortOrder }
                    .map { it.id },
            )
            assertEquals(
                LibraryWriteResult.Invalid("The order must list every topic kind exactly once."),
                device.topics.reorderKinds(reversed.drop(1)),
            )
            syncOk(device)
            assertEquals(
                reversed,
                server.topicKindsSnapshot().sortedBy { it.sortOrder }.map { it.id },
            )
            assertEquals(
                reversed,
                device.topics
                    .getKinds()
                    .sortedBy { it.sortOrder }
                    .map { it.id },
            )

            val topicId = device.topics.save(TopicDraft(name = "Tagged"))
            syncOk(device)
            assertEquals(LibraryWriteResult.Queued(topicId), device.topics.setKind(listOf(topicId), serverId))
            syncOk(device)
            assertEquals(serverId, device.topics.get(topicId)?.kindId)
            assertEquals(LibraryWriteResult.Queued(serverId), device.topics.deleteKind(serverId))
            assertNull(device.topics.get(topicId)?.kindId)
            assertTrue(device.topics.getKinds().none { it.id == serverId })
            syncOk(device)
            assertTrue(server.topicKindsSnapshot().none { it.id == serverId })
            assertNull(server.topicsSnapshot().first { it.id == topicId }.kindId)
            assertTrue(noTopicPhaseWrites(device))
            assertTrue(noKindWrites(device))
            device.close()
        }

    @Test
    fun refusedKindWriteDropsOptimisticKindShowsFailureAndReverts(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            val device = createTestDevice(server, clock)
            server.addBook(FakeBook(id = bookId, title = "Book"))
            syncOk(device)
            val topicId = device.topics.save(TopicDraft(name = "Topic"))
            syncOk(device)
            val kindId = assertIs<LibraryWriteResult.Queued>(device.topics.createKind("Quote", "kind-7")).id
            device.topics.setKind(listOf(topicId), kindId)
            server.forcedError = { request ->
                if (request.method == "POST" && request.path == "/mobile/v1/topic-kinds") {
                    jsonError(409, "A topic kind with this name already exists.")
                } else {
                    null
                }
            }
            syncOk(device)
            val failure =
                device.topics
                    .observeFailures()
                    .first()
                    .single()
            assertEquals(LibraryWriteKind.TopicKind, failure.kind)
            assertEquals(kindId, failure.entityId)
            assertEquals(409, failure.status)
            assertTrue(device.topics.getKinds().none { it.id == kindId })
            assertNull(device.topics.get(topicId)?.kindId)
            assertTrue(noTopicPhaseWrites(device))
            assertTrue(noKindWrites(device))
            device.close()
        }

    @Test
    fun topicWritesOrderAndDependenciesFollowPhases(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            val device = createTestDevice(server, clock)
            server.addBook(FakeBook(id = bookId, title = "Book"))
            syncOk(device)
            val renameId = device.topics.save(TopicDraft(name = "Rename Me"))
            val mergeSource = device.topics.save(TopicDraft(name = "Merge Source"))
            val mergeTarget = device.topics.save(TopicDraft(name = "Merge Target"))
            val descId = device.topics.save(TopicDraft(name = "Describe Me"))
            val kindId = device.topics.save(TopicDraft(name = "Kind Me"))
            val deleteId = device.topics.save(TopicDraft(name = "Delete Me"))
            syncOk(device)
            val newTopic = device.topics.save(TopicDraft(name = "Brand New"))
            val kindDef = "11111111-0000-0000-0000-000000000002"

            device.topics.rename(renameId, "Renamed")
            device.topics.merge(mergeSource, mergeTarget)
            device.topics.setDescription(descId, "Words")
            device.topics.setKind(listOf(kindId), kindDef)
            device.topics.delete(deleteId)

            server.resetRequestLog()
            syncOk(device)
            val paths = server.requestLog

            fun idx(predicate: (page.nostos.shared.support.FakeRequest) -> Boolean): Int = paths.indexOfFirst(predicate)
            val createIdx =
                idx { it.method == "POST" && it.path == "/mobile/v1/topics/sync" && it.body.decodeToString().contains(newTopic) }
            val renameIdx = idx { it.method == "PUT" && it.path == "/mobile/v1/topics/$renameId" }
            val mergeIdx = idx { it.method == "POST" && it.path == "/mobile/v1/topics/$mergeSource/merge" }
            val descIdx = idx { it.method == "PUT" && it.path == "/mobile/v1/topics/$descId/description" }
            val kindIdx = idx { it.method == "PUT" && it.path == "/mobile/v1/topics/kind" }
            val deleteIdx = idx { it.method == "DELETE" && it.path == "/mobile/v1/topics/$deleteId" }
            val annotationsIdx = idx { it.path == "/mobile/v1/annotations/sync" }
            assertTrue(createIdx >= 0 && renameIdx > createIdx)
            assertTrue(mergeIdx > renameIdx)
            assertTrue(descIdx > mergeIdx)
            assertTrue(kindIdx > descIdx)
            assertTrue(deleteIdx > kindIdx)
            assertTrue(annotationsIdx > deleteIdx, "annotations come after every topic write")
            assertTrue(server.topicsSnapshot().none { it.id == deleteId })
            assertEquals("Renamed", server.topicsSnapshot().first { it.id == renameId }.name)
            assertEquals("Words", server.topicsSnapshot().first { it.id == descId }.description)
            assertEquals(kindDef, server.topicsSnapshot().first { it.id == kindId }.kindId)
            assertEquals("Brand New", server.topicsSnapshot().first { it.id == newTopic }.name)
            assertTrue(server.topicsSnapshot().none { it.id == mergeSource })
            assertEquals(0, device.database.outboxDao().count())
            device.close()
        }

    @Test
    fun localOnlyDeleteStaysHiddenAndOldServerDeleteKeepsTombstoneUpsert(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            val device = createTestDevice(server, clock)
            server.addBook(FakeBook(id = bookId, title = "Book"))
            syncOk(device)
            val topicId = device.topics.save(TopicDraft(name = "Never Synced"))
            assertTrue(device.topics.delete(topicId))
            assertNull(device.topics.get(topicId))
            assertNotNull(device.database.outboxDao().get(OutboxKinds.TOPIC, topicId))
            assertNull(device.database.outboxDao().get(OutboxKinds.TOPIC_DELETE, topicId))
            syncOk(device)
            assertNull(device.database.topicDao().get(topicId))
            assertTrue(server.topicsSnapshot().none { it.id == topicId })
            assertTrue(server.topicTombstonesSnapshot().any { it.id == topicId })
            assertEquals(0, device.database.outboxDao().count())
            device.close()
        }

    @Test
    fun mergeOfLocalOnlySourceIntoConfirmedTargetMovesItsWordsAndLinksWithoutResurrectingIt(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            val device = setupBookAndTopic(server, clock, "Target", description = "Target words")
            val target = topicIdByName(device, "Target")
            val localSource = device.topics.save(TopicDraft(name = "Local Only", description = "Local source words"))
            val missingKind = "11111111-0000-0000-0000-000000000099"
            val source = topicIdByName(device, "Local Only")
            val note =
                device.annotations.save(
                    AnnotationDraft(
                        bookId = bookId,
                        selectedText = "Quote",
                        content = "Uses [[Local Only]]",
                        topicIds = listOf(source),
                    ),
                )
            assertEquals(
                LibraryWriteResult.Invalid("Topic kind not found."),
                device.topics.setKind(listOf(source), missingKind),
            )
            assertEquals(LibraryWriteResult.Queued(target), device.topics.merge(source, target))
            assertNull(device.topics.get(source))
            val merged = device.topics.get(target)!!
            assertEquals("Target words\n\nLocal source words", merged.description)
            assertEquals("Uses [[Target]]", device.annotations.get(note)?.content)
            assertEquals(listOf(target), device.annotations.get(note)?.topicIds)
            assertNotNull(device.database.outboxDao().get(OutboxKinds.TOPIC_DELETE, source))
            assertNull(device.database.outboxDao().get(OutboxKinds.TOPIC_MERGE, source))
            assertNotNull(device.database.outboxDao().get(OutboxKinds.TOPIC_DESCRIPTION, target))

            syncOk(device)
            assertTrue(server.topicsSnapshot().none { it.id == source })
            val serverTarget = server.topicsSnapshot().single { it.id == target }
            assertEquals("Target words\n\nLocal source words", serverTarget.description)
            assertEquals("Uses [[Target]]", server.notesSnapshot().single().content)
            assertTrue(
                server
                    .notesSnapshot()
                    .single()
                    .topicIds
                    .contains(target),
            )
            assertEquals(0, device.database.outboxDao().count())
            assertTrue(
                device.topics
                    .observeFailures()
                    .first()
                    .isEmpty(),
            )
            device.close()
        }

    @Test
    fun kindCreateThenEditOrDeleteOfflineMergesIntoOneRow(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            val device = createTestDevice(server, clock)
            server.addBook(FakeBook(id = bookId, title = "Book"))
            syncOk(device)
            val composed = assertIs<LibraryWriteResult.Queued>(device.topics.createKind("Draft", "kind-7")).id
            assertEquals(LibraryWriteResult.Queued(composed), device.topics.updateKind(composed, name = "Final", colorKey = "kind-8"))
            assertEquals(
                "Final",
                device.topics
                    .getKinds()
                    .first { it.id == composed }
                    .name,
            )
            assertEquals(
                "kind-8",
                device.topics
                    .getKinds()
                    .first { it.id == composed }
                    .colorKey,
            )
            assertEquals(
                1,
                device.database
                    .outboxDao()
                    .forKind(OutboxKinds.TOPIC_KIND_CREATE)
                    .size,
            )
            assertTrue(
                device.database
                    .outboxDao()
                    .forKind(OutboxKinds.TOPIC_KIND_UPDATE)
                    .isEmpty(),
            )

            val removed = assertIs<LibraryWriteResult.Queued>(device.topics.createKind("Temporary", "kind-9")).id
            assertEquals(LibraryWriteResult.Queued(removed), device.topics.deleteKind(removed))
            assertTrue(device.database.outboxDao().get(OutboxKinds.TOPIC_KIND_CREATE, removed) == null)
            assertNotNull(device.database.outboxDao().get(OutboxKinds.TOPIC_KIND_DELETE, removed))

            syncOk(device)
            val kinds = server.topicKindsSnapshot()
            assertTrue(kinds.any { it.name == "Final" && it.colorKey == "kind-8" })
            assertTrue(kinds.none { it.name == "Temporary" })
            assertEquals(
                kinds.map { it.id }.toSet(),
                device.topics
                    .getKinds()
                    .map { it.id }
                    .toSet(),
            )
            assertTrue(noKindWrites(device))
            device.close()
        }

    @Test
    fun missingTopicsWriteFeatureRefusesQueuesAndKeepsLocalState(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            server.capabilitiesFeatures = listOf("pairing", "topics", "annotations", "progress", "files", "library", "collections")
            val device = setupBookAndTopic(server, clock, "Plain")
            val topicId = topicIdByName(device, "Plain")
            val before = device.topics.get(topicId)
            assertEquals(
                LibraryWriteResult.Unsupported(ServerFeatures.TOPICS_WRITE),
                device.topics.rename(topicId, "New"),
            )
            assertEquals(
                LibraryWriteResult.Unsupported(ServerFeatures.TOPICS_WRITE),
                device.topics.setDescription(topicId, "Desc"),
            )
            assertEquals(
                LibraryWriteResult.Unsupported(ServerFeatures.TOPIC_KINDS_WRITE),
                device.topics.createKind("Kind", "kind-7"),
            )
            assertEquals(before, device.topics.get(topicId))
            assertEquals(0, device.database.outboxDao().count())
            device.close()
        }

    @Test
    fun unrelatedTopicRepositoryWithoutAccountKeepsLegacyBehaviour(): Unit =
        runBlocking {
            val clock = MutableClock()
            val db =
                page.nostos.shared.support
                    .newInMemoryDatabase()
            val topics = TopicRepository(db, clock)
            val id = topics.save(TopicDraft(name = "Stoicism", description = "Old"))
            val failure =
                kotlin.test.assertFailsWith<IllegalArgumentException> {
                    topics.save(TopicDraft(id = id, name = "New name"))
                }
            assertTrue(failure.message.orEmpty().contains("rename", ignoreCase = true))
            assertEquals(id, topics.save(TopicDraft(id = id, name = "stoicism", description = "New")))
            assertEquals("Stoicism", topics.get(id)?.name)
            assertEquals("New", topics.get(id)?.description)
            assertEquals(1, db.outboxDao().forKind(OutboxKinds.TOPIC).size)
            db.close()
        }
}
