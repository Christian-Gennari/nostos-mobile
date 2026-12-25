package page.nostos.app.ui.screens.library

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import page.nostos.app.data.LibraryChoices
import page.nostos.app.data.LibraryView
import page.nostos.app.testing.InMemoryLibraryChoicesStore
import page.nostos.app.testing.MainDispatcherRule
import page.nostos.app.testing.SampleData
import page.nostos.shared.repository.Book
import page.nostos.shared.repository.BookPatch
import page.nostos.shared.repository.BookSummary
import page.nostos.shared.repository.BookType
import page.nostos.shared.repository.Collection
import page.nostos.shared.repository.LibraryCounts
import page.nostos.shared.repository.LibraryFilter
import page.nostos.shared.repository.LibrarySort
import page.nostos.shared.repository.LibraryWriteFailure
import page.nostos.shared.repository.LibraryWriteKind
import page.nostos.shared.repository.LibraryWriteResult
import page.nostos.shared.repository.ReadingStatus

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private class FakeLibrary(
        var books: List<BookSummary> = SampleData.summaries,
        var collections: List<Collection> = SampleData.collections,
        var count: Int = books.size,
        var counts: LibraryCounts = LibraryCounts(),
        var booksFlow: MutableStateFlow<List<BookSummary>>? = null,
    ) {
        val requests = mutableListOf<Pair<LibraryFilter, LibrarySort>>()

        fun observeLibrary(
            filter: LibraryFilter,
            sort: LibrarySort,
        ): Flow<List<BookSummary>> {
            requests += filter to sort
            return booksFlow ?: flowOf(books)
        }

        fun observeCollections(): Flow<List<Collection>> = flowOf(collections)

        fun observeBookCount(): Flow<Int> = flowOf(count)

        fun observeCounts(): Flow<LibraryCounts> = flowOf(counts)
    }

    private fun createViewModel(
        fake: FakeLibrary = FakeLibrary(),
        store: InMemoryLibraryChoicesStore = InMemoryLibraryChoicesStore(),
        savedState: SavedStateHandle = SavedStateHandle(),
        onSync: () -> Unit = {},
        onDownloadCollection: (String) -> Unit = {},
        onRemoveCollectionDownloads: (String) -> Unit = {},
        observeCanEditBooks: () -> Flow<Boolean> = { flowOf(true) },
        observeCanDeleteBooks: () -> Flow<Boolean> = { flowOf(true) },
        observeCanManageCollections: () -> Flow<Boolean> = { flowOf(true) },
        observeBookCollectionIds: (String) -> Flow<List<String>> = { flowOf(emptyList()) },
        editBook: suspend (String, BookPatch) -> Unit = { _, _ -> },
        setBookCollections: suspend (String, List<String>) -> Unit = { _, _ -> },
        applyReadingStatus: suspend (String, ReadingStatus) -> Unit = { _, _ -> },
        applyReadingStatusForWork: suspend (String, ReadingStatus) -> Unit = { _, _ -> },
        loadEditions: suspend (String) -> List<Book> = { emptyList() },
        deleteBook: suspend (String) -> Unit = {},
        addBooksToCollection: suspend (List<String>, String) -> Unit = { _, _ -> },
        removeBooksFromCollection: suspend (List<String>, String) -> Unit = { _, _ -> },
        applyReadingStatusBatch: suspend (List<String>, ReadingStatus) -> Unit = { _, _ -> },
        deleteBooks: suspend (List<String>) -> Unit = {},
        createCollection: suspend (String, String?) -> LibraryWriteResult = { _, _ -> LibraryWriteResult.Queued() },
        updateCollection: suspend (String, String, String?) -> LibraryWriteResult = { _, _, _ ->
            LibraryWriteResult.Queued()
        },
        deleteCollection: suspend (String) -> LibraryWriteResult = { LibraryWriteResult.Queued() },
        addFileBook: suspend (String) -> Boolean = { true },
        observeFailures: () -> Flow<List<LibraryWriteFailure>> = { flowOf(emptyList()) },
        resolveFailureName: suspend (LibraryWriteFailure) -> String? = { null },
        clearWriteFailure: suspend (LibraryWriteKind, String) -> Unit = { _, _ -> },
    ): LibraryViewModel =
        LibraryViewModel(
            observeLibrary = fake::observeLibrary,
            observeCollections = fake::observeCollections,
            observeBookCount = fake::observeBookCount,
            observeCounts = fake::observeCounts,
            choicesStore = store,
            savedState = savedState,
            onSync = onSync,
            onDownloadCollection = onDownloadCollection,
            onRemoveCollectionDownloads = onRemoveCollectionDownloads,
            observeCanEditBooks = observeCanEditBooks,
            observeCanDeleteBooks = observeCanDeleteBooks,
            observeCanManageCollections = observeCanManageCollections,
            observeBookCollectionIds = observeBookCollectionIds,
            editBook = editBook,
            setBookCollections = setBookCollections,
            applyReadingStatus = applyReadingStatus,
            applyReadingStatusForWork = applyReadingStatusForWork,
            loadEditions = loadEditions,
            deleteBook = deleteBook,
            addBooksToCollection = addBooksToCollection,
            removeBooksFromCollection = removeBooksFromCollection,
            applyReadingStatusBatch = applyReadingStatusBatch,
            deleteBooks = deleteBooks,
            createCollection = createCollection,
            updateCollection = updateCollection,
            deleteCollection = deleteCollection,
            addFileBook = addFileBook,
            observeFailures = observeFailures,
            resolveFailureName = resolveFailureName,
            clearWriteFailure = clearWriteFailure,
        )

    @Test
    fun buildsLibraryStateFromOneThousandBooksIncludingSearch(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val thousand =
                (1..1000).map { index ->
                    SampleData.summaries[index % SampleData.summaries.size].copy(
                        id = "book-%04d".format(index),
                        title = "Book %04d".format(index),
                        author = "Author %d".format(index % 97),
                    )
                }
            val fake = FakeLibrary(books = thousand, count = 1000)
            val viewModel = createViewModel(fake)
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            val state = viewModel.state.value
            assertTrue(state.loaded)
            assertEquals(1000, state.totalCount)
            assertTrue(state.hasAnyBooks)
            assertEquals(1000, state.books.size)
            assertEquals("book-0001", state.books.first().id)

            viewModel.updateQuery("book 099")
            runCurrent()
            assertEquals(10, viewModel.state.value.books.size)
            assertTrue(
                viewModel.state.value.books
                    .all { it.title.startsWith("Book 099") },
            )

            viewModel.updateQuery("")
            viewModel.setView(LibraryView.List)
            runCurrent()
            assertEquals(LibraryView.List, viewModel.state.value.view)
        }

    @Test
    fun collectionsFlattenAsAnIndentedTreeAndHandleCycles(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val flattened = flattenCollections(SampleData.collections)
            assertEquals(
                listOf("Classics" to 0, "Victorian" to 1, "Philosophy" to 0, "Stoicism" to 1),
                flattened.map { it.name to it.depth },
            )
            val cyclic =
                listOf(
                    Collection("a", "Alpha", "b"),
                    Collection("b", "Beta", "a"),
                    Collection("c", "Child", "a"),
                )
            val result = flattenCollections(cyclic)
            assertEquals(setOf("a", "b", "c"), result.map { it.id }.toSet())
            assertEquals(3, result.size)
        }

    @Test
    fun filterSortViewAndCollectionChoicesAreRememberedAndObserved(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val store =
                InMemoryLibraryChoicesStore(
                    LibraryChoices(
                        view = LibraryView.List,
                        sort = LibrarySort.Title,
                        filter = LibraryFilter(status = ReadingStatus.Reading, collectionId = SampleData.COLLECTION_CLASSICS),
                    ),
                )
            val fake = FakeLibrary()
            val savedState = SavedStateHandle(mapOf(LibraryViewModel.KEY_QUERY to "moby"))
            val viewModel = createViewModel(fake, store, savedState)
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            val initial = viewModel.state.value
            assertEquals(LibraryView.List, initial.view)
            assertEquals(LibrarySort.Title, initial.sort)
            assertEquals(ReadingStatus.Reading, initial.filter.status)
            assertEquals(SampleData.COLLECTION_CLASSICS, initial.filter.collectionId)
            assertEquals("moby", initial.query)
            assertEquals(listOf(SampleData.MOBY_ID), initial.books.map { it.id })
            assertEquals(
                LibraryFilter(status = ReadingStatus.Reading, collectionId = SampleData.COLLECTION_CLASSICS) to LibrarySort.Title,
                fake.requests.last(),
            )

            viewModel.updateQuery("eliot")
            runCurrent()
            assertEquals("eliot", savedState.get<String>(LibraryViewModel.KEY_QUERY))
            assertEquals(
                listOf(SampleData.MIDDLEMARCH_ID, SampleData.MIDDLEMARCH_AUDIO_ID),
                viewModel.state.value.books
                    .map { it.id },
            )

            viewModel.updateQuery("world's classics")
            runCurrent()
            assertEquals(
                listOf(SampleData.MIDDLEMARCH_ID, SampleData.MIDDLEMARCH_AUDIO_ID),
                viewModel.state.value.books
                    .map { it.id },
            )

            viewModel.setSort(LibrarySort.Added)
            viewModel.toggleType(BookType.Audiobook)
            viewModel.toggleStatus(ReadingStatus.Finished)
            viewModel.toggleDownloaded()
            viewModel.toggleCollection(SampleData.COLLECTION_PHILOSOPHY)
            viewModel.toggleView()
            runCurrent()
            val updated = viewModel.state.value
            assertEquals(LibrarySort.Added, updated.sort)
            assertEquals(BookType.Audiobook, updated.filter.type)
            assertEquals(ReadingStatus.Finished, updated.filter.status)
            assertEquals(true, updated.filter.downloaded)
            assertEquals(SampleData.COLLECTION_PHILOSOPHY, updated.filter.collectionId)
            assertEquals(LibraryView.Grid, updated.view)
            assertEquals(updated.sort, store.choices.sort)
            assertEquals(updated.filter, store.choices.filter)
            assertEquals(updated.view, store.choices.view)
            assertEquals(updated.filter to updated.sort, fake.requests.last())
            assertTrue(updated.hasActiveFilters)

            viewModel.clearFilters()
            runCurrent()
            assertEquals(LibraryFilter(), viewModel.state.value.filter)
            assertFalse(viewModel.state.value.hasActiveFilters)

            viewModel.toggleOptions()
            runCurrent()
            assertTrue(viewModel.state.value.optionsOpen)
            assertEquals(true, savedState.get<Boolean>(LibraryViewModel.KEY_OPTIONS))

            viewModel.clearSearchAndFilters()
            runCurrent()
            assertEquals("", viewModel.state.value.query)
            assertEquals(LibraryFilter(), viewModel.state.value.filter)
        }

    @Test
    fun emptyLibraryAndNoMatchesStatesAndDelayedLoadingAndError(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeLibrary(books = emptyList(), count = 0)
            val viewModel = createViewModel(fake)
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            assertTrue(viewModel.state.value.loaded)
            assertFalse(viewModel.state.value.hasAnyBooks)
            assertTrue(
                viewModel.state.value.books
                    .isEmpty(),
            )

            fake.books = SampleData.summaries
            fake.count = SampleData.summaries.size
            val filtered = createViewModel(fake)
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { filtered.state.collect {} }
            runCurrent()
            filtered.updateQuery("zzzz no match")
            runCurrent()
            assertTrue(filtered.state.value.hasAnyBooks)
            assertTrue(
                filtered.state.value.books
                    .isEmpty(),
            )
            var syncs = 0
            val withSync = createViewModel(fake, onSync = { syncs += 1 })
            withSync.sync()
            assertEquals(1, syncs)

            val slow = MutableStateFlow<List<BookSummary>?>(null)
            val loadingVm =
                LibraryViewModel(
                    observeLibrary = { _, _ -> kotlinx.coroutines.flow.flow { slow.collect { if (it != null) emit(it) } } },
                    observeCollections = { flowOf(emptyList()) },
                    observeBookCount = { flowOf(1000) },
                    choicesStore = InMemoryLibraryChoicesStore(),
                    savedState = SavedStateHandle(),
                )
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { loadingVm.state.collect {} }
            runCurrent()
            assertFalse(loadingVm.state.value.loading)
            advanceTimeBy(300)
            runCurrent()
            assertTrue(loadingVm.state.value.loading)
            slow.value = SampleData.summaries
            runCurrent()
            assertFalse(loadingVm.state.value.loading)
            assertTrue(loadingVm.state.value.loaded)
        }

    @Test
    fun multiEditionWorkKeepsEditionMetadataAndAppearsOnceInSearch(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val grouped =
                SampleData.summaries
                    .first { it.id == SampleData.MIDDLEMARCH_ID }
                    .copy(
                        editionCount = 2,
                        editionTypes = listOf(BookType.Ebook, BookType.Audiobook),
                    )
            val other = SampleData.summaries.first { it.id == SampleData.MOBY_ID }
            val fake = FakeLibrary(books = listOf(grouped, other), count = 2)
            val viewModel = createViewModel(fake)
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()

            assertEquals(2, viewModel.state.value.totalCount)
            assertEquals(2, viewModel.state.value.books.size)
            val books = viewModel.state.value.books
            val shown = books.first { it.id == SampleData.MIDDLEMARCH_ID }
            assertEquals(2, shown.editionCount)
            assertEquals(listOf(BookType.Ebook, BookType.Audiobook), shown.editionTypes)

            viewModel.updateQuery("eliot")
            runCurrent()
            val searched = viewModel.state.value.books
            assertEquals(listOf(SampleData.MIDDLEMARCH_ID), searched.map { it.id })
            assertEquals(2, searched.single().editionCount)
        }

    @Test
    fun selectedCollectionExposesDownloadAndRemoveActions(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val downloads = mutableListOf<String>()
            val removals = mutableListOf<String>()
            val viewModel =
                createViewModel(
                    onDownloadCollection = { downloads += it },
                    onRemoveCollectionDownloads = { removals += it },
                )
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            assertTrue(viewModel.state.value.selectedCollection == null)

            viewModel.toggleCollection(SampleData.COLLECTION_CLASSICS)
            runCurrent()
            val selected = viewModel.state.value.selectedCollection
            assertEquals(SampleData.COLLECTION_CLASSICS, selected?.id)
            assertEquals("Classics", selected?.name)

            viewModel.downloadSelectedCollection()
            viewModel.downloadCollection(SampleData.COLLECTION_PHILOSOPHY)
            viewModel.removeSelectedCollectionDownloads()
            viewModel.removeCollectionDownloads(SampleData.COLLECTION_VICTORIAN)
            assertEquals(
                listOf(SampleData.COLLECTION_CLASSICS, SampleData.COLLECTION_PHILOSOPHY),
                downloads,
            )
            assertEquals(
                listOf(SampleData.COLLECTION_CLASSICS, SampleData.COLLECTION_VICTORIAN),
                removals,
            )

            viewModel.toggleCollection(SampleData.COLLECTION_CLASSICS)
            runCurrent()
            assertTrue(viewModel.state.value.selectedCollection == null)
        }

    @Test
    fun favouritesUnsortedAndPdfFiltersPersistObserveCountsAndClear(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val counts =
                LibraryCounts(
                    all = 9,
                    notStarted = 2,
                    reading = 2,
                    favourites = 4,
                    finished = 2,
                    unsorted = 3,
                    audiobooks = 2,
                    ebooks = 5,
                    pdfs = 1,
                    physical = 1,
                    collections = mapOf(SampleData.COLLECTION_CLASSICS to 2),
                )
            val fake = FakeLibrary(counts = counts)
            val store = InMemoryLibraryChoicesStore()
            val viewModel = createViewModel(fake, store)
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            assertEquals(counts, viewModel.state.value.counts)

            viewModel.toggleFavourites()
            runCurrent()
            assertEquals(true, viewModel.state.value.filter.favourites)
            assertEquals(true, store.choices.filter.favourites)
            assertTrue(viewModel.state.value.hasActiveFilters)
            assertEquals(LibraryFilter(favourites = true) to LibrarySort.Recent, fake.requests.last())

            viewModel.toggleStatus(ReadingStatus.Reading)
            runCurrent()
            assertEquals(ReadingStatus.Reading, viewModel.state.value.filter.status)
            assertNull(viewModel.state.value.filter.favourites)

            viewModel.toggleUnsorted()
            runCurrent()
            assertEquals(true, viewModel.state.value.filter.unsorted)
            assertNull(viewModel.state.value.filter.status)
            assertNull(viewModel.state.value.filter.favourites)

            viewModel.toggleType(BookType.Ebook)
            runCurrent()
            assertEquals(BookType.Ebook, viewModel.state.value.filter.type)

            viewModel.toggleFormat()
            runCurrent()
            assertEquals(LibraryFilter.FORMAT_PDF, viewModel.state.value.filter.format)
            assertNull(viewModel.state.value.filter.type)
            assertEquals(LibraryFilter.FORMAT_PDF, store.choices.filter.format)

            viewModel.toggleFormat()
            runCurrent()
            assertNull(viewModel.state.value.filter.format)

            viewModel.toggleFavourites()
            runCurrent()
            assertEquals(true, viewModel.state.value.filter.favourites)
            viewModel.clearFilters()
            runCurrent()
            assertEquals(LibraryFilter(), viewModel.state.value.filter)
            assertFalse(viewModel.state.value.hasActiveFilters)
            assertNull(store.choices.filter.favourites)
            assertNull(store.choices.filter.unsorted)
            assertNull(store.choices.filter.format)
        }

    @Test
    fun quickActionsEditFavouriteRatingCollectionsSelectAndDelete(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val edits = mutableListOf<Pair<String, BookPatch>>()
            val deletions = mutableListOf<String>()
            val memberships = MutableStateFlow(listOf(SampleData.COLLECTION_PHILOSOPHY))
            val savedCollections = mutableListOf<List<String>>()
            val savedState = SavedStateHandle()
            val viewModel =
                createViewModel(
                    savedState = savedState,
                    observeBookCollectionIds = { memberships },
                    editBook = { id, patch -> edits += id to patch },
                    setBookCollections = { _, ids ->
                        savedCollections += ids
                        memberships.value = ids
                    },
                    deleteBook = { id -> deletions += id },
                )
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()

            viewModel.openQuickActions(SampleData.MOBY_ID)
            runCurrent()
            assertEquals(
                SampleData.MOBY_ID,
                viewModel.state.value.quickActions
                    ?.book
                    ?.id,
            )

            viewModel.setFavourite(SampleData.MOBY_ID, true)
            viewModel.setRating(SampleData.MOBY_ID, 4)
            viewModel.setRating(SampleData.MOBY_ID, 9)
            runCurrent()
            assertEquals(
                listOf(
                    SampleData.MOBY_ID to BookPatch(favourite = true),
                    SampleData.MOBY_ID to BookPatch(rating = 4),
                    SampleData.MOBY_ID to BookPatch(rating = 5),
                ),
                edits,
            )

            viewModel.openBookCollections(SampleData.MOBY_ID)
            runCurrent()
            assertNull(viewModel.state.value.quickActions)
            assertEquals(
                SampleData.MOBY_ID,
                viewModel.state.value.bookCollections
                    ?.bookId,
            )
            assertEquals(
                setOf(SampleData.COLLECTION_PHILOSOPHY),
                viewModel.state.value.bookCollections
                    ?.selectedIds,
            )

            viewModel.toggleBookCollection(SampleData.COLLECTION_CLASSICS)
            runCurrent()
            assertEquals(
                setOf(SampleData.COLLECTION_PHILOSOPHY, SampleData.COLLECTION_CLASSICS),
                viewModel.state.value.bookCollections
                    ?.selectedIds,
            )
            viewModel.toggleBookCollection(SampleData.COLLECTION_PHILOSOPHY)
            runCurrent()
            assertEquals(
                setOf(SampleData.COLLECTION_CLASSICS),
                viewModel.state.value.bookCollections
                    ?.selectedIds,
            )
            assertEquals(
                listOf(
                    listOf(SampleData.COLLECTION_PHILOSOPHY, SampleData.COLLECTION_CLASSICS).sorted(),
                    listOf(SampleData.COLLECTION_CLASSICS),
                ),
                savedCollections,
            )
            viewModel.dismissBookCollections()
            runCurrent()
            assertNull(viewModel.state.value.bookCollections)

            viewModel.openQuickActions(SampleData.MOBY_ID)
            viewModel.startSelection(SampleData.MOBY_ID)
            runCurrent()
            assertTrue(viewModel.state.value.selecting)
            assertEquals(setOf(SampleData.MOBY_ID), viewModel.state.value.selectedIds)
            assertNull(viewModel.state.value.quickActions)
            assertEquals(true, savedState.get<Boolean>(LibraryViewModel.KEY_SELECTING))
            assertEquals(listOf(SampleData.MOBY_ID), savedState.get<ArrayList<String>>(LibraryViewModel.KEY_SELECTED_IDS))

            viewModel.requestDeleteBook(SampleData.MOBY_ID)
            runCurrent()
            val dialog = viewModel.state.value.dialog
            assertTrue(dialog is LibraryDialogState.DeleteBook)
            assertEquals("Moby-Dick", (dialog as LibraryDialogState.DeleteBook).title)
            viewModel.dismissDialog()
            runCurrent()
            assertNull(viewModel.state.value.dialog)
            assertTrue(deletions.isEmpty())

            viewModel.requestDeleteBook(SampleData.MOBY_ID)
            viewModel.confirmDialog()
            runCurrent()
            assertNull(viewModel.state.value.dialog)
            assertEquals(listOf(SampleData.MOBY_ID), deletions)
        }

    @Test
    fun finishingOneEditionOfSeveralFollowsTheWebRule(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val statusCalls = mutableListOf<Pair<String, ReadingStatus>>()
            val workCalls = mutableListOf<Pair<String, ReadingStatus>>()
            val audioEdition = SampleData.bookFor(SampleData.MIDDLEMARCH_AUDIO_ID)!!
            val finishedEdition = audioEdition.copy(id = "finished-edition", readingStatus = ReadingStatus.Finished)
            var editions = listOf(audioEdition, finishedEdition)
            val viewModel =
                createViewModel(
                    loadEditions = { editions },
                    applyReadingStatus = { id, status -> statusCalls += id to status },
                    applyReadingStatusForWork = { id, status -> workCalls += id to status },
                )
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()

            viewModel.setReadingStatus(SampleData.MIDDLEMARCH_ID, ReadingStatus.Finished)
            runCurrent()
            assertEquals(
                listOf(SampleData.MIDDLEMARCH_AUDIO_ID),
                viewModel.state.value.finishPrompt
                    ?.otherEditions
                    ?.map { it.id },
            )
            assertEquals(
                SampleData.MIDDLEMARCH_ID,
                viewModel.state.value.finishPrompt
                    ?.bookId,
            )
            assertTrue(statusCalls.isEmpty())
            assertTrue(workCalls.isEmpty())

            viewModel.dismissFinishPrompt()
            runCurrent()
            assertNull(viewModel.state.value.finishPrompt)
            assertTrue(statusCalls.isEmpty())

            viewModel.setReadingStatus(SampleData.MIDDLEMARCH_ID, ReadingStatus.Finished)
            runCurrent()
            viewModel.confirmFinishAllEditions()
            runCurrent()
            assertNull(viewModel.state.value.finishPrompt)
            assertEquals(listOf(SampleData.MIDDLEMARCH_ID to ReadingStatus.Finished), workCalls)
            assertTrue(statusCalls.isEmpty())

            viewModel.setReadingStatus(SampleData.MIDDLEMARCH_ID, ReadingStatus.Finished)
            runCurrent()
            viewModel.confirmFinishOnlyEdition()
            runCurrent()
            assertEquals(listOf(SampleData.MIDDLEMARCH_ID to ReadingStatus.Finished), statusCalls)

            editions = emptyList()
            viewModel.setReadingStatus(SampleData.MIDDLEMARCH_ID, ReadingStatus.Finished)
            runCurrent()
            assertNull(viewModel.state.value.finishPrompt)
            assertEquals(
                listOf(
                    SampleData.MIDDLEMARCH_ID to ReadingStatus.Finished,
                    SampleData.MIDDLEMARCH_ID to ReadingStatus.Finished,
                ),
                statusCalls,
            )

            viewModel.setReadingStatus(SampleData.MOBY_ID, ReadingStatus.Reading)
            runCurrent()
            assertEquals(SampleData.MOBY_ID to ReadingStatus.Reading, statusCalls.last())

            viewModel.setReadingStatus(SampleData.FRANKENSTEIN_ID, ReadingStatus.Finished)
            runCurrent()
            assertNull(viewModel.state.value.finishPrompt)
            assertEquals(SampleData.FRANKENSTEIN_ID to ReadingStatus.Reading, statusCalls.last())
        }

    @Test
    fun serverFeaturesHideEditDeleteAndCollectionManagementControls(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val viewModel =
                createViewModel(
                    observeCanEditBooks = { flowOf(false) },
                    observeCanDeleteBooks = { flowOf(false) },
                    observeCanManageCollections = { flowOf(false) },
                )
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            assertFalse(viewModel.state.value.canEditBooks)
            assertFalse(viewModel.state.value.canDeleteBooks)
            assertFalse(viewModel.state.value.canManageCollections)
        }

    @Test
    fun selectionTogglesSelectsAllAddsRemovesMarksFinishedAndDeletes(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val addCalls = mutableListOf<Pair<List<String>, String>>()
            val removeCalls = mutableListOf<Pair<List<String>, String>>()
            val batchStatusCalls = mutableListOf<Pair<List<String>, ReadingStatus>>()
            val deleteCalls = mutableListOf<List<String>>()
            val fake = FakeLibrary()
            val savedState = SavedStateHandle()
            val viewModel =
                createViewModel(
                    fake = fake,
                    savedState = savedState,
                    addBooksToCollection = { ids, collectionId -> addCalls += ids to collectionId },
                    removeBooksFromCollection = { ids, collectionId -> removeCalls += ids to collectionId },
                    applyReadingStatusBatch = { ids, status -> batchStatusCalls += ids to status },
                    deleteBooks = { ids -> deleteCalls += ids },
                )
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()

            viewModel.enterSelection()
            runCurrent()
            assertTrue(viewModel.state.value.selecting)
            assertTrue(
                viewModel.state.value.selectedIds
                    .isEmpty(),
            )

            viewModel.toggleSelection(SampleData.MOBY_ID)
            viewModel.toggleSelection(SampleData.MIDDLEMARCH_ID)
            runCurrent()
            assertEquals(setOf(SampleData.MOBY_ID, SampleData.MIDDLEMARCH_ID), viewModel.state.value.selectedIds)
            viewModel.toggleSelection(SampleData.MOBY_ID)
            runCurrent()
            assertEquals(setOf(SampleData.MIDDLEMARCH_ID), viewModel.state.value.selectedIds)

            viewModel.selectAll()
            runCurrent()
            assertEquals(fake.books.map { it.id }.toSet(), viewModel.state.value.selectedIds)

            viewModel.leaveSelection()
            viewModel.enterSelection()
            viewModel.toggleSelection(SampleData.MOBY_ID)
            viewModel.toggleSelection(SampleData.MIDDLEMARCH_ID)
            runCurrent()
            viewModel.addSelectionToCollection(SampleData.COLLECTION_CLASSICS)
            runCurrent()
            assertEquals(1, addCalls.size)
            assertEquals(SampleData.COLLECTION_CLASSICS, addCalls.single().second)
            assertEquals(setOf(SampleData.MOBY_ID, SampleData.MIDDLEMARCH_ID), addCalls.single().first.toSet())
            assertTrue(
                viewModel.state.value.selectedIds
                    .isEmpty(),
            )
            assertTrue(viewModel.state.value.selecting)

            viewModel.toggleCollection(SampleData.COLLECTION_CLASSICS)
            viewModel.selectAll()
            viewModel.toggleSelection(SampleData.MOBY_ID)
            runCurrent()
            viewModel.removeSelectionFromCollection()
            runCurrent()
            assertEquals(1, removeCalls.size)
            assertEquals(SampleData.COLLECTION_CLASSICS, removeCalls.single().second)
            assertTrue(SampleData.MIDDLEMARCH_ID in removeCalls.single().first)
            assertTrue(SampleData.MOBY_ID !in removeCalls.single().first)
            assertTrue(
                viewModel.state.value.selectedIds
                    .isEmpty(),
            )

            viewModel.toggleCollection(SampleData.COLLECTION_CLASSICS)
            viewModel.selectAll()
            runCurrent()
            viewModel.markSelectionFinished()
            runCurrent()
            assertEquals(1, batchStatusCalls.size)
            assertEquals(ReadingStatus.Finished, batchStatusCalls.single().second)
            assertTrue(SampleData.FRANKENSTEIN_ID !in batchStatusCalls.single().first)
            assertTrue(SampleData.MIDDLEMARCH_ID in batchStatusCalls.single().first)
            assertTrue(
                viewModel.state.value.selectedIds
                    .isEmpty(),
            )

            viewModel.selectAll()
            runCurrent()
            viewModel.requestDeleteSelection()
            runCurrent()
            val dialog = viewModel.state.value.dialog
            assertTrue(dialog is LibraryDialogState.DeleteSelection)
            assertEquals(fake.books.size, (dialog as LibraryDialogState.DeleteSelection).bookIds.size)
            viewModel.dismissDialog()
            runCurrent()
            assertNull(viewModel.state.value.dialog)
            assertTrue(deleteCalls.isEmpty())

            viewModel.requestDeleteSelection()
            viewModel.confirmDialog()
            runCurrent()
            assertNull(viewModel.state.value.dialog)
            assertEquals(1, deleteCalls.size)
            assertEquals(fake.books.map { it.id }.toSet(), deleteCalls.single().toSet())
            assertTrue(
                viewModel.state.value.selectedIds
                    .isEmpty(),
            )

            viewModel.leaveSelection()
            runCurrent()
            assertFalse(viewModel.state.value.selecting)
            assertTrue(
                viewModel.state.value.selectedIds
                    .isEmpty(),
            )
            assertEquals(false, savedState.get<Boolean>(LibraryViewModel.KEY_SELECTING))
        }

    @Test
    fun selectionSurvivesRotationAndDropsBooksThatLeaveTheList(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val booksFlow = MutableStateFlow(SampleData.summaries)
            val fake = FakeLibrary(count = SampleData.summaries.size, booksFlow = booksFlow)
            val savedState = SavedStateHandle()
            val first =
                createViewModel(
                    fake = fake,
                    savedState = savedState,
                )
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { first.state.collect {} }
            runCurrent()
            first.enterSelection()
            first.toggleSelection(SampleData.MOBY_ID)
            first.toggleSelection(SampleData.MIDDLEMARCH_ID)
            runCurrent()
            assertEquals(setOf(SampleData.MOBY_ID, SampleData.MIDDLEMARCH_ID), first.state.value.selectedIds)
            assertEquals(
                setOf(SampleData.MOBY_ID, SampleData.MIDDLEMARCH_ID),
                savedState.get<ArrayList<String>>(LibraryViewModel.KEY_SELECTED_IDS)?.toSet(),
            )

            val restored =
                createViewModel(
                    fake = fake,
                    savedState = savedState,
                )
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { restored.state.collect {} }
            runCurrent()
            assertTrue(restored.state.value.selecting)
            assertEquals(setOf(SampleData.MOBY_ID, SampleData.MIDDLEMARCH_ID), restored.state.value.selectedIds)

            // Search hides Middlemarch: it leaves the selection for good.
            restored.updateQuery("moby")
            runCurrent()
            assertEquals(setOf(SampleData.MOBY_ID), restored.state.value.selectedIds)
            restored.updateQuery("")
            runCurrent()
            assertEquals(setOf(SampleData.MOBY_ID), restored.state.value.selectedIds)

            // Removing a book from the library list drops it too.
            booksFlow.value = SampleData.summaries.filter { it.id != SampleData.MOBY_ID }
            runCurrent()
            assertTrue(
                restored.state.value.selectedIds
                    .isEmpty(),
            )
        }

    @Test
    fun collectionsAreCreatedRenamedMovedAndDeletedWithWebValidation(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val createCalls = mutableListOf<Pair<String, String?>>()
            val updateCalls = mutableListOf<Triple<String, String, String?>>()
            val deleteCalls = mutableListOf<String>()
            var deleteResult: LibraryWriteResult = LibraryWriteResult.Queued()
            val fake =
                FakeLibrary(
                    counts =
                        LibraryCounts(
                            collections = mapOf(SampleData.COLLECTION_CLASSICS to 2),
                        ),
                )
            val viewModel =
                createViewModel(
                    fake = fake,
                    createCollection = { name, parentId ->
                        createCalls += name to parentId
                        LibraryWriteResult.Queued("new-id")
                    },
                    updateCollection = { id, name, parentId ->
                        updateCalls += Triple(id, name, parentId)
                        LibraryWriteResult.Queued(id)
                    },
                    deleteCollection = { id ->
                        deleteCalls += id
                        deleteResult
                    },
                )
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()

            viewModel.openCollectionsSheet()
            runCurrent()
            assertTrue(viewModel.state.value.collectionsSheetOpen)
            assertFalse(viewModel.state.value.optionsOpen)

            viewModel.startCreateCollection()
            runCurrent()
            assertEquals(
                CollectionEditorMode.Create(null, null),
                viewModel.state.value.collectionEditor
                    ?.mode,
            )
            viewModel.confirmCollectionEditor()
            runCurrent()
            assertEquals(
                CollectionFormError.NameRequired,
                viewModel.state.value.collectionEditor
                    ?.error,
            )
            assertTrue(createCalls.isEmpty())

            viewModel.updateCollectionEditorName("  Classics  ")
            viewModel.confirmCollectionEditor()
            runCurrent()
            assertEquals(
                CollectionFormError.NameTaken("Classics"),
                viewModel.state.value.collectionEditor
                    ?.error,
            )
            assertTrue(createCalls.isEmpty())

            viewModel.updateCollectionEditorName("  Essays  ")
            viewModel.confirmCollectionEditor()
            runCurrent()
            assertNull(viewModel.state.value.collectionEditor)
            assertEquals(listOf("Essays" to null), createCalls)

            viewModel.startCreateCollection(SampleData.COLLECTION_CLASSICS)
            runCurrent()
            assertEquals(
                CollectionEditorMode.Create(SampleData.COLLECTION_CLASSICS, "Classics"),
                viewModel.state.value.collectionEditor
                    ?.mode,
            )
            viewModel.updateCollectionEditorName("Victorian")
            viewModel.confirmCollectionEditor()
            runCurrent()
            assertEquals(
                CollectionFormError.NameTaken("Victorian"),
                viewModel.state.value.collectionEditor
                    ?.error,
            )
            viewModel.updateCollectionEditorName("Essays")
            viewModel.confirmCollectionEditor()
            runCurrent()
            assertNull(viewModel.state.value.collectionEditor)
            assertEquals("Essays" to SampleData.COLLECTION_CLASSICS, createCalls.last())

            viewModel.startRenameCollection(SampleData.COLLECTION_PHILOSOPHY)
            runCurrent()
            assertEquals(
                "Philosophy",
                viewModel.state.value.collectionEditor
                    ?.name,
            )
            viewModel.updateCollectionEditorName("Classics")
            viewModel.confirmCollectionEditor()
            runCurrent()
            assertEquals(
                CollectionFormError.NameTaken("Classics"),
                viewModel.state.value.collectionEditor
                    ?.error,
            )
            assertTrue(updateCalls.isEmpty())
            viewModel.updateCollectionEditorName("Ideas")
            viewModel.confirmCollectionEditor()
            runCurrent()
            assertNull(viewModel.state.value.collectionEditor)
            assertEquals(Triple(SampleData.COLLECTION_PHILOSOPHY, "Ideas", null), updateCalls.single())

            viewModel.startRenameCollection(SampleData.COLLECTION_VICTORIAN)
            viewModel.confirmCollectionEditor()
            runCurrent()
            assertNull(viewModel.state.value.collectionEditor)
            assertEquals(1, updateCalls.size)

            viewModel.startMoveCollection(SampleData.COLLECTION_PHILOSOPHY)
            runCurrent()
            val move = viewModel.state.value.collectionMove
            assertEquals(SampleData.COLLECTION_PHILOSOPHY, move?.collectionId)
            assertEquals(
                listOf(null, SampleData.COLLECTION_CLASSICS, SampleData.COLLECTION_VICTORIAN),
                move?.destinations?.map { it.id },
            )
            viewModel.confirmMoveCollection(SampleData.COLLECTION_STOICISM)
            runCurrent()
            assertEquals(CollectionError.Cycle, viewModel.state.value.collectionError)
            assertNull(viewModel.state.value.collectionMove)
            assertEquals(1, updateCalls.size)
            viewModel.dismissCollectionError()

            viewModel.startMoveCollection(SampleData.COLLECTION_VICTORIAN)
            runCurrent()
            viewModel.confirmMoveCollection(SampleData.COLLECTION_PHILOSOPHY)
            runCurrent()
            assertNull(viewModel.state.value.collectionMove)
            assertEquals(
                Triple(SampleData.COLLECTION_VICTORIAN, "Victorian", SampleData.COLLECTION_PHILOSOPHY),
                updateCalls.last(),
            )

            viewModel.startMoveCollection(SampleData.COLLECTION_VICTORIAN)
            viewModel.confirmMoveCollection(SampleData.COLLECTION_CLASSICS)
            runCurrent()
            assertEquals(2, updateCalls.size)

            viewModel.toggleCollection(SampleData.COLLECTION_CLASSICS)
            viewModel.requestDeleteCollection(SampleData.COLLECTION_CLASSICS)
            runCurrent()
            val dialog = viewModel.state.value.dialog
            assertTrue(dialog is LibraryDialogState.DeleteCollection)
            assertEquals("Classics", (dialog as LibraryDialogState.DeleteCollection).name)
            assertEquals(2, dialog.bookCount)
            viewModel.confirmDialog()
            runCurrent()
            assertNull(viewModel.state.value.dialog)
            assertEquals(listOf(SampleData.COLLECTION_CLASSICS), deleteCalls)
            assertNull(viewModel.state.value.filter.collectionId)

            deleteResult = LibraryWriteResult.Invalid("Collection has children")
            viewModel.requestDeleteCollection(SampleData.COLLECTION_CLASSICS)
            viewModel.confirmDialog()
            runCurrent()
            assertEquals(CollectionError.HasChildren, viewModel.state.value.collectionError)
            viewModel.dismissCollectionError()
            runCurrent()
            assertNull(viewModel.state.value.collectionError)

            viewModel.closeCollectionsSheet()
            runCurrent()
            assertFalse(viewModel.state.value.collectionsSheetOpen)
        }

    @Test
    fun addBookChooseFileSendsTheChosenDocumentToTheImporter(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val chosen = mutableListOf<String>()
            val viewModel = createViewModel(addFileBook = { uri -> chosen.add(uri) })
            viewModel.addChosenFile("content://docs/novel.epub")
            viewModel.addChosenFile("content://docs/audio.m4b")
            viewModel.addChosenFile("  ")
            runCurrent()
            assertEquals(
                listOf("content://docs/novel.epub", "content://docs/audio.m4b"),
                chosen,
            )
        }

    @Test
    fun aFileThatCannotBeAddedShowsANoticeUntilDismissedOrAnotherFileWorks(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val viewModel = createViewModel(addFileBook = { uri -> uri.endsWith(".epub") })
            backgroundScope.launch { viewModel.state.collect {} }
            viewModel.addChosenFile("content://docs/broken")
            runCurrent()
            assertTrue(viewModel.state.value.fileAddFailed)
            viewModel.dismissFileAddFailure()
            runCurrent()
            assertFalse(viewModel.state.value.fileAddFailed)
            viewModel.addChosenFile("content://docs/broken")
            runCurrent()
            assertTrue(viewModel.state.value.fileAddFailed)
            viewModel.addChosenFile("content://docs/novel.epub")
            runCurrent()
            assertFalse(viewModel.state.value.fileAddFailed)
        }

    @Test
    fun refusedChangesShowServerMessageBookOrCollectionNameAndDismiss(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val failures =
                MutableStateFlow(
                    listOf(
                        LibraryWriteFailure(
                            kind = LibraryWriteKind.BookEdit,
                            entityId = SampleData.MIDDLEMARCH_ID,
                            status = 422,
                            message = "Title cannot be blank.",
                            failedAtMillis = 10L,
                        ),
                        LibraryWriteFailure(
                            kind = LibraryWriteKind.Collection,
                            entityId = SampleData.COLLECTION_CLASSICS,
                            status = 409,
                            message = "A sibling collection named \"Favorites\" already exists.",
                            failedAtMillis = 20L,
                        ),
                        LibraryWriteFailure(
                            kind = LibraryWriteKind.Cover,
                            entityId = SampleData.MOBY_ID,
                            status = 413,
                            message = null,
                            failedAtMillis = 30L,
                        ),
                    ),
                )
            val cleared = mutableListOf<Pair<LibraryWriteKind, String>>()
            val viewModel =
                createViewModel(
                    observeFailures = { failures },
                    resolveFailureName = { failure ->
                        when (failure.kind) {
                            LibraryWriteKind.Collection -> "Classics"
                            else -> null
                        }
                    },
                    clearWriteFailure = { kind, entityId -> cleared += kind to entityId },
                )
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            val notices = viewModel.state.value.failures
            assertEquals(3, notices.size)
            assertEquals("Title cannot be blank.", notices[0].message)
            assertEquals("Middlemarch", notices[0].name)
            assertEquals(LibraryWriteKind.BookEdit, notices[0].kind)
            assertEquals(
                "A sibling collection named \"Favorites\" already exists.",
                notices[1].message,
            )
            assertEquals("Classics", notices[1].name)
            assertNull(notices[2].message)
            assertEquals("Moby-Dick", notices[2].name)

            viewModel.dismissFailure(notices[0])
            runCurrent()
            assertEquals(listOf(LibraryWriteKind.BookEdit to SampleData.MIDDLEMARCH_ID), cleared)

            failures.value = failures.value.drop(1)
            runCurrent()
            assertEquals(2, viewModel.state.value.failures.size)
            assertEquals(
                SampleData.COLLECTION_CLASSICS,
                viewModel.state.value.failures
                    .first()
                    .entityId,
            )
        }
}
