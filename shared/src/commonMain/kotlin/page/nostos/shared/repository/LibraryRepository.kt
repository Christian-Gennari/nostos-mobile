package page.nostos.shared.repository

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import page.nostos.shared.store.NostosDatabase
import page.nostos.shared.store.toBook
import page.nostos.shared.store.toCollection
import page.nostos.shared.store.toDownloadedBook
import page.nostos.shared.store.toDownloadedCollectionLink
import page.nostos.shared.store.toEntity
import page.nostos.shared.store.toInfo
import page.nostos.shared.store.toSummary
import page.nostos.shared.store.writeTransaction

/**
 * Reads the library from the local database: the home desk, the grid with
 * sort and filters, collections, and book detail with editions through
 * `work_id`. Every list is a light projection and a Flow.
 */
class LibraryRepository(
    private val db: NostosDatabase,
) {
    /** The book to continue and the other open books, newest first. */
    fun observeHomeDesk(limit: Int = 20): Flow<HomeDesk> =
        db.bookDao().observeDesk(limit.coerceIn(1, 100)).map { rows ->
            val summaries = rows.map { it.toSummary() }
            HomeDesk(current = summaries.firstOrNull(), open = summaries.drop(1))
        }

    /**
     * The library grid, light rows only, filtered and sorted in SQL. A
     * `limit` of zero or less returns every matching book.
     */
    fun observeLibrary(
        filter: LibraryFilter = LibraryFilter(),
        sort: LibrarySort = LibrarySort.Recent,
        limit: Int = -1,
        offset: Int = 0,
    ): Flow<List<BookSummary>> =
        db
            .bookDao()
            .observeLibrary(
                collectionId = filter.collectionId,
                type = filter.type?.wire,
                status = filter.status?.wire,
                downloaded = filter.downloaded?.let { if (it) 1 else 0 },
                sort = sort.name.uppercase(),
                limit = if (limit <= 0) -1 else limit,
                offset = offset.coerceAtLeast(0),
            ).map { rows -> rows.map { it.toSummary() } }

    /** How many books the phone has in total, regardless of any filter. */
    fun observeBookCount(): Flow<Int> = db.bookDao().observeCount()

    /** All collections, ordered by name. */
    fun observeCollections(): Flow<List<Collection>> = db.collectionDao().observeAll().map { rows -> rows.map { it.toCollection() } }

    /** Book detail with its other editions (same work id) and its collections. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeBookDetail(bookId: String): Flow<BookDetail?> =
        db
            .bookDao()
            .observe(bookId)
            .flatMapLatest { book ->
                if (book == null) {
                    flowOf(null)
                } else {
                    combine(
                        db.bookDao().observeEditions(book.workId, bookId),
                        db.collectionDao().observeAll(),
                        db.localFileDao().observe(bookId),
                    ) { editions, collections, file ->
                        val memberIds = db.bookCollectionDao().collectionsOf(bookId).toSet()
                        BookDetail(
                            book = book.toBook(),
                            editions = editions.map { it.toSummary() },
                            collections = collections.filter { it.id in memberIds }.map { it.toCollection() },
                            localFile = file?.toInfo(),
                        )
                    }
                }
            }

    /** The local file state of one book. */
    fun observeLocalFile(bookId: String): Flow<LocalFileInfo?> = db.localFileDao().observe(bookId).map { it?.toInfo() }

    /** Every local file row with light book metadata, for the downloads screen. */
    fun observeDownloads(): Flow<List<DownloadedBook>> =
        db.localFileDao().observeAllWithBooks().map { rows -> rows.map { it.toDownloadedBook() } }

    /** Downloaded files whose server fingerprint changed and need a refresh. */
    fun observeDownloadsNeedingRefresh(): Flow<List<LocalFileInfo>> =
        db.localFileDao().observeNeedingRefresh().map { rows -> rows.map { it.toInfo() } }

    /** The collection links of downloaded books, for collection removal actions. */
    fun observeDownloadedCollectionLinks(): Flow<List<DownloadedCollectionLink>> =
        db.bookCollectionDao().observeDownloadedLinks().map { rows -> rows.map { it.toDownloadedCollectionLink() } }

    /** Every local file row, for recovery on start. */
    suspend fun allLocalFiles(): List<LocalFileInfo> = db.localFileDao().getAll().map { it.toInfo() }

    /** The local file row of one book, read once. */
    suspend fun localFile(bookId: String): LocalFileInfo? = db.localFileDao().get(bookId)?.toInfo()

    /** Removes a local file row and its audio tracks after files were deleted, keeping metadata and notes. */
    suspend fun deleteLocalFile(bookId: String) {
        db.writeTransaction {
            db.localFileDao().delete(bookId)
            db.localTrackDao().deleteForBook(bookId)
        }
    }

    /** One book's full metadata, or null when it is not on this phone. */
    suspend fun book(bookId: String): Book? = db.bookDao().get(bookId)?.toBook()

    /** Every edition of a book's work (`workId`), excluding the book itself. */
    suspend fun editions(bookId: String): List<Book> {
        val book = db.bookDao().get(bookId) ?: return emptyList()
        return db.bookDao().getEditions(book.workId, bookId).map { it.toBook() }
    }

    /** The sibling edition of another type for the same work, if the library has one. */
    suspend fun siblingEdition(
        bookId: String,
        targetType: BookType,
    ): Book? {
        val book = db.bookDao().get(bookId) ?: return null
        return db.bookDao().findEditionOfType(book.workId, bookId, targetType.wire)?.toBook()
    }

    /** Alias of [siblingEdition] for callers asking for the sibling edition of a type. */
    suspend fun findSiblingEdition(
        bookId: String,
        targetType: BookType,
    ): Book? = siblingEdition(bookId, targetType)

    /** Audiobooks with a saved position, newest first, for Android Auto's Continue listening. */
    suspend fun audiobooksInProgress(limit: Int = 20): List<Book> =
        db.bookDao().audiobooksInProgress(limit.coerceIn(1, 100)).map { it.toBook() }

    /** Audiobooks whose files are downloaded on this phone, for Android Auto. */
    suspend fun downloadedAudiobooks(limit: Int = 100): List<Book> =
        db.bookDao().downloadedAudiobooks(limit.coerceIn(1, 200)).map { it.toBook() }

    /** Every audiobook with a server file, for browsing. */
    suspend fun allAudiobooks(): List<Book> = db.bookDao().allAudiobooks().map { it.toBook() }

    /** Puts interrupted running downloads back in the queue so they resume from `.part`. */
    suspend fun requeueInterruptedDownloads(nowMillis: Long): Int =
        db.writeTransaction {
            db.localFileDao().requeueRunning(nowMillis)
        }

    /**
     * Every book id in a collection and its nested child collections, so a
     * collection download or removal covers the whole tree.
     */
    suspend fun bookIdsForCollection(collectionId: String): List<String> {
        val collections = db.collectionDao().getAll()
        val byParent = collections.groupBy { collection -> collection.parentId?.takeIf { it.isNotBlank() } }
        val ids = linkedSetOf<String>()
        val pending = ArrayDeque<String>()
        pending += collectionId
        while (pending.isNotEmpty()) {
            val current = pending.removeFirst()
            if (!ids.add(current)) continue
            byParent[current].orEmpty().forEach { child -> pending += child.id }
        }
        if (ids.isEmpty()) return emptyList()
        return db.bookCollectionDao().bookIdsForCollections(ids.toList())
    }

    /** Saves a local file state (download queue). Not part of the server outbox. */
    suspend fun saveLocalFile(info: LocalFileInfo) {
        db.writeTransaction {
            db.localFileDao().upsert(info.toEntity())
        }
    }

    /**
     * Marks downloads that were running when the app stopped as failed, so
     * they never stay "running" after a restart.
     */
    suspend fun resetInterruptedDownloads(nowMillis: Long): Int =
        db.writeTransaction {
            db.localFileDao().failRunning(LocalFileFailureReasons.INTERRUPTED, nowMillis)
        }
}
