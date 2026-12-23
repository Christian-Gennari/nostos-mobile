package page.nostos.shared.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import page.nostos.shared.store.CaptureDatabase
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
) {
    companion object {
        /** How long a local delete waits before it is pushed, so Undo still works. */
        const val UNDO_WINDOW_MILLIS = 10_000L
    }

    /** Live entries: Next up in shelf order first, then Someday newest first. */
    fun observeAll(): Flow<List<ReadingListEntry>> =
        combine(
            db.readingListDao().observeLive(),
            db.readingListOutboxDao().observePendingEntityIds(),
        ) { rows, pendingIds ->
            val pending = pendingIds.toSet()
            rows.map { row -> row.toModel(pendingSync = row.id in pending) }
        }

    /** Number of queued To read changes waiting to sync. */
    fun observePendingCount(): Flow<Int> = db.readingListOutboxDao().observeCount()

    /** One live entry, or null when it does not exist or is awaiting delete. */
    suspend fun get(id: String): ReadingListEntry? =
        db.readingListDao().getLive(id)?.let { row ->
            val pending =
                db.readingListOutboxDao().get(ReadingListOutboxKinds.ITEM, id) != null ||
                    db.readingListOutboxDao().get(ReadingListOutboxKinds.DELETE, id) != null
            row.toModel(pendingSync = pending)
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
                )
            db.readingListDao().upsert(entity)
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
     * Deletes an entry with a tombstone, queueing the server delete after the
     * undo window. Returns false when the entry does not exist.
     */
    suspend fun delete(id: String): Boolean =
        db.writeTransaction {
            val existing = db.readingListDao().getLive(id) ?: return@writeTransaction false
            val now = clock.nowMillis()
            db.readingListDao().upsert(existing.copy(deletedAtMillis = now, updatedAtMillis = now))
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
    ) {
        val existing = db.readingListOutboxDao().get(kind, entityId)
        db
            .readingListOutboxDao()
            .upsert(
                ReadingListOutboxEntity(
                    kind = kind,
                    entityId = entityId,
                    generation = (existing?.generation ?: 0L) + 1L,
                    queuedAtMillis = now,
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

internal fun ReadingListItemEntity.toModel(pendingSync: Boolean = false): ReadingListEntry =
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
    )
