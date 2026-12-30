package page.nostos.shared.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import page.nostos.shared.store.BookEntity
import page.nostos.shared.store.CaptureAnnotationMetaEntity
import page.nostos.shared.store.CaptureDatabase
import page.nostos.shared.store.CaptureStateEntity
import page.nostos.shared.store.NostosDatabase
import page.nostos.shared.store.PendingBookStates
import page.nostos.shared.store.PendingBookUploadEntity
import page.nostos.shared.store.bookSearchText
import page.nostos.shared.store.topicMentionNames
import page.nostos.shared.store.writeTransaction
import page.nostos.shared.util.LocalClock
import page.nostos.shared.util.UuidV7
import page.nostos.shared.util.deleteFilePath
import kotlin.random.Random

/**
 * The offline capture store: quick notes saved through [AnnotationRepository],
 * paper books and shared files queued for server creation, resumable upload
 * rows, and the capture source metadata sent with an annotation.
 */
class CaptureRepository(
    private val mainDb: NostosDatabase,
    private val captureDb: CaptureDatabase,
    private val annotations: AnnotationRepository,
    private val clock: LocalClock = LocalClock.System,
    private val random: Random = Random.Default,
) {
    companion object {
        internal const val KEY_INBOX_BOOK_ID = "inbox_book_id"
    }

    /** Every pending book creation and upload, newest first. */
    fun observePendingBooks(): Flow<List<PendingBook>> =
        captureDb.pendingBookDao().observeAll().map { rows ->
            rows.filterNot { it.replaceExisting }.map { it.toModel() }
        }

    /** Pending or failed captures only, without finished rows. */
    fun observeActivePendingBooks(): Flow<List<PendingBook>> =
        captureDb.pendingBookDao().observePending().map { rows -> rows.map { it.toModel() } }

    /** Unfinished file uploads by the id their book has on this phone now. */
    fun observeActiveUploads(): Flow<Map<String, PendingBook>> =
        observeActivePendingBooks()
            .map { books -> books.filter { it.hasFile }.associateBy { it.serverBookId ?: it.localId } }
            .distinctUntilChanged()

    /**
     * The file upload of [bookId], or null when none is recorded. [bookId] is the
     * server's id or, for a book the server has not created yet, this phone's id.
     * An unfinished upload wins over a finished one.
     */
    fun observeFileUpload(bookId: String): Flow<PendingBook?> =
        captureDb
            .pendingBookDao()
            .observeForBook(bookId)
            .map { rows ->
                val uploads = rows.filter { !it.fileName.isNullOrBlank() }.map { it.toModel() }
                uploads.firstOrNull { it.isActive } ?: uploads.firstOrNull()
            }.distinctUntilChanged()

    /** The server's id for a book this phone added, or null while it waits for one. */
    fun observeServerBookId(localId: String): Flow<String?> =
        captureDb
            .pendingBookDao()
            .observe(localId)
            .map { row -> row?.serverBookId?.takeIf { it != localId } }
            .distinctUntilChanged()

    /** One pending row, or null when it is gone. */
    suspend fun pendingBook(localId: String): PendingBook? = captureDb.pendingBookDao().get(localId)?.toModel()

    /**
     * Records a private staged copy of a new or replacement book file for
     * [bookId] and returns it ready for the resumable upload worker. The row
     * keeps its upload session and offset, so a killed app resumes the file.
     */
    suspend fun startReplaceFile(
        bookId: String,
        localFilePath: String,
        fileName: String,
        contentType: String,
        totalBytes: Long,
        sha256: String?,
    ): Boolean {
        val cleanName = fileName.trim()
        if (cleanName.isEmpty() || totalBytes <= 0L) return false
        return captureDb.writeTransaction {
            val book = mainDb.bookDao().get(bookId) ?: return@writeTransaction false
            val now = clock.nowMillis()
            // The new file takes the place of one that did not get through.
            for (old in captureDb.pendingBookDao().othersOf(bookId)) {
                captureDb.pendingBookDao().delete(old.localId)
                old.localFilePath?.let { deleteFilePath(it) }
            }
            captureDb
                .pendingBookDao()
                .upsert(
                    PendingBookUploadEntity(
                        localId = bookId,
                        serverBookId = bookId,
                        title = book.title,
                        author = book.author,
                        isbn = book.isbn,
                        type = book.type,
                        format = book.format,
                        mediaType = book.mediaType,
                        subtitle = book.subtitle,
                        description = book.description,
                        publisher = book.publisher,
                        publishedDate = book.published,
                        language = book.language,
                        series = book.series,
                        volume = book.volume,
                        narrator = book.narrator,
                        pageCount = book.pageCount,
                        localFilePath = localFilePath,
                        fileName = cleanName,
                        contentType = contentType,
                        totalBytes = totalBytes,
                        sha256 = sha256,
                        replaceExisting = true,
                        state = PendingBookStates.UPLOAD_QUEUED,
                        createdAtMillis = now,
                        updatedAtMillis = now,
                    ),
                )
            true
        }
    }

    /** The capture source recorded for an annotation, or null for notes made in the reader. */
    suspend fun captureSourceFor(annotationId: String): String? = captureDb.captureMetaDao().captureSource(annotationId)

    /** Local book ids whose server book has not been created yet. */
    suspend fun localIdsAwaitingServer(): Set<String> = captureDb.pendingBookDao().localIdsAwaitingServer().toSet()

    /**
     * Adds a paper book offline: one optimistic library row and a queued
     * server creation. [editionOf] makes it another edition of that book.
     */
    suspend fun addPaperBook(
        title: String,
        author: String? = null,
        isbn: String? = null,
        subtitle: String? = null,
        description: String? = null,
        publisher: String? = null,
        publishedDate: String? = null,
        language: String? = null,
        series: String? = null,
        volume: String? = null,
        narrator: String? = null,
        pageCount: Int? = null,
        editionOf: String? = null,
    ): String =
        addLocalBook(
            title = title,
            author = author,
            isbn = isbn,
            type = BookType.Physical,
            format = null,
            mediaType = null,
            subtitle = subtitle,
            description = description,
            publisher = publisher,
            publishedDate = publishedDate,
            language = language,
            series = series,
            volume = volume,
            narrator = narrator,
            pageCount = pageCount,
            localFilePath = null,
            fileName = null,
            contentType = null,
            totalBytes = 0,
            sha256 = null,
            editionOf = editionOf,
        )

    /**
     * Adds a shared EPUB or PDF offline with its app-private staged file path.
     * The resumable upload worker sends the bytes when the phone is online.
     * [editionOf] makes it another edition of that book.
     */
    suspend fun addSharedFileBook(
        title: String,
        author: String? = null,
        isbn: String? = null,
        format: String,
        mediaType: String,
        subtitle: String? = null,
        description: String? = null,
        publisher: String? = null,
        publishedDate: String? = null,
        language: String? = null,
        series: String? = null,
        volume: String? = null,
        narrator: String? = null,
        pageCount: Int? = null,
        localFilePath: String,
        fileName: String,
        contentType: String,
        totalBytes: Long,
        sha256: String?,
        type: BookType = sharedFileBookType(format, mediaType),
        editionOf: String? = null,
    ): String =
        addLocalBook(
            title = title,
            author = author,
            isbn = isbn,
            type = type,
            format = format,
            mediaType = mediaType,
            subtitle = subtitle,
            description = description,
            publisher = publisher,
            publishedDate = publishedDate,
            language = language,
            series = series,
            volume = volume,
            narrator = narrator,
            pageCount = pageCount,
            localFilePath = localFilePath,
            fileName = fileName,
            contentType = contentType,
            totalBytes = totalBytes,
            sha256 = sha256,
            editionOf = editionOf,
        )

    private suspend fun addLocalBook(
        title: String,
        author: String?,
        isbn: String?,
        type: BookType,
        format: String?,
        mediaType: String?,
        subtitle: String?,
        description: String?,
        publisher: String?,
        publishedDate: String?,
        language: String?,
        series: String?,
        volume: String?,
        narrator: String?,
        pageCount: Int?,
        localFilePath: String?,
        fileName: String?,
        contentType: String?,
        totalBytes: Long,
        sha256: String?,
        editionOf: String?,
    ): String {
        val cleanTitle = title.trim()
        require(cleanTitle.isNotEmpty()) { "A book needs a title." }
        val now = clock.nowMillis()
        val localId = UuidV7.newId(now, random)
        val cleanAuthor = author.cleanText()
        val cleanIsbn = isbn.cleanText()
        // A page opened before the server answered can still hold the phone's id.
        val editionTarget =
            editionOf.cleanText()?.let { id -> captureDb.pendingBookDao().get(id)?.serverBookId ?: id }
        mainDb.writeTransaction {
            val workId = editionTarget?.let { mainDb.bookDao().get(it)?.workId } ?: localId
            mainDb
                .bookDao()
                .upsert(
                    BookEntity(
                        id = localId,
                        workId = workId,
                        type = type.wire,
                        title = cleanTitle,
                        author = cleanAuthor,
                        subtitle = subtitle.cleanText(),
                        series = series.cleanText(),
                        volume = volume.cleanText(),
                        language = language.cleanText(),
                        published = publishedDate.cleanText(),
                        description = description.cleanText(),
                        narrator = narrator.cleanText(),
                        format = format,
                        hasFile = false,
                        readingStatus = ReadingStatus.Unread.wire,
                        progressPercent = 0.0,
                        addedAtMillis = now,
                    ),
                )
            mainDb.searchDao().deleteBookFts(localId)
            mainDb
                .searchDao()
                .insertBookFts(
                    localId,
                    bookSearchText(
                        cleanTitle,
                        cleanAuthor,
                        subtitle.cleanText(),
                        series.cleanText(),
                        description.cleanText(),
                    ),
                )
        }
        captureDb.writeTransaction {
            captureDb
                .pendingBookDao()
                .upsert(
                    PendingBookUploadEntity(
                        localId = localId,
                        title = cleanTitle,
                        author = cleanAuthor,
                        isbn = cleanIsbn,
                        type = type.wire,
                        format = format,
                        mediaType = mediaType,
                        subtitle = subtitle.cleanText(),
                        description = description.cleanText(),
                        publisher = publisher.cleanText(),
                        publishedDate = publishedDate.cleanText(),
                        language = language.cleanText(),
                        series = series.cleanText(),
                        volume = volume.cleanText(),
                        narrator = narrator.cleanText(),
                        pageCount = pageCount?.takeIf { it > 0 },
                        localFilePath = localFilePath,
                        fileName = fileName,
                        contentType = contentType,
                        totalBytes = totalBytes.coerceAtLeast(0),
                        sha256 = sha256,
                        state = PendingBookStates.BOOK_QUEUED,
                        createdAtMillis = now,
                        updatedAtMillis = now,
                        editionOfBookId = editionTarget,
                    ),
                )
        }
        return localId
    }

    /**
     * Creates or returns the local notebook book used by a quick note without
     * a chosen book, so the note still has a real book and syncs.
     */
    suspend fun ensureInboxBookId(): String {
        val stored = captureDb.captureStateDao().get(KEY_INBOX_BOOK_ID)
        if (stored != null) {
            val pending = captureDb.pendingBookDao().get(stored)
            val serverId = pending?.serverBookId
            if (serverId != null && serverId != stored) {
                captureDb.captureStateDao().put(CaptureStateEntity(KEY_INBOX_BOOK_ID, serverId))
                return serverId
            }
            if (pending != null || mainDb.bookDao().get(stored) != null) return stored
        }
        val localId = addPaperBook(title = QUICK_NOTES_BOOK_TITLE)
        captureDb.captureStateDao().put(CaptureStateEntity(KEY_INBOX_BOOK_ID, localId))
        return localId
    }

    /**
     * Saves a quick note or photo quote entirely offline through
     * [AnnotationRepository], with the page anchor and capture source.
     */
    suspend fun saveQuickNote(
        bookId: String?,
        note: String,
        quote: String? = null,
        pageNumber: Int? = null,
        captureSource: String = CaptureSources.QUICK_NOTE,
    ): String {
        val cleanQuote = quote.cleanText()
        val cleanNote = note.trim()
        require(cleanNote.isNotEmpty() || cleanQuote != null) { "A note or quote is needed." }
        val resolvedBookId = bookId.cleanText() ?: ensureInboxBookId()
        val page = pageNumber?.takeIf { it > 0 }
        val mentioned = topicMentionNames(listOfNotNull(cleanQuote, cleanNote).joinToString("\n"))
        val topicIds =
            mentioned.mapNotNull { normalized ->
                mainDb.topicDao().getByNormalizedName(normalized)?.id
            }
        val annotationId =
            annotations.save(
                AnnotationDraft(
                    bookId = resolvedBookId,
                    kind = if (cleanQuote != null) AnnotationKind.Passage else AnnotationKind.Note,
                    selectedText = cleanQuote,
                    content = cleanNote,
                    sourceAnchorKind = if (page != null) "physical_page" else "unknown",
                    sourceAnchorValue = page?.toString(),
                    topicIds = topicIds,
                ),
            )
        captureDb
            .captureMetaDao()
            .upsert(
                CaptureAnnotationMetaEntity(
                    annotationId = annotationId,
                    captureSource = captureSource,
                    createdAtMillis = clock.nowMillis(),
                ),
            )
        return annotationId
    }

    /** Clears a failed upload row so the next worker run tries again. */
    suspend fun retryPendingBook(localId: String): Boolean =
        captureDb.writeTransaction {
            val existing = captureDb.pendingBookDao().get(localId) ?: return@writeTransaction false
            if (existing.state != PendingBookStates.FAILED) return@writeTransaction true
            val nextState =
                when {
                    existing.serverBookId == null -> PendingBookStates.BOOK_QUEUED
                    existing.localFilePath != null -> PendingBookStates.UPLOAD_QUEUED
                    else -> PendingBookStates.BOOK_QUEUED
                }
            captureDb
                .pendingBookDao()
                .upsert(
                    existing.copy(
                        state = nextState,
                        error = null,
                        updatedAtMillis = clock.nowMillis(),
                    ),
                )
            true
        }
}

private fun String?.cleanText(): String? = this?.trim()?.takeIf { it.isNotEmpty() }

internal fun PendingBookUploadEntity.toModel(): PendingBook =
    PendingBook(
        localId = localId,
        serverBookId = serverBookId,
        title = title,
        author = author,
        isbn = isbn,
        type = BookType.fromWire(type),
        format = format,
        fileName = fileName,
        totalBytes = totalBytes,
        bytesSent = offset,
        state = PendingBookState.fromWire(state),
        error = error,
        createdAtMillis = createdAtMillis,
        replaceExisting = replaceExisting,
    )

/** The local book type a staged file creates: audio types are audiobooks, the rest ebooks. */
internal fun sharedFileBookType(
    format: String?,
    mediaType: String?,
): BookType {
    val kind = format?.trim()?.lowercase()
    val media = mediaType?.trim()?.lowercase()
    return if (media == "audiobook" || media == "audio" || kind in setOf("mp3", "m4a", "m4b")) {
        BookType.Audiobook
    } else {
        BookType.Ebook
    }
}
