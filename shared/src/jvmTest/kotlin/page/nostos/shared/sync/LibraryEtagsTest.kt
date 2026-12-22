package page.nostos.shared.sync

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import page.nostos.shared.protocol.CollectionsResult
import page.nostos.shared.protocol.LibraryPageResult
import page.nostos.shared.protocol.NostosApi
import page.nostos.shared.store.writeTransaction
import page.nostos.shared.support.FakeBook
import page.nostos.shared.support.FakeCollection
import page.nostos.shared.support.FakeNostosServer
import page.nostos.shared.support.MutableClock
import page.nostos.shared.support.TestDevice
import page.nostos.shared.support.createTestDevice
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class LibraryEtagsTest {
    private fun bookId(index: Int): String = "019b6f3e-4444-7000-8000-${index.toString().padStart(12, '0')}"

    private suspend fun syncOk(device: TestDevice): SyncResult.Success {
        val result = device.engine.syncNow()
        assertIs<SyncResult.Success>(result, "expected success, got $result")
        return result
    }

    private fun exchangesFor(
        server: FakeNostosServer,
        path: String,
    ): List<Pair<page.nostos.shared.support.FakeRequest, page.nostos.shared.support.FakeResponse>> =
        server.requestLog.indices
            .filter { server.requestLog[it].path == path }
            .map { server.requestLog[it] to server.responseLog[it] }

    @Test
    fun oneChangedBookInAThousandDownloadsOnePageAndTheRestAnswer304(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            repeat(1000) { index ->
                server.addBook(
                    FakeBook(
                        id = bookId(index),
                        title = "Public Domain Book $index",
                        author = "Author ${index % 13}",
                        collectionIds = if (index % 10 == 0) listOf("c1") else emptyList(),
                    ),
                )
            }
            server.addCollection(FakeCollection("c1", "Stoicism"))
            val device = createTestDevice(server, clock)
            syncOk(device)
            assertEquals(
                5,
                device.database
                    .libraryPageDao()
                    .getAll()
                    .size,
                "1,000 books at 200 per page",
            )

            server.resetRequestLog()
            server.setServerProgress(
                bookId(42),
                "epubcfi(/6/2!/4/2,/1:0)",
                percent = 25,
                lastReadAt = clock.nowMillis(),
                readingStatus = "reading",
            )
            syncOk(device)

            val library = exchangesFor(server, "/mobile/v1/library")
            assertEquals(5, library.size, "all five pages are checked")
            assertEquals(1, library.count { it.second.status == 200 }, "only the changed page downloads")
            assertEquals(4, library.count { it.second.status == 304 }, "unchanged pages answer 304")
            assertTrue(library.filter { it.second.status == 304 }.all { it.second.body.isEmpty() })
            assertTrue(library.all { it.second.headers.containsKey("ETag") })
            assertTrue(library.all { it.second.headers.containsKey("X-Nostos-Revision") })
            assertTrue(
                library.all { it.second.headers["ETag"]!!.matches(Regex("\"[A-Za-z0-9_-]{43}\"")) },
                "strong base64url ETags",
            )

            val collections = exchangesFor(server, "/mobile/v1/collections")
            assertEquals(1, collections.size)
            assertEquals(304, collections.single().second.status)
            assertEquals(
                "c1",
                device.library
                    .observeCollections()
                    .first()
                    .single()
                    .id,
            )

            val books = device.library.observeLibrary(limit = 1000).first()
            assertEquals(1000, books.size)
            assertEquals(25.0, books.single { it.id == bookId(42) }.progressPercent)
            assertEquals(
                "Stoicism",
                device.library
                    .observeBookDetail(bookId(10))
                    .first()!!
                    .collections
                    .single()
                    .name,
            )
            device.close()
        }

    @Test
    fun bookMovedOverPageBorderByInsertOrDeleteIsNeitherLostNorDoubled(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            for (index in 1..400) {
                server.addBook(FakeBook(id = bookId(index), title = "Book $index"))
            }
            server.addCollection(FakeCollection("c1", "Shelf"))
            val device = createTestDevice(server, clock)
            syncOk(device)
            assertEquals(
                400,
                device.library
                    .observeLibrary(limit = 1000)
                    .first()
                    .size,
            )

            // Insert before the first book: every page border moves.
            val inserted = FakeBook(id = bookId(0), title = "Inserted First")
            server.addBook(inserted)
            server.resetRequestLog()
            syncOk(device)
            var localIds =
                device.library
                    .observeLibrary(limit = 1000)
                    .first()
                    .map { it.id }
            assertEquals(401, localIds.size)
            assertEquals(401, localIds.toSet().size, "no book is doubled")
            assertEquals(server.bookIds(), localIds.toSet(), "no book is lost")
            val insertedPages = exchangesFor(server, "/mobile/v1/library")
            assertEquals(listOf(200, 200, 200), insertedPages.map { it.second.status })
            assertEquals(
                setOf("" to 200, bookId(199) to 200, bookId(399) to 200),
                device.database
                    .libraryPageDao()
                    .getAll()
                    .map { it.afterKey to it.pageLimit }
                    .toSet(),
                "the old page chain tags were cleared",
            )

            // Delete inside the first page: the next page's first book moves across the border.
            server.deleteBook(bookId(100))
            server.resetRequestLog()
            syncOk(device)
            localIds =
                device.library
                    .observeLibrary(limit = 1000)
                    .first()
                    .map { it.id }
            assertEquals(400, localIds.size)
            assertEquals(400, localIds.toSet().size, "no book is doubled after delete")
            assertEquals(server.bookIds(), localIds.toSet(), "no book is lost after delete")
            assertTrue(bookId(100) !in localIds)
            assertEquals(
                setOf("" to 200, bookId(200) to 200),
                device.database
                    .libraryPageDao()
                    .getAll()
                    .map { it.afterKey to it.pageLimit }
                    .toSet(),
            )

            // Insert at the tail of a full last page: first page is 304, the chain gains a page.
            val tail = FakeBook(id = bookId(500), title = "Inserted Last")
            server.addBook(tail)
            server.resetRequestLog()
            syncOk(device)
            localIds =
                device.library
                    .observeLibrary(limit = 1000)
                    .first()
                    .map { it.id }
            assertEquals(401, localIds.size)
            assertEquals(401, localIds.toSet().size)
            assertEquals(server.bookIds(), localIds.toSet())
            val tailPages = exchangesFor(server, "/mobile/v1/library")
            assertEquals(listOf(304, 200, 200), tailPages.map { it.second.status })
            assertEquals(
                setOf("" to 200, bookId(200) to 200, bookId(400) to 200),
                device.database
                    .libraryPageDao()
                    .getAll()
                    .map { it.afterKey to it.pageLimit }
                    .toSet(),
            )
            device.close()
        }

    @Test
    fun removedBookIsRemovedWhenAllPagesWere304ExceptOne(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            for (index in 1..250) {
                server.addBook(FakeBook(id = bookId(index), title = "Book $index"))
            }
            val device = createTestDevice(server, clock)
            syncOk(device)
            assertEquals(
                250,
                device.library
                    .observeLibrary(limit = 1000)
                    .first()
                    .size,
            )

            server.deleteBook(bookId(250))
            server.resetRequestLog()
            syncOk(device)
            val pages = exchangesFor(server, "/mobile/v1/library")
            assertEquals(listOf(304, 200), pages.map { it.second.status })

            val localIds =
                device.library
                    .observeLibrary(limit = 1000)
                    .first()
                    .map { it.id }
            assertEquals(249, localIds.size)
            assertTrue(bookId(250) !in localIds, "the removed book is gone")
            assertEquals(server.bookIds(), localIds.toSet())
            assertTrue(
                device.search
                    .search("Book 250")
                    .books
                    .isEmpty(),
                "search index drops the removed book",
            )
            assertEquals(
                1,
                device.search
                    .search("Book 249")
                    .books.size,
            )
            device.close()
        }

    @Test
    fun rebuiltLocalDatabaseClearsStoredTagsAndRefetchesEveryPage(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            for (index in 1..250) {
                server.addBook(FakeBook(id = bookId(index), title = "Book $index"))
            }
            server.addCollection(FakeCollection("c1", "Shelf"))
            val device = createTestDevice(server, clock)
            syncOk(device)
            assertEquals(
                2,
                device.database
                    .libraryPageDao()
                    .getAll()
                    .size,
            )

            // Simulate a rebuilt library database whose book rows were wiped
            // while the tag rows and the revision cursor survived.
            device.database.writeTransaction {
                for (id in device.database.bookDao().allIds()) {
                    device.database.bookDao().deleteById(id)
                }
            }
            device.database.syncCursorDao().delete(SyncEngine.CURSOR_LIBRARY_REVISION)
            assertTrue(
                device.database
                    .libraryPageDao()
                    .getAll()
                    .isNotEmpty(),
            )

            server.resetRequestLog()
            syncOk(device)
            val pages = exchangesFor(server, "/mobile/v1/library")
            assertEquals(listOf(200, 200), pages.map { it.second.status })
            assertTrue(
                pages.all { it.first.header("if-none-match") == null },
                "stored tags are cleared before asking the server",
            )
            assertEquals(
                2,
                device.database
                    .libraryPageDao()
                    .getAll()
                    .size,
            )
            assertEquals(
                250,
                device.library
                    .observeLibrary(limit = 1000)
                    .first()
                    .size,
            )
            val collections = exchangesFor(server, "/mobile/v1/collections").single()
            assertEquals(200, collections.second.status)
            assertEquals(
                "Shelf",
                device.library
                    .observeCollections()
                    .first()
                    .single()
                    .name,
            )
            device.close()
        }

    @Test
    fun apiParses304WithRevisionHeaderAndSendsIfNoneMatch(): Unit =
        runBlocking {
            var sentIfNoneMatch: String? = null
            val engine =
                MockEngine { request ->
                    sentIfNoneMatch = request.headers[HttpHeaders.IfNoneMatch]
                    respond(
                        content = byteArrayOf(),
                        status = HttpStatusCode.NotModified,
                        headers =
                            io.ktor.http.Headers.build {
                                append(HttpHeaders.ETag, "\"tag-one\"")
                                append(NostosApi.REVISION_HEADER, "rev-7")
                            },
                    )
                }
            val api = NostosApi(baseUrl = "https://nostos.test", engine = engine, tokenProvider = { "token" })
            val page = api.libraryPage(after = "abc", limit = 200, ifNoneMatch = "\"tag-one\"")
            assertEquals("\"tag-one\"", sentIfNoneMatch)
            assertIs<LibraryPageResult.NotModified>(page)
            assertEquals("rev-7", page.revision)
            assertEquals("\"tag-one\"", page.etag)

            val collections =
                api.collections(ifNoneMatch = "\"collections-tag\"")
            assertIs<CollectionsResult.NotModified>(collections)
            assertEquals("\"collections-tag\"", sentIfNoneMatch)
            api.close()
        }
}
