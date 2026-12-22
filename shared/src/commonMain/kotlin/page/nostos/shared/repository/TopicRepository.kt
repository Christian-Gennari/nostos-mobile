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

    /** One live topic, or null. */
    suspend fun get(id: String): Topic? =
        db
            .topicDao()
            .get(id)
            ?.takeIf { it.deletedAtMillis == null }
            ?.toTopic()

    /**
     * Saves a topic. With a null id, an existing topic with the same folded
     * name is reused instead of making a duplicate.
     *
     * @throws IllegalArgumentException for an invalid name, unknown id or name clash.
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
            val clash = db.topicDao().getByNormalizedName(normalized)
            require(clash == null || clash.id == existing.id) { "Topic name already exists" }
            val updated =
                existing.copy(
                    name = trimmed,
                    normalizedName = normalized,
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
     * Deletes a topic. A synced topic keeps a tombstone row until the server
     * confirms the deletion; a topic never sent is removed at once.
     */
    suspend fun delete(id: String): Boolean =
        db.writeTransaction {
            val existing = db.topicDao().get(id) ?: return@writeTransaction false
            if (existing.deletedAtMillis != null) return@writeTransaction true
            val now = db.effectiveNowMillis(clock)
            db.annotationDao().clearTopicLinks(id)
            db.searchDao().deleteTopicFts(id)
            if (existing.serverUpdatedAtMillis == null) {
                db.topicDao().deleteById(id)
                db.outboxDao().delete(OutboxKinds.TOPIC, id)
            } else {
                db.topicDao().upsert(existing.copy(deletedAtMillis = now, updatedAtMillis = now))
                db.outboxDao().enqueue(OutboxKinds.TOPIC, id, now)
            }
            true
        }
}
