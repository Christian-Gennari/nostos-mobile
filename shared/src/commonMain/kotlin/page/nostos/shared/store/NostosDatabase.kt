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
        OutboxEntity::class,
        SyncCursorEntity::class,
        LibraryPageEntity::class,
        BookFtsEntity::class,
        AnnotationFtsEntity::class,
        TopicFtsEntity::class,
    ],
    version = 2,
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

    internal abstract fun outboxDao(): OutboxDao

    internal abstract fun syncCursorDao(): SyncCursorDao

    internal abstract fun libraryPageDao(): LibraryPageDao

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
        /** Schema version written into the exported schema JSON. */
        const val VERSION: Int = 2

        /** Adds the local added-at order for the library. */
        val MIGRATION_1_2: Migration =
            object : Migration(1, 2) {
                override fun migrate(connection: androidx.sqlite.SQLiteConnection) {
                    connection
                        .prepare("ALTER TABLE `books` ADD COLUMN `addedAtMillis` INTEGER NOT NULL DEFAULT 0")
                        .use { statement -> statement.step() }
                }
            }

        /** Migrations applied when opening an older database. */
        val MIGRATIONS: Array<Migration> = arrayOf(MIGRATION_1_2)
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
