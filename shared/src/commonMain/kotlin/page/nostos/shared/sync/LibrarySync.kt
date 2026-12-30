package page.nostos.shared.sync

import page.nostos.shared.protocol.CollectionsResult
import page.nostos.shared.protocol.LibraryBookDto
import page.nostos.shared.protocol.LibraryPageResult
import page.nostos.shared.protocol.NostosApi
import page.nostos.shared.protocol.NostosError
import page.nostos.shared.protocol.ProgressEntryDto
import page.nostos.shared.repository.CollectionPayloadOps
import page.nostos.shared.repository.CoverPayloadActions
import page.nostos.shared.repository.OpenBooks
import page.nostos.shared.repository.ReadingStatus
import page.nostos.shared.repository.decodeBookPatch
import page.nostos.shared.repository.decodeCollectionPayload
import page.nostos.shared.repository.decodeCoverPayload
import page.nostos.shared.repository.parseAudioSeconds
import page.nostos.shared.repository.workKeyOf
import page.nostos.shared.store.BookCollectionEntity
import page.nostos.shared.store.BookEntity
import page.nostos.shared.store.CollectionEntity
import page.nostos.shared.store.LibraryPageEntity
import page.nostos.shared.store.LocalFileEntity
import page.nostos.shared.store.LocalFileStates
import page.nostos.shared.store.NostosDatabase
import page.nostos.shared.store.OutboxKinds
import page.nostos.shared.store.ProgressEntity
import page.nostos.shared.store.SyncCursorEntity
import page.nostos.shared.store.bookIds
import page.nostos.shared.store.bookSearchText
import page.nostos.shared.store.effectiveNowMillis
import page.nostos.shared.store.encodeLibraryBookIds
import page.nostos.shared.store.fileFingerprint
import page.nostos.shared.store.toEntity
import page.nostos.shared.store.withBookPatch
import page.nostos.shared.store.withWorkPatch
import page.nostos.shared.store.writeTransaction
import page.nostos.shared.util.IsoTime
import page.nostos.shared.util.LocalClock

/**
 * Pulls the library snapshot and its collections with ETag reuse, and merges
 * server progress. Pending local writes win over the snapshot until the server
 * confirms them: a pending edit stays applied, a pending cover stays local and
 * a pending delete keeps the book hidden.
 */
internal class LibrarySync(
    private val db: NostosDatabase,
    private val clock: LocalClock,
    private val openBooks: OpenBooks = OpenBooks(),
    private val onProgress: (fetched: Int, total: Int?) -> Unit = { _, _ -> },
) {
    private data class FetchedLibraryPage(
        val afterKey: String,
        val pageLimit: Int,
        val etag: String?,
        val next: String?,
        val bookIds: List<String>,
        /** Null when the server answered 304. */
        val books: List<LibraryBookDto>?,
    )

    private data class FetchedLibrarySnapshot(
        val pages: List<FetchedLibraryPage>,
        val collections: CollectionsResult,
        val chainChanged: Boolean,
        val revision: String,
    )

    /** Fetches and applies a new snapshot when the library revision moved, or always when [force]. */
    suspend fun syncLibraryStep(
        api: NostosApi,
        force: Boolean = false,
    ): Boolean {
        val revision = api.libraryRevision()
        val stored = db.syncCursorDao().get(SyncEngine.CURSOR_LIBRARY_REVISION)
        if (!force && revision.isNotBlank() && revision == stored) return false

        repeat(SyncEngine.MAX_LIBRARY_ATTEMPTS) {
            val snapshot = fetchLibrarySnapshot(api) ?: return@repeat
            applyLibrarySnapshot(snapshot)
            return true
        }
        return false
    }

    private suspend fun fetchLibrarySnapshot(api: NostosApi): FetchedLibrarySnapshot? {
        onProgress(0, null)
        val limit = NostosApi.DEFAULT_LIBRARY_PAGE_LIMIT
        val cachedPages = db.libraryPageDao().getAll().associateBy { it.afterKey to it.pageLimit }
        val localBookIds = db.bookDao().allIds().toSet()
        val cachedBookIds = cachedPages.values.flatMap { it.bookIds() }
        val cacheValid =
            cachedPages.isNotEmpty() &&
                cachedBookIds.all { it in localBookIds }
        if (cachedPages.isNotEmpty() && !cacheValid) {
            // The local library was rebuilt or rows are missing: the tags no longer describe it.
            db.writeTransaction {
                db.libraryPageDao().clear()
                db.syncCursorDao().delete(SyncEngine.CURSOR_COLLECTIONS_ETAG)
            }
        }
        val pagesBefore = if (cacheValid) cachedPages else emptyMap()
        var chainChanged = false
        val collectionsEtag =
            if (cacheValid) {
                db.syncCursorDao().get(SyncEngine.CURSOR_COLLECTIONS_ETAG)
            } else {
                null
            }

        val fetched = mutableListOf<FetchedLibraryPage>()
        val visited = mutableSetOf<Pair<String, Int>>()
        var after: String? = null
        var firstRevision: String? = null
        var lastRevision = ""
        while (true) {
            val afterKey = after.orEmpty()
            val key = afterKey to limit
            if (!visited.add(key) || fetched.size >= SyncEngine.MAX_LIBRARY_PAGES) throw NostosError.MalformedAnswer()
            val cached = pagesBefore[key]
            val answer = api.libraryPage(after = after, limit = limit, ifNoneMatch = cached?.etag)
            val pageRevision =
                when (answer) {
                    is LibraryPageResult.Modified -> {
                        val next = answer.next
                        if (pagesBefore.isNotEmpty() && cached == null) chainChanged = true
                        if (cached != null && cached.next != next) chainChanged = true
                        fetched +=
                            FetchedLibraryPage(
                                afterKey = afterKey,
                                pageLimit = limit,
                                etag = answer.etag,
                                next = next,
                                bookIds = answer.books.map { it.id },
                                books = answer.books,
                            )
                        after = next
                        answer.revision
                    }

                    is LibraryPageResult.NotModified -> {
                        if (cached == null) throw NostosError.MalformedAnswer()
                        fetched +=
                            FetchedLibraryPage(
                                afterKey = afterKey,
                                pageLimit = limit,
                                etag = answer.etag ?: cached.etag,
                                next = cached.next,
                                bookIds = cached.bookIds(),
                                books = null,
                            )
                        after = cached.next
                        answer.revision
                    }
                }
            if (firstRevision == null) firstRevision = pageRevision
            lastRevision = pageRevision
            val fetchedBooks = fetched.sumOf { it.bookIds.size }
            onProgress(fetchedBooks, null)
            if (after == null) break
        }
        val totalBooks = fetched.sumOf { it.bookIds.size }
        onProgress(totalBooks, totalBooks)
        // A different set of page keys means the page chain changed.
        if (visited != pagesBefore.keys) chainChanged = true
        if (firstRevision != lastRevision) return null

        val collectionsAnswer = api.collections(ifNoneMatch = if (chainChanged) null else collectionsEtag)
        val collectionsRevision = collectionsAnswer.revision
        if (
            collectionsRevision.isNotBlank() &&
            lastRevision.isNotBlank() &&
            collectionsRevision != lastRevision
        ) {
            return null
        }

        return FetchedLibrarySnapshot(
            pages = fetched,
            collections = collectionsAnswer,
            chainChanged = chainChanged,
            revision = lastRevision.ifBlank { firstRevision.orEmpty() },
        )
    }

    private suspend fun applyLibrarySnapshot(snapshot: FetchedLibrarySnapshot) {
        val localNow = clock.nowMillis()
        val progressNow = db.effectiveNowMillis(clock)
        val modifiedBooks = snapshot.pages.flatMap { it.books.orEmpty() }
        val modifiedIds = modifiedBooks.map { it.id }.toSet()
        val presentIds = snapshot.pages.flatMap { it.bookIds }.toSet()
        db.writeTransaction {
            val oldIds = db.bookDao().allIds().toSet()
            val progressByBook = mutableMapOf<String, ProgressEntity>()
            for (chunk in modifiedIds.toList().chunked(400)) {
                db.progressDao().getByIds(chunk).forEach { progressByBook[it.bookId] = it }
            }
            // Keep when a book first entered this phone; new books start now.
            val addedAtByBook = mutableMapOf<String, Long>()
            for (chunk in modifiedIds.toList().chunked(400)) {
                db.bookDao().addedAtByIds(chunk).forEach { addedAtByBook[it.id] = it.addedAtMillis }
            }
            val previousBooksById = mutableMapOf<String, BookEntity>()
            for (chunk in modifiedIds.toList().chunked(400)) {
                db.bookDao().getByIds(chunk).forEach { previousBooksById[it.id] = it }
            }
            val localFilesById = mutableMapOf<String, LocalFileEntity>()
            for (chunk in modifiedIds.toList().chunked(400)) {
                db.localFileDao().getByIds(chunk).forEach { localFilesById[it.bookId] = it }
            }

            val pendingEditRows = db.outboxDao().forKind(OutboxKinds.BOOK_EDIT)
            val pendingPatches =
                pendingEditRows.mapNotNull { row ->
                    decodeBookPatch(row.payload)?.let { row.entityId to it }
                }
            val pendingPatchesByBook = pendingPatches.toMap()
            val pendingWorkKeyByBook =
                pendingPatches.associate { (bookId, _) ->
                    bookId to
                        (previousBooksById[bookId] ?: db.bookDao().get(bookId))?.let { book ->
                            workKeyOf(book.workId, book.id)
                        }
                }
            val pendingDeleteIds =
                db
                    .outboxDao()
                    .forKind(OutboxKinds.BOOK_DELETE)
                    .map { it.entityId }
                    .toSet()
            val pendingCoverRows = db.outboxDao().forKind(OutboxKinds.COVER).associateBy { it.entityId }
            val pendingCollectionOps =
                db
                    .outboxDao()
                    .forKind(OutboxKinds.COLLECTION)
                    .associate { row ->
                        row.entityId to
                            (decodeCollectionPayload(row.payload)?.op ?: CollectionPayloadOps.UPDATE)
                    }
            val pendingDeletedCollections =
                pendingCollectionOps.filterValues { it == CollectionPayloadOps.DELETE }.keys
            val localCollectionsBefore = db.collectionDao().getAll().associateBy { it.id }

            when (val collections = snapshot.collections) {
                is CollectionsResult.Modified -> {
                    val merged = linkedMapOf<String, CollectionEntity>()
                    for (dto in collections.collections) {
                        if (dto.id in pendingDeletedCollections) continue
                        merged[dto.id] = CollectionEntity(dto.id, dto.name, dto.parentId)
                    }
                    for ((id, op) in pendingCollectionOps) {
                        if (op == CollectionPayloadOps.DELETE) {
                            merged.remove(id)
                            continue
                        }
                        val local = localCollectionsBefore[id]
                        if (local != null) {
                            merged[id] = local
                        } else {
                            merged.remove(id)
                        }
                    }
                    db.collectionDao().clear()
                    if (merged.isNotEmpty()) {
                        db.collectionDao().upsertAll(merged.values.toList())
                    }
                    val etag = collections.etag
                    if (etag.isNullOrBlank()) {
                        db.syncCursorDao().delete(SyncEngine.CURSOR_COLLECTIONS_ETAG)
                    } else {
                        db.syncCursorDao().put(SyncCursorEntity(SyncEngine.CURSOR_COLLECTIONS_ETAG, etag, localNow))
                    }
                }

                is CollectionsResult.NotModified -> {
                    // The local collections already match the server list.
                }
            }

            val entityById = linkedMapOf<String, BookEntity>()
            val linksByBook = mutableMapOf<String, List<String>>()
            for (dto in modifiedBooks) {
                if (dto.id in pendingDeleteIds) continue
                val existingProgress = progressByBook[dto.id]
                val wireLastRead = IsoTime.parseOrNull(dto.lastReadAt)
                val mergedProgress =
                    when {
                        wireLastRead != null -> {
                            mergeServerProgress(
                                bookId = dto.id,
                                locator = dto.location.orEmpty(),
                                percent = dto.progressPercent.toDouble(),
                                readingStatus = dto.readingStatus,
                                serverTime = wireLastRead,
                                hasUnsentProgress =
                                    db.outboxDao().get(OutboxKinds.PROGRESS, dto.id) != null,
                            )
                        }

                        existingProgress != null &&
                            existingProgress.serverUpdatedAtMillis != null &&
                            !openBooks.isOpen(dto.id) &&
                            db.outboxDao().get(OutboxKinds.PROGRESS, dto.id) == null -> {
                            // Start over on the web clears last_read_at. Reset
                            // a previously confirmed local row to unread.
                            val reset =
                                existingProgress.copy(
                                    locator = "",
                                    percent = 0.0,
                                    readingStatus = ReadingStatus.Unread.wire,
                                    updatedAtMillis = progressNow,
                                    serverUpdatedAtMillis = null,
                                    remoteLocator = null,
                                    remotePercent = null,
                                    remoteReadingStatus = null,
                                    remoteUpdatedAtMillis = null,
                                    positionSeconds = null,
                                )
                            db.progressDao().upsert(reset)
                            reset
                        }

                        else -> {
                            existingProgress
                        }
                    }
                var entity =
                    dto.toEntity(localProgress = mergedProgress).copy(
                        addedAtMillis = addedAtByBook[dto.id]?.takeIf { it > 0L } ?: localNow,
                    )
                val workKey = workKeyOf(entity.workId, entity.id)
                for ((targetId, patch) in pendingPatches) {
                    if (targetId == dto.id) {
                        entity = entity.withBookPatch(patch, progressNow)
                    } else if (pendingWorkKeyByBook[targetId] == workKey) {
                        entity = entity.withWorkPatch(patch)
                    }
                }
                val coverRow = pendingCoverRows[dto.id]
                if (coverRow != null) {
                    when (decodeCoverPayload(coverRow.payload)?.action) {
                        CoverPayloadActions.REMOVE -> {
                            entity = entity.copy(coverVersion = null)
                        }

                        CoverPayloadActions.UPLOAD -> {
                            entity =
                                entity.copy(
                                    coverVersion = previousBooksById[dto.id]?.coverVersion ?: entity.coverVersion,
                                )
                        }
                    }
                }
                val ownPatch = pendingPatchesByBook[dto.id]
                linksByBook[dto.id] =
                    (ownPatch?.collectionIds ?: dto.collectionIds)
                        .filter { it !in pendingDeletedCollections }
                        .distinct()
                entityById[dto.id] = entity
            }
            val entities = entityById.values.toList()
            if (entities.isNotEmpty()) {
                db.bookDao().upsertAll(entities)
                // A downloaded file whose server file changed is marked for a
                // background refresh. Notes, progress and the outbox stay untouched.
                for (entity in entities) {
                    val localFile = localFilesById[entity.id] ?: continue
                    if (localFile.state != LocalFileStates.DONE) continue
                    if (!entity.hasFile) continue
                    val fingerprint = entity.fileFingerprint()
                    val previousFingerprint = previousBooksById[entity.id]?.fileFingerprint()
                    val serverChanged = previousBooksById[entity.id] == null || previousFingerprint != fingerprint
                    if (
                        fingerprint != null &&
                        serverChanged &&
                        fingerprint != localFile.version
                    ) {
                        db
                            .localFileDao()
                            .markNeedsRefresh(entity.id, fingerprint, localNow)
                    }
                }
                for (chunk in modifiedIds.toList().chunked(400)) {
                    db.bookCollectionDao().deleteForBooks(chunk)
                    db.searchDao().deleteBookFtsFor(chunk)
                }
                val links =
                    linksByBook.flatMap { (bookId, collectionIds) ->
                        collectionIds.map { collectionId ->
                            BookCollectionEntity(bookId, collectionId)
                        }
                    }
                if (links.isNotEmpty()) db.bookCollectionDao().insertAll(links)
                for (entity in entities) {
                    db
                        .searchDao()
                        .insertBookFts(
                            entity.id,
                            bookSearchText(
                                entity.title,
                                entity.author,
                                entity.subtitle,
                                entity.series,
                                entity.description,
                            ),
                        )
                }
            }
            for (deletedId in pendingDeleteIds) {
                db.bookDao().deleteById(deletedId)
                db.bookCollectionDao().deleteForBook(deletedId)
                db.searchDao().deleteBookFts(deletedId)
            }

            for (missing in oldIds - presentIds) {
                db.bookDao().deleteById(missing)
                db.bookCollectionDao().deleteForBooks(listOf(missing))
                db.searchDao().deleteBookFts(missing)
            }

            val cacheRows =
                snapshot.pages.mapNotNull { cachedPage ->
                    val etag = cachedPage.etag?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    LibraryPageEntity(
                        afterKey = cachedPage.afterKey,
                        pageLimit = cachedPage.pageLimit,
                        etag = etag,
                        next = cachedPage.next,
                        bookIdsCsv = encodeLibraryBookIds(cachedPage.bookIds),
                    )
                }
            if (snapshot.chainChanged) db.libraryPageDao().clear()
            if (cacheRows.isNotEmpty()) db.libraryPageDao().upsertAll(cacheRows)
            if (snapshot.revision.isNotBlank()) {
                db
                    .syncCursorDao()
                    .put(SyncCursorEntity(SyncEngine.CURSOR_LIBRARY_REVISION, snapshot.revision, localNow))
            }
        }
    }

    /** Applies one pushed or pulled progress entry to the local progress row and book summary. */
    suspend fun applyProgressEntry(
        entry: ProgressEntryDto,
        serverTime: Long,
        hasUnsentProgress: Boolean,
    ) {
        val status = readingStatusOf(entry.readingStatus, entry.percent, entry.locator)
        val clamped = entry.percent.coerceIn(0.0, 100.0)
        val existing = db.progressDao().get(entry.bookId)
        val merged =
            mergedProgress(
                bookId = entry.bookId,
                existing = existing,
                locator = entry.locator,
                percent = clamped,
                readingStatus = status,
                serverTime = serverTime,
                directApply = !openBooks.isOpen(entry.bookId) && !hasUnsentProgress,
                positionSeconds = entry.positionSeconds ?: entry.audioSeconds,
                playbackRate = entry.playbackRate,
            )
        if (merged == existing) return
        db.progressDao().upsert(merged)
        if (existing == null || progressSummaryDiffers(existing, merged)) {
            updateBookProgress(entry.bookId, merged)
        }
    }

    private fun progressSummaryDiffers(
        first: ProgressEntity,
        second: ProgressEntity,
    ): Boolean =
        first.locator != second.locator ||
            first.percent != second.percent ||
            first.readingStatus != second.readingStatus ||
            first.updatedAtMillis != second.updatedAtMillis

    private suspend fun updateBookProgress(
        bookId: String,
        progress: ProgressEntity,
    ) {
        val book = db.bookDao().get(bookId) ?: return
        val status = ReadingStatus.fromWire(progress.readingStatus)
        if (status == ReadingStatus.Unread) {
            db.bookDao().updateProgressSummary(bookId, ReadingStatus.Unread.wire, 0.0, null, null, null)
        } else {
            val finishedAt =
                if (status == ReadingStatus.Finished) {
                    book.finishedAtMillis ?: progress.updatedAtMillis
                } else {
                    null
                }
            db
                .bookDao()
                .updateProgressSummary(
                    bookId = bookId,
                    readingStatus = status.wire,
                    percent = progress.percent,
                    location = progress.locator.ifEmpty { null },
                    lastReadAtMillis = progress.updatedAtMillis,
                    finishedAtMillis = finishedAt,
                )
        }
    }

    private suspend fun mergeServerProgress(
        bookId: String,
        locator: String,
        percent: Double,
        readingStatus: String,
        serverTime: Long,
        hasUnsentProgress: Boolean,
        positionSeconds: Double? = null,
        playbackRate: Double? = null,
    ): ProgressEntity {
        val existing = db.progressDao().get(bookId)
        val status = ReadingStatus.fromWire(readingStatus).wire
        val clamped = percent.coerceIn(0.0, 100.0)
        val merged =
            mergedProgress(
                bookId = bookId,
                existing = existing,
                locator = locator,
                percent = clamped,
                readingStatus = status,
                serverTime = serverTime,
                directApply = !openBooks.isOpen(bookId) && !hasUnsentProgress,
                positionSeconds = positionSeconds,
                playbackRate = playbackRate,
            )
        if (merged != existing) db.progressDao().upsert(merged)
        return merged
    }

    private fun readingStatusOf(
        wire: String?,
        percent: Double,
        locator: String,
    ): String {
        wire?.let { return ReadingStatus.fromWire(it).wire }
        return when {
            percent >= 100.0 -> ReadingStatus.Finished.wire
            percent > 0.0 || locator.isNotBlank() -> ReadingStatus.Reading.wire
            else -> ReadingStatus.Unread.wire
        }
    }
}

internal fun mergedProgress(
    bookId: String,
    existing: ProgressEntity?,
    locator: String,
    percent: Double,
    readingStatus: String,
    serverTime: Long,
    directApply: Boolean,
    positionSeconds: Double? = null,
    playbackRate: Double? = null,
): ProgressEntity {
    val incomingSeconds = positionSeconds ?: parseAudioSeconds(locator)
    if (existing == null) {
        return ProgressEntity(
            bookId = bookId,
            locator = locator,
            percent = percent,
            readingStatus = readingStatus,
            updatedAtMillis = serverTime,
            serverUpdatedAtMillis = serverTime,
            positionSeconds = incomingSeconds,
            playbackRate = playbackRate,
        )
    }
    return when {
        serverTime > existing.updatedAtMillis -> {
            if (directApply) {
                val remoteNewer = existing.remoteUpdatedAtMillis != null && existing.remoteUpdatedAtMillis > serverTime
                existing.copy(
                    locator = locator,
                    percent = percent,
                    readingStatus = readingStatus,
                    updatedAtMillis = serverTime,
                    serverUpdatedAtMillis = serverTime,
                    remoteLocator = if (remoteNewer) existing.remoteLocator else null,
                    remotePercent = if (remoteNewer) existing.remotePercent else null,
                    remoteReadingStatus = if (remoteNewer) existing.remoteReadingStatus else null,
                    remoteUpdatedAtMillis = if (remoteNewer) existing.remoteUpdatedAtMillis else null,
                    positionSeconds = incomingSeconds ?: existing.positionSeconds,
                    playbackRate = playbackRate ?: existing.playbackRate,
                )
            } else {
                // The book is open (or has unsent local progress): offer
                // the newer position, never apply it under the reader.
                existing.copy(
                    remoteLocator = locator,
                    remotePercent = percent,
                    remoteReadingStatus = readingStatus,
                    remoteUpdatedAtMillis = serverTime,
                )
            }
        }

        serverTime < existing.updatedAtMillis -> {
            // Local is newer; keep it.
            existing
        }

        else -> {
            val remoteNewer = existing.remoteUpdatedAtMillis != null && existing.remoteUpdatedAtMillis > serverTime
            existing.copy(
                locator = locator,
                percent = percent,
                readingStatus = readingStatus,
                updatedAtMillis = serverTime,
                serverUpdatedAtMillis = serverTime,
                remoteLocator = if (remoteNewer) existing.remoteLocator else null,
                remotePercent = if (remoteNewer) existing.remotePercent else null,
                remoteReadingStatus = if (remoteNewer) existing.remoteReadingStatus else null,
                remoteUpdatedAtMillis = if (remoteNewer) existing.remoteUpdatedAtMillis else null,
                positionSeconds = incomingSeconds ?: existing.positionSeconds,
                playbackRate = playbackRate ?: existing.playbackRate,
            )
        }
    }
}

/** Forgets the stored revision and page tags so the next sync pulls every page again. */
internal suspend fun NostosDatabase.invalidateLibraryCache() {
    syncCursorDao().delete(SyncEngine.CURSOR_LIBRARY_REVISION)
    syncCursorDao().delete(SyncEngine.CURSOR_COLLECTIONS_ETAG)
    libraryPageDao().clear()
}
