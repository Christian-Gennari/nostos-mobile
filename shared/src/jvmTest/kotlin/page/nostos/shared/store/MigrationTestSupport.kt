package page.nostos.shared.store

import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File

/**
 * Opens a database file with an explicit migration list, so a version 2
 * migration test only has to add the migration and the exported `2.json`
 * schema next to `1.json`.
 */
object MigrationTestSupport {
    const val DATABASE_NAME = "page.nostos.shared.store.NostosDatabase"

    fun schemaDirectory(): File {
        val candidates =
            listOf(
                File("schemas/$DATABASE_NAME"),
                File("../shared/schemas/$DATABASE_NAME"),
                File("shared/schemas/$DATABASE_NAME"),
            )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("schema directory not found from ${File(".").absolutePath}")
    }

    fun exportedSchema(version: Int): File = File(schemaDirectory(), "$version.json")

    fun exportedSchemaVersion(file: File): Int {
        val root = Json.parseToJsonElement(file.readText()).jsonObject
        return root
            .getValue("database")
            .jsonObject
            .getValue("version")
            .jsonPrimitive.int
    }

    fun openWithMigrations(
        path: String,
        migrations: Array<Migration>,
    ): NostosDatabase =
        Room
            .databaseBuilder<NostosDatabase>(name = path)
            .setDriver(BundledSQLiteDriver())
            .addMigrations(*migrations)
            .build()
}
