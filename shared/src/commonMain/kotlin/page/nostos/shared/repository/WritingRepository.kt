package page.nostos.shared.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import page.nostos.shared.protocol.WritingContentDto
import page.nostos.shared.protocol.WritingDto
import page.nostos.shared.protocol.WritingNoteDto
import page.nostos.shared.store.CaptureDatabase
import page.nostos.shared.store.NostosDatabase
import page.nostos.shared.store.TopicReferences
import page.nostos.shared.store.WritingEntity
import page.nostos.shared.store.WritingFailureEntity
import page.nostos.shared.store.WritingNoteEntity
import page.nostos.shared.store.WritingOutboxEntity
import page.nostos.shared.store.WritingOutboxKinds
import page.nostos.shared.store.WritingTypeWire
import page.nostos.shared.store.writeTransaction
import page.nostos.shared.util.IsoTime
import page.nostos.shared.util.LocalClock
import page.nostos.shared.util.UuidV7
import kotlin.random.Random

/**
 * The offline-first copy of the Writing Studio tree and the notes kept in
 * each document. Documents, folders and kept notes live in [NostosDatabase]
 * because they are a copy of the server; queued creates, attaches and
 * detaches live in [CaptureDatabase]'s outbox with the same retry, refusal
 * and ordering rules as the other phone writes.
 */
class WritingRepository(
    private val db: NostosDatabase,
    private val captureDb: CaptureDatabase,
    private val clock: LocalClock = LocalClock.System,
    private val random: Random = Random.Default,
    /** When given, creates, attaches and detaches require the `writings` feature. */
    private val serverFeatures: ServerFeatures? = null,
) {
    private suspend fun supports(feature: String): Boolean = serverFeatures?.supports(feature) ?: true

    /** Every folder and document, newest edit first. */
    fun observeAll(): Flow<List<Writing>> =
        combine(
            db.writingDao().observeAll(),
            captureDb.writingOutboxDao().observeAll(),
        ) { rows, outbox ->
            val pendingCreates =
                outbox
                    .filter { it.kind == WritingOutboxKinds.CREATE }
                    .mapTo(mutableSetOf()) { it.writingId }
            rows.map { row -> row.toModel(pendingSync = row.id in pendingCreates) }
        }

    /** One folder or document, or null when it is not on this phone. */
    fun observe(id: String): Flow<Writing?> =
        combine(
            db.writingDao().observe(id),
            captureDb.writingOutboxDao().observeAll(),
        ) { row, outbox ->
            row?.toModel(
                pendingSync = outbox.any { it.kind == WritingOutboxKinds.CREATE && it.writingId == row.id },
            )
        }

    /** The notes kept in one document, oldest added first. */
    fun observeKeptNotes(writingId: String): Flow<List<WritingKeptNote>> =
        combine(
            db.writingNoteDao().observeForWriting(writingId),
            captureDb.writingOutboxDao().observeAll(),
        ) { rows, outbox ->
            val pendingAttaches =
                outbox
                    .filter { it.kind == WritingOutboxKinds.ATTACH && it.writingId == writingId }
                    .mapNotNullTo(mutableSetOf()) { it.noteId }
            rows.map { row -> row.toModel(pendingSync = row.noteId in pendingAttaches) }
        }

    /** Number of queued document writes waiting to sync. */
    fun observePendingCount(): Flow<Int> = captureDb.writingOutboxDao().observeCount()

    /** Refused queued document writes, newest first, until dismissed. */
    fun observeFailures(): Flow<List<LibraryWriteFailure>> =
        captureDb.writingFailureDao().observeAll().map { rows -> rows.map { it.toModel() } }

    /** Refused queued document writes for one document. */
    fun observeFailuresFor(writingId: String): Flow<List<LibraryWriteFailure>> =
        captureDb.writingFailureDao().observeForWriting(writingId).map { rows -> rows.map { it.toModel() } }

    /** Dismisses one stored refusal. */
    suspend fun clearFailure(
        kind: LibraryWriteKind,
        entityId: String,
    ) {
        captureDb.writeTransaction {
            captureDb.writingFailureDao().clear(kind.wire, entityId)
        }
    }

    /** Dismisses every stored refusal for one document. */
    suspend fun clearFailuresFor(writingId: String) {
        captureDb.writeTransaction {
            captureDb.writingFailureDao().clearForWriting(writingId)
        }
    }

    /** Ids of the notes already kept in one document on this phone. */
    suspend fun keptNoteIds(writingId: String): Set<String> =
        db
            .writingNoteDao()
            .forWriting(writingId)
            .mapTo(mutableSetOf()) { it.noteId }

    /**
     * Creates a document on this phone and queues its server creation with
     * the same client-made id, so a retry never makes a second document.
     */
    suspend fun createDocument(name: String): LibraryWriteResult {
        if (!supports(ServerFeatures.WRITINGS)) {
            return LibraryWriteResult.Unsupported(ServerFeatures.WRITINGS)
        }
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return LibraryWriteResult.Invalid("A document needs a name.")
        val now = clock.nowMillis()
        val id = UuidV7.newId(now, random)
        val timestamp = IsoTime.formatUtc(now)
        db.writeTransaction {
            db.writingDao().upsert(
                WritingEntity(
                    id = id,
                    name = cleanName,
                    type = WritingTypeWire.DOCUMENT,
                    parentId = null,
                    updatedAt = timestamp,
                    updatedAtMillis = now,
                    content = "",
                    contentUpdatedAt = null,
                ),
            )
            captureDb.writeTransaction {
                captureDb.writingFailureDao().clearForWriting(id)
                enqueue(
                    kind = WritingOutboxKinds.CREATE,
                    entityId = id,
                    writingId = id,
                    noteId = null,
                    name = cleanName,
                    now = now,
                )
            }
        }
        return LibraryWriteResult.Queued(id)
    }

    /**
     * Keeps [noteId] in [writingId] at once and queues the idempotent attach.
     * A note already kept in the document is left as it is.
     */
    suspend fun attachNote(
        writingId: String,
        noteId: String,
    ): LibraryWriteResult {
        if (!supports(ServerFeatures.WRITINGS)) {
            return LibraryWriteResult.Unsupported(ServerFeatures.WRITINGS)
        }
        return db.writeTransaction {
            val writing =
                db.writingDao().get(writingId)
                    ?: return@writeTransaction LibraryWriteResult.Invalid("Unknown document")
            if (writing.type != WritingTypeWire.DOCUMENT) {
                return@writeTransaction LibraryWriteResult.Invalid("Notes can only be kept in a document")
            }
            val annotation =
                db
                    .annotationDao()
                    .get(noteId)
                    ?.takeIf { it.deletedAtMillis == null }
                    ?: return@writeTransaction LibraryWriteResult.Invalid("Unknown note")
            if (db.writingNoteDao().get(writingId, noteId) != null) {
                return@writeTransaction LibraryWriteResult.Queued(writingId)
            }
            val book = db.bookDao().get(annotation.bookId)
            val now = clock.nowMillis()
            db.writingNoteDao().upsert(
                WritingNoteEntity(
                    writingId = writingId,
                    noteId = noteId,
                    bookId = annotation.bookId,
                    bookTitle = book?.title,
                    bookAuthor = book?.author,
                    content = annotation.content,
                    selectedText = annotation.selectedText,
                    cfiRange = annotation.cfiRange,
                    sourceAnchorKind = annotation.sourceAnchorKind,
                    sourceAnchorValue = annotation.sourceAnchorValue,
                    anchorVerified = annotation.sourceAnchorKind != "unknown",
                    anchorNeedsRepin = false,
                    kind = annotation.kind,
                    passageTitle = annotation.passageTitle,
                    passageEnd = annotation.passageEnd,
                    passageWordCount = null,
                    createdAtMillis = annotation.createdAtMillis,
                    addedAtMillis = now,
                ),
            )
            captureDb.writeTransaction {
                val pair = noteEntityId(writingId, noteId)
                captureDb.writingFailureDao().clear(LibraryWriteKind.Writing.wire, pair)
                enqueue(
                    kind = WritingOutboxKinds.ATTACH,
                    entityId = pair,
                    writingId = writingId,
                    noteId = noteId,
                    now = now,
                )
            }
            LibraryWriteResult.Queued(writingId)
        }
    }

    /**
     * Removes a kept note from the document locally and queues the detach. If
     * an attach is still waiting, it is replaced by the detach so the order
     * create, detach stays intact and a lost attach answer is still undone.
     */
    suspend fun detachNote(
        writingId: String,
        noteId: String,
    ): LibraryWriteResult {
        if (!supports(ServerFeatures.WRITINGS)) {
            return LibraryWriteResult.Unsupported(ServerFeatures.WRITINGS)
        }
        return db.writeTransaction {
            val existing =
                db.writingNoteDao().get(writingId, noteId)
                    ?: return@writeTransaction LibraryWriteResult.Invalid("Unknown kept note")
            db.writingNoteDao().delete(writingId, noteId)
            captureDb.writeTransaction {
                val pair = noteEntityId(writingId, noteId)
                captureDb.writingOutboxDao().delete(WritingOutboxKinds.ATTACH, pair)
                captureDb.writingFailureDao().clear(LibraryWriteKind.Writing.wire, pair)
                enqueue(
                    kind = WritingOutboxKinds.DETACH,
                    entityId = pair,
                    writingId = writingId,
                    noteId = noteId,
                    now = clock.nowMillis(),
                )
            }
            LibraryWriteResult.Queued(writingId)
        }
    }

    /**
     * Documents that hold (cite in their cached content) a note linked to
     * [topicId] or naming it with a `[[Topic]]` reference, newest edit first.
     * Mirrors the web's topic "Used in" from local data.
     */
    fun observeTopicUsage(topicId: String): Flow<List<TopicWritingUsage>> =
        combine(
            db.writingDao().observeDocumentsWithContent(),
            db.topicDao().observeLive(),
            db.annotationDao().observeAllWithTopics(),
        ) { documents, topics, annotations ->
            val topic = topics.firstOrNull { it.id == topicId } ?: return@combine emptyList()
            val noteIds = mutableSetOf<String>()
            for (row in annotations) {
                val annotation = row.annotation
                val linked = row.topicLinks.any { it.topicId == topicId }
                val names =
                    TopicReferences.declares(annotation.content, topic.name) ||
                        TopicReferences.declares(annotation.selectedText, topic.name)
                if (linked || names) noteIds += annotation.id.lowercase()
            }
            if (noteIds.isEmpty()) return@combine emptyList()
            documents
                .filter { document ->
                    WritingCitations.citedNoteIds(document.content).any { it in noteIds }
                }.sortedWith(
                    compareByDescending<WritingEntity> { it.updatedAtMillis }
                        .thenBy { it.name.lowercase() }
                        .thenBy { it.id },
                ).map { TopicWritingUsage(it.id, it.name, it.updatedAtMillis) }
        }

    // ---- Sync support -------------------------------------------------------

    /** Replaces the cached tree metadata with the server list, keeping cached content. */
    internal suspend fun applyServerWritings(serverWritings: List<WritingDto>) {
        val serverIds = serverWritings.mapTo(mutableSetOf()) { it.id }
        val removedIds = mutableListOf<String>()
        db.writeTransaction {
            // Read here, so a document made while the list was on its way stays.
            val pendingCreates =
                captureDb
                    .writingOutboxDao()
                    .forKind(WritingOutboxKinds.CREATE)
                    .mapTo(mutableSetOf()) { it.writingId }
            val existing = db.writingDao().getAll().associateBy { it.id }
            for (dto in serverWritings) {
                if (dto.id in pendingCreates) continue
                val previous = existing[dto.id]
                val updatedMillis = IsoTime.parseOrNull(dto.updatedAt) ?: (previous?.updatedAtMillis ?: 0L)
                val row =
                    if (previous == null) {
                        WritingEntity(
                            id = dto.id,
                            name = dto.name,
                            type = dto.type,
                            parentId = dto.parentId,
                            updatedAt = dto.updatedAt,
                            updatedAtMillis = updatedMillis,
                        )
                    } else {
                        previous.copy(
                            name = dto.name,
                            type = dto.type,
                            parentId = dto.parentId,
                            updatedAt = dto.updatedAt,
                            updatedAtMillis = updatedMillis,
                        )
                    }
                db.writingDao().upsert(row)
            }
            for (local in existing.values) {
                if (local.id in serverIds) continue
                if (local.id in pendingCreates) continue
                db.writingDao().delete(local.id)
                db.writingNoteDao().deleteForWriting(local.id)
                removedIds += local.id
            }
        }
        for (removedId in removedIds) {
            captureDb.writeTransaction {
                captureDb.writingOutboxDao().deleteForWriting(removedId)
                captureDb.writingFailureDao().clearForWriting(removedId)
            }
        }
    }

    /** Stores one fetched document, its content and its kept notes. */
    internal suspend fun applyServerContent(
        writing: WritingContentDto,
        notes: List<WritingNoteDto>,
    ) {
        db.writeTransaction {
            val pendingAttachIds =
                captureDb
                    .writingOutboxDao()
                    .forKind(WritingOutboxKinds.ATTACH)
                    .filter { it.writingId == writing.id }
                    .mapNotNullTo(mutableSetOf()) { it.noteId }
            val pendingDetachIds =
                captureDb
                    .writingOutboxDao()
                    .forKind(WritingOutboxKinds.DETACH)
                    .filter { it.writingId == writing.id }
                    .mapNotNullTo(mutableSetOf()) { it.noteId }
            val previous = db.writingDao().get(writing.id)
            val updatedMillis = IsoTime.parseOrNull(writing.updatedAt) ?: previous?.updatedAtMillis ?: 0L
            db.writingDao().upsert(
                WritingEntity(
                    id = writing.id,
                    name = writing.name,
                    type = writing.type,
                    parentId = writing.parentId,
                    updatedAt = writing.updatedAt,
                    updatedAtMillis = updatedMillis,
                    content = writing.content,
                    contentUpdatedAt = writing.updatedAt,
                ),
            )
            val localNotes = db.writingNoteDao().forWriting(writing.id).associateBy { it.noteId }
            val serverNoteIds = notes.mapTo(mutableSetOf()) { it.id }
            for (dto in notes) {
                if (dto.id in pendingDetachIds) continue
                if (dto.id in pendingAttachIds) continue
                db.writingNoteDao().upsert(dto.toEntity(writing.id))
            }
            for (local in localNotes.values) {
                if (local.noteId in serverNoteIds) continue
                if (local.noteId in pendingAttachIds) continue
                db.writingNoteDao().delete(writing.id, local.noteId)
            }
        }
    }

    /** Removes one document and everything phone-local about it. */
    internal suspend fun removeWriting(writingId: String) {
        db.writeTransaction {
            db.writingDao().delete(writingId)
            db.writingNoteDao().deleteForWriting(writingId)
        }
        captureDb.writeTransaction {
            captureDb.writingOutboxDao().deleteForWriting(writingId)
        }
    }

    private suspend fun enqueue(
        kind: String,
        entityId: String,
        writingId: String,
        noteId: String?,
        name: String? = null,
        now: Long,
    ) {
        val existing = captureDb.writingOutboxDao().get(kind, entityId)
        captureDb.writingOutboxDao().upsert(
            WritingOutboxEntity(
                kind = kind,
                entityId = entityId,
                writingId = writingId,
                noteId = noteId,
                name = name,
                generation = (existing?.generation ?: 0L) + 1L,
                queuedAtMillis = now,
            ),
        )
    }

    companion object {
        internal fun noteEntityId(
            writingId: String,
            noteId: String,
        ): String = "$writingId/$noteId"
    }
}

internal fun WritingNoteDto.toEntity(writingId: String): WritingNoteEntity =
    WritingNoteEntity(
        writingId = writingId,
        noteId = id,
        bookId = bookId,
        bookTitle = bookTitle,
        bookAuthor = bookAuthor,
        content = content,
        selectedText = selectedText,
        cfiRange = cfiRange,
        sourceAnchorKind = sourceAnchorKind,
        sourceAnchorValue = sourceAnchorValue,
        anchorVerified = anchorVerified,
        anchorNeedsRepin = anchorNeedsRepin,
        kind = kind,
        passageTitle = passageTitle,
        passageEnd = passageEnd,
        passageWordCount = passageWordCount,
        createdAtMillis = IsoTime.parseOrNull(createdAt) ?: 0L,
        addedAtMillis = IsoTime.parseOrNull(addedAt) ?: 0L,
    )
