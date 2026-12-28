package page.nostos.shared.store

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LookupMigrationTest {
    private val bookId = "019b6f3e-4444-7000-8000-000000000851"

    @Test
    fun migrationFromVersion6AddsReopenPendingAndKeepsProgress(): Unit =
        runBlocking {
            val directory =
                kotlin.io.path
                    .createTempDirectory("nostos-migrate-v6")
                    .toFile()
            val path = File(directory, "nostos.db").absolutePath
            val v6 = MigrationTestSupport.exportedSchema(6).readText()
            val connection = BundledSQLiteDriver().open(path)
            try {
                val root =
                    (Json.parseToJsonElement(v6) as JsonObject)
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
                connection
                    .prepare(
                        "INSERT INTO progress (bookId, locator, percent, readingStatus, updatedAtMillis, " +
                            "positionSeconds, playbackRate) VALUES " +
                            "('$bookId', 'epubcfi(/6/2!/4/2,/1:0)', 42, 'reading', 100, NULL, NULL)",
                    ).use { it.step() }
                connection.prepare("PRAGMA user_version = 6").use { it.step() }
            } finally {
                connection.close()
            }

            val migrated = MigrationTestSupport.openWithMigrations(path, NostosDatabase.MIGRATIONS)
            try {
                val progress = assertNotNull(migrated.progressDao().get(bookId))
                assertEquals("epubcfi(/6/2!/4/2,/1:0)", progress.locator)
                assertEquals(42.0, progress.percent)
                assertEquals("reading", progress.readingStatus)
                assertFalse(progress.reopenPending)
                migrated.writeTransaction {
                    migrated.progressDao().upsert(progress.copy(reopenPending = true))
                }
                assertTrue(migrated.progressDao().get(bookId)!!.reopenPending)
                assertNull(migrated.progressDao().get("missing"))
            } finally {
                migrated.close()
                directory.deleteRecursively()
            }
        }
}
