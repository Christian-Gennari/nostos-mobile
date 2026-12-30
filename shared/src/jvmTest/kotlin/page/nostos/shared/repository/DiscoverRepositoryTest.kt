package page.nostos.shared.repository

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import page.nostos.shared.protocol.DiscoverBookDto
import page.nostos.shared.protocol.DiscoverCollectionOptionDto
import page.nostos.shared.protocol.DiscoverCopyDto
import page.nostos.shared.protocol.DiscoverNoteDto
import page.nostos.shared.protocol.DiscoverPassageDto
import page.nostos.shared.protocol.DiscoverPickDto
import page.nostos.shared.protocol.DiscoverPreferencesDto
import page.nostos.shared.protocol.DiscoverProgressDto
import page.nostos.shared.protocol.DiscoverSectionDto
import page.nostos.shared.protocol.NostosError
import page.nostos.shared.store.CaptureDatabase
import page.nostos.shared.store.DiscoverOutboxEntity
import page.nostos.shared.store.DiscoverOutboxKinds
import page.nostos.shared.store.configureCaptureDatabase
import page.nostos.shared.store.writeTransaction
import page.nostos.shared.support.FakeNostosServer
import page.nostos.shared.support.FakeResponse
import page.nostos.shared.support.MutableClock
import page.nostos.shared.support.createTestDevice
import page.nostos.shared.sync.CaptureSyncEngine
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DiscoverRepositoryTest {
    private fun captureSchema(version: Int): File =
        listOf(
            File("schemas/page.nostos.shared.store.CaptureDatabase/$version.json"),
            File("../shared/schemas/page.nostos.shared.store.CaptureDatabase/$version.json"),
            File("shared/schemas/page.nostos.shared.store.CaptureDatabase/$version.json"),
        ).first { it.isFile }

    private fun createCaptureSchemaDatabase(
        schemaFile: File,
        path: String,
        version: Int,
        seed: (androidx.sqlite.SQLiteConnection) -> Unit,
    ) {
        val connection = BundledSQLiteDriver().open(path)
        try {
            val root =
                (Json.parseToJsonElement(schemaFile.readText()) as JsonObject)
                    .getValue("database") as JsonObject
            for (element in root.getValue("entities") as JsonArray) {
                val entity = element as JsonObject
                val table = (entity.getValue("tableName") as JsonPrimitive).content
                val createSql =
                    (entity.getValue("createSql") as JsonPrimitive)
                        .content
                        .replace("\${TABLE_NAME}", table)
                connection.prepare(createSql).use { it.step() }
                (entity["indices"] as? JsonArray)?.forEach { index ->
                    val indexObject = index as JsonObject
                    val sql =
                        (indexObject.getValue("createSql") as JsonPrimitive)
                            .content
                            .replace("\${TABLE_NAME}", table)
                    connection.prepare(sql).use { it.step() }
                }
            }
            for (element in root.getValue("setupQueries") as JsonArray) {
                connection.prepare((element as JsonPrimitive).content).use { it.step() }
            }
            seed(connection)
            connection.prepare("PRAGMA user_version = $version").use { it.step() }
        } finally {
            connection.close()
        }
    }

    private fun newCaptureDatabase(): CaptureDatabase =
        Room
            .inMemoryDatabaseBuilder<CaptureDatabase>()
            .configureCaptureDatabase()
            .build()

    private inner class Harness {
        val clock = MutableClock()
        val server = FakeNostosServer(clock)
        val captureDb = newCaptureDatabase()
        val device =
            createTestDevice(
                server = server,
                sharedClock = clock,
                captureSourceFor = { annotationId -> captureDb.captureMetaDao().captureSource(annotationId) },
                pendingBookLocalIds = { captureDb.pendingBookDao().localIdsAwaitingServer().toSet() },
            )
        val repository = DiscoverRepository(captureDb, clock)
        val sync = CaptureSyncEngine(device.database, captureDb, clock, discoverRepository = repository)

        fun close() {
            captureDb.close()
            device.close()
        }
    }

    private val spotlight =
        DiscoverPickDto(
            key = "editorial:room",
            title = "A Room of One's Own",
            author = "Virginia Woolf",
            isbn = "9780141018980",
            lengthLabel = "~4h · 172 pages",
            formatLabel = "Ebook",
            mediaKind = "ebook",
            sourceLabel = "Editorial shelf",
            why = "A sharp essay on what a woman needs to write.",
            signal = "Beside The Rings of Saturn on your shelf",
            recommendedBy = "Nostos editors",
            isInstantDownload = true,
            coverUrl = "/mobile/v1/books/book-1/cover",
        )

    private val tablePick =
        DiscoverPickDto(
            key = "editorial:table",
            title = "The Table Pick",
            author = "An Author",
            why = "Because you kept a note about attention.",
            signal = "While you read Middlemarch",
            formatLabel = "Ebook",
            sourceLabel = "Editorial shelf",
        )

    private fun seedDiscover(server: FakeNostosServer) {
        server.discoverSpotlight = spotlight
        server.discoverTable = listOf(tablePick)
        server.discoverCollections =
            listOf(DiscoverCollectionOptionDto(id = "collection-1", name = "Classics", bookCount = 9))
        server.discoverPreferences =
            DiscoverPreferencesDto(
                useLibrary = true,
                useNotes = true,
                includeShelves = true,
                instantOnly = false,
                includeAudio = false,
                excludedCollectionIds = listOf("collection-1"),
                dismissedCount = 1,
            )
        server.discoverLibraryBookCount = 24
    }

    @Test
    fun refreshCachesSnapshotAndPreferencesAndKeepsThemOffline(): Unit =
        runBlocking {
            val harness = Harness()
            try {
                seedDiscover(harness.server)
                val snapshot = harness.repository.refresh(harness.device.api, 2)
                assertEquals(2, snapshot.seed)
                assertEquals("A Room of One's Own", snapshot.spotlight?.title)
                assertEquals("/mobile/v1/books/book-1/cover", snapshot.spotlight?.coverUrl)
                assertEquals(
                    1,
                    snapshot.sections
                        .single()
                        .picks.size,
                )
                assertEquals("Classics", snapshot.collections.single().name)

                val cached = assertNotNull(harness.repository.observeSnapshot().first())
                assertEquals("A Room of One's Own", cached.spotlight?.title)
                assertEquals(harness.clock.nowMillis(), cached.fetchedAtMillis)

                val preferences = assertNotNull(harness.repository.observePreferences().first())
                assertEquals(false, preferences.includeAudio)
                assertEquals(listOf("collection-1"), preferences.excludedCollectionIds)
                assertEquals(1, preferences.dismissedCount)

                val request = harness.server.requestLog.last()
                assertEquals("GET", request.method)
                assertEquals("/mobile/v1/discover", request.path)
                assertEquals("2", request.query["seed"])

                harness.server.forcedError = { FakeResponse(503) }
                assertFailsWith<NostosError.ServerError> {
                    harness.repository.refresh(harness.device.api, 0)
                }
                assertNotNull(harness.repository.observeSnapshot().first())
            } finally {
                harness.close()
            }
        }

    @Test
    fun pendingPreferencesWinOverServerPreferencesUntilPushed(): Unit =
        runBlocking {
            val harness = Harness()
            try {
                seedDiscover(harness.server)
                harness.repository.updatePreferences(
                    DiscoverPreferencesPatch(useNotes = false, excludedCollectionIds = listOf("c-local")),
                )
                val snapshot = harness.repository.refresh(harness.device.api, 0)
                assertEquals(true, snapshot.preferences.useNotes)
                val local = assertNotNull(harness.repository.observePreferences().first())
                assertFalse(local.useNotes)
                assertEquals(listOf("c-local"), local.excludedCollectionIds)
                val cached = assertNotNull(harness.repository.observeSnapshot().first())
                assertEquals(true, cached.preferences.useNotes)
                assertTrue(cached.sections.isNotEmpty())
            } finally {
                harness.close()
            }
        }

    @Test
    fun preferenceEditsMergeIntoOneOutboxRowAndSync(): Unit =
        runBlocking {
            val harness = Harness()
            try {
                seedDiscover(harness.server)
                harness.repository.updatePreferences(DiscoverPreferencesPatch(useNotes = false))
                harness.repository.updatePreferences(DiscoverPreferencesPatch(instantOnly = true))
                harness.repository.updatePreferences(
                    DiscoverPreferencesPatch(includeAudio = true, excludedCollectionIds = listOf("c-1")),
                )
                val local = assertNotNull(harness.repository.observePreferences().first())
                assertFalse(local.useNotes)
                assertTrue(local.instantOnly)
                assertTrue(local.includeAudio)
                assertEquals(listOf("c-1"), local.excludedCollectionIds)
                assertEquals(1, harness.repository.observePendingCount().first())
                val pending =
                    assertNotNull(
                        harness.captureDb.discoverOutboxDao().get(
                            DiscoverOutboxKinds.PREFERENCES,
                            DiscoverOutboxKinds.PREFERENCES_ENTITY_ID,
                        ),
                    )
                assertEquals(3L, pending.generation)
                assertTrue(pending.payload.orEmpty().contains("\"use_notes\":false"))
                assertTrue(pending.payload.orEmpty().contains("\"instant_only\":true"))

                assertEquals(1, harness.repository.pushPending(harness.device.api))
                assertTrue(harness.server.discoverPreferences.instantOnly)
                assertEquals(listOf("c-1"), harness.server.discoverPreferences.excludedCollectionIds)
                assertEquals(0, harness.repository.observePendingCount().first())
                val request = harness.server.requestLog.single()
                assertEquals("PUT", request.method)
                assertEquals("/mobile/v1/discover/preferences", request.path)
                val body = request.body.decodeToString()
                assertTrue(body.contains("\"use_notes\":false"))
                assertTrue(body.contains("\"instant_only\":true"))
                assertTrue(body.contains("\"excluded_collection_ids\":[\"c-1\"]"))
            } finally {
                harness.close()
            }
        }

    @Test
    fun dismissRemovesPickFromCacheAndQueuesTheKey(): Unit =
        runBlocking {
            val harness = Harness()
            try {
                seedDiscover(harness.server)
                harness.repository.refresh(harness.device.api, 0)
                val before = assertNotNull(harness.repository.observeSnapshot().first())
                assertNotNull(before.spotlight)
                assertEquals(
                    1,
                    before.sections
                        .single()
                        .picks.size,
                )
                harness.repository.dismiss(spotlight.key)

                val after = assertNotNull(harness.repository.observeSnapshot().first())
                assertNull(after.spotlight)
                assertEquals(
                    1,
                    after.sections
                        .single()
                        .picks.size,
                )
                assertEquals(setOf(spotlight.key), harness.repository.observePendingDismissKeys().first())
                val preferences = assertNotNull(harness.repository.observePreferences().first())
                assertEquals(2, preferences.dismissedCount)
                assertEquals(1, harness.repository.observePendingCount().first())

                assertEquals(1, harness.repository.pushPending(harness.device.api))
                assertEquals(listOf(spotlight.key), harness.server.discoverDismissedKeys)
                assertTrue(
                    harness.repository
                        .observePendingDismissKeys()
                        .first()
                        .isEmpty(),
                )
                val stillGone = assertNotNull(harness.repository.observeSnapshot().first())
                assertNull(stillGone.spotlight)
                assertEquals(
                    1,
                    stillGone.sections
                        .single()
                        .picks.size,
                )

                val request = harness.server.requestLog.last()
                assertEquals("POST", request.method)
                assertEquals("/mobile/v1/discover/dismiss", request.path)
                assertEquals("""{"key":"editorial:room"}""", request.body.decodeToString())
            } finally {
                harness.close()
            }
        }

    @Test
    fun dismissBeforePreferencesRowExistsInitializesDismissedCount(): Unit =
        runBlocking {
            val harness = Harness()
            try {
                assertNull(harness.repository.observePreferences().first())
                harness.repository.dismiss(spotlight.key)

                val preferences = assertNotNull(harness.repository.observePreferences().first())
                assertEquals(1, preferences.dismissedCount)
                assertEquals(setOf(spotlight.key), harness.repository.observePendingDismissKeys().first())
            } finally {
                harness.close()
            }
        }

    @Test
    fun anOlderServerKeepsItsListAndReason(): Unit =
        runBlocking {
            val harness = Harness()
            try {
                seedDiscover(harness.server)
                val snapshot = harness.repository.refresh(harness.device.api, 0)
                val pick =
                    snapshot.sections
                        .single()
                        .picks
                        .single()
                assertEquals("While you read Middlemarch", pick.why)
                assertEquals("Because you kept a note about attention.", pick.description)
                assertFalse(snapshot.stillReading)
            } finally {
                harness.close()
            }
        }

    @Test
    fun sectionsProgressAndDismissalsFollowTheServer(): Unit =
        runBlocking {
            val harness = Harness()
            try {
                val cited =
                    DiscoverPickDto(
                        key = "book:mackie|ethics",
                        title = "Ethics",
                        author = "J. L. Mackie",
                        why = "Cited in 4 of your books.",
                    )
                val lead =
                    cited.copy(
                        key = "book:parfit|reasons and persons",
                        quote = "Parfit changed the question.",
                        quoteFrom = "After Virtue",
                    )
                harness.server.discoverSpotlight = lead
                harness.server.discoverSections =
                    listOf(DiscoverSectionDto(id = "cited", title = "Your books point to these", picks = listOf(cited)))
                harness.server.discoverProgress = DiscoverProgressDto(booksRead = 3, booksTotal = 9, detailsPending = true)

                val snapshot = harness.repository.refresh(harness.device.api, 0)
                assertTrue(snapshot.stillReading)
                assertTrue(snapshot.detailsPending)
                assertEquals("After Virtue", snapshot.spotlight?.quoteFrom)
                assertEquals(
                    "Cited in 4 of your books.",
                    snapshot.sections
                        .single()
                        .picks
                        .single()
                        .why,
                )

                harness.repository.dismiss(cited.key)
                assertTrue(assertNotNull(harness.repository.observeSnapshot().first()).sections.isEmpty())
                harness.repository.pushPending(harness.device.api)
                assertEquals(listOf(cited.key), harness.server.discoverDismissedKeys)

                harness.repository.restore(cited.key)
                assertTrue(
                    harness.repository
                        .observePendingDismissKeys()
                        .first()
                        .isEmpty(),
                )
                assertEquals(1, harness.repository.pushPending(harness.device.api))
                assertTrue(harness.server.discoverDismissedKeys.isEmpty())
                assertEquals(
                    1,
                    harness.repository
                        .refresh(harness.device.api, 0)
                        .sections.size,
                )
            } finally {
                harness.close()
            }
        }

    @Test
    fun aSuggestedBookStaysOnThePhoneOnceOpened(): Unit =
        runBlocking {
            val harness = Harness()
            try {
                harness.server.discoverBooks["Emma"] =
                    DiscoverBookDto(
                        book = DiscoverPickDto(key = "book:austen|emma", title = "Emma", author = "Jane Austen"),
                        description = "A young woman arranges other people's lives.",
                        descriptionUrl = "https://en.wikipedia.org/wiki/Emma_(novel)",
                        notes =
                            listOf(
                                DiscoverNoteDto(noteId = "n1", bookId = "b1", bookTitle = "Persuasion", kind = "highlight", text = "Emma"),
                            ),
                        passages =
                            listOf(
                                DiscoverPassageDto(bookId = "b1", bookTitle = "Sources", text = "Emma learns to see.", location = "p. 4"),
                                DiscoverPassageDto(bookId = "b2", bookTitle = "Notes", text = "Austen, Emma.", isReference = true),
                            ),
                    )
                assertNull(harness.repository.observeBook("Emma", "Jane Austen").first())
                assertEquals(
                    DiscoverBookFetch.Saved,
                    harness.repository.refreshBook(harness.device.api, "Emma", "Jane Austen"),
                )
                harness.server.forcedError = { FakeResponse(404) }
                assertEquals(
                    DiscoverBookFetch.NotOnServer,
                    harness.repository.refreshBook(harness.device.api, "Emma", "Jane Austen"),
                )
                harness.server.forcedError = { FakeResponse(503) }

                val book = assertNotNull(harness.repository.observeBook("Emma", "Jane Austen").first())
                assertEquals("A young woman arranges other people's lives.", book.description)
                assertTrue(book.notes.single().isHighlight)
                assertEquals("p. 4", book.passages.single().location)
                assertEquals("Notes", book.citedIn.single().bookTitle)
            } finally {
                harness.close()
            }
        }

    @Test
    fun freeCopiesAreFoundAndImported(): Unit =
        runBlocking {
            val harness = Harness()
            try {
                harness.server.discoverCopies =
                    listOf(DiscoverCopyDto(providerId = "librivox", providerName = "LibriVox", externalId = "42", mediaKind = "Audiobook"))
                val copy = harness.repository.copies(harness.device.api, "Emma", "Jane Austen").single()
                assertTrue(copy.isAudiobook)
                harness.device.api.importDiscoverCopy(copy.providerId, copy.externalId)
                assertEquals(
                    "42",
                    harness.server.discoverImports
                        .single()
                        .externalId,
                )
            } finally {
                harness.close()
            }
        }

    @Test
    fun resetClearsOptimisticEditsAndQueuesResetFirst(): Unit =
        runBlocking {
            val harness = Harness()
            try {
                seedDiscover(harness.server)
                harness.repository.updatePreferences(DiscoverPreferencesPatch(useLibrary = false))
                harness.repository.dismiss(tablePick.key)
                harness.repository.reset()

                val resetPrefs = assertNotNull(harness.repository.observePreferences().first())
                assertEquals(DiscoverPreferences.Default, resetPrefs)
                assertTrue(
                    harness.repository
                        .observePendingDismissKeys()
                        .first()
                        .isEmpty(),
                )
                assertEquals(1, harness.repository.observePendingCount().first())
                assertNotNull(
                    harness.captureDb.discoverOutboxDao().get(
                        DiscoverOutboxKinds.RESET,
                        DiscoverOutboxKinds.RESET_ENTITY_ID,
                    ),
                )

                // Local edits after a reset queue behind it and apply in order.
                harness.repository.updatePreferences(DiscoverPreferencesPatch(useNotes = false))
                harness.repository.dismiss("fresh-key")
                assertEquals(3, harness.repository.observePendingCount().first())
                assertEquals(3, harness.repository.pushPending(harness.device.api))
                val paths = harness.server.requestLog.map { "${it.method} ${it.path}" }
                assertEquals(
                    listOf(
                        "POST /mobile/v1/discover/reset",
                        "PUT /mobile/v1/discover/preferences",
                        "POST /mobile/v1/discover/dismiss",
                    ),
                    paths,
                )
                assertFalse(harness.server.discoverPreferences.useNotes)
                assertEquals(listOf("fresh-key"), harness.server.discoverDismissedKeys)
                val local = assertNotNull(harness.repository.observePreferences().first())
                assertFalse(local.useNotes)
                assertTrue(local.useLibrary)
                assertEquals(0, harness.repository.observePendingCount().first())
            } finally {
                harness.close()
            }
        }

    @Test
    fun pushPendingDropsMissingRoutesAndKeepsRowsOnRetryableFailure(): Unit =
        runBlocking {
            val harness = Harness()
            try {
                harness.repository.updatePreferences(DiscoverPreferencesPatch(instantOnly = true))
                harness.repository.dismiss("key-a")
                harness.server.forcedError = { request ->
                    when (request.path) {
                        "/mobile/v1/discover/preferences" -> FakeResponse(404)
                        "/mobile/v1/discover/dismiss" -> FakeResponse(405)
                        else -> null
                    }
                }
                assertEquals(2, harness.repository.pushPending(harness.device.api))
                assertEquals(0, harness.repository.observePendingCount().first())

                harness.server.forcedError = null
                harness.repository.reset()
                harness.server.forcedError = { request ->
                    if (request.path == "/mobile/v1/discover/reset") FakeResponse(405) else null
                }
                assertEquals(1, harness.repository.pushPending(harness.device.api))
                assertEquals(0, harness.repository.observePendingCount().first())

                harness.server.forcedError = null
                harness.repository.updatePreferences(DiscoverPreferencesPatch(includeAudio = true))
                harness.server.forcedError = { request ->
                    if (request.path == "/mobile/v1/discover/preferences") {
                        FakeResponse(503)
                    } else {
                        null
                    }
                }
                assertIs<NostosError.ServerError>(
                    assertFailsWith<NostosError> { harness.repository.pushPending(harness.device.api) },
                )
                assertEquals(1, harness.repository.observePendingCount().first())
                assertNotNull(
                    harness.captureDb.discoverOutboxDao().get(
                        DiscoverOutboxKinds.PREFERENCES,
                        DiscoverOutboxKinds.PREFERENCES_ENTITY_ID,
                    ),
                )
            } finally {
                harness.close()
            }
        }

    @Test
    fun captureSyncEngineFlushesDiscoverWrites(): Unit =
        runBlocking {
            val harness = Harness()
            try {
                seedDiscover(harness.server)
                harness.repository.updatePreferences(DiscoverPreferencesPatch(includeAudio = false))
                harness.repository.dismiss("key-a")
                val outcome = harness.sync.syncAll(harness.device.api)
                assertNull(outcome.error)
                assertTrue(outcome.syncedDiscover)
                assertEquals(0, harness.repository.observePendingCount().first())
                assertFalse(harness.server.discoverPreferences.includeAudio)
                assertEquals(listOf("key-a"), harness.server.discoverDismissedKeys)
            } finally {
                harness.close()
            }
        }

    @Test
    fun captureMigrationsFromVersion4KeepReadingListRowsAndAddDiscoverTables(): Unit =
        runBlocking {
            val directory =
                kotlin.io.path
                    .createTempDirectory("nostos-capture-migrate-v4")
                    .toFile()
            val path = File(directory, "nostos-capture.db").absolutePath
            createCaptureSchemaDatabase(captureSchema(4), path, 4) { connection ->
                connection
                    .prepare(
                        "INSERT INTO reading_list_items " +
                            "(id, serverId, title, author, isbn, notes, recommendedBy, publishedDate, " +
                            "bookId, linkedBookId, coverUrl, coverVersion, nextPosition, createdAtMillis, " +
                            "updatedAtMillis, deletedAtMillis, suggestedBooksJson) " +
                            "VALUES ('local-1', 'server-1', 'Old Wish', 'Ada Author', '9780143127741', " +
                            "'Read at the lake', 'Marta', '2024', 'book-1', 'book-2', '/c.jpg', 'c-1', 0, " +
                            "10, 20, NULL, '[{\"id\":\"book-2\"}]')",
                    ).use { it.step() }
                connection
                    .prepare(
                        "INSERT INTO reading_list_outbox (kind, entityId, generation, queuedAtMillis, payload) " +
                            "VALUES ('ITEM', 'local-1', 4, 20, NULL)",
                    ).use { it.step() }
            }
            val migrated =
                Room
                    .databaseBuilder<CaptureDatabase>(name = path)
                    .setDriver(BundledSQLiteDriver())
                    .addMigrations(*CaptureDatabase.MIGRATIONS)
                    .build()
            try {
                assertEquals(6, CaptureDatabase.VERSION)
                val item = assertNotNull(migrated.readingListDao().get("local-1"))
                assertEquals("Old Wish", item.title)
                assertEquals("Ada Author", item.author)
                assertEquals("9780143127741", item.isbn)
                assertEquals("Read at the lake", item.notes)
                assertEquals("Marta", item.recommendedBy)
                assertEquals("2024", item.publishedDate)
                assertEquals("book-1", item.bookId)
                assertEquals("book-2", item.linkedBookId)
                assertEquals("/c.jpg", item.coverUrl)
                assertEquals("c-1", item.coverVersion)
                assertEquals(0, item.nextPosition)
                assertEquals("[{\"id\":\"book-2\"}]", item.suggestedBooksJson)
                val outbox =
                    assertNotNull(
                        migrated.readingListOutboxDao().get("ITEM", "local-1"),
                    )
                assertEquals(4L, outbox.generation)

                migrated.writeTransaction {
                    migrated.discoverPreferencesDao().upsert(
                        page.nostos.shared.store.DiscoverPreferencesEntity(
                            useLibrary = true,
                            useNotes = false,
                            includeShelves = true,
                            instantOnly = false,
                            includeAudio = true,
                            excludedCollectionIdsJson = "[]",
                            dismissedCount = 1,
                            updatedAtMillis = 30,
                        ),
                    )
                    migrated.discoverSnapshotDao().upsert(
                        page.nostos.shared.store.DiscoverSnapshotEntity(
                            mood = "all",
                            seed = 0,
                            payloadJson = """{"mood":"all"}""",
                            fetchedAtMillis = 40,
                        ),
                    )
                    migrated.discoverOutboxDao().upsert(
                        DiscoverOutboxEntity(
                            kind = DiscoverOutboxKinds.DISMISS,
                            entityId = "key-1",
                            payload = null,
                            generation = 1,
                            queuedAtMillis = 50,
                        ),
                    )
                }
                assertEquals("[]", migrated.discoverPreferencesDao().get()?.excludedCollectionIdsJson)
                assertEquals("all", migrated.discoverSnapshotDao().get("all")?.mood)
                assertEquals(1, migrated.discoverOutboxDao().count())
                assertNull(migrated.discoverBookDao().observe("nobody|nothing").first())
            } finally {
                migrated.close()
                directory.deleteRecursively()
            }
        }
}
