package page.nostos.shared.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import page.nostos.shared.store.AnnotationEntity
import page.nostos.shared.store.NostosDatabase
import page.nostos.shared.store.OutboxKinds
import page.nostos.shared.store.TopicEntity
import page.nostos.shared.store.TopicKindEntity
import page.nostos.shared.store.TopicReferences
import page.nostos.shared.store.effectiveNowMillis
import page.nostos.shared.store.enqueue
import page.nostos.shared.store.isValidTopicName
import page.nostos.shared.store.normalizeTopicName
import page.nostos.shared.store.replaceAnnotationIndex
import page.nostos.shared.store.replaceTopicIndex
import page.nostos.shared.store.toModel
import page.nostos.shared.store.toTopic
import page.nostos.shared.store.toTopicKind
import page.nostos.shared.store.writeTransaction
import page.nostos.shared.util.LocalClock
import page.nostos.shared.util.UuidV7
import kotlin.random.Random

/**
 * Reads and edits topics and topic kinds. Names fold the way the server folds
 * them (NFC, trim, upper case), so `[[gulligt]]` and `[[Gulligt]]` are one topic.
 *
 * Renames, merges, descriptions, kind assignments and deletes are optimistic:
 * the local rows and note texts change in the same transaction that queues the
 * outbox row. Notes rewritten for a topic change are not queued as note edits;
 * the server rewrites its own copies and the next annotation pull brings them.
 * Kind creates use a local id until the server answers with the real one, which
 * is then adopted everywhere the local id was used.
 */
class TopicRepository(
    private val db: NostosDatabase,
    private val clock: LocalClock = LocalClock.System,
    private val random: Random = Random.Default,
) {
    private val features = ServerFeatures(db)

    /** All topics, ordered by name. */
    fun observeAll(): Flow<List<Topic>> = db.topicDao().observeLive().map { rows -> rows.map { it.toTopic() } }

    /** Topics that at least one live annotation uses. */
    fun observeUsed(): Flow<List<Topic>> = db.topicDao().observeUsed().map { rows -> rows.map { it.toTopic() } }

    /** All topic kinds in their web sort order, for colour badges. */
    fun observeKinds(): Flow<List<TopicKind>> = db.topicKindDao().observeAll().map { rows -> rows.map { it.toTopicKind() } }

    /** One snapshot of the topic kinds. */
    suspend fun getKinds(): List<TopicKind> = db.topicKindDao().getAll().map { it.toTopicKind() }

    /** One live topic, or null. */
    suspend fun get(id: String): Topic? =
        db
            .topicDao()
            .get(id)
            ?.takeIf { it.deletedAtMillis == null }
            ?.toTopic()

    /** Refused queued topic and kind writes. */
    fun observeFailures(): Flow<List<LibraryWriteFailure>> =
        db.writeFailureDao().observeAll().map { rows ->
            rows.mapNotNull { it.toModel() }.filter {
                it.kind == LibraryWriteKind.Topic || it.kind == LibraryWriteKind.TopicKind
            }
        }

    /** Refused queued topic or kind writes for one id. */
    fun observeFailuresFor(entityId: String): Flow<List<LibraryWriteFailure>> =
        db.writeFailureDao().observeFor(entityId).map { rows ->
            rows.mapNotNull { it.toModel() }.filter {
                it.kind == LibraryWriteKind.Topic || it.kind == LibraryWriteKind.TopicKind
            }
        }

    /** Dismisses one stored refusal. */
    suspend fun clearFailure(
        kind: LibraryWriteKind,
        entityId: String,
    ) {
        db.writeTransaction { db.writeFailureDao().clear(kind.wire, entityId) }
    }

    /** Dismisses every stored refusal for one topic or kind id. */
    suspend fun clearFailuresFor(entityId: String) {
        db.writeTransaction { db.writeFailureDao().clearFor(entityId) }
    }

    /**
     * Saves a topic. With a null id, an existing topic with the same folded
     * name is reused instead of making a duplicate. With an id, the name can
     * not change here: use [rename] so a rename onto an existing name merges
     * the two topics. Description and kind edits use the topic write routes
     * when the server has `topics_write`; an older server keeps the
     * `/topics/sync` upsert behaviour.
     *
     * @throws IllegalArgumentException for an invalid name, unknown id, name clash or changed name.
     */
    suspend fun save(draft: TopicDraft): String =
        db.writeTransaction {
            require(isValidTopicName(draft.name)) { "Invalid topic name" }
            val now = db.effectiveNowMillis(clock)
            val trimmed = draft.name.trim()
            val normalized = normalizeTopicName(trimmed)
            val description = draft.description?.trim()?.takeIf { it.isNotEmpty() }
            val kindSource = if (draft.kindId != null) draft.kindSource else null
            val writeRoutes = features.supports(ServerFeatures.TOPICS_WRITE)

            if (draft.id == null) {
                val existing = db.topicDao().getByNormalizedName(normalized)
                if (existing != null) {
                    val needsFill =
                        (existing.description.isNullOrBlank() && description != null) ||
                            (existing.kindId == null && draft.kindId != null)
                    if (needsFill) {
                        val updated =
                            existing.copy(
                                description = existing.description?.takeIf { it.isNotBlank() } ?: description,
                                kindId = existing.kindId ?: draft.kindId,
                                kindSource = existing.kindSource ?: kindSource,
                                updatedAtMillis = now,
                            )
                        db.topicDao().replaceTopicIndex(updated, db.searchDao())
                        db.outboxDao().enqueue(OutboxKinds.TOPIC, existing.id, now)
                    }
                    return@writeTransaction existing.id
                }
                val id = UuidV7.newId(now, random)
                val entity =
                    TopicEntity(
                        id = id,
                        name = trimmed,
                        normalizedName = normalized,
                        description = description,
                        kindId = draft.kindId,
                        kindSource = kindSource,
                        updatedAtMillis = now,
                        serverUpdatedAtMillis = null,
                        deletedAtMillis = null,
                    )
                db.topicDao().replaceTopicIndex(entity, db.searchDao())
                db.outboxDao().enqueue(OutboxKinds.TOPIC, id, now)
                db.writeFailureDao().clear(OutboxKinds.TOPIC, id)
                return@writeTransaction id
            }

            val existing = db.topicDao().get(draft.id)
            require(existing != null) { "Unknown topic: ${draft.id}" }
            require(existing.deletedAtMillis == null) { "Topic was deleted: ${draft.id}" }
            require(normalizeTopicName(existing.name) == normalized) {
                "Topic rename is not supported by save: use rename(id, name) instead"
            }
            val clash = db.topicDao().getByNormalizedName(normalized)
            require(clash == null || clash.id == existing.id) { "Topic name already exists" }
            if (writeRoutes) {
                var updated = existing
                if (updated.description != description) {
                    updated = updated.copy(description = description, updatedAtMillis = now)
                    db.topicDao().replaceTopicIndex(updated, db.searchDao())
                    db
                        .outboxDao()
                        .enqueue(
                            OutboxKinds.TOPIC_DESCRIPTION,
                            existing.id,
                            now,
                            encodeDescriptionPayload(TopicDescriptionPayload(description)),
                        )
                    db.writeFailureDao().clear(OutboxKinds.TOPIC, existing.id)
                }
                if (updated.kindId != draft.kindId || updated.kindSource != kindSource) {
                    if (updated.description == description) {
                        updated = updated.copy(kindId = draft.kindId, kindSource = kindSource, updatedAtMillis = now)
                        db.topicDao().replaceTopicIndex(updated, db.searchDao())
                    } else {
                        updated = updated.copy(kindId = draft.kindId, kindSource = kindSource)
                        db.topicDao().replaceTopicIndex(updated, db.searchDao())
                    }
                    db
                        .outboxDao()
                        .enqueue(
                            OutboxKinds.TOPIC_KIND,
                            existing.id,
                            now,
                            encodeTopicKindPayload(TopicKindPayload(draft.kindId)),
                        )
                    db.writeFailureDao().clear(OutboxKinds.TOPIC, existing.id)
                }
                return@writeTransaction existing.id
            }

            val updated =
                existing.copy(
                    description = description,
                    kindId = draft.kindId,
                    kindSource = kindSource,
                    updatedAtMillis = now,
                )
            db.topicDao().replaceTopicIndex(updated, db.searchDao())
            db.outboxDao().enqueue(OutboxKinds.TOPIC, existing.id, now)
            existing.id
        }

    /**
     * Renames a topic and rewrites local `[[Old Name]]` references in linked
     * notes. A name that another live topic already has (folded) merges this
     * topic into that one instead.
     */
    suspend fun rename(
        id: String,
        name: String,
    ): LibraryWriteResult {
        if (!features.supports(ServerFeatures.TOPICS_WRITE)) {
            return LibraryWriteResult.Unsupported(ServerFeatures.TOPICS_WRITE)
        }
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return LibraryWriteResult.Invalid("Topic name cannot be empty.")
        if (!isValidTopicName(trimmed)) {
            return LibraryWriteResult.Invalid(
                "A topic name is 1 to 200 characters on one line, without [[, ]] or |, and does not start with [ or end with ].",
            )
        }
        return db.writeTransaction {
            val source =
                db.topicDao().get(id)?.takeIf { it.deletedAtMillis == null }
                    ?: return@writeTransaction LibraryWriteResult.Invalid("Unknown topic")
            val normalized = normalizeTopicName(trimmed)
            val target = db.topicDao().getByNormalizedName(normalized)
            if (target != null && target.id != id) {
                mergeLocal(source, target, db.effectiveNowMillis(clock))
                return@writeTransaction LibraryWriteResult.Queued(target.id)
            }
            val now = db.effectiveNowMillis(clock)
            if (source.name == trimmed && source.normalizedName == normalized) {
                return@writeTransaction LibraryWriteResult.Queued(id)
            }
            rewriteNotes(source.id, now) { content ->
                TopicReferences.rename(content, source.name, trimmed)
            }
            val updated =
                source.copy(
                    name = trimmed,
                    normalizedName = normalized,
                    updatedAtMillis = now,
                )
            db.topicDao().replaceTopicIndex(updated, db.searchDao())
            db
                .outboxDao()
                .enqueue(
                    OutboxKinds.TOPIC_RENAME,
                    id,
                    now,
                    encodeRenamePayload(TopicRenamePayload(trimmed)),
                )
            db.writeFailureDao().clear(OutboxKinds.TOPIC, id)
            LibraryWriteResult.Queued(id)
        }
    }

    /** Merges topic [id] into [targetId], moving its links, notes references and missing metadata. */
    suspend fun merge(
        id: String,
        targetId: String,
    ): LibraryWriteResult {
        if (!features.supports(ServerFeatures.TOPICS_WRITE)) {
            return LibraryWriteResult.Unsupported(ServerFeatures.TOPICS_WRITE)
        }
        if (id == targetId) return LibraryWriteResult.Invalid("A topic cannot be merged into itself.")
        return db.writeTransaction {
            val source =
                db.topicDao().get(id)?.takeIf { it.deletedAtMillis == null }
                    ?: return@writeTransaction LibraryWriteResult.Invalid("Unknown topic")
            val target =
                db.topicDao().get(targetId)?.takeIf { it.deletedAtMillis == null }
                    ?: return@writeTransaction LibraryWriteResult.Invalid("Unknown target topic")
            mergeLocal(source, target, db.effectiveNowMillis(clock))
            LibraryWriteResult.Queued(target.id)
        }
    }

    /** Sets or clears topic [id]'s description (blank text clears it). */
    suspend fun setDescription(
        id: String,
        text: String?,
    ): LibraryWriteResult {
        if (!features.supports(ServerFeatures.TOPICS_WRITE)) {
            return LibraryWriteResult.Unsupported(ServerFeatures.TOPICS_WRITE)
        }
        val description = text?.trim()?.takeIf { it.isNotEmpty() }
        if (description != null && description.length > MAX_DESCRIPTION_LENGTH) {
            return LibraryWriteResult.Invalid("A topic's description is at most $MAX_DESCRIPTION_LENGTH characters.")
        }
        return db.writeTransaction {
            val existing =
                db.topicDao().get(id)?.takeIf { it.deletedAtMillis == null }
                    ?: return@writeTransaction LibraryWriteResult.Invalid("Unknown topic")
            if (existing.description == description) return@writeTransaction LibraryWriteResult.Queued(id)
            val now = db.effectiveNowMillis(clock)
            db.topicDao().replaceTopicIndex(existing.copy(description = description, updatedAtMillis = now), db.searchDao())
            db
                .outboxDao()
                .enqueue(
                    OutboxKinds.TOPIC_DESCRIPTION,
                    id,
                    now,
                    encodeDescriptionPayload(TopicDescriptionPayload(description)),
                )
            db.writeFailureDao().clear(OutboxKinds.TOPIC, id)
            LibraryWriteResult.Queued(id)
        }
    }

    /** Assigns [kindId] to every topic in [ids], or clears their kind when null. */
    suspend fun setKind(
        ids: List<String>,
        kindId: String?,
    ): LibraryWriteResult {
        if (!features.supports(ServerFeatures.TOPICS_WRITE)) {
            return LibraryWriteResult.Unsupported(ServerFeatures.TOPICS_WRITE)
        }
        val distinct = ids.distinct()
        if (distinct.isEmpty()) return LibraryWriteResult.Invalid("At least one topic id is required.")
        if (distinct.size > 500) return LibraryWriteResult.Invalid("At most 500 topics can be updated at once.")
        return db.writeTransaction {
            if (kindId != null && db.topicKindDao().get(kindId) == null) {
                return@writeTransaction LibraryWriteResult.Invalid("Topic kind not found.")
            }
            val topics = db.topicDao().getByIds(distinct).filter { it.deletedAtMillis == null }
            if (topics.size != distinct.size) {
                return@writeTransaction LibraryWriteResult.Invalid("One or more topics were not found.")
            }
            val now = db.effectiveNowMillis(clock)
            val source = if (kindId != null) TOPIC_KIND_SOURCE_READER else null
            for (topic in topics) {
                if (topic.kindId == kindId && topic.kindSource == source) continue
                db.topicDao().replaceTopicIndex(
                    topic.copy(kindId = kindId, kindSource = source, updatedAtMillis = now),
                    db.searchDao(),
                )
                db
                    .outboxDao()
                    .enqueue(
                        OutboxKinds.TOPIC_KIND,
                        topic.id,
                        now,
                        encodeTopicKindPayload(TopicKindPayload(kindId)),
                    )
                db.writeFailureDao().clear(OutboxKinds.TOPIC, topic.id)
            }
            LibraryWriteResult.Queued(distinct.first())
        }
    }

    /**
     * Deletes a topic. A tombstone stays until the server confirms it, because
     * a create may be in flight or its answer may have been lost. Linked notes
     * lose their `[[Name]]` references into plain words.
     */
    suspend fun delete(id: String): Boolean =
        db.writeTransaction {
            val existing = db.topicDao().get(id) ?: return@writeTransaction false
            if (existing.deletedAtMillis != null) return@writeTransaction true
            val now = db.effectiveNowMillis(clock)
            rewriteNotes(id, now) { content -> TopicReferences.remove(content, existing.name) }
            db.annotationDao().clearTopicLinks(id)
            db.searchDao().deleteTopicFts(id)
            val tombstone = existing.copy(deletedAtMillis = now, updatedAtMillis = now)
            db.topicDao().upsert(tombstone)
            val writeRoutes = features.supports(ServerFeatures.TOPICS_WRITE)
            if (writeRoutes && existing.serverUpdatedAtMillis != null) {
                dropTopicOutbox(id, OutboxKinds.TOPIC_DESCRIPTION)
                dropTopicOutbox(id, OutboxKinds.TOPIC_KIND)
                dropTopicOutbox(id, OutboxKinds.TOPIC_MERGE)
                dropTopicOutbox(id, OutboxKinds.TOPIC)
                db.outboxDao().enqueue(OutboxKinds.TOPIC_DELETE, id, now)
                db.writeFailureDao().clear(OutboxKinds.TOPIC, id)
            } else {
                // An unconfirmed local topic (or an older server) keeps the
                // tombstone upsert through /topics/sync.
                dropTopicOutbox(id, OutboxKinds.TOPIC_RENAME)
                dropTopicOutbox(id, OutboxKinds.TOPIC_DESCRIPTION)
                dropTopicOutbox(id, OutboxKinds.TOPIC_KIND)
                dropTopicOutbox(id, OutboxKinds.TOPIC_MERGE)
                dropTopicOutbox(id, OutboxKinds.TOPIC_DELETE)
                db.outboxDao().enqueue(OutboxKinds.TOPIC, id, now)
            }
            true
        }

    /** Creates a topic kind locally with a client-made id and queues it. */
    suspend fun createKind(
        name: String,
        colorKey: String,
    ): LibraryWriteResult {
        if (!features.supports(ServerFeatures.TOPIC_KINDS_WRITE)) {
            return LibraryWriteResult.Unsupported(ServerFeatures.TOPIC_KINDS_WRITE)
        }
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return LibraryWriteResult.Invalid("Topic kind name cannot be empty.")
        if (trimmed.length > MAX_KIND_NAME_LENGTH) {
            return LibraryWriteResult.Invalid("Topic kind name is at most $MAX_KIND_NAME_LENGTH characters.")
        }
        val color = colorKey.trim()
        if (color !in TOPIC_KIND_COLOR_KEYS) {
            return LibraryWriteResult.Invalid("ColorKey must be one of kind-1 through kind-12.")
        }
        return db.writeTransaction {
            val kinds = db.topicKindDao().getAll()
            if (kinds.size >= MAX_KINDS) {
                return@writeTransaction LibraryWriteResult.Invalid("At most $MAX_KINDS topic kinds are allowed.")
            }
            if (kinds.any { it.normalizedName == normalizeTopicName(trimmed) }) {
                return@writeTransaction LibraryWriteResult.Invalid("A topic kind with this name already exists.")
            }
            if (kinds.any { it.colorKey == color }) {
                return@writeTransaction LibraryWriteResult.Invalid("This color is already used by another topic kind.")
            }
            val now = db.effectiveNowMillis(clock)
            val id = UuidV7.newId(now, random)
            val kind =
                TopicKindEntity(
                    id = id,
                    name = trimmed,
                    normalizedName = normalizeTopicName(trimmed),
                    colorKey = color,
                    sortOrder = (kinds.maxOfOrNull { it.sortOrder } ?: 0) + 1,
                )
            db.topicKindDao().upsert(kind)
            db.outboxDao().enqueue(OutboxKinds.TOPIC_KIND_CREATE, id, now)
            db.writeFailureDao().clear(OutboxKinds.TOPIC_KIND_WRITE, id)
            LibraryWriteResult.Queued(id)
        }
    }

    /**
     * Updates a topic kind's name and/or colour. When the colour is already
     * used and [swapColor] is true, the two kinds exchange colours locally.
     */
    suspend fun updateKind(
        id: String,
        name: String? = null,
        colorKey: String? = null,
        swapColor: Boolean = false,
    ): LibraryWriteResult {
        if (!features.supports(ServerFeatures.TOPIC_KINDS_WRITE)) {
            return LibraryWriteResult.Unsupported(ServerFeatures.TOPIC_KINDS_WRITE)
        }
        val trimmedName = name?.trim()
        if (name != null) {
            if (trimmedName.isNullOrEmpty()) return LibraryWriteResult.Invalid("Topic kind name cannot be empty.")
            if (trimmedName.length > MAX_KIND_NAME_LENGTH) {
                return LibraryWriteResult.Invalid("Topic kind name is at most $MAX_KIND_NAME_LENGTH characters.")
            }
        }
        val trimmedColor = colorKey?.trim()
        if (colorKey != null && trimmedColor !in TOPIC_KIND_COLOR_KEYS) {
            return LibraryWriteResult.Invalid("ColorKey must be one of kind-1 through kind-12.")
        }
        if (name == null && colorKey == null) return LibraryWriteResult.Invalid("Nothing to change")
        return db.writeTransaction {
            val existing =
                db.topicKindDao().get(id)
                    ?: return@writeTransaction LibraryWriteResult.Invalid("Unknown topic kind")
            val kinds = db.topicKindDao().getAll()
            val nextName = trimmedName ?: existing.name
            val nextNormalized = normalizeTopicName(nextName)
            if (trimmedName != null && kinds.any { it.id != id && it.normalizedName == nextNormalized }) {
                return@writeTransaction LibraryWriteResult.Invalid("A topic kind with this name already exists.")
            }
            val now = db.effectiveNowMillis(clock)
            val existingHasCreate = db.outboxDao().get(OutboxKinds.TOPIC_KIND_CREATE, id) != null
            var modifiedOther = false
            var otherId: String? = null
            if (trimmedColor != null && trimmedColor != existing.colorKey) {
                val other = kinds.firstOrNull { it.id != id && it.colorKey == trimmedColor }
                if (other != null) {
                    if (!swapColor) {
                        return@writeTransaction LibraryWriteResult.Invalid(
                            "This color is already used by another topic kind.",
                        )
                    }
                    val swapped = other.copy(colorKey = existing.colorKey)
                    db.topicKindDao().upsert(swapped)
                    modifiedOther = true
                    otherId = other.id
                    val otherHasCreate = db.outboxDao().get(OutboxKinds.TOPIC_KIND_CREATE, other.id) != null
                    if (!otherHasCreate && existingHasCreate) {
                        // The new kind wants a colour an existing kind holds;
                        // free it first by updating the existing kind.
                        val otherPending =
                            decodeKindUpdatePayload(
                                db.outboxDao().get(OutboxKinds.TOPIC_KIND_UPDATE, other.id)?.payload,
                            )
                        db.outboxDao().enqueue(
                            OutboxKinds.TOPIC_KIND_UPDATE,
                            other.id,
                            now,
                            encodeKindUpdatePayload(TopicKindUpdatePayload(swapColor = otherPending?.swapColor == true)),
                        )
                    }
                }
            }
            val updated =
                existing.copy(
                    name = nextName,
                    normalizedName = nextNormalized,
                    colorKey = trimmedColor ?: existing.colorKey,
                )
            db.topicKindDao().upsert(updated)
            if (!existingHasCreate) {
                val pendingUpdate =
                    decodeKindUpdatePayload(
                        db.outboxDao().get(OutboxKinds.TOPIC_KIND_UPDATE, id)?.payload,
                    )
                val needsSwap = modifiedOther && otherId != null && db.outboxDao().get(OutboxKinds.TOPIC_KIND_CREATE, otherId) == null
                db.outboxDao().enqueue(
                    OutboxKinds.TOPIC_KIND_UPDATE,
                    id,
                    now,
                    encodeKindUpdatePayload(
                        TopicKindUpdatePayload(swapColor = swapColor && (needsSwap || pendingUpdate?.swapColor == true)),
                    ),
                )
            }
            db.writeFailureDao().clear(OutboxKinds.TOPIC_KIND_WRITE, id)
            if (otherId != null) db.writeFailureDao().clear(OutboxKinds.TOPIC_KIND_WRITE, otherId)
            LibraryWriteResult.Queued(id)
        }
    }

    /** Replaces the topic kind order; [ids] must list every kind exactly once. */
    suspend fun reorderKinds(ids: List<String>): LibraryWriteResult {
        if (!features.supports(ServerFeatures.TOPIC_KINDS_WRITE)) {
            return LibraryWriteResult.Unsupported(ServerFeatures.TOPIC_KINDS_WRITE)
        }
        return db.writeTransaction {
            val kinds = db.topicKindDao().getAll()
            val unique = ids.distinct()
            if (unique.size != ids.size || unique.size != kinds.size || kinds.any { it.id !in unique }) {
                return@writeTransaction LibraryWriteResult.Invalid("The order must list every topic kind exactly once.")
            }
            val now = db.effectiveNowMillis(clock)
            val byId = kinds.associateBy { it.id }
            val updated =
                unique.mapIndexedNotNull { index, id ->
                    val kind = byId.getValue(id)
                    val reordered = kind.copy(sortOrder = index + 1)
                    if (reordered != kind) reordered else null
                }
            if (updated.isNotEmpty()) db.topicKindDao().upsertAll(updated)
            db.outboxDao().enqueue(OutboxKinds.TOPIC_KIND_ORDER, TOPIC_KIND_ORDER_ENTITY_ID, now)
            db.writeFailureDao().clear(OutboxKinds.TOPIC_KIND_WRITE, TOPIC_KIND_ORDER_ENTITY_ID)
            LibraryWriteResult.Queued()
        }
    }

    /** Deletes a topic kind and clears its id from every topic that used it. */
    suspend fun deleteKind(id: String): LibraryWriteResult {
        if (!features.supports(ServerFeatures.TOPIC_KINDS_WRITE)) {
            return LibraryWriteResult.Unsupported(ServerFeatures.TOPIC_KINDS_WRITE)
        }
        return db.writeTransaction {
            val existing =
                db.topicKindDao().get(id)
                    ?: return@writeTransaction LibraryWriteResult.Invalid("Unknown topic kind")
            val now = db.effectiveNowMillis(clock)
            db.topicKindDao().delete(id)
            val topics = db.topicDao().getAll()
            for (topic in topics) {
                if (topic.kindId == id) {
                    db.topicDao().upsert(topic.copy(kindId = null, kindSource = null))
                }
            }
            // A queued assignment to a deleted kind can never succeed; kinds
            // already assigned on the server are cleared by the kind delete.
            for (row in db.outboxDao().forKind(OutboxKinds.TOPIC_KIND)) {
                val payload = decodeTopicKindPayload(row.payload) ?: continue
                if (payload.kindId == id) {
                    db.outboxDao().delete(OutboxKinds.TOPIC_KIND, row.entityId)
                    db.writeFailureDao().clear(OutboxKinds.TOPIC, row.entityId)
                }
            }
            db.outboxDao().delete(OutboxKinds.TOPIC_KIND_CREATE, id)
            db.outboxDao().delete(OutboxKinds.TOPIC_KIND_UPDATE, id)
            db.outboxDao().enqueue(OutboxKinds.TOPIC_KIND_DELETE, id, now)
            db.writeFailureDao().clear(OutboxKinds.TOPIC_KIND_WRITE, id)
            LibraryWriteResult.Queued(id)
        }
    }

    /**
     * Merges [source] into [target] in the current transaction: rewrites local
     * note text, moves links, keeps the target's words then the source's, and
     * fills the target's missing kind. A confirmed source queues the merge
     * route; a source that exists only on this phone is cleaned up with a
     * delete so a lost create cannot leave an orphan.
     */
    private suspend fun mergeLocal(
        source: TopicEntity,
        target: TopicEntity,
        now: Long,
    ) {
        rewriteNotes(source.id, now) { content -> TopicReferences.rename(content, source.name, target.name) }
        db.annotationDao().copyTopicLinks(source.id, target.id)
        db.annotationDao().clearTopicLinks(source.id)

        val mergedDescription = mergeDescriptions(target.description, source.description)
        val fillKind = target.kindId == null && source.kindId != null
        val mergedKindId = if (fillKind) source.kindId else target.kindId
        val mergedKindSource = if (fillKind) source.kindSource else target.kindSource
        val updatedTarget =
            target.copy(
                description = mergedDescription,
                kindId = mergedKindId,
                kindSource = mergedKindSource,
                updatedAtMillis = now,
            )
        db.topicDao().replaceTopicIndex(updatedTarget, db.searchDao())

        val sourceConfirmed = source.serverUpdatedAtMillis != null
        val sourceDescPending = db.outboxDao().get(OutboxKinds.TOPIC_DESCRIPTION, source.id) != null
        val targetDescPending = db.outboxDao().get(OutboxKinds.TOPIC_DESCRIPTION, target.id) != null
        if (sourceDescPending || targetDescPending || (!sourceConfirmed && mergedDescription != target.description)) {
            db.outboxDao().delete(OutboxKinds.TOPIC_DESCRIPTION, source.id)
            db.outboxDao().enqueue(
                OutboxKinds.TOPIC_DESCRIPTION,
                target.id,
                now,
                encodeDescriptionPayload(TopicDescriptionPayload(mergedDescription)),
            )
        }
        val sourceKindPending = db.outboxDao().get(OutboxKinds.TOPIC_KIND, source.id) != null
        val targetKindPending = db.outboxDao().get(OutboxKinds.TOPIC_KIND, target.id) != null
        if (sourceKindPending) {
            db.outboxDao().delete(OutboxKinds.TOPIC_KIND, source.id)
        }
        if (sourceKindPending && fillKind) {
            db.outboxDao().enqueue(
                OutboxKinds.TOPIC_KIND,
                target.id,
                now,
                encodeTopicKindPayload(TopicKindPayload(mergedKindId)),
            )
        } else if (fillKind && (targetKindPending || !sourceConfirmed)) {
            db.outboxDao().enqueue(
                OutboxKinds.TOPIC_KIND,
                target.id,
                now,
                encodeTopicKindPayload(TopicKindPayload(mergedKindId)),
            )
        }
        val hadPendingRename = db.outboxDao().get(OutboxKinds.TOPIC_RENAME, source.id) != null
        db.outboxDao().delete(OutboxKinds.TOPIC_RENAME, source.id)
        if (sourceDescPending) db.writeFailureDao().clear(OutboxKinds.TOPIC, source.id)

        if (sourceConfirmed) {
            db.outboxDao().delete(OutboxKinds.TOPIC, source.id)
            // A pending rename still runs before the merge so the server's
            // note text follows the same old -> middle -> target rewrite.
            if (hadPendingRename && source.name != target.name) {
                db.outboxDao().enqueue(
                    OutboxKinds.TOPIC_RENAME,
                    source.id,
                    now,
                    encodeRenamePayload(TopicRenamePayload(source.name)),
                )
            }
            db.outboxDao().enqueue(
                OutboxKinds.TOPIC_MERGE,
                source.id,
                now,
                encodeMergePayload(TopicMergePayload(target.id)),
            )
            db.topicDao().upsert(source.copy(deletedAtMillis = now, updatedAtMillis = now))
            db.searchDao().deleteTopicFts(source.id)
        } else {
            val hadCreate = db.outboxDao().get(OutboxKinds.TOPIC, source.id) != null
            db.outboxDao().delete(OutboxKinds.TOPIC, source.id)
            db.outboxDao().delete(OutboxKinds.TOPIC_MERGE, source.id)
            db.topicDao().deleteById(source.id)
            db.searchDao().deleteTopicFts(source.id)
            if (hadCreate) {
                db.topicDao().upsert(source.copy(deletedAtMillis = now, updatedAtMillis = now))
                db.outboxDao().enqueue(OutboxKinds.TOPIC_DELETE, source.id, now)
            }
        }
        db.writeFailureDao().clear(OutboxKinds.TOPIC, target.id)
    }

    /** Rewrites the content of live notes linked to [topicId] without queueing note edits. */
    private suspend fun rewriteNotes(
        topicId: String,
        now: Long,
        transform: (String) -> String,
    ) {
        val notes = db.annotationDao().getLinkedToTopic(topicId)
        for (note in notes) {
            if (note.deletedAtMillis != null) continue
            val updatedContent = transform(note.content)
            if (updatedContent == note.content) continue
            val updated: AnnotationEntity = note.copy(content = updatedContent, updatedAtMillis = now)
            val topics = db.annotationDao().topicsOf(note.id).map { it.topicId }
            db.annotationDao().replaceAnnotationIndex(updated, topics, db.searchDao())
        }
    }

    private suspend fun dropTopicOutbox(
        topicId: String,
        kind: String,
    ) {
        db.outboxDao().delete(kind, topicId)
    }

    companion object {
        const val MAX_DESCRIPTION_LENGTH: Int = 4000
        const val MAX_KIND_NAME_LENGTH: Int = 100
        const val MAX_KINDS: Int = 12
        const val TOPIC_KIND_SOURCE_READER: String = "reader"
    }
}

/** Keeps the survivor's words then the merged topic's after a blank line, cut at the limit. */
internal fun mergeDescriptions(
    target: String?,
    source: String?,
): String? {
    val kept = target?.trim()?.takeIf { it.isNotEmpty() }
    val added = source?.trim()?.takeIf { it.isNotEmpty() }
    val merged =
        when {
            kept == null -> added
            added == null -> kept
            else -> "$kept\n\n$added"
        } ?: return null
    if (merged.length <= TopicRepository.MAX_DESCRIPTION_LENGTH) return merged
    var length = TopicRepository.MAX_DESCRIPTION_LENGTH
    if (merged[length - 1].isHighSurrogate()) length--
    return merged.substring(0, length).trimEnd()
}
