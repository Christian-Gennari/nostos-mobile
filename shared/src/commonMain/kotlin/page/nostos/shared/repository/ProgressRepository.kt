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
 * applied at once while the book is closed on this phone; while the reader has
 * it open, the newer position is exposed as a remote position to offer.
 *
 * [openBooks] must be the same registry the sync engine uses.
 */
class ProgressRepository(
    private val db: NostosDatabase,
    private val clock: LocalClock = LocalClock.System,
    val openBooks: OpenBooks = OpenBooks(),
) {
    /** Marks the book as open in the reader; a sync will offer new positions. */
    fun openBook(bookId: String) {
        openBooks.open(bookId)
    }

    /** Marks the book as closed; a sync may apply the server position directly. */
    fun closeBook(bookId: String) {
        openBooks.close(bookId)
    }

    /** Local progress and, when the server is ahead and the book is open, the offered remote position. */
    fun observe(bookId: String): Flow<ProgressState?> = db.progressDao().observe(bookId).map { it?.toState() }

    /** One book's progress state, or null when never read. */
    suspend fun get(bookId: String): ProgressState? = db.progressDao().get(bookId)?.toState()

    /**
     * Saves a local reading position and queues it for sync in the same
     * transaction. The timestamp uses server time (device clock plus the
     * learned offset), so a wrong phone clock does not win or lose wrongly.
     * [positionSeconds] and [playbackRate] are kept unless given.
     */
    suspend fun save(
        bookId: String,
        locator: String,
        percent: Double,
        readingStatus: ReadingStatus = ReadingStatus.Reading,
        positionSeconds: Double? = null,
        playbackRate: Double? = null,
    ) {
        db.writeTransaction {
            saveLocked(
                bookId = bookId,
                locator = locator,
                percent = percent,
                readingStatus = readingStatus,
                positionSeconds = positionSeconds,
                playbackRate = playbackRate,
            )
        }
    }

    private suspend fun saveLocked(
        bookId: String,
        locator: String,
        percent: Double,
        readingStatus: ReadingStatus,
        positionSeconds: Double?,
        playbackRate: Double?,
        explicitStatus: Boolean = false,
        reopenPending: Boolean? = null,
    ) {
        val now = db.effectiveNowMillis(clock)
        val existing = db.progressDao().get(bookId)
        val book = db.bookDao().get(bookId)
        val existingFinished =
            existing?.readingStatus == ReadingStatus.Finished.wire ||
                book?.readingStatus == ReadingStatus.Finished.wire
        // Ordinary position writes never revert a finished book to reading.
        val effectiveStatus =
            if (!explicitStatus && existingFinished && readingStatus != ReadingStatus.Finished) {
                ReadingStatus.Finished
            } else {
                readingStatus
            }
        val unread = effectiveStatus == ReadingStatus.Unread
        val clampedPercent = if (unread) 0.0 else percent.coerceIn(0.0, 100.0)
        val storedLocator = if (unread) "" else locator
        val storedSeconds =
            if (unread) {
                null
            } else {
                positionSeconds ?: existing?.positionSeconds ?: parseAudioSeconds(storedLocator)
            }
        val storedRate =
            if (unread) {
                existing?.playbackRate
            } else {
                (playbackRate ?: existing?.playbackRate)?.let(::clampPlaybackRate)
            }
        val storedReopenPending =
            when {
                reopenPending != null -> reopenPending
                explicitStatus -> false
                else -> existing?.reopenPending ?: false
            }
        // Keep an offer until it is accepted, dismissed, or the server
        // confirms our newer position; a page turn alone must not drop it.
        val keepRemote = existing?.remoteUpdatedAtMillis != null
        val entity =
            ProgressEntity(
                bookId = bookId,
                locator = storedLocator,
                percent = clampedPercent,
                readingStatus = effectiveStatus.wire,
                updatedAtMillis = now,
                serverUpdatedAtMillis = existing?.serverUpdatedAtMillis,
                remoteLocator = if (keepRemote) existing.remoteLocator else null,
                remotePercent = if (keepRemote) existing.remotePercent else null,
                remoteReadingStatus = if (keepRemote) existing.remoteReadingStatus else null,
                remoteUpdatedAtMillis = if (keepRemote) existing.remoteUpdatedAtMillis else null,
                positionSeconds = storedSeconds,
                playbackRate = storedRate,
                reopenPending = storedReopenPending,
            )
        db.progressDao().upsert(entity)
        db.outboxDao().enqueue(OutboxKinds.PROGRESS, bookId, now)
        if (book != null) {
            if (unread) {
                db
                    .bookDao()
                    .updateProgressSummary(bookId, ReadingStatus.Unread.wire, 0.0, null, null, null)
            } else {
                val finishedAt =
                    if (effectiveStatus == ReadingStatus.Finished) {
                        book.finishedAtMillis ?: now
                    } else {
                        null
                    }
                db
                    .bookDao()
                    .updateProgressSummary(
                        bookId = bookId,
                        readingStatus = effectiveStatus.wire,
                        percent = clampedPercent,
                        location = storedLocator.ifEmpty { null },
                        lastReadAtMillis = now,
                        finishedAtMillis = finishedAt,
                    )
            }
        }
    }

    /**
     * Explicit "Read again": leaves finished status at once, stores the new
     * place and queues the PROGRESS write with `reopen` set for sync. Finished
     * sibling editions of the same work are cleared too, so the work does not
     * keep re-entering finished lookup from a stale sibling.
     */
    suspend fun reopen(
        bookId: String,
        locator: String,
        percent: Double,
        positionSeconds: Double? = null,
        playbackRate: Double? = null,
    ) {
        db.writeTransaction {
            saveLocked(
                bookId = bookId,
                locator = locator,
                percent = percent,
                readingStatus = ReadingStatus.Reading,
                positionSeconds = positionSeconds,
                playbackRate = playbackRate,
                explicitStatus = true,
                reopenPending = true,
            )
            val book = db.bookDao().get(bookId)
            if (book != null && book.workId.isNotBlank()) {
                val siblings = db.bookDao().getByWorkId(book.workId).filter { it.id != bookId }
                for (sibling in siblings) {
                    val siblingProgress = db.progressDao().get(sibling.id)
                    val siblingFinished =
                        sibling.readingStatus == ReadingStatus.Finished.wire ||
                            siblingProgress?.readingStatus == ReadingStatus.Finished.wire
                    if (siblingFinished) {
                        saveLocked(
                            bookId = sibling.id,
                            locator = siblingProgress?.locator.orEmpty(),
                            percent = siblingProgress?.percent ?: 0.0,
                            readingStatus = ReadingStatus.Reading,
                            positionSeconds = siblingProgress?.positionSeconds,
                            playbackRate = siblingProgress?.playbackRate,
                            explicitStatus = true,
                            reopenPending = true,
                        )
                    }
                }
            }
        }
    }

    /**
     * Explicitly restores a previously saved place and its reading metadata,
     * used by lookup Undo. Unlike ordinary saves it never forces Finished back
     * on a restored Reading or Unread row, and it restores the finished date.
     */
    suspend fun restoreProgress(
        bookId: String,
        locator: String,
        percent: Double,
        readingStatus: ReadingStatus,
        finishedAtMillis: Long? = null,
        reopenPending: Boolean = false,
        positionSeconds: Double? = null,
    ) {
        db.writeTransaction {
            val now = db.effectiveNowMillis(clock)
            val existing = db.progressDao().get(bookId)
            val book = db.bookDao().get(bookId)
            val unread = readingStatus == ReadingStatus.Unread
            val clampedPercent = if (unread) 0.0 else percent.coerceIn(0.0, 100.0)
            val storedLocator = if (unread) "" else locator
            val storedSeconds =
                if (unread) {
                    null
                } else {
                    positionSeconds ?: parseAudioSeconds(storedLocator) ?: existing?.positionSeconds
                }
            val keepRemote = existing?.remoteUpdatedAtMillis != null
            val entity =
                ProgressEntity(
                    bookId = bookId,
                    locator = storedLocator,
                    percent = clampedPercent,
                    readingStatus = readingStatus.wire,
                    updatedAtMillis = now,
                    serverUpdatedAtMillis = existing?.serverUpdatedAtMillis,
                    remoteLocator = if (keepRemote) existing.remoteLocator else null,
                    remotePercent = if (keepRemote) existing.remotePercent else null,
                    remoteReadingStatus = if (keepRemote) existing.remoteReadingStatus else null,
                    remoteUpdatedAtMillis = if (keepRemote) existing.remoteUpdatedAtMillis else null,
                    positionSeconds = storedSeconds,
                    playbackRate = existing?.playbackRate,
                    reopenPending = if (unread) false else reopenPending,
                )
            // Restore the exact reading metadata, including a finished date when given.
            db.progressDao().upsert(entity)
            db.outboxDao().enqueue(OutboxKinds.PROGRESS, bookId, now)
            if (book != null) {
                if (unread) {
                    db
                        .bookDao()
                        .updateProgressSummary(bookId, ReadingStatus.Unread.wire, 0.0, null, null, null)
                } else {
                    db
                        .bookDao()
                        .updateProgressSummary(
                            bookId = bookId,
                            readingStatus = readingStatus.wire,
                            percent = clampedPercent,
                            location = storedLocator.ifEmpty { null },
                            lastReadAtMillis = now,
                            finishedAtMillis = finishedAtMillis,
                        )
                }
            }
        }
    }

    /**
     * Sets the reading status of one book, reusing the PROGRESS outbox row.
     * Unread resets the position, percent and dates; Reading clears the finished
     * date and keeps the place; Finished sets 100% and the finished date.
     */
    suspend fun setReadingStatus(
        bookId: String,
        status: ReadingStatus,
    ) {
        setReadingStatus(listOf(bookId), status)
    }

    /**
     * Sets the reading status of a list of editions, each with its own PROGRESS
     * outbox row. Unread resets position, percent and dates.
     */
    suspend fun setReadingStatus(
        bookIds: List<String>,
        status: ReadingStatus,
    ) {
        val ids = bookIds.distinct()
        if (ids.isEmpty()) return
        db.writeTransaction {
            for (bookId in ids) {
                val existing = db.progressDao().get(bookId)
                when (status) {
                    ReadingStatus.Unread -> {
                        saveLocked(
                            bookId = bookId,
                            locator = "",
                            percent = 0.0,
                            readingStatus = ReadingStatus.Unread,
                            positionSeconds = null,
                            playbackRate = null,
                            explicitStatus = true,
                        )
                    }

                    ReadingStatus.Reading -> {
                        saveLocked(
                            bookId = bookId,
                            locator = existing?.locator.orEmpty(),
                            percent = existing?.percent ?: 0.0,
                            readingStatus = ReadingStatus.Reading,
                            positionSeconds = existing?.positionSeconds,
                            playbackRate = existing?.playbackRate,
                            explicitStatus = true,
                        )
                    }

                    ReadingStatus.Finished -> {
                        saveLocked(
                            bookId = bookId,
                            locator = existing?.locator.orEmpty(),
                            percent = 100.0,
                            readingStatus = ReadingStatus.Finished,
                            positionSeconds = existing?.positionSeconds,
                            playbackRate = existing?.playbackRate,
                            explicitStatus = true,
                        )
                    }
                }
            }
        }
    }

    /** Sets the reading status of one book and all its local editions (same work). */
    suspend fun setReadingStatusForWork(
        bookId: String,
        status: ReadingStatus,
    ) {
        val book = db.bookDao().get(bookId) ?: return
        val ids =
            if (book.workId.isBlank()) {
                listOf(book.id)
            } else {
                db
                    .bookDao()
                    .getByWorkId(book.workId)
                    .map { it.id }
                    .ifEmpty { listOf(book.id) }
            }
        setReadingStatus(ids, status)
    }

    /**
     * Saves a paper book's page as locator `{"page":n}` with the PDF reader's
     * percentage rule: floor(page / pageCount * 100), clamped to 1..100 (0
     * without a positive page count). The last page counts as Finished; any
     * earlier page counts as Reading.
     */
    suspend fun setPaperPage(
        bookId: String,
        page: Int,
    ) {
        val count =
            db
                .bookDao()
                .get(bookId)
                ?.pageCount
                ?.takeIf { it > 0 }
        val clampedPage = clampPaperPage(page, count)
        val percent = paperPagePercent(clampedPage, count)
        val finished = count != null && clampedPage >= count
        db.writeTransaction {
            saveLocked(
                bookId = bookId,
                locator = writePaperPage(clampedPage),
                percent = percent,
                readingStatus = if (finished) ReadingStatus.Finished else ReadingStatus.Reading,
                positionSeconds = null,
                playbackRate = null,
                explicitStatus = true,
            )
        }
    }

    /**
     * Saves an audiobook playhead, its percent and playback speed in one
     * local transaction and queues the position for sync.
     */
    suspend fun saveAudio(
        bookId: String,
        positionSeconds: Double,
        durationSeconds: Double?,
        readingStatus: ReadingStatus = ReadingStatus.Reading,
        playbackRate: Double? = null,
    ) {
        val seconds = if (positionSeconds.isFinite()) positionSeconds.coerceAtLeast(0.0) else 0.0
        val duration = durationSeconds?.takeIf { it.isFinite() && it > 0.0 }
        val percent =
            when {
                readingStatus == ReadingStatus.Finished -> 100.0
                duration != null -> (seconds / duration * 100.0).coerceIn(0.0, 100.0)
                else -> 0.0
            }
        save(
            bookId = bookId,
            locator = "audio:${formatAudioSeconds(seconds)}",
            percent = percent,
            readingStatus = readingStatus,
            positionSeconds = seconds,
            playbackRate = playbackRate,
        )
    }

    private fun clampPlaybackRate(value: Double): Double =
        if (value.isFinite()) {
            // A Float speed arrives as 1.149999976; the wire carries 1.15.
            kotlin.math.round(value.coerceIn(0.5, 3.0) * 100.0) / 100.0
        } else {
            1.0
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
                    positionSeconds = parseAudioSeconds(locator) ?: existing.positionSeconds,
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
                        .updateProgressSummary(bookId, status, percent, locator.ifEmpty { null }, effective, finishedAt)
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
