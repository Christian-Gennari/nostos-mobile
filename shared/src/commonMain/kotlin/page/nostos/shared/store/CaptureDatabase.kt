package page.nostos.shared.store

import androidx.room.ConstructedBy
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor
import androidx.room.migration.Migration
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
        ReadingListDismissedSuggestionEntity::class,
        ReadingListFailureEntity::class,
        PendingBookUploadEntity::class,
        CaptureAnnotationMetaEntity::class,
        CaptureStateEntity::class,
        WritingOutboxEntity::class,
        WritingFailureEntity::class,
        DiscoverSnapshotEntity::class,
        DiscoverBookEntity::class,
        DiscoverPreferencesEntity::class,
        DiscoverOutboxEntity::class,
    ],
    version = 7,
    exportSchema = true,
)
@ConstructedBy(CaptureDatabaseConstructor::class)
abstract class CaptureDatabase : RoomDatabase() {
    internal abstract fun readingListDao(): ReadingListDao

    internal abstract fun readingListOutboxDao(): ReadingListOutboxDao

    internal abstract fun readingListDismissedSuggestionDao(): ReadingListDismissedSuggestionDao

    internal abstract fun readingListFailureDao(): ReadingListFailureDao

    internal abstract fun pendingBookDao(): PendingBookDao

    internal abstract fun captureMetaDao(): CaptureMetaDao

    internal abstract fun captureStateDao(): CaptureStateDao

    internal abstract fun writingOutboxDao(): WritingOutboxDao

    internal abstract fun writingFailureDao(): WritingFailureDao

    internal abstract fun discoverSnapshotDao(): DiscoverSnapshotDao

    internal abstract fun discoverBookDao(): DiscoverBookDao

    internal abstract fun discoverPreferencesDao(): DiscoverPreferencesDao

    internal abstract fun discoverOutboxDao(): DiscoverOutboxDao

    companion object {
        const val VERSION: Int = 7
        const val DATABASE_NAME: String = "nostos-capture.db"

        /** Adds stored reading-list suggestions, local dismissals and write refusals. */
        val MIGRATION_1_2: Migration =
            object : Migration(1, 2) {
                override fun migrate(connection: androidx.sqlite.SQLiteConnection) {
                    val statements =
                        listOf(
                            "ALTER TABLE `reading_list_items` ADD COLUMN `suggestedBooksJson` TEXT",
                            "ALTER TABLE `reading_list_outbox` ADD COLUMN `payload` TEXT",
                            "CREATE TABLE IF NOT EXISTS `reading_list_dismissed_suggestions` (" +
                                "`entryId` TEXT NOT NULL, `bookId` TEXT NOT NULL, " +
                                "`dismissedAtMillis` INTEGER NOT NULL, PRIMARY KEY(`entryId`, `bookId`))",
                            "CREATE INDEX IF NOT EXISTS `index_reading_list_dismissed_suggestions_entryId` " +
                                "ON `reading_list_dismissed_suggestions` (`entryId`)",
                            "CREATE TABLE IF NOT EXISTS `reading_list_failures` (" +
                                "`kind` TEXT NOT NULL, `entityId` TEXT NOT NULL, " +
                                "`status` INTEGER NOT NULL, `message` TEXT, " +
                                "`failedAtMillis` INTEGER NOT NULL, PRIMARY KEY(`kind`, `entityId`))",
                            "CREATE INDEX IF NOT EXISTS `index_reading_list_failures_entityId` " +
                                "ON `reading_list_failures` (`entityId`)",
                        )
                    for (sql in statements) {
                        connection.prepare(sql).use { statement -> statement.step() }
                    }
                }
            }

        /** Adds the replace flag for resumable uploads that replace a book file. */
        val MIGRATION_2_3: Migration =
            object : Migration(2, 3) {
                override fun migrate(connection: androidx.sqlite.SQLiteConnection) {
                    connection
                        .prepare(
                            "ALTER TABLE `pending_book_uploads` ADD COLUMN `replaceExisting` INTEGER NOT NULL DEFAULT 0",
                        ).use { statement -> statement.step() }
                }
            }

        /** Adds the queued document create, attach and detach writes and their refusals. */
        val MIGRATION_3_4: Migration =
            object : Migration(3, 4) {
                override fun migrate(connection: androidx.sqlite.SQLiteConnection) {
                    val statements =
                        listOf(
                            "CREATE TABLE IF NOT EXISTS `writing_outbox` (" +
                                "`kind` TEXT NOT NULL, `entityId` TEXT NOT NULL, `writingId` TEXT NOT NULL, " +
                                "`noteId` TEXT, `name` TEXT, `generation` INTEGER NOT NULL, " +
                                "`queuedAtMillis` INTEGER NOT NULL, PRIMARY KEY(`kind`, `entityId`))",
                            "CREATE INDEX IF NOT EXISTS `index_writing_outbox_writingId` " +
                                "ON `writing_outbox` (`writingId`)",
                            "CREATE INDEX IF NOT EXISTS `index_writing_outbox_kind` ON `writing_outbox` (`kind`)",
                            "CREATE TABLE IF NOT EXISTS `writing_failures` (" +
                                "`kind` TEXT NOT NULL, `entityId` TEXT NOT NULL, `writingId` TEXT NOT NULL, " +
                                "`noteId` TEXT, `status` INTEGER NOT NULL, `message` TEXT, " +
                                "`failedAtMillis` INTEGER NOT NULL, PRIMARY KEY(`kind`, `entityId`))",
                            "CREATE INDEX IF NOT EXISTS `index_writing_failures_writingId` " +
                                "ON `writing_failures` (`writingId`)",
                            "CREATE INDEX IF NOT EXISTS `index_writing_failures_failedAtMillis` " +
                                "ON `writing_failures` (`failedAtMillis`)",
                        )
                    for (sql in statements) {
                        connection.prepare(sql).use { statement -> statement.step() }
                    }
                }
            }

        /** Adds the cached Discover snapshots, tuning preferences and outbox. */
        val MIGRATION_4_5: Migration =
            object : Migration(4, 5) {
                override fun migrate(connection: androidx.sqlite.SQLiteConnection) {
                    val statements =
                        listOf(
                            "CREATE TABLE IF NOT EXISTS `discover_snapshots` (" +
                                "`mood` TEXT NOT NULL, `seed` INTEGER NOT NULL, " +
                                "`payloadJson` TEXT NOT NULL, `fetchedAtMillis` INTEGER NOT NULL, " +
                                "PRIMARY KEY(`mood`))",
                            "CREATE TABLE IF NOT EXISTS `discover_preferences` (" +
                                "`id` INTEGER NOT NULL, `useLibrary` INTEGER NOT NULL, " +
                                "`useNotes` INTEGER NOT NULL, `includeShelves` INTEGER NOT NULL, " +
                                "`instantOnly` INTEGER NOT NULL, `includeAudio` INTEGER NOT NULL, " +
                                "`excludedCollectionIdsJson` TEXT NOT NULL, " +
                                "`dismissedCount` INTEGER NOT NULL, `updatedAtMillis` INTEGER NOT NULL, " +
                                "PRIMARY KEY(`id`))",
                            "CREATE TABLE IF NOT EXISTS `discover_outbox` (" +
                                "`kind` TEXT NOT NULL, `entityId` TEXT NOT NULL, `payload` TEXT, " +
                                "`generation` INTEGER NOT NULL, `queuedAtMillis` INTEGER NOT NULL, " +
                                "PRIMARY KEY(`kind`, `entityId`))",
                        )
                    for (sql in statements) {
                        connection.prepare(sql).use { statement -> statement.step() }
                    }
                }
            }

        /** Adds the cached pages of suggested books. */
        val MIGRATION_5_6: Migration =
            object : Migration(5, 6) {
                override fun migrate(connection: androidx.sqlite.SQLiteConnection) {
                    connection
                        .prepare(
                            "CREATE TABLE IF NOT EXISTS `discover_books` (" +
                                "`address` TEXT NOT NULL, `payloadJson` TEXT NOT NULL, " +
                                "`fetchedAtMillis` INTEGER NOT NULL, PRIMARY KEY(`address`))",
                        ).use { statement -> statement.step() }
                }
            }

        /** Remembers which book a queued book is another edition of. */
        val MIGRATION_6_7: Migration =
            object : Migration(6, 7) {
                override fun migrate(connection: androidx.sqlite.SQLiteConnection) {
                    connection
                        .prepare("ALTER TABLE `pending_book_uploads` ADD COLUMN `editionOfBookId` TEXT")
                        .use { statement -> statement.step() }
                }
            }

        val MIGRATIONS: Array<Migration> =
            arrayOf(
                MIGRATION_1_2,
                MIGRATION_2_3,
                MIGRATION_3_4,
                MIGRATION_4_5,
                MIGRATION_5_6,
                MIGRATION_6_7,
            )
    }
}

/** The Room-generated constructor linked to [CaptureDatabase]. */
@Suppress("KotlinNoActualForExpect")
expect object CaptureDatabaseConstructor : RoomDatabaseConstructor<CaptureDatabase> {
    override fun initialize(): CaptureDatabase
}

internal fun RoomDatabase.Builder<CaptureDatabase>.configureCaptureDatabase(
    driver: SQLiteDriver = BundledSQLiteDriver(),
): RoomDatabase.Builder<CaptureDatabase> =
    setDriver(driver)
        .addMigrations(*CaptureDatabase.MIGRATIONS)

/** Runs [block] in one immediate write transaction; a failure rolls everything back. */
internal suspend fun <T> CaptureDatabase.writeTransaction(block: suspend () -> T): T =
    useWriterConnection { transactor ->
        transactor.withTransaction(androidx.room.Transactor.SQLiteTransactionType.IMMEDIATE) {
            block()
        }
    }
