package page.nostos.shared.sync

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import page.nostos.shared.protocol.CreateBookRequest
import page.nostos.shared.protocol.CreateWritingRequest
import page.nostos.shared.protocol.NostosApi
import page.nostos.shared.protocol.NostosError
import page.nostos.shared.protocol.ReadingListEntryDto
import page.nostos.shared.protocol.SaveReadingListRequest
import page.nostos.shared.protocol.UploadCreateRequest
import page.nostos.shared.repository.DiscoverRepository
import page.nostos.shared.repository.LibraryWriteKind
import page.nostos.shared.repository.ReadingListAcquiredPayload
import page.nostos.shared.repository.ReadingListLinkPayload
import page.nostos.shared.repository.ReadingListRepository
import page.nostos.shared.repository.ServerFeatures
import page.nostos.shared.repository.WritingRepository
import page.nostos.shared.repository.decodeReadingListAcquiredPayload
import page.nostos.shared.repository.decodeReadingListLinkPayload
import page.nostos.shared.repository.definiteWriteRejectionStatus
import page.nostos.shared.repository.encodeReadingListAcquiredPayload
import page.nostos.shared.repository.encodeReadingListLinkPayload
import page.nostos.shared.repository.encodeSuggestedBooks
import page.nostos.shared.repository.toEntity
import page.nostos.shared.repository.writeRejectionMessage
import page.nostos.shared.store.CaptureDatabase
import page.nostos.shared.store.CaptureStateEntity
import page.nostos.shared.store.NostosDatabase
import page.nostos.shared.store.OutboxKinds
import page.nostos.shared.store.PendingBookStates
import page.nostos.shared.store.PendingBookUploadEntity
import page.nostos.shared.store.ReadingListFailureEntity
import page.nostos.shared.store.ReadingListItemEntity
import page.nostos.shared.store.ReadingListOutboxEntity
import page.nostos.shared.store.ReadingListOutboxKinds
import page.nostos.shared.store.WritingFailureEntity
import page.nostos.shared.store.WritingOutboxKinds
import page.nostos.shared.store.bookSearchText
import page.nostos.shared.store.toEntity
import page.nostos.shared.store.writeTransaction
import page.nostos.shared.util.IsoTime
import page.nostos.shared.util.LocalClock
import page.nostos.shared.util.UuidV7
import page.nostos.shared.util.deleteFilePath
import page.nostos.shared.util.fileLength
import page.nostos.shared.util.readFileChunk
import page.nostos.shared.util.sha256HexOfFile
import kotlin.random.Random

/** The outcome of one capture sync or upload run. */
data class CaptureSyncOutcome(
    val createdBooks: Int = 0,
    val syncedReadingList: Boolean = false,
    val syncedWritings: Boolean = false,
    val syncedDiscover: Boolean = false,
    val error: NostosError? = null,
    val outcome: CaptureStepOutcome = CaptureStepOutcome.Done,
)

/** Whether a queued capture step finished, should retry, or failed for good. */
enum class CaptureStepOutcome {
    Done,
    Retry,
    Failed,
}

/**
 * Pushes and pulls the additive capture features: offline book creation,
 * resumable book-file uploads and the To read list. Reading-list tombstones
 * wait for [ReadingListRepository.UNDO_WINDOW_MILLIS] before they leave the
 * phone, mirroring notes.
 */
class CaptureSyncEngine(
    private val mainDb: NostosDatabase,
    private val captureDb: CaptureDatabase,
    private val clock: LocalClock = LocalClock.System,
    private val random: Random = Random.Default,
    private val discoverRepository: DiscoverRepository = DiscoverRepository(captureDb, clock),
) {
    private val mutex = Mutex()

    /** Held for a whole file transfer, so notes and lists keep syncing during a long upload. */
    private val uploadMutex = Mutex()

    /** Creates queued books and syncs the To read list. */
    suspend fun syncAll(api: NostosApi): CaptureSyncOutcome = mutex.withLock { syncAllLocked(api) }

    /** Pushes queued Discover preference, dismissal and reset writes. */
    suspend fun syncDiscover(api: NostosApi): CaptureSyncOutcome =
        mutex.withLock {
            try {
                discoverRepository.pushPending(api)
                CaptureSyncOutcome(syncedDiscover = true, outcome = CaptureStepOutcome.Done)
            } catch (error: NostosError) {
                CaptureSyncOutcome(
                    syncedDiscover = false,
                    error = error,
                    outcome = error.toStepOutcome(),
                )
            }
        }

    /** Creates queued book metadata and syncs the To read list. */
    suspend fun syncReadingList(api: NostosApi): CaptureSyncOutcome =
        mutex.withLock {
            try {
                syncReadingListLocked(api)
                CaptureSyncOutcome(syncedReadingList = true, outcome = CaptureStepOutcome.Done)
            } catch (error: NostosError) {
                CaptureSyncOutcome(
                    syncedReadingList = false,
                    error = error,
                    outcome = error.toStepOutcome(),
                )
            }
        }

    /** Pushes queued document writes and pulls the Studio tree. */
    suspend fun syncWritings(api: NostosApi): CaptureSyncOutcome =
        mutex.withLock {
            val writings =
                try {
                    syncWritingsLocked(api)
                    true
                } catch (error: NostosError) {
                    return@withLock CaptureSyncOutcome(
                        syncedWritings = false,
                        error = error,
                        outcome = error.toStepOutcome(),
                    )
                }
            CaptureSyncOutcome(syncedWritings = writings, outcome = CaptureStepOutcome.Done)
        }

    /**
     * Fetches one document and its kept notes into the local database, so the
     * reading page works offline. A 404 removes the local copy and records a
     * refusal; an offline failure keeps the cached copy and returns false.
     */
    suspend fun refreshWriting(
        api: NostosApi,
        writingId: String,
    ): Boolean =
        mutex.withLock {
            refreshWritingLocked(api, writingId)
        }

    /** Creates the server book (when needed) and uploads its file to completion. */
    suspend fun uploadPendingBook(
        localId: String,
        api: NostosApi,
    ): CaptureSyncOutcome =
        uploadMutex.withLock {
            val outcome = uploadPendingBookLocked(localId, api)
            CaptureSyncOutcome(
                createdBooks = if (outcome == CaptureStepOutcome.Done) 1 else 0,
                error = null,
                outcome = outcome,
            )
        }

    private suspend fun syncAllLocked(api: NostosApi): CaptureSyncOutcome {
        var created = 0
        val active = captureDb.pendingBookDao().getActive()
        for (row in active) {
            if (row.state == PendingBookStates.FAILED) continue
            if (row.serverBookId != null) continue
            when (val result = ensureBookCreatedLocked(row.localId, api)) {
                is BookCreation.Done -> {
                    created += 1
                }

                is BookCreation.Retry -> {
                    return CaptureSyncOutcome(createdBooks = created, error = result.error, outcome = CaptureStepOutcome.Retry)
                }

                is BookCreation.Failed -> {
                    // The row is marked FAILED; keep syncing other things.
                }

                BookCreation.Gone -> {
                    // The pending row disappeared; nothing to create.
                }
            }
        }
        val readingList =
            try {
                syncReadingListLocked(api)
                CaptureSyncOutcome(createdBooks = created, syncedReadingList = true, outcome = CaptureStepOutcome.Done)
            } catch (error: NostosError) {
                return CaptureSyncOutcome(
                    createdBooks = created,
                    syncedReadingList = false,
                    error = error,
                    outcome = error.toStepOutcome(),
                )
            }
        return try {
            syncWritingsLocked(api)
            val writingsDone = readingList.copy(syncedWritings = true)
            try {
                discoverRepository.pushPending(api)
                writingsDone.copy(syncedDiscover = true)
            } catch (error: NostosError) {
                writingsDone.copy(
                    syncedDiscover = false,
                    error = error,
                    outcome = error.toStepOutcome(),
                )
            }
        } catch (error: NostosError) {
            readingList.copy(
                syncedWritings = false,
                error = error,
                outcome = error.toStepOutcome(),
            )
        }
    }

    private sealed interface BookCreation {
        data class Done(
            val entity: PendingBookUploadEntity,
        ) : BookCreation

        data class Retry(
            val error: NostosError,
        ) : BookCreation

        data object Failed : BookCreation

        data object Gone : BookCreation
    }

    private suspend fun ensureBookCreatedLocked(
        localId: String,
        api: NostosApi,
    ): BookCreation {
        val entity = captureDb.pendingBookDao().get(localId) ?: return BookCreation.Gone
        if (entity.serverBookId != null) return BookCreation.Done(entity)
        val editionOf =
            when (val target = editionTargetLocked(entity, api)) {
                is EditionTarget.Ready -> target.bookId
                is EditionTarget.Waiting -> return BookCreation.Retry(target.error)
            }
        val request =
            CreateBookRequest(
                title = entity.title,
                author = entity.author,
                isbn = entity.isbn,
                format = entity.format,
                mediaType = entity.mediaType,
                type = entity.type,
                subtitle = entity.subtitle,
                description = entity.description,
                publisher = entity.publisher,
                publishedDate = entity.publishedDate,
                language = entity.language,
                series = entity.series,
                volume = entity.volume,
                narrator = entity.narrator,
                pageCount = entity.pageCount,
                fileAttached = (entity.localFilePath != null).takeIf { it },
                editionOf = editionOf,
                clientId = localId,
            )
        val response =
            try {
                api.createBook(request)
            } catch (error: NostosError) {
                if (error.isPermanentFailure()) {
                    markBookFailed(localId, "book_rejected")
                    return BookCreation.Failed
                }
                return BookCreation.Retry(error)
            }
        if (response.id.isBlank()) {
            markBookFailed(localId, "book_rejected")
            return BookCreation.Failed
        }
        val updated = applyBookCreated(entity, response.id, response.book)
        return BookCreation.Done(updated)
    }

    private sealed interface EditionTarget {
        /** The server's id to send, or null for a book that stands alone. */
        data class Ready(
            val bookId: String?,
        ) : EditionTarget

        data class Waiting(
            val error: NostosError,
        ) : EditionTarget
    }

    /**
     * The book [entity] is another edition of, created first when it was added on
     * this phone too. A target the server refused leaves the book on its own.
     */
    private suspend fun editionTargetLocked(
        entity: PendingBookUploadEntity,
        api: NostosApi,
    ): EditionTarget {
        val target = entity.editionOfBookId?.takeIf { it != entity.localId } ?: return EditionTarget.Ready(null)
        val pending = captureDb.pendingBookDao().get(target) ?: return EditionTarget.Ready(target)
        if (pending.serverBookId != null) return EditionTarget.Ready(pending.serverBookId)
        if (pending.state == PendingBookStates.FAILED) return EditionTarget.Ready(null)
        return when (val created = ensureBookCreatedLocked(target, api)) {
            is BookCreation.Done -> EditionTarget.Ready(created.entity.serverBookId)
            is BookCreation.Retry -> EditionTarget.Waiting(created.error)
            BookCreation.Failed, BookCreation.Gone -> EditionTarget.Ready(null)
        }
    }

    /**
     * Records the server book id, moves local annotations and reading-list
     * links to that id, and replaces the optimistic book row with the server
     * book metadata.
     */
    private suspend fun applyBookCreated(
        entity: PendingBookUploadEntity,
        serverBookId: String,
        book: page.nostos.shared.protocol.LibraryBookDto,
    ): PendingBookUploadEntity {
        val localId = entity.localId
        val now = clock.nowMillis()
        val updated =
            entity.copy(
                serverBookId = serverBookId,
                state =
                    if (entity.localFilePath != null) {
                        PendingBookStates.UPLOAD_QUEUED
                    } else {
                        PendingBookStates.DONE
                    },
                error = null,
                updatedAtMillis = now,
            )
        val queuedEditions = captureDb.pendingBookDao().editionsOf(localId)
        captureDb.writeTransaction {
            captureDb.pendingBookDao().upsert(updated)
            for (edition in queuedEditions) {
                captureDb.pendingBookDao().upsert(edition.copy(editionOfBookId = serverBookId))
            }
            val state = captureDb.captureStateDao().get(INBOX_BOOK_KEY)
            if (state == localId) {
                captureDb.captureStateDao().put(CaptureStateEntity(INBOX_BOOK_KEY, serverBookId))
            }
            val items = captureDb.readingListDao().getAll()
            for (item in items) {
                val remappedBook = if (item.bookId == localId) serverBookId else item.bookId
                val remappedLinked = if (item.linkedBookId == localId) serverBookId else item.linkedBookId
                if (remappedBook != item.bookId || remappedLinked != item.linkedBookId) {
                    captureDb
                        .readingListDao()
                        .upsert(
                            item.copy(
                                bookId = remappedBook,
                                linkedBookId = remappedLinked,
                                updatedAtMillis = now,
                            ),
                        )
                    val existing = captureDb.readingListOutboxDao().get(ReadingListOutboxKinds.ITEM, item.id)
                    captureDb
                        .readingListOutboxDao()
                        .upsert(
                            ReadingListOutboxEntity(
                                kind = ReadingListOutboxKinds.ITEM,
                                entityId = item.id,
                                generation = (existing?.generation ?: 0L) + 1L,
                                queuedAtMillis = now,
                            ),
                        )
                }
            }
            for (link in captureDb.readingListOutboxDao().forKind(ReadingListOutboxKinds.LINK)) {
                val payload = decodeReadingListLinkPayload(link.payload) ?: continue
                if (payload.bookId == localId) {
                    captureDb
                        .readingListOutboxDao()
                        .upsert(
                            link.copy(
                                payload =
                                    encodeReadingListLinkPayload(
                                        payload.copy(bookId = serverBookId),
                                    ),
                            ),
                        )
                }
            }
            for (acquired in captureDb.readingListOutboxDao().forKind(ReadingListOutboxKinds.ACQUIRED)) {
                val payload = decodeReadingListAcquiredPayload(acquired.payload) ?: continue
                if (payload.bookId == localId) {
                    captureDb
                        .readingListOutboxDao()
                        .upsert(
                            acquired.copy(
                                payload =
                                    encodeReadingListAcquiredPayload(
                                        payload.copy(bookId = serverBookId),
                                    ),
                            ),
                        )
                }
            }
        }
        mainDb.writeTransaction {
            val annotations = mainDb.annotationDao().getAllForBook(localId)
            if (annotations.isNotEmpty()) {
                mainDb.annotationDao().upsertAll(annotations.map { it.copy(bookId = serverBookId) })
            }
            val progress = mainDb.progressDao().get(localId)
            if (progress != null && mainDb.progressDao().get(serverBookId) == null) {
                mainDb.progressDao().upsert(progress.copy(bookId = serverBookId))
            }
            val existingBook = mainDb.bookDao().get(serverBookId)
            if (localId != serverBookId) {
                mainDb.bookDao().deleteById(localId)
                mainDb.searchDao().deleteBookFts(localId)
            }
            if (existingBook == null || localId == serverBookId) {
                val merged = book.toEntity(mainDb.progressDao().get(serverBookId))
                val addedAt = existingBook?.addedAtMillis ?: if (localId == serverBookId) entity.createdAtMillis else now
                mainDb.bookDao().upsert(merged.copy(addedAtMillis = addedAt))
                mainDb.searchDao().deleteBookFts(serverBookId)
                mainDb
                    .searchDao()
                    .insertBookFts(
                        serverBookId,
                        bookSearchText(
                            merged.title,
                            merged.author,
                            merged.subtitle,
                            merged.series,
                            merged.description,
                        ),
                    )
                val localFile = mainDb.localFileDao().get(localId)
                if (localFile != null && localId != serverBookId) {
                    mainDb.localFileDao().delete(localId)
                }
            }
            val workId = mainDb.bookDao().get(serverBookId)?.workId
            for (edition in queuedEditions) {
                val row = mainDb.bookDao().get(edition.localId) ?: continue
                if (workId != null) mainDb.bookDao().upsert(row.copy(workId = workId))
            }
        }
        return updated
    }

    private suspend fun markBookFailed(
        localId: String,
        reason: String,
    ) {
        val existing = captureDb.pendingBookDao().get(localId) ?: return
        captureDb
            .pendingBookDao()
            .upsert(
                existing.copy(
                    state = PendingBookStates.FAILED,
                    error = reason,
                    updatedAtMillis = clock.nowMillis(),
                ),
            )
    }

    private suspend fun markUploadFailed(
        localId: String,
        reason: String,
    ) {
        val existing = captureDb.pendingBookDao().get(localId) ?: return
        captureDb
            .pendingBookDao()
            .upsert(
                existing.copy(
                    state = PendingBookStates.FAILED,
                    error = reason,
                    updatedAtMillis = clock.nowMillis(),
                ),
            )
    }

    private suspend fun uploadPendingBookLocked(
        localId: String,
        api: NostosApi,
    ): CaptureStepOutcome {
        val initial = captureDb.pendingBookDao().get(localId) ?: return CaptureStepOutcome.Done
        if (initial.state == PendingBookStates.DONE) return CaptureStepOutcome.Done
        if (initial.state == PendingBookStates.FAILED) return CaptureStepOutcome.Failed
        val created =
            when (val result = mutex.withLock { ensureBookCreatedLocked(localId, api) }) {
                is BookCreation.Done -> result.entity
                is BookCreation.Retry -> return CaptureStepOutcome.Retry
                BookCreation.Failed -> return CaptureStepOutcome.Failed
                BookCreation.Gone -> return CaptureStepOutcome.Done
            }
        val path = created.localFilePath
        if (path.isNullOrBlank()) {
            captureDb
                .pendingBookDao()
                .upsert(
                    created.copy(
                        state = PendingBookStates.DONE,
                        error = null,
                        updatedAtMillis = clock.nowMillis(),
                    ),
                )
            return CaptureStepOutcome.Done
        }
        val serverBookId = created.serverBookId ?: return CaptureStepOutcome.Retry
        val length = fileLength(path)
        if (length <= 0L) {
            markUploadFailed(localId, "file_missing")
            return CaptureStepOutcome.Failed
        }
        val totalBytes = created.totalBytes.takeIf { it > 0L } ?: length
        val sha256 = created.sha256 ?: sha256HexOfFile(path)
        if (sha256 == null) {
            markUploadFailed(localId, "file_unreadable")
            return CaptureStepOutcome.Failed
        }
        var current =
            created.copy(
                totalBytes = totalBytes,
                sha256 = sha256,
                state = PendingBookStates.UPLOADING,
                updatedAtMillis = clock.nowMillis(),
            )
        if (current.uploadId == null) {
            val createdUpload =
                try {
                    api.createBookUpload(
                        bookId = serverBookId,
                        request =
                            UploadCreateRequest(
                                fileName = current.fileName ?: "book.${current.format ?: "bin"}",
                                totalBytes = totalBytes,
                                contentType = current.contentType ?: "application/octet-stream",
                                sha256 = sha256,
                            ),
                        replace = current.replaceExisting,
                    )
                } catch (error: NostosError) {
                    return handleUploadError(localId, error)
                }
            current =
                current.copy(
                    uploadId = createdUpload.uploadId,
                    offset = createdUpload.offset.coerceAtLeast(0),
                    updatedAtMillis = clock.nowMillis(),
                )
            captureDb.pendingBookDao().upsert(current)
        } else {
            val existingUploadId: String = current.uploadId
            val status =
                try {
                    api.bookUploadStatus(serverBookId, existingUploadId)
                } catch (error: NostosError) {
                    if (error is NostosError.ServerError && error.status == 404) {
                        // The server lost the session; start a fresh one.
                        current = current.copy(uploadId = null, offset = 0, updatedAtMillis = clock.nowMillis())
                        captureDb.pendingBookDao().upsert(current)
                        return uploadPendingBookLocked(localId, api)
                    }
                    return handleUploadError(localId, error)
                }
            current =
                current.copy(
                    offset = status.offset,
                    updatedAtMillis = clock.nowMillis(),
                )
            captureDb.pendingBookDao().upsert(current)
            if (status.complete) return completeUpload(serverBookId, current, api)
        }
        while (current.offset < totalBytes) {
            val chunk = readFileChunk(path, current.offset, CHUNK_BYTES)
            if (chunk == null || chunk.isEmpty()) {
                markUploadFailed(localId, "file_unreadable")
                return CaptureStepOutcome.Failed
            }
            val uploadId = current.uploadId ?: return CaptureStepOutcome.Retry
            val status =
                try {
                    api.appendBookUploadChunk(serverBookId, uploadId, current.offset, chunk)
                } catch (error: NostosError) {
                    if (error is NostosError.ServerError && error.status == 409) {
                        val fresh =
                            try {
                                api.bookUploadStatus(serverBookId, uploadId)
                            } catch (statusError: NostosError) {
                                return handleUploadError(localId, statusError)
                            }
                        current =
                            current.copy(
                                offset = fresh.offset,
                                updatedAtMillis = clock.nowMillis(),
                            )
                        captureDb.pendingBookDao().upsert(current)
                        if (fresh.complete) return completeUpload(serverBookId, current, api)
                        continue
                    }
                    return handleUploadError(localId, error)
                }
            current =
                current.copy(
                    offset = status.offset.coerceAtLeast(current.offset + chunk.size),
                    state = PendingBookStates.UPLOADING,
                    error = null,
                    updatedAtMillis = clock.nowMillis(),
                )
            captureDb.pendingBookDao().upsert(current)
        }
        return completeUpload(serverBookId, current, api)
    }

    private suspend fun completeUpload(
        serverBookId: String,
        current: PendingBookUploadEntity,
        api: NostosApi,
    ): CaptureStepOutcome {
        val uploadId = current.uploadId ?: return CaptureStepOutcome.Retry
        val complete =
            try {
                api.completeBookUpload(serverBookId, uploadId)
            } catch (error: NostosError) {
                if (error is NostosError.ServerError && error.status == 404) {
                    captureDb
                        .pendingBookDao()
                        .upsert(
                            current.copy(
                                uploadId = null,
                                offset = 0,
                                updatedAtMillis = clock.nowMillis(),
                            ),
                        )
                    return CaptureStepOutcome.Retry
                }
                return handleUploadError(current.localId, error)
            }
        captureDb
            .pendingBookDao()
            .upsert(
                current.copy(
                    state = PendingBookStates.DONE,
                    offset = complete.bytes.takeIf { it > 0 } ?: current.totalBytes,
                    error = null,
                    updatedAtMillis = clock.nowMillis(),
                ),
            )
        // The page can offer the file at once, before the next library sync.
        mainDb.writeTransaction {
            val book = mainDb.bookDao().get(serverBookId)
            if (book != null) {
                mainDb.bookDao().upsert(book.copy(hasFile = true, format = current.format ?: book.format))
            }
        }
        current.localFilePath?.let { deleteFilePath(it) }
        return CaptureStepOutcome.Done
    }

    private suspend fun handleUploadError(
        localId: String,
        error: NostosError,
    ): CaptureStepOutcome =
        if (error.isPermanentFailure()) {
            markUploadFailed(localId, "upload_rejected")
            CaptureStepOutcome.Failed
        } else {
            CaptureStepOutcome.Retry
        }

    private suspend fun syncReadingListLocked(api: NostosApi) {
        val now = clock.nowMillis()
        val outboxDao = captureDb.readingListOutboxDao()
        val dao = captureDb.readingListDao()
        val failureDao = captureDb.readingListFailureDao()
        // 1. Create and edit live entries. A tombstone with a pending acquire
        // still creates/updates the entry so the server has it before the
        // acquire route writes the reason note and removes it.
        for (entry in outboxDao.forKind(ReadingListOutboxKinds.ITEM)) {
            val row = dao.get(entry.entityId)
            val acquiredPending = outboxDao.get(ReadingListOutboxKinds.ACQUIRED, entry.entityId) != null
            if (row == null || (row.deletedAtMillis != null && !acquiredPending)) {
                outboxDao.deleteIfGeneration(ReadingListOutboxKinds.ITEM, entry.entityId, entry.generation)
                continue
            }
            val request = row.toSaveRequest(validBookId(row.bookId))
            val serverRow =
                if (row.serverId == null) {
                    api.createReadingListEntry(request)
                } else {
                    try {
                        api.updateReadingListEntry(row.serverId, request)
                    } catch (error: NostosError) {
                        if (error is NostosError.ServerError && error.status == 404) {
                            // Gone on the server: create a fresh copy on the next run.
                            dao.upsert(row.copy(serverId = null, updatedAtMillis = clock.nowMillis()))
                            throw error
                        }
                        throw error
                    }
                }
            val updated = row.applyServer(serverRow, now)
            if (awaitsCreation(row.bookId)) {
                // The linked book has no server id yet: keep the link and the
                // queued edit, so the run after the book is created sends it.
                dao.upsert(updated.copy(bookId = row.bookId, linkedBookId = row.linkedBookId))
                continue
            }
            dao.upsert(updated)
            outboxDao.deleteIfGeneration(ReadingListOutboxKinds.ITEM, entry.entityId, entry.generation)
        }
        // 2. Link or unlink entries with the dedicated route.
        for (entry in outboxDao.forKind(ReadingListOutboxKinds.LINK)) {
            val row = dao.get(entry.entityId)
            if (row == null || outboxDao.get(ReadingListOutboxKinds.ACQUIRED, entry.entityId) != null) {
                outboxDao.deleteIfGeneration(ReadingListOutboxKinds.LINK, entry.entityId, entry.generation)
                continue
            }
            val payload = decodeReadingListLinkPayload(entry.payload)
            if (payload == null) {
                outboxDao.deleteIfGeneration(ReadingListOutboxKinds.LINK, entry.entityId, entry.generation)
                recordReadingListFailure(entry.entityId, 0, "invalid_link_payload")
                continue
            }
            val serverId = row.serverId
            if (serverId == null) {
                outboxDao.deleteIfGeneration(ReadingListOutboxKinds.LINK, entry.entityId, entry.generation)
                recordReadingListFailure(entry.entityId, 0, "reading_list_entry_not_created")
                continue
            }
            try {
                val updated = api.linkReadingListEntry(serverId, payload.bookId)
                dao.upsert(row.applyServer(updated, clock.nowMillis()))
                outboxDao.deleteIfGeneration(ReadingListOutboxKinds.LINK, entry.entityId, entry.generation)
                failureDao.clear(OutboxKinds.READING_LIST_WRITE, entry.entityId)
            } catch (error: NostosError) {
                val status = error.definiteWriteRejectionStatus()
                if (status != null) {
                    outboxDao.deleteIfGeneration(ReadingListOutboxKinds.LINK, entry.entityId, entry.generation)
                    recordReadingListFailure(entry.entityId, status, error.writeRejectionMessage())
                } else {
                    throw error
                }
            }
        }
        // 3. Acquire entries: the server writes the reason note on the book
        // and removes the entry, so it disappears here on success.
        for (entry in outboxDao.forKind(ReadingListOutboxKinds.ACQUIRED)) {
            val row = dao.get(entry.entityId)
            if (row == null) {
                outboxDao.deleteForEntity(entry.entityId)
                continue
            }
            val payload = decodeReadingListAcquiredPayload(entry.payload)
            if (payload == null || payload.bookId.isBlank()) {
                outboxDao.deleteIfGeneration(ReadingListOutboxKinds.ACQUIRED, entry.entityId, entry.generation)
                recordReadingListFailure(entry.entityId, 0, "invalid_acquired_payload")
                continue
            }
            val serverId = row.serverId
            if (serverId == null) {
                outboxDao.deleteIfGeneration(ReadingListOutboxKinds.ACQUIRED, entry.entityId, entry.generation)
                // The entry exists only here: show it again instead of losing it.
                dao.upsert(row.copy(deletedAtMillis = null, updatedAtMillis = now))
                recordReadingListFailure(entry.entityId, 0, "reading_list_entry_not_created")
                continue
            }
            if (awaitsCreation(payload.bookId)) continue
            try {
                api.markReadingListAcquired(serverId, payload.bookId)
                dao.delete(row.id)
                outboxDao.deleteForEntity(row.id)
                captureDb.readingListDismissedSuggestionDao().deleteForEntry(row.id)
                failureDao.clear(OutboxKinds.READING_LIST_WRITE, row.id)
            } catch (error: NostosError) {
                val status = error.definiteWriteRejectionStatus()
                if (status != null) {
                    outboxDao.deleteIfGeneration(ReadingListOutboxKinds.ACQUIRED, entry.entityId, entry.generation)
                    recordReadingListFailure(entry.entityId, status, error.writeRejectionMessage())
                    // Drop the hidden row; the next pull restores the server's
                    // entry when the refusal kept it on the list.
                    dao.delete(row.id)
                } else {
                    throw error
                }
            }
        }
        // 4. Send deletes whose undo window has passed.
        val currentNow = clock.nowMillis()
        for (entry in outboxDao.forKind(ReadingListOutboxKinds.DELETE)) {
            val row = dao.get(entry.entityId)
            if (row == null) {
                outboxDao.deleteForEntity(entry.entityId)
                continue
            }
            val deletedAt = row.deletedAtMillis
            if (deletedAt == null) {
                outboxDao.deleteIfGeneration(ReadingListOutboxKinds.DELETE, entry.entityId, entry.generation)
                continue
            }
            if (currentNow < deletedAt + ReadingListRepository.UNDO_WINDOW_MILLIS) continue
            if (row.serverId == null) {
                dao.delete(row.id)
                outboxDao.deleteForEntity(row.id)
                captureDb.readingListDismissedSuggestionDao().deleteForEntry(row.id)
                continue
            }
            try {
                api.deleteReadingListEntry(row.serverId)
            } catch (error: NostosError) {
                if (!(error is NostosError.ServerError && error.status == 404)) throw error
            }
            dao.delete(row.id)
            outboxDao.deleteForEntity(row.id)
            captureDb.readingListDismissedSuggestionDao().deleteForEntry(row.id)
        }
        // 5. Replace the Next up shelf order after creates so server ids exist.
        val orderEntry = outboxDao.get(ReadingListOutboxKinds.ORDER, ReadingListOutboxKinds.ORDER_ENTITY_ID)
        if (orderEntry != null) {
            val shelf = dao.nextUpLive()
            if (shelf.all { it.serverId != null }) {
                val response = api.reorderReadingList(shelf.map { it.serverId!! })
                for (serverEntry in response.entries) {
                    val local = dao.getByServerId(serverEntry.id) ?: continue
                    if (outboxDao.get(ReadingListOutboxKinds.ITEM, local.id) != null) continue
                    if (outboxDao.get(ReadingListOutboxKinds.LINK, local.id) != null) continue
                    dao.upsert(local.applyServer(serverEntry, clock.nowMillis()))
                }
                outboxDao.deleteIfGeneration(
                    ReadingListOutboxKinds.ORDER,
                    ReadingListOutboxKinds.ORDER_ENTITY_ID,
                    orderEntry.generation,
                )
            }
        }
        // 6. Pull the whole server list and reconcile rows without local edits.
        val server = api.readingList()
        reconcileLocked(server.entries)
    }

    private suspend fun recordReadingListFailure(
        entityId: String,
        status: Int,
        message: String?,
    ) {
        captureDb.writeTransaction {
            captureDb.readingListFailureDao().upsert(
                ReadingListFailureEntity(
                    kind = OutboxKinds.READING_LIST_WRITE,
                    entityId = entityId,
                    status = status,
                    message = message,
                    failedAtMillis = clock.nowMillis(),
                ),
            )
        }
    }

    private suspend fun reconcileLocked(serverEntries: List<ReadingListEntryDto>) {
        val now = clock.nowMillis()
        captureDb.writeTransaction {
            val dao = captureDb.readingListDao()
            val outbox = captureDb.readingListOutboxDao()
            val pendingEdits = outbox.forKind(ReadingListOutboxKinds.ITEM).map { it.entityId }.toSet()
            val pendingDeletes = outbox.forKind(ReadingListOutboxKinds.DELETE).map { it.entityId }.toSet()
            val pendingLinks = outbox.forKind(ReadingListOutboxKinds.LINK).map { it.entityId }.toSet()
            val pendingAcquired = outbox.forKind(ReadingListOutboxKinds.ACQUIRED).map { it.entityId }.toSet()
            val pendingLocal = pendingEdits + pendingDeletes + pendingLinks + pendingAcquired
            val localAll = dao.getAll()
            val byServer = localAll.mapNotNull { row -> row.serverId?.let { it to row } }.toMap()
            val byId = localAll.associateBy { it.id }
            val serverIds = serverEntries.map { it.id }.toSet()
            val seenLocal = mutableSetOf<String>()
            for (serverEntry in serverEntries) {
                val existing = byServer[serverEntry.id] ?: byId[serverEntry.id]
                if (existing == null) {
                    val id = serverEntry.id.ifBlank { UuidV7.newId(now, random) }
                    if (id in pendingLocal) continue
                    val row =
                        ReadingListItemEntity(
                            id = id,
                            serverId = serverEntry.id.ifBlank { id },
                            title = serverEntry.title,
                            author = serverEntry.author,
                            isbn = serverEntry.isbn,
                            notes = serverEntry.notes ?: serverEntry.why,
                            recommendedBy = serverEntry.recommendedBy,
                            publishedDate = serverEntry.publishedDate,
                            bookId = serverEntry.bookId,
                            linkedBookId = serverEntry.linkedBookId,
                            coverUrl = serverEntry.coverUrl,
                            coverVersion = serverEntry.coverVersion,
                            nextPosition = serverPosition(serverEntry),
                            createdAtMillis = IsoTime.parseOrNull(serverEntry.createdAt) ?: now,
                            updatedAtMillis = now,
                            suggestedBooksJson = serverEntry.suggestedBooksJson(),
                        )
                    dao.upsert(row)
                    seenLocal += row.id
                    continue
                }
                seenLocal += existing.id
                if (existing.id in pendingLocal) {
                    if (existing.serverId != serverEntry.id && serverEntry.id.isNotBlank()) {
                        dao.upsert(existing.copy(serverId = serverEntry.id))
                    }
                    continue
                }
                if (existing.deletedAtMillis != null) continue
                dao.upsert(existing.applyServer(serverEntry, now))
            }
            // Rows that the server no longer knows, with no local edit waiting.
            for (local in localAll) {
                if (local.id in seenLocal) continue
                if (local.id in pendingLocal) continue
                if (local.serverId == null) continue
                if (local.serverId in serverIds) continue
                dao.delete(local.id)
                outbox.deleteForEntity(local.id)
                captureDb.readingListDismissedSuggestionDao().deleteForEntry(local.id)
            }
        }
    }

    private fun ReadingListEntryDto.suggestedBooksJson(): String? =
        encodeSuggestedBooks(
            suggestedBooks.map {
                page.nostos.shared.repository.ReadingListSuggestedBook(
                    id = it.id,
                    title = it.title,
                    author = it.author,
                    coverUrl = it.coverUrl,
                    coverVersion = it.coverVersion,
                )
            },
        )

    private fun serverPosition(entry: ReadingListEntryDto): Int? =
        if (entry.isNextUp || entry.nextPosition != null) entry.nextPosition ?: 0 else null

    /** Whether [bookId] is a book added on this phone that a later sync can still create. */
    private suspend fun awaitsCreation(bookId: String?): Boolean {
        val pending = bookId?.let { captureDb.pendingBookDao().get(it) } ?: return false
        return pending.serverBookId == null && pending.state != PendingBookStates.FAILED
    }

    private suspend fun validBookId(bookId: String?): String? {
        val value = bookId?.takeIf { it.isNotBlank() } ?: return null
        val pending = captureDb.pendingBookDao().get(value)
        if (pending != null && pending.serverBookId == null) return null
        if (mainDb.bookDao().get(value) == null) return null
        return value
    }

    private suspend fun ReadingListItemEntity.toSaveRequest(bookId: String?): SaveReadingListRequest =
        SaveReadingListRequest(
            title = title,
            author = author,
            isbn = isbn,
            notes = notes,
            why = notes,
            recommendedBy = recommendedBy,
            publishedDate = publishedDate,
            bookId = bookId,
            isNextUp = nextPosition != null,
            readNext = nextPosition != null,
        )

    private fun ReadingListItemEntity.applyServer(
        entry: ReadingListEntryDto,
        now: Long,
    ): ReadingListItemEntity =
        copy(
            serverId = entry.id.ifBlank { serverId },
            title = entry.title.ifBlank { title },
            author = entry.author ?: author,
            isbn = entry.isbn ?: isbn,
            notes = entry.notes ?: entry.why ?: notes,
            recommendedBy = entry.recommendedBy ?: recommendedBy,
            publishedDate = entry.publishedDate ?: publishedDate,
            bookId = entry.bookId,
            linkedBookId = entry.linkedBookId,
            coverUrl = entry.coverUrl,
            coverVersion = entry.coverVersion,
            nextPosition = serverPosition(entry),
            createdAtMillis = IsoTime.parseOrNull(entry.createdAt) ?: createdAtMillis,
            updatedAtMillis = now,
            suggestedBooksJson = entry.suggestedBooksJson(),
        )

    // ---- Writing Studio documents ------------------------------------------

    private fun writingRepository(): WritingRepository = WritingRepository(mainDb, captureDb, clock, random)

    /** Whether the paired server advertises the Writing Studio routes. */
    private suspend fun supportsWritings(): Boolean = ServerFeatures(mainDb).supports(ServerFeatures.WRITINGS)

    private suspend fun syncWritingsLocked(api: NostosApi) {
        if (!supportsWritings()) return
        val outbox = captureDb.writingOutboxDao()
        val repo = writingRepository()
        // 1. Create queued documents first so attaches and detaches find them.
        for (entry in outbox.forKind(WritingOutboxKinds.CREATE)) {
            val row = mainDb.writingDao().get(entry.writingId)
            if (row == null) {
                outbox.deleteIfGeneration(WritingOutboxKinds.CREATE, entry.entityId, entry.generation)
                continue
            }
            try {
                val created =
                    api.createWriting(
                        CreateWritingRequest(
                            id = row.id,
                            name = entry.name ?: row.name,
                            type = row.type,
                            parentId = row.parentId,
                        ),
                    )
                mainDb.writeTransaction {
                    val latest = mainDb.writingDao().get(row.id) ?: return@writeTransaction
                    mainDb.writingDao().upsert(
                        latest.copy(
                            name = created.name.ifBlank { latest.name },
                            type = created.type.ifBlank { latest.type },
                            parentId = created.parentId,
                            updatedAt = created.updatedAt.ifBlank { latest.updatedAt },
                            updatedAtMillis =
                                IsoTime.parseOrNull(created.updatedAt) ?: latest.updatedAtMillis,
                        ),
                    )
                }
                outbox.deleteIfGeneration(WritingOutboxKinds.CREATE, entry.entityId, entry.generation)
                clearWritingFailure(entry.entityId)
            } catch (error: NostosError) {
                val status = error.definiteWriteRejectionStatus()
                if (status != null) {
                    outbox.deleteIfGeneration(WritingOutboxKinds.CREATE, entry.entityId, entry.generation)
                    repo.removeWriting(row.id)
                    recordWritingFailure(
                        entityId = row.id,
                        writingId = row.id,
                        noteId = null,
                        status = status,
                        message = error.writeRejectionMessage(),
                    )
                } else {
                    throw error
                }
            }
        }
        // 2. Attach kept notes to documents that now exist on the server.
        for (entry in outbox.forKind(WritingOutboxKinds.ATTACH)) {
            val noteId = entry.noteId
            if (noteId == null) {
                outbox.deleteIfGeneration(WritingOutboxKinds.ATTACH, entry.entityId, entry.generation)
                continue
            }
            // A note made or changed offline goes up with the next library sync,
            // which asks for this sync again. Until then the server refuses it.
            if (mainDb.outboxDao().get(OutboxKinds.ANNOTATION, noteId) != null) continue
            val writing = mainDb.writingDao().get(entry.writingId)
            if (writing == null || mainDb.writingNoteDao().get(entry.writingId, noteId) == null) {
                outbox.deleteIfGeneration(WritingOutboxKinds.ATTACH, entry.entityId, entry.generation)
                continue
            }
            try {
                val kept = api.attachWritingNote(entry.writingId, noteId)
                val stillKept =
                    outbox.get(WritingOutboxKinds.DETACH, entry.entityId) == null &&
                        mainDb.writingNoteDao().get(entry.writingId, noteId) != null
                if (stillKept) {
                    mainDb.writeTransaction {
                        mainDb.writingNoteDao().upsert(kept.toEntity(entry.writingId))
                    }
                }
                outbox.deleteIfGeneration(WritingOutboxKinds.ATTACH, entry.entityId, entry.generation)
                clearWritingFailure(entry.entityId)
            } catch (error: NostosError) {
                val status = error.definiteWriteRejectionStatus()
                if (status != null) {
                    outbox.deleteIfGeneration(WritingOutboxKinds.ATTACH, entry.entityId, entry.generation)
                    mainDb.writeTransaction {
                        mainDb.writingNoteDao().delete(entry.writingId, noteId)
                    }
                    val detail = error.writeRejectionMessage()
                    recordWritingFailure(
                        entityId = entry.entityId,
                        writingId = entry.writingId,
                        noteId = noteId,
                        status = status,
                        message = detail,
                    )
                    if (status == 404 && detail?.contains("writing", ignoreCase = true) == true) {
                        repo.removeWriting(entry.writingId)
                    }
                } else {
                    throw error
                }
            }
        }
        // 3. Remove detached notes.
        for (entry in outbox.forKind(WritingOutboxKinds.DETACH)) {
            val noteId = entry.noteId
            if (noteId == null) {
                outbox.deleteIfGeneration(WritingOutboxKinds.DETACH, entry.entityId, entry.generation)
                continue
            }
            try {
                api.detachWritingNote(entry.writingId, noteId)
                outbox.deleteIfGeneration(WritingOutboxKinds.DETACH, entry.entityId, entry.generation)
                clearWritingFailure(entry.entityId)
            } catch (error: NostosError) {
                val status = error.definiteWriteRejectionStatus()
                if (status != null) {
                    outbox.deleteIfGeneration(WritingOutboxKinds.DETACH, entry.entityId, entry.generation)
                    recordWritingFailure(
                        entityId = entry.entityId,
                        writingId = entry.writingId,
                        noteId = noteId,
                        status = status,
                        message = error.writeRejectionMessage(),
                    )
                    if (status == 404) {
                        repo.removeWriting(entry.writingId)
                    }
                } else {
                    throw error
                }
            }
        }
        // 4. Pull the whole tree and reconcile local metadata.
        val serverWritings = api.writings().writings
        repo.applyServerWritings(serverWritings)
    }

    private suspend fun refreshWritingLocked(
        api: NostosApi,
        writingId: String,
    ): Boolean {
        if (!supportsWritings()) return false
        val repo = writingRepository()
        val content =
            try {
                api.writing(writingId)
            } catch (error: NostosError) {
                val status = error.definiteWriteRejectionStatus()
                if (status == null) return false
                if (status == 404) repo.removeWriting(writingId)
                recordWritingFailure(
                    entityId = writingId,
                    writingId = writingId,
                    noteId = null,
                    status = status,
                    message = error.writeRejectionMessage(),
                )
                return true
            }
        val notes =
            try {
                api.writingNotes(writingId)
            } catch (error: NostosError) {
                val status = error.definiteWriteRejectionStatus()
                if (status == null) return false
                if (status == 404) {
                    repo.removeWriting(writingId)
                    recordWritingFailure(
                        entityId = writingId,
                        writingId = writingId,
                        noteId = null,
                        status = status,
                        message = error.writeRejectionMessage(),
                    )
                } else {
                    recordWritingFailure(
                        entityId = writingId,
                        writingId = writingId,
                        noteId = null,
                        status = status,
                        message = error.writeRejectionMessage(),
                    )
                }
                return true
            }
        repo.applyServerContent(content, notes)
        clearWritingFailure(writingId)
        return true
    }

    private suspend fun clearWritingFailure(entityId: String) {
        captureDb.writeTransaction {
            captureDb.writingFailureDao().clear(LibraryWriteKind.Writing.wire, entityId)
        }
    }

    private suspend fun recordWritingFailure(
        entityId: String,
        writingId: String,
        noteId: String?,
        status: Int,
        message: String?,
    ) {
        captureDb.writeTransaction {
            captureDb.writingFailureDao().upsert(
                WritingFailureEntity(
                    kind = LibraryWriteKind.Writing.wire,
                    entityId = entityId,
                    writingId = writingId,
                    noteId = noteId,
                    status = status,
                    message = message,
                    failedAtMillis = clock.nowMillis(),
                ),
            )
        }
    }

    companion object {
        const val CHUNK_BYTES: Int = 512 * 1024
        private const val INBOX_BOOK_KEY = "inbox_book_id"
    }
}

private fun NostosError.isPermanentFailure(): Boolean =
    when (this) {
        is NostosError.ServerError -> status in 400..499 && status != 408 && status != 429

        is NostosError.InsecureAddress,
        is NostosError.ServerTooOld,
        is NostosError.NotANostosServer,
        -> true

        else -> false
    }

private fun NostosError.toStepOutcome(): CaptureStepOutcome =
    if (isPermanentFailure()) CaptureStepOutcome.Failed else CaptureStepOutcome.Retry
