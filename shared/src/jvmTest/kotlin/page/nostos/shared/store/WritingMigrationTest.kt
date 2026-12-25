package page.nostos.shared.store

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import page.nostos.shared.repository.LibraryWriteKind
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WritingMigrationTest {
    private fun createSchemaDatabase(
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

    private fun captureSchema(version: Int): File =
        listOf(
            File("schemas/page.nostos.shared.store.CaptureDatabase/$version.json"),
            File("../shared/schemas/page.nostos.shared.store.CaptureDatabase/$version.json"),
            File("shared/schemas/page.nostos.shared.store.CaptureDatabase/$version.json"),
        ).first { it.isFile }

    @Test
    fun migrationFromVersion5AddsWritingTablesAndKeepsOldData(): Unit =
        runBlocking {
            val directory =
                kotlin.io.path
                    .createTempDirectory("nostos-migrate-v5")
                    .toFile()
            val path = File(directory, "nostos.db").absolutePath
            createSchemaDatabase(MigrationTestSupport.exportedSchema(5), path, 5) { connection ->
                connection
                    .prepare(
                        "INSERT INTO sync_cursors (name, value, updatedAtMillis) VALUES ('topics', 'keep', 1)",
                    ).use { it.step() }
            }
            val migrated = MigrationTestSupport.openWithMigrations(path, NostosDatabase.MIGRATIONS)
            try {
                assertEquals("keep", migrated.syncCursorDao().get("topics"))
                assertNull(migrated.writingDao().get("missing"))
                assertTrue(migrated.writingNoteDao().forWriting("missing").isEmpty())
                migrated.writeTransaction {
                    migrated.writingDao().upsert(
                        WritingEntity(
                            id = "w1",
                            name = "Draft",
                            type = WritingTypeWire.DOCUMENT,
                            updatedAt = "2026-12-25T10:00:00Z",
                            updatedAtMillis = 1_790_000_000_000L,
                            content = "<p>Hello</p>",
                            contentUpdatedAt = "2026-12-25T10:00:00Z",
                        ),
                    )
                    migrated.writingNoteDao().upsert(
                        WritingNoteEntity(
                            writingId = "w1",
                            noteId = "n1",
                            bookId = "b1",
                            bookTitle = "Phaedrus",
                            content = "A note",
                            createdAtMillis = 10,
                            addedAtMillis = 20,
                        ),
                    )
                }
                val row = assertNotNull(migrated.writingDao().get("w1"))
                assertEquals("<p>Hello</p>", row.content)
                val note = assertNotNull(migrated.writingNoteDao().get("w1", "n1"))
                assertEquals("A note", note.content)
                assertEquals("Phaedrus", note.bookTitle)
            } finally {
                migrated.close()
                directory.deleteRecursively()
            }
        }

    @Test
    fun captureMigrationFromVersion3AddsWritingOutboxAndFailureTables(): Unit =
        runBlocking {
            val directory =
                kotlin.io.path
                    .createTempDirectory("nostos-capture-migrate-v3")
                    .toFile()
            val path = File(directory, "nostos-capture.db").absolutePath
            createSchemaDatabase(captureSchema(3), path, 3) { connection ->
                connection
                    .prepare(
                        "INSERT INTO reading_list_items (id, serverId, title, nextPosition, createdAtMillis, updatedAtMillis) " +
                            "VALUES ('local-1', 'server-1', 'Old Wish', NULL, 10, 20)",
                    ).use { it.step() }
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
                migrated.writeTransaction {
                    migrated.writingOutboxDao().upsert(
                        WritingOutboxEntity(
                            kind = WritingOutboxKinds.ATTACH,
                            entityId = "w1/n1",
                            writingId = "w1",
                            noteId = "n1",
                            generation = 1,
                            queuedAtMillis = 10,
                        ),
                    )
                    migrated.writingFailureDao().upsert(
                        WritingFailureEntity(
                            kind = LibraryWriteKind.Writing.wire,
                            entityId = "w1",
                            writingId = "w1",
                            status = 404,
                            message = "writing not found",
                            failedAtMillis = 20,
                        ),
                    )
                }
                assertEquals(1, migrated.writingOutboxDao().all().size)
                assertEquals(
                    1,
                    migrated
                        .writingFailureDao()
                        .observeAll()
                        .first()
                        .size,
                )
                assertEquals(
                    1,
                    migrated
                        .writingFailureDao()
                        .observeForWriting("w1")
                        .first()
                        .size,
                )
            } finally {
                migrated.close()
                directory.deleteRecursively()
            }
        }
}
