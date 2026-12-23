package page.nostos.shared.store

import kotlinx.coroutines.runBlocking
import page.nostos.shared.repository.SearchRepository
import page.nostos.shared.support.MutableClock
import page.nostos.shared.support.newInMemoryDatabase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Search runs against a real SQLite Room database with 10,000 notes, books and
 * topics. Warm queries must stay comfortably below the 100 ms budget.
 */
class SearchPerformanceTest {
    private fun bookId(index: Int): String = "019b6f3e-4444-7000-8000-${index.toString().padStart(12, '0')}"

    private fun topicId(index: Int): String = "019b6f3e-1111-7000-8000-${index.toString().padStart(12, '0')}"

    private fun noteId(index: Int): String = "019b6f3e-3333-7000-8000-${index.toString().padStart(12, '0')}"

    @Test
    fun tenThousandNotesSearchUnderHundredMilliseconds(): Unit =
        runBlocking {
            val clock = MutableClock()
            val db = newInMemoryDatabase()
            val repository = SearchRepository(db)
            val base = clock.nowMillis()
            try {
                val books =
                    (0 until 100).map { index ->
                        BookEntity(
                            id = bookId(index),
                            workId = "019b6f3e-5555-7000-8000-${(index / 2).toString().padStart(12, '0')}",
                            type = if (index % 10 == 0) "pdf" else "ebook",
                            title =
                                when (index) {
                                    0 -> "Sverige och Ångermanland"
                                    1 -> "Moby-Dick"
                                    else -> "Performance Book $index"
                                },
                            author = "Author ${index % 17}",
                            description = "Description for book $index",
                            format = if (index % 10 == 0) "pdf" else "epub",
                            hasFile = true,
                            readingStatus = "reading",
                            progressPercent = (index % 100).toDouble(),
                            lastReadAtMillis = base - index * 1000L,
                            addedAtMillis = base,
                        )
                    }
                val topics =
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
                    (0 until 10_000).map { index ->
                        val text =
                            when (index) {
                                9_997 -> {
                                    "Moby-Dick or the whale"
                                }

                                9_998 -> {
                                    "Kärlek till livet"
                                }

                                9_999 -> {
                                    "Call me Ishmael. Filosofi om kärlek"
                                }

                                else -> {
                                    "Note $index about ordinary things in book ${index / 10} " +
                                        "with words like reading library station morning"
                                }
                            }
                        AnnotationEntity(
                            id = noteId(index),
                            bookId = bookId(index / 10),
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
                    db.topicDao().upsertAll(topics)
                    for (topic in topics) {
                        db.searchDao().insertTopicFts(topic.id, topicSearchText(topic))
                    }
                    for (chunk in notes.chunked(500)) {
                        db.annotationDao().upsertAll(chunk)
                        db.searchDao().insertAnnotationFtsAll(
                            chunk.map { AnnotationFtsEntity(it.id, annotationSearchText(it)) },
                        )
                    }
                }

                // Verify results first, then warm every query once before timing.
                val exact = repository.search("kärlek")
                assertTrue(exact.annotations.any { it.id == noteId(9_998) })
                assertTrue(exact.annotations.any { it.id == noteId(9_999) })
                assertTrue(exact.topics.any { it.name == "Kärlek" })
                assertEquals(noteId(9_999), exact.annotations.first().id)

                val prefix = repository.search("sver")
                assertTrue(prefix.books.any { it.title == "Sverige och Ångermanland" })

                val diacritic = repository.search("karlek")
                assertTrue(diacritic.annotations.any { it.id == noteId(9_998) })
                assertTrue(diacritic.topics.any { it.name == "Kärlek" })

                val typo = repository.search("Ishmale")
                assertTrue(typo.annotations.any { it.id == noteId(9_999) })

                val typoPhrase = repository.search("moby dik")
                assertTrue(typoPhrase.annotations.any { it.id == noteId(9_997) })

                val typoSwedish = repository.search("filsofi")
                assertTrue(typoSwedish.annotations.any { it.id == noteId(9_999) })

                val queries =
                    linkedMapOf(
                        "exact" to "kärlek",
                        "prefix" to "sver",
                        "diacritic" to "karlek",
                        "typo" to "Ishmale",
                        "typo phrase" to "moby dik",
                        "typo swedish" to "filsofi",
                    )
                val timings = linkedMapOf<String, Long>()
                for ((name, query) in queries) {
                    repository.search(query)
                    val samples = mutableListOf<Long>()
                    repeat(3) {
                        val start = System.nanoTime()
                        repository.search(query)
                        samples += (System.nanoTime() - start) / 1_000_000
                    }
                    val best = samples.min()
                    timings[name] = best
                    println("Search '$query' ($name): $samples ms, best $best ms")
                }
                for ((name, millis) in timings) {
                    assertTrue(millis < 100, "search '$name' took $millis ms, expected below 100 ms")
                }
            } finally {
                db.close()
            }
        }
}
