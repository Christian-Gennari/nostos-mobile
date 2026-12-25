package page.nostos.shared.store

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
internal interface WritingDao {
    @Query("SELECT * FROM writings ORDER BY updatedAtMillis DESC, name COLLATE NOCASE ASC, id ASC")
    fun observeAll(): Flow<List<WritingEntity>>

    @Query("SELECT * FROM writings WHERE id = :id")
    fun observe(id: String): Flow<WritingEntity?>

    @Query(
        """
        SELECT * FROM writings
        WHERE type = 'Document' AND content IS NOT NULL
        ORDER BY updatedAtMillis DESC, name COLLATE NOCASE ASC, id ASC
        """,
    )
    fun observeDocumentsWithContent(): Flow<List<WritingEntity>>

    @Query("SELECT * FROM writings WHERE id = :id")
    suspend fun get(id: String): WritingEntity?

    @Query("SELECT * FROM writings ORDER BY updatedAtMillis DESC, name COLLATE NOCASE ASC, id ASC")
    suspend fun getAll(): List<WritingEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(writing: WritingEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(writings: List<WritingEntity>)

    @Query("DELETE FROM writings WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
internal interface WritingNoteDao {
    @Query("SELECT * FROM writing_notes WHERE writingId = :writingId ORDER BY addedAtMillis ASC, noteId ASC")
    fun observeForWriting(writingId: String): Flow<List<WritingNoteEntity>>

    @Query("SELECT * FROM writing_notes WHERE writingId = :writingId ORDER BY addedAtMillis ASC, noteId ASC")
    suspend fun forWriting(writingId: String): List<WritingNoteEntity>

    @Query("SELECT * FROM writing_notes ORDER BY writingId ASC, addedAtMillis ASC, noteId ASC")
    suspend fun getAll(): List<WritingNoteEntity>

    @Query("SELECT * FROM writing_notes WHERE writingId = :writingId AND noteId = :noteId")
    suspend fun get(
        writingId: String,
        noteId: String,
    ): WritingNoteEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(note: WritingNoteEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(notes: List<WritingNoteEntity>)

    @Query("DELETE FROM writing_notes WHERE writingId = :writingId AND noteId = :noteId")
    suspend fun delete(
        writingId: String,
        noteId: String,
    )

    @Query("DELETE FROM writing_notes WHERE writingId = :writingId")
    suspend fun deleteForWriting(writingId: String)
}
