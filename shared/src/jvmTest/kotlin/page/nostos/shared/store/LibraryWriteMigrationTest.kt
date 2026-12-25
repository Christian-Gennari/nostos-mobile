package page.nostos.shared.store

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import page.nostos.shared.support.FakeBook
import page.nostos.shared.support.FakeNostosServer
import page.nostos.shared.support.MutableClock
import page.nostos.shared.support.createTestDevice
import page.nostos.shared.sync.SyncEngine
import page.nostos.shared.sync.SyncResult
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LibraryWriteMigrationTest {
    private val bookId = "019b6f3e-4444-7000-8000-000000000031"

    @Test
    fun migrationFromVersion4AddsColumnsClearsSnapshotCacheAndNextSyncRefills(): Unit =
        runBlocking {
            val directory =
                kotlin.io.path
                    .createTempDirectory("nostos-migrate-v4")
                    .toFile()
            val path = File(directory, "nostos.db").absolutePath
            val v4 = MigrationTestSupport.exportedSchema(4).readText()
            val driver =
                androidx.sqlite.driver.bundled
                    .BundledSQLiteDriver()
            val connection = driver.open(path)
            try {
                val root =
                    (
                        kotlinx.serialization.json.Json
                            .parseToJsonElement(v4) as kotlinx.serialization.json.JsonObject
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
                        "INSERT INTO books (id, workId, type, title, hasFile, rating, favourite, readingStatus, " +
                            "progressPercent, addedAtMillis) VALUES " +
                            "('$bookId', 'work-1', 'ebook', 'Old Title', 0, 0, 0, 'unread', 0, 1)",
                    ).use { it.step() }
                connection
                    .prepare(
                        "INSERT INTO sync_cursors (name, value, updatedAtMillis) VALUES " +
                            "('${SyncEngine.CURSOR_LIBRARY_REVISION}', 'rev-old', 1), " +
                            "('${SyncEngine.CURSOR_COLLECTIONS_ETAG}', '\"ctag\"', 1), " +
                            "('${SyncEngine.CURSOR_TOPICS}', 'keep', 1)",
                    ).use { it.step() }
                connection
                    .prepare(
                        "INSERT INTO library_pages (afterKey, pageLimit, etag, next, bookIdsCsv) " +
                            "VALUES ('', 200, '\"tag\"', NULL, '$bookId')",
                    ).use { it.step() }
                connection
                    .prepare(
                        "INSERT INTO outbox (kind, entityId, generation, queuedAtMillis) " +
                            "VALUES ('${OutboxKinds.PROGRESS}', '$bookId', 1, 1)",
                    ).use { it.step() }
                connection.prepare("PRAGMA user_version = 4").use { it.step() }
            } finally {
                connection.close()
            }

            val migrated = MigrationTestSupport.openWithMigrations(path, NostosDatabase.MIGRATIONS)
            try {
                val book = migrated.bookDao().get(bookId)
                assertNotNull(book)
                assertEquals("Old Title", book.title)
                assertNull(book.pageCount)
                assertNull(book.personalReview)
                assertEquals(0, book.editionRating)
                assertNull(book.publisher)
                assertNull(book.editionSubtitle)
                assertNull(migrated.outboxDao().get(OutboxKinds.PROGRESS, bookId)?.payload)
                assertTrue(
                    migrated
                        .writeFailureDao()
                        .observeAll()
                        .first()
                        .isEmpty(),
                )
                assertNull(migrated.writeFailureDao().get(OutboxKinds.TOPIC, "x"))
                assertNull(migrated.syncCursorDao().get(SyncEngine.CURSOR_LIBRARY_REVISION))
                assertNull(migrated.syncCursorDao().get(SyncEngine.CURSOR_COLLECTIONS_ETAG))
                assertEquals("keep", migrated.syncCursorDao().get(SyncEngine.CURSOR_TOPICS))
                assertTrue(migrated.libraryPageDao().getAll().isEmpty())

                // The next sync refetches the library and fills every new field.
                migrated.writeTransaction { migrated.outboxDao().delete(OutboxKinds.PROGRESS, bookId) }
                val clock = MutableClock()
                val server = FakeNostosServer(clock)
                server.addBook(
                    FakeBook(
                        id = bookId,
                        title = "Old Title",
                        author = "Author",
                        pageCount = 321,
                        personalReview = "Review",
                        editionRating = 3,
                        editionReview = "Edition review",
                        publisher = "Publisher",
                        placeOfPublication = "Place",
                        isbn = "9780143127741",
                        asin = "ASIN",
                        edition = "Second",
                        editor = "Editor",
                        translator = "Translator",
                        categories = "Fiction",
                        firstPublished = "1900",
                        editionDescription = "Edition blurb",
                        editionSubtitle = "Edition subtitle",
                    ),
                )
                val device = createTestDevice(server, clock, database = migrated)
                val result = device.engine.syncNow()
                assertIs<SyncResult.Success>(result)
                val synced = device.library.book(bookId)!!
                assertEquals(321, synced.pageCount)
                assertEquals("Review", synced.personalReview)
                assertEquals(3, synced.editionRating)
                assertEquals("Edition review", synced.editionReview)
                assertEquals("Publisher", synced.publisher)
                assertEquals("Place", synced.placeOfPublication)
                assertEquals("9780143127741", synced.isbn)
                assertEquals("ASIN", synced.asin)
                assertEquals("Second", synced.edition)
                assertEquals("Editor", synced.editor)
                assertEquals("Translator", synced.translator)
                assertEquals("Fiction", synced.categories)
                assertEquals("1900", synced.firstPublished)
                assertEquals("Edition blurb", synced.editionDescription)
                assertEquals("Edition subtitle", synced.editionSubtitle)
                assertEquals("rev-1", device.database.syncCursorDao().get(SyncEngine.CURSOR_LIBRARY_REVISION))
                assertTrue(
                    device.database
                        .libraryPageDao()
                        .getAll()
                        .isNotEmpty(),
                )
                device.close()
            } finally {
                directory.deleteRecursively()
            }
        }
}
