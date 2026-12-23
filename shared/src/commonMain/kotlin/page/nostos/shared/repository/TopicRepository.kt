package page.nostos.shared.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import page.nostos.shared.store.NostosDatabase
import page.nostos.shared.store.OutboxKinds
import page.nostos.shared.store.TopicEntity
import page.nostos.shared.store.effectiveNowMillis
import page.nostos.shared.store.enqueue
import page.nostos.shared.store.isValidTopicName
import page.nostos.shared.store.normalizeTopicName
import page.nostos.shared.store.replaceTopicIndex
import page.nostos.shared.store.toTopic
import page.nostos.shared.store.toTopicKind
import page.nostos.shared.store.writeTransaction
import page.nostos.shared.util.LocalClock
import page.nostos.shared.util.UuidV7
import kotlin.random.Random

/**
 * Reads and edits topics. Names fold the way the server folds them (NFC,
 * trim, upper case), so `[[gulligt]]` and `[[Gulligt]]` are one topic.
 */
class TopicRepository(
    private val db: NostosDatabase,
    private val clock: LocalClock = LocalClock.System,
    private val random: Random = Random.Default,
) {
    /** All live topics, ordered by name. */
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

    /**
     * Saves a topic. With a null id, an existing topic with the same folded
     * name is reused instead of making a duplicate. With an id, the name can
     * not change: the server never applies a topic rename (it matches topics
     * by folded name and keeps the stored name), so a rename here would only
     * diverge from every other device. Description and kind still update.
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
                return@writeTransaction id
            }

            val existing = db.topicDao().get(draft.id)
            require(existing != null) { "Unknown topic: ${draft.id}" }
            require(existing.deletedAtMillis == null) { "Topic was deleted: ${draft.id}" }
            require(normalizeTopicName(existing.name) == normalized) {
                "Topic rename is not supported: the server never applies topic renames"
            }
            val clash = db.topicDao().getByNormalizedName(normalized)
            require(clash == null || clash.id == existing.id) { "Topic name already exists" }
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
     * Deletes a topic. A tombstone is always kept and queued for sync until
     * the server confirms it (the server accepts a delete for an unknown id),
     * because a create may be in flight or its answer may have been lost.
     */
    suspend fun delete(id: String): Boolean =
        db.writeTransaction {
            val existing = db.topicDao().get(id) ?: return@writeTransaction false
            if (existing.deletedAtMillis != null) return@writeTransaction true
            val now = db.effectiveNowMillis(clock)
            db.annotationDao().clearTopicLinks(id)
            db.searchDao().deleteTopicFts(id)
            db.topicDao().upsert(existing.copy(deletedAtMillis = now, updatedAtMillis = now))
            db.outboxDao().enqueue(OutboxKinds.TOPIC, id, now)
            true
        }
}
