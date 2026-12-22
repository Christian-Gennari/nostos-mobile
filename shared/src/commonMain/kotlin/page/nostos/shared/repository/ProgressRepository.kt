package page.nostos.shared.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import page.nostos.shared.store.NostosDatabase
import page.nostos.shared.store.OutboxKinds
import page.nostos.shared.store.ProgressEntity
import page.nostos.shared.store.effectiveNowMillis
import page.nostos.shared.store.enqueue
import page.nostos.shared.store.toState
import page.nostos.shared.store.writeTransaction
import page.nostos.shared.util.LocalClock

/**
 * Reads and edits reading positions. A newer position from another device is
 * exposed as a remote position for the reader to offer, never applied alone.
 */
class ProgressRepository(
    private val db: NostosDatabase,
    private val clock: LocalClock = LocalClock.System,
) {
    /** Local progress and, when the server is ahead, the offered remote position. */
    fun observe(bookId: String): Flow<ProgressState?> = db.progressDao().observe(bookId).map { it?.toState() }

    /** One book's progress state, or null when never read. */
    suspend fun get(bookId: String): ProgressState? = db.progressDao().get(bookId)?.toState()

    /**
     * Saves a local reading position and queues it for sync in the same
     * transaction. The timestamp uses server time (device clock plus the
     * learned offset), so a wrong phone clock does not win or lose wrongly.
     */
    suspend fun save(
        bookId: String,
        locator: String,
        percent: Double,
        readingStatus: ReadingStatus = ReadingStatus.Reading,
    ) {
        db.writeTransaction {
            val now = db.effectiveNowMillis(clock)
            val existing = db.progressDao().get(bookId)
            val unread = readingStatus == ReadingStatus.Unread
            val clampedPercent = if (unread) 0.0 else percent.coerceIn(0.0, 100.0)
            val storedLocator = if (unread) "" else locator
            val keepRemote = existing?.remoteUpdatedAtMillis != null && existing.remoteUpdatedAtMillis > now
            val entity =
                ProgressEntity(
                    bookId = bookId,
                    locator = storedLocator,
                    percent = clampedPercent,
                    readingStatus = if (unread) ReadingStatus.Unread.wire else readingStatus.wire,
                    updatedAtMillis = now,
                    serverUpdatedAtMillis = existing?.serverUpdatedAtMillis,
                    remoteLocator = if (keepRemote) existing.remoteLocator else null,
                    remotePercent = if (keepRemote) existing.remotePercent else null,
                    remoteReadingStatus = if (keepRemote) existing.remoteReadingStatus else null,
                    remoteUpdatedAtMillis = if (keepRemote) existing.remoteUpdatedAtMillis else null,
                )
            db.progressDao().upsert(entity)
            db.outboxDao().enqueue(OutboxKinds.PROGRESS, bookId, now)
            val book = db.bookDao().get(bookId)
            if (book != null) {
                if (unread) {
                    db
                        .bookDao()
                        .updateProgressSummary(bookId, ReadingStatus.Unread.wire, 0.0, null, null, null)
                } else {
                    val finishedAt =
                        if (readingStatus == ReadingStatus.Finished) {
                            book.finishedAtMillis ?: now
                        } else {
                            null
                        }
                    db
                        .bookDao()
                        .updateProgressSummary(
                            bookId = bookId,
                            readingStatus = readingStatus.wire,
                            percent = clampedPercent,
                            location = storedLocator,
                            lastReadAtMillis = now,
                            finishedAtMillis = finishedAt,
                        )
                }
            }
        }
    }

    /**
     * Jumps to the offered remote position: it becomes the local position
     * and is queued for sync. Returns false when there is no remote position.
     */
    suspend fun acceptRemote(bookId: String): Boolean =
        db.writeTransaction {
            val existing = db.progressDao().get(bookId) ?: return@writeTransaction false
            val remoteTime = existing.remoteUpdatedAtMillis ?: return@writeTransaction false
            val now = db.effectiveNowMillis(clock)
            val effective = maxOf(now, remoteTime)
            val status = existing.remoteReadingStatus ?: ReadingStatus.Reading.wire
            val locator = existing.remoteLocator.orEmpty()
            val percent = existing.remotePercent ?: 0.0
            val accepted =
                existing.copy(
                    locator = locator,
                    percent = percent,
                    readingStatus = status,
                    updatedAtMillis = effective,
                    remoteLocator = null,
                    remotePercent = null,
                    remoteReadingStatus = null,
                    remoteUpdatedAtMillis = null,
                )
            db.progressDao().upsert(accepted)
            db.outboxDao().enqueue(OutboxKinds.PROGRESS, bookId, effective)
            val book = db.bookDao().get(bookId)
            if (book != null) {
                val parsed = ReadingStatus.fromWire(status)
                if (parsed == ReadingStatus.Unread) {
                    db.bookDao().updateProgressSummary(bookId, status, 0.0, null, null, null)
                } else {
                    val finishedAt =
                        if (parsed == ReadingStatus.Finished) {
                            book.finishedAtMillis ?: effective
                        } else {
                            null
                        }
                    db
                        .bookDao()
                        .updateProgressSummary(bookId, status, percent, locator, effective, finishedAt)
                }
            }
            true
        }

    /** Hides the offered remote position without changing the local one. */
    suspend fun dismissRemote(bookId: String) {
        db.writeTransaction {
            val existing = db.progressDao().get(bookId) ?: return@writeTransaction
            if (existing.remoteUpdatedAtMillis == null) return@writeTransaction
            db
                .progressDao()
                .upsert(
                    existing.copy(
                        remoteLocator = null,
                        remotePercent = null,
                        remoteReadingStatus = null,
                        remoteUpdatedAtMillis = null,
                    ),
                )
        }
    }
}
