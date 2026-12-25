package page.nostos.shared.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import page.nostos.shared.store.CaptureDatabase
import page.nostos.shared.store.OutboxKinds
import page.nostos.shared.store.ReadingListDismissedSuggestionEntity
import page.nostos.shared.store.ReadingListFailureEntity
import page.nostos.shared.store.ReadingListItemEntity
import page.nostos.shared.store.ReadingListOutboxEntity
import page.nostos.shared.store.ReadingListOutboxKinds
import page.nostos.shared.store.writeTransaction
import page.nostos.shared.util.LocalClock
import page.nostos.shared.util.UuidV7
import kotlin.random.Random

/**
 * The offline-first To read list. Every change writes the row and its queued
 * outbox entry in one transaction on [CaptureDatabase]; the sync engine later
 * pushes the queued work to `/mobile/v1/reading-list`.
 */
class ReadingListRepository(
    private val db: CaptureDatabase,
    private val clock: LocalClock = LocalClock.System,
    private val random: Random = Random.Default,
    /** When given, link and acquired writes require `reading_list_link`. */
    private val serverFeatures: ServerFeatures? = null,
) {
    companion object {
        /** How long a local delete waits before it is pushed, so Undo still works. */
        const val UNDO_WINDOW_MILLIS = 10_000L
    }

    private suspend fun supports(feature: String): Boolean = serverFeatures?.supports(feature) ?: true

    /** Live entries: Next up in shelf order first, then Someday newest first. */
    fun observeAll(): Flow<List<ReadingListEntry>> =
        combine(
            db.readingListDao().observeLive(),
            db.readingListOutboxDao().observePendingEntityIds(),
            db.readingListDismissedSuggestionDao().observeAll(),
        ) { rows, pendingIds, dismissed ->
            val pending = pendingIds.toSet()
            val dismissedByEntry = dismissed.groupBy({ it.entryId }, { it.bookId })
            rows.map { row ->
                row.toModel(
                    pendingSync = row.id in pending,
                    dismissedSuggestionBookIds = dismissedByEntry[row.id].orEmpty().toSet(),
                )
            }
        }

    /** Number of queued To read changes waiting to sync. */
    fun observePendingCount(): Flow<Int> = db.readingListOutboxDao().observeCount()

    /** Refused queued link or acquired writes, newest first, until dismissed. */
    fun observeFailures(): Flow<List<LibraryWriteFailure>> =
        db.readingListFailureDao().observeAll().map { rows -> rows.map { it.toModel() } }

    /** Refused queued link or acquired writes for one entry. */
    fun observeFailuresFor(entityId: String): Flow<List<LibraryWriteFailure>> =
        db.readingListFailureDao().observeFor(entityId).map { rows -> rows.map { it.toModel() } }

    /** Dismisses one stored refusal. */
    suspend fun clearFailure(
        kind: LibraryWriteKind,
        entityId: String,
    ) {
        db.writeTransaction { db.readingListFailureDao().clear(kind.wire, entityId) }
    }

    /** Dismisses every stored refusal for one entry. */
    suspend fun clearFailuresFor(entityId: String) {
        db.writeTransaction { db.readingListFailureDao().clearFor(entityId) }
    }

    /** One live entry, or null when it does not exist or is awaiting delete/acquire. */
    suspend fun get(id: String): ReadingListEntry? =
        db.readingListDao().getLive(id)?.let { row ->
            val pending =
                db.readingListOutboxDao().get(ReadingListOutboxKinds.ITEM, id) != null ||
                    db.readingListOutboxDao().get(ReadingListOutboxKinds.DELETE, id) != null ||
                    db.readingListOutboxDao().get(ReadingListOutboxKinds.LINK, id) != null ||
                    db.readingListOutboxDao().get(ReadingListOutboxKinds.ACQUIRED, id) != null
            val dismissed =
                db
                    .readingListDismissedSuggestionDao()
                    .forEntry(id)
                    .map { it.bookId }
                    .toSet()
            row.toModel(pendingSync = pending, dismissedSuggestionBookIds = dismissed)
        }

    /**
     * Adds or edits an entry, queueing it for the next sync. A blank title is
     * rejected with [IllegalArgumentException].
     */
    suspend fun save(draft: ReadingListDraft): String =
        db.writeTransaction {
            val now = clock.nowMillis()
            val title = draft.title.trim()
            require(title.isNotEmpty()) { "A reading list entry needs a title." }
            val existing = draft.id?.let { db.readingListDao().getLive(it) }
            if (draft.id != null) require(existing != null) { "Unknown reading list entry: ${draft.id}" }
            val id = existing?.id ?: UuidV7.newId(now, random)
            val wasNextUp = existing != null && existing.nextPosition != null
            val nextPosition =
                when {
                    draft.isNextUp && wasNextUp -> existing.nextPosition
                    draft.isNextUp -> (db.readingListDao().maxNextPosition() ?: -1) + 1
                    else -> null
                }
            val requestedBook = draft.bookId.clean()
            val bookId = requestedBook ?: existing?.bookId
            val linkedBookId = requestedBook ?: existing?.linkedBookId
            val entity =
                ReadingListItemEntity(
                    id = id,
                    serverId = existing?.serverId,
                    title = title,
                    author = draft.author.clean(),
                    isbn = draft.isbn.clean(),
                    notes = draft.notes.clean(),
                    recommendedBy = draft.recommendedBy.clean(),
                    publishedDate = draft.publishedDate.clean(),
                    bookId = bookId,
                    linkedBookId = linkedBookId,
                    coverUrl = existing?.coverUrl,
                    coverVersion = existing?.coverVersion,
                    nextPosition = nextPosition,
                    createdAtMillis = existing?.createdAtMillis ?: now,
                    updatedAtMillis = now,
                    deletedAtMillis = null,
                    suggestedBooksJson = existing?.suggestedBooksJson,
                )
            db.readingListDao().upsert(entity)
            if (requestedBook != null) {
                db.readingListOutboxDao().delete(ReadingListOutboxKinds.LINK, id)
            }
            enqueue(ReadingListOutboxKinds.ITEM, id, now)
            // A new row only touches the order when it starts on the shelf; an
            // edit only when it adds or removes the row from the shelf.
            if (existing == null) {
                if (draft.isNextUp) enqueueOrder(now)
            } else if (wasNextUp != draft.isNextUp) {
                enqueueOrder(now)
            }
            id
        }

    /** Moves an entry onto or off the Next up shelf. */
    suspend fun setNextUp(
        id: String,
        nextUp: Boolean,
    ): Boolean =
        db.writeTransaction {
            val existing = db.readingListDao().getLive(id) ?: return@writeTransaction false
            val now = clock.nowMillis()
            val wasNextUp = existing.nextPosition != null
            if (wasNextUp == nextUp) return@writeTransaction true
            val updated =
                existing.copy(
                    nextPosition =
                        if (nextUp) {
                            (db.readingListDao().maxNextPosition() ?: -1) + 1
                        } else {
                            null
                        },
                    updatedAtMillis = now,
                )
            db.readingListDao().upsert(updated)
            if (!nextUp) normalizeShelf(now)
            enqueue(ReadingListOutboxKinds.ITEM, id, now)
            enqueueOrder(now)
            true
        }

    /** Moves a Next up entry one slot up or down on the shelf. */
    suspend fun moveNextUp(
        id: String,
        up: Boolean,
    ): Boolean =
        db.writeTransaction {
            val shelf = db.readingListDao().nextUpLive()
            val index = shelf.indexOfFirst { it.id == id }
            if (index < 0) return@writeTransaction false
            val target = if (up) index - 1 else index + 1
            if (target !in shelf.indices) return@writeTransaction false
            val now = clock.nowMillis()
            val reordered = shelf.toMutableList()
            val moving = reordered.removeAt(index)
            reordered.add(target, moving)
            val updatedRows =
                reordered.mapIndexed { position, row ->
                    row.copy(nextPosition = position, updatedAtMillis = now)
                }
            db.readingListDao().upsertAll(updatedRows)
            enqueue(ReadingListOutboxKinds.ITEM, id, now)
            enqueueOrder(now)
            true
        }

    /**
     * Unlinks the entry from its library book (`book_id: null`) and queues the
     * link route. The server also stops suggesting automatic matches.
     */
    suspend fun unlink(id: String): LibraryWriteResult {
        if (!supports(ServerFeatures.READING_LIST_LINK)) {
            return LibraryWriteResult.Unsupported(ServerFeatures.READING_LIST_LINK)
        }
        return db.writeTransaction {
            val existing =
                db.readingListDao().getLive(id)
                    ?: return@writeTransaction LibraryWriteResult.Invalid("Unknown reading list entry")
            val now = clock.nowMillis()
            db.readingListDao().upsert(
                existing.copy(
                    bookId = null,
                    linkedBookId = null,
                    coverUrl = null,
                    coverVersion = null,
                    updatedAtMillis = now,
                ),
            )
            enqueue(
                ReadingListOutboxKinds.LINK,
                id,
                now,
                encodeReadingListLinkPayload(ReadingListLinkPayload(bookId = null)),
            )
            db.readingListFailureDao().clear(OutboxKinds.READING_LIST_WRITE, id)
            LibraryWriteResult.Queued(id)
        }
    }

    /**
     * Marks a To read entry as acquired: it disappears locally at once and
     * queues the acquired route, which writes the reason note on [bookId] and
     * removes the entry on the server.
     */
    suspend fun markAcquired(
        entryId: String,
        bookId: String,
    ): LibraryWriteResult {
        if (!supports(ServerFeatures.READING_LIST_LINK)) {
            return LibraryWriteResult.Unsupported(ServerFeatures.READING_LIST_LINK)
        }
        val targetBook = bookId.trim()
        if (targetBook.isEmpty()) return LibraryWriteResult.Invalid("A book is required")
        return db.writeTransaction {
            val existing =
                db.readingListDao().getLive(entryId)
                    ?: return@writeTransaction LibraryWriteResult.Invalid("Unknown reading list entry")
            val now = clock.nowMillis()
            db.readingListDao().upsert(
                existing.copy(
                    deletedAtMillis = now,
                    updatedAtMillis = now,
                ),
            )
            db.readingListOutboxDao().delete(ReadingListOutboxKinds.LINK, entryId)
            db.readingListOutboxDao().delete(ReadingListOutboxKinds.DELETE, entryId)
            enqueue(
                ReadingListOutboxKinds.ACQUIRED,
                entryId,
                now,
                encodeReadingListAcquiredPayload(ReadingListAcquiredPayload(bookId = targetBook)),
            )
            if (existing.nextPosition != null) {
                normalizeShelf(now)
                enqueueOrder(now)
            }
            db.readingListFailureDao().clear(OutboxKinds.READING_LIST_WRITE, entryId)
            LibraryWriteResult.Queued(entryId)
        }
    }

    /** Hides one suggested library book on this phone until dismissed suggestions are cleared. */
    suspend fun dismissSuggestion(
        entryId: String,
        bookId: String,
    ): Boolean =
        db.writeTransaction {
            val existing = db.readingListDao().getLive(entryId) ?: return@writeTransaction false
            val current = decodeSuggestedBooks(existing.suggestedBooksJson)
            if (current.none { it.id == bookId }) return@writeTransaction false
            db.readingListDismissedSuggestionDao().upsert(
                ReadingListDismissedSuggestionEntity(
                    entryId = entryId,
                    bookId = bookId,
                    dismissedAtMillis = clock.nowMillis(),
                ),
            )
            true
        }

    /** Hides every current suggestion of the entry on this phone. */
    suspend fun dismissSuggestions(entryId: String): Boolean =
        db.writeTransaction {
            val existing = db.readingListDao().getLive(entryId) ?: return@writeTransaction false
            val current = decodeSuggestedBooks(existing.suggestedBooksJson)
            if (current.isEmpty()) return@writeTransaction true
            val now = clock.nowMillis()
            db.readingListDismissedSuggestionDao().upsertAll(
                current.map {
                    ReadingListDismissedSuggestionEntity(
                        entryId = entryId,
                        bookId = it.id,
                        dismissedAtMillis = now,
                    )
                },
            )
            true
        }

    /** Shows dismissed suggestions for the entry again. */
    suspend fun clearDismissedSuggestions(entryId: String): Boolean =
        db.writeTransaction {
            if (db.readingListDao().getLive(entryId) == null) return@writeTransaction false
            db.readingListDismissedSuggestionDao().deleteForEntry(entryId)
            true
        }

    /**
     * Deletes an entry with a tombstone, queueing the server delete after the
     * undo window. Returns false when the entry does not exist.
     */
    suspend fun delete(id: String): Boolean =
        db.writeTransaction {
            val existing = db.readingListDao().getLive(id) ?: return@writeTransaction false
            val now = clock.nowMillis()
            db.readingListDao().upsert(existing.copy(deletedAtMillis = now, updatedAtMillis = now))
            db.readingListOutboxDao().delete(ReadingListOutboxKinds.LINK, id)
            enqueue(ReadingListOutboxKinds.DELETE, id, now)
            if (existing.nextPosition != null) {
                normalizeShelf(now)
                enqueueOrder(now)
            }
            true
        }

    /** Restores a deleted entry while its tombstone still exists. */
    suspend fun restore(id: String): Boolean =
        db.writeTransaction {
            val existing = db.readingListDao().get(id) ?: return@writeTransaction false
            if (existing.deletedAtMillis == null) return@writeTransaction false
            if (db.readingListOutboxDao().get(ReadingListOutboxKinds.ACQUIRED, id) != null) {
                return@writeTransaction false
            }
            val now = clock.nowMillis()
            db.readingListDao().upsert(existing.copy(deletedAtMillis = null, updatedAtMillis = now))
            db.readingListOutboxDao().delete(ReadingListOutboxKinds.DELETE, id)
            enqueue(ReadingListOutboxKinds.ITEM, id, now)
            true
        }

    /** How long until the first queued delete leaves its undo window, or null when none waits. */
    suspend fun nextDeferredDeleteDelayMillis(): Long? {
        val now = clock.nowMillis()
        return db
            .readingListOutboxDao()
            .forKind(ReadingListOutboxKinds.DELETE)
            .mapNotNull { entry ->
                val deletedAt = db.readingListDao().get(entry.entityId)?.deletedAtMillis ?: return@mapNotNull null
                (deletedAt + UNDO_WINDOW_MILLIS - now).coerceAtLeast(0L)
            }.minOrNull()
    }

    /** Rewrites shelf positions to 0..n-1 after a removal. */
    private suspend fun normalizeShelf(now: Long) {
        val shelf = db.readingListDao().nextUpLive()
        if (shelf.isEmpty()) return
        val updated = shelf.mapIndexed { position, row -> row.copy(nextPosition = position, updatedAtMillis = now) }
        db.readingListDao().upsertAll(updated)
    }

    private suspend fun enqueue(
        kind: String,
        entityId: String,
        now: Long,
        payload: String? = null,
    ) {
        val updated =
            db.readingListOutboxDao().get(kind, entityId)
        db
            .readingListOutboxDao()
            .upsert(
                ReadingListOutboxEntity(
                    kind = kind,
                    entityId = entityId,
                    generation = (updated?.generation ?: 0L) + 1L,
                    queuedAtMillis = now,
                    payload = payload,
                ),
            )
    }

    private suspend fun enqueueOrder(now: Long) =
        enqueue(
            ReadingListOutboxKinds.ORDER,
            ReadingListOutboxKinds.ORDER_ENTITY_ID,
            now,
        )
}

private fun String?.clean(): String? = this?.trim()?.takeIf { it.isNotEmpty() }

internal fun ReadingListItemEntity.toModel(
    pendingSync: Boolean = false,
    dismissedSuggestionBookIds: Set<String> = emptySet(),
): ReadingListEntry =
    ReadingListEntry(
        id = id,
        title = title,
        author = author,
        isbn = isbn,
        notes = notes,
        recommendedBy = recommendedBy,
        publishedDate = publishedDate,
        isNextUp = nextPosition != null,
        nextPosition = nextPosition,
        createdAtMillis = createdAtMillis,
        bookId = bookId,
        linkedBookId = linkedBookId,
        coverUrl = coverUrl,
        coverVersion = coverVersion,
        pendingSync = pendingSync,
        serverId = serverId,
        suggestedBooks = decodeSuggestedBooks(suggestedBooksJson),
        dismissedSuggestionBookIds = dismissedSuggestionBookIds,
    )

private fun ReadingListFailureEntity.toModel(): LibraryWriteFailure =
    LibraryWriteFailure(
        kind = LibraryWriteKind.fromWire(kind) ?: LibraryWriteKind.ReadingList,
        entityId = entityId,
        status = status,
        message = message,
        failedAtMillis = failedAtMillis,
    )
