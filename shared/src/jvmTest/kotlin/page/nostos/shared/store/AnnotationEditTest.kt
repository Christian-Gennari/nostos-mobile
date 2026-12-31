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
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AnnotationEditTest {
    @Test
    fun aQuoteIsPutRightAndQueued(): Unit =
        runBlocking {
            val clock = MutableClock()
            val db = newInMemoryDatabase()
            val annotations = AnnotationRepository(db, clock)
            try {
                val noteId =
                    annotations.save(
                        AnnotationDraft(
                            bookId = "book-1",
                            kind = page.nostos.shared.repository.AnnotationKind.Passage,
                            selectedText = "A qoute",
                            content = "My note",
                        ),
                    )
                db.outboxDao().delete(OutboxKinds.ANNOTATION, noteId)
                clock.advance(1_000)

                assertTrue(annotations.updateQuote(noteId, "A quote"))
                val updated = annotations.get(noteId)!!
                assertEquals("A quote", updated.selectedText)
                assertEquals("My note", updated.content)
                assertTrue(SearchRepository(db).search("quote").annotations.any { it.id == noteId })
                assertEquals(1, db.outboxDao().forKind(OutboxKinds.ANNOTATION).size)
                assertFalse(annotations.updateQuote("missing", "A quote"))
            } finally {
                db.close()
            }
        }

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
    fun notesOfAWorkComeFromEveryEditionAndFollowRegrouping(): Unit =
        runBlocking {
            val clock = MutableClock()
            val db = newInMemoryDatabase()
            val annotations = AnnotationRepository(db, clock)

            fun book(
                id: String,
                workId: String,
            ) = BookEntity(id = id, workId = workId, type = "ebook", title = id, author = null)

            suspend fun note(bookId: String): String {
                clock.advance(1_000)
                return annotations.save(AnnotationDraft(bookId = bookId, content = "A note in $bookId"))
            }
            try {
                db.bookDao().upsertAll(
                    listOf(book("epub", "work"), book("audio", "work"), book("other", "other"), book("loose-1", ""), book("loose-2", "")),
                )
                val first = note("audio")
                val second = note("epub")
                note("other")
                val loose = note("loose-1")
                note("loose-2")
                val unknown = note("not-synced-yet")

                suspend fun idsFor(bookId: String) = annotations.observeForWorkOf(bookId).first().map { it.id }
                assertEquals(listOf(first, second), idsFor("epub"))
                assertEquals(listOf(first, second), idsFor("audio"))
                assertEquals(listOf(loose), idsFor("loose-1"))
                assertEquals(listOf(unknown), idsFor("not-synced-yet"))

                annotations.delete(first)
                assertEquals(listOf(second), idsFor("audio"))

                db.bookDao().upsertAll(listOf(book("audio", "own-work")))
                assertEquals(emptyList(), idsFor("audio"))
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

    @Test
    fun repinChangesOnlyTheAnchorAndQueuesSync() {
        runBlocking {
            val clock = MutableClock()
            val db = newInMemoryDatabase()
            val annotations = AnnotationRepository(db, clock)
            val topics = TopicRepository(db, clock)
            try {
                val topicId = topics.save(TopicDraft(name = "Attention"))
                val id =
                    annotations.save(
                        AnnotationDraft(
                            bookId = "book-1",
                            kind = page.nostos.shared.repository.AnnotationKind.Passage,
                            selectedText = "Old words",
                            content = "Keep this [[Attention]]",
                            highlightColour = "amber",
                            sourceAnchorKind = "unknown",
                            topicIds = listOf(topicId),
                        ),
                    )
                val before = annotations.get(id)!!
                assertEquals(page.nostos.shared.repository.PlacedState.NotPlaced, before.placedState)
                clock.advance(5_000)

                assertTrue(
                    annotations.repin(
                        id = id,
                        sourceAnchorKind = "pdf_page",
                        sourceAnchorValue = "12",
                        cfiRange = """{"pageNumber":12,"rects":[]}""",
                        passageEnd = "14",
                        selectedText = "New words",
                        passageTitle = "Renamed passage",
                    ),
                )
                val after = annotations.get(id)!!
                assertEquals(before.content, after.content)
                assertEquals(before.highlightColour, after.highlightColour)
                assertEquals(before.kind, after.kind)
                assertEquals(before.createdAtMillis, after.createdAtMillis)
                assertEquals(listOf(topicId), after.topicIds)
                assertEquals("New words", after.selectedText)
                assertEquals("pdf_page", after.sourceAnchorKind)
                assertEquals("12", after.sourceAnchorValue)
                assertEquals("14", after.passageEnd)
                assertEquals("""{"pageNumber":12,"rects":[]}""", after.cfiRange)
                assertEquals("Renamed passage", after.passageTitle)
                assertEquals(page.nostos.shared.repository.PlacedState.Placed, after.placedState)
                assertEquals(before.updatedAtMillis + 5_000, after.updatedAtMillis)
                assertEquals(1, db.outboxDao().forKind(OutboxKinds.ANNOTATION).size)

                // Re-pinning without selectedText keeps the quote.
                assertTrue(
                    annotations.repin(
                        id = id,
                        sourceAnchorKind = "epub_cfi",
                        sourceAnchorValue = "epubcfi(/6/2!/4/2/1:0)",
                        cfiRange = "epubcfi(/6/2!/4/2,/1:0,/1:4)",
                        passageEnd = "epubcfi(/6/2!/4/2/1:4)",
                    ),
                )
                val epub = annotations.get(id)!!
                assertEquals("New words", epub.selectedText)
                assertEquals("epub_cfi", epub.sourceAnchorKind)
                assertEquals("epubcfi(/6/2!/4/2/1:0)", epub.sourceAnchorValue)
                assertEquals(page.nostos.shared.repository.PlacedState.Placed, epub.placedState)

                // Audio repin to a timestamp keeps no clip bounds for a plain note,
                // and computes bounds for an audio passage.
                assertTrue(
                    annotations.repin(
                        id = id,
                        sourceAnchorKind = "audio_timestamp",
                        sourceAnchorValue = "120.5",
                        cfiRange = "120.5",
                        passageEnd = "150",
                    ),
                )
                val audioPassage = annotations.get(id)!!
                assertEquals(page.nostos.shared.repository.PlacedState.Placed, audioPassage.placedState)
                assertEquals(120.5, audioPassage.clipStartSeconds)
                assertEquals(150.0, audioPassage.clipEndSeconds)
                assertEquals(page.nostos.shared.repository.AudioAnchorKind.CLIP, audioPassage.sourceAnchorKind)

                // Invalid audio bounds or a missing/deleted note are refused.
                assertTrue(
                    !annotations.repin(
                        id = id,
                        sourceAnchorKind = "audio_timestamp",
                        sourceAnchorValue = "200",
                        cfiRange = "200",
                        passageEnd = "150",
                    ),
                )
                assertTrue(
                    !annotations.repin(
                        id = "missing",
                        sourceAnchorKind = "pdf_page",
                        sourceAnchorValue = "1",
                        cfiRange = null,
                        passageEnd = null,
                    ),
                )
                assertTrue(annotations.delete(id))
                assertTrue(
                    !annotations.repin(
                        id = id,
                        sourceAnchorKind = "pdf_page",
                        sourceAnchorValue = "1",
                        cfiRange = null,
                        passageEnd = null,
                    ),
                )
            } finally {
                db.close()
            }
        }
    }
}
