package page.nostos.shared.store

import kotlinx.coroutines.runBlocking
import page.nostos.shared.repository.AnnotationDraft
import page.nostos.shared.repository.TopicDraft
import page.nostos.shared.support.FakeBook
import page.nostos.shared.support.FakeNostosServer
import page.nostos.shared.support.MutableClock
import page.nostos.shared.support.TestDevice
import page.nostos.shared.support.createTestDevice
import page.nostos.shared.sync.SyncResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class SearchRepositoryTest {
    private suspend fun seed(): TestDevice {
        val clock = MutableClock()
        val server = FakeNostosServer(clock)
        server.addBook(
            FakeBook(
                id = "019b6f3e-4444-7000-8000-000000000001",
                title = "Sverige och Ångermanland",
                author = "Åsa Öberg",
                description = "Älvar och öar",
            ),
        )
        server.addBook(
            FakeBook(
                id = "019b6f3e-4444-7000-8000-000000000002",
                title = "Another Book",
                author = "Beta",
            ),
        )
        val device = createTestDevice(server, clock)
        assertIs<SyncResult.Success>(device.engine.syncNow())
        return device
    }

    @Test
    fun swedishLettersPrefixMatchingAndUpdatesWork(): Unit =
        runBlocking {
            val device = seed()
            val topicId = device.topics.save(TopicDraft(name = "Ångest", description = "En känsla"))
            device.topics.save(TopicDraft(name = "Äventyr"))
            val annotationId =
                device.annotations.save(
                    AnnotationDraft(
                        bookId = "019b6f3e-4444-7000-8000-000000000001",
                        selectedText = "Ångermanländsk visa",
                        content = "Hej världen, ånger och äventyr",
                        topicIds = listOf(topicId),
                    ),
                )

            assertTrue(
                device.search
                    .search("sver")
                    .books
                    .any { it.title == "Sverige och Ångermanland" },
            )
            assertTrue(
                device.search
                    .search("SVERIGE")
                    .books
                    .any { it.title == "Sverige och Ångermanland" },
            )
            assertTrue(
                device.search
                    .search("älv")
                    .books
                    .any { it.title == "Sverige och Ångermanland" },
            )
            assertTrue(
                device.search
                    .search("ång")
                    .topics
                    .any { it.name == "Ångest" },
            )
            assertTrue(
                device.search
                    .search("ånges")
                    .topics
                    .any { it.name == "Ångest" },
            )
            assertTrue(
                device.search
                    .search("ånger")
                    .annotations
                    .any { it.id == annotationId },
            )
            assertTrue(
                device.search
                    .search("ävent")
                    .topics
                    .any { it.name == "Äventyr" },
            )
            assertTrue(
                device.search
                    .search("ävent")
                    .annotations
                    .any { it.id == annotationId },
            )
            assertTrue(
                device.search
                    .search("vis")
                    .annotations
                    .any { it.id == annotationId },
            )
            assertTrue(
                device.search
                    .search("öberg")
                    .books
                    .any { it.author == "Åsa Öberg" },
            )

            // Folded search now finds Swedish letters from plain ASCII, with exact
            // Swedish matches ranked first.
            val ascii = device.search.search("ang")
            assertTrue(ascii.topics.any { it.name == "Ångest" })
            val exactAngest = device.search.search("ångest")
            assertTrue(exactAngest.topics.any { it.name == "Ångest" })
            assertTrue(device.search.search("karlek").let { it.annotations.isEmpty() && it.topics.isEmpty() })

            device.topics.save(TopicDraft(name = "Kärlek"))
            assertEquals(
                "Kärlek",
                device.search
                    .search("karlek")
                    .topics
                    .single()
                    .name,
            )
            assertEquals(
                "Kärlek",
                device.search
                    .search("kärlek")
                    .topics
                    .single()
                    .name,
            )
            val typo = device.search.search("karlk")
            assertTrue(typo.topics.any { it.name == "Kärlek" })
            device.annotations.save(
                AnnotationDraft(
                    bookId = "019b6f3e-4444-7000-8000-000000000001",
                    selectedText = "Call me Ishmael.",
                    content = "Filosofi om Moby-Dick",
                ),
            )
            assertTrue(
                device.search
                    .search("Ishmale")
                    .annotations
                    .any { it.selectedText == "Call me Ishmael." },
            )
            assertTrue(
                device.search
                    .search("filsofi")
                    .annotations
                    .any { it.content == "Filosofi om Moby-Dick" },
            )
            assertTrue(
                device.search
                    .search("moby dik")
                    .annotations
                    .any { it.content == "Filosofi om Moby-Dick" },
            )

            device.annotations.save(
                AnnotationDraft(
                    id = annotationId,
                    bookId = "019b6f3e-4444-7000-8000-000000000001",
                    selectedText = "Ångermanländsk visa",
                    content = "uppdaterad text om fjäll",
                ),
            )
            assertTrue(
                device.search
                    .search("fjäll")
                    .annotations
                    .any { it.id == annotationId },
            )
            assertTrue(
                device.search
                    .search("hej")
                    .annotations
                    .none { it.id == annotationId },
            )

            assertTrue(device.annotations.delete(annotationId))
            assertTrue(
                device.search
                    .search("fjäll")
                    .annotations
                    .none { it.id == annotationId },
            )

            val specialQueries =
                listOf(
                    "\"",
                    "\"* AND (",
                    "foo OR bar",
                    "\"\"\"",
                    "-",
                    "[[Topic]]",
                    "%",
                    "'",
                    "   ",
                    "!!!???",
                    "NEAR/2",
                    "a:b",
                )
            for (query in specialQueries) {
                val result = device.search.search(query)
                assertTrue(result.books.size <= 20)
            }
            assertTrue(device.search.search("\"*()").let { it.books.isEmpty() && it.annotations.isEmpty() && it.topics.isEmpty() })
            assertFalse(device.search.search("sverige").isEmpty)

            val topicResult = device.search.search("ångest")
            assertEquals(1, topicResult.topics.size)
            assertEquals("Ångest", topicResult.topics.single().name)
            device.close()
        }
}
