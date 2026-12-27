package page.nostos.shared.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import page.nostos.shared.protocol.DiscoverPreferencesDto
import page.nostos.shared.protocol.DiscoverResponseDto
import page.nostos.shared.protocol.NostosApi
import page.nostos.shared.protocol.NostosError
import page.nostos.shared.protocol.NostosJson
import page.nostos.shared.protocol.UpdateDiscoverPreferencesRequest
import page.nostos.shared.store.CaptureDatabase
import page.nostos.shared.store.DiscoverOutboxEntity
import page.nostos.shared.store.DiscoverOutboxKinds
import page.nostos.shared.store.DiscoverPreferencesEntity
import page.nostos.shared.store.DiscoverSnapshotEntity
import page.nostos.shared.store.writeTransaction
import page.nostos.shared.util.LocalClock

/**
 * The offline-first Discover table. Cached snapshots, tuning preferences and
 * queued preference, dismissal and reset writes live in [CaptureDatabase].
 * Screens read only from the local flows; [CaptureSyncEngine] pushes the
 * outbox and the screen asks [refresh] for a fresh answer.
 */
class DiscoverRepository(
    private val db: CaptureDatabase,
    private val clock: LocalClock = LocalClock.System,
) {
    /** The cached snapshot for [mood], or null when none was saved yet. */
    fun observeSnapshot(mood: DiscoverMood): Flow<DiscoverSnapshot?> =
        db
            .discoverSnapshotDao()
            .observe(mood.wire)
            .map { entity -> entity?.toSnapshot() }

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

    /** Restores default preferences at once, cancelling older pending tuning and dismissals. */
    suspend fun reset() {
        db.writeTransaction {
            val now = clock.nowMillis()
            val outbox = db.discoverOutboxDao()
            db.discoverPreferencesDao().upsert(DiscoverPreferences.Default.toEntity(now))
            outbox.deleteKind(DiscoverOutboxKinds.PREFERENCES)
            outbox.deleteKind(DiscoverOutboxKinds.DISMISS)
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
     * Fetches the Discover answer for [mood] and [seed], saving the snapshot
     * and server preferences in one transaction. A pending local preference
     * edit wins over the server's copy until it confirms.
     */
    suspend fun refresh(
        api: NostosApi,
        mood: DiscoverMood,
        seed: Int,
    ): DiscoverSnapshot {
        val response = api.discover(mood.wire, seed)
        val now = clock.nowMillis()
        val payload = NostosJson.encodeToString(DiscoverResponseDto.serializer(), response)
        db.writeTransaction {
            val outbox = db.discoverOutboxDao()
            db
                .discoverSnapshotDao()
                .upsert(
                    DiscoverSnapshotEntity(
                        mood = mood.wire,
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
        return response.toModel(mood = mood.wire, seed = seed, fetchedAtMillis = now)
    }

    /**
     * Drains queued Discover writes in order: reset, then preference updates,
     * then dismissals. A confirmed write removes only its own generation. A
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
        for (entry in db.discoverOutboxDao().forKind(DiscoverOutboxKinds.DISMISS)) {
            try {
                api.dismissDiscover(entry.entityId)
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
        return response.toModel(mood = mood, seed = seed, fetchedAtMillis = fetchedAtMillis)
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
        if (!spotlightChanged && !tableChanged) return null
        val updated =
            response.copy(
                spotlight = if (spotlightChanged) null else response.spotlight,
                table = table,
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
}
