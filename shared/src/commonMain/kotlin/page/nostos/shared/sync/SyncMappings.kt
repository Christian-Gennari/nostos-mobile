package page.nostos.shared.sync

import page.nostos.shared.protocol.AnnotationDto
import page.nostos.shared.protocol.ProgressEntryDto
import page.nostos.shared.protocol.TopicDto
import page.nostos.shared.repository.AudioAnchorKind
import page.nostos.shared.repository.formatAudioSeconds
import page.nostos.shared.repository.parseAudioSeconds
import page.nostos.shared.store.AnnotationEntity
import page.nostos.shared.store.ProgressEntity
import page.nostos.shared.store.TopicEntity
import page.nostos.shared.util.IsoTime

internal fun TopicEntity.toWire(): TopicDto =
    TopicDto(
        topicId = id,
        name = name,
        normalizedName = normalizedName,
        description = description,
        kindId = kindId,
        kindSource = kindSource,
        updatedAt = IsoTime.formatUtc(updatedAtMillis),
        deleted = deletedAtMillis != null,
    )

internal fun AnnotationEntity.toWire(
    topicIds: List<String>,
    captureSource: String? = null,
): AnnotationDto {
    val audio = AudioAnchorKind.isAudio(sourceAnchorKind)
    val hasClipEnd = clipEndSeconds != null || !passageEnd.isNullOrBlank()
    val clipStart =
        clipStartSeconds ?: if (audio && hasClipEnd) parseAudioSeconds(sourceAnchorValue) else null
    val clipEnd =
        clipEndSeconds ?: if (audio && hasClipEnd) parseAudioSeconds(passageEnd) else null
    val clip = clipStart != null && clipEnd != null
    return AnnotationDto(
        noteId = id,
        bookId = bookId,
        kind = kind,
        selectedText = selectedText,
        content = content,
        highlightColour = highlightColour,
        cfiRange = cfiRange,
        sourceAnchorKind =
            if (clip) {
                AudioAnchorKind.CLIP
            } else {
                canonicalAnchorKind(sourceAnchorKind)
            },
        sourceAnchorValue = sourceAnchorValue ?: clipStart?.let { formatAudioSeconds(it) },
        contextBefore = contextBefore,
        contextAfter = contextAfter,
        passageTitle = passageTitle,
        passageEnd = passageEnd ?: clipEnd?.let { formatAudioSeconds(it) },
        clipStartSeconds = clipStart,
        clipEndSeconds = clipEnd,
        startSeconds = clipStart,
        endSeconds = clipEnd,
        topicIds = topicIds,
        createdAt = IsoTime.formatUtc(createdAtMillis),
        updatedAt = IsoTime.formatUtc(updatedAtMillis),
        baseUpdatedAt = serverUpdatedAtMillis?.let { IsoTime.formatUtc(it) },
        deletedAt = deletedAtMillis?.let { IsoTime.formatUtc(it) },
        captureSource = captureSource,
    )
}

/** The server and web call a paper book's note anchor `physical_page`; older local rows say `page`. */
internal fun canonicalAnchorKind(raw: String): String =
    when (raw.trim().lowercase()) {
        "page", "paper_page" -> "physical_page"
        else -> raw
    }

internal fun ProgressEntity.toWire(): ProgressEntryDto =
    ProgressEntryDto(
        bookId = bookId,
        locator = locator,
        percent = percent,
        readingStatus = readingStatus,
        updatedAt = IsoTime.formatUtc(updatedAtMillis),
        positionSeconds = positionSeconds ?: parseAudioSeconds(locator),
        audioSeconds = positionSeconds ?: parseAudioSeconds(locator),
        playbackRate = playbackRate,
        reopen = if (reopenPending) true else null,
    )
