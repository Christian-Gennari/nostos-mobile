package page.nostos.shared.sync

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import page.nostos.shared.repository.LibraryFilter
import page.nostos.shared.repository.LibrarySort
import page.nostos.shared.repository.ReadingStatus
import page.nostos.shared.support.FakeBook
import page.nostos.shared.support.FakeCollection
import page.nostos.shared.support.FakeNostosServer
import page.nostos.shared.support.FakeNote
import page.nostos.shared.support.FakeTopic
import page.nostos.shared.support.MutableClock
import page.nostos.shared.support.createTestDevice
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class PerformanceTest {
    private fun bookId(index: Int): String = "019b6f3e-4444-7000-8000-${index.toString().padStart(12, '0')}"

    private fun topicId(index: Int): String = "019b6f3e-1111-7000-8000-${index.toString().padStart(12, '0')}"

    private fun noteId(index: Int): String = "019b6f3e-3333-7000-8000-${index.toString().padStart(12, '0')}"

    @Test
    fun thousandBooksTenThousandAnnotationsFirstSyncEmptySyncAndFastLists(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            repeat(20) { index ->
                server.addCollection(FakeCollection("019b6f3e-6666-7000-8000-${index.toString().padStart(12, '0')}", "Shelf $index"))
            }
            repeat(50) { index ->
                server.addTopic(
                    FakeTopic(
                        id = topicId(index),
                        name = "Topic $index",
                        normalizedName = "TOPIC $index",
                        description = "Description for topic $index",
                    ),
                )
            }
            val types = listOf("ebook", "audiobook", "physical")
            val baseTime = clock.nowMillis()
            for (bookIndex in 0 until 1000) {
                server.addBook(
                    FakeBook(
                        id = bookId(bookIndex),
                        workId =
                            if (bookIndex % 3 ==
                                0
                            ) {
                                "019b6f3e-5555-7000-8000-${(bookIndex / 3).toString().padStart(12, '0')}"
                            } else {
                                null
                            },
                        type = types[bookIndex % types.size],
                        title = "Performance Book $bookIndex",
                        author = "Author ${bookIndex % 37}",
                        series = "Series ${bookIndex % 11}",
                        collectionIds =
                            if (bookIndex % 5 ==
                                0
                            ) {
                                listOf("019b6f3e-6666-7000-8000-${(bookIndex % 20).toString().padStart(12, '0')}")
                            } else {
                                emptyList()
                            },
                        hasFile = bookIndex % 2 == 0,
                    ),
                )
            }
            for (progressIndex in 0 until 50) {
                server.setServerProgress(
                    bookId(progressIndex),
                    "epubcfi(/6/2!/4/2,/1:0)",
                    percent = (progressIndex * 2).coerceAtMost(99),
                    lastReadAt = baseTime + progressIndex * 1000L,
                    readingStatus = "reading",
                )
            }
            for (noteIndex in 0 until 10_000) {
                val bookIndex = noteIndex / 10
                server.addNote(
                    FakeNote(
                        id = noteId(noteIndex),
                        bookId = bookId(bookIndex),
                        kind = if (noteIndex % 7 == 0) "passage" else "note",
                        selectedText = "Highlight $noteIndex in book $bookIndex",
                        content = "Note body $noteIndex with unique token perf$noteIndex",
                        highlightColour = listOf("sage", "amber", "blue", "rose")[noteIndex % 4],
                        cfiRange = "epubcfi(/6/2!/4/2,/1:0,/1:5)",
                        sourceAnchorKind = "epub_cfi",
                        sourceAnchorValue = "epubcfi(/6/2!/4/2,/1:0)",
                        topicIds = mutableSetOf(topicId(noteIndex % 50)),
                        createdAt = baseTime + noteIndex,
                        updatedAt = baseTime + noteIndex,
                    ),
                )
            }

            // Move the server clock past every seeded timestamp, so the first cursor
            // covers all rows and the next sync really is empty.
            clock.advance(60_000)
            val device = createTestDevice(server, clock)
            val firstStart = System.nanoTime()
            val first = device.engine.syncNow()
            val firstMs = (System.nanoTime() - firstStart) / 1_000_000
            assertIs<SyncResult.Success>(first)
            println("First sync: $firstMs ms for 1,000 books and 10,000 annotations")
            assertEquals(
                1000,
                device.library
                    .observeLibrary(limit = 1000)
                    .first()
                    .size,
            )
            assertEquals(
                10_000,
                device.annotations
                    .observeRecent(limit = 500, offset = 9500)
                    .first()
                    .size + 9500,
            )
            assertEquals(
                50,
                device.topics
                    .observeAll()
                    .first()
                    .size,
            )

            server.resetRequestLog()
            val emptyStart = System.nanoTime()
            val empty = device.engine.syncNow()
            val emptyMs = (System.nanoTime() - emptyStart) / 1_000_000
            assertIs<SyncResult.Success>(empty)
            println("Empty sync: $emptyMs ms (${server.requestCount} requests)")
            assertEquals(5, server.requestCount, "empty sync checks capabilities and the four cursors/revision")
            assertEquals(0, device.database.outboxDao().count())

            // Warm each list query once, then measure it.
            device.library.observeHomeDesk().first()
            device.library.observeLibrary(LibraryFilter(status = ReadingStatus.Reading), LibrarySort.Title, limit = 60, offset = 0).first()
            device.library.observeBookDetail(bookId(0)).first()
            device.annotations.observeRecent(limit = 100).first()
            device.annotations.observeForBook(bookId(5), limit = 100).first()
            device.topics.observeAll().first()
            device.search.search("perf9999")
            device.search.search("performance book 999")

            val timings = linkedMapOf<String, Long>()

            suspend fun timed(
                name: String,
                block: suspend () -> Unit,
            ) {
                val samples = mutableListOf<Long>()
                repeat(5) {
                    val start = System.nanoTime()
                    block()
                    samples += (System.nanoTime() - start) / 1_000_000
                }
                timings[name] = samples.min()
                println("  $name: $samples ms (best ${samples.min()})")
            }
            timed("home desk") { device.library.observeHomeDesk().first() }
            timed("book grid filter+sort") {
                device.library
                    .observeLibrary(
                        LibraryFilter(status = ReadingStatus.Reading),
                        LibrarySort.Title,
                        limit = 60,
                        offset = 0,
                    ).first()
            }
            timed("book grid collection+type") {
                device.library
                    .observeLibrary(
                        LibraryFilter(
                            collectionId = "019b6f3e-6666-7000-8000-000000000000",
                            type = page.nostos.shared.repository.BookType.Ebook,
                        ),
                        LibrarySort.Recent,
                        limit = 60,
                        offset = 0,
                    ).first()
            }
            timed("book detail with editions") { device.library.observeBookDetail(bookId(0)).first() }
            timed("annotations recent page") { device.annotations.observeRecent(limit = 100).first() }
            timed("annotations for book") { device.annotations.observeForBook(bookId(5), limit = 100).first() }
            timed("topics list") { device.topics.observeAll().first() }
            timed("search annotations") { device.search.search("perf9999") }
            timed("search books") { device.search.search("performance book 999") }
            println("List query times (ms): $timings")
            for ((name, millis) in timings) {
                assertTrue(millis < 50, "list query '$name' took $millis ms, expected below 50 ms")
            }
            device.close()
        }

    @Test
    fun threeThousandBooksAreNeverTruncatedAndListsStayFast(): Unit =
        runBlocking {
            val clock = MutableClock()
            val server = FakeNostosServer(clock)
            for (bookIndex in 0 until 3000) {
                server.addBook(
                    FakeBook(
                        id = bookId(bookIndex),
                        title = "Large Library Book ${bookIndex.toString().padStart(4, '0')}",
                        author = "Author ${bookIndex % 41}",
                        hasFile = bookIndex % 2 == 0,
                    ),
                )
            }
            clock.advance(60_000)
            val device = createTestDevice(server, clock)
            assertIs<SyncResult.Success>(device.engine.syncNow())

            assertEquals(
                3000,
                device.library
                    .observeLibrary()
                    .first()
                    .size,
            )
            assertEquals(
                3000,
                device.library
                    .observeLibrary()
                    .first()
                    .map { it.id }
                    .distinct()
                    .size,
            )
            assertEquals(
                3000,
                device.library
                    .observeLibrary(sort = LibrarySort.Title)
                    .first()
                    .size,
            )
            val times = mutableListOf<Long>()
            repeat(5) {
                val start = System.nanoTime()
                assertEquals(
                    3000,
                    device.library
                        .observeLibrary()
                        .first()
                        .size,
                )
                times += (System.nanoTime() - start) / 1_000_000
            }
            val best = times.min()
            println("List query time for 3,000 books: $times ms (best $best)")
            assertTrue(best < 200, "3,000-book library took $best ms, expected below 200 ms")
            device.close()
        }
}
