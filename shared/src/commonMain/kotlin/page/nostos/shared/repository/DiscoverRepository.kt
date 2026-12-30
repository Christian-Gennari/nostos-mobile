package page.nostos.shared.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import page.nostos.shared.protocol.DiscoverBookDto
import page.nostos.shared.protocol.DiscoverPreferencesDto
import page.nostos.shared.protocol.DiscoverResponseDto
import page.nostos.shared.protocol.NostosApi
import page.nostos.shared.protocol.NostosError
import page.nostos.shared.protocol.NostosJson
import page.nostos.shared.protocol.UpdateDiscoverPreferencesRequest
import page.nostos.shared.store.CaptureDatabase
import page.nostos.shared.store.DiscoverBookEntity
import page.nostos.shared.store.DiscoverOutboxEntity
import page.nostos.shared.store.DiscoverOutboxKinds
import page.nostos.shared.store.DiscoverPreferencesEntity
import page.nostos.shared.store.DiscoverSnapshotEntity
import page.nostos.shared.store.writeTransaction
import page.nostos.shared.util.LocalClock

/**
 * The offline-first Discover page. The cached answer, opened book pages, tuning preferences and
 * queued preference, dismissal and reset writes live in [CaptureDatabase].
 * Screens read only from the local flows; [CaptureSyncEngine] pushes the
 * outbox and the screen asks [refresh] for a fresh answer.
 */
class DiscoverRepository(
    private val db: CaptureDatabase,
    private val clock: LocalClock = LocalClock.System,
) {
    /** The cached answer, or null when none was saved yet. */
    fun observeSnapshot(): Flow<DiscoverSnapshot?> =
        db
            .discoverSnapshotDao()
            .observe(SNAPSHOT_KEY)
            .map { entity -> entity?.toSnapshot() }

    /** The cached page of one suggested book, or null before it was first opened. */
    fun observeBook(
        title: String,
        author: String,
    ): Flow<DiscoverBook?> =
        db
            .discoverBookDao()
            .observe(address(title, author))
            .map { entity ->
                entity?.let {
                    runCatching {
                        NostosJson.decodeFromString(DiscoverBookDto.serializer(), it.payloadJson).toModel()
                    }.getOrNull()
                }
            }

    /** Fetches one suggested book's page into the local database. */
    suspend fun refreshBook(
        api: NostosApi,
        title: String,
        author: String,
    ): DiscoverBookFetch {
        val book =
            try {
                api.discoverBook(title, author)
            } catch (error: NostosError) {
                if (!error.isMissingDiscoverRoute()) throw error
                return DiscoverBookFetch.NotOnServer
            }
        db.writeTransaction {
            db.discoverBookDao().upsert(
                DiscoverBookEntity(
                    address = address(title, author),
                    payloadJson = NostosJson.encodeToString(DiscoverBookDto.serializer(), book),
                    fetchedAtMillis = clock.nowMillis(),
                ),
            )
            db.discoverBookDao().prune(KEPT_BOOKS)
        }
        return DiscoverBookFetch.Saved
    }

    /** Free editions of exactly this book that the server can import. */
    suspend fun copies(
        api: NostosApi,
        title: String,
        author: String,
    ): List<DiscoverCopy> = api.discoverCopies(title, author).map { it.toModel() }

    /** The local tuning preferences, or null before the first save or refresh. */
    fun observePreferences(): Flow<DiscoverPreferences?> =
        db
            .discoverPreferencesDao()
            .observe()
            .map { entity -> entity?.toModel() }

    /** Pick keys dismissed locally and not yet hidden by a fresh snapshot. */
    fun observePendingDismissKeys(): Flow<Set<String>> =
        db
            .discoverOutboxDao()
            .observePendingDismissKeys()
            .map { keys -> keys.toSet() }

    /** Number of queued Discover writes waiting to sync. */
    fun observePendingCount(): Flow<Int> = db.discoverOutboxDao().observeCount()

    /** One local count of queued Discover writes. */
    suspend fun pendingCount(): Int = db.discoverOutboxDao().count()

    /**
     * Applies [patch] locally at once and queues the merged preference update.
     * Repeated edits fold into one pending row so the server sees the latest
     * state.
     */
    suspend fun updatePreferences(patch: DiscoverPreferencesPatch) {
        if (
            patch.useLibrary == null &&
            patch.useNotes == null &&
            patch.includeShelves == null &&
            patch.instantOnly == null &&
            patch.includeAudio == null &&
            patch.excludedCollectionIds == null
        ) {
            return
        }
        db.writeTransaction {
            val now = clock.nowMillis()
            val existing = db.discoverPreferencesDao().get()?.toModel() ?: DiscoverPreferences()
            val updated =
                existing.copy(
                    useLibrary = patch.useLibrary ?: existing.useLibrary,
                    useNotes = patch.useNotes ?: existing.useNotes,
                    includeShelves = patch.includeShelves ?: existing.includeShelves,
                    instantOnly = patch.instantOnly ?: existing.instantOnly,
                    includeAudio = patch.includeAudio ?: existing.includeAudio,
                    excludedCollectionIds =
                        patch.excludedCollectionIds ?: existing.excludedCollectionIds,
                )
            db.discoverPreferencesDao().upsert(updated.toEntity(now))
            val outbox = db.discoverOutboxDao()
            val pending =
                outbox.get(
                    DiscoverOutboxKinds.PREFERENCES,
                    DiscoverOutboxKinds.PREFERENCES_ENTITY_ID,
                )
            val previous =
                pending?.payload?.let { payload ->
                    runCatching {
                        NostosJson.decodeFromString(
                            UpdateDiscoverPreferencesRequest.serializer(),
                            payload,
                        )
                    }.getOrNull()
                }
            val request =
                UpdateDiscoverPreferencesRequest(
                    useLibrary = patch.useLibrary ?: previous?.useLibrary,
                    useNotes = patch.useNotes ?: previous?.useNotes,
                    includeShelves = patch.includeShelves ?: previous?.includeShelves,
                    instantOnly = patch.instantOnly ?: previous?.instantOnly,
                    includeAudio = patch.includeAudio ?: previous?.includeAudio,
                    excludedCollectionIds =
                        patch.excludedCollectionIds ?: previous?.excludedCollectionIds,
                )
            outbox.upsert(
                DiscoverOutboxEntity(
                    kind = DiscoverOutboxKinds.PREFERENCES,
                    entityId = DiscoverOutboxKinds.PREFERENCES_ENTITY_ID,
                    payload =
                        NostosJson.encodeToString(
                            UpdateDiscoverPreferencesRequest.serializer(),
                            request,
                        ),
                    generation = (pending?.generation ?: 0L) + 1L,
                    queuedAtMillis = now,
                ),
            )
        }
    }

    /**
     * Dismisses one pick locally at once: the key is queued for the server,
     * removed from cached snapshots, and counted in local preferences.
     */
    suspend fun dismiss(key: String) {
        val trimmed = key.trim()
        if (trimmed.isEmpty()) return
        db.writeTransaction {
            val now = clock.nowMillis()
            val outbox = db.discoverOutboxDao()
            val existing =
                outbox.get(DiscoverOutboxKinds.DISMISS, trimmed)
            outbox.delete(DiscoverOutboxKinds.RESTORE, trimmed)
            outbox.upsert(
                DiscoverOutboxEntity(
                    kind = DiscoverOutboxKinds.DISMISS,
                    entityId = trimmed,
                    payload = null,
                    generation = (existing?.generation ?: 0L) + 1L,
                    queuedAtMillis = now,
                ),
            )
            val preferences = db.discoverPreferencesDao().get()?.toModel() ?: DiscoverPreferences()
            if (existing == null) {
                db
                    .discoverPreferencesDao()
                    .upsert(
                        preferences
                            .copy(dismissedCount = preferences.dismissedCount + 1)
                            .toEntity(now),
                    )
            }
            for (snapshot in db.discoverSnapshotDao().getAll()) {
                val updated = removeDismissedPick(snapshot.payloadJson, trimmed) ?: continue
                db.discoverSnapshotDao().upsert(snapshot.copy(payloadJson = updated))
            }
        }
    }

    /**
     * Takes back a dismissal and queues it for the server, which may already
     * have the dismissal. The pick returns with the next refresh.
     */
    suspend fun restore(key: String) {
        val trimmed = key.trim()
        if (trimmed.isEmpty()) return
        db.writeTransaction {
            val now = clock.nowMillis()
            val outbox = db.discoverOutboxDao()
            outbox.delete(DiscoverOutboxKinds.DISMISS, trimmed)
            outbox.upsert(
                DiscoverOutboxEntity(
                    kind = DiscoverOutboxKinds.RESTORE,
                    entityId = trimmed,
                    payload = null,
                    generation = (outbox.get(DiscoverOutboxKinds.RESTORE, trimmed)?.generation ?: 0L) + 1L,
                    queuedAtMillis = now,
                ),
            )
            val preferences = db.discoverPreferencesDao().get()?.toModel() ?: return@writeTransaction
            db.discoverPreferencesDao().upsert(
                preferences
                    .copy(dismissedCount = (preferences.dismissedCount - 1).coerceAtLeast(0))
                    .toEntity(now),
            )
        }
    }

    /** Restores default preferences at once, cancelling older pending tuning and dismissals. */
    suspend fun reset() {
        db.writeTransaction {
            val now = clock.nowMillis()
            val outbox = db.discoverOutboxDao()
            db.discoverPreferencesDao().upsert(DiscoverPreferences.Default.toEntity(now))
            outbox.deleteKind(DiscoverOutboxKinds.PREFERENCES)
            outbox.deleteKind(DiscoverOutboxKinds.DISMISS)
            outbox.deleteKind(DiscoverOutboxKinds.RESTORE)
            val existingReset =
                outbox.get(DiscoverOutboxKinds.RESET, DiscoverOutboxKinds.RESET_ENTITY_ID)
            outbox.upsert(
                DiscoverOutboxEntity(
                    kind = DiscoverOutboxKinds.RESET,
                    entityId = DiscoverOutboxKinds.RESET_ENTITY_ID,
                    payload = null,
                    generation = (existingReset?.generation ?: 0L) + 1L,
                    queuedAtMillis = now,
                ),
            )
        }
    }

    /**
     * Fetches the Discover answer for [seed], saving the snapshot
     * and server preferences in one transaction. A pending local preference
     * edit wins over the server's copy until it confirms.
     */
    suspend fun refresh(
        api: NostosApi,
        seed: Int,
    ): DiscoverSnapshot {
        val response = api.discover(seed)
        val now = clock.nowMillis()
        val payload = NostosJson.encodeToString(DiscoverResponseDto.serializer(), response)
        db.writeTransaction {
            val outbox = db.discoverOutboxDao()
            db
                .discoverSnapshotDao()
                .upsert(
                    DiscoverSnapshotEntity(
                        mood = SNAPSHOT_KEY,
                        seed = seed,
                        payloadJson = payload,
                        fetchedAtMillis = now,
                    ),
                )
            val pendingTuning =
                outbox.get(
                    DiscoverOutboxKinds.PREFERENCES,
                    DiscoverOutboxKinds.PREFERENCES_ENTITY_ID,
                ) != null ||
                    outbox.get(
                        DiscoverOutboxKinds.RESET,
                        DiscoverOutboxKinds.RESET_ENTITY_ID,
                    ) != null
            if (!pendingTuning) {
                db.discoverPreferencesDao().upsert(response.preferences.toEntity(now))
            }
        }
        return response.toModel(seed = seed, fetchedAtMillis = now)
    }

    /**
     * Drains queued Discover writes in order: reset, then preference updates,
     * then dismissals and restores. A confirmed write removes only its own generation. A
     * 404 or 405 (an older server without the route) drops the row instead of
     * blocking the queue; any other failure keeps the row for a retry.
     */
    suspend fun pushPending(api: NostosApi): Int {
        var pushed = 0
        for (entry in db.discoverOutboxDao().forKind(DiscoverOutboxKinds.RESET)) {
            try {
                val preferences = api.resetDiscover()
                db.writeTransaction {
                    val outbox = db.discoverOutboxDao()
                    val current =
                        outbox.get(DiscoverOutboxKinds.RESET, DiscoverOutboxKinds.RESET_ENTITY_ID)
                    val stillCurrent = current?.generation == entry.generation
                    outbox.deleteIfGeneration(entry.kind, entry.entityId, entry.generation)
                    val newerTuning =
                        outbox.get(
                            DiscoverOutboxKinds.PREFERENCES,
                            DiscoverOutboxKinds.PREFERENCES_ENTITY_ID,
                        ) != null
                    if (stillCurrent && !newerTuning) {
                        db.discoverPreferencesDao().upsert(preferences.toEntity(clock.nowMillis()))
                    }
                }
                pushed += 1
            } catch (error: NostosError) {
                if (!error.isMissingDiscoverRoute()) throw error
                db.writeTransaction {
                    db
                        .discoverOutboxDao()
                        .deleteIfGeneration(entry.kind, entry.entityId, entry.generation)
                }
                pushed += 1
            }
        }
        for (entry in db.discoverOutboxDao().forKind(DiscoverOutboxKinds.PREFERENCES)) {
            val request =
                decodeUpdateRequest(entry.payload) ?: db
                    .discoverPreferencesDao()
                    .get()
                    ?.toModel()
                    ?.toRequest()
            if (request == null) {
                db.writeTransaction {
                    db
                        .discoverOutboxDao()
                        .deleteIfGeneration(entry.kind, entry.entityId, entry.generation)
                }
                continue
            }
            try {
                val preferences = api.updateDiscoverPreferences(request)
                db.writeTransaction {
                    val outbox = db.discoverOutboxDao()
                    val current =
                        outbox.get(
                            DiscoverOutboxKinds.PREFERENCES,
                            DiscoverOutboxKinds.PREFERENCES_ENTITY_ID,
                        )
                    val stillCurrent = current?.generation == entry.generation
                    outbox.deleteIfGeneration(entry.kind, entry.entityId, entry.generation)
                    val newerTuning =
                        outbox.get(
                            DiscoverOutboxKinds.PREFERENCES,
                            DiscoverOutboxKinds.PREFERENCES_ENTITY_ID,
                        ) != null ||
                            outbox.get(
                                DiscoverOutboxKinds.RESET,
                                DiscoverOutboxKinds.RESET_ENTITY_ID,
                            ) != null
                    if (stillCurrent && !newerTuning) {
                        db.discoverPreferencesDao().upsert(preferences.toEntity(clock.nowMillis()))
                    }
                }
                pushed += 1
            } catch (error: NostosError) {
                if (!error.isMissingDiscoverRoute()) throw error
                db.writeTransaction {
                    db
                        .discoverOutboxDao()
                        .deleteIfGeneration(entry.kind, entry.entityId, entry.generation)
                }
                pushed += 1
            }
        }
        val decisions =
            db.discoverOutboxDao().forKind(DiscoverOutboxKinds.DISMISS) +
                db.discoverOutboxDao().forKind(DiscoverOutboxKinds.RESTORE)
        for (entry in decisions) {
            try {
                if (entry.kind == DiscoverOutboxKinds.RESTORE) {
                    api.restoreDiscover(entry.entityId)
                } else {
                    api.dismissDiscover(entry.entityId)
                }
                db.writeTransaction {
                    db
                        .discoverOutboxDao()
                        .deleteIfGeneration(entry.kind, entry.entityId, entry.generation)
                }
                pushed += 1
            } catch (error: NostosError) {
                if (!error.isMissingDiscoverRoute()) throw error
                db.writeTransaction {
                    db
                        .discoverOutboxDao()
                        .deleteIfGeneration(entry.kind, entry.entityId, entry.generation)
                }
                pushed += 1
            }
        }
        return pushed
    }

    private fun DiscoverPreferencesEntity.toModel(): DiscoverPreferences =
        DiscoverPreferences(
            useLibrary = useLibrary,
            useNotes = useNotes,
            includeShelves = includeShelves,
            instantOnly = instantOnly,
            includeAudio = includeAudio,
            excludedCollectionIds = decodeExcludedCollections(excludedCollectionIdsJson),
            dismissedCount = dismissedCount,
        )

    private fun DiscoverPreferences.toEntity(now: Long): DiscoverPreferencesEntity =
        DiscoverPreferencesEntity(
            id = 1,
            useLibrary = useLibrary,
            useNotes = useNotes,
            includeShelves = includeShelves,
            instantOnly = instantOnly,
            includeAudio = includeAudio,
            excludedCollectionIdsJson = encodeExcludedCollections(excludedCollectionIds),
            dismissedCount = dismissedCount,
            updatedAtMillis = now,
        )

    private fun DiscoverPreferences.toRequest(): UpdateDiscoverPreferencesRequest =
        UpdateDiscoverPreferencesRequest(
            useLibrary = useLibrary,
            useNotes = useNotes,
            includeShelves = includeShelves,
            instantOnly = instantOnly,
            includeAudio = includeAudio,
            excludedCollectionIds = excludedCollectionIds,
        )

    private fun DiscoverPreferencesDto.toEntity(now: Long): DiscoverPreferencesEntity =
        DiscoverPreferencesEntity(
            id = 1,
            useLibrary = useLibrary,
            useNotes = useNotes,
            includeShelves = includeShelves,
            instantOnly = instantOnly,
            includeAudio = includeAudio,
            excludedCollectionIdsJson = encodeExcludedCollections(excludedCollectionIds),
            dismissedCount = dismissedCount,
            updatedAtMillis = now,
        )

    private fun DiscoverSnapshotEntity.toSnapshot(): DiscoverSnapshot? {
        val response =
            runCatching {
                NostosJson.decodeFromString(DiscoverResponseDto.serializer(), payloadJson)
            }.getOrNull() ?: return null
        return response.toModel(seed = seed, fetchedAtMillis = fetchedAtMillis)
    }

    private fun decodeUpdateRequest(payload: String?): UpdateDiscoverPreferencesRequest? {
        val text = payload?.takeIf { it.isNotBlank() } ?: return null
        return runCatching {
            NostosJson.decodeFromString(UpdateDiscoverPreferencesRequest.serializer(), text)
        }.getOrNull()
    }

    private fun removeDismissedPick(
        payloadJson: String,
        key: String,
    ): String? {
        val response =
            runCatching {
                NostosJson.decodeFromString(DiscoverResponseDto.serializer(), payloadJson)
            }.getOrNull() ?: return null
        val spotlightChanged = response.spotlight?.key == key
        val table = response.table.filter { it.key != key }
        val tableChanged = table.size != response.table.size
        val sections =
            response.sections
                .map { section -> section.copy(picks = section.picks.filter { it.key != key }) }
                .filter { it.picks.isNotEmpty() }
        if (!spotlightChanged && !tableChanged && sections == response.sections) return null
        val updated =
            response.copy(
                spotlight = if (spotlightChanged) null else response.spotlight,
                table = table,
                sections = sections,
            )
        return NostosJson.encodeToString(DiscoverResponseDto.serializer(), updated)
    }

    private fun encodeExcludedCollections(ids: List<String>): String =
        NostosJson.encodeToString(ListSerializer(String.serializer()), ids.distinct())

    private fun decodeExcludedCollections(json: String): List<String> =
        runCatching {
            NostosJson.decodeFromString(ListSerializer(String.serializer()), json)
        }.getOrDefault(emptyList())

    private fun NostosError.isMissingDiscoverRoute(): Boolean = this is NostosError.ServerError && (status == 404 || status == 405)

    /** A suggested book has no id: its title and author are its address. */
    private fun address(
        title: String,
        author: String,
    ): String = "${author.trim().lowercase()}|${title.trim().lowercase()}"

    private companion object {
        const val SNAPSHOT_KEY = "all"
        const val KEPT_BOOKS = 100
    }
}
