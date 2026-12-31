package page.nostos.shared.repository

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import page.nostos.shared.store.AnnotationEntity
import page.nostos.shared.store.AnnotationTopicEntity
import page.nostos.shared.store.AnnotationWithTopics
import page.nostos.shared.store.NostosDatabase
import page.nostos.shared.store.OutboxKinds
import page.nostos.shared.store.PlacedStates
import page.nostos.shared.store.effectiveNowMillis
import page.nostos.shared.store.enqueue
import page.nostos.shared.store.replaceAnnotationIndex
import page.nostos.shared.store.toAnnotation
import page.nostos.shared.store.topicMentionNames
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
    /**
     * How long a local delete waits before it is pushed, so an undo can bring
     * the note back before the server sees the tombstone. The Notes screen
     * offers Undo for less than this window.
     */
    companion object {
        const val UNDO_WINDOW_MILLIS = 10_000L

        /** How many related notes or same-book peers an open note shows. */
        const val RELATED_LIMIT = 4
    }

    /** Recent annotations across books, newest edit first. */
    fun observeRecent(
        limit: Int = 100,
        offset: Int = 0,
    ): Flow<List<Annotation>> =
        db
            .annotationDao()
            .observeRecent(limit.coerceIn(1, 500), offset.coerceAtLeast(0))
            .map { rows -> rows.map { it.toAnnotation() } }

    /** Annotations created before [beforeMillis], newest first; for the home highlight. */
    fun observeCreatedBefore(
        beforeMillis: Long,
        limit: Int = 50,
    ): Flow<List<Annotation>> =
        db
            .annotationDao()
            .observeCreatedBefore(beforeMillis, limit.coerceIn(1, 200))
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

    /** Annotations of a book and every other edition of its work, creation order. */
    fun observeForWorkOf(bookId: String): Flow<List<Annotation>> =
        db
            .annotationDao()
            .observeForWorkOf(bookId)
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
            val rawAnchorKind =
                draft.sourceAnchorKind
                    .trim()
                    .lowercase()
                    .ifEmpty { "unknown" }
            val audioAnchor = AudioAnchorKind.isAudio(rawAnchorKind)
            val hasClipEnd = draft.clipEndSeconds != null || !draft.passageEnd.isNullOrBlank()
            val clipStart =
                draft.clipStartSeconds ?: if (audioAnchor && hasClipEnd) parseAudioSeconds(draft.sourceAnchorValue) else null
            val clipEnd =
                draft.clipEndSeconds ?: if (audioAnchor && hasClipEnd) parseAudioSeconds(draft.passageEnd) else null
            require(clipStart == null || (clipStart.isFinite() && clipStart >= 0.0)) {
                "Clip start must be a non-negative number"
            }
            require(clipEnd == null || (clipEnd.isFinite() && clipEnd >= 0.0)) {
                "Clip end must be a non-negative number"
            }
            if (clipStart != null && clipEnd != null) {
                require(clipEnd > clipStart) { "Clip end must be after the start" }
            }
            val anchorKind =
                if (audioAnchor && clipStart != null && clipEnd != null) {
                    AudioAnchorKind.CLIP
                } else {
                    rawAnchorKind
                }
            val startValue = draft.sourceAnchorValue ?: clipStart?.let { formatAudioSeconds(it) }
            val endValue = draft.passageEnd ?: clipEnd?.let { formatAudioSeconds(it) }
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
                    sourceAnchorValue = startValue,
                    contextBefore = draft.contextBefore,
                    contextAfter = draft.contextAfter,
                    passageTitle = draft.passageTitle,
                    passageEnd = endValue,
                    clipStartSeconds = clipStart,
                    clipEndSeconds = clipEnd,
                    placedState =
                        wirePlacedStateFor(
                            draft.cfiRange,
                            anchorKind,
                            startValue,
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
     * Deletes an annotation. A tombstone is always kept and queued for sync
     * until the server confirms it, because a create may be in flight or its
     * answer may have been lost even when the row was never confirmed.
     */
    suspend fun delete(id: String): Boolean =
        db.writeTransaction {
            val existing = db.annotationDao().get(id) ?: return@writeTransaction false
            if (existing.deletedAtMillis != null) return@writeTransaction true
            val now = db.effectiveNowMillis(clock)
            val tombstone =
                existing.copy(
                    deletedAtMillis = now,
                    updatedAtMillis = now,
                )
            db.annotationDao().upsert(tombstone)
            db.outboxDao().enqueue(OutboxKinds.ANNOTATION, id, now)
            true
        }

    /**
     * How long until the first queued local delete leaves its undo window, or
     * null when no delete waits. Zero means a delete may be sent now. Uses the
     * same adjusted clock that stamped the tombstone.
     */
    suspend fun nextDeferredDeleteDelayMillis(): Long? {
        val now = db.effectiveNowMillis(clock)
        return db
            .outboxDao()
            .forKind(OutboxKinds.ANNOTATION)
            .mapNotNull { entry ->
                val deletedAt = db.annotationDao().get(entry.entityId)?.deletedAtMillis ?: return@mapNotNull null
                (deletedAt + UNDO_WINDOW_MILLIS - now).coerceAtLeast(0L)
            }.minOrNull()
    }

    /**
     * Replaces the note text, explicit topic links and highlight colour of a
     * live annotation in one transaction, keeping the quote and anchor.
     * `[[Topic]]` mentions of known topics in [content] are linked too.
     * Returns false when the annotation is gone or deleted.
     */
    suspend fun updateNote(
        id: String,
        content: String,
        topicIds: List<String>,
        highlightColour: String?,
    ): Boolean =
        db.writeTransaction {
            val existing = db.annotationDao().get(id) ?: return@writeTransaction false
            if (existing.deletedAtMillis != null) return@writeTransaction false
            val currentLinks =
                db
                    .annotationDao()
                    .topicsOf(id)
                    .map { it.topicId }
                    .sorted()
            val explicit = topicIds.distinct()
            val explicitLive =
                if (explicit.isEmpty()) {
                    emptyList()
                } else {
                    db
                        .topicDao()
                        .getByIds(explicit)
                        .filter { it.deletedAtMillis == null }
                        .map { it.id }
                }
            val mentionNames = topicMentionNames(content)
            val mentionIds =
                if (mentionNames.isEmpty()) {
                    emptyList()
                } else {
                    db
                        .topicDao()
                        .getAllLive()
                        .filter { it.normalizedName in mentionNames }
                        .map { it.id }
                }
            val linked = (explicitLive + mentionIds).distinct()
            val normalizedColour = highlightColour?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
            val updated =
                existing.copy(
                    content = content,
                    highlightColour = normalizedColour,
                    updatedAtMillis =
                        if (existing.content == content && existing.highlightColour == normalizedColour &&
                            currentLinks == linked.sorted()
                        ) {
                            existing.updatedAtMillis
                        } else {
                            db.effectiveNowMillis(clock)
                        },
                )
            if (existing == updated && currentLinks == linked.sorted()) return@writeTransaction true
            db.annotationDao().replaceAnnotationIndex(updated, linked, db.searchDao())
            db.outboxDao().enqueue(OutboxKinds.ANNOTATION, id, updated.updatedAtMillis)
            true
        }

    /**
     * Replaces the note text of a live annotation, keeping the quote, anchor,
     * colour and topics, and queues it for sync in the same transaction.
     * Returns false when the annotation is gone or deleted.
     */
    suspend fun updateContent(
        id: String,
        content: String,
    ): Boolean =
        db.writeTransaction {
            val existing = db.annotationDao().get(id) ?: return@writeTransaction false
            if (existing.deletedAtMillis != null) return@writeTransaction false
            if (existing.content == content) return@writeTransaction true
            val now = db.effectiveNowMillis(clock)
            val updated = existing.copy(content = content, updatedAtMillis = now)
            val oldMentions = topicMentionNames(existing.content)
            val newMentions = topicMentionNames(content)
            val currentLinks = db.annotationDao().topicsOf(id).map { it.topicId }
            val linkedTopics =
                if (currentLinks.isEmpty()) {
                    emptyMap()
                } else {
                    db.topicDao().getByIds(currentLinks).associateBy { it.id }
                }
            val keptLinks =
                currentLinks
                    .filter { topicId ->
                        val normalized = linkedTopics[topicId]?.normalizedName
                        // Drop a topic that left the text; keep links that never
                        // came from the text at all.
                        if (normalized == null || normalized !in oldMentions) {
                            true
                        } else {
                            normalized in newMentions
                        }
                    }.toMutableList()
            // A mention of a topic this phone knows is linked at once. Unknown
            // names wait for the server to create and link the topic.
            for (name in newMentions) {
                if (keptLinks.any { topicId -> linkedTopics[topicId]?.normalizedName == name }) continue
                val known = db.topicDao().getByNormalizedName(name) ?: continue
                if (known.id !in keptLinks) keptLinks += known.id
            }
            db.annotationDao().replaceAnnotationIndex(
                updated,
                keptLinks,
                db.searchDao(),
            )
            db.outboxDao().enqueue(OutboxKinds.ANNOTATION, id, now)
            true
        }

    /**
     * Edits an audio clip's bounds and, when given, its note text and topic
     * links, keeping the rest of the annotation. Queues the edit for sync.
     * Returns false when the annotation is gone, deleted or not an audio clip.
     */
    suspend fun updateClip(
        id: String,
        clipStartSeconds: Double,
        clipEndSeconds: Double,
        content: String? = null,
        topicIds: List<String>? = null,
    ): Boolean =
        db.writeTransaction {
            val existing = db.annotationDao().get(id) ?: return@writeTransaction false
            if (existing.deletedAtMillis != null) return@writeTransaction false
            if (!AudioAnchorKind.isAudio(existing.sourceAnchorKind) && existing.clipStartSeconds == null) {
                return@writeTransaction false
            }
            if (!clipStartSeconds.isFinite() || clipStartSeconds < 0.0) return@writeTransaction false
            if (!clipEndSeconds.isFinite() || clipEndSeconds <= clipStartSeconds) return@writeTransaction false
            val now = db.effectiveNowMillis(clock)
            val newContent = content ?: existing.content
            val startValue = formatAudioSeconds(clipStartSeconds)
            val endValue = formatAudioSeconds(clipEndSeconds)
            val updated =
                existing.copy(
                    kind = AnnotationKind.Passage.wire,
                    content = newContent,
                    sourceAnchorKind = AudioAnchorKind.CLIP,
                    sourceAnchorValue = startValue,
                    passageEnd = endValue,
                    clipStartSeconds = clipStartSeconds,
                    clipEndSeconds = clipEndSeconds,
                    placedState =
                        wirePlacedStateFor(
                            existing.cfiRange,
                            AudioAnchorKind.CLIP,
                            startValue,
                            existing.selectedText,
                        ),
                    updatedAtMillis = now,
                    serverUpdatedAtMillis = existing.serverUpdatedAtMillis,
                )
            val links = topicIds ?: db.annotationDao().topicsOf(id).map { it.topicId }
            db.annotationDao().replaceAnnotationIndex(updated, links, db.searchDao())
            db.outboxDao().enqueue(OutboxKinds.ANNOTATION, id, now)
            true
        }

    /**
     * Puts the quote of a live annotation right, keeping everything else, and
     * queues it for sync. Returns false when the annotation is gone.
     */
    suspend fun updateQuote(
        id: String,
        quote: String,
    ): Boolean =
        db.writeTransaction {
            val existing = db.annotationDao().get(id) ?: return@writeTransaction false
            if (existing.deletedAtMillis != null) return@writeTransaction false
            if (existing.selectedText == quote) return@writeTransaction true
            val updated = existing.copy(selectedText = quote, updatedAtMillis = db.effectiveNowMillis(clock))
            val links = db.annotationDao().topicsOf(id).map { it.topicId }
            db.annotationDao().replaceAnnotationIndex(updated, links, db.searchDao())
            db.outboxDao().enqueue(OutboxKinds.ANNOTATION, id, updated.updatedAtMillis)
            true
        }

    /** Alias of [updateClip] that changes only the clip bounds. */
    suspend fun updateClipBounds(
        id: String,
        clipStartSeconds: Double,
        clipEndSeconds: Double,
    ): Boolean = updateClip(id, clipStartSeconds, clipEndSeconds)

    /**
     * Undoes a local delete while its tombstone still exists: the note is
     * live again with its topics and search entry, queued for sync.
     * Returns false when the row is already gone (for example after the
     * server confirmed the delete).
     */
    suspend fun restore(id: String): Boolean =
        db.writeTransaction {
            val existing = db.annotationDao().get(id) ?: return@writeTransaction false
            if (existing.deletedAtMillis == null) return@writeTransaction false
            val now = db.effectiveNowMillis(clock)
            val restored =
                existing.copy(
                    deletedAtMillis = null,
                    updatedAtMillis = now,
                )
            db.annotationDao().replaceAnnotationIndex(
                restored,
                db.annotationDao().topicsOf(id).map { it.topicId },
                db.searchDao(),
            )
            db.outboxDao().enqueue(OutboxKinds.ANNOTATION, id, now)
            true
        }

    /**
     * Moves a live note's anchor to a new place, keeping its content, quote
     * (unless [selectedText] replaces it), colour, kind and topic links, and
     * queues the update for sync in the same transaction. Returns false when
     * the annotation is gone, deleted or the audio bounds are invalid.
     */
    suspend fun repin(
        id: String,
        sourceAnchorKind: String,
        sourceAnchorValue: String?,
        cfiRange: String?,
        passageEnd: String?,
        selectedText: String? = null,
        contextBefore: String? = null,
        contextAfter: String? = null,
        passageTitle: String? = null,
    ): Boolean =
        db.writeTransaction {
            val existing = db.annotationDao().get(id) ?: return@writeTransaction false
            if (existing.deletedAtMillis != null) return@writeTransaction false
            val rawAnchorKind =
                sourceAnchorKind
                    .trim()
                    .lowercase()
                    .ifEmpty { "unknown" }
            val audioAnchor = AudioAnchorKind.isAudio(rawAnchorKind)
            val hasClipEnd = !passageEnd.isNullOrBlank()
            val clipStart = if (audioAnchor && hasClipEnd) parseAudioSeconds(sourceAnchorValue) else null
            val clipEnd = if (audioAnchor && hasClipEnd) parseAudioSeconds(passageEnd) else null
            if (clipStart != null && clipEnd != null && clipEnd <= clipStart) return@writeTransaction false
            val anchorKind =
                if (audioAnchor && clipStart != null && clipEnd != null) {
                    AudioAnchorKind.CLIP
                } else {
                    rawAnchorKind
                }
            val startValue = sourceAnchorValue ?: clipStart?.let { formatAudioSeconds(it) }
            val endValue = passageEnd ?: clipEnd?.let { formatAudioSeconds(it) }
            val nextSelectedText = selectedText ?: existing.selectedText
            val now = db.effectiveNowMillis(clock)
            val updated =
                existing.copy(
                    cfiRange = cfiRange,
                    sourceAnchorKind = anchorKind,
                    sourceAnchorValue = startValue,
                    contextBefore = contextBefore ?: existing.contextBefore,
                    contextAfter = contextAfter ?: existing.contextAfter,
                    passageTitle = passageTitle ?: existing.passageTitle,
                    passageEnd = endValue,
                    clipStartSeconds = clipStart,
                    clipEndSeconds = clipEnd,
                    selectedText = nextSelectedText,
                    placedState =
                        wirePlacedStateFor(
                            cfiRange,
                            anchorKind,
                            startValue,
                            nextSelectedText,
                        ),
                    updatedAtMillis = now,
                    serverUpdatedAtMillis = existing.serverUpdatedAtMillis,
                )
            val links = db.annotationDao().topicsOf(id).map { it.topicId }
            db.annotationDao().replaceAnnotationIndex(updated, links, db.searchDao())
            db.outboxDao().enqueue(OutboxKinds.ANNOTATION, id, now)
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

    /**
     * Adds one live topic to every listed live note that does not already have
     * it, keeping text and other topics. All links, rows and outbox entries are
     * written in one transaction. Returns the number of notes changed.
     */
    suspend fun addTopicToNotes(
        noteIds: List<String>,
        topicId: String,
    ): Int =
        db.writeTransaction {
            val topic = db.topicDao().get(topicId)?.takeIf { it.deletedAtMillis == null } ?: return@writeTransaction 0
            val ids = noteIds.distinct()
            if (ids.isEmpty()) return@writeTransaction 0
            val changed =
                ids.mapNotNull { id ->
                    val existing = db.annotationDao().get(id) ?: return@mapNotNull null
                    if (existing.deletedAtMillis != null) return@mapNotNull null
                    if (db.annotationDao().topicsOf(id).any { it.topicId == topic.id }) return@mapNotNull null
                    existing
                }
            if (changed.isEmpty()) return@writeTransaction 0
            val now = db.effectiveNowMillis(clock)
            db.annotationDao().insertTopics(changed.map { AnnotationTopicEntity(it.id, topic.id) })
            db.annotationDao().upsertAll(changed.map { it.copy(updatedAtMillis = now) })
            for (existing in changed) {
                db.outboxDao().enqueue(OutboxKinds.ANNOTATION, existing.id, now)
            }
            changed.size
        }

    /**
     * Deletes every listed live annotation in one transaction, keeping a
     * tombstone and one outbox entry per row. Returns false when none exists.
     */
    suspend fun deleteAll(ids: List<String>): Boolean =
        db.writeTransaction {
            val distinct = ids.distinct()
            if (distinct.isEmpty()) return@writeTransaction false
            val now = db.effectiveNowMillis(clock)
            var found = false
            for (id in distinct) {
                val existing = db.annotationDao().get(id) ?: continue
                found = true
                if (existing.deletedAtMillis != null) continue
                val tombstone = existing.copy(deletedAtMillis = now, updatedAtMillis = now)
                db.annotationDao().upsert(tombstone)
                db.outboxDao().enqueue(OutboxKinds.ANNOTATION, id, now)
            }
            found
        }

    /**
     * Restores every listed tombstoned annotation in one transaction, with its
     * topics and search entry, and queues it for sync. Returns true when all
     * were restored.
     */
    suspend fun restoreAll(ids: List<String>): Boolean =
        db.writeTransaction {
            val distinct = ids.distinct()
            if (distinct.isEmpty()) return@writeTransaction false
            val now = db.effectiveNowMillis(clock)
            var allRestored = true
            for (id in distinct) {
                val existing = db.annotationDao().get(id)
                if (existing == null || existing.deletedAtMillis == null) {
                    allRestored = false
                    continue
                }
                val restored = existing.copy(deletedAtMillis = null, updatedAtMillis = now)
                db.annotationDao().replaceAnnotationIndex(
                    restored,
                    db.annotationDao().topicsOf(id).map { it.topicId },
                    db.searchDao(),
                )
                db.outboxDao().enqueue(OutboxKinds.ANNOTATION, id, now)
            }
            allRestored
        }

    private suspend fun bookTitles(bookIds: List<String>): Map<String, String> {
        if (bookIds.isEmpty()) return emptyMap()
        return db.bookDao().getByIds(bookIds.distinct()).associate { it.id to it.title }
    }

    private fun AnnotationWithTopics.toRelatedNote(
        titles: Map<String, String>,
        sharedTopics: List<String>,
    ): RelatedNote {
        val quote = annotation.selectedText?.trim().orEmpty()
        val isQuote = quote.isNotEmpty()
        val excerpt = if (isQuote) quote else plainNoteText(annotation.content).trim()
        return RelatedNote(
            id = annotation.id,
            bookId = annotation.bookId,
            bookTitle = titles[annotation.bookId].orEmpty(),
            createdAtMillis = annotation.createdAtMillis,
            excerpt = excerpt,
            isQuote = isQuote,
            sharedTopics = sharedTopics,
        )
    }

    /**
     * Notes that share at least one live topic with [noteId], most shared
     * topics first, then newest, capped at [limit]. The note itself and deleted
     * notes are never included.
     */
    suspend fun relatedNotes(
        noteId: String,
        limit: Int = RELATED_LIMIT,
    ): List<RelatedNote> =
        withContext(Dispatchers.Default) {
            if (limit <= 0) return@withContext emptyList()
            val note =
                db
                    .annotationDao()
                    .get(noteId)
                    ?.takeIf { it.deletedAtMillis == null }
                    ?: return@withContext emptyList()
            val linkIds = db.annotationDao().topicsOf(note.id).map { it.topicId }
            if (linkIds.isEmpty()) return@withContext emptyList()
            val topics =
                db
                    .topicDao()
                    .getByIds(linkIds.distinct())
                    .filter { it.deletedAtMillis == null }
                    .sortedWith(compareBy({ it.normalizedName }, { it.id }))
            if (topics.isEmpty()) return@withContext emptyList()
            val topicOrder = topics.map { it.id }
            val topicNames = topics.associate { it.id to it.name }
            val candidates = db.annotationDao().candidatesWithTopics(note.id, topicOrder)
            val titles = bookTitles(candidates.map { it.annotation.bookId })
            candidates
                .mapNotNull { candidate ->
                    val linked = candidate.topicLinks.map { it.topicId }.toSet()
                    val sharedIds = topicOrder.filter { it in linked }
                    if (sharedIds.isEmpty()) {
                        null
                    } else {
                        candidate to sharedIds.map { topicNames.getValue(it) }
                    }
                }.sortedWith(
                    compareByDescending<Pair<AnnotationWithTopics, List<String>>> { it.second.size }
                        .thenByDescending { it.first.annotation.createdAtMillis }
                        .thenBy { it.first.annotation.id },
                ).take(limit)
                .map { (candidate, shared) -> candidate.toRelatedNote(titles, shared) }
        }

    /**
     * Other live notes of the same book as [noteId], newest first, capped at
     * [limit]. The note itself is never included.
     */
    suspend fun moreFromBook(
        noteId: String,
        limit: Int = RELATED_LIMIT,
    ): List<RelatedNote> =
        withContext(Dispatchers.Default) {
            if (limit <= 0) return@withContext emptyList()
            val note =
                db
                    .annotationDao()
                    .get(noteId)
                    ?.takeIf { it.deletedAtMillis == null }
                    ?: return@withContext emptyList()
            val candidates = db.annotationDao().candidatesForBook(note.id, note.bookId, limit)
            val titles = bookTitles(candidates.map { it.annotation.bookId })
            candidates.map { it.toRelatedNote(titles, emptyList()) }
        }
}
