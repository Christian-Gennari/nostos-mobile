package page.nostos.app.ui.screens.notes

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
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

@OptIn(ExperimentalCoroutinesApi::class)
class NotesViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private class FakeNotes {
        val annotations = MutableStateFlow(SampleData.annotations)
        val books = MutableStateFlow(SampleData.summaries)
        val topics = MutableStateFlow(SampleData.topics)
        var updates = mutableListOf<Pair<String, String>>()
        var deletes = mutableListOf<String>()
        var restores = mutableListOf<String>()
        var failSave = false
        var failRestore = false

        suspend fun save(
            id: String,
            content: String,
        ): Boolean {
            if (failSave) return false
            updates += id to content
            annotations.value =
                annotations.value.map { annotation ->
                    if (annotation.id == id) annotation.copy(content = content) else annotation
                }
            return true
        }

        suspend fun delete(id: String): Boolean {
            deletes += id
            annotations.value = annotations.value.filterNot { it.id == id }
            return true
        }

        suspend fun restore(id: String): Boolean {
            restores += id
            if (failRestore) return false
            if (annotations.value.none { it.id == id }) {
                val original = SampleData.annotations.firstOrNull { it.id == id } ?: return false
                annotations.value = annotations.value + original
            }
            return true
        }

        fun viewModel(
            savedState: SavedStateHandle = SavedStateHandle(),
            initialTopicId: String? = null,
        ): NotesViewModel =
            NotesViewModel(
                observeAnnotations = { annotations },
                observeBooks = { books },
                observeTopics = { topics },
                saveNoteText = ::save,
                deleteNote = ::delete,
                restoreNote = ::restore,
                savedState = savedState,
                initialTopicId = initialTopicId,
            )
    }

    @Test
    fun groupsByBookNewestFirstAndSearchesInPlace(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeNotes()
            val viewModel = fake.viewModel()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            val state = viewModel.state.value
            assertTrue(state.loaded)
            assertEquals(5, state.totalNotes)
            assertEquals(
                listOf("Middlemarch", "Frankenstein", "Moby-Dick", "Meditations"),
                state.groups.map { it.title },
            )
            assertEquals(
                listOf(SampleData.ANNOTATION_SILENCE, SampleData.ANNOTATION_UNHISTORIC),
                state.groups
                    .first()
                    .notes
                    .map { it.annotation.id },
            )
            assertEquals("George Eliot", state.groups.first().subtitle)
            assertEquals(
                listOf("Attention"),
                state.groups
                    .first()
                    .notes
                    .first()
                    .topics
                    .map { it.name },
            )

            viewModel.updateQuery("train")
            runCurrent()
            assertEquals(1, viewModel.state.value.groups.size)
            assertEquals(
                SampleData.ANNOTATION_MIND,
                viewModel.state.value.groups
                    .single()
                    .notes
                    .single()
                    .annotation.id,
            )
            assertTrue(
                viewModel.state.value.groups
                    .single()
                    .notes
                    .single()
                    .annotation.topicIds
                    .isNotEmpty(),
            )

            viewModel.updateQuery("moby")
            runCurrent()
            assertEquals(
                listOf(SampleData.ANNOTATION_ISHMAEL),
                viewModel.state.value.groups
                    .single()
                    .notes
                    .map { it.annotation.id },
            )

            viewModel.updateQuery("attention")
            runCurrent()
            assertEquals(3, viewModel.state.value.groups.size)
            assertEquals(
                3,
                viewModel.state.value.groups
                    .sumOf { it.notes.size },
            )

            viewModel.updateQuery("zzzz")
            runCurrent()
            assertTrue(
                viewModel.state.value.groups
                    .isEmpty(),
            )
            assertTrue(viewModel.state.value.totalNotes == 5)
        }

    @Test
    fun groupsByTopicWithMultipleTopicsAndUntaggedFallback(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeNotes()
            fake.annotations.value =
                SampleData.annotations +
                SampleData.annotations.first().copy(
                    id = "untagged",
                    topicIds = emptyList(),
                    content = "No topic here",
                    updatedAtMillis = SampleData.OCTOBER_12,
                )
            val viewModel = fake.viewModel()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            viewModel.setGrouping(NotesGrouping.ByTopic)
            runCurrent()
            val groups = viewModel.state.value.groups
            assertEquals(listOf("Attention", "Memory", "Moral luck", null), groups.map { it.title })
            assertEquals(
                listOf(SampleData.ANNOTATION_SILENCE, SampleData.ANNOTATION_CREATURE, SampleData.ANNOTATION_ISHMAEL),
                groups.first().notes.map { it.annotation.id },
            )
            assertEquals(
                listOf(SampleData.ANNOTATION_CREATURE, SampleData.ANNOTATION_MIND),
                groups[1].notes.map { it.annotation.id },
            )
            assertEquals(listOf("untagged"), groups.last().notes.map { it.annotation.id })
            assertEquals(NotesGrouping.ByTopic, viewModel.state.value.grouping)
        }

    @Test
    fun opensFocusedTopicFromSearchAndClearsIt(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeNotes()
            val savedState = SavedStateHandle()
            val viewModel = fake.viewModel(savedState, initialTopicId = SampleData.TOPIC_MEMORY)
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            val state = viewModel.state.value
            assertEquals(NotesGrouping.ByTopic, state.grouping)
            assertEquals(SampleData.TOPIC_MEMORY, state.focusTopicId)
            assertEquals("Memory", state.focusTopicName)
            assertEquals(listOf("Memory"), state.groups.map { it.title })
            assertEquals(
                listOf(SampleData.ANNOTATION_CREATURE, SampleData.ANNOTATION_MIND),
                state.groups
                    .single()
                    .notes
                    .map { it.annotation.id },
            )
            assertEquals(SampleData.TOPIC_MEMORY, savedState.get<String>(NotesViewModel.KEY_FOCUS_TOPIC))

            viewModel.clearTopicFocus()
            runCurrent()
            assertNull(viewModel.state.value.focusTopicId)
            assertEquals(3, viewModel.state.value.groups.size)

            viewModel.openTopic(SampleData.TOPIC_ATTENTION)
            runCurrent()
            assertEquals(SampleData.TOPIC_ATTENTION, viewModel.state.value.focusTopicId)
            assertEquals("Attention", viewModel.state.value.focusTopicName)
            assertEquals(NotesGrouping.ByTopic, viewModel.state.value.grouping)
            assertEquals(SampleData.TOPIC_ATTENTION, savedState.get<String>(NotesViewModel.KEY_FOCUS_TOPIC))
        }

    @Test
    fun editsNoteTextSavesThroughAppScopeAndRestoresDraftAfterProcessDeath(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeNotes()
            val savedState = SavedStateHandle()
            val viewModel = fake.viewModel(savedState)
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            viewModel.beginEdit(SampleData.ANNOTATION_SILENCE)
            runCurrent()
            val editing = viewModel.state.value.editing!!
            assertEquals(SampleData.ANNOTATION_SILENCE, editing.id)
            assertTrue(editing.text.startsWith("The whole book in one sentence"))
            assertTrue(editing.quote!!.startsWith("…we should die"))
            assertEquals("Middlemarch", editing.bookTitle)
            assertEquals("sage", editing.highlightColour)
            assertEquals(SampleData.ANNOTATION_SILENCE, savedState.get<String>(NotesViewModel.KEY_EDIT_ID))
            assertEquals("sage", savedState.get<String>(NotesViewModel.KEY_EDIT_COLOUR))

            viewModel.updateEditText("A revised note on silence.")
            runCurrent()
            assertEquals("A revised note on silence.", savedState.get<String>(NotesViewModel.KEY_EDIT_TEXT))

            // A new ViewModel with the saved handle restores the draft.
            val restored = fake.viewModel(savedState)
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { restored.state.collect {} }
            runCurrent()
            assertEquals(
                "A revised note on silence.",
                restored.state.value.editing
                    ?.text,
            )
            assertEquals(
                "sage",
                restored.state.value.editing
                    ?.highlightColour,
            )

            fake.failSave = true
            restored.saveEdit()
            runCurrent()
            assertTrue(
                restored.state.value.editing
                    ?.failed == true,
            )
            assertEquals(
                SampleData.ANNOTATION_SILENCE,
                restored.state.value.editing
                    ?.id,
            )

            fake.failSave = false
            restored.saveEdit()
            runCurrent()
            assertNull(restored.state.value.editing)
            assertNull(savedState.get<String>(NotesViewModel.KEY_EDIT_ID))
            assertEquals(
                "A revised note on silence.",
                fake.annotations.value
                    .first { it.id == SampleData.ANNOTATION_SILENCE }
                    .content,
            )
            assertEquals(
                listOf(SampleData.ANNOTATION_SILENCE to "A revised note on silence."),
                fake.updates,
            )

            restored.beginEdit(SampleData.ANNOTATION_MIND)
            runCurrent()
            restored.cancelEdit()
            runCurrent()
            assertNull(restored.state.value.editing)
            assertNull(savedState.get<String>(NotesViewModel.KEY_EDIT_ID))
        }

    @Test
    fun deletesWithUndoAndAutoDismissesAfterSixSeconds(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeNotes()
            val viewModel = fake.viewModel()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()

            viewModel.delete(SampleData.ANNOTATION_ISHMAEL)
            runCurrent()
            assertEquals(listOf(SampleData.ANNOTATION_ISHMAEL), fake.deletes)
            assertEquals(
                SampleData.ANNOTATION_ISHMAEL,
                viewModel.state.value.undo
                    ?.id,
            )
            assertTrue(
                viewModel.state.value.groups
                    .none { group -> group.notes.any { it.annotation.id == SampleData.ANNOTATION_ISHMAEL } },
            )

            viewModel.undoDelete()
            runCurrent()
            assertEquals(listOf(SampleData.ANNOTATION_ISHMAEL), fake.restores)
            assertNull(viewModel.state.value.undo)
            assertTrue(
                viewModel.state.value.groups
                    .any { group -> group.notes.any { it.annotation.id == SampleData.ANNOTATION_ISHMAEL } },
            )

            viewModel.delete(SampleData.ANNOTATION_MIND)
            runCurrent()
            assertEquals(
                SampleData.ANNOTATION_MIND,
                viewModel.state.value.undo
                    ?.id,
            )
            advanceTimeBy(NotesViewModel.UNDO_MILLIS - 1)
            runCurrent()
            assertNotNull(viewModel.state.value.undo)
            advanceTimeBy(1)
            runCurrent()
            assertNull(viewModel.state.value.undo)
        }

    @Test
    fun editsColourAndTopicsWithMentionsAndSavesThemThroughTheRepositoryPath(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeNotes()
            val drafts = mutableListOf<NoteEditDraft>()
            val viewModel =
                NotesViewModel(
                    observeAnnotations = { fake.annotations },
                    observeBooks = { fake.books },
                    observeTopics = { fake.topics },
                    saveNoteText = { id, content ->
                        drafts += NoteEditDraft(id = id, content = content)
                        fake.save(id, content)
                    },
                    saveNote = { draft ->
                        drafts += draft
                        fake.save(draft.id, draft.content)
                    },
                    deleteNote = { true },
                    restoreNote = { true },
                    savedState = SavedStateHandle(),
                )
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            viewModel.beginEdit(SampleData.ANNOTATION_MIND)
            runCurrent()
            assertEquals(
                "blue",
                viewModel.state.value.editing
                    ?.highlightColour,
            )
            assertEquals(
                listOf("Memory"),
                viewModel.state.value.editing
                    ?.topics
                    ?.map { it.name },
            )

            viewModel.updateEditColour("amber")
            viewModel.updateEditText("Revised about silence [[Att")
            runCurrent()
            val mentioning = viewModel.state.value.editing!!
            assertEquals("amber", mentioning.highlightColour)
            assertEquals(listOf("Attention"), mentioning.topicSuggestions.map { it.name })

            viewModel.applyEditTopicSuggestion(SampleData.TOPIC_ATTENTION)
            runCurrent()
            val completed = viewModel.state.value.editing!!
            assertEquals("Revised about silence [[Attention]] ", completed.text)
            assertEquals(listOf("Memory", "Attention"), completed.topics.map { it.name })

            viewModel.removeEditTopic(SampleData.TOPIC_MEMORY)
            runCurrent()
            assertEquals(
                listOf("Attention"),
                viewModel.state.value.editing!!
                    .topics
                    .map { it.name },
            )

            viewModel.saveEdit()
            runCurrent()
            assertEquals(1, drafts.size)
            assertEquals(SampleData.ANNOTATION_MIND, drafts.single().id)
            assertEquals("amber", drafts.single().highlightColour)
            assertEquals(listOf(SampleData.TOPIC_ATTENTION), drafts.single().topicIds)
            assertNull(viewModel.state.value.editing)
        }

    @Test
    fun clipTextJoinsTheQuoteAndTheNote() {
        val note = SampleData.annotations.first { it.id == SampleData.ANNOTATION_SILENCE }
        assertEquals(note.selectedText + "\n\n" + note.content, noteClipText(note))
        assertEquals(note.content, noteClipText(note.copy(selectedText = null)))
        assertEquals(note.selectedText, noteClipText(note.copy(content = " ")))
    }

    @Test
    fun failedRestoreTellsTheUserAndStillDismissesLater(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeNotes()
            fake.failRestore = true
            val viewModel = fake.viewModel()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()

            viewModel.delete(SampleData.ANNOTATION_ISHMAEL)
            runCurrent()
            viewModel.undoDelete()
            runCurrent()
            val failed = viewModel.state.value.undo
            assertNotNull(failed)
            assertEquals(SampleData.ANNOTATION_ISHMAEL, failed!!.id)
            assertTrue(failed.restoreFailed)

            advanceTimeBy(NotesViewModel.UNDO_MILLIS - 1)
            runCurrent()
            assertNotNull(viewModel.state.value.undo)
            advanceTimeBy(1)
            runCurrent()
            assertNull(viewModel.state.value.undo)
        }

    @Test
    fun emptyAndErrorStatesAndDelayedLoading(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeNotes()
            fake.annotations.value = emptyList()
            val viewModel = fake.viewModel()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            assertTrue(viewModel.state.value.loaded)
            assertEquals(0, viewModel.state.value.totalNotes)
            assertTrue(
                viewModel.state.value.groups
                    .isEmpty(),
            )

            val failing =
                NotesViewModel(
                    observeAnnotations = { flow { throw IllegalStateException("closed") } },
                    observeBooks = { flow { throw IllegalStateException("closed") } },
                    observeTopics = { flow { throw IllegalStateException("closed") } },
                    saveNoteText = { _, _ -> true },
                    deleteNote = { true },
                    restoreNote = { true },
                    savedState = SavedStateHandle(),
                )
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { failing.state.collect {} }
            runCurrent()
            assertTrue(failing.state.value.error)
            failing.retry()
            runCurrent()
            assertTrue(failing.state.value.error)

            val slow = MutableStateFlow<List<Annotation>?>(null)
            val loading =
                NotesViewModel(
                    observeAnnotations = { kotlinx.coroutines.flow.flow { slow.collect { if (it != null) emit(it) } } },
                    observeBooks = { MutableStateFlow(SampleData.summaries) },
                    observeTopics = { MutableStateFlow(SampleData.topics) },
                    saveNoteText = { _, _ -> true },
                    deleteNote = { true },
                    restoreNote = { true },
                    savedState = SavedStateHandle(),
                )
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { loading.state.collect {} }
            runCurrent()
            assertFalse(loading.state.value.loading)
            advanceTimeBy(300)
            runCurrent()
            assertTrue(loading.state.value.loading)
            slow.value = SampleData.annotations
            runCurrent()
            assertFalse(loading.state.value.loading)
            assertTrue(loading.state.value.loaded)
        }
}
