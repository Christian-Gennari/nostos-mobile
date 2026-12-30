package page.nostos.shared.store

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
internal interface ReadingListDao {
    @Query(
        """
        SELECT * FROM reading_list_items
        WHERE deletedAtMillis IS NULL
        ORDER BY
            CASE WHEN nextPosition IS NULL THEN 1 ELSE 0 END ASC,
            nextPosition ASC,
            createdAtMillis DESC,
            id ASC
        """,
    )
    fun observeLive(): Flow<List<ReadingListItemEntity>>

    @Query(
        """
        SELECT * FROM reading_list_items
        WHERE deletedAtMillis IS NULL
        ORDER BY nextPosition ASC, id ASC
        """,
    )
    suspend fun getLive(): List<ReadingListItemEntity>

    @Query("SELECT * FROM reading_list_items ORDER BY createdAtMillis DESC, id ASC")
    suspend fun getAll(): List<ReadingListItemEntity>

    @Query("SELECT * FROM reading_list_items WHERE id = :id")
    suspend fun get(id: String): ReadingListItemEntity?

    @Query("SELECT * FROM reading_list_items WHERE id = :id AND deletedAtMillis IS NULL")
    suspend fun getLive(id: String): ReadingListItemEntity?

    @Query("SELECT * FROM reading_list_items WHERE serverId = :serverId LIMIT 1")
    suspend fun getByServerId(serverId: String): ReadingListItemEntity?

    @Query("SELECT * FROM reading_list_items WHERE serverId IN (:serverIds)")
    suspend fun getByServerIds(serverIds: List<String>): List<ReadingListItemEntity>

    @Query("SELECT MAX(nextPosition) FROM reading_list_items WHERE deletedAtMillis IS NULL")
    suspend fun maxNextPosition(): Int?

    @Query(
        """
        SELECT * FROM reading_list_items
        WHERE deletedAtMillis IS NULL AND nextPosition IS NOT NULL
        ORDER BY nextPosition ASC, id ASC
        """,
    )
    suspend fun nextUpLive(): List<ReadingListItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: ReadingListItemEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<ReadingListItemEntity>)

    @Query("DELETE FROM reading_list_items WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM reading_list_items WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)
}

@Dao
internal interface ReadingListOutboxDao {
    @Query("SELECT * FROM reading_list_outbox ORDER BY queuedAtMillis ASC, entityId ASC")
    suspend fun all(): List<ReadingListOutboxEntity>

    @Query("SELECT * FROM reading_list_outbox WHERE kind = :kind")
    suspend fun forKind(kind: String): List<ReadingListOutboxEntity>

    @Query("SELECT * FROM reading_list_outbox WHERE kind = :kind AND entityId = :entityId")
    suspend fun get(
        kind: String,
        entityId: String,
    ): ReadingListOutboxEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: ReadingListOutboxEntity)

    @Query("DELETE FROM reading_list_outbox WHERE kind = :kind AND entityId = :entityId")
    suspend fun delete(
        kind: String,
        entityId: String,
    )

    @Query("DELETE FROM reading_list_outbox WHERE kind = :kind AND entityId = :entityId AND generation = :generation")
    suspend fun deleteIfGeneration(
        kind: String,
        entityId: String,
        generation: Long,
    )

    @Query("DELETE FROM reading_list_outbox WHERE entityId = :entityId")
    suspend fun deleteForEntity(entityId: String)

    @Query("DELETE FROM reading_list_outbox WHERE kind = :kind")
    suspend fun deleteKind(kind: String)

    @Query("SELECT COUNT(*) FROM reading_list_outbox")
    fun observeCount(): Flow<Int>

    @Query("SELECT entityId FROM reading_list_outbox WHERE kind IN ('ITEM', 'DELETE', 'LINK', 'ACQUIRED')")
    fun observePendingEntityIds(): Flow<List<String>>
}

@Dao
internal interface ReadingListDismissedSuggestionDao {
    @Query("SELECT * FROM reading_list_dismissed_suggestions ORDER BY entryId ASC, bookId ASC")
    fun observeAll(): Flow<List<ReadingListDismissedSuggestionEntity>>

    @Query("SELECT * FROM reading_list_dismissed_suggestions WHERE entryId = :entryId ORDER BY bookId ASC")
    suspend fun forEntry(entryId: String): List<ReadingListDismissedSuggestionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(row: ReadingListDismissedSuggestionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(rows: List<ReadingListDismissedSuggestionEntity>)

    @Query("DELETE FROM reading_list_dismissed_suggestions WHERE entryId = :entryId")
    suspend fun deleteForEntry(entryId: String)

    @Query("DELETE FROM reading_list_dismissed_suggestions WHERE entryId = :entryId AND bookId = :bookId")
    suspend fun delete(
        entryId: String,
        bookId: String,
    )

    @Query("DELETE FROM reading_list_dismissed_suggestions")
    suspend fun clear()
}

@Dao
internal interface ReadingListFailureDao {
    @Query("SELECT * FROM reading_list_failures ORDER BY failedAtMillis DESC, entityId ASC")
    fun observeAll(): Flow<List<ReadingListFailureEntity>>

    @Query("SELECT * FROM reading_list_failures WHERE entityId = :entityId ORDER BY failedAtMillis DESC")
    fun observeFor(entityId: String): Flow<List<ReadingListFailureEntity>>

    @Query("SELECT * FROM reading_list_failures WHERE kind = :kind AND entityId = :entityId")
    suspend fun get(
        kind: String,
        entityId: String,
    ): ReadingListFailureEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(row: ReadingListFailureEntity)

    @Query("DELETE FROM reading_list_failures WHERE kind = :kind AND entityId = :entityId")
    suspend fun clear(
        kind: String,
        entityId: String,
    )

    @Query("DELETE FROM reading_list_failures WHERE entityId = :entityId")
    suspend fun clearFor(entityId: String)
}

@Dao
internal interface PendingBookDao {
    @Query("SELECT * FROM pending_book_uploads ORDER BY createdAtMillis DESC, localId ASC")
    fun observeAll(): Flow<List<PendingBookUploadEntity>>

    @Query("SELECT * FROM pending_book_uploads WHERE state != 'DONE' ORDER BY createdAtMillis DESC, localId ASC")
    fun observePending(): Flow<List<PendingBookUploadEntity>>

    @Query("SELECT * FROM pending_book_uploads WHERE localId = :localId")
    fun observe(localId: String): Flow<PendingBookUploadEntity?>

    /** Every row about one book, under the phone's id or the server's, newest first. */
    @Query(
        "SELECT * FROM pending_book_uploads WHERE localId = :bookId OR serverBookId = :bookId " +
            "ORDER BY updatedAtMillis DESC, localId ASC",
    )
    fun observeForBook(bookId: String): Flow<List<PendingBookUploadEntity>>

    @Query("SELECT * FROM pending_book_uploads WHERE editionOfBookId = :bookId")
    suspend fun editionsOf(bookId: String): List<PendingBookUploadEntity>

    @Query("SELECT * FROM pending_book_uploads WHERE localId = :localId")
    suspend fun get(localId: String): PendingBookUploadEntity?

    @Query("SELECT * FROM pending_book_uploads ORDER BY createdAtMillis ASC, localId ASC")
    suspend fun getAll(): List<PendingBookUploadEntity>

    @Query("SELECT * FROM pending_book_uploads WHERE state != 'DONE' ORDER BY createdAtMillis ASC, localId ASC")
    suspend fun getActive(): List<PendingBookUploadEntity>

    @Query("SELECT localId FROM pending_book_uploads WHERE serverBookId IS NULL")
    suspend fun localIdsAwaitingServer(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: PendingBookUploadEntity)

    @Query("SELECT * FROM pending_book_uploads WHERE serverBookId = :bookId AND localId != :bookId")
    suspend fun othersOf(bookId: String): List<PendingBookUploadEntity>

    @Query("DELETE FROM pending_book_uploads WHERE localId = :localId")
    suspend fun delete(localId: String)

    @Query("DELETE FROM pending_book_uploads")
    suspend fun clear()
}

@Dao
internal interface CaptureMetaDao {
    @Query("SELECT captureSource FROM capture_annotation_meta WHERE annotationId = :annotationId")
    suspend fun captureSource(annotationId: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(meta: CaptureAnnotationMetaEntity)

    @Query("DELETE FROM capture_annotation_meta WHERE annotationId = :annotationId")
    suspend fun delete(annotationId: String)

    @Query("DELETE FROM capture_annotation_meta")
    suspend fun clear()
}

@Dao
internal interface CaptureStateDao {
    @Query("SELECT value FROM capture_state WHERE key = :key")
    suspend fun get(key: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(state: CaptureStateEntity)
}

@Dao
internal interface WritingOutboxDao {
    @Query("SELECT * FROM writing_outbox ORDER BY queuedAtMillis ASC, entityId ASC")
    fun observeAll(): Flow<List<WritingOutboxEntity>>

    @Query("SELECT * FROM writing_outbox ORDER BY queuedAtMillis ASC, entityId ASC")
    suspend fun all(): List<WritingOutboxEntity>

    @Query("SELECT * FROM writing_outbox WHERE kind = :kind ORDER BY queuedAtMillis ASC, entityId ASC")
    suspend fun forKind(kind: String): List<WritingOutboxEntity>

    @Query("SELECT * FROM writing_outbox WHERE kind = :kind AND entityId = :entityId")
    suspend fun get(
        kind: String,
        entityId: String,
    ): WritingOutboxEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: WritingOutboxEntity)

    @Query("DELETE FROM writing_outbox WHERE kind = :kind AND entityId = :entityId")
    suspend fun delete(
        kind: String,
        entityId: String,
    )

    @Query("DELETE FROM writing_outbox WHERE kind = :kind AND entityId = :entityId AND generation = :generation")
    suspend fun deleteIfGeneration(
        kind: String,
        entityId: String,
        generation: Long,
    )

    @Query("DELETE FROM writing_outbox WHERE writingId = :writingId")
    suspend fun deleteForWriting(writingId: String)

    @Query("SELECT COUNT(*) FROM writing_outbox")
    fun observeCount(): Flow<Int>
}

@Dao
internal interface WritingFailureDao {
    @Query("SELECT * FROM writing_failures ORDER BY failedAtMillis DESC, entityId ASC")
    fun observeAll(): Flow<List<WritingFailureEntity>>

    @Query("SELECT * FROM writing_failures WHERE writingId = :writingId ORDER BY failedAtMillis DESC, entityId ASC")
    fun observeForWriting(writingId: String): Flow<List<WritingFailureEntity>>

    @Query("SELECT * FROM writing_failures WHERE kind = :kind AND entityId = :entityId")
    suspend fun get(
        kind: String,
        entityId: String,
    ): WritingFailureEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(row: WritingFailureEntity)

    @Query("DELETE FROM writing_failures WHERE kind = :kind AND entityId = :entityId")
    suspend fun clear(
        kind: String,
        entityId: String,
    )

    @Query("DELETE FROM writing_failures WHERE writingId = :writingId")
    suspend fun clearForWriting(writingId: String)
}
