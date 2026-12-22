package page.nostos.shared.sync

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import page.nostos.shared.auth.AccountState
import page.nostos.shared.auth.SessionStore
import page.nostos.shared.auth.TokenStore
import page.nostos.shared.protocol.AnnotationsSyncRequest
import page.nostos.shared.protocol.AnnotationsSyncResponse
import page.nostos.shared.protocol.LibraryBookDto
import page.nostos.shared.protocol.NostosApi
import page.nostos.shared.protocol.NostosError
import page.nostos.shared.protocol.ProgressEntryDto
import page.nostos.shared.protocol.ProgressSyncRequest
import page.nostos.shared.protocol.ProgressSyncResponse
import page.nostos.shared.protocol.TopicsSyncRequest
import page.nostos.shared.protocol.TopicsSyncResponse
import page.nostos.shared.repository.ReadingStatus
import page.nostos.shared.store.AccountStates
import page.nostos.shared.store.AnnotationEntity
import page.nostos.shared.store.AnnotationFtsEntity
import page.nostos.shared.store.AnnotationTopicEntity
import page.nostos.shared.store.BookCollectionEntity
import page.nostos.shared.store.CollectionEntity
import page.nostos.shared.store.NostosDatabase
import page.nostos.shared.store.OutboxEntity
import page.nostos.shared.store.OutboxKinds
import page.nostos.shared.store.ProgressEntity
import page.nostos.shared.store.ServerAccountEntity
import page.nostos.shared.store.SyncCursorEntity
import page.nostos.shared.store.TopicEntity
import page.nostos.shared.store.TopicKindEntity
import page.nostos.shared.store.annotationSearchText
import page.nostos.shared.store.bookSearchText
import page.nostos.shared.store.effectiveNowMillis
import page.nostos.shared.store.replaceAnnotationIndex
import page.nostos.shared.store.replaceTopicIndex
import page.nostos.shared.store.toEntity
import page.nostos.shared.store.writeTransaction
import page.nostos.shared.util.IsoTime
import page.nostos.shared.util.LocalClock
import kotlin.random.Random

/** What the sync engine is doing, for the screens' sync indicator. */
data class SyncStatus(
    val running: Boolean = false,
    val lastSuccessAtMillis: Long? = null,
    val lastError: NostosError? = null,
    val signedOutByServer: Boolean = false,
    val retryAttempt: Int = 0,
    val nextRetryAtMillis: Long? = null,
    val pendingOutbox: Int = 0,
)

/** The outcome of one sync request. */
sealed interface SyncResult {
    /** Every step finished; counts are the items pushed in this round. */
    data class Success(
        val completedAtMillis: Long,
        val uploadedTopics: Int = 0,
        val uploadedAnnotations: Int = 0,
        val uploadedProgress: Int = 0,
        val libraryChanged: Boolean = false,
    ) : SyncResult

    /** The server refused the token; local data and outbox are kept. */
    data object SignedOut : SyncResult

    /** A step failed with a [NostosError]. */
    data class Failed(
        val error: NostosError,
    ) : SyncResult
}

/** Exponential retry delays with jitter. */
class Backoff(
    val baseDelayMillis: Long = 1_000,
    val maxDelayMillis: Long = 60_000,
    val jitterFraction: Double = 0.5,
) {
    init {
        require(baseDelayMillis > 0) { "baseDelayMillis must be positive" }
        require(maxDelayMillis >= baseDelayMillis) { "maxDelayMillis must not be smaller than baseDelayMillis" }
        require(jitterFraction in 0.0..1.0) { "jitterFraction must be between 0 and 1" }
    }

    /** The delay before [attempt] (starting at 1), jittered by [random]. */
    fun delayMillis(
        attempt: Int,
        random: Random = Random.Default,
    ): Long {
        val exponent = (attempt.coerceAtLeast(1) - 1).coerceAtMost(30)
        val shift = 1L shl exponent
        val exponential =
            if (baseDelayMillis > maxDelayMillis / shift) {
                maxDelayMillis
            } else {
                minOf(maxDelayMillis, baseDelayMillis * shift)
            }
        val low = (exponential * (1.0 - jitterFraction)).toLong().coerceAtLeast(1L)
        val high = maxOf(low, exponential)
        if (high <= low) return low
        return low + random.nextLong(high - low + 1L)
    }
}

/**
 * The sync loop: topics, annotations, progress, library.
 *
 * One sync runs at a time. A request made while a sync runs causes one more
 * round after it. Every server response is applied in one transaction with
 * its cursor, so cancelling or crashing at any point is safe and the next
 * round starts from the last committed cursor. A 401 marks the account signed
 * out by the server and keeps every local row and outbox entry.
 */
class SyncEngine(
    private val db: NostosDatabase,
    private val api: NostosApi,
    private val tokenStore: TokenStore,
    private val sessionStore: SessionStore,
    private val clock: LocalClock = LocalClock.System,
    private val backoff: Backoff = Backoff(),
    private val random: Random = Random.Default,
    private val scope: kotlinx.coroutines.CoroutineScope? = null,
    private val sleeper: suspend (Long) -> Unit = { delay(it) },
) {
    private val mutex = Mutex()
    private val signal = Channel<Unit>(Channel.CONFLATED)
    private val mutableStatus = MutableStateFlow(SyncStatus())
    private var backgroundJob: Job? = null

    /** Live sync state for the UI. */
    val status: StateFlow<SyncStatus> = mutableStatus.asStateFlow()

    /**
     * Runs a sync now and waits for it, including a queued follow-up round.
     * Never sleeps for retry; retries with backoff belong to [requestSync].
     */
    suspend fun syncNow(): SyncResult {
        signal.trySend(Unit)
        return mutex.withLock {
            drainLocked(forceFirst = true) ?: lastResult
        }
    }

    /**
     * Requests a sync and, when [scope] was given, schedules retries with
     * jittered backoff. A request during a running sync causes one more round
     * after it.
     */
    fun requestSync(): Job? {
        val background = scope ?: return null
        signal.trySend(Unit)
        if (backgroundJob?.isActive == true) return backgroundJob
        val job =
            background.launch {
                var attempt = 0
                while (isActive) {
                    val result = mutex.withLock { drainLocked(forceFirst = false) } ?: break
                    lastResult = result
                    when {
                        result is SyncResult.Failed && result.error.isRetryable() -> {
                            attempt += 1
                            val retryDelay = retryAfterDelay(result.error) ?: backoff.delayMillis(attempt, random)
                            mutableStatus.update {
                                it.copy(
                                    retryAttempt = attempt,
                                    nextRetryAtMillis = clock.nowMillis() + retryDelay,
                                    lastError = result.error,
                                )
                            }
                            sleeper(retryDelay)
                            signal.trySend(Unit)
                        }

                        result is SyncResult.SignedOut -> {
                            break
                        }

                        else -> {
                            if (result is SyncResult.Success) {
                                mutableStatus.update { it.copy(retryAttempt = 0, nextRetryAtMillis = null) }
                            }
                            break
                        }
                    }
                }
            }
        backgroundJob = job
        return job
    }

    private var lastResult: SyncResult = SyncResult.Success(completedAtMillis = 0)

    private suspend fun drainLocked(forceFirst: Boolean): SyncResult? {
        var last: SyncResult? = null
        if (forceFirst) {
            if (signal.tryReceive().isSuccess) {
                // Consumed this call's own request before the first round.
            }
            last = runRound()
            if (last is SyncResult.SignedOut) {
                while (signal.tryReceive().isSuccess) {
                    // Drop queued requests while signed out.
                }
                return last
            }
        }
        while (signal.tryReceive().isSuccess) {
            last = runRound()
            if (last is SyncResult.SignedOut) {
                while (signal.tryReceive().isSuccess) {
                    // Drop queued requests while signed out.
                }
                return last
            }
        }
        return last
    }

    private suspend fun runRound(): SyncResult {
        mutableStatus.update { it.copy(running = true) }
        try {
            val session = sessionStore.load()
            val account = db.serverAccountDao().get()
            if (session?.accountState == AccountState.SignedOutByServer) {
                markStatusSignedOut()
                return SyncResult.SignedOut
            }
            if (account?.state == AccountStates.SIGNED_OUT_BY_SERVER) {
                if (session?.accountState == AccountState.SignedIn) {
                    db.writeTransaction { db.serverAccountDao().setState(AccountStates.SIGNED_IN) }
                } else {
                    markStatusSignedOut()
                    return SyncResult.SignedOut
                }
            }
            tokenStore.load() ?: throw NostosError.Unauthorised
            ensureAccount(session)
            val uploadedTopics = syncTopicsStep()
            val uploadedAnnotations = syncAnnotationsStep()
            val uploadedProgress = syncProgressStep()
            val libraryChanged = syncLibraryStep()
            val now = clock.nowMillis()
            db.writeTransaction {
                if (db.serverAccountDao().count() > 0) db.serverAccountDao().setLastSyncAt(now)
            }
            val pending = db.outboxDao().count()
            mutableStatus.update {
                it.copy(
                    running = false,
                    lastSuccessAtMillis = now,
                    lastError = null,
                    signedOutByServer = false,
                    retryAttempt = 0,
                    nextRetryAtMillis = null,
                    pendingOutbox = pending,
                )
            }
            val success =
                SyncResult.Success(
                    completedAtMillis = now,
                    uploadedTopics = uploadedTopics,
                    uploadedAnnotations = uploadedAnnotations,
                    uploadedProgress = uploadedProgress,
                    libraryChanged = libraryChanged,
                )
            lastResult = success
            return success
        } catch (cancellation: CancellationException) {
            mutableStatus.update { it.copy(running = false) }
            throw cancellation
        } catch (unauthorised: NostosError.Unauthorised) {
            handleUnauthorised()
            return SyncResult.SignedOut
        } catch (error: NostosError) {
            val pending = runCatching { db.outboxDao().count() }.getOrDefault(mutableStatus.value.pendingOutbox)
            mutableStatus.update {
                it.copy(running = false, lastError = error, pendingOutbox = pending)
            }
            return SyncResult.Failed(error)
        }
    }

    private suspend fun handleUnauthorised() {
        db.writeTransaction { db.serverAccountDao().setState(AccountStates.SIGNED_OUT_BY_SERVER) }
        sessionStore.setAccountState(AccountState.SignedOutByServer)
        tokenStore.clear()
        val pending = runCatching { db.outboxDao().count() }.getOrDefault(0)
        mutableStatus.update {
            it.copy(
                running = false,
                lastError = NostosError.Unauthorised,
                signedOutByServer = true,
                pendingOutbox = pending,
            )
        }
        lastResult = SyncResult.SignedOut
    }

    private suspend fun markStatusSignedOut() {
        val pending = runCatching { db.outboxDao().count() }.getOrDefault(0)
        mutableStatus.update {
            it.copy(running = false, signedOutByServer = true, pendingOutbox = pending)
        }
        lastResult = SyncResult.SignedOut
    }

    private suspend fun ensureAccount(session: page.nostos.shared.auth.Session?) {
        if (db.serverAccountDao().count() > 0) return
        val capabilities = api.capabilities()
        val now = clock.nowMillis()
        db.writeTransaction {
            db.serverAccountDao().upsert(
                ServerAccountEntity(
                    origin = session?.origin ?: api.baseUrl,
                    deviceName = session?.deviceName,
                    serverVersion = capabilities.serverVersion,
                    protocol = capabilities.protocol,
                    features = capabilities.features.sorted().joinToString(","),
                    state = AccountStates.SIGNED_IN,
                    clockOffsetMillis = 0L,
                    pairedAtMillis = now,
                ),
            )
        }
    }

    private suspend fun syncTopicsStep(): Int {
        val sent = db.outboxDao().forKind(OutboxKinds.TOPIC)
        val sentGenerations = sent.associate { it.entityId to it.generation }
        val topicDtos =
            sent.mapNotNull { entry ->
                db.topicDao().get(entry.entityId)?.toWire()
            }
        val request =
            TopicsSyncRequest(
                since = db.syncCursorDao().get(CURSOR_TOPICS),
                kindsCursor = db.syncCursorDao().get(CURSOR_TOPIC_KINDS),
                topicsUpserted = topicDtos.ifEmpty { null },
            )
        val response = api.syncTopics(request)
        applyTopicsResponse(response, sent, sentGenerations)
        return topicDtos.size
    }

    private suspend fun applyTopicsResponse(
        response: TopicsSyncResponse,
        sent: List<OutboxEntity>,
        sentGenerations: Map<String, Long>,
    ) {
        val localNow = clock.nowMillis()
        val serverMillis = IsoTime.parseOrNull(response.cursor)
        db.writeTransaction {
            if (response.topicKinds.isNotEmpty()) {
                db
                    .topicKindDao()
                    .upsertAll(
                        response.topicKinds.map { kind ->
                            TopicKindEntity(
                                id = kind.kindId,
                                name = kind.name,
                                normalizedName = kind.normalizedName,
                                colorKey = kind.colorKey,
                                sortOrder = kind.sortOrder,
                            )
                        },
                    )
            }
            for ((oldId, newId) in response.remappedIds) {
                if (oldId == newId) continue
                db.annotationDao().remapTopicEverywhere(oldId, newId)
                if (db.topicDao().get(oldId) != null) {
                    db.topicDao().deleteById(oldId)
                    db.searchDao().deleteTopicFts(oldId)
                    val pending = db.outboxDao().get(OutboxKinds.TOPIC, oldId)
                    if (pending != null) {
                        db.outboxDao().delete(OutboxKinds.TOPIC, oldId)
                        if (pending.generation != sentGenerations[oldId] && db.topicDao().get(newId) == null) {
                            db.outboxDao().upsert(pending.copy(entityId = newId))
                        }
                    }
                }
            }
            val responseIds = mutableSetOf<String>()
            for (dto in response.topics) {
                val id = dto.topicId
                responseIds.add(id)
                val time = IsoTime.parseOrNull(dto.updatedAt) ?: serverMillis ?: localNow
                if (dto.deleted) {
                    db.topicDao().deleteById(id)
                    db.annotationDao().clearTopicLinks(id)
                    db.searchDao().deleteTopicFts(id)
                    db.outboxDao().delete(OutboxKinds.TOPIC, id)
                    continue
                }
                val pending = db.outboxDao().get(OutboxKinds.TOPIC, id)
                if (pending != null && pending.generation != sentGenerations[id]) {
                    continue
                }
                val entity =
                    TopicEntity(
                        id = id,
                        name = dto.name,
                        normalizedName = dto.normalizedName.ifBlank { dto.name.trim().uppercase() },
                        description = dto.description?.trim()?.takeIf { it.isNotEmpty() },
                        kindId = dto.kindId,
                        kindSource = dto.kindSource,
                        updatedAtMillis = time,
                        serverUpdatedAtMillis = time,
                        deletedAtMillis = null,
                    )
                db.topicDao().replaceTopicIndex(entity, db.searchDao())
            }
            for (entry in sent) {
                db.outboxDao().deleteIfGeneration(OutboxKinds.TOPIC, entry.entityId, entry.generation)
            }
            // A full topic list also removes synced rows that no longer exist
            // on the server, unless they have a local edit waiting to be sent.
            for (local in db.topicDao().getAll()) {
                if (local.id in responseIds) continue
                if (local.serverUpdatedAtMillis == null) continue
                if (db.outboxDao().get(OutboxKinds.TOPIC, local.id) != null) continue
                db.topicDao().deleteById(local.id)
                db.annotationDao().clearTopicLinks(local.id)
                db.searchDao().deleteTopicFts(local.id)
            }
            saveCursorAndClock(
                cursorName = CURSOR_TOPICS,
                cursor = response.cursor,
                kindsCursor = response.kindsCursor,
                localNow = localNow,
                serverMillis = serverMillis,
            )
        }
    }

    private suspend fun syncAnnotationsStep(): Int {
        val sent = db.outboxDao().forKind(OutboxKinds.ANNOTATION)
        val sentGenerations = sent.associate { it.entityId to it.generation }
        val dtos =
            sent.mapNotNull { entry ->
                val annotation = db.annotationDao().get(entry.entityId) ?: return@mapNotNull null
                annotation.toWire(db.annotationDao().topicsOf(annotation.id).map { it.topicId })
            }
        val request =
            AnnotationsSyncRequest(
                since = db.syncCursorDao().get(CURSOR_ANNOTATIONS),
                annotations = dtos.ifEmpty { null },
            )
        val response = api.syncAnnotations(request)
        applyAnnotationsResponse(response, sent, sentGenerations)
        return dtos.size
    }

    private suspend fun applyAnnotationsResponse(
        response: AnnotationsSyncResponse,
        sent: List<OutboxEntity>,
        sentGenerations: Map<String, Long>,
    ) {
        val localNow = clock.nowMillis()
        val serverMillis = IsoTime.parseOrNull(response.cursor)
        db.writeTransaction {
            val toApply = mutableListOf<Pair<page.nostos.shared.protocol.AnnotationDto, AnnotationEntity>>()
            val pendingByNote = db.outboxDao().forKind(OutboxKinds.ANNOTATION).associateBy { it.entityId }
            for (dto in response.annotations) {
                if (dto.deletedAt != null) {
                    db.annotationDao().deleteById(dto.noteId)
                    db.annotationDao().clearTopics(dto.noteId)
                    db.searchDao().deleteAnnotationFts(dto.noteId)
                    db.outboxDao().delete(OutboxKinds.ANNOTATION, dto.noteId)
                    continue
                }
                val pending = pendingByNote[dto.noteId]
                val sentGeneration = sentGenerations[dto.noteId]
                if (pending != null && pending.generation != sentGeneration) {
                    continue
                }
                val existing = db.annotationDao().get(dto.noteId)
                if (existing?.deletedAtMillis != null) {
                    continue
                }
                toApply += dto to dto.toEntity()
            }
            if (toApply.isNotEmpty()) {
                val entities = toApply.map { it.second }
                val ids = entities.map { it.id }
                for (chunk in ids.chunked(400)) {
                    db.annotationDao().clearTopicsFor(chunk)
                    db.searchDao().deleteAnnotationFtsFor(chunk)
                }
                db.annotationDao().upsertAll(entities)
                val links =
                    toApply.flatMap { (dto, entity) ->
                        dto.topicIds
                            .orEmpty()
                            .distinct()
                            .map { AnnotationTopicEntity(entity.id, it) }
                    }
                if (links.isNotEmpty()) db.annotationDao().insertTopics(links)
                val ftsRows =
                    entities.map { AnnotationFtsEntity(annotationId = it.id, text = annotationSearchText(it)) }
                db.searchDao().insertAnnotationFtsAll(ftsRows)
            }
            for (entry in sent) {
                db.outboxDao().deleteIfGeneration(OutboxKinds.ANNOTATION, entry.entityId, entry.generation)
            }
            saveCursorAndClock(
                cursorName = CURSOR_ANNOTATIONS,
                cursor = response.cursor,
                localNow = localNow,
                serverMillis = serverMillis,
            )
        }
    }

    private suspend fun syncProgressStep(): Int {
        val sent = db.outboxDao().forKind(OutboxKinds.PROGRESS)
        val sentGenerations = sent.associate { it.entityId to it.generation }
        val dtos =
            sent.mapNotNull { entry ->
                db.progressDao().get(entry.entityId)?.toWire()
            }
        val request =
            ProgressSyncRequest(
                since = db.syncCursorDao().get(CURSOR_PROGRESS),
                entries = dtos.ifEmpty { null },
            )
        val response = api.syncProgress(request)
        applyProgressResponse(response, sent, sentGenerations)
        return dtos.size
    }

    private suspend fun applyProgressResponse(
        response: ProgressSyncResponse,
        sent: List<OutboxEntity>,
        sentGenerations: Map<String, Long>,
    ) {
        val localNow = clock.nowMillis()
        val serverMillis = IsoTime.parseOrNull(response.cursor)
        db.writeTransaction {
            for (entry in response.entries) {
                val serverTime = IsoTime.parseOrNull(entry.updatedAt) ?: serverMillis ?: localNow
                val pending = db.outboxDao().get(OutboxKinds.PROGRESS, entry.bookId)
                val sentGeneration = sentGenerations[entry.bookId]
                if (pending != null && pending.generation != sentGeneration) continue
                applyProgressEntry(entry, serverTime)
            }
            for (entry in sent) {
                db.outboxDao().deleteIfGeneration(OutboxKinds.PROGRESS, entry.entityId, entry.generation)
            }
            saveCursorAndClock(
                cursorName = CURSOR_PROGRESS,
                cursor = response.cursor,
                localNow = localNow,
                serverMillis = serverMillis,
            )
        }
    }

    private suspend fun applyProgressEntry(
        entry: ProgressEntryDto,
        serverTime: Long,
    ) {
        val status = readingStatusOf(entry.readingStatus, entry.percent, entry.locator)
        val clamped = entry.percent.coerceIn(0.0, 100.0)
        val existing = db.progressDao().get(entry.bookId)
        if (existing == null) {
            val entity =
                ProgressEntity(
                    bookId = entry.bookId,
                    locator = entry.locator,
                    percent = clamped,
                    readingStatus = status,
                    updatedAtMillis = serverTime,
                    serverUpdatedAtMillis = serverTime,
                )
            db.progressDao().upsert(entity)
            updateBookProgress(entry.bookId, entity)
            return
        }
        when {
            serverTime > existing.updatedAtMillis -> {
                // Server is ahead: expose the remote position, never apply it alone.
                db
                    .progressDao()
                    .upsert(
                        existing.copy(
                            remoteLocator = entry.locator,
                            remotePercent = clamped,
                            remoteReadingStatus = status,
                            remoteUpdatedAtMillis = serverTime,
                        ),
                    )
            }

            serverTime < existing.updatedAtMillis -> {
                // Local is newer; keep it.
            }

            else -> {
                val remoteNewer = existing.remoteUpdatedAtMillis != null && existing.remoteUpdatedAtMillis > serverTime
                val updated =
                    existing.copy(
                        locator = entry.locator,
                        percent = clamped,
                        readingStatus = status,
                        updatedAtMillis = serverTime,
                        serverUpdatedAtMillis = serverTime,
                        remoteLocator = if (remoteNewer) existing.remoteLocator else null,
                        remotePercent = if (remoteNewer) existing.remotePercent else null,
                        remoteReadingStatus = if (remoteNewer) existing.remoteReadingStatus else null,
                        remoteUpdatedAtMillis = if (remoteNewer) existing.remoteUpdatedAtMillis else null,
                    )
                db.progressDao().upsert(updated)
                updateBookProgress(entry.bookId, updated)
            }
        }
    }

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
                    location = progress.locator,
                    lastReadAtMillis = progress.updatedAtMillis,
                    finishedAtMillis = finishedAt,
                )
        }
    }

    private suspend fun syncLibraryStep(): Boolean {
        val revision = api.libraryRevision()
        val stored = db.syncCursorDao().get(CURSOR_LIBRARY_REVISION)
        if (revision.isNotBlank() && revision == stored) return false

        repeat(MAX_LIBRARY_ATTEMPTS) {
            val books = mutableListOf<LibraryBookDto>()
            var after: String? = null
            var firstRevision: String? = null
            var lastRevision = ""
            while (true) {
                val page = api.libraryPage(after = after, limit = NostosApi.DEFAULT_LIBRARY_PAGE_LIMIT)
                if (firstRevision == null) firstRevision = page.revision
                lastRevision = page.revision
                books += page.books
                val next = page.next
                if (next.isNullOrEmpty()) break
                after = next
            }
            if (firstRevision != lastRevision) {
                return@repeat
            }
            val collections = api.collections()
            applyLibrarySnapshot(books, collections.collections, lastRevision.ifEmpty { revision })
            return true
        }
        return false
    }

    private suspend fun applyLibrarySnapshot(
        books: List<LibraryBookDto>,
        collections: List<page.nostos.shared.protocol.CollectionDto>,
        revision: String,
    ) {
        val localNow = clock.nowMillis()
        db.writeTransaction {
            val oldIds = db.bookDao().allIds().toSet()
            val newIds = books.map { it.id }.toSet()
            val progressByBook = mutableMapOf<String, ProgressEntity>()
            for (chunk in newIds.toList().chunked(400)) {
                db.progressDao().getByIds(chunk).forEach { progressByBook[it.bookId] = it }
            }

            db.collectionDao().clear()
            db.bookCollectionDao().clear()
            if (collections.isNotEmpty()) {
                db
                    .collectionDao()
                    .upsertAll(collections.map { CollectionEntity(it.id, it.name, it.parentId) })
            }

            val entities =
                books.map { dto ->
                    val localProgress = progressByBook[dto.id]
                    val wireLastRead = IsoTime.parseOrNull(dto.lastReadAt)
                    if (wireLastRead != null) {
                        mergeServerProgress(
                            bookId = dto.id,
                            locator = dto.location.orEmpty(),
                            percent = dto.progressPercent,
                            readingStatus = dto.readingStatus,
                            serverTime = wireLastRead,
                        )
                    }
                    dto.toEntity(localProgress = localProgress)
                }
            db.bookDao().upsertAll(entities)
            for (missing in oldIds - newIds) {
                db.bookDao().deleteById(missing)
            }
            val links =
                books.flatMap { book ->
                    book.collectionIds.distinct().map { collectionId ->
                        BookCollectionEntity(book.id, collectionId)
                    }
                }
            if (links.isNotEmpty()) db.bookCollectionDao().insertAll(links)
            db.searchDao().clearBooksFts()
            for (entity in entities) {
                db
                    .searchDao()
                    .insertBookFts(
                        entity.id,
                        bookSearchText(entity.title, entity.author, entity.subtitle, entity.series, entity.description),
                    )
            }
            if (revision.isNotBlank()) {
                db.syncCursorDao().put(SyncCursorEntity(CURSOR_LIBRARY_REVISION, revision, localNow))
            }
        }
    }

    private suspend fun mergeServerProgress(
        bookId: String,
        locator: String,
        percent: Double,
        readingStatus: String,
        serverTime: Long,
    ) {
        val existing = db.progressDao().get(bookId)
        val status = ReadingStatus.fromWire(readingStatus).wire
        val clamped = percent.coerceIn(0.0, 100.0)
        if (existing == null) {
            db
                .progressDao()
                .upsert(
                    ProgressEntity(
                        bookId = bookId,
                        locator = locator,
                        percent = clamped,
                        readingStatus = status,
                        updatedAtMillis = serverTime,
                        serverUpdatedAtMillis = serverTime,
                    ),
                )
        } else if (serverTime > existing.updatedAtMillis) {
            db
                .progressDao()
                .upsert(
                    existing.copy(
                        remoteLocator = locator,
                        remotePercent = clamped,
                        remoteReadingStatus = status,
                        remoteUpdatedAtMillis = serverTime,
                    ),
                )
        } else if (serverTime == existing.updatedAtMillis) {
            db.progressDao().upsert(existing.copy(serverUpdatedAtMillis = serverTime))
        }
    }

    private suspend fun saveCursorAndClock(
        cursorName: String,
        cursor: String,
        kindsCursor: String? = null,
        localNow: Long,
        serverMillis: Long?,
    ) {
        if (cursor.isNotBlank()) {
            db.syncCursorDao().put(SyncCursorEntity(cursorName, cursor, localNow))
        }
        if (!kindsCursor.isNullOrBlank()) {
            db.syncCursorDao().put(SyncCursorEntity(CURSOR_TOPIC_KINDS, kindsCursor, localNow))
        }
        if (serverMillis != null) {
            db
                .serverAccountDao()
                .updateClockOffset(
                    offsetMillis = serverMillis - localNow,
                    atMillis = serverMillis,
                )
        }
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

    private fun retryAfterDelay(error: NostosError): Long? =
        (error as? NostosError.RateLimited)?.retryAfterSeconds?.let { seconds ->
            (seconds * 1000L).coerceAtLeast(0L)
        }

    private fun NostosError.isRetryable(): Boolean =
        when (this) {
            is NostosError.Offline,
            is NostosError.Timeout,
            is NostosError.RateLimited,
            -> true

            is NostosError.ServerError -> status >= 500

            else -> false
        }

    companion object {
        /** Sync cursor keys in `sync_cursors`. */
        const val CURSOR_TOPICS = "topics"
        const val CURSOR_TOPIC_KINDS = "topic_kinds"
        const val CURSOR_ANNOTATIONS = "annotations"
        const val CURSOR_PROGRESS = "progress"
        const val CURSOR_LIBRARY_REVISION = "library_revision"

        /** How often the library snapshot starts over when its revision moved between pages. */
        const val MAX_LIBRARY_ATTEMPTS = 3
    }
}
