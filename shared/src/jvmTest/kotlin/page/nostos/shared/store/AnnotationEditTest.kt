package page.nostos.shared.store

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import page.nostos.shared.repository.AnnotationDraft
import page.nostos.shared.repository.AnnotationRepository
import page.nostos.shared.repository.SearchRepository
import page.nostos.shared.repository.TopicDraft
import page.nostos.shared.repository.TopicRepository
import page.nostos.shared.support.MutableClock
import page.nostos.shared.support.newInMemoryDatabase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AnnotationEditTest {
    @Test
    fun updatesTextTopicsAndColourInOneLocalWrite(): Unit =
        runBlocking {
            val clock = MutableClock()
            val db = newInMemoryDatabase()
            val annotations = AnnotationRepository(db, clock)
            val topics = TopicRepository(db, clock)
            val search = SearchRepository(db)
            try {
                val firstTopic = topics.save(TopicDraft(name = "Attention"))
                val secondTopic = topics.save(TopicDraft(name = "Memory"))
                val noteId =
                    annotations.save(
                        AnnotationDraft(
                            bookId = "book-1",
                            kind = page.nostos.shared.repository.AnnotationKind.Passage,
                            selectedText = "A quote",
                            content = "Original note",
                            highlightColour = "sage",
                            topicIds = listOf(firstTopic),
                        ),
                    )
                clock.advance(1_000)

                assertTrue(
                    annotations.updateNote(
                        id = noteId,
                        content = "Revised note about stillness and [[Memory]]",
                        topicIds = listOf(firstTopic),
                        highlightColour = "amber",
                    ),
                )
                val updated = annotations.get(noteId)!!
                assertEquals("Revised note about stillness and [[Memory]]", updated.content)
                assertEquals("amber", updated.highlightColour)
                assertEquals("A quote", updated.selectedText)
                assertEquals(listOf(firstTopic, secondTopic).sorted(), updated.topicIds.sorted())
                assertTrue(search.search("stillness").annotations.any { it.id == noteId })
                assertTrue(search.search("attention").annotations.none { it.id == noteId })

                // Removing an explicit link and the mention drops both topics.
                assertTrue(
                    annotations.updateNote(
                        id = noteId,
                        content = "Only the first topic now",
                        topicIds = listOf(firstTopic),
                        highlightColour = "rose",
                    ),
                )
                val narrowed = annotations.get(noteId)!!
                assertEquals(listOf(firstTopic), narrowed.topicIds)
                assertEquals("rose", narrowed.highlightColour)

                // A delete and undo keeps text, colour and topic links.
                assertTrue(annotations.delete(noteId))
                assertTrue(annotations.get(noteId) == null)
                assertTrue(annotations.restore(noteId))
                val restored = annotations.get(noteId)!!
                assertEquals("rose", restored.highlightColour)
                assertEquals(listOf(firstTopic), restored.topicIds)
                assertTrue(search.search("first").annotations.any { it.id == noteId })

                assertEquals(1, db.outboxDao().forKind(OutboxKinds.ANNOTATION).size)
                assertTrue(topics.observeKinds().first().isEmpty())
            } finally {
                db.close()
            }
        }

    @Test
    fun epubCfiSourceAnchorValueIsPlacedWithoutARangeCfi(): Unit =
        runBlocking {
            val db = newInMemoryDatabase()
            val annotations = AnnotationRepository(db, MutableClock())
            try {
                val id =
                    annotations.save(
                        AnnotationDraft(
                            bookId = "book-1",
                            kind = page.nostos.shared.repository.AnnotationKind.Passage,
                            selectedText = "Across chapters",
                            content = "",
                            sourceAnchorKind = "epub_cfi",
                            sourceAnchorValue = "epubcfi(/6/2!/4/2/1:0)",
                            passageEnd = "epubcfi(/6/4!/4/2/1:4)",
                        ),
                    )
                val saved = annotations.get(id)!!
                assertEquals(page.nostos.shared.repository.PlacedState.Placed, saved.placedState)
                assertEquals("epub_cfi", saved.sourceAnchorKind)
                assertEquals("epubcfi(/6/2!/4/2/1:0)", saved.sourceAnchorValue)
                assertEquals("epubcfi(/6/4!/4/2/1:4)", saved.passageEnd)
            } finally {
                db.close()
            }
        }
}
