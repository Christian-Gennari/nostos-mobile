package page.nostos.shared.repository

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import page.nostos.shared.protocol.NostosApi
import page.nostos.shared.protocol.NostosError
import page.nostos.shared.store.BookCollectionEntity
import page.nostos.shared.store.BookEntity
import page.nostos.shared.store.CollectionEntity
import page.nostos.shared.store.NostosDatabase
import page.nostos.shared.store.OutboxKinds
import page.nostos.shared.store.bookSearchText
import page.nostos.shared.store.effectiveNowMillis
import page.nostos.shared.store.enqueue
import page.nostos.shared.store.toModel
import page.nostos.shared.store.withBookPatch
import page.nostos.shared.store.withWorkPatch
import page.nostos.shared.store.writeTransaction
import page.nostos.shared.sync.LibrarySync
import page.nostos.shared.sync.invalidateLibraryCache
import page.nostos.shared.util.IsoTime
import page.nostos.shared.util.LocalClock
import page.nostos.shared.util.UuidV7
import page.nostos.shared.util.deleteFilePath
import page.nostos.shared.util.readFileBytes
import kotlin.random.Random

/**
 * Offline-first edits of books, covers and collections. Every queued change
 * writes Room and its outbox row in one transaction, so a kill loses nothing
 * and repeated edits merge into one pending row.
 *
 * Editions link, unlink and suggestions need the network and refresh the
 * library snapshot afterwards; they never use the outbox.
 */
class BookEditRepository(
    private val db: NostosDatabase,
    private val clock: LocalClock = LocalClock.System,
    private val random: Random = Random.Default,
    private val apiProvider: () -> NostosApi? = { null },
    private val openBooks: OpenBooks = OpenBooks(),
) {
    private val features = ServerFeatures(db)

    /** Refused queued writes, newest first, until the screen dismisses them. */
    fun observeFailures(): Flow<List<LibraryWriteFailure>> =
        db.writeFailureDao().observeAll().map { rows -> rows.mapNotNull { it.toModel() } }

    /** Refused queued writes for one book or collection id. */
    fun observeFailuresFor(entityId: String): Flow<List<LibraryWriteFailure>> =
        db.writeFailureDao().observeFor(entityId).map { rows -> rows.mapNotNull { it.toModel() } }

    /** Dismisses one stored write failure. */
    suspend fun clearFailure(
        kind: LibraryWriteKind,
        entityId: String,
    ) {
        db.writeTransaction { db.writeFailureDao().clear(kind.wire, entityId) }
    }

    /** Dismisses every stored write failure for one book or collection id. */
    suspend fun clearFailuresFor(entityId: String) {
        db.writeTransaction { db.writeFailureDao().clearFor(entityId) }
    }

    /** The merged patch waiting in the outbox for [bookId], if any. */
    suspend fun pendingPatch(bookId: String): BookPatch? = decodeBookPatch(db.outboxDao().get(OutboxKinds.BOOK_EDIT, bookId)?.payload)

    /**
     * Applies [patch] to the local book (and work-wide rating, favourite and
     * review to every local edition) and merges it into the pending outbox patch.
     */
    suspend fun editBook(
        bookId: String,
        patch: BookPatch,
    ): LibraryWriteResult {
        if (!features.supports(ServerFeatures.BOOK_EDIT)) {
            return LibraryWriteResult.Unsupported(ServerFeatures.BOOK_EDIT)
        }
        if (!patch.hasChanges) return LibraryWriteResult.Invalid("Nothing to change")
        patch.title?.let { title ->
            if (title.isBlank()) return LibraryWriteResult.Invalid("A book needs a title")
        }
        patch.rating?.let { rating ->
            if (rating !in 0..5) return LibraryWriteResult.Invalid("Rating must be between 0 and 5")
        }
        patch.editionRating?.let { rating ->
            if (rating !in 0..5) return LibraryWriteResult.Invalid("Edition rating must be between 0 and 5")
        }
        return db.writeTransaction {
            editBookLocked(bookId, patch, db.effectiveNowMillis(clock))
        }
    }

    private suspend fun editBookLocked(
        bookId: String,
        patch: BookPatch,
        now: Long,
    ): LibraryWriteResult {
        val book = db.bookDao().get(bookId) ?: return LibraryWriteResult.Invalid("Unknown book")
        if (db.outboxDao().get(OutboxKinds.BOOK_DELETE, bookId) != null) {
            return LibraryWriteResult.Invalid("Book is being deleted")
        }
        val existingPatch = decodeBookPatch(db.outboxDao().get(OutboxKinds.BOOK_EDIT, bookId)?.payload)
        val merged = (existingPatch ?: BookPatch()).merge(patch)
        val editions =
            if (book.workId.isBlank()) {
                listOf(book)
            } else {
                db.bookDao().getByWorkId(book.workId).ifEmpty { listOf(book) }
            }
        val touchesWork = patch.rating != null || patch.favourite != null || patch.personalReview != null
        val updated = mutableListOf<BookEntity>()
        for (edition in editions) {
            val next =
                if (edition.id == bookId) {
                    val withAll = edition.withBookPatch(patch, now)
                    if (touchesWork) withAll.withWorkPatch(patch) else withAll
                } else if (touchesWork) {
                    edition.withWorkPatch(patch)
                } else {
                    edition
                }
            if (next != edition) updated += next
        }
        for (entity in updated) {
            db.bookDao().upsert(entity)
            if (entity.id == bookId) {
                db.searchDao().deleteBookFts(bookId)
                db
                    .searchDao()
                    .insertBookFts(
                        bookId,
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
        val collectionIds = patch.collectionIds
        if (collectionIds != null) {
            val distinct = collectionIds.distinct()
            db.bookCollectionDao().deleteForBook(bookId)
            if (distinct.isNotEmpty()) {
                db.bookCollectionDao().insertAll(distinct.map { BookCollectionEntity(bookId, it) })
            }
        }
        db.outboxDao().enqueue(OutboxKinds.BOOK_EDIT, bookId, now, encodeBookPatch(merged))
        db.writeFailureDao().clear(OutboxKinds.BOOK_EDIT, bookId)
        return LibraryWriteResult.Queued(bookId)
    }

    /**
     * Adds [collectionId] to every listed book's membership and queues one
     * merged edit per changed book, all in one transaction.
     */
    suspend fun addBooksToCollection(
        bookIds: List<String>,
        collectionId: String,
    ): LibraryWriteResult =
        updateBooksCollection(bookIds) { current ->
            if (collectionId in current) current else current + collectionId
        }

    /**
     * Removes [collectionId] from every listed book's membership and queues one
     * merged edit per changed book, all in one transaction.
     */
    suspend fun removeBooksFromCollection(
        bookIds: List<String>,
        collectionId: String,
    ): LibraryWriteResult = updateBooksCollection(bookIds) { current -> current.filter { it != collectionId } }

    private suspend fun updateBooksCollection(
        bookIds: List<String>,
        transform: (List<String>) -> List<String>,
    ): LibraryWriteResult {
        if (!features.supports(ServerFeatures.BOOK_EDIT)) {
            return LibraryWriteResult.Unsupported(ServerFeatures.BOOK_EDIT)
        }
        return db.writeTransaction {
            val now = db.effectiveNowMillis(clock)
            var changed = 0
            for (bookId in bookIds.distinct()) {
                val book = db.bookDao().get(bookId) ?: continue
                if (db.outboxDao().get(OutboxKinds.BOOK_DELETE, bookId) != null) continue
                val current = db.bookCollectionDao().collectionsOf(bookId).distinct()
                val updated = transform(current).distinct()
                if (updated == current) continue
                val result = editBookLocked(bookId, BookPatch(collectionIds = updated), now)
                if (result is LibraryWriteResult.Queued) changed++
            }
            if (changed == 0) LibraryWriteResult.Invalid("Nothing to change") else LibraryWriteResult.Queued("")
        }
    }

    /** Replaces the book's collection membership with [collectionIds]. */
    suspend fun setCollections(
        bookId: String,
        collectionIds: List<String>,
    ): LibraryWriteResult = editBook(bookId, BookPatch(collectionIds = collectionIds.distinct()))

    /** Sets an explicit finished moment, or clears it when [finishedAtMillis] is null. */
    suspend fun setFinishedAt(
        bookId: String,
        finishedAtMillis: Long?,
    ): LibraryWriteResult =
        editBook(
            bookId,
            if (finishedAtMillis == null) {
                BookPatch(isFinished = false)
            } else {
                BookPatch(finishedAtMillis = finishedAtMillis)
            },
        )

    /**
     * Queues a new cover from a local image file. The row gets a local
     * cache-busting cover version until the server confirms the upload.
     * [localPath] must be a private copy: it is deleted after the upload.
     */
    suspend fun setCover(
        bookId: String,
        localPath: String,
        contentType: String? = null,
    ): LibraryWriteResult {
        if (!features.supports(ServerFeatures.COVER_WRITE)) {
            return LibraryWriteResult.Unsupported(ServerFeatures.COVER_WRITE)
        }
        val resolvedType =
            inferCoverContentType(localPath, contentType)
                ?: return LibraryWriteResult.Invalid("Unsupported cover image type")
        val bytes = readFileBytes(localPath) ?: return LibraryWriteResult.Invalid("Cover file could not be read")
        if (bytes.isEmpty()) return LibraryWriteResult.Invalid("Cover file is empty")
        return db.writeTransaction {
            val book = db.bookDao().get(bookId) ?: return@writeTransaction LibraryWriteResult.Invalid("Unknown book")
            if (db.outboxDao().get(OutboxKinds.BOOK_DELETE, bookId) != null) {
                return@writeTransaction LibraryWriteResult.Invalid("Book is being deleted")
            }
            val now = db.effectiveNowMillis(clock)
            db.bookDao().upsert(book.copy(coverVersion = "local-cover:$now:${bytes.size}"))
            db
                .outboxDao()
                .enqueue(
                    OutboxKinds.COVER,
                    bookId,
                    now,
                    encodeCoverPayload(
                        CoverOutboxPayload(
                            action = CoverPayloadActions.UPLOAD,
                            path = localPath,
                            contentType = resolvedType,
                        ),
                    ),
                )
            db.writeFailureDao().clear(OutboxKinds.COVER, bookId)
            LibraryWriteResult.Queued(bookId)
        }
    }

    /** Hides the cover locally and queues its removal on the server. */
    suspend fun removeCover(bookId: String): LibraryWriteResult {
        if (!features.supports(ServerFeatures.COVER_WRITE)) {
            return LibraryWriteResult.Unsupported(ServerFeatures.COVER_WRITE)
        }
        return db.writeTransaction {
            val book = db.bookDao().get(bookId) ?: return@writeTransaction LibraryWriteResult.Invalid("Unknown book")
            if (db.outboxDao().get(OutboxKinds.BOOK_DELETE, bookId) != null) {
                return@writeTransaction LibraryWriteResult.Invalid("Book is being deleted")
            }
            val now = db.effectiveNowMillis(clock)
            db.bookDao().upsert(book.copy(coverVersion = null))
            db
                .outboxDao()
                .enqueue(
                    OutboxKinds.COVER,
                    bookId,
                    now,
                    encodeCoverPayload(CoverOutboxPayload(action = CoverPayloadActions.REMOVE)),
                )
            db.writeFailureDao().clear(OutboxKinds.COVER, bookId)
            LibraryWriteResult.Queued(bookId)
        }
    }

    /**
     * Deletes one book row, its downloaded files and tracks, search row,
     * progress row and queued writes locally, and queues the server delete.
     */
    suspend fun deleteBook(bookId: String): LibraryWriteResult = deleteBooks(listOf(bookId))

    /**
     * Deletes every listed book locally and queues one server delete each, all
     * in one transaction. Files are removed after the transaction commits.
     */
    suspend fun deleteBooks(bookIds: List<String>): LibraryWriteResult {
        if (!features.supports(ServerFeatures.BOOK_DELETE)) {
            return LibraryWriteResult.Unsupported(ServerFeatures.BOOK_DELETE)
        }
        val ids = bookIds.distinct()
        if (ids.isEmpty()) return LibraryWriteResult.Invalid("Unknown book")
        val pathsToDelete = mutableListOf<String>()
        val result =
            db.writeTransaction {
                val now = db.effectiveNowMillis(clock)
                var queued = 0
                for (bookId in ids) {
                    val existing = db.bookDao().get(bookId)
                    val pendingDelete = db.outboxDao().get(OutboxKinds.BOOK_DELETE, bookId)
                    if (existing == null && pendingDelete == null) continue
                    val localFile = db.localFileDao().get(bookId)
                    val tracks = db.localTrackDao().getForBook(bookId)
                    pathsToDelete +=
                        listOfNotNull(localFile?.localPath, localFile?.partialPath) +
                        tracks.flatMap { track -> listOfNotNull(track.localPath, track.partialPath) }
                    db.localFileDao().delete(bookId)
                    db.localTrackDao().deleteForBook(bookId)
                    db.bookDao().deleteById(bookId)
                    db.bookCollectionDao().deleteForBook(bookId)
                    db.searchDao().deleteBookFts(bookId)
                    db.progressDao().delete(bookId)
                    db.outboxDao().delete(OutboxKinds.PROGRESS, bookId)
                    db.outboxDao().delete(OutboxKinds.BOOK_EDIT, bookId)
                    db.outboxDao().delete(OutboxKinds.COVER, bookId)
                    db.writeFailureDao().clearFor(bookId)
                    db.outboxDao().enqueue(OutboxKinds.BOOK_DELETE, bookId, now)
                    queued++
                }
                if (queued == 0) LibraryWriteResult.Invalid("Unknown book") else LibraryWriteResult.Queued("")
            }
        if (result is LibraryWriteResult.Queued) {
            for (path in pathsToDelete) deleteFilePath(path)
        }
        return result
    }

    /** Creates a collection with a client-made UUID and queues its creation. */
    suspend fun createCollection(
        name: String,
        parentId: String? = null,
    ): LibraryWriteResult {
        if (!features.supports(ServerFeatures.COLLECTIONS_WRITE)) {
            return LibraryWriteResult.Unsupported(ServerFeatures.COLLECTIONS_WRITE)
        }
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return LibraryWriteResult.Invalid("A collection needs a name")
        return db.writeTransaction {
            if (parentId != null && db.collectionDao().get(parentId) == null) {
                return@writeTransaction LibraryWriteResult.Invalid("Unknown parent collection")
            }
            val now = db.effectiveNowMillis(clock)
            val id = UuidV7.newId(now, random)
            db.collectionDao().upsert(CollectionEntity(id = id, name = cleanName, parentId = parentId))
            db
                .outboxDao()
                .enqueue(
                    OutboxKinds.COLLECTION,
                    id,
                    now,
                    encodeCollectionPayload(CollectionPayloadOps.CREATE),
                )
            db.writeFailureDao().clear(OutboxKinds.COLLECTION, id)
            LibraryWriteResult.Queued(id)
        }
    }

    /** Renames or moves a collection and queues the change. */
    suspend fun updateCollection(
        id: String,
        name: String,
        parentId: String?,
    ): LibraryWriteResult {
        if (!features.supports(ServerFeatures.COLLECTIONS_WRITE)) {
            return LibraryWriteResult.Unsupported(ServerFeatures.COLLECTIONS_WRITE)
        }
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return LibraryWriteResult.Invalid("A collection needs a name")
        return db.writeTransaction {
            val existing =
                db.collectionDao().get(id)
                    ?: return@writeTransaction LibraryWriteResult.Invalid("Unknown collection")
            if (parentId != null) {
                var cursor: String? = parentId
                var steps = 0
                while (cursor != null && steps < 10_000) {
                    steps++
                    if (cursor == id) {
                        return@writeTransaction LibraryWriteResult.Invalid(
                            "A collection cannot move under its own descendant",
                        )
                    }
                    val parent =
                        db.collectionDao().get(cursor)
                            ?: return@writeTransaction LibraryWriteResult.Invalid("Unknown parent collection")
                    cursor = parent.parentId
                }
            }
            if (existing.name == cleanName && existing.parentId == parentId) {
                return@writeTransaction LibraryWriteResult.Queued(id)
            }
            val now = db.effectiveNowMillis(clock)
            db.collectionDao().upsert(existing.copy(name = cleanName, parentId = parentId))
            val pendingRow = db.outboxDao().get(OutboxKinds.COLLECTION, id)
            val pendingOp = decodeCollectionPayload(pendingRow?.payload)?.op
            val op =
                if (pendingOp == CollectionPayloadOps.CREATE) {
                    CollectionPayloadOps.CREATE
                } else {
                    CollectionPayloadOps.UPDATE
                }
            db.outboxDao().enqueue(OutboxKinds.COLLECTION, id, now, encodeCollectionPayload(op))
            db.writeFailureDao().clear(OutboxKinds.COLLECTION, id)
            LibraryWriteResult.Queued(id)
        }
    }

    /** Deletes a leaf collection, unlinks its books and queues the delete. */
    suspend fun deleteCollection(id: String): LibraryWriteResult {
        if (!features.supports(ServerFeatures.COLLECTIONS_WRITE)) {
            return LibraryWriteResult.Unsupported(ServerFeatures.COLLECTIONS_WRITE)
        }
        return db.writeTransaction {
            val existing = db.collectionDao().get(id)
            val pending = db.outboxDao().get(OutboxKinds.COLLECTION, id)
            if (existing == null && pending == null) {
                return@writeTransaction LibraryWriteResult.Invalid("Unknown collection")
            }
            val children = db.collectionDao().getAll().filter { it.parentId == id }
            if (children.isNotEmpty()) {
                return@writeTransaction LibraryWriteResult.Invalid("Collection has children")
            }
            val now = db.effectiveNowMillis(clock)
            db.collectionDao().delete(id)
            db.bookCollectionDao().deleteForCollection(id)
            for (row in db.outboxDao().forKind(OutboxKinds.BOOK_EDIT)) {
                val patch = decodeBookPatch(row.payload) ?: continue
                val ids = patch.collectionIds ?: continue
                if (id !in ids) continue
                db
                    .outboxDao()
                    .enqueue(
                        OutboxKinds.BOOK_EDIT,
                        row.entityId,
                        now,
                        encodeBookPatch(patch.copy(collectionIds = ids.filter { it != id })),
                    )
            }
            db
                .outboxDao()
                .enqueue(
                    OutboxKinds.COLLECTION,
                    id,
                    now,
                    encodeCollectionPayload(CollectionPayloadOps.DELETE),
                )
            db.writeFailureDao().clear(OutboxKinds.COLLECTION, id)
            LibraryWriteResult.Queued(id)
        }
    }

    /** Links [bookId] into [targetBookId]'s work on the server and refreshes the library. */
    suspend fun linkEditions(
        bookId: String,
        targetBookId: String,
    ): LibraryWriteResult {
        if (!features.supports(ServerFeatures.EDITIONS_WRITE)) {
            return LibraryWriteResult.Unsupported(ServerFeatures.EDITIONS_WRITE)
        }
        val api = apiProvider() ?: return LibraryWriteResult.Failed(NostosError.Offline())
        try {
            api.linkWork(bookId, targetBookId)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: NostosError) {
            return error.toDirectWriteResult()
        }
        refreshLibrary(api)
        return LibraryWriteResult.Applied(bookId)
    }

    /** Splits [bookId] into its own work on the server and refreshes the library. */
    suspend fun unlinkEdition(bookId: String): LibraryWriteResult {
        if (!features.supports(ServerFeatures.EDITIONS_WRITE)) {
            return LibraryWriteResult.Unsupported(ServerFeatures.EDITIONS_WRITE)
        }
        val api = apiProvider() ?: return LibraryWriteResult.Failed(NostosError.Offline())
        try {
            api.unlinkWork(bookId)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: NostosError) {
            return error.toDirectWriteResult()
        }
        refreshLibrary(api)
        return LibraryWriteResult.Applied(bookId)
    }

    /** Asks the server for other works that look like editions of [bookId]. */
    suspend fun editionSuggestions(bookId: String): EditionSuggestionsResult {
        if (!features.supports(ServerFeatures.EDITIONS_WRITE)) {
            return EditionSuggestionsResult.Unsupported(ServerFeatures.EDITIONS_WRITE)
        }
        val api = apiProvider() ?: return EditionSuggestionsResult.Failed(NostosError.Offline())
        val dtos =
            try {
                api.workSuggestions(bookId)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: NostosError) {
                return EditionSuggestionsResult.Failed(error)
            }
        return EditionSuggestionsResult.Found(dtos.map { it.toSuggestedSummary() })
    }

    private suspend fun refreshLibrary(api: NostosApi) {
        try {
            LibrarySync(db, clock, openBooks).syncLibraryStep(api, force = true)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: NostosError) {
            // The server change succeeded. Tell the next sync to fetch it again.
            db.writeTransaction { db.invalidateLibraryCache() }
        }
    }

    private fun NostosError.toDirectWriteResult(): LibraryWriteResult {
        val status = definiteWriteRejectionStatus()
        return if (status != null) {
            LibraryWriteResult.Rejected(status, writeRejectionMessage())
        } else {
            LibraryWriteResult.Failed(this)
        }
    }

    private fun page.nostos.shared.protocol.LibraryBookDto.toSuggestedSummary(): BookSummary =
        BookSummary(
            id = id,
            workId = workId.ifBlank { id },
            type = BookType.fromWire(type),
            title = title,
            author = author,
            series = series,
            coverVersion = coverVersion,
            hasFile = hasFile,
            downloaded = false,
            readingStatus = ReadingStatus.fromWire(readingStatus),
            progressPercent = progressPercent.toDouble(),
            location = location,
            lastReadAtMillis = IsoTime.parseOrNull(lastReadAt),
            favourite = favourite,
            rating = rating,
            format = format,
            finishedAtMillis = IsoTime.parseOrNull(finishedAt),
            pageCount = pageCount,
            personalReview = personalReview,
            editionRating = editionRating,
            editionReview = editionReview,
            publisher = publisher,
            placeOfPublication = placeOfPublication,
            isbn = isbn,
            asin = asin,
            edition = edition,
            editor = editor,
            translator = translator,
            categories = categories,
            firstPublished = firstPublished,
            editionDescription = editionDescription,
            editionSubtitle = editionSubtitle,
            duration = duration,
            narrator = narrator,
        )
}
