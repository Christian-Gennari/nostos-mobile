package page.nostos.shared.store

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import page.nostos.shared.repository.BookType
import page.nostos.shared.repository.CoverSource
import page.nostos.shared.repository.LibraryFilter
import page.nostos.shared.repository.LibraryRepository
import page.nostos.shared.repository.LibrarySort
import page.nostos.shared.repository.ReadingStatus
import page.nostos.shared.support.newInMemoryDatabase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LibraryWorkGroupingTest {
    private fun book(
        id: String,
        workId: String = id,
        type: String = "ebook",
        title: String = id,
        author: String? = "Author",
        hasFile: Boolean = false,
        readingStatus: String = "unread",
        progressPercent: Double = 0.0,
        location: String? = null,
        lastReadAtMillis: Long? = null,
        finishedAtMillis: Long? = null,
        addedAtMillis: Long = 0,
    ): BookEntity =
        BookEntity(
            id = id,
            workId = workId,
            type = type,
            title = title,
            author = author,
            hasFile = hasFile,
            readingStatus = readingStatus,
            progressPercent = progressPercent,
            location = location,
            lastReadAtMillis = lastReadAtMillis,
            finishedAtMillis = finishedAtMillis,
            addedAtMillis = addedAtMillis,
        )

    private suspend fun NostosDatabase.download(bookId: String) {
        localFileDao().upsert(
            LocalFileEntity(
                bookId = bookId,
                state = LocalFileStates.DONE,
                localPath = "/books/$bookId",
            ),
        )
    }

    @Test
    fun multiEditionWorkCollapsesToOneSummaryAndCountsWorks() =
        runBlocking {
            val db = newInMemoryDatabase()
            try {
                val library = LibraryRepository(db)
                db.bookDao().upsertAll(
                    listOf(
                        book(id = "ebook-1", workId = "work-1", type = "ebook", title = "Middlemarch", hasFile = true),
                        book(id = "audio-1", workId = "work-1", type = "audiobook", title = "Middlemarch Audio", hasFile = true),
                        book(id = "single-1", title = "Moby-Dick", hasFile = true),
                    ),
                )

                val all = library.observeLibrary(sort = LibrarySort.Title).first()
                assertEquals(listOf("ebook-1", "single-1"), all.map { it.id })
                val work = all.first()
                assertEquals(2, work.editionCount)
                assertEquals(listOf(BookType.Ebook, BookType.Audiobook), work.editionTypes)
                val single = all.last()
                assertEquals(1, single.editionCount)
                assertEquals(listOf(BookType.Ebook), single.editionTypes)
                assertEquals(2, library.observeBookCount().first())
            } finally {
                db.close()
            }
        }

    @Test
    fun editionsWithoutACoverBorrowASiblings() =
        runBlocking {
            val db = newInMemoryDatabase()
            try {
                val library = LibraryRepository(db)
                db.bookDao().upsertAll(
                    listOf(
                        book(id = "a-audio", workId = "work-1", type = "audiobook").copy(coverVersion = "square"),
                        book(id = "b-ebook", workId = "work-1").copy(coverVersion = "tall"),
                        book(id = "c-paper", workId = "work-1", type = "physical"),
                        book(id = "d-bare", workId = "work-2"),
                        book(id = "e-bare", workId = "work-2"),
                        book(id = "f-loose", workId = ""),
                        book(id = "g-loose", workId = "").copy(coverVersion = "other"),
                    ),
                )

                assertEquals(
                    mapOf("c-paper" to CoverSource("b-ebook", "tall")),
                    library.observeBorrowedCovers().first(),
                )

                db.bookDao().upsert(book(id = "b-ebook", workId = "work-1"))
                assertEquals(
                    mapOf(
                        "b-ebook" to CoverSource("a-audio", "square"),
                        "c-paper" to CoverSource("a-audio", "square"),
                    ),
                    library.observeBorrowedCovers().first(),
                )
            } finally {
                db.close()
            }
        }

    @Test
    fun primaryEditionPrefersRecentProgressDownloadedFileTypeThenId() =
        runBlocking {
            val db = newInMemoryDatabase()
            try {
                val library = LibraryRepository(db)
                db.bookDao().upsertAll(
                    listOf(
                        book(
                            id = "recent-ebook",
                            workId = "work-recent",
                            type = "ebook",
                            title = "Recent Ebook",
                            hasFile = true,
                            readingStatus = "reading",
                            progressPercent = 90.0,
                        ),
                        book(
                            id = "recent-audio",
                            workId = "work-recent",
                            type = "audiobook",
                            title = "Recent Audio",
                            hasFile = true,
                            readingStatus = "reading",
                            progressPercent = 10.0,
                            lastReadAtMillis = 500L,
                        ),
                        book(
                            id = "progress-ebook",
                            workId = "work-progress",
                            title = "Progress Ebook",
                            progressPercent = 20.0,
                        ),
                        book(
                            id = "progress-audio",
                            workId = "work-progress",
                            type = "audiobook",
                            title = "Progress Audio",
                            progressPercent = 65.0,
                        ),
                        book(
                            id = "download-physical",
                            workId = "work-downloaded",
                            type = "physical",
                            title = "Downloaded Physical",
                        ),
                        book(
                            id = "download-audio",
                            workId = "work-downloaded",
                            type = "audiobook",
                            title = "Downloaded Audio",
                            hasFile = true,
                        ),
                        book(
                            id = "file-ebook",
                            workId = "work-file",
                            title = "File Ebook",
                            hasFile = false,
                        ),
                        book(
                            id = "file-audio",
                            workId = "work-file",
                            type = "audiobook",
                            title = "File Audio",
                            hasFile = true,
                        ),
                        book(
                            id = "type-physical",
                            workId = "work-type",
                            type = "physical",
                            title = "Type Physical",
                        ),
                        book(
                            id = "type-audio",
                            workId = "work-type",
                            type = "audiobook",
                            title = "Type Audio",
                        ),
                        book(
                            id = "type-ebook",
                            workId = "work-type",
                            title = "Type Ebook",
                        ),
                        book(
                            id = "tie-b",
                            workId = "work-tie",
                            title = "Tie B",
                        ),
                        book(
                            id = "tie-a",
                            workId = "work-tie",
                            title = "Tie A",
                        ),
                    ),
                )
                db.download("download-physical")

                val byPrimary = library.observeLibrary(sort = LibrarySort.Title).first().associateBy { it.id }
                assertNotNull(byPrimary["recent-audio"])
                assertNull(byPrimary["recent-ebook"])
                assertEquals(2, byPrimary.getValue("recent-audio").editionCount)
                assertEquals(
                    listOf(BookType.Ebook, BookType.Audiobook),
                    byPrimary.getValue("recent-audio").editionTypes,
                )

                assertNotNull(byPrimary["progress-audio"])
                assertNull(byPrimary["progress-ebook"])
                assertNotNull(byPrimary["download-physical"])
                assertNull(byPrimary["download-audio"])
                assertNotNull(byPrimary["file-audio"])
                assertNull(byPrimary["file-ebook"])
                assertNotNull(byPrimary["type-ebook"])
                assertNull(byPrimary["type-audio"])
                assertNull(byPrimary["type-physical"])
                assertNotNull(byPrimary["tie-a"])
                assertNull(byPrimary["tie-b"])
                assertEquals(2, byPrimary.getValue("tie-a").editionCount)
                assertEquals(listOf(BookType.Ebook), byPrimary.getValue("tie-a").editionTypes)
                assertEquals(6, library.observeBookCount().first())
            } finally {
                db.close()
            }
        }

    @Test
    fun filteringReturnsTheMatchingEditionOfAMultiEditionWork() =
        runBlocking {
            val db = newInMemoryDatabase()
            try {
                val library = LibraryRepository(db)
                db.bookDao().upsertAll(
                    listOf(
                        book(
                            id = "shared-ebook",
                            workId = "work-shared",
                            type = "ebook",
                            title = "Shared Work",
                            readingStatus = "reading",
                            progressPercent = 30.0,
                            lastReadAtMillis = 100L,
                        ),
                        book(
                            id = "shared-audio",
                            workId = "work-shared",
                            type = "audiobook",
                            title = "Shared Work Audio",
                            readingStatus = "unread",
                        ),
                    ),
                )
                db.download("shared-ebook")

                val audiobooks =
                    library.observeLibrary(LibraryFilter(type = BookType.Audiobook)).first()
                assertEquals(listOf("shared-audio"), audiobooks.map { it.id })
                assertEquals(BookType.Audiobook, audiobooks.single().type)
                assertEquals(1, audiobooks.single().editionCount)
                assertEquals(listOf(BookType.Audiobook), audiobooks.single().editionTypes)

                val unread =
                    library.observeLibrary(LibraryFilter(status = ReadingStatus.Unread)).first()
                assertEquals(listOf("shared-audio"), unread.map { it.id })

                val reading =
                    library.observeLibrary(LibraryFilter(status = ReadingStatus.Reading)).first()
                assertEquals(listOf("shared-ebook"), reading.map { it.id })

                val downloaded =
                    library.observeLibrary(LibraryFilter(downloaded = true)).first()
                assertEquals(listOf("shared-ebook"), downloaded.map { it.id })
            } finally {
                db.close()
            }
        }

    @Test
    fun sortingAndPaginationUseWorkLevelValuesAfterGrouping() =
        runBlocking {
            val db = newInMemoryDatabase()
            try {
                val library = LibraryRepository(db)
                db.bookDao().upsertAll(
                    listOf(
                        book(
                            id = "alpha-ebook",
                            workId = "work-alpha",
                            type = "ebook",
                            title = "Zulu Morning",
                            author = "Zed",
                            readingStatus = "reading",
                            progressPercent = 50.0,
                            lastReadAtMillis = 300L,
                            addedAtMillis = 10L,
                        ),
                        book(
                            id = "alpha-audio",
                            workId = "work-alpha",
                            type = "audiobook",
                            title = "Alpha Audio",
                            author = "Amy",
                            addedAtMillis = 500L,
                        ),
                        book(
                            id = "beta",
                            workId = "work-beta",
                            title = "Beta Book",
                            author = "Amy",
                            readingStatus = "reading",
                            lastReadAtMillis = 200L,
                            addedAtMillis = 100L,
                        ),
                        book(
                            id = "gamma",
                            workId = "work-gamma",
                            title = "Gamma Book",
                            author = "Bob",
                            addedAtMillis = 300L,
                        ),
                    ),
                )

                assertEquals(
                    listOf("alpha-ebook", "beta", "gamma"),
                    library.observeLibrary(sort = LibrarySort.Recent).first().map { it.id },
                )
                assertEquals(
                    listOf("alpha-ebook", "gamma", "beta"),
                    library.observeLibrary(sort = LibrarySort.Added).first().map { it.id },
                )
                assertEquals(
                    listOf("beta", "gamma", "alpha-ebook"),
                    library.observeLibrary(sort = LibrarySort.Title).first().map { it.id },
                )
                assertEquals(
                    listOf("beta", "gamma", "alpha-ebook"),
                    library.observeLibrary(sort = LibrarySort.Author).first().map { it.id },
                )

                assertEquals(
                    listOf("beta"),
                    library.observeLibrary(sort = LibrarySort.Recent, limit = 1, offset = 1).first().map { it.id },
                )
                assertEquals(
                    listOf("gamma"),
                    library.observeLibrary(sort = LibrarySort.Recent, limit = 1, offset = 2).first().map { it.id },
                )
                assertEquals(
                    listOf("alpha-ebook", "beta"),
                    library.observeLibrary(sort = LibrarySort.Recent, limit = 2).first().map { it.id },
                )
            } finally {
                db.close()
            }
        }

    @Test
    fun titleTiesBreakByIdAndBlankWorkIdsStaySeparate() =
        runBlocking {
            val db = newInMemoryDatabase()
            try {
                val library = LibraryRepository(db)
                db.bookDao().upsertAll(
                    listOf(
                        book(id = "blank-b", workId = "", title = "Same"),
                        book(id = "blank-a", workId = "", title = "Same"),
                        book(id = "work-b", workId = "work-b", title = "Same"),
                        book(id = "work-a", workId = "work-a", title = "Same"),
                    ),
                )

                val sorted = library.observeLibrary(sort = LibrarySort.Title).first()
                assertEquals(listOf("blank-a", "blank-b", "work-a", "work-b"), sorted.map { it.id })
                assertEquals(4, library.observeBookCount().first())
                assertEquals(true, sorted.all { it.editionCount == 1 })
            } finally {
                db.close()
            }
        }

    @Test
    fun homeDeskDeduplicatesOpenEditionsByWorkAndKeepsMostRecentlyRead() =
        runBlocking {
            val db = newInMemoryDatabase()
            try {
                val library = LibraryRepository(db)
                db.bookDao().upsertAll(
                    listOf(
                        book(
                            id = "w-ebook",
                            workId = "work-w",
                            type = "ebook",
                            title = "Work W Ebook",
                            readingStatus = "reading",
                            progressPercent = 10.0,
                            lastReadAtMillis = 290L,
                        ),
                        book(
                            id = "w-audio",
                            workId = "work-w",
                            type = "audiobook",
                            title = "Work W Audio",
                            readingStatus = "reading",
                            progressPercent = 40.0,
                            lastReadAtMillis = 300L,
                        ),
                        book(
                            id = "b-single",
                            workId = "work-b",
                            title = "Work B",
                            readingStatus = "reading",
                            progressPercent = 20.0,
                            lastReadAtMillis = 280L,
                        ),
                        book(
                            id = "c-single",
                            workId = "work-c",
                            title = "Work C",
                            readingStatus = "reading",
                            progressPercent = 15.0,
                            lastReadAtMillis = 270L,
                        ),
                        book(
                            id = "finished",
                            workId = "work-finished",
                            title = "Finished",
                            readingStatus = "finished",
                            progressPercent = 100.0,
                            lastReadAtMillis = 999L,
                        ),
                    ),
                )

                val desk = library.observeHomeDesk().first()
                assertEquals("w-audio", desk.current?.id)
                assertEquals(2, desk.current?.editionCount)
                assertEquals(listOf(BookType.Ebook, BookType.Audiobook), desk.current?.editionTypes)
                assertEquals(40.0, desk.current?.progressPercent)
                assertEquals(listOf("b-single", "c-single"), desk.open.map { it.id })

                val limited = library.observeHomeDesk(limit = 2).first()
                assertEquals("w-audio", limited.current?.id)
                assertEquals(listOf("b-single"), limited.open.map { it.id })

                val single = library.observeHomeDesk(limit = 1).first()
                assertEquals("w-audio", single.current?.id)
                assertTrue(single.open.isEmpty())
            } finally {
                db.close()
            }
        }

    @Test
    fun observeFinishedBookIdsExcludesUnreadAndReadingAndIncludesFinishedSingleBooks() =
        runBlocking {
            val db = newInMemoryDatabase()
            try {
                val library = LibraryRepository(db)
                db.bookDao().upsertAll(
                    listOf(
                        book(id = "unread-1", readingStatus = "unread"),
                        book(
                            id = "reading-1",
                            readingStatus = "reading",
                            progressPercent = 45.0,
                            lastReadAtMillis = 500L,
                        ),
                        book(
                            id = "finished-status",
                            readingStatus = "finished",
                            progressPercent = 100.0,
                            finishedAtMillis = 1_000L,
                        ),
                        book(
                            id = "finished-timestamp",
                            readingStatus = "reading",
                            finishedAtMillis = 1_200L,
                        ),
                    ),
                )

                assertEquals(
                    setOf("finished-status", "finished-timestamp"),
                    library.observeFinishedBookIds().first(),
                )
            } finally {
                db.close()
            }
        }

    @Test
    fun observeFinishedBookIdsIncludesAllEditionsOfFinishedWork() =
        runBlocking {
            val db = newInMemoryDatabase()
            try {
                val library = LibraryRepository(db)
                db.bookDao().upsertAll(
                    listOf(
                        book(
                            id = "work-ebook",
                            workId = "work-1",
                            type = "ebook",
                            readingStatus = "finished",
                            progressPercent = 100.0,
                            lastReadAtMillis = 1_000L,
                            finishedAtMillis = 1_000L,
                        ),
                        book(
                            id = "work-audio",
                            workId = "work-1",
                            type = "audiobook",
                            readingStatus = "unread",
                        ),
                        book(
                            id = "work-paper",
                            workId = "work-1",
                            type = "physical",
                            readingStatus = "reading",
                            progressPercent = 20.0,
                            lastReadAtMillis = 500L,
                        ),
                        book(id = "other-unread", workId = "work-2", readingStatus = "unread"),
                    ),
                )

                assertEquals(
                    setOf("work-ebook", "work-audio", "work-paper"),
                    library.observeFinishedBookIds().first(),
                )
            } finally {
                db.close()
            }
        }

    @Test
    fun observeFinishedBookIdsExcludesWorkWhenUnfinishedSiblingEditionWasReadMoreRecently() =
        runBlocking {
            val db = newInMemoryDatabase()
            try {
                val library = LibraryRepository(db)
                db.bookDao().upsertAll(
                    listOf(
                        book(
                            id = "reread-finished-ebook",
                            workId = "work-reread-percent",
                            type = "ebook",
                            readingStatus = "finished",
                            progressPercent = 100.0,
                            lastReadAtMillis = 1_000L,
                            finishedAtMillis = 1_000L,
                        ),
                        book(
                            id = "reread-active-audio",
                            workId = "work-reread-percent",
                            type = "audiobook",
                            readingStatus = "reading",
                            progressPercent = 12.0,
                            lastReadAtMillis = 2_000L,
                        ),
                        book(
                            id = "reread-loc-finished",
                            workId = "work-reread-location",
                            type = "ebook",
                            readingStatus = "finished",
                            finishedAtMillis = 1_000L,
                        ),
                        book(
                            id = "reread-loc-active",
                            workId = "work-reread-location",
                            type = "physical",
                            readingStatus = "reading",
                            progressPercent = 0.0,
                            location = "{\"page\":4}",
                            lastReadAtMillis = 2_000L,
                        ),
                    ),
                )

                assertEquals(emptySet(), library.observeFinishedBookIds().first())
            } finally {
                db.close()
            }
        }
}
