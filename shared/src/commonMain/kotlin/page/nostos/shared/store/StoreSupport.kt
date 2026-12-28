package page.nostos.shared.store

import kotlinx.serialization.builtins.ListSerializer
import page.nostos.shared.protocol.AnnotationDto
import page.nostos.shared.protocol.LibraryBookDto
import page.nostos.shared.protocol.NostosJson
import page.nostos.shared.repository.Annotation
import page.nostos.shared.repository.AnnotationKind
import page.nostos.shared.repository.AudioAnchorKind
import page.nostos.shared.repository.AudioChapter
import page.nostos.shared.repository.AudioTrack
import page.nostos.shared.repository.Book
import page.nostos.shared.repository.BookPatch
import page.nostos.shared.repository.BookSummary
import page.nostos.shared.repository.BookType
import page.nostos.shared.repository.Collection
import page.nostos.shared.repository.DownloadedBook
import page.nostos.shared.repository.DownloadedCollectionLink
import page.nostos.shared.repository.LibraryWriteFailure
import page.nostos.shared.repository.LibraryWriteKind
import page.nostos.shared.repository.LocalFileInfo
import page.nostos.shared.repository.LocalFileState
import page.nostos.shared.repository.LocalTrackInfo
import page.nostos.shared.repository.PlacedState
import page.nostos.shared.repository.ProgressState
import page.nostos.shared.repository.ReadingStatus
import page.nostos.shared.repository.RemotePosition
import page.nostos.shared.repository.Topic
import page.nostos.shared.repository.TopicKind
import page.nostos.shared.repository.fileFingerprintOf
import page.nostos.shared.repository.formatAudioSeconds
import page.nostos.shared.repository.parseAudioSeconds
import page.nostos.shared.util.IsoTime
import page.nostos.shared.util.LocalClock
import page.nostos.shared.util.foldSearchText
import page.nostos.shared.util.normalizeNfc

private val audioTrackListSerializer = ListSerializer(AudioTrack.serializer())
private val audioChapterListSerializer = ListSerializer(AudioChapter.serializer())

internal fun encodeAudioTracks(tracks: List<AudioTrack>?): String? =
    tracks?.takeIf { it.isNotEmpty() }?.let { NostosJson.encodeToString(audioTrackListSerializer, it) }

internal fun decodeAudioTracks(json: String?): List<AudioTrack> {
    val text = json?.takeIf { it.isNotBlank() } ?: return emptyList()
    return runCatching { NostosJson.decodeFromString(audioTrackListSerializer, text) }.getOrDefault(emptyList())
}

internal fun encodeAudioChapters(chapters: List<AudioChapter>?): String? =
    chapters?.takeIf { it.isNotEmpty() }?.let { NostosJson.encodeToString(audioChapterListSerializer, it) }

internal fun decodeAudioChapters(json: String?): List<AudioChapter> {
    val text = json?.takeIf { it.isNotBlank() } ?: return emptyList()
    return runCatching { NostosJson.decodeFromString(audioChapterListSerializer, text) }.getOrDefault(emptyList())
}

internal fun truncateToSecond(millis: Long): Long {
    val seconds = millis / 1000
    val floored = if (millis < 0 && millis % 1000 != 0L) seconds - 1 else seconds
    return floored * 1000
}

/** Now in server time (device clock plus the learned offset), cut to whole seconds. */
internal suspend fun NostosDatabase.effectiveNowMillis(clock: LocalClock): Long {
    val offset = serverAccountDao().get()?.clockOffsetMillis ?: 0L
    return truncateToSecond(clock.nowMillis() + offset)
}

internal suspend fun OutboxDao.enqueue(
    kind: String,
    entityId: String,
    atMillis: Long,
    payload: String? = null,
) {
    val existing = get(kind, entityId)
    upsert(
        OutboxEntity(
            kind = kind,
            entityId = entityId,
            generation = (existing?.generation ?: 0L) + 1L,
            queuedAtMillis = atMillis,
            payload = payload,
        ),
    )
}

internal fun isValidTopicName(name: String): Boolean {
    val text = name.trim()
    return text.length in 1..200 &&
        !text.contains("[[") &&
        !text.contains("]]") &&
        !text.startsWith("[") &&
        !text.endsWith("]") &&
        !text.contains('|') &&
        !text.contains('\n') &&
        !text.contains('\r')
}

internal fun normalizeTopicName(name: String): String = normalizeNfc(name.trim()).uppercase()

private val topicMentionRegex = Regex("\\[\\[((?:(?!\\[\\[|\\]\\]|\\r|\\n|\\|)[^\\r\\n|])*)\\]\\]")

/** Normalised names of the `[[topic]]` mentions in [text], ignoring invalid names. */
internal fun topicMentionNames(text: String): Set<String> =
    topicMentionRegex
        .findAll(text)
        .map { it.groupValues[1].trim() }
        .filter { it.isNotEmpty() && isValidTopicName(it) }
        .map { normalizeTopicName(it) }
        .toSet()

internal fun searchIndexText(raw: String): String =
    if (raw.isBlank()) {
        raw
    } else {
        val folded = foldSearchText(raw)
        if (folded == raw) raw else "$raw\n$folded"
    }

internal fun annotationSearchText(annotation: AnnotationEntity): String =
    searchIndexText(
        listOfNotNull(
            annotation.passageTitle,
            annotation.selectedText,
            annotation.content,
            annotation.contextBefore,
            annotation.contextAfter,
        ).filter { it.isNotBlank() }
            .joinToString("\n"),
    )

internal fun topicSearchText(topic: TopicEntity): String =
    searchIndexText(
        listOfNotNull(topic.name, topic.description)
            .filter { it.isNotBlank() }
            .joinToString("\n"),
    )

internal fun bookSearchText(
    title: String,
    author: String?,
    subtitle: String?,
    series: String?,
    description: String?,
): String =
    searchIndexText(
        listOfNotNull(title, author, subtitle, series, description)
            .filter { it.isNotBlank() }
            .joinToString("\n"),
    )

internal suspend fun AnnotationDao.replaceAnnotationIndex(
    entity: AnnotationEntity,
    topicIds: List<String>,
    searchDao: SearchDao,
) {
    upsert(entity)
    clearTopics(entity.id)
    val distinct = topicIds.distinct()
    if (distinct.isNotEmpty()) {
        insertTopics(distinct.map { AnnotationTopicEntity(entity.id, it) })
    }
    searchDao.deleteAnnotationFts(entity.id)
    if (entity.deletedAtMillis == null) {
        searchDao.insertAnnotationFts(entity.id, annotationSearchText(entity))
    }
}

internal suspend fun TopicDao.replaceTopicIndex(
    entity: TopicEntity,
    searchDao: SearchDao,
) {
    upsert(entity)
    searchDao.deleteTopicFts(entity.id)
    if (entity.deletedAtMillis == null) {
        searchDao.insertTopicFts(entity.id, topicSearchText(entity))
    }
}

internal fun buildFtsQuery(input: String): String? {
    val terms =
        Regex("[\\p{L}\\p{N}]+")
            .findAll(input)
            .map { it.value }
            .take(12)
            .toList()
    if (terms.isEmpty()) return null
    return terms.joinToString(" AND ") { "$it*" }
}

/** The raw query tokens (case-preserved for exact matches) and folded tokens. */
internal data class SearchQueryTokens(
    val raw: List<String>,
    val folded: List<String>,
)

internal fun searchQueryTokens(input: String): SearchQueryTokens {
    val terms =
        Regex("[\\p{L}\\p{N}]+")
            .findAll(input)
            .map { it.value }
            .take(12)
            .toList()
    return SearchQueryTokens(
        raw = terms.map { it.lowercase() },
        folded = terms.map { foldSearchText(it) },
    )
}

internal fun placedStateFor(
    cfiRange: String?,
    sourceAnchorKind: String,
    sourceAnchorValue: String?,
    selectedText: String?,
): PlacedState =
    when {
        !cfiRange.isNullOrBlank() -> {
            PlacedState.Placed
        }

        sourceAnchorKind == "epub_cfi" && sourceAnchorValue?.trim()?.startsWith("epubcfi(") == true -> {
            PlacedState.Placed
        }

        (
            sourceAnchorKind == "pdf_page" || sourceAnchorKind == "page" ||
                sourceAnchorKind == "paper_page" || sourceAnchorKind == "physical_page"
        ) &&
            (sourceAnchorValue?.toIntOrNull() ?: 0) > 0 -> {
            PlacedState.Placed
        }

        AudioAnchorKind.isAudio(sourceAnchorKind) && parseAudioSeconds(sourceAnchorValue) != null -> {
            PlacedState.Placed
        }

        !selectedText.isNullOrBlank() -> {
            PlacedState.NotPlaced
        }

        else -> {
            PlacedState.Unknown
        }
    }

internal fun wirePlacedStateFor(
    cfiRange: String?,
    sourceAnchorKind: String,
    sourceAnchorValue: String?,
    selectedText: String?,
): String =
    when (placedStateFor(cfiRange, sourceAnchorKind, sourceAnchorValue, selectedText)) {
        PlacedState.Placed -> PlacedStates.PLACED
        PlacedState.NotPlaced -> PlacedStates.NOT_PLACED
        PlacedState.Unknown -> PlacedStates.UNKNOWN
    }

internal fun parsePlacedState(value: String): PlacedState =
    when (value) {
        PlacedStates.PLACED -> PlacedState.Placed
        PlacedStates.NOT_PLACED -> PlacedState.NotPlaced
        else -> PlacedState.Unknown
    }

internal fun parseLocalFileState(value: String): LocalFileState =
    when (value) {
        LocalFileStates.QUEUED -> LocalFileState.Queued
        LocalFileStates.RUNNING -> LocalFileState.Running
        LocalFileStates.PAUSED -> LocalFileState.Paused
        LocalFileStates.WAITING_WIFI -> LocalFileState.WaitingWifi
        LocalFileStates.FAILED -> LocalFileState.Failed
        LocalFileStates.DONE -> LocalFileState.Done
        else -> LocalFileState.None
    }

internal fun LocalFileState.toWire(): String =
    when (this) {
        LocalFileState.None -> LocalFileStates.NONE
        LocalFileState.Queued -> LocalFileStates.QUEUED
        LocalFileState.Running -> LocalFileStates.RUNNING
        LocalFileState.Paused -> LocalFileStates.PAUSED
        LocalFileState.WaitingWifi -> LocalFileStates.WAITING_WIFI
        LocalFileState.Failed -> LocalFileStates.FAILED
        LocalFileState.Done -> LocalFileStates.DONE
    }

internal fun BookSummaryRow.toSummary(): BookSummary =
    BookSummary(
        id = id,
        workId = workId,
        type = BookType.fromWire(type),
        title = title,
        author = author,
        series = series,
        coverVersion = coverVersion,
        format = format,
        hasFile = hasFile,
        downloaded = downloaded,
        readingStatus = ReadingStatus.fromWire(readingStatus),
        progressPercent = progressPercent,
        location = location,
        lastReadAtMillis = lastReadAtMillis,
        favourite = favourite,
        rating = rating,
        finishedAtMillis = finishedAtMillis,
        pageCount = pageCount,
        personalReview = personalReview,
        editionRating = editionRating,
        editionReview = editionReview,
        publisher = publisher,
        placeOfPublication = placeOfPublication,
        isbn = isbn,
        asin = asin,
        edition = edition,
        editor = editor,
        translator = translator,
        categories = categories,
        firstPublished = firstPublished,
        editionDescription = editionDescription,
        editionSubtitle = editionSubtitle,
        duration = duration,
        narrator = narrator,
    )

internal fun BookSearchRow.toSummary(): BookSummary =
    BookSummary(
        id = id,
        workId = workId,
        type = BookType.fromWire(type),
        title = title,
        author = author,
        series = series,
        coverVersion = coverVersion,
        format = format,
        hasFile = hasFile,
        downloaded = downloaded,
        readingStatus = ReadingStatus.fromWire(readingStatus),
        progressPercent = progressPercent,
        location = location,
        lastReadAtMillis = lastReadAtMillis,
        favourite = favourite,
        rating = rating,
    )

internal fun BookEntity.fileFingerprint(): String? = fileFingerprintOf(fileEtag, fileSize, fileHash, fileUpdatedAt)

internal fun BookEntity.toBook(): Book =
    Book(
        id = id,
        workId = workId,
        type = BookType.fromWire(type),
        title = title,
        author = author,
        subtitle = subtitle,
        series = series,
        volume = volume,
        language = language,
        published = published,
        description = description,
        format = format,
        hasFile = hasFile,
        coverVersion = coverVersion,
        rating = rating,
        favourite = favourite,
        readingStatus = ReadingStatus.fromWire(readingStatus),
        progressPercent = progressPercent,
        location = location,
        lastReadAtMillis = lastReadAtMillis,
        finishedAtMillis = finishedAtMillis,
        duration = duration,
        narrator = narrator,
        fileEtag = fileEtag,
        fileSize = fileSize,
        fileHash = fileHash,
        fileUpdatedAt = fileUpdatedAt,
        mediaType = mediaType,
        durationSeconds = durationSeconds,
        tracks = decodeAudioTracks(tracksJson),
        chapters = decodeAudioChapters(chaptersJson),
        pageCount = pageCount,
        personalReview = personalReview,
        editionRating = editionRating,
        editionReview = editionReview,
        publisher = publisher,
        placeOfPublication = placeOfPublication,
        isbn = isbn,
        asin = asin,
        edition = edition,
        editor = editor,
        translator = translator,
        categories = categories,
        firstPublished = firstPublished,
        editionDescription = editionDescription,
        editionSubtitle = editionSubtitle,
    )

internal fun BookEntity.toSummary(): BookSummary =
    BookSummary(
        id = id,
        workId = workId,
        type = BookType.fromWire(type),
        title = title,
        author = author,
        series = series,
        coverVersion = coverVersion,
        format = format,
        hasFile = hasFile,
        downloaded = false,
        readingStatus = ReadingStatus.fromWire(readingStatus),
        progressPercent = progressPercent,
        location = location,
        lastReadAtMillis = lastReadAtMillis,
        favourite = favourite,
        rating = rating,
        finishedAtMillis = finishedAtMillis,
        pageCount = pageCount,
        personalReview = personalReview,
        editionRating = editionRating,
        editionReview = editionReview,
        publisher = publisher,
        placeOfPublication = placeOfPublication,
        isbn = isbn,
        asin = asin,
        edition = edition,
        editor = editor,
        translator = translator,
        categories = categories,
        firstPublished = firstPublished,
        editionDescription = editionDescription,
        editionSubtitle = editionSubtitle,
        duration = duration,
        narrator = narrator,
    )

/**
 * Builds the book row from the merged local progress when there is one, so
 * the row always matches the progress row after a sync (including a direct
 * server apply, an offered remote position and an unread reset).
 */
internal fun LibraryBookDto.toEntity(localProgress: ProgressEntity?): BookEntity {
    val wireLastRead = IsoTime.parseOrNull(lastReadAt)
    val wireFinished = IsoTime.parseOrNull(finishedAt)
    val status = localProgress?.readingStatus ?: readingStatus
    val parsedStatus = ReadingStatus.fromWire(status)
    val localUnread = localProgress != null && parsedStatus == ReadingStatus.Unread
    val percent =
        if (localProgress != null) {
            if (localUnread) 0.0 else localProgress.percent
        } else {
            progressPercent.toDouble()
        }
    val locationValue =
        if (localProgress != null) {
            if (localUnread) null else localProgress.locator.ifEmpty { null }
        } else {
            location?.ifEmpty { null }
        }
    val lastReadValue =
        if (localProgress != null) {
            if (localUnread) null else localProgress.updatedAtMillis
        } else {
            wireLastRead
        }
    val finishedValue =
        if (localProgress != null) {
            if (parsedStatus == ReadingStatus.Finished) wireFinished ?: localProgress.updatedAtMillis else null
        } else {
            wireFinished
        }
    return BookEntity(
        id = id,
        workId = workId,
        type = type,
        title = title,
        author = author,
        subtitle = subtitle,
        series = series,
        volume = volume,
        language = language,
        published = published,
        description = description,
        format = format,
        hasFile = hasFile,
        coverVersion = coverVersion,
        rating = rating,
        favourite = favourite,
        readingStatus = status,
        progressPercent = percent,
        location = locationValue,
        lastReadAtMillis = lastReadValue,
        finishedAtMillis = finishedValue,
        duration = duration,
        narrator = narrator,
        fileEtag = fileEtag,
        fileSize = fileSize,
        fileHash = fileHash,
        fileUpdatedAt = fileUpdatedAt,
        mediaType = mediaType ?: "audiobook".takeIf { type == "audiobook" },
        durationSeconds = durationSeconds,
        pageCount = pageCount,
        personalReview = personalReview,
        editionRating = editionRating,
        editionReview = editionReview,
        publisher = publisher,
        placeOfPublication = placeOfPublication,
        isbn = isbn,
        asin = asin,
        edition = edition,
        editor = editor,
        translator = translator,
        categories = categories,
        firstPublished = firstPublished,
        editionDescription = editionDescription,
        editionSubtitle = editionSubtitle,
        tracksJson =
            encodeAudioTracks(
                tracks.orEmpty().map { track ->
                    AudioTrack(
                        index = track.index,
                        title = track.title,
                        durationSeconds = track.durationSeconds,
                        startOffsetSeconds = track.startOffsetSeconds,
                        sizeBytes = track.sizeBytes,
                        mimeType = track.mimeType,
                        etag = track.etag,
                    )
                },
            ),
        chaptersJson =
            encodeAudioChapters(
                chapters.orEmpty().map { chapter ->
                    AudioChapter(
                        title = chapter.title,
                        startSeconds = chapter.startSeconds,
                        endSeconds = chapter.endSeconds,
                    )
                },
            ),
    )
}

internal fun LibraryBookDto.toEntity(): BookEntity = toEntity(localProgress = null)

internal fun CollectionEntity.toCollection(): Collection = Collection(id, name, parentId)

internal fun WriteFailureEntity.toModel(): LibraryWriteFailure? {
    val kind = LibraryWriteKind.fromWire(kind) ?: return null
    return LibraryWriteFailure(
        kind = kind,
        entityId = entityId,
        status = status,
        message = message,
        failedAtMillis = failedAtMillis,
    )
}

private fun String?.cleared(): String? = this?.takeIf { it.isNotEmpty() }

/** Applies every field named in [patch] to this row; work-wide fields included. */
internal fun BookEntity.withBookPatch(
    patch: BookPatch,
    nowMillis: Long,
): BookEntity {
    val updated = this
    val clearedFinishedAt =
        when {
            patch.finishedAtMillis != null -> patch.finishedAtMillis
            patch.isFinished == false -> null
            patch.isFinished == true -> finishedAtMillis ?: nowMillis
            else -> finishedAtMillis
        }
    return updated.copy(
        title = patch.title ?: title,
        author = patch.author.clearedOrKeep(author),
        subtitle = patch.subtitle.clearedOrKeep(subtitle),
        series = patch.series.clearedOrKeep(series),
        volume = patch.volume.clearedOrKeep(volume),
        language = patch.language.clearedOrKeep(language),
        published = patch.publishedDate.clearedOrKeep(published),
        description = patch.description.clearedOrKeep(description),
        narrator = patch.narrator.clearedOrKeep(narrator),
        rating = patch.rating?.coerceIn(0, 5) ?: rating,
        favourite = patch.favourite ?: favourite,
        finishedAtMillis = clearedFinishedAt,
        pageCount = patch.pageCount ?: pageCount,
        personalReview = patch.personalReview.clearedOrKeep(personalReview),
        editionRating = patch.editionRating?.coerceIn(0, 5) ?: editionRating,
        editionReview = patch.editionReview.clearedOrKeep(editionReview),
        publisher = patch.publisher.clearedOrKeep(publisher),
        placeOfPublication = patch.placeOfPublication.clearedOrKeep(placeOfPublication),
        isbn = patch.isbn.clearedOrKeep(isbn),
        asin = patch.asin.clearedOrKeep(asin),
        edition = patch.edition.clearedOrKeep(edition),
        editor = patch.editor.clearedOrKeep(editor),
        translator = patch.translator.clearedOrKeep(translator),
        categories = patch.categories.clearedOrKeep(categories),
        firstPublished = patch.firstPublished.clearedOrKeep(firstPublished),
        editionDescription = patch.editionDescription.clearedOrKeep(editionDescription),
        editionSubtitle = patch.editionSubtitle.clearedOrKeep(editionSubtitle),
    )
}

/** Applies only the work-wide fields of [patch] (rating, favourite, review). */
internal fun BookEntity.withWorkPatch(patch: BookPatch): BookEntity =
    copy(
        rating = patch.rating?.coerceIn(0, 5) ?: rating,
        favourite = patch.favourite ?: favourite,
        personalReview = if (patch.personalReview != null) patch.personalReview.cleared() else personalReview,
    )

private fun String?.clearedOrKeep(existing: String?): String? = if (this == null) existing else this.takeIf { it.isNotEmpty() }

internal fun AnnotationWithTopics.toAnnotation(): Annotation = annotation.toAnnotation(topicLinks.map { it.topicId })

internal fun AnnotationEntity.toAnnotation(topicIds: List<String>): Annotation =
    Annotation(
        id = id,
        bookId = bookId,
        kind = AnnotationKind.fromWire(kind),
        selectedText = selectedText,
        content = content,
        highlightColour = highlightColour,
        cfiRange = cfiRange,
        sourceAnchorKind = sourceAnchorKind,
        sourceAnchorValue = sourceAnchorValue,
        contextBefore = contextBefore,
        contextAfter = contextAfter,
        passageTitle = passageTitle,
        passageEnd = passageEnd,
        clipStartSeconds = clipStartSeconds,
        clipEndSeconds = clipEndSeconds,
        topicIds = topicIds.sorted(),
        placedState = parsePlacedState(placedState),
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis,
        deletedAtMillis = deletedAtMillis,
    )

internal fun AnnotationDto.toEntity(): AnnotationEntity {
    val created = IsoTime.parseOrNull(createdAt) ?: IsoTime.parseOrNull(updatedAt) ?: 0L
    val updated = IsoTime.parseOrNull(updatedAt) ?: created
    val rawAnchorKind = sourceAnchorKind?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: "unknown"
    val audioAnchor = AudioAnchorKind.isAudio(rawAnchorKind)
    val clipStart =
        clipStartSeconds ?: startSeconds ?: if (audioAnchor) parseAudioSeconds(sourceAnchorValue) else null
    val clipEnd =
        clipEndSeconds ?: endSeconds ?: if (audioAnchor) parseAudioSeconds(passageEnd) else null
    val anchorKind =
        if (AudioAnchorKind.isAudio(rawAnchorKind) && clipStart != null && clipEnd != null) {
            AudioAnchorKind.CLIP
        } else {
            rawAnchorKind
        }
    val startValue =
        sourceAnchorValue ?: clipStart?.let { formatAudioSeconds(it) }
    val endValue =
        passageEnd ?: clipEnd?.let { formatAudioSeconds(it) }
    return AnnotationEntity(
        id = noteId,
        bookId = bookId,
        kind = AnnotationKind.fromWire(kind).wire,
        selectedText = selectedText,
        content = content ?: "",
        highlightColour = highlightColour,
        cfiRange = cfiRange,
        sourceAnchorKind = anchorKind,
        sourceAnchorValue = startValue,
        contextBefore = contextBefore,
        contextAfter = contextAfter,
        passageTitle = passageTitle,
        passageEnd = endValue,
        clipStartSeconds = clipStart,
        clipEndSeconds = clipEnd,
        placedState = wirePlacedStateFor(cfiRange, anchorKind, startValue, selectedText),
        createdAtMillis = created,
        updatedAtMillis = updated,
        deletedAtMillis = IsoTime.parseOrNull(deletedAt),
        serverUpdatedAtMillis = updated,
    )
}

internal fun TopicEntity.toTopic(): Topic =
    Topic(
        id = id,
        name = name,
        normalizedName = normalizedName,
        description = description,
        kindId = kindId,
        kindSource = kindSource,
    )

internal fun TopicKindEntity.toTopicKind(): TopicKind =
    TopicKind(
        id = id,
        name = name,
        normalizedName = normalizedName,
        colorKey = colorKey,
        sortOrder = sortOrder,
    )

internal fun LocalFileInfo.toEntity(): LocalFileEntity =
    LocalFileEntity(
        bookId = bookId,
        state = state.toWire(),
        bytes = bytes,
        totalBytes = totalBytes,
        version = version,
        etag = etag,
        localPath = localPath,
        failureReason = failureReason,
        updatedAtMillis = updatedAtMillis,
        partialPath = partialPath,
        needsRefresh = needsRefresh,
    )

internal fun LocalFileEntity.toInfo(): LocalFileInfo =
    LocalFileInfo(
        bookId = bookId,
        state = parseLocalFileState(state),
        bytes = bytes,
        totalBytes = totalBytes,
        version = version,
        etag = etag,
        localPath = localPath,
        failureReason = failureReason,
        updatedAtMillis = updatedAtMillis,
        partialPath = partialPath,
        needsRefresh = needsRefresh,
    )

internal fun LocalFileWithBookRow.toDownloadedBook(): DownloadedBook =
    DownloadedBook(
        bookId = bookId,
        title = title,
        author = author,
        coverVersion = coverVersion,
        type = BookType.fromWire(type),
        format = format,
        file =
            LocalFileInfo(
                bookId = bookId,
                state = parseLocalFileState(state),
                bytes = bytes,
                totalBytes = totalBytes,
                version = version,
                etag = etag,
                localPath = localPath,
                failureReason = failureReason,
                updatedAtMillis = updatedAtMillis,
                partialPath = partialPath,
                needsRefresh = needsRefresh,
            ),
    )

internal fun LocalTrackInfo.toEntity(): LocalTrackEntity =
    LocalTrackEntity(
        bookId = bookId,
        trackIndex = trackIndex,
        state = state.toWire(),
        bytes = bytes,
        totalBytes = totalBytes,
        etag = etag,
        localPath = localPath,
        failureReason = failureReason,
        updatedAtMillis = updatedAtMillis,
        partialPath = partialPath,
        mimeType = mimeType,
        durationSeconds = durationSeconds,
        title = title,
        startOffsetSeconds = startOffsetSeconds,
    )

internal fun LocalTrackEntity.toInfo(): LocalTrackInfo =
    LocalTrackInfo(
        bookId = bookId,
        trackIndex = trackIndex,
        state = parseLocalFileState(state),
        bytes = bytes,
        totalBytes = totalBytes,
        etag = etag,
        localPath = localPath,
        failureReason = failureReason,
        updatedAtMillis = updatedAtMillis,
        partialPath = partialPath,
        mimeType = mimeType,
        durationSeconds = durationSeconds,
        title = title,
        startOffsetSeconds = startOffsetSeconds,
    )

internal fun BookCollectionLinkRow.toDownloadedCollectionLink(): DownloadedCollectionLink =
    DownloadedCollectionLink(collectionId = collectionId, bookId = bookId)

internal fun ProgressEntity.toState(): ProgressState {
    val remote =
        if (remoteUpdatedAtMillis != null) {
            RemotePosition(
                locator = remoteLocator.orEmpty(),
                percent = remotePercent ?: 0.0,
                readingStatus = ReadingStatus.fromWire(remoteReadingStatus),
                updatedAtMillis = remoteUpdatedAtMillis,
            )
        } else {
            null
        }
    return ProgressState(
        bookId = bookId,
        locator = locator,
        percent = percent,
        readingStatus = ReadingStatus.fromWire(readingStatus),
        updatedAtMillis = updatedAtMillis,
        remotePosition = remote,
        positionSeconds = positionSeconds ?: parseAudioSeconds(locator),
        playbackRate = playbackRate,
        reopenPending = reopenPending,
    )
}

internal fun encodeLibraryBookIds(ids: List<String>): String = ids.joinToString(",")

internal fun decodeLibraryBookIds(csv: String): List<String> = if (csv.isEmpty()) emptyList() else csv.split(',')

internal fun LibraryPageEntity.bookIds(): List<String> = decodeLibraryBookIds(bookIdsCsv)
