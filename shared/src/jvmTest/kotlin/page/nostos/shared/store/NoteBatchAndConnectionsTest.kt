package page.nostos.shared.store

import kotlinx.coroutines.runBlocking
import page.nostos.shared.repository.AnnotationDraft
import page.nostos.shared.repository.AnnotationKind
import page.nostos.shared.repository.AnnotationRepository
import page.nostos.shared.repository.SearchRepository
import page.nostos.shared.repository.TopicDraft
import page.nostos.shared.repository.TopicRepository
import page.nostos.shared.repository.plainNoteText
import page.nostos.shared.support.MutableClock
import page.nostos.shared.support.newInMemoryDatabase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NoteBatchAndConnectionsTest {
    @Test
    fun addTopicToNotesChangesOnlyNotesThatLackItAndKeepsTheirContent(): Unit =
        runBlocking {
            val clock = MutableClock()
            val db = newInMemoryDatabase()
            val annotations = AnnotationRepository(db, clock)
            val topics = TopicRepository(db, clock)
            try {
                val attention = topics.save(TopicDraft(name = "Attention"))
                val memory = topics.save(TopicDraft(name = "Memory"))
                val first =
                    annotations.save(
                        AnnotationDraft(
                            bookId = "book-1",
                            kind = AnnotationKind.Passage,
                            selectedText = "A quote",
                            content = "First thought",
                            highlightColour = "sage",
                            topicIds = listOf(attention),
                        ),
                    )
                val second =
                    annotations.save(
                        AnnotationDraft(
                            bookId = "book-1",
                            content = "Second thought",
                            topicIds = emptyList(),
                        ),
                    )
                val third =
                    annotations.save(
                        AnnotationDraft(
                            bookId = "book-1",
                            content = "Third thought",
                            topicIds = listOf(memory),
                        ),
                    )
                val deleted =
                    annotations.save(
                        AnnotationDraft(bookId = "book-1", content = "Gone", topicIds = emptyList()),
                    )
                annotations.delete(deleted)
                clock.advance(1_000)
                val before = db.outboxDao().forKind(OutboxKinds.ANNOTATION).associate { it.entityId to it.generation }

                val changed = annotations.addTopicToNotes(listOf(first, third, deleted), attention)

                assertEquals(1, changed)
                val updatedThird = annotations.get(third)!!
                assertEquals(listOf(memory, attention).sorted(), updatedThird.topicIds.sorted())
                assertEquals("Third thought", updatedThird.content)
                assertEquals("A quote", annotations.get(first)!!.selectedText)
                assertEquals(listOf(attention), annotations.get(first)!!.topicIds)
                assertEquals("First thought", annotations.get(first)!!.content)
                assertEquals("sage", annotations.get(first)!!.highlightColour)
                assertEquals("Second thought", annotations.get(second)!!.content)
                assertEquals(emptyList<String>(), annotations.get(second)!!.topicIds)
                assertNull(annotations.get(deleted))

                val after = db.outboxDao().forKind(OutboxKinds.ANNOTATION).associate { it.entityId to it.generation }
                assertEquals((before[third] ?: 0L) + 1L, after[third])
                assertEquals(before[first], after[first])
                assertEquals(before[second], after[second])
                assertEquals(before[deleted], after[deleted])

                // A whole batch of notes without the topic is written together.
                clock.advance(1_000)
                val attached = annotations.addTopicToNotes(listOf(first, second, third), memory)
                assertEquals(2, attached)
                assertEquals(listOf(attention, memory).sorted(), annotations.get(first)!!.topicIds.sorted())
                assertEquals(listOf(memory), annotations.get(second)!!.topicIds)
                assertEquals("First thought", annotations.get(first)!!.content)
                assertEquals("Second thought", annotations.get(second)!!.content)
                assertEquals(0, annotations.addTopicToNotes(listOf(second), "missing-topic"))
            } finally {
                db.close()
            }
        }

    @Test
    fun deleteAllAndRestoreAllWorkAsOneBatch(): Unit =
        runBlocking {
            val clock = MutableClock()
            val db = newInMemoryDatabase()
            val annotations = AnnotationRepository(db, clock)
            val topics = TopicRepository(db, clock)
            val search = SearchRepository(db)
            try {
                val attention = topics.save(TopicDraft(name = "Attention"))
                val first =
                    annotations.save(
                        AnnotationDraft(
                            bookId = "book-1",
                            content = "First searchable thought",
                            topicIds = listOf(attention),
                        ),
                    )
                val second =
                    annotations.save(
                        AnnotationDraft(bookId = "book-1", content = "Second searchable thought"),
                    )
                val third = annotations.save(AnnotationDraft(bookId = "book-1", content = "Kept"))

                assertTrue(annotations.deleteAll(listOf(first, second)))
                assertNull(annotations.get(first))
                assertNull(annotations.get(second))
                assertEquals("Kept", annotations.get(third)!!.content)
                assertTrue(search.search("searchable").annotations.isEmpty())
                val queued =
                    db
                        .outboxDao()
                        .forKind(OutboxKinds.ANNOTATION)
                        .map { it.entityId }
                        .toSet()
                assertEquals(setOf(first, second, third), queued)
                assertFalse(annotations.deleteAll(emptyList()))

                clock.advance(1_000)
                assertTrue(annotations.restoreAll(listOf(first, second)))
                assertEquals("First searchable thought", annotations.get(first)!!.content)
                assertEquals(listOf(attention), annotations.get(first)!!.topicIds)
                assertEquals("Second searchable thought", annotations.get(second)!!.content)
                assertEquals(
                    setOf(first, second),
                    search
                        .search("searchable")
                        .annotations
                        .map { it.id }
                        .toSet(),
                )
                assertEquals(
                    setOf(first, second, third),
                    db
                        .outboxDao()
                        .forKind(OutboxKinds.ANNOTATION)
                        .map { it.entityId }
                        .toSet(),
                )
                assertFalse(annotations.restoreAll(listOf(first, second)))
            } finally {
                db.close()
            }
        }

    @Test
    fun relatedNotesRankBySharedTopicsThenNewestAndCapTheList(): Unit =
        runBlocking {
            val clock = MutableClock()
            val db = newInMemoryDatabase()
            val annotations = AnnotationRepository(db, clock)
            val topics = TopicRepository(db, clock)
            try {
                db.bookDao().upsert(BookEntity(id = "book-1", workId = "work-1", title = "Middlemarch"))
                db.bookDao().upsert(BookEntity(id = "book-2", workId = "work-2", title = "Walden"))
                val attention = topics.save(TopicDraft(name = "Attention"))
                val memory = topics.save(TopicDraft(name = "Memory"))
                val open =
                    annotations.save(
                        AnnotationDraft(
                            bookId = "book-1",
                            content = "Open note",
                            topicIds = listOf(attention, memory),
                        ),
                    )
                clock.advance(1_000)
                val sharedBoth =
                    annotations.save(
                        AnnotationDraft(
                            bookId = "book-1",
                            content = "Two shared topics",
                            topicIds = listOf(memory, attention),
                        ),
                    )
                clock.advance(1_000)
                val sharedOneOld =
                    annotations.save(
                        AnnotationDraft(
                            bookId = "book-1",
                            content = "One shared topic\n\n[[Memory]]",
                            topicIds = listOf(memory),
                        ),
                    )
                clock.advance(1_000)
                val sharedOneNew =
                    annotations.save(
                        AnnotationDraft(
                            bookId = "book-2",
                            selectedText = "A quoted line",
                            content = "ignored quote",
                            topicIds = listOf(attention),
                        ),
                    )
                val deleted =
                    annotations.save(
                        AnnotationDraft(bookId = "book-1", content = "Deleted peer", topicIds = listOf(attention, memory)),
                    )
                annotations.delete(deleted)

                val related = annotations.relatedNotes(open, limit = 4)
                assertEquals(listOf(sharedBoth, sharedOneNew, sharedOneOld), related.map { it.id })
                assertEquals(listOf("Attention", "Memory"), related[0].sharedTopics)
                assertEquals("Middlemarch", related[0].bookTitle)
                assertEquals("A quoted line", related[1].excerpt)
                assertTrue(related[1].isQuote)
                assertEquals("Walden", related[1].bookTitle)
                assertEquals("One shared topic", related[2].excerpt)
                assertFalse(related[2].isQuote)
                assertEquals(listOf("Memory"), related[2].sharedTopics)

                val capped = annotations.relatedNotes(open, limit = 1)
                assertEquals(listOf(sharedBoth), capped.map { it.id })

                // A note with no topics has no related notes.
                val lonely = annotations.save(AnnotationDraft(bookId = "book-1", content = "Lonely"))
                assertTrue(annotations.relatedNotes(lonely).isEmpty())
            } finally {
                db.close()
            }
        }

    @Test
    fun moreFromBookReturnsNewestLivePeersOfTheSameBook(): Unit =
        runBlocking {
            val clock = MutableClock()
            val db = newInMemoryDatabase()
            val annotations = AnnotationRepository(db, clock)
            try {
                db.bookDao().upsert(BookEntity(id = "book-1", workId = "work-1", title = "Middlemarch"))
                db.bookDao().upsert(BookEntity(id = "book-2", workId = "work-2", title = "Walden"))
                val open = annotations.save(AnnotationDraft(bookId = "book-1", content = "Open"))
                clock.advance(1_000)
                val older = annotations.save(AnnotationDraft(bookId = "book-1", content = "Older peer"))
                clock.advance(1_000)
                val newer =
                    annotations.save(
                        AnnotationDraft(
                            bookId = "book-1",
                            selectedText = "Newer quote",
                            content = "Newer words",
                        ),
                    )
                clock.advance(1_000)
                val deleted = annotations.save(AnnotationDraft(bookId = "book-1", content = "Deleted peer"))
                annotations.delete(deleted)
                annotations.save(AnnotationDraft(bookId = "book-2", content = "Other book"))

                val peers = annotations.moreFromBook(open, limit = 4)
                assertEquals(listOf(newer, older), peers.map { it.id })
                assertEquals("Middlemarch", peers[0].bookTitle)
                assertEquals("Newer quote", peers[0].excerpt)
                assertTrue(peers[0].isQuote)
                assertTrue(peers[0].sharedTopics.isEmpty())
                assertEquals("Older peer", peers[1].excerpt)
                assertEquals(listOf(newer), annotations.moreFromBook(open, limit = 1).map { it.id })
            } finally {
                db.close()
            }
        }

    @Test
    fun plainNoteTextDropsReferenceLinesAndKeepsInlineLinks() {
        assertEquals(
            "Tolkien is not in this book, but Friendship is.",
            plainNoteText("Tolkien is not in this book, but [[Friendship]] is."),
        )
        assertEquals(
            "One thought about Virtue.",
            plainNoteText("One thought about [[Virtue]].\n\n[[Virtue]]\n\n[[Choice]]"),
        )
        assertEquals(
            "A [[Name|alias]] is not a link here.",
            plainNoteText("A [[Name|alias]] is not a link here."),
        )
        assertEquals("Spaced words\nNext line", plainNoteText("Spaced   words   \nNext line"))
    }
}
