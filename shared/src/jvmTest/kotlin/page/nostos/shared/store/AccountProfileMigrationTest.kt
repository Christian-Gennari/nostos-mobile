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
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class AccountProfileMigrationTest {
    @Test
    fun migrationFromVersion7AddsTheAccountProfileAndKeepsTheAccount(): Unit =
        runBlocking {
            val directory =
                kotlin.io.path
                    .createTempDirectory("nostos-migrate-v7")
                    .toFile()
            val path = File(directory, "nostos.db").absolutePath
            val v7 = MigrationTestSupport.exportedSchema(7).readText()
            val connection = BundledSQLiteDriver().open(path)
            try {
                val root =
                    (Json.parseToJsonElement(v7) as JsonObject)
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
                        "INSERT INTO server_account (id, origin, deviceName, serverVersion, protocol, features, " +
                            "state, clockOffsetMillis, pairedAtMillis, lastSyncAtMillis) VALUES " +
                            "(1, 'https://app.nostos.page', 'Pixel 10', '1.0.0', '1', 'account', " +
                            "'signed_in', 5, 100, 200)",
                    ).use { it.step() }
                connection.prepare("PRAGMA user_version = 7").use { it.step() }
            } finally {
                connection.close()
            }

            val migrated = MigrationTestSupport.openWithMigrations(path, NostosDatabase.MIGRATIONS)
            try {
                val account = assertNotNull(migrated.serverAccountDao().get())
                assertEquals("https://app.nostos.page", account.origin)
                assertEquals("Pixel 10", account.deviceName)
                assertEquals(100L, account.pairedAtMillis)
                assertNull(account.profileName)
                migrated.writeTransaction {
                    migrated.serverAccountDao().setProfile("Ada", "ada@example.com", "Pro")
                }
                assertEquals("Pro", migrated.serverAccountDao().get()?.planName)
            } finally {
                migrated.close()
                directory.deleteRecursively()
            }
        }
}
