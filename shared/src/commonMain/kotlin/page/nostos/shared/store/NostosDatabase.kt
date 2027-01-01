package page.nostos.shared.store

import androidx.room.ConstructedBy
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor
import androidx.room.migration.Migration
import androidx.room.useWriterConnection
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import page.nostos.shared.auth.AccountState
import page.nostos.shared.store.AccountStates as States

/**
 * The local database: the only source the screens read.
 *
 * Version 1 is the first schema. To add version 2, write the migration, add it
 * to [MIGRATIONS], raise [VERSION], and add the new exported schema JSON. The
 * schema tests in `jvmTest` check that every exported schema is present.
 */
@Database(
    entities = [
        ServerAccountEntity::class,
        BookEntity::class,
        CollectionEntity::class,
        BookCollectionEntity::class,
        TopicKindEntity::class,
        TopicEntity::class,
        AnnotationEntity::class,
        AnnotationTopicEntity::class,
        ProgressEntity::class,
        LocalFileEntity::class,
        LocalTrackEntity::class,
        OutboxEntity::class,
        SyncCursorEntity::class,
        LibraryPageEntity::class,
        WriteFailureEntity::class,
        BookFtsEntity::class,
        AnnotationFtsEntity::class,
        TopicFtsEntity::class,
        WritingEntity::class,
        WritingNoteEntity::class,
    ],
    version = 8,
    exportSchema = true,
)
@ConstructedBy(NostosDatabaseConstructor::class)
abstract class NostosDatabase : RoomDatabase() {
    internal abstract fun serverAccountDao(): ServerAccountDao

    internal abstract fun bookDao(): BookDao

    internal abstract fun collectionDao(): CollectionDao

    internal abstract fun bookCollectionDao(): BookCollectionDao

    internal abstract fun topicKindDao(): TopicKindDao

    internal abstract fun topicDao(): TopicDao

    internal abstract fun annotationDao(): AnnotationDao

    internal abstract fun progressDao(): ProgressDao

    internal abstract fun localFileDao(): LocalFileDao

    internal abstract fun localTrackDao(): LocalTrackDao

    internal abstract fun outboxDao(): OutboxDao

    internal abstract fun syncCursorDao(): SyncCursorDao

    internal abstract fun libraryPageDao(): LibraryPageDao

    internal abstract fun writeFailureDao(): WriteFailureDao

    internal abstract fun writingDao(): WritingDao

    internal abstract fun writingNoteDao(): WritingNoteDao

    internal abstract fun searchDao(): SearchDao

    /** The current accounts state, independent of [page.nostos.shared.auth.SessionStore]. */
    fun observeAccountState(): Flow<AccountState> =
        serverAccountDao().observe().map { account ->
            if (account?.state == States.SIGNED_OUT_BY_SERVER) {
                AccountState.SignedOutByServer
            } else {
                AccountState.SignedIn
            }
        }

    companion object {
        /** Local schema version written into the exported schema JSON. */
        const val VERSION: Int = 8

        /** Adds the local added-at order for the library. */
        val MIGRATION_1_2: Migration =
            object : Migration(1, 2) {
                override fun migrate(connection: androidx.sqlite.SQLiteConnection) {
                    connection
                        .prepare("ALTER TABLE `books` ADD COLUMN `addedAtMillis` INTEGER NOT NULL DEFAULT 0")
                        .use { statement -> statement.step() }
                }
            }

        /** Adds server file fingerprints and persistent download queue columns. */
        val MIGRATION_2_3: Migration =
            object : Migration(2, 3) {
                override fun migrate(connection: androidx.sqlite.SQLiteConnection) {
                    val statements =
                        listOf(
                            "ALTER TABLE `books` ADD COLUMN `fileEtag` TEXT",
                            "ALTER TABLE `books` ADD COLUMN `fileSize` INTEGER",
                            "ALTER TABLE `books` ADD COLUMN `fileHash` TEXT",
                            "ALTER TABLE `books` ADD COLUMN `fileUpdatedAt` TEXT",
                            "ALTER TABLE `local_files` ADD COLUMN `partialPath` TEXT",
                            "ALTER TABLE `local_files` ADD COLUMN `needsRefresh` INTEGER NOT NULL DEFAULT 0",
                        )
                    for (sql in statements) {
                        connection.prepare(sql).use { statement -> statement.step() }
                    }
                }
            }

        /** Adds audiobook metadata, audio progress, clip bounds and local track downloads. */
        val MIGRATION_3_4: Migration =
            object : Migration(3, 4) {
                override fun migrate(connection: androidx.sqlite.SQLiteConnection) {
                    val statements =
                        listOf(
                            "ALTER TABLE `books` ADD COLUMN `mediaType` TEXT",
                            "ALTER TABLE `books` ADD COLUMN `durationSeconds` REAL",
                            "ALTER TABLE `books` ADD COLUMN `tracksJson` TEXT",
                            "ALTER TABLE `books` ADD COLUMN `chaptersJson` TEXT",
                            "ALTER TABLE `progress` ADD COLUMN `positionSeconds` REAL",
                            "ALTER TABLE `progress` ADD COLUMN `playbackRate` REAL",
                            "ALTER TABLE `annotations` ADD COLUMN `clipStartSeconds` REAL",
                            "ALTER TABLE `annotations` ADD COLUMN `clipEndSeconds` REAL",
                            "CREATE TABLE IF NOT EXISTS `local_tracks` (" +
                                "`bookId` TEXT NOT NULL, `trackIndex` INTEGER NOT NULL, " +
                                "`state` TEXT NOT NULL, `bytes` INTEGER NOT NULL, `totalBytes` INTEGER, " +
                                "`etag` TEXT, `localPath` TEXT, `failureReason` TEXT, " +
                                "`updatedAtMillis` INTEGER NOT NULL, `partialPath` TEXT, " +
                                "`mimeType` TEXT, `durationSeconds` REAL, `title` TEXT, " +
                                "`startOffsetSeconds` REAL, PRIMARY KEY(`bookId`, `trackIndex`))",
                            "CREATE INDEX IF NOT EXISTS `index_local_tracks_bookId` ON `local_tracks` (`bookId`)",
                            "CREATE INDEX IF NOT EXISTS `index_local_tracks_state` ON `local_tracks` (`state`)",
                        )
                    for (sql in statements) {
                        connection.prepare(sql).use { statement -> statement.step() }
                    }
                }
            }

        /**
         * Adds the edition metadata columns, outbox payloads and write failures,
         * and clears the library snapshot cache so the next sync refills the
         * new book columns even though the server revision did not move.
         */
        val MIGRATION_4_5: Migration =
            object : Migration(4, 5) {
                override fun migrate(connection: androidx.sqlite.SQLiteConnection) {
                    val statements =
                        listOf(
                            "ALTER TABLE `books` ADD COLUMN `pageCount` INTEGER",
                            "ALTER TABLE `books` ADD COLUMN `personalReview` TEXT",
                            "ALTER TABLE `books` ADD COLUMN `editionRating` INTEGER NOT NULL DEFAULT 0",
                            "ALTER TABLE `books` ADD COLUMN `editionReview` TEXT",
                            "ALTER TABLE `books` ADD COLUMN `publisher` TEXT",
                            "ALTER TABLE `books` ADD COLUMN `placeOfPublication` TEXT",
                            "ALTER TABLE `books` ADD COLUMN `isbn` TEXT",
                            "ALTER TABLE `books` ADD COLUMN `asin` TEXT",
                            "ALTER TABLE `books` ADD COLUMN `edition` TEXT",
                            "ALTER TABLE `books` ADD COLUMN `editor` TEXT",
                            "ALTER TABLE `books` ADD COLUMN `translator` TEXT",
                            "ALTER TABLE `books` ADD COLUMN `categories` TEXT",
                            "ALTER TABLE `books` ADD COLUMN `firstPublished` TEXT",
                            "ALTER TABLE `books` ADD COLUMN `editionDescription` TEXT",
                            "ALTER TABLE `books` ADD COLUMN `editionSubtitle` TEXT",
                            "ALTER TABLE `outbox` ADD COLUMN `payload` TEXT",
                            "CREATE TABLE IF NOT EXISTS `write_failures` (" +
                                "`kind` TEXT NOT NULL, `entityId` TEXT NOT NULL, " +
                                "`status` INTEGER NOT NULL, `message` TEXT, " +
                                "`failedAtMillis` INTEGER NOT NULL, PRIMARY KEY(`kind`, `entityId`))",
                            "CREATE INDEX IF NOT EXISTS `index_write_failures_entityId` " +
                                "ON `write_failures` (`entityId`)",
                            "DELETE FROM `sync_cursors` WHERE `name` IN ('library_revision', 'collections_etag')",
                            "DELETE FROM `library_pages`",
                        )
                    for (sql in statements) {
                        connection.prepare(sql).use { statement -> statement.step() }
                    }
                }
            }

        /** Adds the local copy of documents and the notes kept in them. */
        val MIGRATION_5_6: Migration =
            object : Migration(5, 6) {
                override fun migrate(connection: androidx.sqlite.SQLiteConnection) {
                    val statements =
                        listOf(
                            "CREATE TABLE IF NOT EXISTS `writings` (" +
                                "`id` TEXT NOT NULL, `name` TEXT NOT NULL, `type` TEXT NOT NULL, " +
                                "`parentId` TEXT, `updatedAt` TEXT NOT NULL, `updatedAtMillis` INTEGER NOT NULL, " +
                                "`content` TEXT, `contentUpdatedAt` TEXT, PRIMARY KEY(`id`))",
                            "CREATE INDEX IF NOT EXISTS `index_writings_parentId` ON `writings` (`parentId`)",
                            "CREATE INDEX IF NOT EXISTS `index_writings_updatedAtMillis` " +
                                "ON `writings` (`updatedAtMillis`)",
                            "CREATE INDEX IF NOT EXISTS `index_writings_type` ON `writings` (`type`)",
                            "CREATE TABLE IF NOT EXISTS `writing_notes` (" +
                                "`writingId` TEXT NOT NULL, `noteId` TEXT NOT NULL, `bookId` TEXT NOT NULL, " +
                                "`bookTitle` TEXT, `bookAuthor` TEXT, `content` TEXT NOT NULL, " +
                                "`selectedText` TEXT, `cfiRange` TEXT, `sourceAnchorKind` TEXT NOT NULL, " +
                                "`sourceAnchorValue` TEXT, `anchorVerified` INTEGER NOT NULL, " +
                                "`anchorNeedsRepin` INTEGER NOT NULL, `kind` TEXT NOT NULL, " +
                                "`passageTitle` TEXT, `passageEnd` TEXT, `passageWordCount` INTEGER, " +
                                "`createdAtMillis` INTEGER NOT NULL, `addedAtMillis` INTEGER NOT NULL, " +
                                "PRIMARY KEY(`writingId`, `noteId`))",
                            "CREATE INDEX IF NOT EXISTS `index_writing_notes_noteId` ON `writing_notes` (`noteId`)",
                            "CREATE INDEX IF NOT EXISTS `index_writing_notes_writingId_addedAtMillis` " +
                                "ON `writing_notes` (`writingId`, `addedAtMillis`)",
                        )
                    for (sql in statements) {
                        connection.prepare(sql).use { statement -> statement.step() }
                    }
                }
            }

        /** Adds the pending "Read again" flag that syncs with the next progress push. */
        val MIGRATION_6_7: Migration =
            object : Migration(6, 7) {
                override fun migrate(connection: androidx.sqlite.SQLiteConnection) {
                    connection
                        .prepare("ALTER TABLE `progress` ADD COLUMN `reopenPending` INTEGER NOT NULL DEFAULT 0")
                        .use { statement -> statement.step() }
                }
            }

        /** Adds the account's name, email and plan for the account menu. */
        val MIGRATION_7_8: Migration =
            object : Migration(7, 8) {
                override fun migrate(connection: androidx.sqlite.SQLiteConnection) {
                    val statements =
                        listOf(
                            "ALTER TABLE `server_account` ADD COLUMN `profileName` TEXT",
                            "ALTER TABLE `server_account` ADD COLUMN `profileEmail` TEXT",
                            "ALTER TABLE `server_account` ADD COLUMN `planName` TEXT",
                        )
                    for (sql in statements) {
                        connection.prepare(sql).use { statement -> statement.step() }
                    }
                }
            }

        /** Migrations applied when opening an older database. */
        val MIGRATIONS: Array<Migration> =
            arrayOf(
                MIGRATION_1_2,
                MIGRATION_2_3,
                MIGRATION_3_4,
                MIGRATION_4_5,
                MIGRATION_5_6,
                MIGRATION_6_7,
                MIGRATION_7_8,
            )
    }
}

/** The Room-generated constructor linked to [NostosDatabase]. */
@Suppress("KotlinNoActualForExpect")
expect object NostosDatabaseConstructor : RoomDatabaseConstructor<NostosDatabase> {
    override fun initialize(): NostosDatabase
}

internal fun RoomDatabase.Builder<NostosDatabase>.configureNostosDatabase(
    driver: SQLiteDriver = BundledSQLiteDriver(),
): RoomDatabase.Builder<NostosDatabase> =
    setDriver(driver)
        .addMigrations(*NostosDatabase.MIGRATIONS)

/** Runs [block] in one immediate write transaction; a failure rolls everything back. */
internal suspend fun <T> NostosDatabase.writeTransaction(block: suspend () -> T): T =
    useWriterConnection { transactor ->
        transactor.withTransaction(androidx.room.Transactor.SQLiteTransactionType.IMMEDIATE) {
            block()
        }
    }
