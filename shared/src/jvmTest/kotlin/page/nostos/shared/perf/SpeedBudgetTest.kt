package page.nostos.shared.perf

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import page.nostos.shared.repository.AnnotationRepository
import page.nostos.shared.repository.BookType
import page.nostos.shared.repository.LibraryFilter
import page.nostos.shared.repository.LibraryRepository
import page.nostos.shared.repository.LibrarySort
import page.nostos.shared.repository.LocalFileState
import page.nostos.shared.repository.ProgressRepository
import page.nostos.shared.repository.SearchRepository
import page.nostos.shared.repository.TopicRepository
import page.nostos.shared.store.AnnotationEntity
import page.nostos.shared.store.AnnotationFtsEntity
import page.nostos.shared.store.BookCollectionEntity
import page.nostos.shared.store.BookEntity
import page.nostos.shared.store.CollectionEntity
import page.nostos.shared.store.LocalFileEntity
import page.nostos.shared.store.LocalFileStates
import page.nostos.shared.store.ProgressEntity
import page.nostos.shared.store.TopicEntity
import page.nostos.shared.store.annotationSearchText
import page.nostos.shared.store.bookSearchText
import page.nostos.shared.store.topicSearchText
import page.nostos.shared.store.writeTransaction
import page.nostos.shared.support.MutableClock
import page.nostos.shared.support.newInMemoryDatabase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The 1.0 speed budget from docs/design.md, enforced on a realistic 1,000-book
 * library with 5,000 notes. Every query is warmed once and measured as the best
 * of three runs, so CI on ubuntu-latest is deterministic while a real
 * regression still fails the build.
 */
class SpeedBudgetTest {
    private fun bookId(index: Int): String = "019b6f3e-4444-7000-8000-${index.toString().padStart(12, '0')}"

    private fun collectionId(index: Int): String = "019b6f3e-6666-7000-8000-${index.toString().padStart(12, '0')}"

    private fun topicId(index: Int): String = "019b6f3e-1111-7000-8000-${index.toString().padStart(12, '0')}"

    private fun noteId(index: Int): String = "019b6f3e-3333-7000-8000-${index.toString().padStart(12, '0')}"

    private suspend fun bestOf(
        samples: Int = 3,
        block: suspend () -> Unit,
    ): Long {
        val timings = mutableListOf<Long>()
        repeat(samples) {
            val start = System.nanoTime()
            block()
            timings += (System.nanoTime() - start) / 1_000_000
        }
        return timings.min()
    }

    @Test
    fun thousandBookLibraryMeetsSpeedBudget(): Unit =
        runBlocking {
            val clock = MutableClock()
            val db = newInMemoryDatabase()
            val library = LibraryRepository(db)
            val annotations = AnnotationRepository(db, clock)
            val progress = ProgressRepository(db, clock)
            val topics = TopicRepository(db, clock)
            val search = SearchRepository(db)
            val base = clock.nowMillis()
            try {
                val books =
                    (0 until 1_000).map { index ->
                        val type =
                            when (index % 10) {
                                0 -> "audiobook"
                                1 -> "physical"
                                else -> "ebook"
                            }
                        BookEntity(
                            id = bookId(index),
                            workId = "019b6f3e-5555-7000-8000-${(index / 2).toString().padStart(12, '0')}",
                            type = type,
                            title =
                                when (index) {
                                    0 -> "Sverige och Ångermanland"
                                    1 -> "Moby-Dick"
                                    else -> "Performance Book $index"
                                },
                            author = "Author ${index % 37}",
                            series = "Series ${index % 11}",
                            description = "Description for book $index",
                            format = if (type == "audiobook") "m4b" else "epub",
                            hasFile = true,
                            readingStatus =
                                when (index % 3) {
                                    0 -> "reading"
                                    1 -> "unread"
                                    else -> "finished"
                                },
                            progressPercent = (index % 101).toDouble(),
                            lastReadAtMillis = if (index % 3 == 0) base - index * 1000L else null,
                            addedAtMillis = base - index * 500L,
                        )
                    }
                val collections =
                    (0 until 20).map { index ->
                        CollectionEntity(
                            id = collectionId(index),
                            name = "Shelf $index",
                        )
                    }
                val links =
                    books
                        .filter { it.id.endsWith("000") || it.title.startsWith("Performance Book") }
                        .mapIndexed { position, book ->
                            BookCollectionEntity(
                                bookId = book.id,
                                collectionId = collectionId(position % 20),
                            )
                        }
                val localFiles =
                    books
                        .filterIndexed { index, _ -> index % 2 == 0 }
                        .map { book ->
                            LocalFileEntity(
                                bookId = book.id,
                                state = LocalFileStates.DONE,
                                bytes = 2_400_000,
                                totalBytes = 2_400_000,
                                localPath = "/books/${book.id}.epub",
                                updatedAtMillis = base,
                            )
                        }
                val progressRows =
                    books.take(50).mapIndexed { index, book ->
                        ProgressEntity(
                            bookId = book.id,
                            locator = "epubcfi(/6/2!/4/2,/1:0)",
                            percent = (index * 2).toDouble(),
                            readingStatus = "reading",
                            updatedAtMillis = base + index * 1000L,
                        )
                    }
                val topicRows =
                    (0 until 40).map { index ->
                        TopicEntity(
                            id = topicId(index),
                            name = if (index == 0) "Kärlek" else "Topic $index",
                            normalizedName = if (index == 0) "KÄRLEK" else "TOPIC $index",
                            description = if (index == 0) "Filosofi och känslor" else "Description $index",
                            updatedAtMillis = base,
                        )
                    }
                val notes =
                    (0 until 5_000).map { index ->
                        val text =
                            when (index) {
                                4_997 -> {
                                    "Moby-Dick or the whale"
                                }

                                4_998 -> {
                                    "Kärlek till livet"
                                }

                                4_999 -> {
                                    "Call me Ishmael. Filosofi om kärlek"
                                }

                                else -> {
                                    "Note $index about ordinary things in book ${index / 5} " +
                                        "with words like reading library station morning"
                                }
                            }
                        AnnotationEntity(
                            id = noteId(index),
                            bookId = bookId(index / 5),
                            kind = if (index % 7 == 0) "passage" else "note",
                            selectedText = if (index % 2 == 0) text else null,
                            content = if (index % 2 == 0) "Body $index" else text,
                            highlightColour = listOf("sage", "amber", "sky", "rose")[index % 4],
                            passageTitle = "Section ${index % 12}",
                            createdAtMillis = base + index,
                            updatedAtMillis = base + index,
                        )
                    }
                db.writeTransaction {
                    db.bookDao().upsertAll(books)
                    for (book in books) {
                        db.searchDao().insertBookFts(
                            book.id,
                            bookSearchText(book.title, book.author, book.subtitle, book.series, book.description),
                        )
                    }
                    db.collectionDao().upsertAll(collections)
                    for (chunk in links.chunked(500)) {
                        db.bookCollectionDao().insertAll(chunk)
                    }
                    for (file in localFiles) {
                        db.localFileDao().upsert(file)
                    }
                    for (row in progressRows) {
                        db.progressDao().upsert(row)
                    }
                    db.topicDao().upsertAll(topicRows)
                    for (topic in topicRows) {
                        db.searchDao().insertTopicFts(topic.id, topicSearchText(topic))
                    }
                    for (chunk in notes.chunked(500)) {
                        db.annotationDao().upsertAll(chunk)
                        db.searchDao().insertAnnotationFtsAll(
                            chunk.map { AnnotationFtsEntity(it.id, annotationSearchText(it)) },
                        )
                    }
                }

                // Home desk: current book, open books and the resurfacing highlight.
                library.observeHomeDesk().first()
                val homeMs =
                    bestOf {
                        val desk = library.observeHomeDesk().first()
                        assertEquals(bookId(0), desk.current?.id)
                        assertTrue(desk.open.isNotEmpty())
                        annotations.observeCreatedBefore(base + 1, limit = 50).first()
                    }
                println("Speed budget home desk: $homeMs ms (budget < 150 ms)")
                assertTrue(homeMs < 150, "home desk took $homeMs ms, expected below 150 ms")

                // Library: all, downloaded, audiobooks and a collection filter.
                val libraryQueries =
                    linkedMapOf<String, suspend () -> Unit>(
                        "all" to {
                            library.observeLibrary(LibraryFilter(), LibrarySort.Recent).first()
                        },
                        "downloaded" to {
                            library
                                .observeLibrary(LibraryFilter(downloaded = true), LibrarySort.Title)
                                .first()
                        },
                        "audiobooks" to {
                            library
                                .observeLibrary(LibraryFilter(type = BookType.Audiobook), LibrarySort.Title)
                                .first()
                        },
                        "collection" to {
                            library
                                .observeLibrary(
                                    LibraryFilter(collectionId = collectionId(0)),
                                    LibrarySort.Recent,
                                ).first()
                        },
                    )
                for ((name, query) in libraryQueries) {
                    query()
                    val millis = bestOf { query() }
                    println("Speed budget library '$name': $millis ms (budget < 150 ms)")
                    assertTrue(millis < 150, "library '$name' took $millis ms, expected below 150 ms")
                }
                assertEquals(1_000, library.observeLibrary().first().size)
                assertEquals(500, library.observeLibrary(LibraryFilter(downloaded = true)).first().size)
                assertEquals(100, library.observeLibrary(LibraryFilter(type = BookType.Audiobook)).first().size)
                assertTrue(library.observeLibrary(LibraryFilter(collectionId = collectionId(0))).first().isNotEmpty())

                // Opening a downloaded book: detail, local file, progress and notes.
                suspend fun openDownloadedBook() {
                    val detail = library.observeBookDetail(bookId(0)).first()
                    assertEquals(bookId(0), detail?.book?.id)
                    assertEquals(LocalFileState.Done, library.observeLocalFile(bookId(0)).first()?.state)
                    progress.get(bookId(0))
                    annotations.observeForBook(bookId(0), limit = 500).first()
                }
                openDownloadedBook()
                val openBookMs = bestOf { openDownloadedBook() }
                println("Speed budget open downloaded book: $openBookMs ms (budget < 100 ms)")
                assertTrue(openBookMs < 100, "opening a downloaded book took $openBookMs ms, expected below 100 ms")

                // Offline search: prefix, Swedish diacritic and typo across 1,000 books and 5,000 notes.
                val exact = search.search("karlek")
                assertTrue(exact.annotations.any { it.id == noteId(4_998) })
                assertTrue(exact.annotations.any { it.id == noteId(4_999) })
                assertTrue(exact.topics.any { it.name == "Kärlek" })
                val prefix = search.search("sver")
                assertTrue(prefix.books.any { it.title == "Sverige och Ångermanland" })
                val typo = search.search("Ishmale")
                assertTrue(typo.annotations.any { it.id == noteId(4_999) })
                val searchQueries =
                    linkedMapOf(
                        "prefix" to "sver",
                        "swedish diacritic" to "karlek",
                        "typo" to "Ishmale",
                    )
                for ((name, query) in searchQueries) {
                    search.search(query)
                    val millis = bestOf { search.search(query) }
                    println("Speed budget search '$query' ($name): $millis ms (budget < 100 ms)")
                    assertTrue(millis < 100, "search '$name' took $millis ms, expected below 100 ms")
                }

                // Pagination and scroll windows over 1,000 books and 5,000 notes.
                val windows =
                    linkedMapOf<String, suspend () -> Unit>(
                        "library first page" to {
                            library.observeLibrary(sort = LibrarySort.Title, limit = 60, offset = 0).first()
                        },
                        "library middle page" to {
                            library.observeLibrary(sort = LibrarySort.Title, limit = 60, offset = 480).first()
                        },
                        "library last page" to {
                            library.observeLibrary(sort = LibrarySort.Title, limit = 60, offset = 940).first()
                        },
                        "notes first page" to {
                            annotations.observeRecent(limit = 100, offset = 0).first()
                        },
                        "notes middle page" to {
                            annotations.observeRecent(limit = 100, offset = 2_500).first()
                        },
                        "notes last page" to {
                            annotations.observeRecent(limit = 100, offset = 4_900).first()
                        },
                    )
                for ((name, window) in windows) {
                    window()
                    val millis = bestOf { window() }
                    println("Speed budget pagination '$name': $millis ms (budget < 50 ms)")
                    assertTrue(millis < 50, "pagination '$name' took $millis ms, expected below 50 ms")
                }
                assertEquals(60, library.observeLibrary(sort = LibrarySort.Title, limit = 60, offset = 480).first().size)
                assertEquals(100, annotations.observeRecent(limit = 100, offset = 2_500).first().size)
                assertEquals(40, topics.observeAll().first().size)
            } finally {
                db.close()
            }
        }
}
