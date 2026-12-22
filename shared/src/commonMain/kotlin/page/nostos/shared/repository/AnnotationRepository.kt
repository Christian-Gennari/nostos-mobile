package page.nostos.shared.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import page.nostos.shared.store.AnnotationEntity
import page.nostos.shared.store.NostosDatabase
import page.nostos.shared.store.OutboxKinds
import page.nostos.shared.store.PlacedStates
import page.nostos.shared.store.effectiveNowMillis
import page.nostos.shared.store.enqueue
import page.nostos.shared.store.replaceAnnotationIndex
import page.nostos.shared.store.toAnnotation
import page.nostos.shared.store.wirePlacedStateFor
import page.nostos.shared.store.writeTransaction
import page.nostos.shared.util.LocalClock
import page.nostos.shared.util.UuidV7
import kotlin.random.Random

/**
 * Reads and edits highlights, notes and passages. Every edit writes the row
 * and its outbox entry in one transaction, so a kill loses nothing and a
 * repeated edit collapses to the newest state.
 */
class AnnotationRepository(
    private val db: NostosDatabase,
    private val clock: LocalClock = LocalClock.System,
    private val random: Random = Random.Default,
) {
    /** Recent annotations across books, newest edit first. */
    fun observeRecent(
        limit: Int = 100,
        offset: Int = 0,
    ): Flow<List<Annotation>> =
        db
            .annotationDao()
            .observeRecent(limit.coerceIn(1, 500), offset.coerceAtLeast(0))
            .map { rows -> rows.map { it.toAnnotation() } }

    /** Annotations of one book, creation order. */
    fun observeForBook(
        bookId: String,
        limit: Int = 500,
        offset: Int = 0,
    ): Flow<List<Annotation>> =
        db
            .annotationDao()
            .observeForBook(bookId, limit.coerceIn(1, 500), offset.coerceAtLeast(0))
            .map { rows -> rows.map { it.toAnnotation() } }

    /** Annotations linked to one topic, creation order. */
    fun observeForTopic(
        topicId: String,
        limit: Int = 500,
        offset: Int = 0,
    ): Flow<List<Annotation>> =
        db
            .annotationDao()
            .observeForTopic(topicId, limit.coerceIn(1, 500), offset.coerceAtLeast(0))
            .map { rows -> rows.map { it.toAnnotation() } }

    /** One annotation, or null when it does not exist or was deleted locally. */
    suspend fun get(id: String): Annotation? =
        db
            .annotationDao()
            .getWithTopics(id)
            ?.takeIf { it.annotation.deletedAtMillis == null }
            ?.toAnnotation()

    /**
     * Saves a new or edited annotation, creates its UUIDv7 when [AnnotationDraft.id]
     * is null, and queues it for sync in the same transaction.
     *
     * @throws IllegalArgumentException when the id is unknown or deleted.
     */
    suspend fun save(draft: AnnotationDraft): String =
        db.writeTransaction {
            val now = db.effectiveNowMillis(clock)
            val id = draft.id ?: UuidV7.newId(now, random)
            val existing = db.annotationDao().get(id)
            if (draft.id != null) {
                require(existing != null) { "Unknown annotation: $id" }
                require(existing.deletedAtMillis == null) { "Annotation was deleted: $id" }
            }
            val anchorKind =
                draft.sourceAnchorKind
                    .trim()
                    .lowercase()
                    .ifEmpty { "unknown" }
            val entity =
                AnnotationEntity(
                    id = id,
                    bookId = existing?.bookId ?: draft.bookId,
                    kind = draft.kind.wire,
                    selectedText = draft.selectedText,
                    content = draft.content,
                    highlightColour = draft.highlightColour,
                    cfiRange = draft.cfiRange,
                    sourceAnchorKind = anchorKind,
                    sourceAnchorValue = draft.sourceAnchorValue,
                    contextBefore = draft.contextBefore,
                    contextAfter = draft.contextAfter,
                    passageTitle = draft.passageTitle,
                    passageEnd = draft.passageEnd,
                    placedState =
                        wirePlacedStateFor(
                            draft.cfiRange,
                            anchorKind,
                            draft.sourceAnchorValue,
                            draft.selectedText,
                        ),
                    createdAtMillis = existing?.createdAtMillis ?: now,
                    updatedAtMillis = now,
                    deletedAtMillis = null,
                    serverUpdatedAtMillis = existing?.serverUpdatedAtMillis,
                )
            db.annotationDao().replaceAnnotationIndex(entity, draft.topicIds, db.searchDao())
            db.outboxDao().enqueue(OutboxKinds.ANNOTATION, id, now)
            id
        }

    /**
     * Deletes an annotation. One that never reached the server is removed at
     * once; a synced one keeps a tombstone row until the server confirms it.
     */
    suspend fun delete(id: String): Boolean =
        db.writeTransaction {
            val existing = db.annotationDao().get(id) ?: return@writeTransaction false
            if (existing.deletedAtMillis != null) return@writeTransaction true
            val now = db.effectiveNowMillis(clock)
            if (existing.serverUpdatedAtMillis == null) {
                db.annotationDao().deleteById(id)
                db.annotationDao().clearTopics(id)
                db.searchDao().deleteAnnotationFts(id)
                db.outboxDao().delete(OutboxKinds.ANNOTATION, id)
            } else {
                val tombstone =
                    existing.copy(
                        deletedAtMillis = now,
                        updatedAtMillis = now,
                    )
                db.annotationDao().upsert(tombstone)
                db.annotationDao().clearTopics(id)
                db.searchDao().deleteAnnotationFts(id)
                db.outboxDao().enqueue(OutboxKinds.ANNOTATION, id, now)
            }
            true
        }

    /** Marks whether the reader could place the annotation in the book. Local only. */
    suspend fun setPlacedState(
        id: String,
        state: PlacedState,
    ): Boolean =
        db.writeTransaction {
            val existing = db.annotationDao().get(id) ?: return@writeTransaction false
            val wire =
                when (state) {
                    PlacedState.Placed -> PlacedStates.PLACED
                    PlacedState.NotPlaced -> PlacedStates.NOT_PLACED
                    PlacedState.Unknown -> PlacedStates.UNKNOWN
                }
            db.annotationDao().upsert(existing.copy(placedState = wire))
            true
        }
}
