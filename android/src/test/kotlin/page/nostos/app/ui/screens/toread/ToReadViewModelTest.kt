package page.nostos.app.ui.screens.toread

import kotlinx.coroutines.CompletableDeferred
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
import page.nostos.app.data.IsbnMetadata
import page.nostos.app.testing.MainDispatcherRule
import page.nostos.app.testing.SampleData
import page.nostos.shared.repository.LibraryWriteFailure
import page.nostos.shared.repository.LibraryWriteKind
import page.nostos.shared.repository.LibraryWriteResult
import page.nostos.shared.repository.ReadingListDraft
import page.nostos.shared.repository.ReadingListEntry
import page.nostos.shared.repository.ReadingListSuggestedBook
import page.nostos.shared.repository.ReadingStatus

@OptIn(ExperimentalCoroutinesApi::class)
class ToReadViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private class Fixture {
        val entries =
            MutableStateFlow(
                listOf(
                    ReadingListEntry(
                        id = "a",
                        title = "Alpha",
                        author = "Author A",
                        notes = "Why A",
                        bookId = SampleData.summaries.first().id,
                        isNextUp = true,
                        nextPosition = 0,
                    ),
                    ReadingListEntry(id = "b", title = "Beta", nextPosition = 1, isNextUp = true),
                    ReadingListEntry(id = "c", title = "Gamma", notes = "Someday"),
                ),
            )
        val books = MutableStateFlow(SampleData.summaries)
        val editions = MutableStateFlow(SampleData.summaries)
        val finishedBookIds = MutableStateFlow(emptySet<String>())
        val pending = MutableStateFlow(2)
        val savedDrafts = mutableListOf<ReadingListDraft>()
        val toggles = mutableListOf<Pair<String, Boolean>>()
        val moves = mutableListOf<Pair<String, Boolean>>()
        val deleted = mutableListOf<String>()
        val restored = mutableListOf<String>()
        val dismissed = mutableListOf<Pair<String, String>>()
        val unlinked = mutableListOf<String>()
        val acquired = mutableListOf<Pair<String, String>>()
        val clearedFailures = mutableListOf<String>()
        val lookupCalls = mutableListOf<String>()
        var online = true
        var lookupResult: IsbnMetadata? = IsbnMetadata(title = "Looked Up", author = "Found Author")
        var lookupHandler: suspend (String) -> IsbnMetadata? = { lookupResult }
        val failures = MutableStateFlow(emptyList<LibraryWriteFailure>())
        val linkSupported = MutableStateFlow(true)
        var changes = 0
        var saveResult: Result<String> = Result.success("ok")
        var saveGate: CompletableDeferred<Unit>? = null
        var deleteResult = true
        var restoreResult = true
        var unlinkResult: LibraryWriteResult = LibraryWriteResult.Queued("a")
        var acquireResult: LibraryWriteResult = LibraryWriteResult.Queued("s")

        fun create(): ToReadViewModel =
            ToReadViewModel(
                observeEntries = { entries },
                observeBooks = { books },
                observeEditions = { editions },
                observePendingCount = { pending },
                saveEntry = { draft ->
                    savedDrafts += draft
                    saveGate?.await()
                    saveResult
                },
                setNextUp = { id, next ->
                    toggles += id to next
                    true
                },
                moveNextUp = { id, up ->
                    moves += id to up
                    true
                },
                deleteEntry = { id ->
                    deleted += id
                    deleteResult
                },
                restoreEntry = { id ->
                    restored += id
                    restoreResult
                },
                dismissSuggestedBook = { entryId, bookId ->
                    dismissed += entryId to bookId
                    true
                },
                observeFinishedBookIds = { finishedBookIds },
                observeFailures = { failures },
                observeLinkSupported = { linkSupported },
                unlinkEntry = { id ->
                    unlinked += id
                    unlinkResult
                },
                markAcquired = { entryId, bookId ->
                    acquired += entryId to bookId
                    acquireResult
                },
                clearFailure = { entityId -> clearedFailures += entityId },
                lookupIsbn = { isbn ->
                    lookupCalls += isbn
                    lookupHandler(isbn)
                },
                isOnline = { online },
                onLocalChange = { changes += 1 },
            )
    }

    @Test
    fun splitsNextUpFromSomedayAndLinksLibraryBooks(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            val state = viewModel.state.value
            assertTrue(state.loaded)
            assertEquals(listOf("Alpha", "Beta"), state.nextUp.map { it.entry.title })
            assertEquals(listOf("Gamma"), state.someday.map { it.entry.title })
            assertEquals(2, state.pendingCount)
            assertNotNull(state.nextUp.first().book)
        }

    @Test
    fun addEditValidatesTitleAndSavesDraftWithLink(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            viewModel.openAdd()
            viewModel.saveEdit()
            runCurrent()
            assertTrue(
                viewModel.state.value.editing
                    ?.missingTitle == true,
            )
            assertTrue(fixture.savedDrafts.isEmpty())

            val book = SampleData.summaries.first()
            viewModel.updateEditTitle("New Book")
            viewModel.updateEditAuthor("Writer")
            viewModel.updateEditNotes("Reason")
            viewModel.updateEditRecommendedBy("Friend")
            viewModel.updateEditIsbn("9780143127741")
            viewModel.updateEditNextUp(true)
            viewModel.selectEditBook(book)
            viewModel.saveEdit()
            runCurrent()
            val draft = fixture.savedDrafts.single()
            assertEquals("New Book", draft.title)
            assertEquals("Writer", draft.author)
            assertEquals("Reason", draft.notes)
            assertEquals("Friend", draft.recommendedBy)
            assertEquals("9780143127741", draft.isbn)
            assertTrue(draft.isNextUp)
            assertEquals(book.id, draft.bookId)
            assertNull(viewModel.state.value.editing)
            assertEquals(1, fixture.changes)
        }

    @Test
    fun editValidationFailureKeepsSheetOpen(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            fixture.saveResult = Result.failure(IllegalStateException("disk"))
            viewModel.openEdit("a")
            viewModel.updateEditTitle("Changed")
            viewModel.saveEdit()
            runCurrent()
            val editing = viewModel.state.value.editing
            assertNotNull(editing)
            assertTrue(editing!!.failed)
            assertFalse(editing.saving)
        }

    @Test
    fun toggleMoveDeleteAndUndoCallLocalWrites(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            viewModel.toggleNextUp("c", true)
            viewModel.moveUp("b")
            viewModel.moveDown("a")
            runCurrent()
            assertEquals(listOf("c" to true), fixture.toggles)
            assertEquals(listOf("b" to true, "a" to false), fixture.moves)

            viewModel.delete("a")
            runCurrent()
            assertEquals(listOf("a"), fixture.deleted)
            assertEquals(
                "a",
                viewModel.state.value.undo
                    ?.id,
            )

            viewModel.undoDelete()
            runCurrent()
            assertEquals(listOf("a"), fixture.restored)
            assertNull(viewModel.state.value.undo)
            assertTrue(fixture.changes >= 3)
        }

    @Test
    fun linkSuggestedSavesLinkAndDismissSuggestionIsLocal(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val suggested =
                ReadingListSuggestedBook(
                    id = SampleData.summaries.last().id,
                    title = SampleData.summaries.last().title,
                    author = SampleData.summaries.last().author,
                )
            fixture.entries.value =
                listOf(
                    ReadingListEntry(
                        id = "s",
                        title = "Wanted",
                        author = "Writer",
                        notes = "Why",
                        recommendedBy = "Friend",
                        isbn = "9780143127741",
                        publishedDate = "2020",
                        suggestedBooks = listOf(suggested),
                    ),
                )
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            assertEquals(
                1,
                viewModel.state.value.someday
                    .single()
                    .entry.visibleSuggestedBooks.size,
            )

            viewModel.linkSuggested("s", suggested.id)
            runCurrent()
            val draft = fixture.savedDrafts.single()
            assertEquals("s", draft.id)
            assertEquals("Wanted", draft.title)
            assertEquals("Writer", draft.author)
            assertEquals("Why", draft.notes)
            assertEquals("Friend", draft.recommendedBy)
            assertEquals("9780143127741", draft.isbn)
            assertEquals("2020", draft.publishedDate)
            assertEquals(suggested.id, draft.bookId)
            assertEquals(1, fixture.changes)

            viewModel.dismissSuggestion("s", suggested.id)
            runCurrent()
            assertEquals(listOf("s" to suggested.id), fixture.dismissed)
        }

    @Test
    fun unlinkClearsTheEditSheetBookAndCallsTheQueuedWrite(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            viewModel.openEdit("a")
            runCurrent()
            val before = viewModel.state.value.editing
            assertNotNull(before)
            assertEquals(SampleData.summaries.first().id, before!!.bookId)
            assertEquals("Middlemarch", before.bookTitle)

            viewModel.unlink("a")
            runCurrent()
            assertEquals(listOf("a"), fixture.unlinked)
            val after = viewModel.state.value.editing
            assertNull(after?.bookId)
            assertNull(after?.bookTitle)
            assertEquals(1, fixture.changes)

            fixture.linkSupported.value = false
            runCurrent()
            assertFalse(viewModel.state.value.linkWritesSupported)
        }

    @Test
    fun unlinkFromBookSelectionOnlyRunsForLinkedEntries(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            viewModel.openEdit("c")
            runCurrent()
            viewModel.selectEditBook(null)
            runCurrent()
            assertTrue(fixture.unlinked.isEmpty())
            assertNull(
                viewModel.state.value.editing
                    ?.bookId,
            )

            viewModel.openEdit("a")
            runCurrent()
            viewModel.selectEditBook(null)
            runCurrent()
            assertEquals(listOf("a"), fixture.unlinked)
            assertNull(
                viewModel.state.value.editing
                    ?.bookId,
            )
        }

    @Test
    fun refusedWritesAppearAndDismissClearsThem(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val failure =
                LibraryWriteFailure(
                    kind = LibraryWriteKind.ReadingList,
                    entityId = "a",
                    status = 409,
                    message = "Could not unlink.",
                    failedAtMillis = 123L,
                )
            fixture.failures.value = listOf(failure)
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            assertEquals(listOf(failure), viewModel.state.value.failures)
            viewModel.dismissFailure("a")
            runCurrent()
            assertEquals(listOf("a"), fixture.clearedFailures)
        }

    @Test
    fun acquireOrdersLinkedAndSuggestedBooksFirstThenMarksAcquired(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val suggested =
                ReadingListSuggestedBook(
                    id = SampleData.summaries[2].id,
                    title = SampleData.summaries[2].title,
                    author = SampleData.summaries[2].author,
                )
            val linked = SampleData.summaries[1]
            fixture.entries.value =
                listOf(
                    ReadingListEntry(
                        id = "s",
                        title = "Wanted",
                        author = "Writer",
                        isbn = "9780143127741",
                        publishedDate = "2020",
                        linkedBookId = linked.id,
                        suggestedBooks = listOf(suggested),
                    ),
                )
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            viewModel.openAcquire("s")
            runCurrent()
            val acquire = viewModel.state.value.acquire
            assertNotNull(acquire)
            assertEquals("s", acquire!!.entryId)
            assertEquals("Wanted", acquire.title)
            assertEquals("9780143127741", acquire.isbn)
            assertEquals("2020", acquire.publishedDate)
            assertEquals(linked.id, acquire.choices.first().id)
            assertEquals(suggested.id, acquire.choices[1].id)
            assertEquals(SampleData.summaries.size, acquire.choices.size)
            assertEquals(
                SampleData.summaries.size,
                acquire.choices
                    .map { it.id }
                    .toSet()
                    .size,
            )

            viewModel.acquireWithBook(suggested.id)
            runCurrent()
            assertEquals(listOf("s" to suggested.id), fixture.acquired)
            assertNull(viewModel.state.value.acquire)
            assertEquals(1, fixture.changes)
        }

    @Test
    fun anEntryLinkedToAnEditionTheLibraryHidesStillNamesItsBook(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val shown = SampleData.summaries.first { it.id == SampleData.MOBY_ID }
            val hidden = shown.copy(id = "hidden-edition", title = "Moby-Dick, annotated")
            fixture.books.value = listOf(shown)
            fixture.editions.value = listOf(shown, hidden)
            fixture.entries.value = listOf(ReadingListEntry(id = "s", title = "Wanted", linkedBookId = hidden.id))
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            assertEquals(
                hidden,
                viewModel.state.value.someday
                    .single()
                    .book,
            )
            viewModel.openEdit("s")
            viewModel.openAcquire("s")
            runCurrent()
            assertEquals(
                hidden.title,
                viewModel.state.value.editing
                    ?.bookTitle,
            )
            assertEquals(
                listOf(hidden.id),
                viewModel.state.value.acquire
                    ?.choices
                    ?.map { it.id },
            )
        }

    @Test
    fun acquireFailureKeepsSheetOpenWithNotice(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            fixture.entries.value = listOf(ReadingListEntry(id = "s", title = "Wanted"))
            fixture.acquireResult = LibraryWriteResult.Invalid("Unknown reading list entry")
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            viewModel.openAcquire("s")
            viewModel.acquireWithBook(SampleData.summaries.first().id)
            runCurrent()
            val acquire = viewModel.state.value.acquire
            assertNotNull(acquire)
            assertFalse(acquire!!.busy)
            assertTrue(acquire.failed)
            assertEquals(0, fixture.changes)
            viewModel.closeAcquire()
            runCurrent()
            assertNull(viewModel.state.value.acquire)
        }

    @Test
    fun typingOrScanningIsbnFillsTitleAndAuthor(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            viewModel.openAdd()
            viewModel.updateEditAuthor("Typed Author")
            viewModel.updateEditIsbn("9780143127741")
            runCurrent()
            val editing = viewModel.state.value.editing
            assertNotNull(editing)
            assertEquals("Looked Up", editing?.title)
            assertEquals("Typed Author", editing?.author)
            assertFalse(editing!!.lookupBusy)
            assertNull(editing.lookupMessage)
            assertEquals(listOf("9780143127741"), fixture.lookupCalls)

            viewModel.openAdd()
            viewModel.openEditScanner()
            runCurrent()
            assertTrue(
                viewModel.state.value.editing
                    ?.scannerOpen == true,
            )
            viewModel.onEditBarcodeScanned("9780143127741")
            runCurrent()
            assertFalse(
                viewModel.state.value.editing
                    ?.scannerOpen == true,
            )
            assertEquals(
                "9780143127741",
                viewModel.state.value.editing
                    ?.isbn,
            )
            assertEquals(
                "Looked Up",
                viewModel.state.value.editing
                    ?.title,
            )
            assertEquals(
                "Found Author",
                viewModel.state.value.editing
                    ?.author,
            )
            assertEquals(2, fixture.lookupCalls.size)

            viewModel.onEditBarcodeScanned("not-a-barcode")
            runCurrent()
            assertEquals(
                ToReadIsbnMessage.InvalidIsbn,
                viewModel.state.value.editing
                    ?.lookupMessage,
            )
        }

    @Test
    fun isbnLookupFailuresAreQuietAndTypingGoesOn(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            fixture.lookupResult = null
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            viewModel.openAdd()
            viewModel.updateEditIsbn("9780143127741")
            runCurrent()
            assertEquals(
                ToReadIsbnMessage.NotFound,
                viewModel.state.value.editing
                    ?.lookupMessage,
            )
            assertTrue(
                viewModel.state.value.editing
                    ?.title
                    .orEmpty()
                    .isEmpty(),
            )
            viewModel.updateEditTitle("Typed Title")
            runCurrent()
            assertNull(
                viewModel.state.value.editing
                    ?.lookupMessage,
            )
            assertEquals(
                "Typed Title",
                viewModel.state.value.editing
                    ?.title,
            )

            fixture.online = false
            fixture.lookupCalls.clear()
            viewModel.updateEditIsbn("0143127748")
            runCurrent()
            assertEquals(
                ToReadIsbnMessage.Unavailable,
                viewModel.state.value.editing
                    ?.lookupMessage,
            )
            assertTrue(fixture.lookupCalls.isEmpty())
            assertEquals(
                "Typed Title",
                viewModel.state.value.editing
                    ?.title,
            )

            fixture.online = true
            fixture.lookupHandler = { throw IllegalStateException("server down") }
            viewModel.updateEditIsbn("0143127748")
            runCurrent()
            assertEquals(
                ToReadIsbnMessage.Unavailable,
                viewModel.state.value.editing
                    ?.lookupMessage,
            )
            viewModel.updateEditAuthor("Still typing")
            runCurrent()
            assertEquals(
                "Still typing",
                viewModel.state.value.editing
                    ?.author,
            )
        }

    @Test
    fun aSecondLookupReplacesTheFirstButNeverTypedWords(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            fixture.lookupResult = IsbnMetadata(title = "Wrong Book", author = "Wrong Author")
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            viewModel.openAdd()
            viewModel.updateEditIsbn("9780143127741")
            runCurrent()
            fixture.lookupResult = IsbnMetadata(title = "Right Book", author = "Right Author")
            viewModel.updateEditIsbn("0143127748")
            runCurrent()
            val second = viewModel.state.value.editing
            assertEquals("Right Book", second?.title)
            assertEquals("Right Author", second?.author)

            viewModel.updateEditTitle("My Title")
            fixture.lookupResult = IsbnMetadata(title = "Another Book", author = "Another Author")
            viewModel.updateEditIsbn("9780143127741")
            runCurrent()
            val third = viewModel.state.value.editing
            assertEquals("My Title", third?.title)
            assertEquals("Another Author", third?.author)
        }

    @Test
    fun staleIsbnLookupDoesNotOverwriteWhileTypingContinues(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val gate = CompletableDeferred<IsbnMetadata?>()
            fixture.lookupHandler = { gate.await() }
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            viewModel.openAdd()
            viewModel.updateEditIsbn("9780143127741")
            runCurrent()
            assertTrue(
                viewModel.state.value.editing
                    ?.lookupBusy == true,
            )
            viewModel.updateEditIsbn("978014312774")
            runCurrent()
            assertFalse(
                viewModel.state.value.editing
                    ?.lookupBusy == true,
            )
            gate.complete(IsbnMetadata(title = "Stale Title", author = "Stale Author"))
            runCurrent()
            val editing = viewModel.state.value.editing
            assertEquals("", editing?.title)
            assertEquals("", editing?.author)
            assertNull(editing?.lookupMessage)
            viewModel.updateEditTitle("My Title")
            viewModel.updateEditAuthor("My Author")
            viewModel.updateEditIsbn("")
            viewModel.saveEdit()
            runCurrent()
            val draft = fixture.savedDrafts.single()
            assertEquals("My Title", draft.title)
            assertEquals("My Author", draft.author)
        }

    @Test
    fun libraryPickerOpensAndAddFromLibrarySavesDraftAndClosesSheet(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            viewModel.openLibraryPicker()
            runCurrent()
            val opened = viewModel.state.value.libraryPicker
            assertNotNull(opened)
            assertFalse(opened!!.busy)
            assertFalse(opened.failed)

            val book = SampleData.summaries[2]
            viewModel.addFromLibrary(book)
            runCurrent()
            val draft = fixture.savedDrafts.single()
            assertEquals("Meditations", draft.title)
            assertEquals("Marcus Aurelius", draft.author)
            assertEquals(book.id, draft.bookId)
            assertFalse(draft.isNextUp)
            assertNull(viewModel.state.value.libraryPicker)
            assertEquals(1, fixture.changes)

            viewModel.openLibraryPicker()
            runCurrent()
            assertNotNull(viewModel.state.value.libraryPicker)
            viewModel.closeLibraryPicker()
            runCurrent()
            assertNull(viewModel.state.value.libraryPicker)
        }

    @Test
    fun addFromLibraryIgnoresListedBooksAndBusyTaps(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val suggestedBook = SampleData.summaries[2]
            fixture.entries.value =
                fixture.entries.value.map { entry ->
                    if (entry.id == "c") {
                        entry.copy(
                            suggestedBooks =
                                listOf(
                                    ReadingListSuggestedBook(
                                        id = suggestedBook.id,
                                        title = suggestedBook.title,
                                        author = suggestedBook.author,
                                    ),
                                ),
                        )
                    } else {
                        entry
                    }
                }
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            viewModel.openLibraryPicker()
            runCurrent()
            viewModel.addFromLibrary(SampleData.summaries.first())
            viewModel.addFromLibrary(suggestedBook)
            runCurrent()
            assertTrue(fixture.savedDrafts.isEmpty())
            assertNotNull(viewModel.state.value.libraryPicker)
            assertFalse(
                viewModel.state.value.libraryPicker
                    ?.busy == true,
            )
            assertFalse(
                viewModel.state.value.libraryPicker
                    ?.failed == true,
            )

            val gate = CompletableDeferred<Unit>()
            fixture.saveGate = gate
            val available = SampleData.summaries[1]
            viewModel.addFromLibrary(available)
            runCurrent()
            assertTrue(
                viewModel.state.value.libraryPicker
                    ?.busy == true,
            )
            assertEquals(1, fixture.savedDrafts.size)
            viewModel.addFromLibrary(available)
            runCurrent()
            assertEquals(1, fixture.savedDrafts.size)
            gate.complete(Unit)
            runCurrent()
            assertNull(viewModel.state.value.libraryPicker)
            assertEquals(1, fixture.changes)
        }

    @Test
    fun addFromLibraryFailureKeepsPickerOpenWithNotice(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            fixture.saveResult = Result.failure(IllegalStateException("disk"))
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            viewModel.openLibraryPicker()
            viewModel.addFromLibrary(SampleData.summaries[1])
            runCurrent()
            val picker = viewModel.state.value.libraryPicker
            assertNotNull(picker)
            assertTrue(picker!!.failed)
            assertFalse(picker.busy)
            assertEquals(0, fixture.changes)
            assertEquals(1, fixture.savedDrafts.size)
            viewModel.closeLibraryPicker()
            runCurrent()
            assertNull(viewModel.state.value.libraryPicker)
        }

    @Test
    fun selectEditBookFillsBlankTitleAndAuthorWithoutOverwritingTypedValues(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            viewModel.openAdd()
            viewModel.selectEditBook(SampleData.summaries.first())
            runCurrent()
            val filled = viewModel.state.value.editing
            assertEquals("Middlemarch", filled?.title)
            assertEquals("George Eliot", filled?.author)
            assertEquals(SampleData.MIDDLEMARCH_ID, filled?.bookId)
            assertEquals("Middlemarch", filled?.bookTitle)

            viewModel.openAdd()
            viewModel.updateEditTitle("My Title")
            viewModel.updateEditAuthor("My Author")
            viewModel.selectEditBook(SampleData.summaries[1])
            runCurrent()
            val kept = viewModel.state.value.editing
            assertEquals("My Title", kept?.title)
            assertEquals("My Author", kept?.author)
            assertEquals(SampleData.MOBY_ID, kept?.bookId)

            viewModel.openAdd()
            viewModel.updateEditAuthor("Typed Author")
            viewModel.selectEditBook(SampleData.summaries.first())
            runCurrent()
            val partial = viewModel.state.value.editing
            assertEquals("Middlemarch", partial?.title)
            assertEquals("Typed Author", partial?.author)
        }

    @Test
    fun failedUndoShowsRestoreFailed(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()
            viewModel.delete("b")
            runCurrent()
            fixture.restoreResult = false
            viewModel.undoDelete()
            runCurrent()
            assertTrue(
                viewModel.state.value.undo
                    ?.restoreFailed == true,
            )
        }

    @Test
    fun detectsFinishedEntriesFromBookSummaryAndMultiEditionFinishedIds(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val finishedBook = SampleData.summaries[0].copy(readingStatus = ReadingStatus.Finished)
            val readingBook = SampleData.summaries[1].copy(readingStatus = ReadingStatus.Reading)
            val unreadBook = SampleData.summaries[2].copy(readingStatus = ReadingStatus.Unread)
            val siblingEditionId = "edition-sibling-finished"
            fixture.books.value = listOf(finishedBook, readingBook, unreadBook)
            fixture.finishedBookIds.value = setOf(finishedBook.id, siblingEditionId)
            fixture.entries.value =
                listOf(
                    ReadingListEntry(
                        id = "finished-direct",
                        title = "Finished Direct",
                        bookId = finishedBook.id,
                        isNextUp = true,
                        nextPosition = 0,
                    ),
                    ReadingListEntry(
                        id = "finished-sibling",
                        title = "Finished Sibling Edition",
                        linkedBookId = siblingEditionId,
                        isNextUp = true,
                        nextPosition = 1,
                    ),
                    ReadingListEntry(
                        id = "reading-entry",
                        title = "Reading Book",
                        bookId = readingBook.id,
                    ),
                    ReadingListEntry(
                        id = "unread-entry",
                        title = "Unread Book",
                        bookId = unreadBook.id,
                    ),
                    ReadingListEntry(
                        id = "unowned-entry",
                        title = "Unowned Book",
                    ),
                )
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()

            val byId = (viewModel.state.value.nextUp + viewModel.state.value.someday).associateBy { it.entry.id }
            assertTrue(byId.getValue("finished-direct").isFinished)
            assertTrue(byId.getValue("finished-sibling").isFinished)
            assertNull(byId.getValue("finished-sibling").book)
            assertFalse(byId.getValue("reading-entry").isFinished)
            assertFalse(byId.getValue("unread-entry").isFinished)
            assertFalse(byId.getValue("unowned-entry").isFinished)
        }

    @Test
    fun checkOffRemovesEntryShowsCheckedOffUndoAndRestoresOnUndo(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val viewModel = fixture.create()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
            runCurrent()

            viewModel.openEdit("a")
            runCurrent()
            assertNotNull(viewModel.state.value.editing)

            viewModel.checkOff("a")
            runCurrent()
            assertEquals(listOf("a"), fixture.deleted)
            assertNull(viewModel.state.value.editing)
            assertEquals(ToReadUndo(id = "a", checkedOff = true), viewModel.state.value.undo)
            assertEquals(1, fixture.changes)

            viewModel.undoDelete()
            runCurrent()
            assertEquals(listOf("a"), fixture.restored)
            assertNull(viewModel.state.value.undo)
            assertEquals(2, fixture.changes)

            viewModel.delete("b")
            runCurrent()
            assertEquals(ToReadUndo(id = "b", checkedOff = false), viewModel.state.value.undo)
        }
}
