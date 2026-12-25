package page.nostos.app.ui.screens.notes

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import page.nostos.app.testing.MainDispatcherRule
import page.nostos.app.testing.SampleData
import page.nostos.shared.repository.Annotation
import page.nostos.shared.repository.AnnotationKind
import page.nostos.shared.repository.LibraryWriteFailure
import page.nostos.shared.repository.LibraryWriteKind
import page.nostos.shared.repository.LibraryWriteResult
import page.nostos.shared.repository.ServerFeatures
import page.nostos.shared.repository.Topic
import page.nostos.shared.repository.TopicDraft
import page.nostos.shared.repository.TopicKind

private data class KindUpdate(
    val id: String,
    val name: String?,
    val colorKey: String?,
    val swapColor: Boolean,
)

@OptIn(ExperimentalCoroutinesApi::class)
class BrainViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val personKind =
        TopicKind(
            id = "kind-1",
            name = "Person",
            normalizedName = "PERSON",
            colorKey = "kind-1",
            sortOrder = 1,
        )

    private class FakeBrain {
        val annotations = MutableStateFlow(SampleData.annotations)
        val books = MutableStateFlow(SampleData.summaries)
        val topics = MutableStateFlow(SampleData.topics)
        val kinds = MutableStateFlow<List<TopicKind>>(emptyList())
        val noteDrafts = mutableListOf<NoteEditDraft>()
        val topicDrafts = mutableListOf<TopicDraft>()
        val topicAdds = mutableListOf<Pair<List<String>, String>>()
        val features = MutableStateFlow<Set<String>>(emptySet())
        val failures = MutableStateFlow<List<LibraryWriteFailure>>(emptyList())
        val renames = mutableListOf<Pair<String, String>>()
        val merges = mutableListOf<Pair<String, String>>()
        val deletes = mutableListOf<String>()
        val descriptions = mutableListOf<Pair<String, String?>>()
        val kindAssignments = mutableListOf<Pair<List<String>, String?>>()
        val kindCreates = mutableListOf<Pair<String, String>>()
        val kindUpdates = mutableListOf<KindUpdate>()
        val kindReorders = mutableListOf<List<String>>()
        val kindDeletes = mutableListOf<String>()
        val clearedFailures = mutableListOf<Pair<LibraryWriteKind, String>>()
        var setDescriptionResult: (String, String?) -> LibraryWriteResult = { id, _ -> LibraryWriteResult.Queued(id) }
        var setKindResult: (List<String>, String?) -> LibraryWriteResult = { _, _ -> LibraryWriteResult.Queued() }
        var createKindResult: (String, String) -> LibraryWriteResult = { _, _ -> LibraryWriteResult.Queued("new-kind") }
        var updateKindResult: (String, String?, String?, Boolean) -> LibraryWriteResult = { id, _, _, _ ->
            LibraryWriteResult.Queued(id)
        }
        var reorderKindsResult: (List<String>) -> LibraryWriteResult = { LibraryWriteResult.Queued() }
        var deleteKindResult: (String) -> LibraryWriteResult = { id -> LibraryWriteResult.Queued(id) }
        var renameOutcome: (String, String) -> LibraryWriteResult = { id, _ -> LibraryWriteResult.Queued(id) }
        var mergeOutcome: (String, String) -> LibraryWriteResult = { _, target -> LibraryWriteResult.Queued(target) }
        var deleteOutcome: Boolean = true
        var related = emptyList<page.nostos.shared.repository.RelatedNote>()
        var bookPeers = emptyList<page.nostos.shared.repository.RelatedNote>()
        var failSave = false
        var nextTopic = 1

        suspend fun addTopicToNotes(
            ids: List<String>,
            topicId: String,
        ): Int {
            topicAdds += ids to topicId
            var changed = 0
            annotations.value =
                annotations.value.map { annotation ->
                    if (annotation.id in ids && annotation.deletedAtMillis == null && topicId !in annotation.topicIds) {
                        changed++
                        annotation.copy(topicIds = annotation.topicIds + topicId)
                    } else {
                        annotation
                    }
                }
            return changed
        }

        suspend fun relatedNotes(
            noteId: String,
            limit: Int,
        ) = related.take(limit)

        suspend fun moreFromBook(
            noteId: String,
            limit: Int,
        ) = bookPeers.take(limit)

        suspend fun restoreNote(id: String): Boolean {
            if (annotations.value.any { it.id == id }) return true
            val original = SampleData.annotations.firstOrNull { it.id == id } ?: return false
            annotations.value = annotations.value + original
            return true
        }

        suspend fun deleteNotes(ids: List<String>): Boolean {
            annotations.value = annotations.value.filterNot { it.id in ids }
            return true
        }

        suspend fun restoreNotes(ids: List<String>): Boolean {
            val restored =
                SampleData.annotations.filter { it.id in ids && annotations.value.none { existing -> existing.id == it.id } }
            annotations.value = annotations.value + restored
            return true
        }

        suspend fun saveNote(draft: NoteEditDraft): Boolean {
            if (failSave) return false
            noteDrafts += draft
            annotations.value =
                annotations.value.map { annotation ->
                    if (annotation.id == draft.id) {
                        annotation.copy(
                            content = draft.content,
                            topicIds = draft.topicIds,
                            highlightColour = draft.highlightColour,
                        )
                    } else {
                        annotation
                    }
                }
            return true
        }

        suspend fun saveTopic(draft: TopicDraft): String {
            topicDrafts += draft
            val id = draft.id
            if (id == null) {
                val trimmed = draft.name.trim()
                val existing = topics.value.firstOrNull { it.normalizedName == trimmed.uppercase() }
                if (existing != null) return existing.id
                val createdId = "new-topic-${nextTopic++}"
                topics.value =
                    topics.value +
                    Topic(
                        id = createdId,
                        name = trimmed,
                        normalizedName = trimmed.uppercase(),
                        description = draft.description,
                        kindId = draft.kindId,
                        kindSource = draft.kindSource,
                    )
                return createdId
            }
            topics.value =
                topics.value.map { topic ->
                    if (topic.id == id) {
                        topic.copy(
                            description = draft.description?.trim()?.takeIf { it.isNotEmpty() },
                            kindId = draft.kindId,
                            kindSource = draft.kindSource,
                        )
                    } else {
                        topic
                    }
                }
            return id
        }

        fun viewModel(
            savedState: SavedStateHandle = SavedStateHandle(),
            initialTopicId: String? = null,
        ): NotesViewModel =
            NotesViewModel(
                observeAnnotations = { annotations },
                observeBooks = { books },
                observeTopics = { topics },
                observeTopicKinds = { kinds },
                saveNoteText = { _, _ -> true },
                deleteNote = { true },
                restoreNote = ::restoreNote,
                savedState = savedState,
                initialTopicId = initialTopicId,
                saveNote = ::saveNote,
                saveTopic = ::saveTopic,
                deleteNotes = ::deleteNotes,
                restoreNotes = ::restoreNotes,
                addTopicToNotes = ::addTopicToNotes,
                relatedNotes = ::relatedNotes,
                moreFromBook = ::moreFromBook,
                observeFeatures = { features },
                observeTopicFailures = { failures },
                writes =
                    BrainWriteActions(
                        renameTopic = { id, name ->
                            renames += id to name
                            renameOutcome(id, name)
                        },
                        mergeTopic = { id, targetId ->
                            merges += id to targetId
                            mergeOutcome(id, targetId)
                        },
                        deleteTopic = { id ->
                            deletes += id
                            deleteOutcome
                        },
                        setDescription = { id, text ->
                            descriptions += id to text
                            setDescriptionResult(id, text)
                        },
                        setKind = { ids, kindId ->
                            kindAssignments += ids to kindId
                            setKindResult(ids, kindId)
                        },
                        createKind = { name, colorKey ->
                            kindCreates += name to colorKey
                            createKindResult(name, colorKey)
                        },
                        updateKind = { id, name, colorKey, swapColor ->
                            kindUpdates += KindUpdate(id, name, colorKey, swapColor)
                            updateKindResult(id, name, colorKey, swapColor)
                        },
                        reorderKinds = { ids ->
                            kindReorders += ids
                            reorderKindsResult(ids)
                        },
                        deleteKind = { id ->
                            kindDeletes += id
                            deleteKindResult(id)
                        },
                        clearFailure = { kind, entityId ->
                            clearedFailures += kind to entityId
                        },
                    ),
            )
    }

    private fun unsortedAnnotation(
        id: String,
        updatedAtMillis: Long,
        content: String = "Unsorted thought",
    ): Annotation =
        SampleData.annotations
            .first()
            .copy(
                id = id,
                bookId = SampleData.MIDDLEMARCH_ID,
                kind = AnnotationKind.Note,
                selectedText = "Quote for $id",
                content = content,
                topicIds = emptyList(),
                updatedAtMillis = updatedAtMillis,
                createdAtMillis = updatedAtMillis,
            )

    @Test
    fun placesFiltersCountsBookFilterAndOrderWork(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeBrain()
            val untagged = unsortedAnnotation("untagged", SampleData.DECEMBER_10 + 5_000)
            fake.annotations.value = SampleData.annotations + untagged
            val viewModel = fake.viewModel()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()

            var state = viewModel.state.value
            assertEquals(6, state.totalNotes)
            assertEquals(2, state.passagesCount)
            assertEquals(1, state.unsortedCount)
            assertTrue(state.availableBooks.any { it.bookId == SampleData.MIDDLEMARCH_ID })

            viewModel.setPlace(BrainPlace.Passages)
            runCurrent()
            state = viewModel.state.value
            assertEquals(
                listOf(SampleData.ANNOTATION_ISHMAEL, SampleData.ANNOTATION_UNHISTORIC),
                state.groups.flatMap { it.notes }.map { it.annotation.id },
            )
            assertTrue(state.groups.flatMap { it.notes }.all { it.annotation.kind == AnnotationKind.Passage })

            viewModel.setPlace(BrainPlace.Unsorted)
            runCurrent()
            state = viewModel.state.value
            assertEquals(listOf("untagged"), state.groups.flatMap { it.notes }.map { it.annotation.id })

            viewModel.setPlace(BrainPlace.All)
            viewModel.setBookFilter(SampleData.MIDDLEMARCH_ID)
            runCurrent()
            state = viewModel.state.value
            assertEquals(SampleData.MIDDLEMARCH_ID, state.bookFilterId)
            assertEquals(
                setOf("untagged", SampleData.ANNOTATION_SILENCE, SampleData.ANNOTATION_UNHISTORIC),
                state.groups
                    .flatMap { it.notes }
                    .map { it.annotation.id }
                    .toSet(),
            )

            viewModel.setBookFilter(null)
            viewModel.setOrder(NotesOrder.Newest)
            runCurrent()
            state = viewModel.state.value
            val flatNewest = state.groups.single()
            assertEquals(NotesViewModel.FLAT_GROUP_KEY, flatNewest.key)
            assertEquals(6, flatNewest.notes.size)
            assertEquals(
                "untagged",
                flatNewest.notes
                    .first()
                    .annotation.id,
            )
            assertTrue(flatNewest.notes.zipWithNext().all { (a, b) -> a.annotation.updatedAtMillis >= b.annotation.updatedAtMillis })

            viewModel.setOrder(NotesOrder.Oldest)
            runCurrent()
            val flatOldest =
                viewModel.state.value.groups
                    .single()
            assertEquals(
                SampleData.ANNOTATION_UNHISTORIC,
                flatOldest.notes
                    .first()
                    .annotation.id,
            )
            assertTrue(flatOldest.notes.zipWithNext().all { (a, b) -> a.annotation.updatedAtMillis <= b.annotation.updatedAtMillis })
        }

    @Test
    fun sortOneByOneAdvancesTagsSkipsAndCreatesTopics(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeBrain()
            val first = unsortedAnnotation("unsorted-1", SampleData.DECEMBER_10 + 2_000)
            val second = unsortedAnnotation("unsorted-2", SampleData.DECEMBER_10 + 1_000)
            fake.annotations.value = SampleData.annotations + first + second
            val viewModel = fake.viewModel()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()

            viewModel.startTriage()
            runCurrent()
            var triage = viewModel.state.value.triage
            assertNotNull(triage)
            assertEquals(2, triage!!.total)
            assertEquals(0, triage.index)
            assertEquals("unsorted-1", triage.note?.annotation?.id)

            viewModel.triageToggleTopic(SampleData.TOPIC_ATTENTION)
            runCurrent()
            assertEquals(
                listOf(SampleData.TOPIC_ATTENTION),
                viewModel.state.value.triage
                    ?.selectedTopicIds,
            )

            viewModel.triageSaveAndNext()
            runCurrent()
            assertEquals(1, fake.noteDrafts.size)
            assertEquals("unsorted-1", fake.noteDrafts.single().id)
            assertTrue(
                fake.noteDrafts
                    .single()
                    .topicIds
                    .contains(SampleData.TOPIC_ATTENTION),
            )
            triage = viewModel.state.value.triage
            assertNotNull(triage)
            assertEquals(1, triage!!.index)
            assertEquals("unsorted-2", triage.note?.annotation?.id)
            assertTrue(triage.selectedTopicIds.isEmpty())

            viewModel.triagePrevious()
            runCurrent()
            assertEquals(
                0,
                viewModel.state.value.triage
                    ?.index,
            )
            viewModel.triageSkipNext()
            runCurrent()
            assertEquals(
                1,
                viewModel.state.value.triage
                    ?.index,
            )

            viewModel.triageAddTopic("  Fresh idea  ")
            runCurrent()
            val created = fake.topics.value.first { it.name == "Fresh idea" }
            assertEquals("Fresh idea", fake.topicDrafts.last().name)
            assertTrue(
                viewModel.state.value.triage!!
                    .selectedTopicIds
                    .contains(created.id),
            )

            viewModel.triageSaveAndNext()
            runCurrent()
            assertNull(viewModel.state.value.triage)
            assertEquals(2, fake.noteDrafts.size)
            assertTrue(
                fake.noteDrafts
                    .last()
                    .topicIds
                    .contains(created.id),
            )
            val tagged = fake.annotations.value.first { it.id == "unsorted-1" }
            assertTrue(tagged.topicIds.contains(SampleData.TOPIC_ATTENTION))
        }

    @Test
    fun triageFailureKeepsNoteAndSelection(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeBrain()
            fake.annotations.value = SampleData.annotations + unsortedAnnotation("unsorted-1", SampleData.DECEMBER_10 + 2_000)
            fake.failSave = true
            val viewModel = fake.viewModel()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            viewModel.startTriage()
            viewModel.triageToggleTopic(SampleData.TOPIC_MEMORY)
            runCurrent()
            viewModel.triageSaveAndNext()
            runCurrent()
            val failed = viewModel.state.value.triage
            assertNotNull(failed)
            assertTrue(failed!!.failed)
            assertEquals(0, failed.index)
            assertEquals(listOf(SampleData.TOPIC_MEMORY), failed.selectedTopicIds)

            fake.failSave = false
            viewModel.triageSaveAndNext()
            runCurrent()
            assertNull(viewModel.state.value.triage)
            assertEquals(1, fake.noteDrafts.size)
        }

    @Test
    fun topicDetailEditsWordsKindAndNarrowsByCoTopic(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeBrain()
            fake.kinds.value = listOf(personKind)
            val viewModel = fake.viewModel()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()

            viewModel.openTopic(SampleData.TOPIC_ATTENTION)
            runCurrent()
            var detail = viewModel.state.value.topicDetail
            assertNotNull(detail)
            assertEquals(SampleData.TOPIC_ATTENTION, viewModel.state.value.selectedTopicId)
            assertEquals(3, detail!!.noteCount)
            assertEquals(3, detail.bookCount)
            assertEquals(3, detail.notes.size)
            assertEquals(
                "Memory",
                detail.oftenWith
                    .first()
                    .topic.name,
            )
            assertEquals(1, detail.oftenWith.first().sharedNotes)

            viewModel.setTopicWith(SampleData.TOPIC_MEMORY)
            runCurrent()
            detail = viewModel.state.value.topicDetail
            assertEquals(SampleData.TOPIC_MEMORY, detail?.withTopicId)
            assertEquals("Memory", detail?.withTopicName)
            assertEquals(listOf(SampleData.ANNOTATION_CREATURE), detail?.notes?.map { it.annotation.id })
            assertEquals(1, detail?.narrowedCount)

            viewModel.setTopicWith(SampleData.TOPIC_MEMORY)
            runCurrent()
            detail = viewModel.state.value.topicDetail
            assertNull(detail?.withTopicId)
            assertEquals(3, detail?.notes?.size)

            viewModel.saveTopicDescription(SampleData.TOPIC_ATTENTION, "  Owning our focus  ")
            runCurrent()
            assertEquals("Owning our focus", fake.topicDrafts.last().description)
            assertEquals(SampleData.TOPIC_ATTENTION, fake.topicDrafts.last().id)
            assertEquals(
                "Owning our focus",
                viewModel.state.value.topicDetail
                    ?.topic
                    ?.description,
            )

            viewModel.setTopicKind(SampleData.TOPIC_ATTENTION, personKind.id)
            runCurrent()
            assertEquals(personKind.id, fake.topicDrafts.last().kindId)
            assertEquals("reader", fake.topicDrafts.last().kindSource)
            assertEquals(
                personKind.id,
                viewModel.state.value.topicDetail
                    ?.kind
                    ?.id,
            )
            assertEquals(
                personKind.id,
                viewModel.state.value.allTopics
                    .first { it.topic.id == SampleData.TOPIC_ATTENTION }
                    .topic.kindId,
            )

            viewModel.setTopicKind(SampleData.TOPIC_ATTENTION, null)
            runCurrent()
            assertNull(fake.topicDrafts.last().kindId)
            assertNull(fake.topicDrafts.last().kindSource)
            assertNull(
                viewModel.state.value.topicDetail
                    ?.kind,
            )

            viewModel.saveTopicDescription(SampleData.TOPIC_ATTENTION, "   ")
            runCurrent()
            assertNull(fake.topicDrafts.last().description)
            assertNull(
                viewModel.state.value.topicDetail
                    ?.topic
                    ?.description,
            )

            viewModel.closeTopicDetail()
            runCurrent()
            val closed = viewModel.state.value
            assertNull(closed.selectedTopicId)
            assertNull(closed.topicDetail)
            assertNull(closed.focusTopicId)
            assertEquals(NotesGrouping.ByBook, closed.grouping)
            assertEquals(NotesOrder.ByBook, closed.order)
        }

    @Test
    fun topicListSearchSortAndKindFilter(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeBrain()
            fake.kinds.value = listOf(personKind)
            fake.topics.value =
                SampleData.topics.map { topic ->
                    if (topic.id == SampleData.TOPIC_ATTENTION) topic.copy(kindId = personKind.id, kindSource = "reader") else topic
                }
            val viewModel = fake.viewModel()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            assertEquals(
                listOf("Attention", "Memory", "Moral luck", "Freedom"),
                viewModel.state.value.topics
                    .map { it.topic.name },
            )
            assertEquals(
                3,
                viewModel.state.value.topics
                    .first()
                    .noteCount,
            )

            viewModel.updateTopicQuery("mem")
            runCurrent()
            assertEquals(
                listOf("Memory"),
                viewModel.state.value.topics
                    .map { it.topic.name },
            )
            viewModel.updateTopicQuery("")
            runCurrent()

            viewModel.setTopicKindFilter(personKind.id)
            runCurrent()
            assertEquals(
                listOf("Attention"),
                viewModel.state.value.topics
                    .map { it.topic.name },
            )
            viewModel.setTopicKindFilter(NotesViewModel.NO_KIND_FILTER)
            runCurrent()
            assertEquals(
                listOf("Memory", "Moral luck", "Freedom"),
                viewModel.state.value.topics
                    .map { it.topic.name },
            )
            viewModel.setTopicKindFilter(null)
            viewModel.setTopicSort(NotesTopicSort.Alphabetical)
            runCurrent()
            assertEquals(
                listOf("Attention", "Freedom", "Memory", "Moral luck"),
                viewModel.state.value.topics
                    .map { it.topic.name },
            )
            assertFalse(
                viewModel.state.value.topics
                    .any { it.topic.name == "Unknown" },
            )
        }

    @Test
    fun selectionAddsAnExistingTopicOrCreatesOneForEverySelectedNote(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeBrain()
            val viewModel = fake.viewModel()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()

            viewModel.toggleSelecting()
            runCurrent()
            assertTrue(viewModel.state.value.selecting)
            assertTrue(
                viewModel.state.value.selectedIds
                    .isEmpty(),
            )

            viewModel.setSelected(SampleData.ANNOTATION_SILENCE, true)
            viewModel.setSelected(SampleData.ANNOTATION_MIND, true)
            runCurrent()
            assertEquals(
                setOf(SampleData.ANNOTATION_SILENCE, SampleData.ANNOTATION_MIND),
                viewModel.state.value.selectedIds,
            )

            // Silence already has Attention; Mind gets it and keeps Memory and its text.
            viewModel.addTopicToSelection(SampleData.TOPIC_ATTENTION)
            runCurrent()
            assertEquals(
                listOf(
                    listOf(SampleData.ANNOTATION_SILENCE, SampleData.ANNOTATION_MIND) to SampleData.TOPIC_ATTENTION,
                ),
                fake.topicAdds,
            )
            val mind = fake.annotations.value.first { it.id == SampleData.ANNOTATION_MIND }
            assertTrue(SampleData.TOPIC_ATTENTION in mind.topicIds)
            assertTrue(SampleData.TOPIC_MEMORY in mind.topicIds)
            assertEquals(
                SampleData.annotations.first { it.id == SampleData.ANNOTATION_MIND }.content,
                mind.content,
            )
            // Selection stays open after adding a topic.
            assertTrue(viewModel.state.value.selecting)
            assertEquals(2, viewModel.state.value.selectedIds.size)

            viewModel.createTopicForSelection("  Fresh idea  ")
            runCurrent()
            val created = fake.topics.value.first { it.name == "Fresh idea" }
            assertEquals("Fresh idea", fake.topicDrafts.last().name)
            assertEquals(
                listOf(SampleData.ANNOTATION_SILENCE, SampleData.ANNOTATION_MIND) to created.id,
                fake.topicAdds.last(),
            )
            assertEquals(
                2,
                fake.annotations.value.count { created.id in it.topicIds },
            )

            viewModel.setSelected(SampleData.ANNOTATION_MIND, false)
            runCurrent()
            assertEquals(setOf(SampleData.ANNOTATION_SILENCE), viewModel.state.value.selectedIds)
            viewModel.leaveSelection()
            runCurrent()
            assertFalse(viewModel.state.value.selecting)
            assertTrue(
                viewModel.state.value.selectedIds
                    .isEmpty(),
            )
        }

    @Test
    fun bulkKindAssignmentSetsOrClearsSeveralTopics(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeBrain()
            fake.features.value = setOf(ServerFeatures.TOPICS_WRITE)
            val viewModel = fake.viewModel()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()

            var result: LibraryWriteResult? = null
            viewModel.setTopicKinds(
                listOf(SampleData.TOPIC_ATTENTION, SampleData.TOPIC_MEMORY),
                personKind.id,
            ) { result = it }
            runCurrent()
            assertEquals(
                listOf(listOf(SampleData.TOPIC_ATTENTION, SampleData.TOPIC_MEMORY) to personKind.id),
                fake.kindAssignments,
            )
            assertEquals(LibraryWriteResult.Queued(), result)

            viewModel.setTopicKinds(listOf(SampleData.TOPIC_FREEDOM), null) { result = it }
            runCurrent()
            assertEquals(listOf(SampleData.TOPIC_FREEDOM) to null, fake.kindAssignments.last())
            assertEquals(LibraryWriteResult.Queued(), result)

            fake.setKindResult = { _, _ -> LibraryWriteResult.Invalid("unknown topic") }
            viewModel.setTopicKinds(listOf(SampleData.TOPIC_FREEDOM), null) { result = it }
            runCurrent()
            assertEquals(LibraryWriteResult.Invalid("unknown topic"), result)
        }

    @Test
    fun kindCreateRenameRecolourReorderAndDeleteCallTheWrites(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeBrain()
            fake.features.value = setOf(ServerFeatures.TOPICS_WRITE, ServerFeatures.TOPIC_KINDS_WRITE)
            val viewModel = fake.viewModel()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            assertTrue(viewModel.state.value.canWriteKinds)

            var created: LibraryWriteResult? = null
            viewModel.createKind("Place", "kind-2") { created = it }
            runCurrent()
            assertEquals(listOf("Place" to "kind-2"), fake.kindCreates)
            assertEquals(LibraryWriteResult.Queued("new-kind"), created)

            var updated: LibraryWriteResult? = null
            viewModel.updateKind(personKind.id, "People", null, false) { updated = it }
            viewModel.updateKind(personKind.id, null, "kind-2", true) { updated = it }
            runCurrent()
            assertEquals(
                listOf(
                    KindUpdate(personKind.id, "People", null, false),
                    KindUpdate(personKind.id, null, "kind-2", true),
                ),
                fake.kindUpdates,
            )
            assertEquals(LibraryWriteResult.Queued(personKind.id), updated)

            var reordered: LibraryWriteResult? = null
            viewModel.reorderKinds(listOf("kind-2", personKind.id)) { reordered = it }
            runCurrent()
            assertEquals(listOf(listOf("kind-2", personKind.id)), fake.kindReorders)
            assertEquals(LibraryWriteResult.Queued(), reordered)

            var deleted: LibraryWriteResult? = null
            viewModel.deleteKind(personKind.id) { deleted = it }
            runCurrent()
            assertEquals(listOf(personKind.id), fake.kindDeletes)
            assertEquals(LibraryWriteResult.Queued(personKind.id), deleted)
        }

    @Test
    fun deletingAKindClearsTheTopicsListKindFilter(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeBrain()
            fake.features.value = setOf(ServerFeatures.TOPICS_WRITE, ServerFeatures.TOPIC_KINDS_WRITE)
            val viewModel = fake.viewModel()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            viewModel.setTopicKindFilter(personKind.id)
            runCurrent()
            assertEquals(personKind.id, viewModel.state.value.topicKindFilter)

            viewModel.deleteKind(personKind.id) { }
            runCurrent()
            assertNull(viewModel.state.value.topicKindFilter)

            viewModel.setTopicKindFilter(personKind.id)
            runCurrent()
            fake.deleteKindResult = { LibraryWriteResult.Invalid("refused locally") }
            viewModel.deleteKind(personKind.id) { }
            runCurrent()
            assertEquals(personKind.id, viewModel.state.value.topicKindFilter)
        }

    @Test
    fun descriptionAndKindEditsUseWriteRoutesWhenSupported(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeBrain()
            fake.features.value = setOf(ServerFeatures.TOPICS_WRITE)
            val viewModel = fake.viewModel()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            viewModel.openTopic(SampleData.TOPIC_ATTENTION)
            runCurrent()

            viewModel.saveTopicDescription(SampleData.TOPIC_ATTENTION, "  Owning our focus  ")
            runCurrent()
            assertEquals(listOf(SampleData.TOPIC_ATTENTION to "Owning our focus"), fake.descriptions)
            assertTrue(fake.topicDrafts.isEmpty())
            assertFalse(viewModel.state.value.topicSaveError)

            viewModel.setTopicKind(SampleData.TOPIC_ATTENTION, personKind.id)
            runCurrent()
            assertEquals(listOf(listOf(SampleData.TOPIC_ATTENTION) to personKind.id), fake.kindAssignments)
            assertTrue(fake.topicDrafts.isEmpty())

            viewModel.setTopicKind(SampleData.TOPIC_ATTENTION, null)
            runCurrent()
            assertEquals(listOf(SampleData.TOPIC_ATTENTION) to null, fake.kindAssignments.last())

            fake.setDescriptionResult = { _, _ -> LibraryWriteResult.Invalid("too long") }
            viewModel.saveTopicDescription(SampleData.TOPIC_ATTENTION, "More")
            runCurrent()
            assertTrue(viewModel.state.value.topicSaveError)
        }

    @Test
    fun descriptionAndKindEditsFallBackToTheTopicUpsertWithoutTheFeature(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeBrain()
            val viewModel = fake.viewModel()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            viewModel.saveTopicDescription(SampleData.TOPIC_ATTENTION, "Owning our focus")
            viewModel.setTopicKind(SampleData.TOPIC_ATTENTION, personKind.id)
            runCurrent()
            assertTrue(fake.descriptions.isEmpty())
            assertTrue(fake.kindAssignments.isEmpty())
            assertEquals(2, fake.topicDrafts.size)
            assertEquals("Owning our focus", fake.topicDrafts.first().description)
            assertEquals(personKind.id, fake.topicDrafts.last().kindId)
            assertEquals("reader", fake.topicDrafts.last().kindSource)
        }

    @Test
    fun featuresGateTopicAndKindWrites(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeBrain()
            val viewModel = fake.viewModel()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            assertFalse(viewModel.state.value.canWriteTopics)
            assertFalse(viewModel.state.value.canWriteKinds)

            fake.features.value = setOf(ServerFeatures.TOPICS_WRITE)
            runCurrent()
            assertTrue(viewModel.state.value.canWriteTopics)
            assertFalse(viewModel.state.value.canWriteKinds)

            fake.features.value = setOf(ServerFeatures.TOPICS_WRITE, ServerFeatures.TOPIC_KINDS_WRITE)
            runCurrent()
            assertTrue(viewModel.state.value.canWriteKinds)
        }

    @Test
    fun renameOpensTheMergeSurvivorWhenTheFoldedNameExists(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeBrain()
            fake.features.value = setOf(ServerFeatures.TOPICS_WRITE)
            var outcome: LibraryWriteResult? = null
            fake.renameOutcome = { _, _ -> LibraryWriteResult.Queued(SampleData.TOPIC_MEMORY) }
            val viewModel = fake.viewModel()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()

            viewModel.openTopic(SampleData.TOPIC_ATTENTION)
            runCurrent()
            viewModel.renameTopic(SampleData.TOPIC_ATTENTION, "memory") { outcome = it }
            runCurrent()

            assertEquals(listOf(SampleData.TOPIC_ATTENTION to "memory"), fake.renames)
            assertEquals(LibraryWriteResult.Queued(SampleData.TOPIC_MEMORY), outcome)
            assertEquals(SampleData.TOPIC_MEMORY, viewModel.state.value.selectedTopicId)
            assertEquals(SampleData.TOPIC_MEMORY, viewModel.state.value.focusTopicId)

            viewModel.mergeTopic(SampleData.TOPIC_ATTENTION, SampleData.TOPIC_MEMORY) { outcome = it }
            runCurrent()
            assertEquals(listOf(SampleData.TOPIC_ATTENTION to SampleData.TOPIC_MEMORY), fake.merges)
            assertEquals(LibraryWriteResult.Queued(SampleData.TOPIC_MEMORY), outcome)
            assertEquals(SampleData.TOPIC_MEMORY, viewModel.state.value.selectedTopicId)
        }

    @Test
    fun renameKeepsTheSameTopicOpenAndReportsRefusals(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeBrain()
            var outcome: LibraryWriteResult? = null
            fake.renameOutcome = { _, _ -> LibraryWriteResult.Invalid("A topic needs a name.") }
            val viewModel = fake.viewModel()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            viewModel.openTopic(SampleData.TOPIC_ATTENTION)
            runCurrent()

            viewModel.renameTopic(SampleData.TOPIC_ATTENTION, "Focus") { outcome = it }
            runCurrent()
            assertEquals(LibraryWriteResult.Invalid("A topic needs a name."), outcome)
            assertEquals(SampleData.TOPIC_ATTENTION, viewModel.state.value.selectedTopicId)

            fake.renameOutcome = { id, _ -> LibraryWriteResult.Queued(id) }
            viewModel.renameTopic(SampleData.TOPIC_ATTENTION, "Focus") { outcome = it }
            runCurrent()
            assertEquals(LibraryWriteResult.Queued(SampleData.TOPIC_ATTENTION), outcome)
            assertEquals(SampleData.TOPIC_ATTENTION, viewModel.state.value.selectedTopicId)
        }

    @Test
    fun deleteClosesTheDeletedTopicPageAndFailuresCanBeDismissed(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeBrain()
            fake.features.value = setOf(ServerFeatures.TOPICS_WRITE)
            var deleted: Boolean? = null
            val viewModel = fake.viewModel()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            viewModel.openTopic(SampleData.TOPIC_ATTENTION)
            runCurrent()
            assertNotNull(viewModel.state.value.topicDetail)

            viewModel.deleteTopic(SampleData.TOPIC_ATTENTION) { deleted = it }
            runCurrent()
            assertEquals(listOf(SampleData.TOPIC_ATTENTION), fake.deletes)
            assertEquals(true, deleted)
            assertNull(viewModel.state.value.selectedTopicId)
            assertNull(viewModel.state.value.topicDetail)
            assertNull(viewModel.state.value.focusTopicId)
            assertEquals(NotesGrouping.ByBook, viewModel.state.value.grouping)

            val failure =
                LibraryWriteFailure(
                    kind = LibraryWriteKind.Topic,
                    entityId = SampleData.TOPIC_ATTENTION,
                    status = 409,
                    message = "A topic with this name already exists.",
                    failedAtMillis = SampleData.DECEMBER_10,
                )
            fake.failures.value = listOf(failure)
            runCurrent()
            assertEquals(listOf(failure), viewModel.state.value.topicFailures)

            viewModel.clearTopicFailure(LibraryWriteKind.Topic, SampleData.TOPIC_ATTENTION)
            runCurrent()
            assertEquals(listOf(LibraryWriteKind.Topic to SampleData.TOPIC_ATTENTION), fake.clearedFailures)
        }

    @Test
    fun selectionIsPrunedWhenANoteDisappearsAndUndoRestoresTheBatch(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeBrain()
            val viewModel = fake.viewModel()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            viewModel.startSelecting(SampleData.ANNOTATION_SILENCE)
            viewModel.setSelected(SampleData.ANNOTATION_ISHMAEL, true)
            runCurrent()
            viewModel.showNoteContext(SampleData.ANNOTATION_SILENCE)
            runCurrent()

            fake.annotations.value =
                fake.annotations.value.filterNot { it.id == SampleData.ANNOTATION_ISHMAEL }
            runCurrent()
            assertEquals(setOf(SampleData.ANNOTATION_SILENCE), viewModel.state.value.selectedIds)

            viewModel.deleteSelected()
            runCurrent()
            assertFalse(viewModel.state.value.selecting)
            assertTrue(
                viewModel.state.value.selectedIds
                    .isEmpty(),
            )
            assertEquals(
                listOf(SampleData.ANNOTATION_SILENCE),
                viewModel.state.value.undo
                    ?.ids,
            )
            assertTrue(
                viewModel.state.value.groups
                    .flatMap { it.notes }
                    .none { it.annotation.id == SampleData.ANNOTATION_SILENCE },
            )
            viewModel.undoDelete()
            runCurrent()
            assertNull(viewModel.state.value.undo)
            assertTrue(
                viewModel.state.value.groups
                    .flatMap { it.notes }
                    .any { it.annotation.id == SampleData.ANNOTATION_SILENCE },
            )
        }
}
