package page.nostos.shared.store

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
internal interface ServerAccountDao {
    @Query("SELECT * FROM server_account WHERE id = 1")
    suspend fun get(): ServerAccountEntity?

    @Query("SELECT * FROM server_account WHERE id = 1")
    fun observe(): Flow<ServerAccountEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(account: ServerAccountEntity)

    @Query("UPDATE server_account SET state = :state WHERE id = 1")
    suspend fun setState(state: String)

    @Query(
        "UPDATE server_account SET clockOffsetMillis = :offsetMillis, lastSyncAtMillis = :atMillis WHERE id = 1",
    )
    suspend fun updateClockOffset(
        offsetMillis: Long,
        atMillis: Long,
    )

    @Query("UPDATE server_account SET lastSyncAtMillis = :atMillis WHERE id = 1")
    suspend fun setLastSyncAt(atMillis: Long)

    @Query("UPDATE server_account SET profileName = :name, profileEmail = :email, planName = :plan WHERE id = 1")
    suspend fun setProfile(
        name: String?,
        email: String?,
        plan: String?,
    )

    @Query("SELECT COUNT(*) FROM server_account")
    suspend fun count(): Int
}

@Dao
internal interface BookDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(book: BookEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(books: List<BookEntity>)

    @Query("SELECT id FROM books")
    suspend fun allIds(): List<String>

    @Query("SELECT id, addedAtMillis FROM books WHERE id IN (:ids)")
    suspend fun addedAtByIds(ids: List<String>): List<BookAddedAtRow>

    @Query("SELECT COUNT(DISTINCT CASE WHEN workId != '' THEN workId ELSE id END) FROM books")
    fun observeCount(): Flow<Int>

    @Query(
        """
        SELECT id, workId, readingStatus, progressPercent, location, lastReadAtMillis, finishedAtMillis
        FROM books
        """,
    )
    fun observeFinishedRows(): Flow<List<BookFinishedRow>>

    @Query(
        """
        SELECT id, workId, type, coverVersion FROM books
        WHERE workId != ''
          AND workId IN (SELECT workId FROM books WHERE COALESCE(coverVersion, '') = '')
          AND workId IN (SELECT workId FROM books WHERE COALESCE(coverVersion, '') != '')
        """,
    )
    fun observeCoverLendingRows(): Flow<List<EditionCoverRow>>

    @Query("SELECT * FROM books WHERE id = :id")
    suspend fun get(id: String): BookEntity?

    @Query("SELECT * FROM books WHERE workId = :workId ORDER BY title COLLATE NOCASE ASC, id ASC")
    suspend fun getByWorkId(workId: String): List<BookEntity>

    @Query("SELECT * FROM books WHERE id IN (:ids)")
    suspend fun getByIds(ids: List<String>): List<BookEntity>

    @Query("SELECT * FROM books WHERE id = :id")
    fun observe(id: String): Flow<BookEntity?>

    @Query("DELETE FROM books WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query(
        """
        SELECT * FROM books
        WHERE workId = :workId AND id != :excludeId
        ORDER BY title COLLATE NOCASE ASC, id ASC
        """,
    )
    suspend fun getEditions(
        workId: String,
        excludeId: String,
    ): List<BookEntity>

    @Query(
        """
        SELECT * FROM books
        WHERE workId = :workId AND id != :excludeId AND type = :type
        ORDER BY title COLLATE NOCASE ASC, id ASC
        LIMIT 1
        """,
    )
    suspend fun findEditionOfType(
        workId: String,
        excludeId: String,
        type: String,
    ): BookEntity?

    @Query(
        """
        SELECT * FROM books
        WHERE type = 'audiobook' AND lastReadAtMillis IS NOT NULL
        ORDER BY lastReadAtMillis DESC, id ASC
        LIMIT :limit
        """,
    )
    suspend fun audiobooksInProgress(limit: Int): List<BookEntity>

    @Query(
        """
        SELECT * FROM books b
        WHERE b.type = 'audiobook'
          AND EXISTS (
              SELECT 1 FROM local_files f WHERE f.bookId = b.id AND f.state = 'DONE'
          )
        ORDER BY b.title COLLATE NOCASE ASC, b.id ASC
        LIMIT :limit
        """,
    )
    suspend fun downloadedAudiobooks(limit: Int): List<BookEntity>

    @Query(
        """
        SELECT * FROM books
        WHERE type = 'audiobook' AND hasFile = 1
        ORDER BY title COLLATE NOCASE ASC, id ASC
        """,
    )
    suspend fun allAudiobooks(): List<BookEntity>

    @Query(
        """
        SELECT b.id, b.workId, b.type, b.title, b.author, b.series, b.coverVersion, b.format, b.hasFile,
               EXISTS (SELECT 1 FROM local_files f WHERE f.bookId = b.id AND f.state = 'DONE') AS downloaded,
               b.readingStatus, b.progressPercent, b.location,
               b.lastReadAtMillis, b.finishedAtMillis, b.favourite, b.rating, b.addedAtMillis,
               b.pageCount, b.personalReview, b.editionRating, b.editionReview, b.publisher,
               b.placeOfPublication, b.isbn, b.asin, b.edition, b.editor, b.translator,
               b.categories, b.firstPublished, b.editionDescription, b.editionSubtitle, b.duration, b.narrator
        FROM books b
        WHERE (:collectionId IS NULL OR EXISTS (
                SELECT 1 FROM book_collections bc
                WHERE bc.bookId = b.id AND bc.collectionId = :collectionId))
          AND (:type IS NULL OR b.type = :type)
          AND (:type IS NULL OR :type != 'ebook' OR LOWER(COALESCE(b.format, '')) != 'pdf')
          AND (:status IS NULL OR b.readingStatus = :status)
          AND (:downloaded IS NULL
                OR (:downloaded = 1 AND EXISTS (
                        SELECT 1 FROM local_files f WHERE f.bookId = b.id AND f.state = 'DONE'))
                OR (:downloaded = 0 AND NOT EXISTS (
                        SELECT 1 FROM local_files f WHERE f.bookId = b.id AND f.state = 'DONE')))
          AND (:favourite IS NULL
                OR (:favourite = 1 AND b.favourite = 1)
                OR (:favourite = 0 AND b.favourite = 0))
          AND (:unsorted IS NULL
                OR (:unsorted = 1 AND NOT EXISTS (
                        SELECT 1 FROM book_collections bc WHERE bc.bookId = b.id))
                OR (:unsorted = 0 AND EXISTS (
                        SELECT 1 FROM book_collections bc WHERE bc.bookId = b.id)))
          AND (:format IS NULL OR LOWER(COALESCE(b.format, '')) = :format)
        """,
    )
    fun observeLibrary(
        collectionId: String?,
        type: String?,
        status: String?,
        downloaded: Int?,
        favourite: Int?,
        unsorted: Int?,
        format: String?,
    ): Flow<List<BookSummaryRow>>

    @Query(
        """
        SELECT b.id, b.workId, b.type, b.title, b.author, b.series, b.coverVersion, b.format, b.hasFile,
               EXISTS (SELECT 1 FROM local_files f WHERE f.bookId = b.id AND f.state = 'DONE') AS downloaded,
               b.readingStatus, b.progressPercent, b.location,
               b.lastReadAtMillis, b.finishedAtMillis, b.favourite, b.rating, b.addedAtMillis,
               b.pageCount, b.personalReview, b.editionRating, b.editionReview, b.publisher,
               b.placeOfPublication, b.isbn, b.asin, b.edition, b.editor, b.translator,
               b.categories, b.firstPublished, b.editionDescription, b.editionSubtitle, b.duration, b.narrator
        FROM books b
        WHERE b.readingStatus = 'reading' AND b.lastReadAtMillis IS NOT NULL
        ORDER BY b.lastReadAtMillis DESC, b.id ASC
        """,
    )
    fun observeDesk(): Flow<List<BookSummaryRow>>

    @Query(
        """
        SELECT b.id, b.workId, b.type, b.title, b.author, b.series, b.coverVersion, b.format, b.hasFile,
               EXISTS (SELECT 1 FROM local_files f WHERE f.bookId = b.id AND f.state = 'DONE') AS downloaded,
               b.readingStatus, b.progressPercent, b.location,
               b.lastReadAtMillis, b.finishedAtMillis, b.favourite, b.rating, b.addedAtMillis,
               b.pageCount, b.personalReview, b.editionRating, b.editionReview, b.publisher,
               b.placeOfPublication, b.isbn, b.asin, b.edition, b.editor, b.translator,
               b.categories, b.firstPublished, b.editionDescription, b.editionSubtitle, b.duration, b.narrator
        FROM books b
        WHERE b.workId = :workId AND b.id != :excludeId
        ORDER BY b.title COLLATE NOCASE ASC, b.id ASC
        """,
    )
    fun observeEditions(
        workId: String,
        excludeId: String,
    ): Flow<List<BookSummaryRow>>

    @Query(
        """
        SELECT
            (SELECT COUNT(DISTINCT CASE WHEN workId != '' THEN workId ELSE id END) FROM books) AS allCount,
            (SELECT COUNT(DISTINCT CASE WHEN workId != '' THEN workId ELSE id END) FROM books
                WHERE readingStatus = 'unread') AS notStarted,
            (SELECT COUNT(DISTINCT CASE WHEN workId != '' THEN workId ELSE id END) FROM books
                WHERE readingStatus = 'reading') AS reading,
            (SELECT COUNT(DISTINCT CASE WHEN workId != '' THEN workId ELSE id END) FROM books
                WHERE favourite = 1) AS favourites,
            (SELECT COUNT(DISTINCT CASE WHEN workId != '' THEN workId ELSE id END) FROM books
                WHERE readingStatus = 'finished') AS finished,
            (SELECT COUNT(DISTINCT CASE WHEN b.workId != '' THEN b.workId ELSE b.id END) FROM books b
                WHERE NOT EXISTS (SELECT 1 FROM book_collections bc WHERE bc.bookId = b.id)) AS unsorted,
            (SELECT COUNT(DISTINCT CASE WHEN workId != '' THEN workId ELSE id END) FROM books
                WHERE type = 'audiobook') AS audiobooks,
            (SELECT COUNT(DISTINCT CASE WHEN workId != '' THEN workId ELSE id END) FROM books
                WHERE type = 'ebook' AND LOWER(COALESCE(format, '')) != 'pdf') AS ebooks,
            (SELECT COUNT(DISTINCT CASE WHEN workId != '' THEN workId ELSE id END) FROM books
                WHERE LOWER(COALESCE(format, '')) = 'pdf') AS pdfs,
            (SELECT COUNT(DISTINCT CASE WHEN workId != '' THEN workId ELSE id END) FROM books
                WHERE type = 'physical') AS physical
        """,
    )
    fun observeCounts(): Flow<LibraryCountsRow>

    @Query(
        """
        UPDATE books
        SET readingStatus = :readingStatus, progressPercent = :percent, location = :location,
            lastReadAtMillis = :lastReadAtMillis, finishedAtMillis = :finishedAtMillis
        WHERE id = :bookId
        """,
    )
    suspend fun updateProgressSummary(
        bookId: String,
        readingStatus: String,
        percent: Double,
        location: String?,
        lastReadAtMillis: Long?,
        finishedAtMillis: Long?,
    )
}

@Dao
internal interface CollectionDao {
    @Query("SELECT * FROM collections ORDER BY name COLLATE NOCASE ASC, id ASC")
    fun observeAll(): Flow<List<CollectionEntity>>

    @Query("SELECT * FROM collections ORDER BY name COLLATE NOCASE ASC, id ASC")
    suspend fun getAll(): List<CollectionEntity>

    @Query("SELECT * FROM collections WHERE id = :id")
    suspend fun get(id: String): CollectionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(collection: CollectionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(collections: List<CollectionEntity>)

    @Query("DELETE FROM collections WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM collections")
    suspend fun clear()
}

@Dao
internal interface BookCollectionDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(links: List<BookCollectionEntity>)

    @Query("DELETE FROM book_collections")
    suspend fun clear()

    @Query("SELECT collectionId FROM book_collections WHERE bookId = :bookId")
    suspend fun collectionsOf(bookId: String): List<String>

    @Query("SELECT collectionId FROM book_collections WHERE bookId = :bookId ORDER BY collectionId ASC")
    fun observeCollectionIds(bookId: String): Flow<List<String>>

    @Query("DELETE FROM book_collections WHERE bookId IN (:bookIds)")
    suspend fun deleteForBooks(bookIds: List<String>)

    @Query("DELETE FROM book_collections WHERE bookId = :bookId")
    suspend fun deleteForBook(bookId: String)

    @Query("DELETE FROM book_collections WHERE collectionId = :collectionId")
    suspend fun deleteForCollection(collectionId: String)

    @Query(
        """
        SELECT DISTINCT bc.bookId FROM book_collections bc
        WHERE bc.collectionId IN (:collectionIds)
        ORDER BY bc.bookId ASC
        """,
    )
    suspend fun bookIdsForCollections(collectionIds: List<String>): List<String>

    @Query(
        """
        SELECT bc.collectionId AS collectionId, bc.bookId AS bookId
        FROM book_collections bc
        JOIN local_files f ON f.bookId = bc.bookId
        WHERE f.state = 'DONE'
        ORDER BY bc.collectionId ASC, bc.bookId ASC
        """,
    )
    fun observeDownloadedLinks(): Flow<List<BookCollectionLinkRow>>

    @Query(
        """
        SELECT bc.collectionId AS collectionId,
               COUNT(DISTINCT CASE WHEN b.workId != '' THEN b.workId ELSE b.id END) AS workCount
        FROM book_collections bc
        JOIN books b ON b.id = bc.bookId
        GROUP BY bc.collectionId
        """,
    )
    fun observeWorkCounts(): Flow<List<CollectionWorkCountRow>>
}

@Dao
internal interface TopicKindDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(kinds: List<TopicKindEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(kind: TopicKindEntity)

    @Query("SELECT * FROM topic_kinds ORDER BY sortOrder ASC, name ASC, id ASC")
    suspend fun getAll(): List<TopicKindEntity>

    @Query("SELECT * FROM topic_kinds WHERE id = :id")
    suspend fun get(id: String): TopicKindEntity?

    @Query("DELETE FROM topic_kinds WHERE id = :id")
    suspend fun delete(id: String)

    @Query("SELECT * FROM topic_kinds ORDER BY sortOrder ASC, name ASC, id ASC")
    fun observeAll(): Flow<List<TopicKindEntity>>
}

@Dao
internal interface TopicDao {
    @Query("SELECT * FROM topics WHERE deletedAtMillis IS NULL ORDER BY name COLLATE NOCASE ASC")
    fun observeLive(): Flow<List<TopicEntity>>

    @Query(
        """
        SELECT t.* FROM topics t
        WHERE t.deletedAtMillis IS NULL AND t.id IN (
            SELECT at.topicId FROM annotation_topics at
            JOIN annotations a ON a.id = at.annotationId
            WHERE a.deletedAtMillis IS NULL
            GROUP BY at.topicId
        )
        ORDER BY t.name COLLATE NOCASE ASC
        """,
    )
    fun observeUsed(): Flow<List<TopicEntity>>

    @Query("SELECT * FROM topics WHERE deletedAtMillis IS NULL ORDER BY name COLLATE NOCASE ASC")
    suspend fun getAllLive(): List<TopicEntity>

    @Query("SELECT * FROM topics ORDER BY id ASC")
    suspend fun getAll(): List<TopicEntity>

    @Query("SELECT * FROM topics WHERE id = :id")
    suspend fun get(id: String): TopicEntity?

    @Query("SELECT * FROM topics WHERE normalizedName = :normalizedName AND deletedAtMillis IS NULL LIMIT 1")
    suspend fun getByNormalizedName(normalizedName: String): TopicEntity?

    @Query("SELECT * FROM topics WHERE id IN (:ids)")
    suspend fun getByIds(ids: List<String>): List<TopicEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(topic: TopicEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(topics: List<TopicEntity>)

    @Query("DELETE FROM topics WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
internal interface AnnotationDao {
    @Transaction
    @Query(
        """
        SELECT * FROM annotations
        WHERE +deletedAtMillis IS NULL
        ORDER BY updatedAtMillis DESC, id ASC
        LIMIT :limit OFFSET :offset
        """,
    )
    fun observeRecent(
        limit: Int,
        offset: Int,
    ): Flow<List<AnnotationWithTopics>>

    @Transaction
    @Query("SELECT * FROM annotations WHERE +deletedAtMillis IS NULL ORDER BY updatedAtMillis DESC, id ASC")
    fun observeAllWithTopics(): Flow<List<AnnotationWithTopics>>

    @Transaction
    @Query(
        """
        SELECT * FROM annotations
        WHERE deletedAtMillis IS NULL AND createdAtMillis < :beforeMillis
        ORDER BY createdAtMillis DESC, id ASC
        LIMIT :limit
        """,
    )
    fun observeCreatedBefore(
        beforeMillis: Long,
        limit: Int,
    ): Flow<List<AnnotationWithTopics>>

    @Transaction
    @Query(
        """
        SELECT * FROM annotations
        WHERE bookId = :bookId AND deletedAtMillis IS NULL
        ORDER BY createdAtMillis ASC, id ASC
        LIMIT :limit OFFSET :offset
        """,
    )
    fun observeForBook(
        bookId: String,
        limit: Int,
        offset: Int,
    ): Flow<List<AnnotationWithTopics>>

    @Transaction
    @Query(
        """
        SELECT * FROM annotations
        WHERE deletedAtMillis IS NULL AND bookId IN (
            SELECT :bookId
            UNION
            SELECT sibling.id FROM books sibling
            JOIN books b ON b.workId = sibling.workId
            WHERE b.id = :bookId AND b.workId != ''
        )
        ORDER BY createdAtMillis ASC, id ASC
        """,
    )
    fun observeForWorkOf(bookId: String): Flow<List<AnnotationWithTopics>>

    @Transaction
    @Query(
        """
        SELECT a.* FROM annotations a
        WHERE a.deletedAtMillis IS NULL AND a.id IN (
            SELECT at.annotationId FROM annotation_topics at WHERE at.topicId = :topicId
        )
        ORDER BY a.createdAtMillis ASC, a.id ASC
        LIMIT :limit OFFSET :offset
        """,
    )
    fun observeForTopic(
        topicId: String,
        limit: Int,
        offset: Int,
    ): Flow<List<AnnotationWithTopics>>

    @Transaction
    @Query("SELECT * FROM annotations WHERE id = :id")
    suspend fun getWithTopics(id: String): AnnotationWithTopics?

    @Query("SELECT * FROM annotations WHERE id = :id")
    suspend fun get(id: String): AnnotationEntity?

    @Query("SELECT * FROM annotations WHERE id IN (:ids)")
    suspend fun getByIds(ids: List<String>): List<AnnotationEntity>

    @Transaction
    @Query(
        """
        SELECT * FROM annotations
        WHERE deletedAtMillis IS NULL AND id != :excludeId
          AND id IN (SELECT annotationId FROM annotation_topics WHERE topicId IN (:topicIds))
        ORDER BY createdAtMillis DESC, id ASC
        """,
    )
    suspend fun candidatesWithTopics(
        excludeId: String,
        topicIds: List<String>,
    ): List<AnnotationWithTopics>

    @Transaction
    @Query(
        """
        SELECT * FROM annotations
        WHERE deletedAtMillis IS NULL AND bookId = :bookId AND id != :excludeId
        ORDER BY createdAtMillis DESC, id ASC
        LIMIT :limit
        """,
    )
    suspend fun candidatesForBook(
        excludeId: String,
        bookId: String,
        limit: Int,
    ): List<AnnotationWithTopics>

    @Query("SELECT * FROM annotations WHERE bookId = :bookId AND deletedAtMillis IS NULL ORDER BY createdAtMillis ASC")
    suspend fun getAllForBook(bookId: String): List<AnnotationEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(annotation: AnnotationEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(annotations: List<AnnotationEntity>)

    @Query("DELETE FROM annotations WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("SELECT * FROM annotation_topics WHERE annotationId = :annotationId")
    suspend fun topicsOf(annotationId: String): List<AnnotationTopicEntity>

    @Query("SELECT * FROM annotation_topics WHERE annotationId IN (:annotationIds)")
    suspend fun topicLinksFor(annotationIds: List<String>): List<AnnotationTopicEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTopics(links: List<AnnotationTopicEntity>)

    @Query("DELETE FROM annotation_topics WHERE annotationId = :annotationId")
    suspend fun clearTopics(annotationId: String)

    @Query("DELETE FROM annotation_topics WHERE annotationId IN (:annotationIds)")
    suspend fun clearTopicsFor(annotationIds: List<String>)

    @Query("UPDATE annotation_topics SET topicId = :newTopicId WHERE annotationId = :annotationId AND topicId = :oldTopicId")
    suspend fun remapTopic(
        annotationId: String,
        oldTopicId: String,
        newTopicId: String,
    )

    @Query("UPDATE annotation_topics SET topicId = :newTopicId WHERE topicId = :oldTopicId")
    suspend fun remapTopicEverywhere(
        oldTopicId: String,
        newTopicId: String,
    )

    @Query("DELETE FROM annotation_topics WHERE topicId = :topicId")
    suspend fun clearTopicLinks(topicId: String)

    @Query(
        """
        SELECT DISTINCT a.* FROM annotations a
        JOIN annotation_topics at ON at.annotationId = a.id
        WHERE at.topicId = :topicId
        ORDER BY a.id ASC
        """,
    )
    suspend fun getLinkedToTopic(topicId: String): List<AnnotationEntity>

    @Query(
        """
        SELECT DISTINCT annotationId FROM annotation_topics
        WHERE topicId = :topicId
        ORDER BY annotationId ASC
        """,
    )
    suspend fun annotationIdsForTopic(topicId: String): List<String>

    @Query(
        """
        INSERT OR IGNORE INTO annotation_topics (annotationId, topicId)
        SELECT annotationId, :newTopicId FROM annotation_topics WHERE topicId = :oldTopicId
        """,
    )
    suspend fun copyTopicLinks(
        oldTopicId: String,
        newTopicId: String,
    )
}

@Dao
internal interface ProgressDao {
    @Query("SELECT * FROM progress WHERE bookId = :bookId")
    fun observe(bookId: String): Flow<ProgressEntity?>

    @Query("SELECT * FROM progress WHERE bookId = :bookId")
    suspend fun get(bookId: String): ProgressEntity?

    @Query("SELECT * FROM progress WHERE bookId IN (:ids)")
    suspend fun getByIds(ids: List<String>): List<ProgressEntity>

    @Query("SELECT * FROM progress ORDER BY updatedAtMillis DESC")
    fun observeAll(): Flow<List<ProgressEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(progress: ProgressEntity)

    @Query("DELETE FROM progress WHERE bookId = :bookId")
    suspend fun delete(bookId: String)
}

@Dao
internal interface LocalFileDao {
    @Query("SELECT * FROM local_files WHERE bookId = :bookId")
    fun observe(bookId: String): Flow<LocalFileEntity?>

    @Query("SELECT * FROM local_files WHERE bookId = :bookId")
    suspend fun get(bookId: String): LocalFileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(file: LocalFileEntity)

    @Query("DELETE FROM local_files WHERE bookId = :bookId")
    suspend fun delete(bookId: String)

    @Query("SELECT * FROM local_files ORDER BY bookId ASC")
    suspend fun getAll(): List<LocalFileEntity>

    @Query("SELECT * FROM local_files WHERE bookId IN (:ids)")
    suspend fun getByIds(ids: List<String>): List<LocalFileEntity>

    @Query("SELECT * FROM local_files WHERE state = 'DONE' AND needsRefresh = 1 ORDER BY bookId ASC")
    fun observeNeedingRefresh(): Flow<List<LocalFileEntity>>

    @Query("SELECT * FROM local_files WHERE state = 'DONE' AND needsRefresh = 1 ORDER BY bookId ASC")
    suspend fun getNeedingRefresh(): List<LocalFileEntity>

    @Query(
        """
        SELECT f.bookId AS bookId, b.title AS title, b.author AS author, b.coverVersion AS coverVersion,
               b.type AS type, b.format AS format,
               f.state AS state, f.bytes AS bytes, f.totalBytes AS totalBytes, f.version AS version,
               f.etag AS etag, f.localPath AS localPath, f.partialPath AS partialPath,
               f.failureReason AS failureReason, f.updatedAtMillis AS updatedAtMillis,
               f.needsRefresh AS needsRefresh
        FROM local_files f
        LEFT JOIN books b ON b.id = f.bookId
        WHERE f.state != 'NONE'
        ORDER BY CASE WHEN f.state = 'DONE' THEN 0 ELSE 1 END, b.title COLLATE NOCASE ASC, f.bookId ASC
        """,
    )
    fun observeAllWithBooks(): Flow<List<LocalFileWithBookRow>>

    @Query(
        """
        UPDATE local_files
        SET state = 'QUEUED', updatedAtMillis = :updatedAtMillis
        WHERE state = 'RUNNING'
        """,
    )
    suspend fun requeueRunning(updatedAtMillis: Long): Int

    @Query(
        """
        UPDATE local_files
        SET needsRefresh = 1, version = :version, failureReason = NULL, updatedAtMillis = :updatedAtMillis
        WHERE bookId = :bookId AND state = 'DONE'
        """,
    )
    suspend fun markNeedsRefresh(
        bookId: String,
        version: String?,
        updatedAtMillis: Long,
    ): Int

    @Query(
        """
        UPDATE local_files
        SET needsRefresh = 0, failureReason = NULL, updatedAtMillis = :updatedAtMillis
        WHERE bookId = :bookId
        """,
    )
    suspend fun clearNeedsRefresh(
        bookId: String,
        updatedAtMillis: Long,
    )

    @Query(
        """
        UPDATE local_files
        SET state = 'FAILED', failureReason = :reason, bytes = 0, updatedAtMillis = :updatedAtMillis
        WHERE state = 'RUNNING'
        """,
    )
    suspend fun failRunning(
        reason: String,
        updatedAtMillis: Long,
    ): Int
}

@Dao
internal interface LocalTrackDao {
    @Query("SELECT * FROM local_tracks WHERE bookId = :bookId ORDER BY trackIndex ASC")
    fun observeForBook(bookId: String): Flow<List<LocalTrackEntity>>

    @Query("SELECT * FROM local_tracks WHERE bookId = :bookId ORDER BY trackIndex ASC")
    suspend fun getForBook(bookId: String): List<LocalTrackEntity>

    @Query("SELECT * FROM local_tracks WHERE bookId = :bookId AND trackIndex = :trackIndex")
    suspend fun get(
        bookId: String,
        trackIndex: Int,
    ): LocalTrackEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(track: LocalTrackEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(tracks: List<LocalTrackEntity>)

    @Query("DELETE FROM local_tracks WHERE bookId = :bookId AND trackIndex = :trackIndex")
    suspend fun delete(
        bookId: String,
        trackIndex: Int,
    )

    @Query("DELETE FROM local_tracks WHERE bookId = :bookId")
    suspend fun deleteForBook(bookId: String)

    @Query("SELECT * FROM local_tracks ORDER BY bookId ASC, trackIndex ASC")
    suspend fun getAll(): List<LocalTrackEntity>

    @Query(
        """
        SELECT * FROM local_tracks
        WHERE state = 'DONE'
          AND NOT EXISTS (
              SELECT 1 FROM local_files f WHERE f.bookId = local_tracks.bookId AND f.state = 'DONE'
          )
        """,
    )
    suspend fun downloadedWithoutBookRow(): List<LocalTrackEntity>
}

@Dao
internal interface OutboxDao {
    @Query("SELECT * FROM outbox WHERE kind = :kind ORDER BY queuedAtMillis ASC, entityId ASC")
    suspend fun forKind(kind: String): List<OutboxEntity>

    @Query("SELECT * FROM outbox WHERE kind = :kind AND entityId = :entityId")
    suspend fun get(
        kind: String,
        entityId: String,
    ): OutboxEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: OutboxEntity)

    @Query("DELETE FROM outbox WHERE kind = :kind AND entityId = :entityId AND generation = :generation")
    suspend fun deleteIfGeneration(
        kind: String,
        entityId: String,
        generation: Long,
    ): Int

    @Query("DELETE FROM outbox WHERE kind = :kind AND entityId = :entityId")
    suspend fun delete(
        kind: String,
        entityId: String,
    )

    @Query("SELECT COUNT(*) FROM outbox")
    fun observeCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM outbox")
    suspend fun count(): Int
}

@Dao
internal interface WriteFailureDao {
    @Query("SELECT * FROM write_failures ORDER BY failedAtMillis DESC, entityId ASC")
    fun observeAll(): Flow<List<WriteFailureEntity>>

    @Query("SELECT * FROM write_failures WHERE entityId = :entityId ORDER BY failedAtMillis DESC, kind ASC")
    fun observeFor(entityId: String): Flow<List<WriteFailureEntity>>

    @Query("SELECT * FROM write_failures WHERE kind = :kind AND entityId = :entityId")
    suspend fun get(
        kind: String,
        entityId: String,
    ): WriteFailureEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(failure: WriteFailureEntity)

    @Query("DELETE FROM write_failures WHERE kind = :kind AND entityId = :entityId")
    suspend fun clear(
        kind: String,
        entityId: String,
    )

    @Query("DELETE FROM write_failures WHERE entityId = :entityId")
    suspend fun clearFor(entityId: String)

    @Query("DELETE FROM write_failures")
    suspend fun clearAll()
}

@Dao
internal interface SyncCursorDao {
    @Query("SELECT value FROM sync_cursors WHERE name = :name")
    suspend fun get(name: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(cursor: SyncCursorEntity)

    @Query("DELETE FROM sync_cursors WHERE name = :name")
    suspend fun delete(name: String)
}

@Dao
internal interface LibraryPageDao {
    @Query("SELECT * FROM library_pages")
    suspend fun getAll(): List<LibraryPageEntity>

    @Query("SELECT * FROM library_pages WHERE afterKey = :afterKey AND pageLimit = :pageLimit")
    suspend fun get(
        afterKey: String,
        pageLimit: Int,
    ): LibraryPageEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(page: LibraryPageEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(pages: List<LibraryPageEntity>)

    @Query("DELETE FROM library_pages")
    suspend fun clear()
}

@Dao
internal interface SearchDao {
    @Query("INSERT INTO books_fts(bookId, text) VALUES (:bookId, :text)")
    suspend fun insertBookFts(
        bookId: String,
        text: String,
    )

    @Query("DELETE FROM books_fts WHERE bookId = :bookId")
    suspend fun deleteBookFts(bookId: String)

    @Query("DELETE FROM books_fts WHERE bookId IN (:bookIds)")
    suspend fun deleteBookFtsFor(bookIds: List<String>)

    @Query("DELETE FROM books_fts")
    suspend fun clearBooksFts()

    @Query(
        """
        SELECT b.id, b.workId, b.type, b.title, b.author, b.subtitle, b.series, b.description,
               b.coverVersion, b.format, b.hasFile,
               EXISTS (SELECT 1 FROM local_files f WHERE f.bookId = b.id AND f.state = 'DONE') AS downloaded,
               b.readingStatus, b.progressPercent, b.location,
               b.lastReadAtMillis, b.favourite, b.rating
        FROM books b
        WHERE b.id IN (SELECT bookId FROM books_fts WHERE books_fts MATCH :match)
        ORDER BY b.title COLLATE NOCASE ASC
        LIMIT :limit
        """,
    )
    suspend fun searchBooks(
        match: String,
        limit: Int,
    ): List<BookSearchRow>

    @Query("INSERT INTO annotations_fts(annotationId, text) VALUES (:annotationId, :text)")
    suspend fun insertAnnotationFts(
        annotationId: String,
        text: String,
    )

    @Insert
    suspend fun insertAnnotationFtsAll(rows: List<AnnotationFtsEntity>)

    @Query("DELETE FROM annotations_fts WHERE annotationId IN (:annotationIds)")
    suspend fun deleteAnnotationFtsFor(annotationIds: List<String>)

    @Query("DELETE FROM annotations_fts WHERE annotationId = :annotationId")
    suspend fun deleteAnnotationFts(annotationId: String)

    @Query("DELETE FROM annotations_fts")
    suspend fun clearAnnotationsFts()

    @Query(
        """
        SELECT a.id, a.bookId, a.kind, a.selectedText, a.content, a.highlightColour,
               a.passageTitle, a.createdAtMillis, a.updatedAtMillis,
               a.contextBefore, a.contextAfter
        FROM annotations a
        WHERE a.deletedAtMillis IS NULL
          AND a.id IN (SELECT annotationId FROM annotations_fts WHERE annotations_fts MATCH :match)
        ORDER BY a.updatedAtMillis DESC
        LIMIT :limit
        """,
    )
    suspend fun searchAnnotations(
        match: String,
        limit: Int,
    ): List<AnnotationSearchRow>

    @Query("INSERT INTO topics_fts(topicId, text) VALUES (:topicId, :text)")
    suspend fun insertTopicFts(
        topicId: String,
        text: String,
    )

    @Query("DELETE FROM topics_fts WHERE topicId = :topicId")
    suspend fun deleteTopicFts(topicId: String)

    @Query("DELETE FROM topics_fts")
    suspend fun clearTopicsFts()

    @Query(
        """
        SELECT t.* FROM topics t
        WHERE t.deletedAtMillis IS NULL
          AND t.id IN (SELECT topicId FROM topics_fts WHERE topics_fts MATCH :match)
        ORDER BY t.name COLLATE NOCASE ASC
        LIMIT :limit
        """,
    )
    suspend fun searchTopics(
        match: String,
        limit: Int,
    ): List<TopicEntity>

    @Query(
        """
        SELECT b.id, b.workId, b.type, b.title, b.author, b.subtitle, b.series, b.description,
               b.coverVersion, b.format, b.hasFile,
               EXISTS (SELECT 1 FROM local_files f WHERE f.bookId = b.id AND f.state = 'DONE') AS downloaded,
               b.readingStatus, b.progressPercent, b.location,
               b.lastReadAtMillis, b.favourite, b.rating
        FROM books b
        ORDER BY b.title COLLATE NOCASE ASC
        """,
    )
    suspend fun allBooksForSearch(): List<BookSearchRow>

    @Query(
        """
        SELECT a.id, a.bookId, a.kind, a.selectedText, a.content, a.highlightColour,
               a.passageTitle, a.createdAtMillis, a.updatedAtMillis,
               a.contextBefore, a.contextAfter
        FROM annotations a
        WHERE a.deletedAtMillis IS NULL
        ORDER BY a.updatedAtMillis DESC, a.id ASC
        """,
    )
    suspend fun allAnnotationsForSearch(): List<AnnotationSearchRow>

    @Query("SELECT * FROM topics WHERE deletedAtMillis IS NULL ORDER BY name COLLATE NOCASE ASC")
    suspend fun allTopicsForSearch(): List<TopicEntity>
}

internal data class AnnotationSearchRow(
    val id: String,
    val bookId: String,
    val kind: String,
    val selectedText: String?,
    val content: String,
    val highlightColour: String?,
    val passageTitle: String?,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
    val contextBefore: String? = null,
    val contextAfter: String? = null,
)
