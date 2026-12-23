package page.nostos.shared.store

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import page.nostos.shared.repository.AnnotationDraft
import page.nostos.shared.repository.LocalFileInfo
import page.nostos.shared.repository.LocalFileState
import page.nostos.shared.repository.ReadingStatus
import page.nostos.shared.support.FakeBook
import page.nostos.shared.support.FakeCollection
import page.nostos.shared.support.FakeNostosServer
import page.nostos.shared.support.MutableClock
import page.nostos.shared.support.createTestDevice
import page.nostos.shared.sync.SyncResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class DownloadsStoreTest {
    @Test
    fun serverFileChangeMarksDownloadedBookForRefreshAndKeepsNotesAndProgress(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            val bookId = "019b6f3e-4444-7000-8000-000000000501"
            val book = server.addBook(FakeBook(id = bookId, title = "Changed Book"))
            server.setBookFile(bookId, ByteArray(4000) { (it % 251).toByte() })
            val device = createTestDevice(server, clock)
            assertIs<SyncResult.Success>(device.engine.syncNow())
            val firstBook =
                device.library
                    .observeBookDetail(bookId)
                    .first()!!
                    .book
            val firstFingerprint = firstBook.fileFingerprint
            assertNotNull(firstFingerprint)
            device.library.saveLocalFile(
                LocalFileInfo(
                    bookId = bookId,
                    state = LocalFileState.Done,
                    bytes = 4000,
                    totalBytes = 4000,
                    version = firstFingerprint,
                    etag = firstBook.fileEtag,
                    localPath = "/books/$bookId.epub",
                    updatedAtMillis = clock.nowMillis(),
                ),
            )
            val noteId =
                device.annotations.save(
                    AnnotationDraft(
                        bookId = bookId,
                        selectedText = "A kept quote",
                        content = "A kept note",
                        cfiRange = "epubcfi(/6/2!/4/2,/1:0,/1:6)",
                    ),
                )
            device.progress.save(bookId, "epubcfi(/6/4!/4/2,/1:0)", 42.0, ReadingStatus.Reading)
            val beforeAnnotations = device.database.annotationDao().getAllForBook(bookId)
            val beforeProgress = device.progress.get(bookId)

            // The file changes on the server; the library snapshot updates.
            server.setBookFile(bookId, ByteArray(4500) { (255 - it % 256).toByte() })
            clock.advance(5000)
            assertIs<SyncResult.Success>(device.engine.syncNow())

            val afterBook =
                device.library
                    .observeBookDetail(bookId)
                    .first()!!
                    .book
            val newFingerprint = afterBook.fileFingerprint
            assertNotNull(newFingerprint)
            assertTrue(firstFingerprint != newFingerprint)
            val localFile = device.library.observeLocalFile(bookId).first()!!
            assertEquals(LocalFileState.Done, localFile.state)
            assertTrue(localFile.needsRefresh, "server change must mark download for refresh")
            assertEquals(newFingerprint, localFile.version)
            assertEquals("/books/$bookId.epub", localFile.localPath)

            // Notes and reading progress are untouched by the refresh mark.
            assertEquals(
                beforeAnnotations.map { it.content to it.selectedText },
                device.database.annotationDao().getAllForBook(bookId).map {
                    it.content to
                        it.selectedText
                },
            )
            assertNotNull(device.database.annotationDao().get(noteId))
            assertEquals(beforeProgress?.percent, device.progress.get(bookId)?.percent)
            assertEquals(beforeProgress?.locator, device.progress.get(bookId)?.locator)
            device.close()
        }

    @Test
    fun unchangedServerFileDoesNotMarkRefreshAndMarkRefreshLeavesOtherTablesAlone(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            val bookId = "019b6f3e-4444-7000-8000-000000000502"
            server.addBook(FakeBook(id = bookId, title = "Steady Book"))
            server.setBookFile(bookId, ByteArray(1200) { 7 })
            val device = createTestDevice(server, clock)
            assertIs<SyncResult.Success>(device.engine.syncNow())
            val fingerprint =
                device.library
                    .observeBookDetail(bookId)
                    .first()!!
                    .book.fileFingerprint
            device.library.saveLocalFile(
                LocalFileInfo(
                    bookId = bookId,
                    state = LocalFileState.Done,
                    bytes = 1200,
                    totalBytes = 1200,
                    version = fingerprint,
                    updatedAtMillis = clock.nowMillis(),
                ),
            )
            clock.advance(1000)
            assertIs<SyncResult.Success>(device.engine.syncNow())
            assertFalse(
                device.library
                    .observeLocalFile(bookId)
                    .first()!!
                    .needsRefresh,
            )

            val db = device.database
            val noteId =
                db
                    .annotationDao()
                    .upsert(
                        AnnotationEntity(
                            id = "019b6f3e-7777-7000-8000-000000000501",
                            bookId = bookId,
                            content = "Kept",
                            createdAtMillis = 1,
                            updatedAtMillis = 2,
                        ),
                    ).let { "019b6f3e-7777-7000-8000-000000000501" }
            db.progressDao().upsert(
                ProgressEntity(
                    bookId = bookId,
                    locator = "epubcfi(/6/2!/4/2,/1:0)",
                    percent = 12.0,
                    readingStatus = ReadingStatus.Reading.wire,
                    updatedAtMillis = 3,
                ),
            )
            db.outboxDao().upsert(OutboxEntity(OutboxKinds.ANNOTATION, noteId, 1, 4))
            assertEquals(1, db.localFileDao().markNeedsRefresh(bookId, "new-fingerprint", 5))
            assertTrue(db.localFileDao().get(bookId)!!.needsRefresh)
            assertEquals("Kept", db.annotationDao().get(noteId)?.content)
            assertEquals(12.0, db.progressDao().get(bookId)?.percent)
            assertNotNull(db.outboxDao().get(OutboxKinds.ANNOTATION, noteId))
            device.close()
        }

    @Test
    fun downloadsListJoinsBookMetadataAndCollectionTreeIdsIncludeChildren(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            val parent = server.addCollection(FakeCollection("c-parent", "Parent"))
            val child = server.addCollection(FakeCollection("c-child", "Child", parentId = parent.id))
            val other = server.addCollection(FakeCollection("c-other", "Other"))
            val first =
                server.addBook(
                    FakeBook(
                        id = "019b6f3e-4444-7000-8000-000000000503",
                        title = "First Download",
                        author = "Author One",
                        collectionIds = listOf(parent.id),
                    ),
                )
            val second =
                server.addBook(
                    FakeBook(
                        id = "019b6f3e-4444-7000-8000-000000000504",
                        title = "Second Download",
                        author = "Author Two",
                        collectionIds = listOf(child.id, other.id),
                    ),
                )
            val device = createTestDevice(server, clock)
            assertIs<SyncResult.Success>(device.engine.syncNow())
            device.library.saveLocalFile(
                LocalFileInfo(
                    bookId = first.id,
                    state = LocalFileState.Done,
                    bytes = 100,
                    totalBytes = 100,
                    localPath = "/books/${first.id}.epub",
                ),
            )
            device.library.saveLocalFile(
                LocalFileInfo(
                    bookId = second.id,
                    state = LocalFileState.WaitingWifi,
                    bytes = 40,
                    totalBytes = 1000,
                    partialPath = "/books/${second.id}.part",
                ),
            )
            val downloads = device.library.observeDownloads().first()
            assertEquals(2, downloads.size)
            val downloaded = downloads.first { it.bookId == first.id }
            assertEquals("First Download", downloaded.title)
            assertEquals("Author One", downloaded.author)
            assertEquals(LocalFileState.Done, downloaded.file.state)
            val waiting = downloads.first { it.bookId == second.id }
            assertEquals(LocalFileState.WaitingWifi, waiting.file.state)
            assertEquals(40, waiting.file.bytes)

            val parentIds = device.library.bookIdsForCollection(parent.id)
            assertEquals(setOf(first.id, second.id), parentIds.toSet())
            assertEquals(listOf(second.id), device.library.bookIdsForCollection(child.id))
            assertEquals(listOf(second.id), device.library.bookIdsForCollection(other.id))

            val links = device.library.observeDownloadedCollectionLinks().first()
            assertEquals(listOf(parent.id to first.id), links.map { it.collectionId to it.bookId })
            device.close()
        }
}
