package page.nostos.shared.repository

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import page.nostos.shared.repository.LibraryCounts
import page.nostos.shared.store.BookFinishedRow
import page.nostos.shared.store.BookSummaryRow
import page.nostos.shared.store.LibraryCountsRow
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
    /** The book to continue and the other open books, newest first, one entry per work. */
    fun observeHomeDesk(limit: Int = 20): Flow<HomeDesk> =
        db.bookDao().observeDesk().map { rows ->
            val summaries =
                rows
                    .groupBy { workKeyOf(it.workId, it.id) }
                    .values
                    .map { members -> members.toWorkSummary(members.minWith(deskEditionComparator)) }
                    .sortedWith(
                        compareBy<BookSummary> { it.lastReadAtMillis == null }
                            .thenByDescending { it.lastReadAtMillis ?: 0L }
                            .thenBy { it.id },
                    ).take(limit.coerceIn(1, 100))
            HomeDesk(current = summaries.firstOrNull(), open = summaries.drop(1))
        }

    /**
     * The library grid, light rows only, filtered in SQL and collapsed by
     * work id. A `limit` of zero or less returns every matching work.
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
                favourite = filter.favourites?.let { if (it) 1 else 0 },
                unsorted = filter.unsorted?.let { if (it) 1 else 0 },
                format =
                    filter.format
                        ?.trim()
                        ?.lowercase()
                        ?.takeIf { it.isNotEmpty() },
            ).map { rows ->
                val collapsed =
                    rows
                        .groupBy { workKeyOf(it.workId, it.id) }
                        .values
                        .map { members ->
                            val primary = members.minWith(primaryEditionComparator)
                            CollapsedWork(
                                summary = members.toWorkSummary(primary),
                                maxLastReadAtMillis =
                                    members.maxOfOrNull { it.lastReadAtMillis ?: Long.MIN_VALUE }?.takeIf {
                                        it != Long.MIN_VALUE
                                    },
                                maxAddedAtMillis = members.maxOf { it.addedAtMillis },
                                maxFinishedAtMillis =
                                    members.maxOfOrNull { it.finishedAtMillis ?: Long.MIN_VALUE }?.takeIf {
                                        it != Long.MIN_VALUE
                                    },
                            )
                        }.sortedWith(librarySortComparator(sort))
                val start = offset.coerceAtLeast(0)
                val paged = collapsed.drop(start)
                val limited = if (limit > 0) paged.take(limit) else paged
                limited.map { it.summary }
            }

    /**
     * Every edition on its own, in no promised order. [observeLibrary] keeps one
     * edition per work, so a lookup by book id (a note's or an entry's book)
     * must read this list, or the other editions have no title.
     */
    fun observeAllEditions(): Flow<List<BookSummary>> =
        db
            .bookDao()
            .observeLibrary(
                collectionId = null,
                type = null,
                status = null,
                downloaded = null,
                favourite = null,
                unsorted = null,
                format = null,
            ).map { rows -> rows.map { it.toSummary() } }

    /** How many distinct works the phone has in total, regardless of any filter. */
    fun observeBookCount(): Flow<Int> = db.bookDao().observeCount()

    /**
     * All local book ids whose work is currently finished, offline from Room.
     * Includes every sibling edition id of a finished work so reading-list entries
     * linked to any edition reflect completion.
     */
    fun observeFinishedBookIds(): Flow<Set<String>> =
        db.bookDao().observeFinishedRows().map { rows ->
            rows
                .groupBy { workKeyOf(it.workId, it.id) }
                .values
                .asSequence()
                .filter(::isWorkFinished)
                .flatMap { members -> members.asSequence().map { it.id } }
                .toSet()
        }

    /**
     * For every edition without a cover whose work has one: the sibling cover
     * to show, by book id. A book-shaped cover is preferred to an audiobook's,
     * which is usually square; then the id decides. The web app uses the same
     * rule (`borrowedCoverUrl` in cover-url.ts).
     */
    fun observeBorrowedCovers(): Flow<Map<String, CoverSource>> =
        db
            .bookDao()
            .observeCoverLendingRows()
            .distinctUntilChanged()
            .map { rows ->
                rows
                    .groupBy { it.workId }
                    .values
                    .flatMap { members ->
                        val (covered, bare) = members.partition { !it.coverVersion.isNullOrBlank() }
                        val lender =
                            covered.minWithOrNull(
                                compareBy({ BookType.fromWire(it.type) == BookType.Audiobook }, { it.id }),
                            ) ?: return@flatMap emptyList()
                        val source = CoverSource(lender.id, lender.coverVersion.orEmpty())
                        bare.map { it.id to source }
                    }.toMap()
            }

    /** Counts of distinct works per reading state, favourite, collection state and type. */
    fun observeCounts(): Flow<LibraryCounts> =
        combine(
            db.bookDao().observeCounts(),
            db.bookCollectionDao().observeWorkCounts(),
        ) { row, collectionRows ->
            row.toCounts(collectionRows.associate { it.collectionId to it.workCount })
        }

    /** One snapshot of the library counts. */
    suspend fun counts(): LibraryCounts = observeCounts().first()

    /** All collections, ordered by name. */
    fun observeCollections(): Flow<List<Collection>> = db.collectionDao().observeAll().map { rows -> rows.map { it.toCollection() } }

    /** The collection ids one book is directly in. */
    fun observeBookCollectionIds(bookId: String): Flow<List<String>> = db.bookCollectionDao().observeCollectionIds(bookId)

    /** One collection's record, or null when it is not on this phone. */
    suspend fun collection(collectionId: String): Collection? = db.collectionDao().get(collectionId)?.toCollection()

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

private data class CollapsedWork(
    val summary: BookSummary,
    val maxLastReadAtMillis: Long?,
    val maxAddedAtMillis: Long,
    val maxFinishedAtMillis: Long?,
)

private fun LibraryCountsRow.toCounts(collectionCounts: Map<String, Int>): LibraryCounts =
    LibraryCounts(
        all = allCount,
        notStarted = notStarted,
        reading = reading,
        favourites = favourites,
        finished = finished,
        unsorted = unsorted,
        audiobooks = audiobooks,
        ebooks = ebooks,
        pdfs = pdfs,
        physical = physical,
        collections = collectionCounts,
    )

/** The shared key of editions of one work; a blank work id leaves the edition alone. */
internal fun workKeyOf(
    workId: String,
    id: String,
): String = workId.takeIf { it.isNotBlank() } ?: id

private fun isEditionFinished(row: BookFinishedRow): Boolean =
    ReadingStatus.fromWire(row.readingStatus) == ReadingStatus.Finished || row.finishedAtMillis != null

private fun hasReadingProgress(row: BookFinishedRow): Boolean =
    (row.progressPercent.isFinite() && row.progressPercent > 0.0) || !row.location.isNullOrBlank()

private fun isWorkFinished(members: List<BookFinishedRow>): Boolean {
    if (members.none(::isEditionFinished)) return false
    val latestFinishedAtMillis = members.mapNotNull { it.finishedAtMillis }.maxOrNull() ?: return true
    return members.none { row ->
        !isEditionFinished(row) &&
            hasReadingProgress(row) &&
            row.lastReadAtMillis != null &&
            row.lastReadAtMillis > latestFinishedAtMillis
    }
}

private fun List<BookSummaryRow>.toWorkSummary(primary: BookSummaryRow): BookSummary {
    val present = mapTo(mutableSetOf()) { BookType.fromWire(it.type) }
    val editionTypes = BookType.entries.filter { it in present }
    return primary.toSummary().copy(
        editionCount = size,
        editionTypes = editionTypes.ifEmpty { listOf(BookType.fromWire(primary.type)) },
    )
}

private fun editionPriority(type: BookType): Int =
    when (type) {
        BookType.Ebook -> 0
        BookType.Audiobook -> 1
        BookType.Physical -> 2
    }

private val primaryEditionComparator: Comparator<BookSummaryRow> =
    Comparator { a, b ->
        val aLast = a.lastReadAtMillis
        val bLast = b.lastReadAtMillis
        when {
            aLast != null && bLast != null && aLast != bLast -> return@Comparator bLast.compareTo(aLast)
            aLast != null && bLast == null -> return@Comparator -1
            aLast == null && bLast != null -> return@Comparator 1
        }
        val aProgress = a.progressPercent.takeIf { it.isFinite() && it > 0.0 } ?: 0.0
        val bProgress = b.progressPercent.takeIf { it.isFinite() && it > 0.0 } ?: 0.0
        if (aProgress != bProgress) return@Comparator bProgress.compareTo(aProgress)
        if (a.downloaded != b.downloaded) return@Comparator if (a.downloaded) -1 else 1
        if (a.hasFile != b.hasFile) return@Comparator if (a.hasFile) -1 else 1
        val aType = editionPriority(BookType.fromWire(a.type))
        val bType = editionPriority(BookType.fromWire(b.type))
        if (aType != bType) return@Comparator aType.compareTo(bType)
        a.id.compareTo(b.id)
    }

private val deskEditionComparator: Comparator<BookSummaryRow> =
    Comparator { a, b ->
        val aLast = a.lastReadAtMillis
        val bLast = b.lastReadAtMillis
        when {
            aLast != null && bLast != null && aLast != bLast -> return@Comparator bLast.compareTo(aLast)
            aLast != null && bLast == null -> return@Comparator -1
            aLast == null && bLast != null -> return@Comparator 1
        }
        a.id.compareTo(b.id)
    }

private fun librarySortComparator(sort: LibrarySort): Comparator<CollapsedWork> =
    when (sort) {
        LibrarySort.Title -> {
            compareBy<CollapsedWork>({ it.summary.title.lowercase() }, { it.summary.id })
        }

        LibrarySort.Author -> {
            compareBy<CollapsedWork>(
                {
                    it.summary.author
                        .orEmpty()
                        .lowercase()
                },
                { it.summary.title.lowercase() },
                { it.summary.id },
            )
        }

        LibrarySort.Recent -> {
            compareBy<CollapsedWork> { it.maxLastReadAtMillis == null }
                .thenByDescending { it.maxLastReadAtMillis ?: Long.MIN_VALUE }
                .thenBy { it.summary.title.lowercase() }
                .thenBy { it.summary.id }
        }

        LibrarySort.Added -> {
            compareByDescending<CollapsedWork> { it.maxAddedAtMillis }
                .thenBy { it.summary.title.lowercase() }
                .thenBy { it.summary.id }
        }

        LibrarySort.RecentlyFinished -> {
            compareBy<CollapsedWork> { it.maxFinishedAtMillis == null }
                .thenByDescending { it.maxFinishedAtMillis ?: Long.MIN_VALUE }
                .thenBy { it.summary.title.lowercase() }
                .thenBy { it.summary.id }
        }

        LibrarySort.HighestRated -> {
            compareByDescending<CollapsedWork> { it.summary.rating }
                .thenBy { it.summary.title.lowercase() }
                .thenBy { it.summary.id }
        }
    }
