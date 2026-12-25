package page.nostos.app.ui.screens.notes

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import page.nostos.app.testing.MainDispatcherRule
import page.nostos.app.testing.SampleData
import page.nostos.shared.repository.Topic
import page.nostos.shared.repository.TopicWritingUsage

@OptIn(ExperimentalCoroutinesApi::class)
class TopicUsedInViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val attention =
        Topic(
            id = "topic-attention",
            name = "Attention",
            normalizedName = "ATTENTION",
            description = null,
            kindId = null,
            kindSource = null,
        )
    private val memory =
        Topic(
            id = "topic-memory",
            name = "Memory",
            normalizedName = "MEMORY",
            description = null,
            kindId = null,
            kindSource = null,
        )

    @Test
    fun topicDetailCarriesUsedInForTheOpenTopicAndUpdatesWithItsFlow(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val annotations = MutableStateFlow(listOf(SampleData.annotations.first()))
            val topics = MutableStateFlow(listOf(attention, memory))
            val attentionUsage =
                MutableStateFlow(
                    listOf(
                        TopicWritingUsage("doc-new", "Newest essay", 30),
                        TopicWritingUsage("doc-old", "Older essay", 10),
                    ),
                )
            val memoryUsage =
                MutableStateFlow(
                    listOf(TopicWritingUsage("doc-memory", "Memory notes", 20)),
                )
            val asked = mutableListOf<String>()
            val viewModel =
                NotesViewModel(
                    observeAnnotations = { annotations },
                    observeBooks = { MutableStateFlow(SampleData.summaries) },
                    observeTopics = { topics },
                    saveNoteText = { _, _ -> true },
                    deleteNote = { true },
                    restoreNote = { true },
                    savedState = SavedStateHandle(),
                    observeTopicWritings = { topicId ->
                        asked += topicId
                        when (topicId) {
                            attention.id -> attentionUsage
                            memory.id -> memoryUsage
                            else -> MutableStateFlow(emptyList())
                        }
                    },
                )
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            assertNull(viewModel.state.value.topicDetail)
            assertTrue(asked.isEmpty())

            viewModel.openTopic(attention.id)
            runCurrent()
            assertEquals(
                listOf("doc-new", "doc-old"),
                viewModel.state.value.topicDetail
                    ?.usedIn
                    ?.map { it.id },
            )
            assertTrue(asked.contains(attention.id))

            attentionUsage.value = listOf(TopicWritingUsage("doc-updated", "Updated essay", 40))
            runCurrent()
            assertEquals(
                listOf("doc-updated"),
                viewModel.state.value.topicDetail
                    ?.usedIn
                    ?.map { it.id },
            )

            viewModel.openTopic(memory.id)
            runCurrent()
            assertEquals(
                listOf("doc-memory"),
                viewModel.state.value.topicDetail
                    ?.usedIn
                    ?.map { it.id },
            )
            assertTrue(asked.contains(memory.id))

            viewModel.closeTopicDetail()
            runCurrent()
            assertNull(viewModel.state.value.topicDetail)
        }
}
