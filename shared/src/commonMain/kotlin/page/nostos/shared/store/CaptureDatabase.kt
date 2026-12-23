package page.nostos.shared.store

import androidx.room.ConstructedBy
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor
import androidx.room.useWriterConnection
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.driver.bundled.BundledSQLiteDriver

/**
 * The separate database for phone capture and the To read list. It stays
 * independent of [NostosDatabase] so the capture features can add tables and
 * queues without touching the library and note schema version.
 */
@Database(
    entities = [
        ReadingListItemEntity::class,
        ReadingListOutboxEntity::class,
        PendingBookUploadEntity::class,
        CaptureAnnotationMetaEntity::class,
        CaptureStateEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
@ConstructedBy(CaptureDatabaseConstructor::class)
abstract class CaptureDatabase : RoomDatabase() {
    internal abstract fun readingListDao(): ReadingListDao

    internal abstract fun readingListOutboxDao(): ReadingListOutboxDao

    internal abstract fun pendingBookDao(): PendingBookDao

    internal abstract fun captureMetaDao(): CaptureMetaDao

    internal abstract fun captureStateDao(): CaptureStateDao

    companion object {
        const val VERSION: Int = 1
        const val DATABASE_NAME: String = "nostos-capture.db"
    }
}

/** The Room-generated constructor linked to [CaptureDatabase]. */
@Suppress("KotlinNoActualForExpect")
expect object CaptureDatabaseConstructor : RoomDatabaseConstructor<CaptureDatabase> {
    override fun initialize(): CaptureDatabase
}

internal fun RoomDatabase.Builder<CaptureDatabase>.configureCaptureDatabase(
    driver: SQLiteDriver = BundledSQLiteDriver(),
): RoomDatabase.Builder<CaptureDatabase> = setDriver(driver)

/** Runs [block] in one immediate write transaction; a failure rolls everything back. */
internal suspend fun <T> CaptureDatabase.writeTransaction(block: suspend () -> T): T =
    useWriterConnection { transactor ->
        transactor.withTransaction(androidx.room.Transactor.SQLiteTransactionType.IMMEDIATE) {
            block()
        }
    }
