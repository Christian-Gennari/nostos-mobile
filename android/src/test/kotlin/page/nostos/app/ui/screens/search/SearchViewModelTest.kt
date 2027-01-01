package page.nostos.app.ui.screens.search

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import page.nostos.app.R
import page.nostos.app.testing.InMemoryRecentSearchStore
import page.nostos.app.testing.MainDispatcherRule
import page.nostos.app.testing.SampleData
import page.nostos.shared.repository.AnnotationKind
import page.nostos.shared.repository.AnnotationSearchHit
import page.nostos.shared.repository.SearchResults

@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val noteHit =
        AnnotationSearchHit(
            id = SampleData.ANNOTATION_SILENCE,
            bookId = SampleData.MIDDLEMARCH_ID,
            kind = AnnotationKind.Note,
            selectedText = "…we should die of that roar which lies on the other side of silence.",
            content = "The whole book in one sentence.",
            passageTitle = "Chapter 20",
            updatedAtMillis = SampleData.DECEMBER_10,
        )

    private fun resultsFor(query: String): SearchResults =
        when {
            "med" in query -> {
                SearchResults(
                    books = listOf(SampleData.summaries.first { it.title == "Meditations" }),
                    annotations = emptyList(),
                    topics = emptyList(),
                )
            }

            "attention" in query -> {
                SearchResults(
                    books = emptyList(),
                    annotations = listOf(noteHit),
                    topics = listOf(SampleData.topics.first { it.name == "Attention" }),
                )
            }

            else -> {
                SearchResults(emptyList(), emptyList(), emptyList())
            }
        }

    @Test
    fun aNoteOfAnEditionTheLibraryHidesStillNamesItsBook(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val viewModel =
                SearchViewModel(
                    search = { resultsFor(it) },
                    observeBooks = { MutableStateFlow(SampleData.summaries.filterNot { it.id == noteHit.bookId }) },
                    observeEditions = { MutableStateFlow(SampleData.summaries) },
                    recentStore = InMemoryRecentSearchStore(),
                    savedState = SavedStateHandle(),
                )
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            viewModel.updateQuery("attention")
            runCurrent()
            assertEquals(
                "Middlemarch",
                viewModel.state.value.notes
                    .single()
                    .bookTitle,
            )
        }

    @Test
    fun searchesWhileTypingMapsBookTitlesAndIgnoresStaleResults(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val gates = mutableMapOf<String, CompletableDeferred<SearchResults>>()
            val queries = mutableListOf<String>()
            val viewModel =
                SearchViewModel(
                    search = { query ->
                        queries += query
                        val gate = gates[query]
                        if (gate != null) gate.await() else resultsFor(query)
                    },
                    observeBooks = { MutableStateFlow(SampleData.summaries) },
                    observeEditions = { MutableStateFlow(SampleData.summaries) },
                    recentStore = InMemoryRecentSearchStore(),
                    savedState = SavedStateHandle(),
                )
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()

            viewModel.updateQuery("med")
            runCurrent()
            assertEquals(listOf("med"), queries)
            assertEquals(
                listOf("Meditations"),
                viewModel.state.value.books
                    .map { it.title },
            )
            assertTrue(viewModel.state.value.searched)
            assertFalse(viewModel.state.value.searching)

            val slow = CompletableDeferred<SearchResults>()
            gates["att"] = slow
            viewModel.updateQuery("att")
            runCurrent()
            assertTrue(viewModel.state.value.searching)
            assertTrue(viewModel.state.value.searched)

            viewModel.updateQuery("attention")
            runCurrent()
            assertEquals(1, viewModel.state.value.notes.size)
            assertEquals(
                "Middlemarch",
                viewModel.state.value.notes
                    .single()
                    .bookTitle,
            )
            assertEquals(
                SampleData.ANNOTATION_SILENCE,
                viewModel.state.value.notes
                    .single()
                    .hit.id,
            )
            assertEquals(
                listOf("Attention"),
                viewModel.state.value.topics
                    .map { it.name },
            )
            assertFalse(viewModel.state.value.searching)

            // A late answer from the older query must not replace the newer one.
            slow.complete(
                SearchResults(
                    books = listOf(SampleData.summaries.first { it.title == "Walden" }),
                    annotations = emptyList(),
                    topics = emptyList(),
                ),
            )
            runCurrent()
            assertTrue(
                viewModel.state.value.books
                    .isEmpty(),
            )
            assertEquals(1, viewModel.state.value.notes.size)

            viewModel.updateQuery("zzz")
            runCurrent()
            assertTrue(viewModel.state.value.searched)
            assertTrue(viewModel.state.value.isEmpty)

            viewModel.updateQuery("  ")
            runCurrent()
            assertFalse(viewModel.state.value.searched)
            assertTrue(
                viewModel.state.value.books
                    .isEmpty(),
            )
        }

    @Test
    fun keepsRecentSearchesOnlyOnThePhoneWithDedupeAndClear(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val store = InMemoryRecentSearchStore(listOf("older", "Meditations"))
            val viewModel =
                SearchViewModel(
                    search = { resultsFor(it) },
                    observeBooks = { MutableStateFlow(SampleData.summaries) },
                    observeEditions = { MutableStateFlow(SampleData.summaries) },
                    recentStore = store,
                    savedState = SavedStateHandle(),
                )
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            assertEquals(listOf("older", "Meditations"), viewModel.state.value.recentSearches)

            viewModel.updateQuery("med")
            runCurrent()
            viewModel.recordSearch()
            runCurrent()
            assertEquals(listOf("med", "older", "Meditations"), viewModel.state.value.recentSearches)
            assertEquals(listOf("med", "older", "Meditations"), store.load())

            viewModel.updateQuery("MED")
            runCurrent()
            viewModel.recordSearch()
            runCurrent()
            assertEquals(listOf("MED", "older", "Meditations"), viewModel.state.value.recentSearches)

            viewModel.updateQuery("")
            viewModel.recordSearch()
            runCurrent()
            assertEquals(3, viewModel.state.value.recentSearches.size)

            viewModel.clearRecentSearches()
            runCurrent()
            assertTrue(
                viewModel.state.value.recentSearches
                    .isEmpty(),
            )
            assertTrue(store.load().isEmpty())
        }

    @Test
    fun restoresQueryFromSavedStateShowsDelayedLoadingAndHandlesErrors(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val savedState = SavedStateHandle(mapOf(SearchViewModel.KEY_QUERY to "med"))
            val viewModel =
                SearchViewModel(
                    search = { resultsFor(it) },
                    observeBooks = { MutableStateFlow(SampleData.summaries) },
                    observeEditions = { MutableStateFlow(SampleData.summaries) },
                    recentStore = InMemoryRecentSearchStore(),
                    savedState = savedState,
                )
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            assertEquals("med", viewModel.state.value.query)
            assertEquals(
                listOf("Meditations"),
                viewModel.state.value.books
                    .map { it.title },
            )

            val gate = CompletableDeferred<SearchResults>()
            var fail = false
            val slow =
                SearchViewModel(
                    search = { query ->
                        if (fail) throw IllegalStateException("search failed")
                        if (query == "slow") gate.await() else resultsFor(query)
                    },
                    observeBooks = { MutableStateFlow(SampleData.summaries) },
                    observeEditions = { MutableStateFlow(SampleData.summaries) },
                    recentStore = InMemoryRecentSearchStore(),
                    savedState = SavedStateHandle(),
                )
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { slow.state.collect {} }
            runCurrent()
            slow.updateQuery("slow")
            runCurrent()
            assertFalse(slow.state.value.loading)
            advanceTimeBy(300)
            runCurrent()
            assertTrue(slow.state.value.loading)
            gate.complete(SearchResults(emptyList(), emptyList(), emptyList()))
            runCurrent()
            assertFalse(slow.state.value.loading)
            assertTrue(slow.state.value.isEmpty)

            fail = true
            slow.updateQuery("med")
            runCurrent()
            assertTrue(slow.state.value.error)
            fail = false
            slow.retry()
            runCurrent()
            assertFalse(slow.state.value.error)
            assertEquals(
                listOf("Meditations"),
                slow.state.value.books
                    .map { it.title },
            )
        }

    @Test
    fun parsesScopePrefixesAndShowsOnlyTheScopedKind(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val queries = mutableListOf<String>()
            val viewModel =
                SearchViewModel(
                    search = { query ->
                        queries += query
                        resultsFor(query)
                    },
                    observeBooks = { MutableStateFlow(SampleData.summaries) },
                    observeEditions = { MutableStateFlow(SampleData.summaries) },
                    recentStore = InMemoryRecentSearchStore(),
                    savedState = SavedStateHandle(),
                    observeAllTopics = { MutableStateFlow(SampleData.topics) },
                    observeCollections = { MutableStateFlow(SampleData.collections) },
                )
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            assertEquals(ParsedSearchQuery(SearchScope.All, "med"), parseSearchQuery("  med  "))
            assertEquals(ParsedSearchQuery(SearchScope.Commands, "theme"), parseSearchQuery("> theme"))
            assertEquals(ParsedSearchQuery(SearchScope.Topics, ""), parseSearchQuery("#"))
            assertEquals(ParsedSearchQuery(SearchScope.Books, "med"), parseSearchQuery("@med"))

            viewModel.updateQuery("> theme")
            runCurrent()
            assertTrue(queries.isEmpty())
            assertEquals(SearchScope.Commands, viewModel.state.value.scope)
            assertEquals("theme", viewModel.state.value.term)
            assertTrue(viewModel.state.value.searched)
            assertTrue(
                viewModel.state.value.books
                    .isEmpty(),
            )
            assertTrue(
                viewModel.state.value.notes
                    .isEmpty(),
            )
            assertTrue(
                viewModel.state.value.topics
                    .isEmpty(),
            )
            assertTrue(
                viewModel.state.value.collections
                    .isEmpty(),
            )

            viewModel.updateQuery("# attention")
            runCurrent()
            assertEquals(listOf("attention"), queries)
            assertEquals(SearchScope.Topics, viewModel.state.value.scope)
            assertEquals(
                listOf("Attention"),
                viewModel.state.value.topics
                    .map { it.name },
            )
            assertTrue(
                viewModel.state.value.books
                    .isEmpty(),
            )
            assertTrue(
                viewModel.state.value.notes
                    .isEmpty(),
            )

            viewModel.updateQuery("@ med")
            runCurrent()
            assertEquals(listOf("attention", "med"), queries)
            assertEquals(SearchScope.Books, viewModel.state.value.scope)
            assertEquals(
                listOf("Meditations"),
                viewModel.state.value.books
                    .map { it.title },
            )
            assertTrue(
                viewModel.state.value.topics
                    .isEmpty(),
            )
            assertTrue(
                viewModel.state.value.notes
                    .isEmpty(),
            )

            viewModel.updateQuery("@")
            runCurrent()
            assertEquals(SearchScope.Books, viewModel.state.value.scope)
            assertEquals(
                8,
                viewModel.state.value.books.size
                    .coerceAtMost(8),
            )
            assertEquals(SampleData.summaries.take(8), viewModel.state.value.books)
            assertTrue(
                viewModel.state.value.topics
                    .isEmpty(),
            )

            viewModel.updateQuery("#")
            runCurrent()
            assertEquals(SearchScope.Topics, viewModel.state.value.scope)
            assertEquals(SampleData.topics.take(8), viewModel.state.value.topics)
            assertTrue(
                viewModel.state.value.books
                    .isEmpty(),
            )
            assertTrue(
                viewModel.state.value.isEmpty
                    .not(),
            )
        }

    @Test
    fun collectionsAppearOnlyInAllScopeWhenTypedAndRecordSearchesUseTheTerm(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val viewModel =
                SearchViewModel(
                    search = { query ->
                        if (query == "classics") {
                            SearchResults(emptyList(), emptyList(), emptyList())
                        } else {
                            resultsFor(query)
                        }
                    },
                    observeBooks = { MutableStateFlow(SampleData.summaries) },
                    observeEditions = { MutableStateFlow(SampleData.summaries) },
                    recentStore = InMemoryRecentSearchStore(),
                    savedState = SavedStateHandle(),
                    observeAllTopics = { MutableStateFlow(SampleData.topics) },
                    observeCollections = { MutableStateFlow(SampleData.collections) },
                )
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            viewModel.updateQuery("classics")
            runCurrent()
            assertEquals(
                listOf("Classics"),
                viewModel.state.value.collections
                    .map { it.name },
            )
            assertTrue(
                viewModel.state.value.isEmpty
                    .not(),
            )

            viewModel.updateQuery("# classics")
            runCurrent()
            assertTrue(
                viewModel.state.value.collections
                    .isEmpty(),
            )

            viewModel.updateQuery("> classics")
            runCurrent()
            assertTrue(
                viewModel.state.value.collections
                    .isEmpty(),
            )

            viewModel.updateQuery("  Classics  ")
            runCurrent()
            viewModel.recordSearch()
            runCurrent()
            assertEquals(listOf("Classics"), viewModel.state.value.recentSearches)

            viewModel.updateQuery("@ classics")
            runCurrent()
            viewModel.recordSearch()
            runCurrent()
            assertEquals(listOf("classics"), viewModel.state.value.recentSearches)

            viewModel.updateQuery("> classics")
            runCurrent()
            viewModel.recordSearch()
            runCurrent()
            assertEquals(listOf("classics"), viewModel.state.value.recentSearches)
        }

    @Test
    fun commandMatchingUsesLabelSubtitleAndKeywordsWithDiacriticFolding() {
        val commands =
            listOf(
                SearchCommandEntry(
                    id = SearchCommandId.SwitchTheme,
                    label = "Byt till mörkt tema",
                    sub = "Utseende",
                    keywords = "mörkt ljust läge",
                    iconRes = R.drawable.ic_moon,
                ),
                SearchCommandEntry(
                    id = SearchCommandId.GoSettings,
                    label = "Inställningar",
                    sub = "Bibliotek och assistent",
                    keywords = "gå preferenser",
                    iconRes = R.drawable.ic_settings,
                ),
            )
        assertEquals(commands, matchSearchCommands("", commands))
        assertEquals(listOf(SearchCommandId.SwitchTheme), matchSearchCommands("morkt", commands).map { it.id })
        assertEquals(listOf(SearchCommandId.GoSettings), matchSearchCommands("install", commands).map { it.id })
        assertEquals(listOf(SearchCommandId.GoSettings), matchSearchCommands("preferenser", commands).map { it.id })
        assertTrue(matchSearchCommands("zzzz", commands).isEmpty())
    }
}
