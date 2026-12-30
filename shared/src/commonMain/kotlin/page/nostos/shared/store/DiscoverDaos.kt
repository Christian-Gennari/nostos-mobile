package page.nostos.shared.store

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
internal interface DiscoverSnapshotDao {
    @Query("SELECT * FROM discover_snapshots WHERE mood = :mood")
    fun observe(mood: String): Flow<DiscoverSnapshotEntity?>

    @Query("SELECT * FROM discover_snapshots WHERE mood = :mood")
    suspend fun get(mood: String): DiscoverSnapshotEntity?

    @Query("SELECT * FROM discover_snapshots ORDER BY mood ASC")
    suspend fun getAll(): List<DiscoverSnapshotEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(snapshot: DiscoverSnapshotEntity)

    @Query("DELETE FROM discover_snapshots")
    suspend fun clear()
}

@Dao
internal interface DiscoverBookDao {
    @Query("SELECT * FROM discover_books WHERE address = :address")
    fun observe(address: String): Flow<DiscoverBookEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(book: DiscoverBookEntity)

    /** Keeps the pages opened last. */
    @Query(
        "DELETE FROM discover_books WHERE address NOT IN " +
            "(SELECT address FROM discover_books ORDER BY fetchedAtMillis DESC LIMIT :keep)",
    )
    suspend fun prune(keep: Int)
}

@Dao
internal interface DiscoverPreferencesDao {
    @Query("SELECT * FROM discover_preferences WHERE id = 1")
    fun observe(): Flow<DiscoverPreferencesEntity?>

    @Query("SELECT * FROM discover_preferences WHERE id = 1")
    suspend fun get(): DiscoverPreferencesEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(preferences: DiscoverPreferencesEntity)
}

@Dao
internal interface DiscoverOutboxDao {
    @Query("SELECT * FROM discover_outbox ORDER BY queuedAtMillis ASC, entityId ASC")
    suspend fun all(): List<DiscoverOutboxEntity>

    @Query("SELECT * FROM discover_outbox WHERE kind = :kind ORDER BY queuedAtMillis ASC, entityId ASC")
    suspend fun forKind(kind: String): List<DiscoverOutboxEntity>

    @Query("SELECT * FROM discover_outbox WHERE kind = :kind AND entityId = :entityId")
    suspend fun get(
        kind: String,
        entityId: String,
    ): DiscoverOutboxEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: DiscoverOutboxEntity)

    @Query("DELETE FROM discover_outbox WHERE kind = :kind AND entityId = :entityId")
    suspend fun delete(
        kind: String,
        entityId: String,
    )

    @Query("DELETE FROM discover_outbox WHERE kind = :kind AND entityId = :entityId AND generation = :generation")
    suspend fun deleteIfGeneration(
        kind: String,
        entityId: String,
        generation: Long,
    )

    @Query("DELETE FROM discover_outbox WHERE kind = :kind")
    suspend fun deleteKind(kind: String)

    @Query("SELECT COUNT(*) FROM discover_outbox")
    suspend fun count(): Int

    @Query("SELECT COUNT(*) FROM discover_outbox")
    fun observeCount(): Flow<Int>

    @Query("SELECT entityId FROM discover_outbox WHERE kind = 'DISMISS' ORDER BY queuedAtMillis ASC, entityId ASC")
    fun observePendingDismissKeys(): Flow<List<String>>
}
