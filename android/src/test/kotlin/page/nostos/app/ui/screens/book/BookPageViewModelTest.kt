package page.nostos.app.ui.screens.book

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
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
import page.nostos.app.data.StagedBookFile
import page.nostos.app.testing.MainDispatcherRule
import page.nostos.app.testing.SampleData
import page.nostos.app.ui.screens.notes.NotesViewModel
import page.nostos.shared.protocol.NostosError
import page.nostos.shared.repository.BookDetail
import page.nostos.shared.repository.BookPatch
import page.nostos.shared.repository.BookType
import page.nostos.shared.repository.EditionSuggestionsResult
import page.nostos.shared.repository.LibraryWriteFailure
import page.nostos.shared.repository.LibraryWriteKind
import page.nostos.shared.repository.LibraryWriteResult
import page.nostos.shared.repository.PendingBook
import page.nostos.shared.repository.PendingBookState
import page.nostos.shared.repository.ReadingStatus
import page.nostos.shared.repository.ServerFeatures
import java.time.LocalDate
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
class BookPageViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private class Fixture(
        detail: BookDetail = SampleData.middlemarchDetail,
    ) {
        val detailFlow = MutableStateFlow<BookDetail?>(detail)
        val annotations = MutableStateFlow(SampleData.annotations)
        val topics = MutableStateFlow(SampleData.topics)
        val collections = MutableStateFlow(SampleData.collections)
        val failures = MutableStateFlow<List<LibraryWriteFailure>>(emptyList())
        val features = MutableStateFlow(allBookFeatures())
        val library = MutableStateFlow(SampleData.summaries)
        val fileUpload = MutableStateFlow<PendingBook?>(null)
        val serverBookId = MutableStateFlow<String?>(null)
        val uploads = MutableStateFlow<Map<String, PendingBook>>(emptyMap())
        val addedEditionFiles = mutableListOf<Pair<String, String>>()
        var editionFileReadable = true

        val editCalls = mutableListOf<Pair<String, BookPatch>>()
        val finishedAtCalls = mutableListOf<Pair<String, Long?>>()
        val coverCalls = mutableListOf<Pair<String, String>>()
        val removeCoverCalls = mutableListOf<String>()
        val deleteCalls = mutableListOf<String>()
        val statusCalls = mutableListOf<Pair<List<String>, ReadingStatus>>()
        val paperPageCalls = mutableListOf<Pair<String, Int>>()
        val createCollectionCalls = mutableListOf<Pair<String, String?>>()
        val linkCalls = mutableListOf<Pair<String, String>>()
        val unlinkCalls = mutableListOf<String>()
        val clearedFailures = mutableListOf<Pair<LibraryWriteKind, String>>()
        val startReplaceCalls = mutableListOf<Pair<String, StagedBookFile>>()
        val retriedReplaceCalls = mutableListOf<String>()

        var editResult: LibraryWriteResult = LibraryWriteResult.Queued("ok")
        var coverResult: LibraryWriteResult = LibraryWriteResult.Queued("ok")
        var deleteResult: LibraryWriteResult = LibraryWriteResult.Queued("ok")
        var collectionResult: LibraryWriteResult = LibraryWriteResult.Queued("new-collection")
        var suggestionResult: EditionSuggestionsResult = EditionSuggestionsResult.Found(emptyList())
        var linkResult: LibraryWriteResult = LibraryWriteResult.Applied("ok")
        var unlinkResult: LibraryWriteResult = LibraryWriteResult.Applied("ok")
        var replaceStarted = true
        var lookupResult: IsbnMetadata? = null

        val notes: MutableList<Triple<String, String, List<String>>> = mutableListOf()
        val deletedNotes = mutableListOf<String>()
        val restoredNotes = mutableListOf<String>()

        fun notesViewModel(): NotesViewModel =
            NotesViewModel(
                observeAnnotations = { annotations },
                observeBooks = { library },
                observeTopics = { topics },
                saveNoteText = { id, content ->
                    notes += Triple(id, content, emptyList())
                    true
                },
                deleteNote = { id ->
                    deletedNotes += id
                    annotations.value = annotations.value.filterNot { it.id == id }
                    true
                },
                restoreNote = { id ->
                    restoredNotes += id
                    val original = SampleData.annotations.firstOrNull { it.id == id }
                    if (original != null && annotations.value.none { it.id == id }) {
                        annotations.value = annotations.value + original
                    }
                    true
                },
                savedState = SavedStateHandle(),
                saveNote = { draft ->
                    notes += Triple(draft.id, draft.content, draft.topicIds)
                    annotations.value =
                        annotations.value.map { annotation ->
                            if (annotation.id == draft.id) {
                                annotation.copy(content = draft.content, topicIds = draft.topicIds)
                            } else {
                                annotation
                            }
                        }
                    true
                },
            )

        fun actions(): BookPageActions =
            BookPageActions(
                editBook = { id, patch ->
                    editCalls += id to patch
                    editResult
                },
                setFinishedAt = { id, millis ->
                    finishedAtCalls += id to millis
                    editResult
                },
                setCover = { id, path ->
                    coverCalls += id to path
                    coverResult
                },
                removeCover = { id ->
                    removeCoverCalls += id
                    coverResult
                },
                deleteBook = { id ->
                    deleteCalls += id
                    deleteResult
                },
                setReadingStatus = { ids, status ->
                    statusCalls += ids to status
                },
                setPaperPage = { id, page ->
                    paperPageCalls += id to page
                },
                createCollection = { name, parent ->
                    createCollectionCalls += name to parent
                    collectionResult
                },
                suggestEditions = { suggestionResult },
                linkEditions = { id, target ->
                    linkCalls += id to target
                    linkResult
                },
                unlinkEdition = { id ->
                    unlinkCalls += id
                    unlinkResult
                },
                clearFailure = { kind, entity ->
                    clearedFailures += kind to entity
                },
                startReplaceFile = { id, staged ->
                    startReplaceCalls += id to staged
                    replaceStarted
                },
                retryReplaceFile = { id -> retriedReplaceCalls += id },
                observeFileUpload = { fileUpload },
                observeServerBookId = { serverBookId },
                observeUploads = { uploads },
                addFileEdition = { book, uri ->
                    addedEditionFiles += book.id to uri
                    editionFileReadable
                },
                lookupIsbn = { lookupResult },
            )

        fun viewModel(
            notesEditor: NotesViewModel? = null,
            today: LocalDate = LocalDate.of(2026, 12, 25),
        ): BookViewModel =
            BookViewModel(
                bookId = SampleData.MIDDLEMARCH_ID,
                highlightId = null,
                observeBookDetail = { detailFlow },
                observeAnnotations = { annotations },
                observeTopics = { topics },
                actions = actions(),
                observeCollections = { collections },
                observeFailures = { failures },
                observeFeatures = { features },
                observeLibrary = { library },
                notesEditor = notesEditor,
                today = { today },
            )
    }

    private fun kotlinx.coroutines.test.TestScope.collect(vm: BookViewModel) {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect {} }
    }

    private suspend fun kotlinx.coroutines.test.TestScope.settle(vm: BookViewModel) {
        runCurrent()
        advanceUntilIdle()
        assertNotNull(vm.state.value)
    }

    private fun <T : Any> assertNotNullValue(value: T?): T = value ?: throw AssertionError("Expected non-null")

    @Test
    fun aFileEditionIsAddedToTheBookOnScreenAndShowsItsUpload(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val vm = fixture.viewModel()
            collect(vm)
            settle(vm)
            vm.openAddEdition()
            settle(vm)
            assertTrue(vm.state.value.addEditionOpen)

            vm.addFileEdition("content://docs/audio.m4b")
            settle(vm)
            assertEquals(SampleData.MIDDLEMARCH_ID to "content://docs/audio.m4b", fixture.addedEditionFiles.single())
            assertFalse(vm.state.value.addEditionOpen)
            assertFalse(vm.state.value.addingEdition)

            val upload = PendingBook(localId = "l", title = "Middlemarch", fileName = "a.m4b", state = PendingBookState.Uploading)
            fixture.uploads.value = mapOf(SampleData.MIDDLEMARCH_AUDIO_ID to upload, "another-book" to upload)
            settle(vm)
            assertEquals(setOf(SampleData.MIDDLEMARCH_AUDIO_ID), vm.state.value.editionUploads.keys)

            fixture.editionFileReadable = false
            vm.addFileEdition("content://docs/broken")
            settle(vm)
            assertEquals(BookLocalError.EditionFileFailed, vm.state.value.localError)
        }

    @Test
    fun aBookAddedOnThisPhoneOffersNoSecondUploadAndMovesToTheServersId(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val vm = fixture.viewModel()
            collect(vm)
            settle(vm)
            assertTrue(vm.state.value.canChooseFile)

            val first = PendingBook(localId = "phone-id", title = "Notes", fileName = "n.m4b", state = PendingBookState.Uploading)
            fixture.fileUpload.value = first
            settle(vm)
            assertFalse(vm.state.value.canChooseFile)

            // Nothing on the server yet: the same file is tried again under this phone's id.
            fixture.fileUpload.value = first.copy(state = PendingBookState.Failed)
            settle(vm)
            assertFalse(vm.state.value.canChooseFile)
            vm.retryReplaceFile()
            assertEquals(listOf("phone-id"), fixture.retriedReplaceCalls)

            fixture.fileUpload.value = first.copy(state = PendingBookState.Failed, serverBookId = "server-id")
            settle(vm)
            assertTrue(vm.state.value.canChooseFile)

            fixture.serverBookId.value = "server-id"
            fixture.detailFlow.value = null
            settle(vm)
            assertEquals("server-id", vm.state.value.serverBookId)
            assertFalse(vm.state.value.missing)
        }

    @Test
    fun notesOfEveryEditionShowUntilOneEditionIsChosen(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val own = SampleData.annotations.filter { it.bookId == SampleData.MIDDLEMARCH_ID }
            val audio = own.first().copy(id = "audio-note", bookId = SampleData.MIDDLEMARCH_AUDIO_ID)
            fixture.annotations.value = own + audio
            val vm = fixture.viewModel()
            collect(vm)
            settle(vm)
            assertEquals(own + audio, vm.state.value.visibleAnnotations)
            assertEquals(
                listOf(
                    NoteEdition(SampleData.MIDDLEMARCH_ID, own.size),
                    NoteEdition(SampleData.MIDDLEMARCH_AUDIO_ID, 1),
                ),
                vm.state.value.noteEditions,
            )

            vm.showNotesFrom(SampleData.MIDDLEMARCH_AUDIO_ID)
            settle(vm)
            assertEquals(listOf(audio), vm.state.value.visibleAnnotations)

            // The last note of the chosen edition is deleted: the page shows the rest, not an empty list.
            fixture.annotations.value = own
            settle(vm)
            assertNull(vm.state.value.noteEditionId)
            assertTrue(
                vm.state.value.noteEditions
                    .isEmpty(),
            )
            assertEquals(own, vm.state.value.visibleAnnotations)
        }

    @Test
    fun readingStatusAsksForResetOffersFinishAllAndWritesProgress(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val vm = fixture.viewModel()
            collect(vm)
            settle(vm)
            assertEquals(
                ReadingStatus.Reading,
                vm.state.value.detail
                    ?.book
                    ?.readingStatus,
            )

            vm.requestReadingStatus(ReadingStatus.Reading)
            settle(vm)
            assertTrue(fixture.statusCalls.isEmpty())

            vm.requestReadingStatus(ReadingStatus.Finished)
            settle(vm)
            val prompt = assertNotNullValue(vm.state.value.finishPrompt)
            assertEquals(listOf(SampleData.MIDDLEMARCH_ID, SampleData.MIDDLEMARCH_AUDIO_ID), prompt.targetIds)
            assertEquals(1, prompt.otherEditions.size)
            assertTrue(fixture.statusCalls.isEmpty())

            vm.chooseFinishOnlyThisEdition()
            settle(vm)
            assertNull(vm.state.value.finishPrompt)
            assertEquals(
                listOf(SampleData.MIDDLEMARCH_ID),
                fixture.statusCalls.last().first,
            )
            assertEquals(ReadingStatus.Finished, fixture.statusCalls.last().second)

            vm.requestReadingStatus(ReadingStatus.Finished)
            settle(vm)
            assertNotNull(vm.state.value.finishPrompt)
            vm.confirmFinishAllEditions()
            settle(vm)
            assertNull(vm.state.value.finishPrompt)
            assertEquals(
                listOf(SampleData.MIDDLEMARCH_ID, SampleData.MIDDLEMARCH_AUDIO_ID),
                fixture.statusCalls.last().first,
            )

            vm.requestReadingStatus(ReadingStatus.Unread)
            settle(vm)
            assertTrue(vm.state.value.pendingReset)
            vm.dismissResetConfirm()
            settle(vm)
            assertFalse(vm.state.value.pendingReset)
            assertTrue(fixture.statusCalls.none { it.second == ReadingStatus.Unread })

            vm.requestReadingStatus(ReadingStatus.Unread)
            settle(vm)
            vm.confirmResetProgress()
            settle(vm)
            assertFalse(vm.state.value.pendingReset)
            val reset = fixture.statusCalls.last()
            assertEquals(ReadingStatus.Unread, reset.second)
            assertEquals(
                listOf(SampleData.MIDDLEMARCH_ID, SampleData.MIDDLEMARCH_AUDIO_ID),
                reset.first,
            )

            val single = Fixture(detail = SampleData.mobyDetail)
            val singleVm = single.viewModel()
            collect(singleVm)
            settle(singleVm)
            singleVm.requestReadingStatus(ReadingStatus.Finished)
            settle(singleVm)
            assertNull(singleVm.state.value.finishPrompt)
            assertEquals(listOf(SampleData.MOBY_ID), single.statusCalls.single().first)
            assertEquals(ReadingStatus.Finished, single.statusCalls.single().second)
        }

    @Test
    fun finishedDateStoresLocalMiddayAndIgnoresFutureOrUnfinished(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val zone = ZoneId.systemDefault()
            val existingDay = LocalDate.of(2026, 12, 20)
            val existingMillis =
                existingDay
                    .atTime(10, 0)
                    .atZone(zone)
                    .toInstant()
                    .toEpochMilli()
            val finished =
                SampleData.meditationsDetail.copy(
                    book = SampleData.meditationsBook.copy(finishedAtMillis = existingMillis),
                )
            val fixture = Fixture(detail = finished)
            val vm = fixture.viewModel()
            collect(vm)
            settle(vm)

            vm.setFinishedDate(2026, 12, 26)
            settle(vm)
            assertTrue(fixture.finishedAtCalls.isEmpty())

            vm.setFinishedDate(2026, 12, 20)
            settle(vm)
            assertTrue(fixture.finishedAtCalls.isEmpty())

            vm.setFinishedDate(2026, 12, 18)
            settle(vm)
            val expected =
                LocalDate
                    .of(2026, 12, 18)
                    .atTime(12, 0)
                    .atZone(zone)
                    .toInstant()
                    .toEpochMilli()
            assertEquals(SampleData.MEDITATIONS_ID, fixture.finishedAtCalls.single().first)
            assertEquals(expected, fixture.finishedAtCalls.single().second)

            val unfinished = Fixture(detail = SampleData.middlemarchDetail)
            val unfinishedVm = unfinished.viewModel()
            collect(unfinishedVm)
            settle(unfinishedVm)
            unfinishedVm.setFinishedDate(2026, 12, 18)
            settle(unfinishedVm)
            assertTrue(unfinished.finishedAtCalls.isEmpty())
        }

    @Test
    fun paperPageStepsClampsShowsPercentAndOffersFinishAllOnLastPage(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val physical =
                SampleData.detailFor(SampleData.DALLOWAY_ID)!!.let { detail ->
                    detail.copy(
                        book =
                            detail.book.copy(
                                type = BookType.Physical,
                                pageCount = 300,
                                location = "{\"page\":10}",
                                readingStatus = ReadingStatus.Reading,
                                progressPercent = 3.0,
                            ),
                        editions = listOf(SampleData.summaries.first { it.id == SampleData.MEDITATIONS_ID }),
                    )
                }
            val fixture = Fixture(detail = physical)
            val vm = fixture.viewModel()
            collect(vm)
            settle(vm)
            assertEquals(10, vm.state.value.paperPage)
            assertEquals(300, vm.state.value.paperPageCount)

            vm.stepPaperPage(1)
            settle(vm)
            assertEquals(11, fixture.paperPageCalls.last().second)
            vm.stepPaperPage(-1)
            settle(vm)
            assertEquals(9, fixture.paperPageCalls.last().second)
            vm.commitPaperPageText("")
            vm.commitPaperPageText("0")
            vm.commitPaperPageText("abc")
            settle(vm)
            assertEquals(9, fixture.paperPageCalls.last().second)
            vm.commitPaperPageText("42")
            settle(vm)
            assertEquals(42, fixture.paperPageCalls.last().second)

            vm.setPaperPage(9999)
            settle(vm)
            assertEquals(300, fixture.paperPageCalls.last().second)
            val prompt = assertNotNullValue(vm.state.value.finishPrompt)
            assertTrue(prompt.fromPaperPage)
            assertEquals(
                listOf(SampleData.DALLOWAY_ID, SampleData.MEDITATIONS_ID),
                prompt.targetIds,
            )
            vm.confirmFinishAllEditions()
            settle(vm)
            assertEquals(ReadingStatus.Finished, fixture.statusCalls.last().second)

            val noCount =
                Fixture(
                    detail =
                        physical.copy(
                            book = physical.book.copy(pageCount = null, readingStatus = ReadingStatus.Reading),
                        ),
                )
            val noCountVm = noCount.viewModel()
            collect(noCountVm)
            settle(noCountVm)
            noCountVm.setPaperPage(25)
            settle(noCountVm)
            assertEquals(25, noCount.paperPageCalls.last().second)
            assertNull(noCountVm.state.value.paperPageCount)
            assertNull(noCountVm.state.value.finishPrompt)
        }

    @Test
    fun ratingTogglesClearsEditionRatingAndReviewSheet(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val vm = fixture.viewModel()
            collect(vm)
            settle(vm)

            vm.rate(4)
            settle(vm)
            assertEquals(
                0,
                fixture.editCalls
                    .last()
                    .second.rating,
            )
            vm.rate(3)
            settle(vm)
            assertEquals(
                3,
                fixture.editCalls
                    .last()
                    .second.rating,
            )
            vm.rate(0)
            settle(vm)
            assertEquals(
                0,
                fixture.editCalls
                    .last()
                    .second.rating,
            )
            vm.rate(6)
            settle(vm)
            assertEquals(3, fixture.editCalls.size)

            vm.rateEdition(5)
            settle(vm)
            assertEquals(
                5,
                fixture.editCalls
                    .last()
                    .second.editionRating,
            )
            fixture.detailFlow.value =
                SampleData.middlemarchDetail.copy(
                    book = SampleData.middlemarchDetail.book.copy(editionRating = 4),
                )
            settle(vm)
            vm.rateEdition(4)
            settle(vm)
            assertEquals(
                0,
                fixture.editCalls
                    .last()
                    .second.editionRating,
            )

            val withReview =
                SampleData.middlemarchDetail.copy(
                    book = SampleData.middlemarchDetail.book.copy(personalReview = "Old review"),
                )
            fixture.detailFlow.value = withReview
            settle(vm)
            vm.openReviewEditor()
            settle(vm)
            assertEquals(
                "Old review",
                vm.state.value.reviewEditor
                    ?.draft,
            )
            assertTrue(
                vm.state.value.reviewEditor
                    ?.hadReview == true,
            )
            vm.updateReviewDraft("New review")
            settle(vm)
            vm.saveReview()
            settle(vm)
            assertNull(vm.state.value.reviewEditor)
            assertEquals(
                "New review",
                fixture.editCalls
                    .last()
                    .second.personalReview,
            )

            vm.openReviewEditor()
            settle(vm)
            vm.updateReviewDraft("   ")
            settle(vm)
            vm.saveReview()
            settle(vm)
            assertEquals(
                "",
                fixture.editCalls
                    .last()
                    .second.personalReview,
            )

            vm.openReviewEditor()
            settle(vm)
            vm.dismissReviewEditor()
            settle(vm)
            assertNull(vm.state.value.reviewEditor)

            vm.clearReview()
            settle(vm)
            assertEquals(
                "",
                fixture.editCalls
                    .last()
                    .second.personalReview,
            )

            vm.removeEditionReview(SampleData.MIDDLEMARCH_AUDIO_ID)
            settle(vm)
            assertEquals(SampleData.MIDDLEMARCH_AUDIO_ID, fixture.editCalls.last().first)
            assertEquals(
                "",
                fixture.editCalls
                    .last()
                    .second.editionReview,
            )
        }

    @Test
    fun favouriteToggleAndFeatureFlags(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val vm = fixture.viewModel()
            collect(vm)
            settle(vm)
            assertTrue(vm.state.value.supportsBookEdit)
            assertTrue(vm.state.value.supportsCoverWrite)

            vm.toggleFavourite()
            settle(vm)
            assertEquals(
                false,
                fixture.editCalls
                    .single()
                    .second.favourite,
            )

            fixture.features.value = setOf(ServerFeatures.COVER_WRITE)
            settle(vm)
            assertFalse(vm.state.value.supportsBookEdit)
            assertTrue(vm.state.value.supportsCoverWrite)
            assertFalse(vm.state.value.supportsEditionsWrite)
        }

    @Test
    fun editDetailsSendsOnlyChangesValidatesAndConfirmsDiscard(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val vm = fixture.viewModel()
            collect(vm)
            settle(vm)

            vm.openEditDetails()
            settle(vm)
            val opened = assertNotNullValue(vm.state.value.edit)
            assertEquals("Middlemarch", opened.draft.title)
            assertEquals("A Study of Provincial Life", opened.draft.subtitle)
            assertEquals(listOf(SampleData.COLLECTION_CLASSICS), opened.draft.collectionIds)

            vm.requestCloseEdit()
            settle(vm)
            assertNull(vm.state.value.edit)
            assertTrue(fixture.editCalls.isEmpty())

            vm.openEditDetails()
            settle(vm)
            val base = assertNotNullValue(vm.state.value.edit).draft
            vm.updateEditDraft(base.copy(title = "Middlemarch Revised", subtitle = "", author = "George Eliot"))
            settle(vm)
            vm.requestCloseEdit()
            settle(vm)
            assertTrue(
                vm.state.value.edit
                    ?.discardConfirm == true,
            )
            vm.cancelDiscardEdit()
            settle(vm)
            assertFalse(
                vm.state.value.edit
                    ?.discardConfirm == true,
            )
            assertNotNull(vm.state.value.edit)
            vm.requestCloseEdit()
            settle(vm)
            vm.confirmDiscardEdit()
            settle(vm)
            assertNull(vm.state.value.edit)
            assertTrue(fixture.editCalls.isEmpty())

            vm.openEditDetails()
            settle(vm)
            val draft = assertNotNullValue(vm.state.value.edit).draft
            vm.updateEditDraft(draft.copy(title = "  "))
            settle(vm)
            vm.saveEdit()
            settle(vm)
            assertTrue(fixture.editCalls.isEmpty())
            assertNotNull(vm.state.value.edit)

            vm.updateEditDraft(
                draft.copy(
                    title = "Middlemarch Revised",
                    subtitle = "",
                    publishedDate = "1871-12-01",
                    isbn = "978-0-14-312774-1",
                ),
            )
            settle(vm)
            vm.toggleEditCollection(SampleData.COLLECTION_CLASSICS)
            settle(vm)
            vm.toggleEditCollection(SampleData.COLLECTION_STOICISM)
            settle(vm)
            vm.updateNewCollectionName("My Shelf")
            settle(vm)
            vm.createEditCollection()
            settle(vm)
            assertEquals("My Shelf" to null, fixture.createCollectionCalls.single())
            assertEquals(
                "",
                vm.state.value.edit
                    ?.newCollectionName,
            )
            assertTrue(
                vm.state.value.edit
                    ?.draft
                    ?.collectionIds
                    ?.contains("new-collection") == true,
            )

            vm.saveEdit()
            settle(vm)
            assertNull(vm.state.value.edit)
            val patch = fixture.editCalls.single().second
            assertEquals("Middlemarch Revised", patch.title)
            assertEquals("", patch.subtitle)
            assertNull(patch.author)
            assertEquals("1871-12-01", patch.publishedDate)
            assertEquals("9780143127741", patch.isbn)
            assertEquals(
                listOf(SampleData.COLLECTION_STOICISM, "new-collection"),
                patch.collectionIds,
            )
            assertNull(patch.editionSubtitle)
            assertNull(patch.editionDescription)
        }

    @Test
    fun editDetailsForMultipleEditionsSendsEditionFieldsAndFillsIsbn(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            fixture.lookupResult =
                IsbnMetadata(
                    title = "Looked Up",
                    author = "Found Author",
                    publisher = "Press",
                    publishedDate = "2020/01/02",
                    pageCount = 450,
                )
            val vm = fixture.viewModel()
            collect(vm)
            settle(vm)
            vm.openEditDetails()
            settle(vm)
            val edit = assertNotNullValue(vm.state.value.edit)
            assertEquals(2, edit.editionCount)
            assertTrue(edit.showTabs)
            vm.selectEditTab(BookEditTab.Edition)
            settle(vm)
            assertEquals(
                BookEditTab.Edition,
                vm.state.value.edit
                    ?.activeTab,
            )
            vm.revealEditField("editionSubtitle")
            settle(vm)
            assertTrue(
                vm.state.value.edit
                    ?.showField("editionSubtitle") == true,
            )

            vm.updateEditDraft(
                edit.draft.copy(
                    editionSubtitle = "A new subtitle",
                    editionDescription = "Notes on this edition",
                    isbn = "9780143127741",
                    publishedDate = "",
                ),
            )
            settle(vm)
            vm.fillEditFromIsbn()
            settle(vm)
            val filled = assertNotNullValue(vm.state.value.edit)
            assertEquals(EditLookupNotice.Filled, filled.lookupNotice)
            assertEquals("Press", filled.draft.publisher)
            assertEquals("2020-01-02", filled.draft.publishedDate)
            assertEquals("450", filled.draft.pageCount)
            assertEquals("Middlemarch", filled.draft.title)

            vm.saveEdit()
            settle(vm)
            val patch = fixture.editCalls.single().second
            assertEquals("A new subtitle", patch.editionSubtitle)
            assertEquals("Notes on this edition", patch.editionDescription)
            assertEquals("Press", patch.publisher)
            assertEquals("2020-01-02", patch.publishedDate)
            assertEquals(450, patch.pageCount)
            assertNull(patch.title)
        }

    @Test
    fun coverDeleteAndFailureNotice(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val vm = fixture.viewModel()
            collect(vm)
            settle(vm)

            vm.coverChosen("/files/local_covers/middlemarch.jpg")
            settle(vm)
            assertEquals(
                SampleData.MIDDLEMARCH_ID to "/files/local_covers/middlemarch.jpg",
                fixture.coverCalls.single(),
            )

            vm.requestRemoveCover()
            settle(vm)
            assertTrue(vm.state.value.coverRemoveConfirm)
            vm.dismissRemoveCover()
            settle(vm)
            assertFalse(vm.state.value.coverRemoveConfirm)
            vm.requestRemoveCover()
            settle(vm)
            vm.confirmRemoveCover()
            settle(vm)
            assertEquals(listOf(SampleData.MIDDLEMARCH_ID), fixture.removeCoverCalls)
            assertFalse(vm.state.value.coverRemoveConfirm)

            fixture.coverResult = LibraryWriteResult.Invalid("no")
            vm.coverChosen("/bad")
            settle(vm)
            assertEquals(BookLocalError.CoverSaveFailed, vm.state.value.localError)
            vm.dismissLocalError()
            settle(vm)
            assertNull(vm.state.value.localError)
            vm.coverFailed()
            settle(vm)
            assertEquals(BookLocalError.CoverReadFailed, vm.state.value.localError)

            fixture.deleteResult = LibraryWriteResult.Invalid("no")
            vm.requestDeleteBook()
            settle(vm)
            assertTrue(vm.state.value.deleteConfirm)
            vm.dismissDeleteConfirm()
            settle(vm)
            assertFalse(vm.state.value.deleteConfirm)
            vm.requestDeleteBook()
            settle(vm)
            vm.confirmDeleteBook()
            settle(vm)
            assertEquals(listOf(SampleData.MIDDLEMARCH_ID), fixture.deleteCalls)
            assertEquals(BookLocalError.DeleteFailed, vm.state.value.localError)

            fixture.deleteResult = LibraryWriteResult.Queued(SampleData.MIDDLEMARCH_ID)
            vm.requestDeleteBook()
            settle(vm)
            vm.confirmDeleteBook()
            settle(vm)
            assertTrue(vm.state.value.deleted)

            val failure =
                LibraryWriteFailure(
                    kind = LibraryWriteKind.BookEdit,
                    entityId = SampleData.MIDDLEMARCH_ID,
                    status = 400,
                    message = "Title is invalid",
                    failedAtMillis = 1L,
                )
            fixture.failures.value = listOf(failure)
            settle(vm)
            assertEquals(listOf(failure), vm.state.value.failures)
            vm.dismissFailure(failure)
            settle(vm)
            assertEquals(LibraryWriteKind.BookEdit to SampleData.MIDDLEMARCH_ID, fixture.clearedFailures.single())
        }

    @Test
    fun editionsSheetLoadsSuggestionsLinksUnlinksAndShowsOffline(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val candidate =
                SampleData.summaries.first { it.id == SampleData.DALLOWAY_ID }
            val sibling = SampleData.middlemarchDetail.editions.first()
            val fixture = Fixture()
            fixture.suggestionResult =
                EditionSuggestionsResult.Found(listOf(candidate, sibling))
            val vm = fixture.viewModel()
            collect(vm)
            settle(vm)

            vm.openEditions()
            settle(vm)
            val opened = assertNotNullValue(vm.state.value.editions)
            assertFalse(opened.suggestionsLoading)
            assertEquals(listOf(candidate.id), opened.suggestions.map { it.id })

            vm.updateEditionsQuery("dallow")
            settle(vm)
            assertEquals(
                "dallow",
                vm.state.value.editions
                    ?.query,
            )

            vm.requestLinkEdition(candidate)
            settle(vm)
            assertEquals(
                candidate,
                vm.state.value.editions
                    ?.pendingLink,
            )
            vm.cancelEditionAction()
            settle(vm)
            assertNull(
                vm.state.value.editions
                    ?.pendingLink,
            )
            vm.requestLinkEdition(candidate)
            settle(vm)
            vm.confirmLinkEdition()
            settle(vm)
            assertEquals(SampleData.MIDDLEMARCH_ID to candidate.id, fixture.linkCalls.single())
            assertNull(
                vm.state.value.editions
                    ?.pendingLink,
            )
            assertFalse(
                vm.state.value.editions
                    ?.linking == true,
            )

            vm.requestUnlinkEdition(sibling)
            settle(vm)
            assertEquals(
                sibling,
                vm.state.value.editions
                    ?.pendingUnlink,
            )
            vm.confirmUnlinkEdition()
            settle(vm)
            assertEquals(listOf(sibling.id), fixture.unlinkCalls)
            assertNull(
                vm.state.value.editions
                    ?.pendingUnlink,
            )

            vm.closeEditions()
            settle(vm)
            assertNull(vm.state.value.editions)

            fixture.suggestionResult = EditionSuggestionsResult.Failed(NostosError.Offline())
            vm.openEditions()
            settle(vm)
            assertTrue(
                vm.state.value.editions
                    ?.suggestionsOffline == true,
            )
            assertTrue(
                vm.state.value.editions
                    ?.suggestionsFailed == false,
            )
            fixture.suggestionResult = EditionSuggestionsResult.Found(emptyList())
            vm.retryEditionSuggestions()
            settle(vm)
            assertFalse(
                vm.state.value.editions
                    ?.suggestionsOffline == true,
            )

            fixture.linkResult = LibraryWriteResult.Failed(NostosError.Offline())
            vm.requestLinkEdition(candidate)
            settle(vm)
            vm.confirmLinkEdition()
            settle(vm)
            assertEquals(
                EditionsActionFailure.Offline,
                vm.state.value.editions
                    ?.actionFailure,
            )
            vm.dismissEditionsFailure()
            settle(vm)
            assertNull(
                vm.state.value.editions
                    ?.actionFailure,
            )

            fixture.linkResult = LibraryWriteResult.Rejected(404, "Target book not found.")
            vm.requestLinkEdition(candidate)
            settle(vm)
            vm.confirmLinkEdition()
            settle(vm)
            assertEquals(
                EditionsActionFailure.Rejected,
                vm.state.value.editions
                    ?.actionFailure,
            )
            assertEquals(
                "Target book not found.",
                vm.state.value.editions
                    ?.rejectionMessage,
            )
        }

    @Test
    fun notesEditAndDeleteUndoUseTheSharedNotesViewModel(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val notesVm = fixture.notesViewModel()
            val vm = fixture.viewModel(notesEditor = notesVm)
            collect(vm)
            settle(vm)

            vm.editNote(SampleData.ANNOTATION_SILENCE)
            settle(vm)
            val editing = assertNotNullValue(vm.state.value.noteEditing)
            assertEquals(SampleData.ANNOTATION_SILENCE, editing.id)
            vm.updateNoteEditText("An edited note")
            settle(vm)
            vm.addNoteEditTopic(SampleData.TOPIC_FREEDOM)
            settle(vm)
            vm.saveNoteEdit()
            settle(vm)
            assertNull(vm.state.value.noteEditing)
            val saved = fixture.notes.last()
            assertEquals(SampleData.ANNOTATION_SILENCE, saved.first)
            assertEquals("An edited note", saved.second)
            assertTrue(saved.third.contains(SampleData.TOPIC_FREEDOM))

            vm.deleteNote(SampleData.ANNOTATION_ISHMAEL)
            runCurrent()
            assertTrue(fixture.deletedNotes.contains(SampleData.ANNOTATION_ISHMAEL))
            assertEquals(
                SampleData.ANNOTATION_ISHMAEL,
                vm.state.value.noteUndo
                    ?.id,
            )
            vm.undoNoteDelete()
            runCurrent()
            assertTrue(fixture.restoredNotes.contains(SampleData.ANNOTATION_ISHMAEL))
            assertNull(vm.state.value.noteUndo)
        }

    @Test
    fun replaceFileStartsPersistsProgressAndRetries(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val vm = fixture.viewModel()
            collect(vm)
            settle(vm)

            val staged =
                StagedBookFile(
                    stagingPath = "/files/capture_staging/new.epub",
                    fileName = "new.epub",
                    contentType = "application/epub+zip",
                    totalBytes = 100,
                    sha256 = "abc",
                )
            vm.startReplaceFile(staged)
            settle(vm)
            assertEquals(SampleData.MIDDLEMARCH_ID to staged, fixture.startReplaceCalls.single())

            fixture.fileUpload.value =
                PendingBook(
                    localId = SampleData.MIDDLEMARCH_ID,
                    serverBookId = SampleData.MIDDLEMARCH_ID,
                    title = "Middlemarch",
                    state = PendingBookState.Uploading,
                    bytesSent = 50,
                    totalBytes = 100,
                    replaceExisting = true,
                )
            settle(vm)
            assertEquals(
                50,
                vm.state.value.fileUpload
                    ?.progressPercent,
            )
            vm.retryReplaceFile()
            settle(vm)
            assertEquals(listOf(SampleData.MIDDLEMARCH_ID), fixture.retriedReplaceCalls)

            fixture.replaceStarted = false
            vm.startReplaceFile(staged)
            settle(vm)
            assertEquals(BookLocalError.FileFailed, vm.state.value.localError)

            vm.requestReplaceFile()
            settle(vm)
            assertTrue(vm.state.value.replaceFileConfirm)
            vm.dismissReplaceFileConfirm()
            settle(vm)
            assertFalse(vm.state.value.replaceFileConfirm)
        }

    @Test
    fun localLinkCandidatesSearchAndDeduplicateByWork(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val current = SampleData.middlemarchBook.copy(workId = "work-current")
            val list =
                listOf(
                    SampleData.summaries.first { it.id == SampleData.MIDDLEMARCH_ID }.copy(workId = "work-current"),
                    SampleData.summaries.first { it.id == SampleData.MIDDLEMARCH_AUDIO_ID }.copy(workId = "work-current"),
                    SampleData.summaries.first { it.id == SampleData.MOBY_ID }.copy(workId = "work-moby", series = null),
                    SampleData.summaries.first { it.id == SampleData.MOBY_ID }.copy(workId = "work-moby"),
                ) +
                    SampleData.summaries.filter {
                        it.id !in setOf(SampleData.MIDDLEMARCH_ID, SampleData.MIDDLEMARCH_AUDIO_ID, SampleData.MOBY_ID)
                    }
            val all = localLinkCandidates(list, current, "")
            assertEquals(5, all.shown.size)
            assertTrue(all.truncated)
            assertTrue(all.shown.none { it.workId == "work-current" })
            val searched = localLinkCandidates(list, current, "moby")
            assertEquals(1, searched.shown.size)
            assertFalse(searched.truncated)
            assertEquals(SampleData.MOBY_ID, searched.shown.single().id)
        }
}
