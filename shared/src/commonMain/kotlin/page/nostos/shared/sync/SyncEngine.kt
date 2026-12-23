package page.nostos.shared.sync

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import page.nostos.shared.auth.AccountState
import page.nostos.shared.auth.SessionStore
import page.nostos.shared.auth.TokenStore
import page.nostos.shared.protocol.AnnotationsSyncRequest
import page.nostos.shared.protocol.AnnotationsSyncResponse
import page.nostos.shared.protocol.CollectionsResult
import page.nostos.shared.protocol.LibraryBookDto
import page.nostos.shared.protocol.LibraryPageResult
import page.nostos.shared.protocol.NostosApi
import page.nostos.shared.protocol.NostosError
import page.nostos.shared.protocol.ProgressEntryDto
import page.nostos.shared.protocol.ProgressSyncRequest
import page.nostos.shared.protocol.ProgressSyncResponse
import page.nostos.shared.protocol.TopicsSyncRequest
import page.nostos.shared.protocol.TopicsSyncResponse
import page.nostos.shared.repository.AnnotationRepository
import page.nostos.shared.repository.OpenBooks
import page.nostos.shared.repository.ReadingStatus
import page.nostos.shared.repository.parseAudioSeconds
import page.nostos.shared.store.AccountStates
import page.nostos.shared.store.AnnotationEntity
import page.nostos.shared.store.AnnotationFtsEntity
import page.nostos.shared.store.AnnotationTopicEntity
import page.nostos.shared.store.BookCollectionEntity
import page.nostos.shared.store.CollectionEntity
import page.nostos.shared.store.LibraryPageEntity
import page.nostos.shared.store.NostosDatabase
import page.nostos.shared.store.OutboxEntity
import page.nostos.shared.store.OutboxKinds
import page.nostos.shared.store.ProgressEntity
import page.nostos.shared.store.ServerAccountEntity
import page.nostos.shared.store.SyncCursorEntity
import page.nostos.shared.store.TopicEntity
import page.nostos.shared.store.TopicKindEntity
import page.nostos.shared.store.annotationSearchText
import page.nostos.shared.store.bookIds
import page.nostos.shared.store.bookSearchText
import page.nostos.shared.store.effectiveNowMillis
import page.nostos.shared.store.encodeLibraryBookIds
import page.nostos.shared.store.fileFingerprint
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
    /** Books seen so far in the current library snapshot pass. */
    val libraryBooksFetched: Int = 0,
    /** The whole library count once every page has answered; null while pages remain. */
    val libraryBooksTotal: Int? = null,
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
    val openBooks: OpenBooks = OpenBooks(),
    /** The account this engine was made for; null for servers without account ids. */
    private val accountId: String? = null,
    /** Capture source of a locally created annotation, sent with its push. */
    private val captureSourceFor: suspend (String) -> String? = { null },
    /**
     * Local book ids created on this phone whose server book does not exist
     * yet. Their notes wait in the outbox until the book is created and the
     * annotation moves to the server book id.
     */
    private val pendingBookLocalIds: suspend () -> Set<String> = { emptySet() },
) {
    private data class WorkerState(
        /** A round waits to run, or a request arrived while a round ran. */
        val pending: Boolean = false,
        /** The background worker job while one exists; null when idle. */
        val worker: Job? = null,
    )

    private data class SyncNowRun(
        val inner: Job,
        val caller: Job?,
    )

    private val mutex = Mutex()
    private val lifecycleMutex = Mutex()
    private val stopMutex = Mutex()
    private val stopped = MutableStateFlow(false)
    private val syncNowJobs = mutableSetOf<SyncNowRun>()
    private val workerState = MutableStateFlow(WorkerState())
    private val mutableStatus = MutableStateFlow(SyncStatus())

    /** Live sync state for the UI. */
    val status: StateFlow<SyncStatus> = mutableStatus.asStateFlow()

    private fun markPending() {
        while (true) {
            val current = workerState.value
            if (current.pending) return
            if (workerState.compareAndSet(current, current.copy(pending = true))) return
        }
    }

    private fun consumePending(): Boolean {
        while (true) {
            val current = workerState.value
            if (!current.pending) return false
            if (workerState.compareAndSet(current, current.copy(pending = false))) return true
        }
    }

    private fun clearPending() {
        while (true) {
            val current = workerState.value
            if (!current.pending) return
            if (workerState.compareAndSet(current, current.copy(pending = false))) return
        }
    }

    /**
     * Atomically checks that no request arrived and clears the worker. A
     * request that races with this either sets pending (the worker keeps
     * going) or starts a new worker after the CAS succeeds.
     */
    private fun finishWorker(job: Job): Boolean {
        while (true) {
            val current = workerState.value
            if (current.worker !== job) return true
            if (current.pending) return false
            if (workerState.compareAndSet(current, current.copy(worker = null))) return true
        }
    }

    private fun clearWorker(job: Job) {
        while (true) {
            val current = workerState.value
            if (current.worker !== job) return
            if (workerState.compareAndSet(current, current.copy(worker = null))) return
        }
    }

    /**
     * Runs a sync now and waits for it, including a queued follow-up round.
     * Never sleeps for retry; retries with backoff belong to [requestSync].
     */
    suspend fun syncNow(): SyncResult {
        if (stopped.value) return stoppedResult()
        val callerJob = currentCoroutineContext()[Job]
        return coroutineScope {
            var result: SyncResult? = null
            val job =
                launch(start = CoroutineStart.LAZY) {
                    markPending()
                    result = mutex.withLock { drainLocked(forceFirst = true) ?: lastResult }
                }
            val run = SyncNowRun(inner = job, caller = callerJob)
            val accepted =
                lifecycleMutex.withLock {
                    if (stopped.value) {
                        false
                    } else {
                        syncNowJobs += run
                        true
                    }
                }
            if (!accepted) {
                job.cancel()
                return@coroutineScope stoppedResult()
            }
            job.start()
            try {
                job.join()
            } finally {
                lifecycleMutex.withLock { syncNowJobs -= run }
            }
            result ?: stoppedResult()
        }
    }

    /**
     * Stops this engine for good: cancels and joins the background worker and
     * every running [syncNow], and refuses all new work. Used before a token,
     * session, database or files are replaced or deleted.
     */
    suspend fun stop() {
        stopMutex.withLock {
            stopped.value = true
            clearPending()
            // Re-read the live set while stopping so a syncNow that registered
            // just before stopped became true is also cancelled and joined.
            while (true) {
                val worker = workerState.value.worker
                val runs = lifecycleMutex.withLock { syncNowJobs.toList() }
                if (worker == null && runs.isEmpty()) break
                worker?.cancel()
                runs.forEach { run -> run.inner.cancel() }
                worker?.join()
                if (worker != null) clearWorker(worker)
                runs.forEach { run -> run.inner.join() }
                runs.forEach { run -> run.caller?.join() }
                runs.forEach { run -> lifecycleMutex.withLock { syncNowJobs -= run } }
            }
            mutableStatus.update { it.copy(running = false) }
        }
    }

    private fun stoppedResult(): SyncResult = SyncResult.Failed(NostosError.LocalFailure())

    /**
     * Requests a sync and, when [scope] was given, schedules retries with
     * jittered backoff. A request during a running sync causes one more round
     * after it. A request during a backoff sleep starts the round at once,
     * except while a rate-limit retry-after runs.
     */
    fun requestSync(): Job? {
        if (stopped.value) return null
        val background = scope ?: return null
        while (true) {
            val current = workerState.value
            val existing = current.worker
            if (existing != null) {
                if (stopped.value) return null
                if (!current.pending) {
                    if (!workerState.compareAndSet(current, current.copy(pending = true))) continue
                }
                return existing
            }
            val newJob =
                background.launch(start = CoroutineStart.LAZY) {
                    runBackgroundWorker()
                }
            if (workerState.compareAndSet(current, WorkerState(pending = true, worker = newJob))) {
                if (stopped.value) {
                    newJob.cancel()
                    clearWorker(newJob)
                    return null
                }
                newJob.start()
                return newJob
            }
            newJob.cancel()
        }
    }

    private var lastResult: SyncResult = SyncResult.Success(completedAtMillis = 0)

    private suspend fun drainLocked(forceFirst: Boolean): SyncResult? {
        var last: SyncResult? = null
        if (forceFirst) {
            consumePending()
            last = runRound()
            if (last is SyncResult.SignedOut) {
                clearPending()
                return last
            }
        }
        while (consumePending()) {
            last = runRound()
            if (last is SyncResult.SignedOut) {
                clearPending()
                return last
            }
        }
        return last
    }

    private suspend fun runBackgroundWorker() {
        val job = currentCoroutineContext()[Job]
        var attempt = 0
        try {
            while (currentCoroutineContext().isActive) {
                val result = mutex.withLock { drainLocked(forceFirst = false) }
                if (result == null) {
                    if (job == null || finishWorker(job)) break
                    continue
                }
                lastResult = result
                when {
                    result is SyncResult.Failed && result.error.isRetryable() -> {
                        attempt += 1
                        val retryAfter = retryAfterDelay(result.error)
                        val retryDelay = retryAfter ?: backoff.delayMillis(attempt, random)
                        mutableStatus.update {
                            it.copy(
                                retryAttempt = attempt,
                                nextRetryAtMillis = clock.nowMillis() + retryDelay,
                                lastError = result.error,
                            )
                        }
                        if (retryAfter == null && workerState.value.pending) {
                            // A new request arrived while the failed round ran.
                        } else {
                            sleepForRetry(retryDelay, wakeOnRequest = retryAfter == null)
                            markPending()
                        }
                    }

                    result is SyncResult.SignedOut -> {
                        clearPending()
                        if (!workerState.value.pending && (job == null || finishWorker(job))) break
                    }

                    else -> {
                        if (result is SyncResult.Success) {
                            mutableStatus.update { it.copy(retryAttempt = 0, nextRetryAtMillis = null) }
                        }
                        attempt = 0
                        if (!workerState.value.pending && (job == null || finishWorker(job))) break
                    }
                }
            }
        } catch (cancellation: CancellationException) {
            if (!currentCoroutineContext().isActive) throw cancellation
            reportFailure(NostosError.LocalFailure(cancellation))
        } catch (error: Throwable) {
            reportFailure(error as? NostosError ?: NostosError.LocalFailure(error))
        } finally {
            if (job != null) clearWorker(job)
        }
    }

    private suspend fun sleepForRetry(
        delayMillis: Long,
        wakeOnRequest: Boolean,
    ) {
        if (!wakeOnRequest) {
            sleeper(delayMillis)
            return
        }
        coroutineScope {
            val sleepJob = launch { sleeper(delayMillis) }
            val wakeJob =
                launch(start = CoroutineStart.UNDISPATCHED) {
                    workerState.first { it.pending }
                }
            try {
                select<Unit> {
                    sleepJob.onJoin { }
                    wakeJob.onJoin { }
                }
            } finally {
                sleepJob.cancel()
                wakeJob.cancel()
            }
        }
    }

    private suspend fun runRound(): SyncResult {
        mutableStatus.update {
            it.copy(
                running = true,
                libraryBooksFetched = 0,
                libraryBooksTotal = null,
            )
        }
        var tokenUsed: String? = null
        try {
            val session = sessionStore.load()
            if (session?.accountId != accountId) {
                return reportFailure(
                    NostosError.LocalFailure(IllegalStateException("session account changed")),
                )
            }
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
            tokenUsed = tokenStore.load() ?: throw NostosError.Unauthorised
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
            if (!currentCoroutineContext().isActive) throw cancellation
            // A cancelled local resource (for example a closed database) can
            // throw CancellationException too; report it as a failure.
            return reportFailure(NostosError.LocalFailure(cancellation))
        } catch (error: Throwable) {
            return try {
                when {
                    error is NostosError.Unauthorised -> {
                        handleUnauthorised(tokenUsed)
                    }

                    error is NostosError -> {
                        reportFailure(error)
                    }

                    else -> {
                        reportFailure(NostosError.LocalFailure(error))
                    }
                }
            } catch (cancellation: CancellationException) {
                mutableStatus.update { it.copy(running = false) }
                if (!currentCoroutineContext().isActive) throw cancellation
                reportFailure(NostosError.LocalFailure(cancellation))
            } catch (nested: Throwable) {
                reportFailure(nested as? NostosError ?: NostosError.LocalFailure(nested))
            }
        }
    }

    private suspend fun reportFailure(error: NostosError): SyncResult.Failed {
        val pending = runCatching { db.outboxDao().count() }.getOrDefault(mutableStatus.value.pendingOutbox)
        mutableStatus.update {
            it.copy(running = false, lastError = error, pendingOutbox = pending)
        }
        val failed = SyncResult.Failed(error)
        lastResult = failed
        return failed
    }

    private suspend fun handleUnauthorised(tokenUsed: String?): SyncResult {
        if (tokenUsed == null || tokenStore.load() != tokenUsed) {
            // A newer token was saved while this round ran; its 401 is stale.
            // Keep the token and session exactly as they are.
            return reportFailure(NostosError.Unauthorised)
        }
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
        return SyncResult.SignedOut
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
        val deletedIds = topicDtos.filter { it.deleted }.map { it.topicId }
        val request =
            TopicsSyncRequest(
                since = db.syncCursorDao().get(CURSOR_TOPICS),
                kindsCursor = db.syncCursorDao().get(CURSOR_TOPIC_KINDS),
                topicsUpserted = topicDtos.ifEmpty { null },
            )
        val startedAt = clock.nowMillis()
        val response = api.syncTopics(request)
        val localNow = clock.nowMillis()
        applyTopicsResponse(response, sent, sentGenerations, deletedIds, startedAt, localNow)
        return topicDtos.size
    }

    private suspend fun applyTopicsResponse(
        response: TopicsSyncResponse,
        sent: List<OutboxEntity>,
        sentGenerations: Map<String, Long>,
        sentDeletedIds: Collection<String>,
        requestStartedAtMillis: Long,
        localNow: Long,
    ) {
        val serverMillis = IsoTime.parseOrNull(response.cursor)
        db.writeTransaction {
            if (response.topicKinds.isNotEmpty()) {
                val existingKinds = db.topicKindDao().getAll().associateBy { it.id }
                val changedKinds =
                    response.topicKinds.mapNotNull { kind ->
                        val entity =
                            TopicKindEntity(
                                id = kind.kindId,
                                name = kind.name,
                                normalizedName = kind.normalizedName,
                                colorKey = kind.colorKey,
                                sortOrder = kind.sortOrder,
                            )
                        if (existingKinds[entity.id] == entity) null else entity
                    }
                if (changedKinds.isNotEmpty()) db.topicKindDao().upsertAll(changedKinds)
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
                    val existing = db.topicDao().get(id)
                    val pending = db.outboxDao().get(OutboxKinds.TOPIC, id)
                    if (existing != null || pending != null) {
                        db.topicDao().deleteById(id)
                        db.annotationDao().clearTopicLinks(id)
                        db.searchDao().deleteTopicFts(id)
                        db.outboxDao().delete(OutboxKinds.TOPIC, id)
                    }
                    continue
                }
                val pending = db.outboxDao().get(OutboxKinds.TOPIC, id)
                if (pending != null && pending.generation != sentGenerations[id]) {
                    continue
                }
                val normalized = dto.normalizedName.ifBlank { dto.name.trim().uppercase() }
                val description = dto.description?.trim()?.takeIf { it.isNotEmpty() }
                val existing = db.topicDao().get(id)
                if (
                    existing != null &&
                    existing.deletedAtMillis == null &&
                    existing.serverUpdatedAtMillis != null &&
                    existing.name == dto.name &&
                    existing.normalizedName == normalized &&
                    existing.description == description &&
                    existing.kindId == dto.kindId &&
                    existing.kindSource == dto.kindSource
                ) {
                    // Unchanged rows (the server returns the full topic list) are
                    // not rewritten, so no list Flow emits for nothing.
                    continue
                }
                val entity =
                    TopicEntity(
                        id = id,
                        name = dto.name,
                        normalizedName = normalized,
                        description = description,
                        kindId = dto.kindId,
                        kindSource = dto.kindSource,
                        updatedAtMillis = time,
                        serverUpdatedAtMillis = time,
                        deletedAtMillis = null,
                    )
                db.topicDao().replaceTopicIndex(entity, db.searchDao())
            }
            // A successful push of a tombstone removes the local row at once.
            for (id in sentDeletedIds) {
                if (db.topicDao().get(id) != null) {
                    db.topicDao().deleteById(id)
                    db.annotationDao().clearTopicLinks(id)
                    db.searchDao().deleteTopicFts(id)
                }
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
                requestStartedAtMillis = requestStartedAtMillis,
            )
        }
    }

    private suspend fun syncAnnotationsStep(): Int {
        val effectiveNow = db.effectiveNowMillis(clock)
        val queued = db.outboxDao().forKind(OutboxKinds.ANNOTATION)
        val pendingBooks = pendingBookLocalIds()
        // A local delete waits for its undo window before the server hears of
        // it; the outbox entry stays so a later sync sends it. Other notes are
        // pushed normally. A note on a book that only exists on this phone
        // waits until the capture sync creates the book and remaps the note.
        val sent =
            queued.filter { entry ->
                val annotation = db.annotationDao().get(entry.entityId)
                val deletedAt = annotation?.deletedAtMillis
                val undoPassed = deletedAt == null || effectiveNow >= deletedAt + AnnotationRepository.UNDO_WINDOW_MILLIS
                val bookPending = annotation != null && annotation.bookId in pendingBooks
                undoPassed && !bookPending
            }
        val sentGenerations = sent.associate { it.entityId to it.generation }
        val sentContents = mutableMapOf<String, String>()
        val dtos =
            sent.mapNotNull { entry ->
                val annotation = db.annotationDao().get(entry.entityId) ?: return@mapNotNull null
                sentContents[annotation.id] = annotation.content
                annotation.toWire(
                    topicIds = db.annotationDao().topicsOf(annotation.id).map { it.topicId },
                    captureSource = captureSourceFor(annotation.id),
                )
            }
        val deletedIds = dtos.filter { it.deletedAt != null }.map { it.noteId }
        val request =
            AnnotationsSyncRequest(
                since = cursorWithOverlap(db.syncCursorDao().get(CURSOR_ANNOTATIONS)),
                annotations = dtos.ifEmpty { null },
            )
        val startedAt = clock.nowMillis()
        val response = api.syncAnnotations(request)
        val localNow = clock.nowMillis()
        applyAnnotationsResponse(
            response = response,
            sent = sent,
            sentGenerations = sentGenerations,
            sentContents = sentContents,
            sentDeletedIds = deletedIds,
            requestStartedAtMillis = startedAt,
            localNow = localNow,
        )
        return dtos.size
    }

    private suspend fun applyAnnotationsResponse(
        response: AnnotationsSyncResponse,
        sent: List<OutboxEntity>,
        sentGenerations: Map<String, Long>,
        sentContents: Map<String, String>,
        sentDeletedIds: Collection<String>,
        requestStartedAtMillis: Long,
        localNow: Long,
    ) {
        val serverMillis = IsoTime.parseOrNull(response.cursor)
        db.writeTransaction {
            val toApply = mutableListOf<Pair<List<String>, AnnotationEntity>>()
            val pendingByNote = db.outboxDao().forKind(OutboxKinds.ANNOTATION).associateBy { it.entityId }
            val liveResponseIds =
                response.annotations
                    .filter { it.deletedAt == null }
                    .map { it.noteId }
                    .distinct()
            val existingByNote = mutableMapOf<String, AnnotationEntity>()
            val responseNoteIds = response.annotations.map { it.noteId }.distinct()
            for (chunk in responseNoteIds.chunked(400)) {
                db.annotationDao().getByIds(chunk).forEach { existingByNote[it.id] = it }
            }
            val topicsByNote = mutableMapOf<String, List<String>>()
            for (chunk in liveResponseIds.chunked(400)) {
                db.annotationDao().topicLinksFor(chunk).forEach { link ->
                    topicsByNote[link.annotationId] = topicsByNote[link.annotationId].orEmpty() + link.topicId
                }
            }
            for (dto in response.annotations) {
                if (dto.deletedAt != null) {
                    val pending = pendingByNote[dto.noteId]
                    if (existingByNote[dto.noteId] != null || pending != null) {
                        db.annotationDao().deleteById(dto.noteId)
                        db.annotationDao().clearTopics(dto.noteId)
                        db.searchDao().deleteAnnotationFts(dto.noteId)
                        db.outboxDao().delete(OutboxKinds.ANNOTATION, dto.noteId)
                    }
                    continue
                }
                val pending = pendingByNote[dto.noteId]
                val sentGeneration = sentGenerations[dto.noteId]
                val existing = existingByNote[dto.noteId]
                if (pending != null && pending.generation != sentGeneration) {
                    // A newer local edit is waiting. If the server returned
                    // exactly what we sent, advance only the base version so
                    // the next push is not treated as a conflict. If the
                    // server merged something, keep the old base so the next
                    // push lets the server merge both texts again.
                    if (existing != null && existing.deletedAtMillis == null) {
                        val sentContent = sentContents[dto.noteId]
                        val returned = dto.content ?: ""
                        if (sentContent != null && returned.trim() == sentContent.trim()) {
                            val serverTime = IsoTime.parseOrNull(dto.updatedAt) ?: serverMillis ?: localNow
                            if (existing.serverUpdatedAtMillis != serverTime) {
                                db.annotationDao().upsert(existing.copy(serverUpdatedAtMillis = serverTime))
                            }
                        }
                    }
                    continue
                }
                if (existing?.deletedAtMillis != null) {
                    continue
                }
                val candidate = dto.toEntity()
                val topicIds = dto.topicIds.orEmpty().distinct()
                val merged =
                    if (existing == null) {
                        candidate
                    } else {
                        val sameText = existing.selectedText == candidate.selectedText
                        val sameAnchor =
                            existing.cfiRange == candidate.cfiRange &&
                                existing.sourceAnchorKind == candidate.sourceAnchorKind &&
                                existing.sourceAnchorValue == candidate.sourceAnchorValue &&
                                existing.passageEnd == candidate.passageEnd &&
                                existing.clipStartSeconds == candidate.clipStartSeconds &&
                                existing.clipEndSeconds == candidate.clipEndSeconds
                        candidate.copy(
                            contextBefore = if (sameText) existing.contextBefore else candidate.contextBefore,
                            contextAfter = if (sameText) existing.contextAfter else candidate.contextAfter,
                            placedState = if (sameText && sameAnchor) existing.placedState else candidate.placedState,
                        )
                    }
                if (existing != null && merged == existing) {
                    val existingTopics = topicsByNote[dto.noteId].orEmpty().sorted()
                    if (existingTopics == topicIds.sorted()) continue
                }
                toApply += topicIds to merged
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
                    toApply.flatMap { (topicIds, entity) ->
                        topicIds.map { AnnotationTopicEntity(entity.id, it) }
                    }
                if (links.isNotEmpty()) db.annotationDao().insertTopics(links)
                val ftsRows =
                    entities.map { AnnotationFtsEntity(annotationId = it.id, text = annotationSearchText(it)) }
                db.searchDao().insertAnnotationFtsAll(ftsRows)
            }
            // A successful push of a tombstone removes the local row at once.
            for (id in sentDeletedIds) {
                if (db.annotationDao().get(id) != null) {
                    db.annotationDao().deleteById(id)
                    db.annotationDao().clearTopics(id)
                    db.searchDao().deleteAnnotationFts(id)
                }
            }
            for (entry in sent) {
                db.outboxDao().deleteIfGeneration(OutboxKinds.ANNOTATION, entry.entityId, entry.generation)
            }
            saveCursorAndClock(
                cursorName = CURSOR_ANNOTATIONS,
                cursor = response.cursor,
                localNow = localNow,
                serverMillis = serverMillis,
                requestStartedAtMillis = requestStartedAtMillis,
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
                since = cursorWithOverlap(db.syncCursorDao().get(CURSOR_PROGRESS)),
                entries = dtos.ifEmpty { null },
            )
        val startedAt = clock.nowMillis()
        val response = api.syncProgress(request)
        val localNow = clock.nowMillis()
        applyProgressResponse(response, sent, sentGenerations, startedAt, localNow)
        return dtos.size
    }

    private suspend fun applyProgressResponse(
        response: ProgressSyncResponse,
        sent: List<OutboxEntity>,
        sentGenerations: Map<String, Long>,
        requestStartedAtMillis: Long,
        localNow: Long,
    ) {
        val serverMillis = IsoTime.parseOrNull(response.cursor)
        db.writeTransaction {
            for (entry in response.entries) {
                val serverTime = IsoTime.parseOrNull(entry.updatedAt) ?: serverMillis ?: localNow
                val pending = db.outboxDao().get(OutboxKinds.PROGRESS, entry.bookId)
                val sentGeneration = sentGenerations[entry.bookId]
                if (pending != null && pending.generation != sentGeneration) continue
                applyProgressEntry(entry, serverTime, hasUnsentProgress = false)
            }
            for (entry in sent) {
                db.outboxDao().deleteIfGeneration(OutboxKinds.PROGRESS, entry.entityId, entry.generation)
            }
            saveCursorAndClock(
                cursorName = CURSOR_PROGRESS,
                cursor = response.cursor,
                localNow = localNow,
                serverMillis = serverMillis,
                requestStartedAtMillis = requestStartedAtMillis,
            )
        }
    }

    private fun mergedProgress(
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

    private fun progressSummaryDiffers(
        first: ProgressEntity,
        second: ProgressEntity,
    ): Boolean =
        first.locator != second.locator ||
            first.percent != second.percent ||
            first.readingStatus != second.readingStatus ||
            first.updatedAtMillis != second.updatedAtMillis

    private suspend fun applyProgressEntry(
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

    private suspend fun syncLibraryStep(): Boolean {
        val revision = api.libraryRevision()
        val stored = db.syncCursorDao().get(CURSOR_LIBRARY_REVISION)
        if (revision.isNotBlank() && revision == stored) return false

        repeat(MAX_LIBRARY_ATTEMPTS) {
            val snapshot = fetchLibrarySnapshot() ?: return@repeat
            applyLibrarySnapshot(snapshot)
            return true
        }
        return false
    }

    private suspend fun fetchLibrarySnapshot(): FetchedLibrarySnapshot? {
        mutableStatus.update { it.copy(libraryBooksFetched = 0, libraryBooksTotal = null) }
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
                db.syncCursorDao().delete(CURSOR_COLLECTIONS_ETAG)
            }
        }
        val pagesBefore = if (cacheValid) cachedPages else emptyMap()
        var chainChanged = false
        val collectionsEtag =
            if (cacheValid) {
                db.syncCursorDao().get(CURSOR_COLLECTIONS_ETAG)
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
            if (!visited.add(key) || fetched.size >= MAX_LIBRARY_PAGES) throw NostosError.MalformedAnswer()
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
            mutableStatus.update { it.copy(libraryBooksFetched = fetchedBooks) }
            if (after == null) break
        }
        val totalBooks = fetched.sumOf { it.bookIds.size }
        mutableStatus.update { it.copy(libraryBooksTotal = totalBooks) }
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

            when (val collections = snapshot.collections) {
                is CollectionsResult.Modified -> {
                    db.collectionDao().clear()
                    if (collections.collections.isNotEmpty()) {
                        db
                            .collectionDao()
                            .upsertAll(
                                collections.collections.map { CollectionEntity(it.id, it.name, it.parentId) },
                            )
                    }
                    val etag = collections.etag
                    if (etag.isNullOrBlank()) {
                        db.syncCursorDao().delete(CURSOR_COLLECTIONS_ETAG)
                    } else {
                        db.syncCursorDao().put(SyncCursorEntity(CURSOR_COLLECTIONS_ETAG, etag, localNow))
                    }
                }

                is CollectionsResult.NotModified -> {
                    // The local collections already match the server list.
                }
            }

            val entities =
                modifiedBooks.map { dto ->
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
                                    )
                                db.progressDao().upsert(reset)
                                reset
                            }

                            else -> {
                                existingProgress
                            }
                        }
                    dto.toEntity(localProgress = mergedProgress).copy(
                        addedAtMillis = addedAtByBook[dto.id]?.takeIf { it > 0L } ?: localNow,
                    )
                }
            val previousBooksById = mutableMapOf<String, page.nostos.shared.store.BookEntity>()
            for (chunk in modifiedIds.toList().chunked(400)) {
                db.bookDao().getByIds(chunk).forEach { previousBooksById[it.id] = it }
            }
            val localFilesById = mutableMapOf<String, page.nostos.shared.store.LocalFileEntity>()
            for (chunk in modifiedIds.toList().chunked(400)) {
                db.localFileDao().getByIds(chunk).forEach { localFilesById[it.bookId] = it }
            }
            if (entities.isNotEmpty()) {
                db.bookDao().upsertAll(entities)
                // A downloaded file whose server file changed is marked for a
                // background refresh. Notes, progress and the outbox stay untouched.
                for (entity in entities) {
                    val localFile = localFilesById[entity.id] ?: continue
                    if (localFile.state != page.nostos.shared.store.LocalFileStates.DONE) continue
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
                    modifiedBooks.flatMap { book ->
                        book.collectionIds.distinct().map { collectionId ->
                            BookCollectionEntity(book.id, collectionId)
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

            for (missing in oldIds - presentIds) {
                db.bookDao().deleteById(missing)
                db.bookCollectionDao().deleteForBooks(listOf(missing))
                db.searchDao().deleteBookFts(missing)
            }

            val cacheRows =
                snapshot.pages.mapNotNull { page ->
                    val etag = page.etag?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    LibraryPageEntity(
                        afterKey = page.afterKey,
                        pageLimit = page.pageLimit,
                        etag = etag,
                        next = page.next,
                        bookIdsCsv = encodeLibraryBookIds(page.bookIds),
                    )
                }
            if (snapshot.chainChanged) db.libraryPageDao().clear()
            if (cacheRows.isNotEmpty()) db.libraryPageDao().upsertAll(cacheRows)
            if (snapshot.revision.isNotBlank()) {
                db
                    .syncCursorDao()
                    .put(SyncCursorEntity(CURSOR_LIBRARY_REVISION, snapshot.revision, localNow))
            }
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

    private suspend fun saveCursorAndClock(
        cursorName: String,
        cursor: String,
        kindsCursor: String? = null,
        localNow: Long,
        serverMillis: Long?,
        requestStartedAtMillis: Long,
    ) {
        if (cursor.isNotBlank()) {
            db.syncCursorDao().put(SyncCursorEntity(cursorName, cursor, localNow))
        }
        if (!kindsCursor.isNullOrBlank()) {
            db.syncCursorDao().put(SyncCursorEntity(CURSOR_TOPIC_KINDS, kindsCursor, localNow))
        }
        if (serverMillis != null) {
            val elapsed = localNow - requestStartedAtMillis
            if (elapsed in 0..MAX_CLOCK_SAMPLE_MILLIS) {
                val midpoint = requestStartedAtMillis + elapsed / 2
                db
                    .serverAccountDao()
                    .updateClockOffset(
                        offsetMillis = serverMillis - midpoint,
                        atMillis = serverMillis,
                    )
            }
        }
    }

    private fun cursorWithOverlap(cursor: String?): String? {
        if (cursor.isNullOrBlank()) return cursor
        val millis = IsoTime.parseOrNull(cursor) ?: return cursor
        return IsoTime.formatUtc(millis - CURSOR_OVERLAP_MILLIS)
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
        const val CURSOR_COLLECTIONS_ETAG = "collections_etag"

        /** How often the library snapshot starts over when its revision moved between pages. */
        const val MAX_LIBRARY_ATTEMPTS = 3

        /** Guard against a broken server that never ends its page chain. */
        const val MAX_LIBRARY_PAGES = 10_000

        /** The server takes its cursor before saving, so pull this far back to overlap parallel writes. */
        const val CURSOR_OVERLAP_MILLIS = 120_000L

        /** Request duration above which a clock sample is ignored as too noisy. */
        const val MAX_CLOCK_SAMPLE_MILLIS = 5_000L
    }
}
