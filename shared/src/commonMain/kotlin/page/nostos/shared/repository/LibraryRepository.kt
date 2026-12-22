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
