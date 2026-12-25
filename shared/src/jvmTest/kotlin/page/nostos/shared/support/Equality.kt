package page.nostos.shared.support

import kotlinx.coroutines.flow.first
import page.nostos.shared.repository.Annotation
import page.nostos.shared.repository.BookSummary
import page.nostos.shared.repository.Collection
import page.nostos.shared.repository.ProgressState
import page.nostos.shared.repository.ReadingStatus
import page.nostos.shared.repository.Topic
import page.nostos.shared.util.IsoTime
import kotlin.test.assertEquals
import kotlin.test.assertTrue

data class DeviceSnapshot(
    val books: List<BookSummary>,
    val annotations: List<Annotation>,
    val topics: List<Topic>,
    val collections: List<Collection>,
    val progress: Map<String, ProgressState?>,
)

suspend fun TestDevice.snapshot(): DeviceSnapshot {
    val books = library.observeLibrary(limit = 1000).first().sortedBy { it.id }
    val annotations = annotations.observeRecent(limit = 500).first().sortedBy { it.id }
    val topics = topics.observeAll().first().sortedBy { it.id }
    val collections = library.observeCollections().first().sortedBy { it.id }
    val progressStates =
        library
            .observeLibrary(limit = 1000)
            .first()
            .associate { book -> book.id to this.progress.get(book.id) }
    return DeviceSnapshot(books, annotations, topics, collections, progressStates)
}

private fun serverReadingStatus(record: FakeProgress?): ReadingStatus {
    if (record == null || record.lastReadAt == null) return ReadingStatus.Unread
    if (record.finishedAt != null || record.percent >= 100) return ReadingStatus.Finished
    if (record.percent > 0 || !record.locator.isNullOrBlank()) return ReadingStatus.Reading
    return ReadingStatus.Unread
}

suspend fun assertDeviceMatchesServer(
    device: TestDevice,
    server: FakeNostosServer,
) {
    val snapshot = device.snapshot()

    val serverBooks = server.booksSnapshot().sortedBy { it.id }
    assertEquals(serverBooks.map { it.id }, snapshot.books.map { it.id }, "book ids on ${device.name}")
    for (book in serverBooks) {
        val actual = snapshot.books.single { it.id == book.id }
        assertEquals(book.title, actual.title)
        assertEquals(book.author, actual.author)
        assertEquals(book.type, actual.type.wire)
        assertEquals(book.workId ?: book.id, actual.workId)
        assertEquals(book.favourite, actual.favourite)
        assertEquals(book.rating, actual.rating)
        assertEquals(book.hasFile, actual.hasFile)
        assertEquals(book.series, actual.series)
        assertEquals(book.pageCount, actual.pageCount)
        assertEquals(book.personalReview, actual.personalReview)
        assertEquals(book.editionRating, actual.editionRating)
        assertEquals(book.editionReview, actual.editionReview)
        assertEquals(book.publisher, actual.publisher)
        assertEquals(book.placeOfPublication, actual.placeOfPublication)
        assertEquals(book.isbn, actual.isbn)
        assertEquals(book.asin, actual.asin)
        assertEquals(book.edition, actual.edition)
        assertEquals(book.editor, actual.editor)
        assertEquals(book.translator, actual.translator)
        assertEquals(book.categories, actual.categories)
        assertEquals(book.firstPublished, actual.firstPublished)
        assertEquals(book.editionDescription, actual.editionDescription)
        assertEquals(book.editionSubtitle, actual.editionSubtitle)
        val progress = server.progressOf(book.id)
        val expectedStatus = serverReadingStatus(progress)
        assertEquals(expectedStatus, actual.readingStatus, "reading status of ${book.title}")
        assertEquals((progress?.percent ?: 0).toDouble(), actual.progressPercent, "percent of ${book.title}")
        assertEquals(progress?.locator, actual.location, "location of ${book.title}")
        assertEquals(progress?.lastReadAt, actual.lastReadAtMillis, "last read of ${book.title}")
        val actualProgress = snapshot.progress[book.id]
        if (progress?.lastReadAt == null) {
            val unreadState =
                actualProgress == null ||
                    (
                        actualProgress.readingStatus == ReadingStatus.Unread &&
                            actualProgress.percent == 0.0 &&
                            actualProgress.locator.isEmpty() &&
                            actualProgress.remotePosition == null
                    )
            assertTrue(unreadState, "unexpected progress row for ${book.title}")
        } else {
            requireNotNull(actualProgress) { "missing progress row for ${book.title}" }
            assertEquals(progress.locator.orEmpty(), actualProgress.locator, "progress locator of ${book.title}")
            assertEquals(progress.percent.toDouble(), actualProgress.percent, "progress percent of ${book.title}")
            assertEquals(expectedStatus, actualProgress.readingStatus, "progress status of ${book.title}")
            assertEquals(progress.lastReadAt, actualProgress.updatedAtMillis, "progress time of ${book.title}")
        }
    }

    val serverCollections = server.collectionsSnapshot().sortedBy { it.id }
    assertEquals(
        serverCollections.map { Collection(it.id, it.name, it.parentId) },
        snapshot.collections,
        "collections on ${device.name}",
    )

    val serverTopics = server.topicsSnapshot().sortedBy { it.id }
    assertEquals(
        serverTopics.map { Topic(it.id, it.name, it.normalizedName, it.description, it.kindId, it.kindSource) },
        snapshot.topics,
        "topics on ${device.name}",
    )

    val liveIds = server.notesSnapshot().map { it.id }.toSet()
    val serverNotes =
        server
            .notesSnapshot()
            .sortedBy { it.id }
            .map { note ->
                Annotation(
                    id = note.id,
                    bookId = note.bookId,
                    kind =
                        page.nostos.shared.repository.AnnotationKind
                            .fromWire(note.kind),
                    selectedText = note.selectedText,
                    content = note.content,
                    highlightColour = note.highlightColour,
                    cfiRange = note.cfiRange,
                    sourceAnchorKind = note.sourceAnchorKind,
                    sourceAnchorValue = note.sourceAnchorValue,
                    contextBefore = null,
                    contextAfter = null,
                    passageTitle = note.passageTitle,
                    passageEnd = note.passageEnd,
                    topicIds = note.topicIds.toList().sorted(),
                    placedState = snapshot.annotations.firstOrNull { it.id == note.id }?.placedState ?: error("missing note ${note.id}"),
                    createdAtMillis = note.createdAt,
                    updatedAtMillis = note.updatedAt,
                    deletedAtMillis = null,
                )
            }
    assertEquals(serverNotes, snapshot.annotations, "annotations on ${device.name}")
    assertTrue(snapshot.annotations.none { it.id in liveIds && it.deletedAtMillis != null })
    for (tombstone in server.noteTombstonesSnapshot()) {
        assertTrue(snapshot.annotations.none { it.id == tombstone.noteId }, "tombstoned note on ${device.name}")
        assertTrue(device.annotations.get(tombstone.noteId) == null, "tombstoned note get on ${device.name}")
    }
}

suspend fun assertDevicesEqual(
    first: TestDevice,
    second: TestDevice,
) {
    val a = first.snapshot()
    val b = second.snapshot()
    assertEquals(a.books, b.books, "books differ between ${first.name} and ${second.name}")
    assertEquals(a.collections, b.collections, "collections differ")
    assertEquals(a.topics, b.topics, "topics differ")
    assertEquals(a.annotations, b.annotations, "annotations differ")
    assertEquals(a.progress, b.progress, "progress differs")
    assertEquals(
        a.annotations
            .map { it.id }
            .toSet()
            .size,
        a.annotations.size,
        "duplicate annotation ids",
    )
    assertEquals(
        a.topics
            .map { it.id }
            .toSet()
            .size,
        a.topics.size,
        "duplicate topic ids",
    )
}

fun FakeProgress.formattedTime(): String? = lastReadAt?.let { IsoTime.formatUtc(it) }
