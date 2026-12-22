package page.nostos.shared.sync

import page.nostos.shared.protocol.AnnotationDto
import page.nostos.shared.protocol.ProgressEntryDto
import page.nostos.shared.protocol.TopicDto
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

internal fun AnnotationEntity.toWire(topicIds: List<String>): AnnotationDto =
    AnnotationDto(
        noteId = id,
        bookId = bookId,
        kind = kind,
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
        topicIds = topicIds,
        createdAt = IsoTime.formatUtc(createdAtMillis),
        updatedAt = IsoTime.formatUtc(updatedAtMillis),
        baseUpdatedAt = serverUpdatedAtMillis?.let { IsoTime.formatUtc(it) },
        deletedAt = deletedAtMillis?.let { IsoTime.formatUtc(it) },
    )

internal fun ProgressEntity.toWire(): ProgressEntryDto =
    ProgressEntryDto(
        bookId = bookId,
        locator = locator,
        percent = percent,
        readingStatus = readingStatus,
        updatedAt = IsoTime.formatUtc(updatedAtMillis),
    )
