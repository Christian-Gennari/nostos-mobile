package page.nostos.shared.store

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import page.nostos.shared.repository.AnnotationDraft
import page.nostos.shared.repository.AnnotationKind
import page.nostos.shared.repository.AnnotationRepository
import page.nostos.shared.repository.BookType
import page.nostos.shared.repository.LibraryFilter
import page.nostos.shared.repository.LibraryRepository
import page.nostos.shared.repository.LibrarySort
import page.nostos.shared.repository.LocalFileFailureReasons
import page.nostos.shared.repository.LocalFileInfo
import page.nostos.shared.repository.LocalFileState
import page.nostos.shared.repository.PlacedState
import page.nostos.shared.repository.ReadingStatus
import page.nostos.shared.repository.TopicDraft
import page.nostos.shared.repository.TopicRepository
import page.nostos.shared.support.FakeBook
import page.nostos.shared.support.FakeCollection
import page.nostos.shared.support.FakeNostosServer
import page.nostos.shared.support.MutableClock
import page.nostos.shared.support.createTestDevice
import page.nostos.shared.support.newInMemoryDatabase
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StoreAndRepositoriesTest {
    @Test
    fun databaseReopensWithDataAndSchemaV1IsExportedWithoutTokens() =
        runBlocking {
            val directory =
                kotlin.io.path
                    .createTempDirectory("nostos-db-test")
                    .toFile()
            val path = File(directory, "nostos.db").absolutePath
            val clock = MutableClock()
            val first = openNostosDatabase(path)
            val topics = TopicRepository(first, clock)
            val annotations = AnnotationRepository(first, clock)
            val topicId = topics.save(TopicDraft(name = "Persisted topic", description = "Kept"))
            val annotationId =
                annotations.save(
                    AnnotationDraft(
                        bookId = "019b6f3e-4444-7000-8000-000000000001",
                        content = "Kept note",
                        selectedText = "Kept",
                        cfiRange = "epubcfi(/6/2!/4/2,/1:0,/1:4)",
                    ),
                )
            first.close()

            val reopened = openNostosDatabase(path)
            assertEquals("Persisted topic", reopened.topicDao().get(topicId)?.name)
            assertEquals("Kept note", reopened.annotationDao().get(annotationId)?.content)
            assertNull(reopened.syncCursorDao().get("missing"))
            reopened.close()
            directory.deleteRecursively()

            val schema = MigrationTestSupport.exportedSchema(1)
            assertTrue(schema.isFile, "1.json must be exported and committed")
            assertEquals(1, MigrationTestSupport.exportedSchemaVersion(schema))
            val schemaText = schema.readText()
            assertFalse(schemaText.contains("\"token\""), "the schema never stores a token")
            assertTrue(schemaText.contains("\"server_account\""))
            assertTrue(schemaText.contains("annotations_fts"))
            assertTrue(schemaText.contains("books_fts"))
            assertTrue(schemaText.contains("topics_fts"))
            val currentSchema = MigrationTestSupport.exportedSchema(8)
            assertTrue(currentSchema.isFile, "8.json must be exported and committed")
            assertEquals(8, MigrationTestSupport.exportedSchemaVersion(currentSchema))
            assertEquals(NostosDatabase.VERSION, MigrationTestSupport.exportedSchemaVersion(currentSchema))
            val currentSchemaText = currentSchema.readText()
            assertTrue(currentSchemaText.contains("reopenPending"))
            assertTrue(currentSchemaText.contains("planName"))
            assertTrue(MigrationTestSupport.exportedSchema(7).isFile, "7.json stays exported")
            assertTrue(MigrationTestSupport.exportedSchema(6).isFile, "6.json stays exported")
            assertTrue(currentSchemaText.contains("addedAtMillis"))
            assertTrue(currentSchemaText.contains("fileEtag"))
            assertTrue(currentSchemaText.contains("partialPath"))
            assertTrue(currentSchemaText.contains("needsRefresh"))
            assertTrue(currentSchemaText.contains("local_tracks"))
            assertTrue(currentSchemaText.contains("clipStartSeconds"))
            assertTrue(currentSchemaText.contains("positionSeconds"))
            assertTrue(currentSchemaText.contains("personalReview"))
            assertTrue(currentSchemaText.contains("editionRating"))
            assertTrue(currentSchemaText.contains("firstPublished"))
            assertTrue(currentSchemaText.contains("write_failures"))
            assertTrue(currentSchemaText.contains("payload"))
            assertTrue(currentSchemaText.contains("writings"))
            assertTrue(currentSchemaText.contains("writing_notes"))
            assertTrue(MigrationTestSupport.exportedSchema(5).isFile, "5.json stays exported")
            assertTrue(MigrationTestSupport.exportedSchema(4).isFile, "4.json stays exported")
            assertEquals(8, NostosDatabase.VERSION)
            assertEquals(7, NostosDatabase.MIGRATIONS.size)

            // The migration harness opens the current version with an explicit migration list.
            val harnessPath =
                File(
                    kotlin.io.path
                        .createTempDirectory("nostos-migrate")
                        .toFile(),
                    "db.sqlite",
                ).absolutePath
            val harnessDb = MigrationTestSupport.openWithMigrations(harnessPath, emptyArray())
            assertEquals(0, harnessDb.topicDao().getAll().size)
            harnessDb.close()
        }

    @Test
    fun migrationFromVersion1KeepsBooksAndAddsTheLocalAddedOrder(): Unit =
        runBlocking {
            val directory =
                kotlin.io.path
                    .createTempDirectory("nostos-migrate-v1")
                    .toFile()
            val path = File(directory, "nostos.db").absolutePath
            val v1 = MigrationTestSupport.exportedSchema(1).readText()
            val driver =
                androidx.sqlite.driver.bundled
                    .BundledSQLiteDriver()
            val connection = driver.open(path)
            try {
                val root =
                    kotlinx.serialization.json.Json
                        .parseToJsonElement(v1)
                        .let { (it as kotlinx.serialization.json.JsonObject)["database"] as kotlinx.serialization.json.JsonObject }
                for (element in root.getValue("entities") as kotlinx.serialization.json.JsonArray) {
                    val entity = element as kotlinx.serialization.json.JsonObject
                    val table = entity.getValue("tableName").let { (it as kotlinx.serialization.json.JsonPrimitive).content }
                    val createSql =
                        entity
                            .getValue("createSql")
                            .let { (it as kotlinx.serialization.json.JsonPrimitive).content }
                            .replace("\${TABLE_NAME}", table)
                    connection.prepare(createSql).use { it.step() }
                    val indices = entity["indices"] as? kotlinx.serialization.json.JsonArray
                    if (indices != null) {
                        for (indexElement in indices) {
                            val indexObject = indexElement as kotlinx.serialization.json.JsonObject
                            val indexSql =
                                indexObject
                                    .getValue("createSql")
                                    .let { (it as kotlinx.serialization.json.JsonPrimitive).content }
                                    .replace("\${TABLE_NAME}", table)
                            connection.prepare(indexSql).use { it.step() }
                        }
                    }
                }
                for (element in root.getValue("setupQueries") as kotlinx.serialization.json.JsonArray) {
                    val sql = (element as kotlinx.serialization.json.JsonPrimitive).content
                    connection.prepare(sql).use { it.step() }
                }
                val columns =
                    listOf(
                        "id",
                        "workId",
                        "type",
                        "title",
                        "author",
                        "subtitle",
                        "series",
                        "volume",
                        "language",
                        "published",
                        "description",
                        "format",
                        "hasFile",
                        "coverVersion",
                        "rating",
                        "favourite",
                        "readingStatus",
                        "progressPercent",
                        "location",
                        "lastReadAtMillis",
                        "finishedAtMillis",
                        "duration",
                        "narrator",
                    )
                connection
                    .prepare(
                        "INSERT INTO books (${columns.joinToString(", ")}) VALUES (" +
                            columns.joinToString(", ") { "?" } + ")",
                    ).use { statement ->
                        statement.bindText(1, "old-book")
                        statement.bindText(2, "work-1")
                        statement.bindText(3, "ebook")
                        statement.bindText(4, "Old Book")
                        // Defaults for the remaining nullable text columns.
                        for (index in 5..columns.size) {
                            val column = columns[index - 1]
                            when (column) {
                                "hasFile" -> statement.bindInt(index, 0)
                                "rating" -> statement.bindInt(index, 0)
                                "favourite" -> statement.bindInt(index, 0)
                                "progressPercent" -> statement.bindDouble(index, 0.0)
                                "type" -> statement.bindText(index, "ebook")
                                "readingStatus" -> statement.bindText(index, "unread")
                                else -> statement.bindNull(index)
                            }
                        }
                        statement.step()
                    }
                connection.prepare("PRAGMA user_version = 1").use { it.step() }
            } finally {
                connection.close()
            }

            val migrated = MigrationTestSupport.openWithMigrations(path, NostosDatabase.MIGRATIONS)
            val book = migrated.bookDao().get("old-book")
            assertEquals("Old Book", book?.title)
            assertEquals(0L, book?.addedAtMillis)
            migrated.close()
            directory.deleteRecursively()
        }

    @Test
    fun addedSortUsesLocalAddedTimeAndKeepsItAcrossSyncs(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            val first =
                server.addBook(
                    FakeBook(
                        id = "019b6f3e-4444-7000-8000-000000000101",
                        title = "First Added",
                        author = "A",
                    ),
                )
            val device = createTestDevice(server, clock)
            assertIs<page.nostos.shared.sync.SyncResult.Success>(device.engine.syncNow())
            clock.advance(10_000)
            val second =
                server.addBook(
                    FakeBook(
                        id = "019b6f3e-4444-7000-8000-000000000102",
                        title = "Second Added",
                        author = "B",
                    ),
                )
            clock.advance(5_000)
            assertIs<page.nostos.shared.sync.SyncResult.Success>(device.engine.syncNow())
            assertEquals(
                listOf(second.id, first.id),
                device.library
                    .observeLibrary(sort = page.nostos.shared.repository.LibrarySort.Added, limit = 10)
                    .first()
                    .map { it.id },
            )

            // A later sync changes the title but not when the book was added.
            server.booksSnapshot().first { it.id == first.id }.title = "First Added Renamed"
            server.setServerProgress(
                first.id,
                "epubcfi(/6/2!/4/2,/1:0)",
                10,
                clock.nowMillis(),
                readingStatus = "reading",
            )
            clock.advance(5_000)
            assertIs<page.nostos.shared.sync.SyncResult.Success>(device.engine.syncNow())
            val afterRename =
                device.library
                    .observeLibrary(sort = page.nostos.shared.repository.LibrarySort.Added, limit = 10)
                    .first()
            assertEquals(listOf(second.id, first.id), afterRename.map { it.id })
            assertEquals("First Added Renamed", afterRename.last().title)
            device.close()
        }

    @Test
    fun deleteKeepsTopicsAndSearchForUndoAndRestoreQueuesAgain(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            val book =
                server.addBook(
                    FakeBook(
                        id = "019b6f3e-4444-7000-8000-000000000201",
                        title = "Undo Book",
                        author = "Author",
                    ),
                )
            val device = createTestDevice(server, clock)
            assertIs<page.nostos.shared.sync.SyncResult.Success>(device.engine.syncNow())
            val topicId = device.topics.save(TopicDraft(name = "Attention"))
            val noteId =
                device.annotations.save(
                    AnnotationDraft(
                        bookId = book.id,
                        selectedText = "A marked sentence",
                        content = "My note about attention",
                        topicIds = listOf(topicId),
                    ),
                )
            assertIs<page.nostos.shared.sync.SyncResult.Success>(device.engine.syncNow())
            val topicUsedBefore =
                device.topics
                    .observeUsed()
                    .first()
                    .map { it.id }
            assertEquals(listOf(topicId), topicUsedBefore)

            assertTrue(device.annotations.delete(noteId))
            assertNull(device.annotations.get(noteId))
            assertTrue(
                device.search
                    .search("attention")
                    .annotations
                    .isEmpty(),
            )
            assertTrue(
                device.topics
                    .observeUsed()
                    .first()
                    .isEmpty(),
            )

            assertTrue(device.annotations.restore(noteId))
            val restored = device.annotations.get(noteId)!!
            assertTrue(restored.content.startsWith("My note about attention"))
            assertEquals(listOf(topicId), restored.topicIds)
            assertEquals(
                listOf(topicId),
                device.topics
                    .observeUsed()
                    .first()
                    .map { it.id },
            )
            assertTrue(
                device.search
                    .search("attention")
                    .annotations
                    .any { it.id == noteId },
            )
            assertTrue(device.annotations.updateContent(noteId, "A clearer note about attention"))
            assertEquals("A clearer note about attention", device.annotations.get(noteId)!!.content)
            // The old text held the server-added [[Attention]] mention; editing it out removes the link.
            assertTrue(
                device.annotations
                    .get(noteId)!!
                    .topicIds
                    .isEmpty(),
            )
            assertIs<page.nostos.shared.sync.SyncResult.Success>(device.engine.syncNow())
            assertNotNull(server.notesSnapshot().firstOrNull { it.id == noteId })
            assertTrue(
                server
                    .notesSnapshot()
                    .first { it.id == noteId }
                    .content
                    .contains("A clearer note about attention"),
            )
            device.close()
        }

    @Test
    fun annotationsCreatedBeforeCurrentMonthAreVisibleForTheHomeHighlight(): Unit =
        runBlocking {
            val db = newInMemoryDatabase()
            val clock = MutableClock()
            val annotations = AnnotationRepository(db, clock)
            val oldId =
                annotations.save(
                    AnnotationDraft(
                        bookId = "book-1",
                        selectedText = "Kept in October",
                        content = "",
                    ),
                )
            clock.advance(1000)
            val recentId =
                annotations.save(
                    AnnotationDraft(
                        bookId = "book-1",
                        selectedText = "Kept today",
                        content = "",
                    ),
                )
            val boundary = clock.nowMillis()
            val old = annotations.observeCreatedBefore(boundary, limit = 10).first()
            assertEquals(listOf(oldId), old.map { it.id })
            assertEquals(2, annotations.observeCreatedBefore(boundary + 1000, limit = 10).first().size)
            assertEquals(
                listOf(recentId),
                annotations.observeCreatedBefore(boundary + 1000, limit = 1).first().map { it.id },
            )
            db.close()
        }

    @Test
    fun editsWriteRowAndOutboxTogetherAndCollapseToNewest() =
        runBlocking {
            val db = newInMemoryDatabase()
            val clock = MutableClock()
            val annotations = AnnotationRepository(db, clock)
            val topics = TopicRepository(db, clock)

            val id =
                annotations.save(
                    AnnotationDraft(
                        bookId = "book-1",
                        kind = AnnotationKind.Note,
                        selectedText = "First",
                        content = "A note",
                        highlightColour = "sage",
                    ),
                )
            assertTrue(Regex("[0-9a-f]{8}-[0-9a-f]{4}-7[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}").matches(id))
            assertEquals(1, db.outboxDao().count())
            assertEquals(
                OutboxKinds.ANNOTATION,
                db
                    .outboxDao()
                    .forKind(OutboxKinds.ANNOTATION)
                    .single()
                    .kind,
            )
            val firstOutbox = db.outboxDao().forKind(OutboxKinds.ANNOTATION).single()
            assertEquals(1L, firstOutbox.generation)

            clock.advance(2000)
            annotations.save(
                AnnotationDraft(
                    id = id,
                    bookId = "book-1",
                    kind = AnnotationKind.Note,
                    selectedText = "First",
                    content = "Edited note",
                    highlightColour = "rose",
                ),
            )
            val outbox = db.outboxDao().forKind(OutboxKinds.ANNOTATION)
            assertEquals(1, outbox.size, "repeated edits collapse into one outbox row")
            assertEquals(2L, outbox.single().generation)
            assertEquals("Edited note", annotations.get(id)!!.content)
            assertEquals(PlacedState.NotPlaced, annotations.get(id)!!.placedState)

            assertTrue(annotations.setPlacedState(id, PlacedState.Placed))
            assertEquals(PlacedState.Placed, annotations.get(id)!!.placedState)
            assertEquals(
                2L,
                db
                    .outboxDao()
                    .forKind(OutboxKinds.ANNOTATION)
                    .single()
                    .generation,
            )

            val unsyncedId = annotations.save(AnnotationDraft(bookId = "book-1", content = "To delete"))
            assertEquals(2, db.outboxDao().count())
            assertTrue(annotations.delete(unsyncedId))
            assertNull(annotations.get(unsyncedId))
            assertNotNull(db.annotationDao().get(unsyncedId)?.deletedAtMillis, "deleted note keeps a tombstone")
            assertEquals(2, db.outboxDao().count(), "the tombstone stays queued for the server")

            // A failed edit writes neither the row nor the outbox entry.
            assertFailsWith<IllegalArgumentException> { annotations.save(AnnotationDraft(id = "unknown", bookId = "book-1")) }
            assertEquals(2, db.outboxDao().count())

            val topicId = topics.save(TopicDraft(name = "Gulligt", description = "Nice"))
            val sameTopicId = topics.save(TopicDraft(name = "  gulligt  "))
            assertEquals(topicId, sameTopicId, "names fold to one topic")
            assertEquals(1, db.outboxDao().forKind(OutboxKinds.TOPIC).size)
            assertEquals(1, db.outboxDao().get(OutboxKinds.TOPIC, topicId)!!.generation)
            val draftBefore = db.outboxDao().count()
            assertFailsWith<IllegalArgumentException> { topics.save(TopicDraft(name = "bad|name")) }
            assertFailsWith<IllegalArgumentException> { topics.save(TopicDraft(name = "[bad]")) }
            assertEquals(draftBefore, db.outboxDao().count())

            val secondTopic = topics.save(TopicDraft(name = "Ataraxia", description = "Calm"))
            assertTrue(topics.delete(secondTopic))
            assertNull(topics.get(secondTopic), "a deleted topic is hidden from lists")
            assertNotNull(
                db.topicDao().get(secondTopic)?.deletedAtMillis,
                "a deleted topic keeps a tombstone until the server confirms it",
            )

            db.close()
        }

    @Test
    fun topicRenameIsRefusedBecauseTheServerNeverAppliesIt(): Unit =
        runBlocking {
            val db = newInMemoryDatabase()
            val clock = MutableClock()
            val topics = TopicRepository(db, clock)
            val id = topics.save(TopicDraft(name = "Stoicism", description = "Old"))
            val failure =
                assertFailsWith<IllegalArgumentException> {
                    topics.save(TopicDraft(id = id, name = "New name"))
                }
            assertTrue(
                failure.message.orEmpty().contains("rename", ignoreCase = true),
                "clear error about the server keeping the original name, got: ${failure.message}",
            )
            assertEquals("Stoicism", topics.get(id)?.name)
            assertEquals("Old", topics.get(id)?.description)

            // Same folded name updates the other fields and keeps the stored spelling.
            assertEquals(
                id,
                topics.save(TopicDraft(id = id, name = "  stoicism  ", description = "New")),
            )
            assertEquals("Stoicism", topics.get(id)?.name)
            assertEquals("New", topics.get(id)?.description)
            db.close()
        }

    @Test
    fun libraryGridFiltersSortsDeskAndBookDetailThroughWorkId() =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            server.addCollection(FakeCollection("c1", "Favorites"))
            server.addCollection(FakeCollection("c2", "SciFi", "c1"))
            val work = "019b6f3e-5555-7000-8000-000000000001"
            val alpha =
                server.addBook(
                    FakeBook(
                        id = "019b6f3e-4444-7000-8000-000000000001",
                        workId = work,
                        title = "Alpha",
                        author = "Ann",
                        collectionIds = listOf("c1"),
                    ),
                )
            val beta =
                server.addBook(
                    FakeBook(
                        id = "019b6f3e-4444-7000-8000-000000000002",
                        workId = "019b6f3e-5555-7000-8000-000000000002",
                        type = "audiobook",
                        title = "Beta",
                        author = "Bob",
                        collectionIds = listOf("c2"),
                    ),
                )
            val gamma =
                server.addBook(
                    FakeBook(
                        id = "019b6f3e-4444-7000-8000-000000000003",
                        type = "physical",
                        title = "Gamma",
                        author = "Cid",
                    ),
                )
            val delta =
                server.addBook(
                    FakeBook(
                        id = "019b6f3e-4444-7000-8000-000000000004",
                        workId = work,
                        title = "Alpha Second Edition",
                        author = "Ann",
                        collectionIds = listOf("c1"),
                    ),
                )
            server.setServerProgress(alpha.id, "epubcfi(/6/2!/4/2,/1:0)", 30, clock.nowMillis(), "reading")
            clock.advance(5000)
            server.setServerProgress(beta.id, "audio:10", 100, clock.nowMillis(), "finished")
            clock.advance(5000)
            server.setServerProgress(delta.id, "epubcfi(/6/4!/4/2,/1:0)", 20, clock.nowMillis(), "reading")
            server.setBookFile(alpha.id, ByteArray(10) { 1 })
            server.setCover(alpha.id, byteArrayOf(9, 8, 7))

            val device = createTestDevice(server, clock)
            assertIs<page.nostos.shared.sync.SyncResult.Success>(device.engine.syncNow())
            device.library.saveLocalFile(
                LocalFileInfo(bookId = alpha.id, state = LocalFileState.Done, bytes = 10, totalBytes = 10),
            )

            val all = device.library.observeLibrary(sort = LibrarySort.Recent, limit = 50).first()
            assertEquals(listOf(delta.id, beta.id, gamma.id), all.map { it.id })
            // A note can belong to the edition that the grid hides, so its title must stay findable.
            val editions =
                device.library
                    .observeAllEditions()
                    .first()
                    .associateBy { it.id }
            assertEquals(setOf(alpha.id, beta.id, gamma.id, delta.id), editions.keys)
            assertEquals("Alpha", editions.getValue(alpha.id).title)
            assertTrue(editions.getValue(alpha.id).downloaded)
            val grouped = all.first { it.id == delta.id }
            assertEquals(2, grouped.editionCount)
            assertEquals(listOf(BookType.Ebook), grouped.editionTypes)
            assertEquals(
                listOf(
                    "Alpha Second Edition",
                    "Beta",
                    "Gamma",
                ),
                device.library.observeLibrary(sort = LibrarySort.Title, limit = 50).first().map {
                    it.title
                },
            )
            assertEquals(
                listOf(
                    "Ann",
                    "Bob",
                    "Cid",
                ),
                device.library.observeLibrary(sort = LibrarySort.Author, limit = 50).first().map {
                    it.author
                },
            )

            val byCollection = device.library.observeLibrary(LibraryFilter(collectionId = "c1")).first()
            assertEquals(listOf(delta.id), byCollection.map { it.id })
            assertEquals(2, byCollection.single().editionCount)
            assertEquals(
                setOf(beta.id),
                device.library
                    .observeLibrary(LibraryFilter(collectionId = "c2"))
                    .first()
                    .map { it.id }
                    .toSet(),
            )
            assertEquals(
                listOf(beta.id),
                device.library
                    .observeLibrary(LibraryFilter(type = BookType.Audiobook))
                    .first()
                    .map { it.id },
            )
            assertEquals(
                listOf(gamma.id),
                device.library
                    .observeLibrary(LibraryFilter(type = BookType.Physical))
                    .first()
                    .map { it.id },
            )
            assertEquals(
                listOf(beta.id),
                device.library
                    .observeLibrary(LibraryFilter(status = ReadingStatus.Finished))
                    .first()
                    .map { it.id },
            )
            assertEquals(
                listOf(delta.id),
                device.library
                    .observeLibrary(LibraryFilter(status = ReadingStatus.Reading))
                    .first()
                    .map { it.id },
            )
            assertEquals(
                listOf(alpha.id),
                device.library
                    .observeLibrary(LibraryFilter(downloaded = true))
                    .first()
                    .map { it.id },
            )
            assertEquals(
                setOf(beta.id, delta.id, gamma.id),
                device.library
                    .observeLibrary(LibraryFilter(downloaded = false))
                    .first()
                    .map {
                        it.id
                    }.toSet(),
            )
            assertEquals(
                listOf(delta.id),
                device
                    .library
                    .observeLibrary(
                        LibraryFilter(collectionId = "c1", status = ReadingStatus.Reading, downloaded = false, type = BookType.Ebook),
                    ).first()
                    .map { it.id },
            )
            assertEquals(
                listOf(gamma.id),
                device.library
                    .observeLibrary(limit = 1, offset = 2)
                    .first()
                    .map { it.id },
            )
            assertEquals(3, device.library.observeBookCount().first())

            val desk = device.library.observeHomeDesk().first()
            assertEquals(delta.id, desk.current?.id)
            assertEquals(2, desk.current?.editionCount)
            assertTrue(desk.open.isEmpty())

            val collections = device.library.observeCollections().first()
            assertEquals(listOf("Favorites", "SciFi"), collections.map { it.name })
            assertEquals("c1", collections.first { it.id == "c2" }.parentId)

            val detail = device.library.observeBookDetail(alpha.id).first()!!
            assertEquals("Alpha", detail.book.title)
            assertEquals("Favorites", detail.collections.single().name)
            assertEquals(listOf(delta.id), detail.editions.map { it.id })
            assertEquals(LocalFileState.Done, detail.localFile?.state)
            assertEquals(30.0, detail.book.progressPercent)
            assertEquals(true, detail.book.hasFile)
            assertEquals("c-3-${byteArrayOf(9, 8, 7).contentHashCode().toUInt()}", detail.book.coverVersion)
            assertNull(device.library.observeBookDetail("missing").first())

            device.close()
        }

    @Test
    fun progressSaveQueuesAndUpdatesBookSummary() =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            val book =
                server.addBook(
                    FakeBook(
                        id = "019b6f3e-4444-7000-8000-000000000010",
                        title = "Progress Book",
                    ),
                )
            val device = createTestDevice(server, clock)
            assertIs<page.nostos.shared.sync.SyncResult.Success>(device.engine.syncNow())

            device.progress.save(book.id, "epubcfi(/6/2!/4/2,/1:0)", 42.0, ReadingStatus.Reading)
            val state = device.progress.get(book.id)!!
            assertEquals("epubcfi(/6/2!/4/2,/1:0)", state.locator)
            assertEquals(42.0, state.percent)
            assertEquals(ReadingStatus.Reading, state.readingStatus)
            assertNull(state.remotePosition)
            val summary =
                device.library
                    .observeLibrary(limit = 10)
                    .first()
                    .single()
            assertEquals(42.0, summary.progressPercent)
            assertEquals(ReadingStatus.Reading, summary.readingStatus)
            assertEquals(
                1,
                device.database
                    .outboxDao()
                    .forKind(OutboxKinds.PROGRESS)
                    .size,
            )
            assertEquals(
                42.0,
                device.library
                    .observeHomeDesk()
                    .first()
                    .current
                    ?.progressPercent,
            )

            device.progress.save(book.id, "", 100.0, ReadingStatus.Finished)
            assertEquals(
                ReadingStatus.Finished,
                device.library
                    .observeLibrary(limit = 10)
                    .first()
                    .single()
                    .readingStatus,
            )
            device.close()
        }

    @Test
    fun updateContentRemovesLeftMentionsLinksKnownAddedNamesAndKeepsUnrelatedLinks(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            val book =
                server.addBook(
                    FakeBook(
                        id = "019b6f3e-4444-7000-8000-000000000301",
                        title = "Topic Book",
                        author = "Author",
                    ),
                )
            val device = createTestDevice(server, clock)
            assertIs<page.nostos.shared.sync.SyncResult.Success>(device.engine.syncNow())
            val travel = device.topics.save(TopicDraft(name = "Travel"))
            val truth = device.topics.save(TopicDraft(name = "Truth"))
            val memory = device.topics.save(TopicDraft(name = "Memory"))
            val noteId =
                device.annotations.save(
                    AnnotationDraft(
                        bookId = book.id,
                        selectedText = "A quote",
                        content = "[[travel]] and [[truth]]",
                        cfiRange = "epubcfi(/6/2!/4/2,/1:0,/1:5)",
                    ),
                )
            assertIs<page.nostos.shared.sync.SyncResult.Success>(device.engine.syncNow())
            assertEquals(
                setOf(travel, truth),
                device.annotations
                    .get(noteId)!!
                    .topicIds
                    .toSet(),
            )

            assertTrue(device.annotations.updateContent(noteId, "[[truth]]"))
            assertEquals(listOf(truth), device.annotations.get(noteId)!!.topicIds)
            assertFalse(
                device.annotations
                    .get(noteId)!!
                    .topicIds
                    .contains(travel),
            )

            // A known added name links at once; an unknown name waits for the server.
            assertTrue(device.annotations.updateContent(noteId, "[[truth]] and [[memory]] and [[Nowhere]]"))
            assertEquals(
                setOf(truth, memory),
                device.annotations
                    .get(noteId)!!
                    .topicIds
                    .toSet(),
            )
            assertFalse(
                device.annotations
                    .get(noteId)!!
                    .topicIds
                    .contains("Nowhere"),
            )

            // A link that was never in the text stays after an edit.
            val plainId =
                device.annotations.save(
                    AnnotationDraft(
                        bookId = book.id,
                        selectedText = "Another quote",
                        content = "Plain text",
                        topicIds = listOf(memory),
                    ),
                )
            assertTrue(device.annotations.updateContent(plainId, "Changed text"))
            assertEquals(listOf(memory), device.annotations.get(plainId)!!.topicIds)
            device.close()
        }

    @Test
    fun interruptedDownloadsBecomeFailedAtStartAndFinishedFilesStayDone(): Unit =
        runBlocking {
            val db = newInMemoryDatabase()
            val library = LibraryRepository(db)
            library.saveLocalFile(
                LocalFileInfo(
                    bookId = "book-running",
                    state = LocalFileState.Running,
                    bytes = 5,
                    totalBytes = 10,
                    updatedAtMillis = 1,
                ),
            )
            library.saveLocalFile(
                LocalFileInfo(
                    bookId = "book-done",
                    state = LocalFileState.Done,
                    bytes = 10,
                    totalBytes = 10,
                    updatedAtMillis = 1,
                ),
            )
            assertEquals(1, library.resetInterruptedDownloads(nowMillis = 1234))
            val failed = library.observeLocalFile("book-running").first()!!
            assertEquals(LocalFileState.Failed, failed.state)
            assertEquals(LocalFileFailureReasons.INTERRUPTED, failed.failureReason)
            assertEquals(0L, failed.bytes)
            assertEquals(1234L, failed.updatedAtMillis)
            assertEquals(LocalFileState.Done, library.observeLocalFile("book-done").first()!!.state)
            db.close()
        }

    @Test
    fun librarySummaryMarksOnlyFilesDownloadedOnThisPhone(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            val first =
                server.addBook(
                    FakeBook(
                        id = "019b6f3e-4444-7000-8000-000000000401",
                        title = "First Book",
                        hasFile = true,
                    ),
                )
            val second =
                server.addBook(
                    FakeBook(
                        id = "019b6f3e-4444-7000-8000-000000000402",
                        title = "Second Book",
                        hasFile = true,
                    ),
                )
            val device = createTestDevice(server, clock)
            assertIs<page.nostos.shared.sync.SyncResult.Success>(device.engine.syncNow())
            device.library.saveLocalFile(
                LocalFileInfo(
                    bookId = first.id,
                    state = LocalFileState.Done,
                    bytes = 100,
                    totalBytes = 100,
                    updatedAtMillis = 2,
                ),
            )
            val all =
                device.library
                    .observeLibrary()
                    .first()
                    .associateBy { it.id }
            assertTrue(all.getValue(first.id).downloaded)
            assertFalse(all.getValue(second.id).downloaded)
            assertEquals(
                listOf(first.id),
                device.library
                    .observeLibrary(LibraryFilter(downloaded = true))
                    .first()
                    .map { it.id },
            )
            device.close()
        }
}
