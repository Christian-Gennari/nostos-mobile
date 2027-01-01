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
import page.nostos.shared.protocol.CreateCollectionRequest
import page.nostos.shared.protocol.NostosApi
import page.nostos.shared.protocol.NostosError
import page.nostos.shared.protocol.ProgressSyncRequest
import page.nostos.shared.protocol.ProgressSyncResponse
import page.nostos.shared.protocol.TopicDto
import page.nostos.shared.protocol.TopicKindDto
import page.nostos.shared.protocol.TopicsSyncRequest
import page.nostos.shared.protocol.TopicsSyncResponse
import page.nostos.shared.protocol.UpdateCollectionRequest
import page.nostos.shared.protocol.UpdateTopicKindRequest
import page.nostos.shared.repository.AnnotationRepository
import page.nostos.shared.repository.CollectionPayloadOps
import page.nostos.shared.repository.CoverPayloadActions
import page.nostos.shared.repository.OpenBooks
import page.nostos.shared.repository.ServerFeatures
import page.nostos.shared.repository.TOPIC_KIND_ORDER_ENTITY_ID
import page.nostos.shared.repository.TopicKindPayload
import page.nostos.shared.repository.TopicKindUpdatePayload
import page.nostos.shared.repository.decodeBookPatch
import page.nostos.shared.repository.decodeCollectionPayload
import page.nostos.shared.repository.decodeCoverPayload
import page.nostos.shared.repository.decodeDescriptionPayload
import page.nostos.shared.repository.decodeKindUpdatePayload
import page.nostos.shared.repository.decodeMergePayload
import page.nostos.shared.repository.decodeRenamePayload
import page.nostos.shared.repository.decodeTopicKindPayload
import page.nostos.shared.repository.definiteWriteRejectionStatus
import page.nostos.shared.repository.encodeBookPatch
import page.nostos.shared.repository.encodeCollectionPayload
import page.nostos.shared.repository.encodeMergePayload
import page.nostos.shared.repository.encodeTopicKindPayload
import page.nostos.shared.repository.inferCoverContentType
import page.nostos.shared.repository.toEditRequest
import page.nostos.shared.repository.writeRejectionMessage
import page.nostos.shared.store.AccountStates
import page.nostos.shared.store.AnnotationEntity
import page.nostos.shared.store.AnnotationFtsEntity
import page.nostos.shared.store.AnnotationTopicEntity
import page.nostos.shared.store.BookCollectionEntity
import page.nostos.shared.store.CollectionEntity
import page.nostos.shared.store.NostosDatabase
import page.nostos.shared.store.OutboxEntity
import page.nostos.shared.store.OutboxKinds
import page.nostos.shared.store.ServerAccountEntity
import page.nostos.shared.store.SyncCursorEntity
import page.nostos.shared.store.TopicEntity
import page.nostos.shared.store.TopicKindEntity
import page.nostos.shared.store.WriteFailureEntity
import page.nostos.shared.store.annotationSearchText
import page.nostos.shared.store.effectiveNowMillis
import page.nostos.shared.store.normalizeTopicName
import page.nostos.shared.store.replaceTopicIndex
import page.nostos.shared.store.toEntity
import page.nostos.shared.store.writeTransaction
import page.nostos.shared.util.IsoTime
import page.nostos.shared.util.LocalClock
import page.nostos.shared.util.deleteFilePath
import page.nostos.shared.util.readFileBytes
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
        val uploadedCollections: Int = 0,
        val uploadedBookEdits: Int = 0,
        val uploadedCovers: Int = 0,
        val uploadedDeletes: Int = 0,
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

    /** When this engine last read the account profile; only touched inside a round. */
    private var profileReadAtMillis: Long? = null

    /** Live sync state for the UI. */
    val status: StateFlow<SyncStatus> = mutableStatus.asStateFlow()

    private val librarySync =
        LibrarySync(db, clock, openBooks) { fetched, total ->
            mutableStatus.update { it.copy(libraryBooksFetched = fetched, libraryBooksTotal = total) }
        }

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
            syncTopicKindsStep()
            syncTopicWritesStep()
            val uploadedAnnotations = syncAnnotationsStep()
            val uploadedCollections = syncCollectionsStep()
            val uploadedProgress = syncProgressStep()
            val uploadedBookEdits = syncBookEditsStep()
            val uploadedCovers = syncCoversStep()
            val uploadedDeletes = syncDeletesStep()
            val libraryChanged = librarySync.syncLibraryStep(api)
            refreshProfile()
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
                    uploadedCollections = uploadedCollections,
                    uploadedBookEdits = uploadedBookEdits,
                    uploadedCovers = uploadedCovers,
                    uploadedDeletes = uploadedDeletes,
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
        val existing = db.serverAccountDao().get()
        val capabilities =
            try {
                api.capabilities()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: NostosError) {
                // An already-paired server that cannot be reached keeps its
                // stored features; the rest of the sync round reports offline.
                if (existing != null) return
                throw error
            }
        val now = clock.nowMillis()
        val features = capabilities.features.sorted().joinToString(",")
        if (existing == null) {
            db.writeTransaction {
                db.serverAccountDao().upsert(
                    ServerAccountEntity(
                        origin = session?.origin ?: api.baseUrl,
                        deviceName = session?.deviceName,
                        serverVersion = capabilities.serverVersion,
                        protocol = capabilities.protocol,
                        features = features,
                        state = AccountStates.SIGNED_IN,
                        clockOffsetMillis = 0L,
                        pairedAtMillis = now,
                    ),
                )
            }
            return
        }
        if (existing.serverVersion != capabilities.serverVersion ||
            existing.protocol != capabilities.protocol ||
            existing.features != features ||
            (session?.deviceName != null && existing.deviceName != session.deviceName)
        ) {
            db.writeTransaction {
                // Copy the latest row so state, clock offset and pairing time stay.
                val latest = db.serverAccountDao().get() ?: return@writeTransaction
                db.serverAccountDao().upsert(
                    latest.copy(
                        serverVersion = capabilities.serverVersion,
                        protocol = capabilities.protocol,
                        features = features,
                        // Pairing again can give this phone another name.
                        deviceName = session?.deviceName ?: latest.deviceName,
                    ),
                )
            }
        }
    }

    /**
     * Keeps the name, email and plan for the account menu. They change rarely,
     * so a round asks at most once an hour, and a failure never fails the round.
     */
    private suspend fun refreshProfile() {
        val now = clock.nowMillis()
        if (profileReadAtMillis?.let { now - it in 0 until PROFILE_REFRESH_MILLIS } == true) return
        val stored = db.serverAccountDao().get() ?: return
        if (ServerFeatures.ACCOUNT !in ServerFeatures.parse(stored.features)) return
        val profile =
            try {
                api.accountProfile()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (unauthorised: NostosError.Unauthorised) {
                throw unauthorised
            } catch (_: NostosError) {
                return
            }
        profileReadAtMillis = now
        // The server leaves out a name or email it could not read just now, so
        // the stored one stays. The plan is always known: no plan means none.
        val name = profile.name?.trim()?.takeIf { it.isNotEmpty() } ?: stored.profileName
        val email = profile.email?.trim()?.takeIf { it.isNotEmpty() } ?: stored.profileEmail
        val plan = profile.plan?.trim()?.takeIf { it.isNotEmpty() }
        if (name != stored.profileName || email != stored.profileEmail || plan != stored.planName) {
            db.writeTransaction { db.serverAccountDao().setProfile(name, email, plan) }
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
            if (response.topicKinds.isNotEmpty()) applyTopicKinds(response.topicKinds)
            for ((oldId, newId) in response.remappedIds) {
                if (oldId == newId) continue
                adoptTopicId(oldId, newId, sentGenerations)
            }
            val responseIds = mutableSetOf<String>()
            for (dto in response.topics) {
                val id = dto.topicId
                responseIds.add(id)
                val time = IsoTime.parseOrNull(dto.updatedAt) ?: serverMillis ?: localNow
                val existing = db.topicDao().get(id)
                val pendingTopic = db.outboxDao().get(OutboxKinds.TOPIC, id)
                if (dto.deleted) {
                    if (existing != null || pendingTopic != null || hasPendingTopicWrite(id)) {
                        db.topicDao().deleteById(id)
                        db.annotationDao().clearTopicLinks(id)
                        db.searchDao().deleteTopicFts(id)
                        clearAllTopicPending(id)
                    }
                    continue
                }
                if (pendingTopic != null && pendingTopic.generation != sentGenerations[id]) {
                    continue
                }
                if (hasPendingTopicDeleteOrMerge(id)) {
                    // A local merge or delete waits to be sent; the server still
                    // shows the old live row. Keep the local tombstone.
                    continue
                }
                val pendingRename = db.outboxDao().get(OutboxKinds.TOPIC_RENAME, id) != null
                val pendingDescription = db.outboxDao().get(OutboxKinds.TOPIC_DESCRIPTION, id) != null
                val pendingKind = db.outboxDao().get(OutboxKinds.TOPIC_KIND, id) != null
                val normalized = dto.normalizedName.ifBlank { dto.name.trim().uppercase() }
                val description = dto.description?.trim()?.takeIf { it.isNotEmpty() }
                val name = if (pendingRename && existing != null) existing.name else dto.name
                val resolvedNormalized =
                    if (pendingRename && existing != null) existing.normalizedName else normalized
                val resolvedDescription =
                    if (pendingDescription && existing != null) existing.description else description
                val resolvedKindId =
                    if (pendingKind && existing != null) existing.kindId else dto.kindId
                val resolvedKindSource =
                    if (pendingKind && existing != null) existing.kindSource else dto.kindSource
                val resolvedUpdatedAt =
                    if ((pendingRename || pendingDescription || pendingKind) && existing != null) {
                        existing.updatedAtMillis
                    } else {
                        time
                    }
                if (existing != null && existing.deletedAtMillis == null && existing.serverUpdatedAtMillis != null &&
                    existing.name == name &&
                    existing.normalizedName == resolvedNormalized &&
                    existing.description == resolvedDescription &&
                    existing.kindId == resolvedKindId &&
                    existing.kindSource == resolvedKindSource
                ) {
                    // Unchanged rows (the server returns the full topic list) are
                    // not rewritten, so no list Flow emits for nothing.
                    continue
                }
                val entity =
                    TopicEntity(
                        id = id,
                        name = name,
                        normalizedName = resolvedNormalized,
                        description = resolvedDescription,
                        kindId = resolvedKindId,
                        kindSource = resolvedKindSource,
                        updatedAtMillis = resolvedUpdatedAt,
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
                clearAllTopicPending(id)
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
                if (hasPendingTopicWrite(local.id)) continue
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

    /** Applies the full topic kind list while keeping optimistic local kind edits. */
    private suspend fun applyTopicKinds(kinds: List<TopicKindDto>) {
        val pendingCreates =
            db
                .outboxDao()
                .forKind(OutboxKinds.TOPIC_KIND_CREATE)
                .map { it.entityId }
                .toSet()
        val pendingUpdates =
            db
                .outboxDao()
                .forKind(OutboxKinds.TOPIC_KIND_UPDATE)
                .map { it.entityId }
                .toSet()
        val pendingDeletes =
            db
                .outboxDao()
                .forKind(OutboxKinds.TOPIC_KIND_DELETE)
                .map { it.entityId }
                .toSet()
        val pendingOrder =
            db.outboxDao().get(OutboxKinds.TOPIC_KIND_ORDER, TOPIC_KIND_ORDER_ENTITY_ID) != null
        val existing = db.topicKindDao().getAll().associateBy { it.id }
        val serverIds = kinds.map { it.kindId }.toSet()
        for (dto in kinds) {
            if (dto.kindId.isBlank()) continue
            val id = dto.kindId
            if (id in pendingDeletes) continue
            if (id in pendingCreates || id in pendingUpdates) continue
            val old = existing[id]
            val candidate =
                TopicKindEntity(
                    id = id,
                    name = dto.name,
                    normalizedName = dto.normalizedName.ifBlank { normalizeTopicName(dto.name) },
                    colorKey = dto.colorKey,
                    sortOrder = if (pendingOrder && old != null) old.sortOrder else dto.sortOrder,
                )
            if (old != candidate) db.topicKindDao().upsert(candidate)
        }
        for (local in existing.values) {
            if (local.id in serverIds) continue
            if (local.id in pendingCreates) continue
            if (local.id in pendingDeletes) continue
            db.topicKindDao().delete(local.id)
            if (local.id in pendingUpdates) {
                db.outboxDao().delete(OutboxKinds.TOPIC_KIND_UPDATE, local.id)
            }
        }
    }

    /**
     * The server matched a locally created topic to an existing one by folded
     * name and returned `remapped_ids`. Move links, local edits and pending
     * rows from the local id to the canonical one.
     */
    private suspend fun adoptTopicId(
        oldId: String,
        newId: String,
        sentGenerations: Map<String, Long> = emptyMap(),
    ) {
        if (oldId == newId) return
        db.annotationDao().copyTopicLinks(oldId, newId)
        db.annotationDao().clearTopicLinks(oldId)
        for (kind in listOf(
            OutboxKinds.TOPIC,
            OutboxKinds.TOPIC_RENAME,
            OutboxKinds.TOPIC_MERGE,
            OutboxKinds.TOPIC_DESCRIPTION,
            OutboxKinds.TOPIC_KIND,
            OutboxKinds.TOPIC_DELETE,
        )) {
            val row = db.outboxDao().get(kind, oldId) ?: continue
            db.outboxDao().delete(kind, oldId)
            if (kind == OutboxKinds.TOPIC && sentGenerations[oldId] == row.generation) {
                continue
            }
            val payload =
                if (kind == OutboxKinds.TOPIC_MERGE) {
                    val merge = decodeMergePayload(row.payload) ?: continue
                    val target = if (merge.targetId == oldId) newId else merge.targetId
                    encodeMergePayload(merge.copy(targetId = target))
                } else {
                    row.payload
                }
            val existingNew = db.outboxDao().get(kind, newId)
            if (existingNew == null) {
                db.outboxDao().upsert(row.copy(entityId = newId, payload = payload))
            } else {
                val generation = maxOf(existingNew.generation, row.generation) + 1L
                val chosen = if (row.generation >= existingNew.generation) row else existingNew
                val chosenPayload = if (chosen === row) payload else existingNew.payload
                db.outboxDao().upsert(chosen.copy(entityId = newId, generation = generation, payload = chosenPayload))
            }
        }
        for (row in db.outboxDao().forKind(OutboxKinds.TOPIC_MERGE)) {
            val payload = decodeMergePayload(row.payload) ?: continue
            if (payload.targetId == oldId) {
                db
                    .outboxDao()
                    .upsert(row.copy(payload = encodeMergePayload(payload.copy(targetId = newId))))
            }
        }
        val oldTopic = db.topicDao().get(oldId)
        val newTopic = db.topicDao().get(newId)
        if (oldTopic != null) {
            if (newTopic == null) {
                db.topicDao().deleteById(oldId)
                db.searchDao().deleteTopicFts(oldId)
                db.topicDao().replaceTopicIndex(oldTopic.copy(id = newId), db.searchDao())
            } else {
                var merged = newTopic
                if (db.outboxDao().get(OutboxKinds.TOPIC_RENAME, newId) != null) {
                    merged = merged.copy(name = oldTopic.name, normalizedName = oldTopic.normalizedName)
                }
                if (db.outboxDao().get(OutboxKinds.TOPIC_DESCRIPTION, newId) != null) {
                    merged = merged.copy(description = oldTopic.description)
                }
                if (db.outboxDao().get(OutboxKinds.TOPIC_KIND, newId) != null) {
                    merged = merged.copy(kindId = oldTopic.kindId, kindSource = oldTopic.kindSource)
                }
                if (oldTopic.deletedAtMillis != null &&
                    (
                        db.outboxDao().get(OutboxKinds.TOPIC_DELETE, newId) != null ||
                            db.outboxDao().get(OutboxKinds.TOPIC_MERGE, newId) != null
                    )
                ) {
                    merged = merged.copy(deletedAtMillis = maxOf(merged.deletedAtMillis ?: 0L, oldTopic.deletedAtMillis))
                }
                db.topicDao().deleteById(oldId)
                db.searchDao().deleteTopicFts(oldId)
                db.topicDao().replaceTopicIndex(merged, db.searchDao())
            }
        }
    }

    private suspend fun hasPendingTopicWrite(id: String): Boolean = OutboxKinds.TOPIC_WRITE_KINDS.any { db.outboxDao().get(it, id) != null }

    private suspend fun hasPendingTopicDeleteOrMerge(id: String): Boolean =
        db.outboxDao().get(OutboxKinds.TOPIC_DELETE, id) != null ||
            db.outboxDao().get(OutboxKinds.TOPIC_MERGE, id) != null

    private suspend fun clearAllTopicPending(id: String) {
        db.outboxDao().delete(OutboxKinds.TOPIC, id)
        for (kind in OutboxKinds.TOPIC_WRITE_KINDS) db.outboxDao().delete(kind, id)
    }

    /** Writes one server topic route answer back to its local row, keeping newer pending edits. */
    private suspend fun applyTopicMutationResponse(
        id: String,
        dto: TopicDto,
        time: Long,
    ) {
        val existing = db.topicDao().get(id)
        if (existing == null) {
            if (dto.topicId.isBlank() || hasPendingTopicDeleteOrMerge(id)) return
            val entity =
                TopicEntity(
                    id = id,
                    name = dto.name,
                    normalizedName = dto.normalizedName.ifBlank { normalizeTopicName(dto.name) },
                    description = dto.description?.trim()?.takeIf { it.isNotEmpty() },
                    kindId = dto.kindId,
                    kindSource = dto.kindSource,
                    updatedAtMillis = time,
                    serverUpdatedAtMillis = time,
                    deletedAtMillis = null,
                )
            db.topicDao().replaceTopicIndex(entity, db.searchDao())
            return
        }
        val pendingRename = db.outboxDao().get(OutboxKinds.TOPIC_RENAME, id) != null
        val pendingDescription = db.outboxDao().get(OutboxKinds.TOPIC_DESCRIPTION, id) != null
        val pendingKind = db.outboxDao().get(OutboxKinds.TOPIC_KIND, id) != null
        val keepTombstone = existing.deletedAtMillis != null && hasPendingTopicDeleteOrMerge(id)
        val name = if (pendingRename) existing.name else dto.name.ifBlank { existing.name }
        val normalized =
            when {
                pendingRename -> existing.normalizedName
                dto.normalizedName.isNotBlank() -> dto.normalizedName
                else -> normalizeTopicName(name)
            }
        val updated =
            existing.copy(
                name = name,
                normalizedName = normalized,
                description =
                    if (pendingDescription) {
                        existing.description
                    } else {
                        dto.description?.trim()?.takeIf { it.isNotEmpty() }
                    },
                kindId = if (pendingKind) existing.kindId else dto.kindId,
                kindSource = if (pendingKind) existing.kindSource else dto.kindSource,
                updatedAtMillis = if (pendingRename || pendingDescription || pendingKind) existing.updatedAtMillis else time,
                serverUpdatedAtMillis = time,
                deletedAtMillis = if (keepTombstone) existing.deletedAtMillis else null,
            )
        if (updated != existing) db.topicDao().replaceTopicIndex(updated, db.searchDao())
    }

    private suspend fun syncTopicKindsStep(): Int {
        var uploaded = 0
        var rejected = false
        for (entry in db.outboxDao().forKind(OutboxKinds.TOPIC_KIND_UPDATE)) {
            val entity = db.topicKindDao().get(entry.entityId)
            if (entity == null) {
                dropMalformedWrite(
                    OutboxKinds.TOPIC_KIND_UPDATE,
                    entry,
                    "topic_kind_missing",
                    failureKind = OutboxKinds.TOPIC_KIND_WRITE,
                )
                continue
            }
            val payload = decodeKindUpdatePayload(entry.payload) ?: TopicKindUpdatePayload()
            try {
                val kinds =
                    api.updateTopicKind(
                        entry.entityId,
                        UpdateTopicKindRequest(
                            name = entity.name,
                            colorKey = entity.colorKey,
                            swapColor = payload.swapColor,
                        ),
                    )
                db.writeTransaction {
                    db
                        .outboxDao()
                        .deleteIfGeneration(OutboxKinds.TOPIC_KIND_UPDATE, entry.entityId, entry.generation)
                    db.writeFailureDao().clear(OutboxKinds.TOPIC_KIND_WRITE, entry.entityId)
                    applyTopicKinds(kinds)
                }
                uploaded++
            } catch (error: NostosError) {
                val status = error.definiteWriteRejectionStatus()
                if (status != null) {
                    handleWriteRejection(
                        OutboxKinds.TOPIC_KIND_UPDATE,
                        entry,
                        status,
                        error.writeRejectionMessage(),
                        failureKind = OutboxKinds.TOPIC_KIND_WRITE,
                    )
                    rejected = true
                } else {
                    throw error
                }
            }
        }
        for (entry in db.outboxDao().forKind(OutboxKinds.TOPIC_KIND_CREATE)) {
            val entity = db.topicKindDao().get(entry.entityId)
            if (entity == null) {
                dropMalformedWrite(
                    OutboxKinds.TOPIC_KIND_CREATE,
                    entry,
                    "topic_kind_missing",
                    failureKind = OutboxKinds.TOPIC_KIND_WRITE,
                )
                continue
            }
            try {
                val created = api.createTopicKind(entity.name, entity.colorKey)
                db.writeTransaction {
                    db
                        .outboxDao()
                        .deleteIfGeneration(OutboxKinds.TOPIC_KIND_CREATE, entry.entityId, entry.generation)
                    db.writeFailureDao().clear(OutboxKinds.TOPIC_KIND_WRITE, entry.entityId)
                    if (created.kindId.isNotBlank()) {
                        adoptTopicKindId(entry.entityId, created)
                    }
                }
                uploaded++
            } catch (error: NostosError) {
                val status = error.definiteWriteRejectionStatus()
                if (status != null) {
                    handleWriteRejection(
                        OutboxKinds.TOPIC_KIND_CREATE,
                        entry,
                        status,
                        error.writeRejectionMessage(),
                        failureKind = OutboxKinds.TOPIC_KIND_WRITE,
                    )
                    db.writeTransaction { cleanupRejectedKindCreate(entry.entityId) }
                    rejected = true
                } else {
                    throw error
                }
            }
        }
        for (entry in db.outboxDao().forKind(OutboxKinds.TOPIC_KIND_DELETE)) {
            try {
                api.deleteTopicKind(entry.entityId)
                db.writeTransaction {
                    db
                        .outboxDao()
                        .deleteIfGeneration(OutboxKinds.TOPIC_KIND_DELETE, entry.entityId, entry.generation)
                    db.writeFailureDao().clear(OutboxKinds.TOPIC_KIND_WRITE, entry.entityId)
                }
                uploaded++
            } catch (error: NostosError) {
                val status = error.definiteWriteRejectionStatus()
                if (status != null) {
                    handleWriteRejection(
                        OutboxKinds.TOPIC_KIND_DELETE,
                        entry,
                        status,
                        error.writeRejectionMessage(),
                        failureKind = OutboxKinds.TOPIC_KIND_WRITE,
                    )
                    rejected = true
                } else {
                    throw error
                }
            }
        }
        for (entry in db.outboxDao().forKind(OutboxKinds.TOPIC_KIND_ORDER)) {
            val kinds =
                db
                    .topicKindDao()
                    .getAll()
                    .sortedWith(compareBy({ it.sortOrder }, { it.name.lowercase() }, { it.id }))
            if (kinds.isEmpty()) {
                db.writeTransaction {
                    db
                        .outboxDao()
                        .deleteIfGeneration(OutboxKinds.TOPIC_KIND_ORDER, entry.entityId, entry.generation)
                }
                continue
            }
            try {
                val returned = api.reorderTopicKinds(kinds.map { it.id })
                db.writeTransaction {
                    db
                        .outboxDao()
                        .deleteIfGeneration(OutboxKinds.TOPIC_KIND_ORDER, entry.entityId, entry.generation)
                    db.writeFailureDao().clear(OutboxKinds.TOPIC_KIND_WRITE, entry.entityId)
                    applyTopicKinds(returned)
                }
                uploaded++
            } catch (error: NostosError) {
                val status = error.definiteWriteRejectionStatus()
                if (status != null) {
                    handleWriteRejection(
                        OutboxKinds.TOPIC_KIND_ORDER,
                        entry,
                        status,
                        error.writeRejectionMessage(),
                        failureKind = OutboxKinds.TOPIC_KIND_WRITE,
                    )
                    rejected = true
                } else {
                    throw error
                }
            }
        }
        if (rejected) refreshTopicsAfterWriteRejection()
        return uploaded
    }

    /** Adopts the server id of a newly created kind everywhere the local id was used. */
    private suspend fun adoptTopicKindId(
        localId: String,
        created: TopicKindDto,
    ) {
        val serverId = created.kindId
        if (serverId.isBlank() || serverId == localId) return
        val existing = db.topicKindDao().get(localId)
        val pendingDelete = db.outboxDao().get(OutboxKinds.TOPIC_KIND_DELETE, localId) != null
        if (pendingDelete) {
            if (existing != null) db.topicKindDao().delete(localId)
            db.outboxDao().delete(OutboxKinds.TOPIC_KIND_UPDATE, localId)
            val deleteRow = db.outboxDao().get(OutboxKinds.TOPIC_KIND_DELETE, localId) ?: return
            db.outboxDao().delete(OutboxKinds.TOPIC_KIND_DELETE, localId)
            val existingDelete = db.outboxDao().get(OutboxKinds.TOPIC_KIND_DELETE, serverId)
            if (existingDelete == null) {
                db.outboxDao().upsert(deleteRow.copy(entityId = serverId))
            } else {
                db
                    .outboxDao()
                    .upsert(
                        deleteRow.copy(
                            entityId = serverId,
                            generation = maxOf(existingDelete.generation, deleteRow.generation) + 1L,
                        ),
                    )
            }
            for (topic in db.topicDao().getAll()) {
                if (topic.kindId == localId) db.topicDao().upsert(topic.copy(kindId = null, kindSource = null))
            }
            return
        }
        val newerCreate = db.outboxDao().get(OutboxKinds.TOPIC_KIND_CREATE, localId) != null
        val pendingOrder =
            db.outboxDao().get(OutboxKinds.TOPIC_KIND_ORDER, TOPIC_KIND_ORDER_ENTITY_ID) != null
        val name = if (newerCreate && existing != null) existing.name else created.name.ifBlank { existing?.name.orEmpty() }
        val normalized =
            if (newerCreate && existing != null) {
                existing.normalizedName
            } else {
                created.normalizedName.ifBlank { normalizeTopicName(name) }
            }
        val colorKey = if (newerCreate && existing != null) existing.colorKey else created.colorKey.ifBlank { existing?.colorKey.orEmpty() }
        val sortOrder =
            if (pendingOrder && existing != null) {
                existing.sortOrder
            } else {
                created.sortOrder
            }
        if (existing != null) db.topicKindDao().delete(localId)
        db
            .topicKindDao()
            .upsert(
                TopicKindEntity(
                    id = serverId,
                    name = name,
                    normalizedName = normalized,
                    colorKey = colorKey,
                    sortOrder = sortOrder,
                ),
            )
        for (topic in db.topicDao().getAll()) {
            if (topic.kindId == localId) db.topicDao().upsert(topic.copy(kindId = serverId))
        }
        for (row in db.outboxDao().forKind(OutboxKinds.TOPIC_KIND)) {
            val payload = decodeTopicKindPayload(row.payload) ?: continue
            if (payload.kindId == localId) {
                db
                    .outboxDao()
                    .upsert(row.copy(payload = encodeTopicKindPayload(payload.copy(kindId = serverId))))
            }
        }
        for (kind in listOf(
            OutboxKinds.TOPIC_KIND_UPDATE,
            OutboxKinds.TOPIC_KIND_DELETE,
            OutboxKinds.TOPIC_KIND_CREATE,
        )) {
            val row = db.outboxDao().get(kind, localId) ?: continue
            db.outboxDao().delete(kind, localId)
            if (kind == OutboxKinds.TOPIC_KIND_CREATE) continue
            val existingNew = db.outboxDao().get(kind, serverId)
            if (existingNew == null) {
                db.outboxDao().upsert(row.copy(entityId = serverId))
            } else {
                val generation = maxOf(existingNew.generation, row.generation) + 1L
                val chosen = if (row.generation >= existingNew.generation) row else existingNew
                db.outboxDao().upsert(chosen.copy(entityId = serverId, generation = generation))
            }
        }
    }

    private suspend fun cleanupRejectedKindCreate(id: String) {
        db.topicKindDao().delete(id)
        for (topic in db.topicDao().getAll()) {
            if (topic.kindId == id) db.topicDao().upsert(topic.copy(kindId = null, kindSource = null))
        }
        for (row in db.outboxDao().forKind(OutboxKinds.TOPIC_KIND)) {
            val payload = decodeTopicKindPayload(row.payload) ?: continue
            if (payload.kindId == id) db.outboxDao().delete(OutboxKinds.TOPIC_KIND, row.entityId)
        }
        db.outboxDao().delete(OutboxKinds.TOPIC_KIND_UPDATE, id)
        db.outboxDao().delete(OutboxKinds.TOPIC_KIND_CREATE, id)
    }

    private suspend fun syncTopicWritesStep(): Int {
        var uploaded = 0
        var rejected = false

        for (entry in db.outboxDao().forKind(OutboxKinds.TOPIC_RENAME)) {
            val payload = decodeRenamePayload(entry.payload)
            if (payload == null || payload.name.isBlank()) {
                dropMalformedWrite(OutboxKinds.TOPIC_RENAME, entry, "invalid_topic_rename", failureKind = OutboxKinds.TOPIC)
                continue
            }
            try {
                val response = api.renameTopic(entry.entityId, payload.name)
                db.writeTransaction {
                    db
                        .outboxDao()
                        .deleteIfGeneration(OutboxKinds.TOPIC_RENAME, entry.entityId, entry.generation)
                    db.writeFailureDao().clear(OutboxKinds.TOPIC, entry.entityId)
                    val time = IsoTime.parseOrNull(response.topic.updatedAt) ?: db.effectiveNowMillis(clock)
                    val mergedInto = response.mergedInto?.takeIf { it.isNotBlank() && it != entry.entityId }
                    if (mergedInto != null) {
                        // The server found another topic with this name and merged us into it.
                        adoptTopicId(entry.entityId, mergedInto)
                        val source = db.topicDao().get(entry.entityId)
                        if (source != null) {
                            db.topicDao().deleteById(entry.entityId)
                            db.searchDao().deleteTopicFts(entry.entityId)
                        }
                        db.annotationDao().clearTopicLinks(entry.entityId)
                        applyTopicMutationResponse(mergedInto, response.topic, time)
                    } else {
                        applyTopicMutationResponse(entry.entityId, response.topic, time)
                    }
                }
                uploaded++
            } catch (error: NostosError) {
                val status = error.definiteWriteRejectionStatus()
                if (status != null) {
                    handleWriteRejection(
                        OutboxKinds.TOPIC_RENAME,
                        entry,
                        status,
                        error.writeRejectionMessage(),
                        failureKind = OutboxKinds.TOPIC,
                    )
                    rejected = true
                } else {
                    throw error
                }
            }
        }

        // A merge chain must run in its queued order, with a source merged
        // before a topic that another merge points at.
        val mergeRows = db.outboxDao().forKind(OutboxKinds.TOPIC_MERGE)
        for (entry in mergeRows) {
            val payload = decodeMergePayload(entry.payload)
            if (payload == null || payload.targetId.isBlank() || payload.targetId == entry.entityId) {
                dropMalformedWrite(OutboxKinds.TOPIC_MERGE, entry, "invalid_topic_merge", failureKind = OutboxKinds.TOPIC)
                continue
            }
            try {
                val response = api.mergeTopic(entry.entityId, payload.targetId)
                db.writeTransaction {
                    db
                        .outboxDao()
                        .deleteIfGeneration(OutboxKinds.TOPIC_MERGE, entry.entityId, entry.generation)
                    db.writeFailureDao().clear(OutboxKinds.TOPIC, entry.entityId)
                    val survivorId = response.topic.topicId.ifBlank { response.mergedInto ?: payload.targetId }
                    if (survivorId != payload.targetId) adoptTopicId(payload.targetId, survivorId)
                    db.topicDao().deleteById(entry.entityId)
                    db.annotationDao().clearTopicLinks(entry.entityId)
                    db.searchDao().deleteTopicFts(entry.entityId)
                    for (kind in OutboxKinds.TOPIC_WRITE_KINDS) {
                        db.outboxDao().delete(kind, entry.entityId)
                    }
                    val time = IsoTime.parseOrNull(response.topic.updatedAt) ?: db.effectiveNowMillis(clock)
                    applyTopicMutationResponse(survivorId, response.topic, time)
                }
                uploaded++
            } catch (error: NostosError) {
                val status = error.definiteWriteRejectionStatus()
                if (status != null) {
                    handleWriteRejection(
                        OutboxKinds.TOPIC_MERGE,
                        entry,
                        status,
                        error.writeRejectionMessage(),
                        failureKind = OutboxKinds.TOPIC,
                    )
                    rejected = true
                } else {
                    throw error
                }
            }
        }

        for (entry in db.outboxDao().forKind(OutboxKinds.TOPIC_DESCRIPTION)) {
            if (entry.payload.isNullOrBlank()) {
                dropMalformedWrite(
                    OutboxKinds.TOPIC_DESCRIPTION,
                    entry,
                    "invalid_topic_description",
                    failureKind = OutboxKinds.TOPIC,
                )
                continue
            }
            val payload = decodeDescriptionPayload(entry.payload)
            if (payload == null) {
                dropMalformedWrite(
                    OutboxKinds.TOPIC_DESCRIPTION,
                    entry,
                    "invalid_topic_description",
                    failureKind = OutboxKinds.TOPIC,
                )
                continue
            }
            try {
                val response = api.setTopicDescription(entry.entityId, payload.description.orEmpty())
                db.writeTransaction {
                    db
                        .outboxDao()
                        .deleteIfGeneration(OutboxKinds.TOPIC_DESCRIPTION, entry.entityId, entry.generation)
                    db.writeFailureDao().clear(OutboxKinds.TOPIC, entry.entityId)
                    val time = IsoTime.parseOrNull(response.topic.updatedAt) ?: db.effectiveNowMillis(clock)
                    applyTopicMutationResponse(entry.entityId, response.topic, time)
                }
                uploaded++
            } catch (error: NostosError) {
                val status = error.definiteWriteRejectionStatus()
                if (status != null) {
                    handleWriteRejection(
                        OutboxKinds.TOPIC_DESCRIPTION,
                        entry,
                        status,
                        error.writeRejectionMessage(),
                        failureKind = OutboxKinds.TOPIC,
                    )
                    rejected = true
                } else {
                    throw error
                }
            }
        }

        // Topic kind assignments are grouped by the kind they set so one
        // setKind call becomes one server request.
        val kindGroups = linkedMapOf<String?, MutableList<Pair<OutboxEntity, TopicKindPayload>>>()
        val malformedKindRows = mutableListOf<OutboxEntity>()
        for (entry in db.outboxDao().forKind(OutboxKinds.TOPIC_KIND)) {
            val payload = decodeTopicKindPayload(entry.payload)
            if (payload == null || entry.payload.isNullOrBlank()) {
                malformedKindRows += entry
                continue
            }
            kindGroups.getOrPut(payload.kindId) { mutableListOf() } += entry to payload
        }
        for (entry in malformedKindRows) {
            dropMalformedWrite(OutboxKinds.TOPIC_KIND, entry, "invalid_topic_kind", failureKind = OutboxKinds.TOPIC)
        }
        for ((kindId, group) in kindGroups) {
            val live =
                group.filter { (row, _) ->
                    val topic = db.topicDao().get(row.entityId)
                    if (topic == null || topic.deletedAtMillis != null) {
                        db.writeTransaction {
                            db.outboxDao().deleteIfGeneration(OutboxKinds.TOPIC_KIND, row.entityId, row.generation)
                        }
                        false
                    } else {
                        true
                    }
                }
            if (live.isEmpty()) continue
            val ids = live.map { it.first.entityId }.distinct()
            try {
                val response = api.setTopicsKind(ids, kindId)
                db.writeTransaction {
                    for ((row, _) in live) {
                        db.outboxDao().deleteIfGeneration(OutboxKinds.TOPIC_KIND, row.entityId, row.generation)
                        db.writeFailureDao().clear(OutboxKinds.TOPIC, row.entityId)
                    }
                    val fallbackNow = db.effectiveNowMillis(clock)
                    for (dto in response.topics) {
                        val time = IsoTime.parseOrNull(dto.updatedAt) ?: fallbackNow
                        applyTopicMutationResponse(dto.topicId, dto, time)
                    }
                }
                uploaded += live.size
            } catch (error: NostosError) {
                val status = error.definiteWriteRejectionStatus()
                if (status != null) {
                    for ((row, _) in live) {
                        handleWriteRejection(
                            OutboxKinds.TOPIC_KIND,
                            row,
                            status,
                            error.writeRejectionMessage(),
                            failureKind = OutboxKinds.TOPIC,
                        )
                    }
                    rejected = true
                } else {
                    throw error
                }
            }
        }

        for (entry in db.outboxDao().forKind(OutboxKinds.TOPIC_DELETE)) {
            try {
                api.deleteTopic(entry.entityId)
                db.writeTransaction {
                    val deleted =
                        db.outboxDao().deleteIfGeneration(OutboxKinds.TOPIC_DELETE, entry.entityId, entry.generation)
                    db.writeFailureDao().clear(OutboxKinds.TOPIC, entry.entityId)
                    if (deleted > 0) {
                        db.topicDao().deleteById(entry.entityId)
                        db.annotationDao().clearTopicLinks(entry.entityId)
                        db.searchDao().deleteTopicFts(entry.entityId)
                        for (kind in OutboxKinds.TOPIC_WRITE_KINDS) {
                            db.outboxDao().delete(kind, entry.entityId)
                        }
                    }
                }
                uploaded++
            } catch (error: NostosError) {
                val status = error.definiteWriteRejectionStatus()
                if (status != null) {
                    handleWriteRejection(
                        OutboxKinds.TOPIC_DELETE,
                        entry,
                        status,
                        error.writeRejectionMessage(),
                        failureKind = OutboxKinds.TOPIC,
                    )
                    rejected = true
                } else {
                    throw error
                }
            }
        }
        if (rejected) refreshTopicsAfterWriteRejection()
        return uploaded
    }

    /** Pulls the server topic and kind lists back after a refused write so optimistic rows revert. */
    private suspend fun refreshTopicsAfterWriteRejection() {
        val request =
            TopicsSyncRequest(
                since = db.syncCursorDao().get(CURSOR_TOPICS),
                kindsCursor = db.syncCursorDao().get(CURSOR_TOPIC_KINDS),
                topicsUpserted = null,
            )
        val startedAt = clock.nowMillis()
        val response = api.syncTopics(request)
        val localNow = clock.nowMillis()
        applyTopicsResponse(
            response = response,
            sent = emptyList(),
            sentGenerations = emptyMap(),
            sentDeletedIds = emptyList(),
            requestStartedAtMillis = startedAt,
            localNow = localNow,
        )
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
                librarySync.applyProgressEntry(entry, serverTime, hasUnsentProgress = false)
            }
            for (entry in sent) {
                val pending = db.outboxDao().get(OutboxKinds.PROGRESS, entry.entityId)
                if (pending != null && pending.generation == entry.generation) {
                    val progress = db.progressDao().get(entry.entityId)
                    if (progress != null && progress.reopenPending) {
                        db.progressDao().upsert(progress.copy(reopenPending = false))
                    }
                }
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

    private suspend fun syncCollectionsStep(): Int {
        // Parents first: a rename moves a waiting parent behind its new child in the queue.
        val parentOf = db.collectionDao().getAll().associate { it.id to it.parentId }
        val queued =
            db.outboxDao().forKind(OutboxKinds.COLLECTION).sortedBy { entry ->
                generateSequence(parentOf[entry.entityId]) { parentOf[it] }.take(parentOf.size).count()
            }
        var uploaded = 0
        for (entry in queued) {
            val op = decodeCollectionPayload(entry.payload)?.op ?: CollectionPayloadOps.UPDATE
            if (op == CollectionPayloadOps.DELETE) continue
            val entity = db.collectionDao().get(entry.entityId)
            if (entity == null) {
                dropMalformedWrite(OutboxKinds.COLLECTION, entry, "collection_missing")
                continue
            }
            try {
                val dto =
                    if (op == CollectionPayloadOps.CREATE) {
                        api.createCollection(
                            CreateCollectionRequest(
                                id = entry.entityId,
                                name = entity.name,
                                parentId = entity.parentId,
                            ),
                        )
                    } else {
                        api.updateCollection(
                            entry.entityId,
                            UpdateCollectionRequest(name = entity.name, parentId = entity.parentId),
                        )
                    }
                db.writeTransaction {
                    db.outboxDao().deleteIfGeneration(OutboxKinds.COLLECTION, entry.entityId, entry.generation)
                    if (dto.id.isNotBlank() && dto.id != entry.entityId) {
                        adoptServerCollection(entry.entityId, dto.id)
                    }
                    val savedId = dto.id.ifBlank { entry.entityId }
                    val current = db.outboxDao().get(OutboxKinds.COLLECTION, savedId)
                    if (current == null) {
                        db.collectionDao().upsert(
                            CollectionEntity(
                                id = savedId,
                                name = dto.name.ifBlank { entity.name },
                                parentId = dto.parentId,
                            ),
                        )
                    } else if (
                        op == CollectionPayloadOps.CREATE &&
                        decodeCollectionPayload(current.payload)?.op == CollectionPayloadOps.CREATE
                    ) {
                        // The server now has the collection, but a newer local edit
                        // arrived while the create ran: send it as an update next.
                        db.outboxDao().upsert(
                            current.copy(payload = encodeCollectionPayload(CollectionPayloadOps.UPDATE)),
                        )
                    }
                    db.writeFailureDao().clear(OutboxKinds.COLLECTION, entry.entityId)
                }
                uploaded++
            } catch (error: NostosError) {
                val status = error.definiteWriteRejectionStatus()
                if (status != null) {
                    handleWriteRejection(OutboxKinds.COLLECTION, entry, status, error.writeRejectionMessage())
                } else {
                    throw error
                }
            }
        }
        return uploaded
    }

    /**
     * The server already had a collection with this name and place, so it
     * answered with that one. Everything local that names our id moves to it.
     */
    private suspend fun adoptServerCollection(
        localId: String,
        serverId: String,
    ) {
        val bookIds = db.bookCollectionDao().bookIdsForCollections(listOf(localId))
        db.bookCollectionDao().insertAll(bookIds.map { BookCollectionEntity(it, serverId) })
        db.bookCollectionDao().deleteForCollection(localId)
        for (child in db.collectionDao().getAll().filter { it.parentId == localId }) {
            db.collectionDao().upsert(child.copy(parentId = serverId))
        }
        for (row in db.outboxDao().forKind(OutboxKinds.BOOK_EDIT)) {
            val patch = decodeBookPatch(row.payload) ?: continue
            val ids = patch.collectionIds ?: continue
            if (localId !in ids) continue
            val moved = ids.map { if (it == localId) serverId else it }.distinct()
            db.outboxDao().upsert(row.copy(payload = encodeBookPatch(patch.copy(collectionIds = moved))))
        }
        val newer = db.outboxDao().get(OutboxKinds.COLLECTION, localId)
        if (newer != null) {
            val op =
                if (decodeCollectionPayload(newer.payload)?.op == CollectionPayloadOps.DELETE) {
                    CollectionPayloadOps.DELETE
                } else {
                    CollectionPayloadOps.UPDATE
                }
            db.collectionDao().get(localId)?.let { db.collectionDao().upsert(it.copy(id = serverId)) }
            db.outboxDao().delete(OutboxKinds.COLLECTION, localId)
            db.outboxDao().upsert(newer.copy(entityId = serverId, payload = encodeCollectionPayload(op)))
        }
        db.collectionDao().delete(localId)
    }

    private suspend fun syncBookEditsStep(): Int {
        val queued = db.outboxDao().forKind(OutboxKinds.BOOK_EDIT)
        var uploaded = 0
        for (entry in queued) {
            val patch = decodeBookPatch(entry.payload)
            if (patch == null || !patch.hasChanges) {
                dropMalformedWrite(OutboxKinds.BOOK_EDIT, entry, "invalid_book_patch")
                continue
            }
            try {
                api.editBook(entry.entityId, patch.toEditRequest())
                db.writeTransaction {
                    db.outboxDao().deleteIfGeneration(OutboxKinds.BOOK_EDIT, entry.entityId, entry.generation)
                    db.writeFailureDao().clear(OutboxKinds.BOOK_EDIT, entry.entityId)
                }
                uploaded++
            } catch (error: NostosError) {
                val status = error.definiteWriteRejectionStatus()
                if (status != null) {
                    handleWriteRejection(OutboxKinds.BOOK_EDIT, entry, status, error.writeRejectionMessage())
                } else {
                    throw error
                }
            }
        }
        return uploaded
    }

    private suspend fun syncCoversStep(): Int {
        val queued = db.outboxDao().forKind(OutboxKinds.COVER)
        var uploaded = 0
        for (entry in queued) {
            val payload = decodeCoverPayload(entry.payload)
            if (payload == null) {
                dropMalformedWrite(OutboxKinds.COVER, entry, "invalid_cover_payload")
                continue
            }
            try {
                if (payload.action == CoverPayloadActions.REMOVE) {
                    api.deleteCover(entry.entityId)
                } else {
                    val path = payload.path
                    val bytes = path?.let { readFileBytes(it) }
                    if (bytes == null || bytes.isEmpty()) {
                        dropMalformedWrite(OutboxKinds.COVER, entry, "cover_file_missing")
                        continue
                    }
                    val contentType = payload.contentType ?: inferCoverContentType(path)
                    if (contentType == null) {
                        dropMalformedWrite(OutboxKinds.COVER, entry, "cover_type_unknown")
                        continue
                    }
                    api.uploadCover(entry.entityId, bytes, contentType)
                }
                db.writeTransaction {
                    db.outboxDao().deleteIfGeneration(OutboxKinds.COVER, entry.entityId, entry.generation)
                    db.writeFailureDao().clear(OutboxKinds.COVER, entry.entityId)
                }
                payload.path?.let { deleteFilePath(it) }
                uploaded++
            } catch (error: NostosError) {
                val status = error.definiteWriteRejectionStatus()
                if (status != null) {
                    handleWriteRejection(OutboxKinds.COVER, entry, status, error.writeRejectionMessage())
                } else {
                    throw error
                }
            }
        }
        return uploaded
    }

    private suspend fun syncDeletesStep(): Int {
        var uploaded = 0
        for (entry in db.outboxDao().forKind(OutboxKinds.BOOK_DELETE)) {
            try {
                api.deleteBook(entry.entityId)
                db.writeTransaction {
                    db.outboxDao().deleteIfGeneration(OutboxKinds.BOOK_DELETE, entry.entityId, entry.generation)
                    db.writeFailureDao().clear(OutboxKinds.BOOK_DELETE, entry.entityId)
                }
                uploaded++
            } catch (error: NostosError) {
                val status = error.definiteWriteRejectionStatus()
                if (status != null) {
                    handleWriteRejection(OutboxKinds.BOOK_DELETE, entry, status, error.writeRejectionMessage())
                } else {
                    throw error
                }
            }
        }
        for (entry in db.outboxDao().forKind(OutboxKinds.COLLECTION)) {
            val op = decodeCollectionPayload(entry.payload)?.op
            if (op != CollectionPayloadOps.DELETE) continue
            try {
                api.deleteCollection(entry.entityId)
                db.writeTransaction {
                    db.outboxDao().deleteIfGeneration(OutboxKinds.COLLECTION, entry.entityId, entry.generation)
                    db.writeFailureDao().clear(OutboxKinds.COLLECTION, entry.entityId)
                    db.collectionDao().delete(entry.entityId)
                    db.bookCollectionDao().deleteForCollection(entry.entityId)
                }
                uploaded++
            } catch (error: NostosError) {
                val status = error.definiteWriteRejectionStatus()
                if (status != null) {
                    handleWriteRejection(OutboxKinds.COLLECTION, entry, status, error.writeRejectionMessage())
                } else {
                    throw error
                }
            }
        }
        return uploaded
    }

    private suspend fun handleWriteRejection(
        kind: String,
        entry: OutboxEntity,
        status: Int,
        message: String?,
        failureKind: String = kind,
        failureEntityId: String = entry.entityId,
    ) {
        val now = clock.nowMillis()
        db.writeTransaction {
            val deleted = db.outboxDao().deleteIfGeneration(kind, entry.entityId, entry.generation)
            if (deleted > 0) {
                db.writeFailureDao().upsert(
                    WriteFailureEntity(
                        kind = failureKind,
                        entityId = failureEntityId,
                        status = status,
                        message = message,
                        failedAtMillis = now,
                    ),
                )
                db.invalidateLibraryCache()
            }
        }
    }

    private suspend fun dropMalformedWrite(
        kind: String,
        entry: OutboxEntity,
        message: String,
        failureKind: String = kind,
        failureEntityId: String = entry.entityId,
    ) {
        val now = clock.nowMillis()
        db.writeTransaction {
            val deleted = db.outboxDao().deleteIfGeneration(kind, entry.entityId, entry.generation)
            if (deleted > 0) {
                db.writeFailureDao().upsert(
                    WriteFailureEntity(
                        kind = failureKind,
                        entityId = failureEntityId,
                        status = 0,
                        message = message,
                        failedAtMillis = now,
                    ),
                )
                db.invalidateLibraryCache()
            }
        }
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

        /** How long the account profile of one engine counts as fresh. */
        const val PROFILE_REFRESH_MILLIS = 60 * 60 * 1000L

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
