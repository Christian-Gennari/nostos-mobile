package page.nostos.app.ui.reader.pdf

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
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
import page.nostos.app.data.LookupResumeOfferStore
import page.nostos.app.testing.MainDispatcherRule
import page.nostos.app.testing.SampleData
import page.nostos.app.ui.reader.PassageMark
import page.nostos.app.ui.reader.PassageMarkStore
import page.nostos.shared.lookup.LookupEntryStatus
import page.nostos.shared.lookup.LookupIntent
import page.nostos.shared.repository.Annotation
import page.nostos.shared.repository.AnnotationDraft
import page.nostos.shared.repository.AnnotationKind
import page.nostos.shared.repository.BookDetail
import page.nostos.shared.repository.LocalFileInfo
import page.nostos.shared.repository.LocalFileState
import page.nostos.shared.repository.PlacedState
import page.nostos.shared.repository.ProgressState
import page.nostos.shared.repository.ReadingStatus
import page.nostos.shared.repository.RemotePosition
import page.nostos.shared.repository.Topic

@OptIn(ExperimentalCoroutinesApi::class)
class PdfReaderViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val bookId = "019b6f3e-4444-7000-8000-000000000099"

    private fun pdfDetail(): BookDetail {
        val base = SampleData.mobyBook
        val book = base.copy(id = bookId, title = "Report 911", author = "Author", format = "pdf")
        return BookDetail(
            book = book,
            editions = emptyList(),
            collections = emptyList(),
            localFile =
                LocalFileInfo(
                    bookId = bookId,
                    state = LocalFileState.Done,
                    bytes = 100,
                    totalBytes = 100,
                    localPath = "/tmp/$bookId.pdf",
                    updatedAtMillis = 1,
                ),
        )
    }

    private fun posJson(
        page: Int,
        yPercent: Double = 0.0,
    ): String = PdfHighlightCodec.positionRangeJson(page, yPercent)

    private fun progressState(
        locator: String,
        percent: Double = 10.0,
        remoteLocator: String? = null,
        remotePercent: Double = 25.0,
    ): ProgressState =
        ProgressState(
            bookId = bookId,
            locator = locator,
            percent = percent,
            readingStatus = ReadingStatus.Reading,
            updatedAtMillis = 1000L,
            remotePosition =
                remoteLocator?.let {
                    RemotePosition(
                        locator = it,
                        percent = remotePercent,
                        readingStatus = ReadingStatus.Reading,
                        updatedAtMillis = 2000L,
                    )
                },
        )

    private fun annotation(
        id: String,
        cfiRange: String? = """{"pageNumber":4,"rects":[{"left":0.1,"top":0.2,"width":0.3,"height":0.4}]}""",
        selectedText: String? = "Stored quote",
        content: String = "",
        highlightColour: String? = "amber",
        sourceAnchorKind: String = "pdf_page",
        sourceAnchorValue: String? = "4",
        topicIds: List<String> = emptyList(),
        kind: AnnotationKind = if (selectedText == null) AnnotationKind.Note else AnnotationKind.Passage,
    ): Annotation =
        Annotation(
            id = id,
            bookId = bookId,
            kind = kind,
            selectedText = selectedText,
            content = content,
            highlightColour = highlightColour,
            cfiRange = cfiRange,
            sourceAnchorKind = sourceAnchorKind,
            sourceAnchorValue = sourceAnchorValue,
            contextBefore = null,
            contextAfter = null,
            passageTitle = null,
            passageEnd = null,
            topicIds = topicIds,
            placedState = PlacedState.Placed,
            createdAtMillis = 1000L,
            updatedAtMillis = 2000L,
            deletedAtMillis = null,
        )

    private class FakePdfViewPreferencesStore : PdfViewPreferencesStore {
        val saved = mutableMapOf<String, PdfViewPreferences>()

        override fun load(bookId: String): PdfViewPreferences = saved[bookId] ?: PdfViewPreferences()

        override fun save(
            bookId: String,
            preferences: PdfViewPreferences,
        ) {
            saved[bookId] = preferences
        }
    }

    private data class RepinCall(
        val id: String,
        val sourceAnchorKind: String,
        val sourceAnchorValue: String?,
        val cfiRange: String?,
        val passageEnd: String?,
        val selectedText: String?,
        val contextBefore: String?,
        val contextAfter: String?,
        val passageTitle: String?,
    )

    private data class RestoredProgress(
        val bookId: String,
        val locator: String,
        val percent: Double,
        val readingStatus: ReadingStatus,
        val finishedAtMillis: Long?,
        val reopenPending: Boolean,
    )

    private class FakePassageMarkStore : PassageMarkStore {
        val marks = mutableMapOf<String, PassageMark>()

        override fun read(bookId: String): PassageMark? = marks[bookId]

        override fun write(
            bookId: String,
            mark: PassageMark?,
        ) {
            if (mark == null) marks.remove(bookId) else marks[bookId] = mark
        }
    }

    private class FakeResumeOfferStore : LookupResumeOfferStore {
        val offers = mutableSetOf<String>()
        val consumed = mutableSetOf<String>()

        override fun hasOffer(bookId: String): Boolean = bookId in offers

        override fun markOffer(bookId: String) {
            if (bookId !in consumed) offers += bookId
        }

        override fun clearOffer(bookId: String) {
            offers -= bookId
            consumed += bookId
        }
    }

    private inner class Harness(
        detail: BookDetail? = pdfDetail(),
        stored: ProgressState? = progressState(posJson(1)),
        initialAnnotations: List<Annotation> = emptyList(),
        topics: List<Topic> = SampleData.topics,
        initialPage: Int? = null,
        initialNoteId: String? = null,
        initialOpenIntent: LookupIntent = LookupIntent.Continue,
        initialLookupLocator: String? = null,
        initialLookupPercent: Double? = null,
        private val saveFails: Boolean = false,
        private val repinResult: Boolean = true,
        viewStore: PdfViewPreferencesStore = PdfViewPreferencesStore.None,
        passageStore: PassageMarkStore = PassageMarkStore.None,
        resumeOfferStore: LookupResumeOfferStore = LookupResumeOfferStore.None,
        passageTitleForPages: (Int, Int) -> String = { first, last ->
            if (first == last) "Page $first" else "Pages $first–$last"
        },
    ) {
        val detailFlow = MutableStateFlow(detail)
        val annotationsFlow = MutableStateFlow(initialAnnotations)
        val topicsFlow = MutableStateFlow(topics)
        val progressFlow = MutableStateFlow(stored)
        val savedDrafts = mutableListOf<AnnotationDraft>()
        val deletedIds = mutableListOf<String>()
        val repinCalls = mutableListOf<RepinCall>()
        val savedPositions = mutableListOf<Triple<String, String, Double>>()
        val reopenedPositions = mutableListOf<Triple<String, String, Double>>()
        val restoredProgress = mutableListOf<RestoredProgress>()
        var acceptRemoteCalls = 0
        var dismissRemoteCalls = 0
        var syncCalls = 0
        private var nextId = 0

        val viewModel =
            PdfReaderViewModel(
                bookId = bookId,
                initialPage = initialPage,
                initialNoteId = initialNoteId,
                initialDark = false,
                observeBookDetail = { detailFlow },
                observeAnnotations = { annotationsFlow },
                observeTopics = { topicsFlow },
                observeProgress = { progressFlow },
                getProgress = { progressFlow.value },
                saveProgress = { id, locator, percent ->
                    savedPositions += Triple(id, locator, percent)
                },
                acceptRemotePosition = {
                    acceptRemoteCalls += 1
                    true
                },
                dismissRemotePosition = { dismissRemoteCalls += 1 },
                saveAnnotation = { draft ->
                    if (saveFails) error("save failed")
                    savedDrafts += draft
                    val id = draft.id ?: "new-${++nextId}"
                    val existing = annotationsFlow.value.firstOrNull { it.id == id }
                    val now = 3000L + savedDrafts.size
                    val entity =
                        Annotation(
                            id = id,
                            bookId = existing?.bookId ?: draft.bookId,
                            kind = draft.kind,
                            selectedText = draft.selectedText,
                            content = draft.content,
                            highlightColour = draft.highlightColour,
                            cfiRange = draft.cfiRange,
                            sourceAnchorKind = draft.sourceAnchorKind,
                            sourceAnchorValue = draft.sourceAnchorValue,
                            contextBefore = draft.contextBefore,
                            contextAfter = draft.contextAfter,
                            passageTitle = draft.passageTitle,
                            passageEnd = draft.passageEnd,
                            topicIds = draft.topicIds,
                            placedState = PlacedState.Placed,
                            createdAtMillis = existing?.createdAtMillis ?: now,
                            updatedAtMillis = now,
                            deletedAtMillis = null,
                        )
                    annotationsFlow.value = annotationsFlow.value.filterNot { it.id == id } + entity
                    id
                },
                deleteAnnotation = { id ->
                    deletedIds += id
                    annotationsFlow.value = annotationsFlow.value.filterNot { it.id == id }
                    true
                },
                openBook = {},
                closeBook = {},
                scheduleSync = { syncCalls += 1 },
                initialOpenIntent = initialOpenIntent,
                initialLookupLocator = initialLookupLocator,
                initialLookupPercent = initialLookupPercent,
                reopenProgress = { id, locator, percent ->
                    reopenedPositions += Triple(id, locator, percent)
                },
                restoreProgress = { id, locator, percent, readingStatus, finishedAtMillis, reopenPending ->
                    restoredProgress +=
                        RestoredProgress(
                            bookId = id,
                            locator = locator,
                            percent = percent,
                            readingStatus = readingStatus,
                            finishedAtMillis = finishedAtMillis,
                            reopenPending = reopenPending,
                        )
                    savedPositions += Triple(id, locator, percent)
                },
                resumeOfferStore = resumeOfferStore,
                pdfViewPreferencesStore = viewStore,
                passageMarkStore = passageStore,
                passageTitleForPages = passageTitleForPages,
                repinAnnotation = {
                    id,
                    sourceAnchorKind,
                    sourceAnchorValue,
                    cfiRange,
                    passageEnd,
                    selectedText,
                    contextBefore,
                    contextAfter,
                    passageTitle,
                    ->
                    repinCalls +=
                        RepinCall(
                            id,
                            sourceAnchorKind,
                            sourceAnchorValue,
                            cfiRange,
                            passageEnd,
                            selectedText,
                            contextBefore,
                            contextAfter,
                            passageTitle,
                        )
                    if (repinResult) {
                        annotationsFlow.value =
                            annotationsFlow.value.map { annotation ->
                                if (annotation.id == id) {
                                    annotation.copy(
                                        cfiRange = cfiRange,
                                        sourceAnchorKind = sourceAnchorKind,
                                        sourceAnchorValue = sourceAnchorValue,
                                        passageEnd = passageEnd,
                                        selectedText = selectedText ?: annotation.selectedText,
                                        placedState = PlacedState.Placed,
                                    )
                                } else {
                                    annotation
                                }
                            }
                    }
                    repinResult
                },
            )
    }

    private fun selectionPayload(
        page: Int = 3,
        text: String = "Selected words",
    ): String = """{"pageNumber":$page,"rects":[{"left":0.1,"top":0.2,"width":0.3,"height":0.4}],"selectedText":"$text"}"""

    @Test
    fun restoresStoredPageAndLocalHighlights() =
        runTest(mainDispatcherRule.dispatcher) {
            val h =
                Harness(
                    stored = progressState(posJson(42, 0.25)),
                    initialAnnotations = listOf(annotation("h1", content = "My note")),
                )
            runCurrent()
            val state = h.viewModel.state.value
            assertTrue(state.contentReady)
            assertFalse(state.unavailable)
            assertEquals("Report 911", state.title)
            assertEquals("/tmp/$bookId.pdf", state.pdfPath)
            assertEquals(42, state.initialPage)
            assertEquals(0.25, state.initialYPercent, 0.0001)
            assertEquals(42, state.currentPage)
            assertEquals(1, state.highlights.size)
            assertEquals("Stored quote", state.highlights.single().selectedText)
            assertEquals("My note", state.highlights.single().content)
            assertTrue(state.topicNames.contains("Attention"))
            val initialState = h.viewModel.initialStateJson()
            assertTrue(initialState.contains("\"bookUrl\":\"/book.pdf\""))
            assertTrue(initialState.contains("\"initialPage\":42"))
            assertTrue(initialState.contains("\"initialYPercent\":0.25"))
        }

    @Test
    fun explicitInitialPageAndInitialNoteIdOverrideStoredProgress() =
        runTest(mainDispatcherRule.dispatcher) {
            val pageHarness =
                Harness(stored = progressState(posJson(42, 0.25)), initialPage = 5)
            runCurrent()
            assertEquals(5, pageHarness.viewModel.state.value.initialPage)
            assertEquals(5, pageHarness.viewModel.state.value.currentPage)
            assertEquals(0.0, pageHarness.viewModel.state.value.initialYPercent, 0.0)

            val noteHarness =
                Harness(
                    stored = progressState(posJson(42, 0.25)),
                    initialAnnotations = listOf(annotation("note-1")),
                    initialNoteId = "note-1",
                )
            runCurrent()
            assertEquals(4, noteHarness.viewModel.state.value.initialPage)
            assertEquals(0.2, noteHarness.viewModel.state.value.initialYPercent, 0.0001)
        }

    @Test
    fun remoteAheadOfferJumpsAndSchedulesSync() =
        runTest(mainDispatcherRule.dispatcher) {
            val h =
                Harness(
                    stored = progressState(posJson(1), remoteLocator = posJson(88, 0.1), remotePercent = 15.0),
                )
            runCurrent()
            var state = h.viewModel.state.value
            assertEquals(88, state.remoteOffer?.pageNumber)
            assertEquals(15.0, state.remoteOffer?.percent ?: 0.0, 0.0)

            h.viewModel.onDocumentReady(100)
            runCurrent()
            h.viewModel.jumpToRemote()
            runCurrent()
            state = h.viewModel.state.value
            assertEquals(1, h.acceptRemoteCalls)
            assertEquals(1, h.syncCalls)
            assertNull(state.remoteOffer)
            assertEquals(88, state.jumpRequest?.pageNumber)
            assertEquals(88, state.currentPage)
            assertEquals(
                Triple(bookId, posJson(88, 0.1), 88.0),
                h.savedPositions.last(),
            )
        }

    @Test
    fun dismissingRemoteOfferHidesItAndCallsRepository() =
        runTest(mainDispatcherRule.dispatcher) {
            val h =
                Harness(
                    stored = progressState(posJson(1), remoteLocator = posJson(60, 0.0), remotePercent = 30.0),
                )
            runCurrent()
            assertEquals(
                60,
                h.viewModel.state.value.remoteOffer
                    ?.pageNumber,
            )
            h.viewModel.dismissRemote()
            runCurrent()
            assertEquals(1, h.dismissRemoteCalls)
            assertNull(h.viewModel.state.value.remoteOffer)
        }

    @Test
    fun savingASelectionPersistsWebFormatBeforeClearingTheBar() =
        runTest(mainDispatcherRule.dispatcher) {
            val h = Harness()
            runCurrent()
            h.viewModel.onDocumentReady(10)
            runCurrent()
            h.viewModel.onSelectionChanged(selectionPayload())
            var state = h.viewModel.state.value
            assertEquals("Selected words", state.selection?.selectedText)

            h.viewModel.highlightSelection("amber")
            runCurrent()
            val draft = h.savedDrafts.single()
            assertEquals(AnnotationKind.Passage, draft.kind)
            assertEquals("Selected words", draft.selectedText)
            assertEquals("", draft.content)
            assertEquals("amber", draft.highlightColour)
            assertEquals(
                """{"pageNumber":3,"rects":[{"left":0.1,"top":0.2,"width":0.3,"height":0.4}]}""",
                draft.cfiRange,
            )
            assertEquals("pdf_page", draft.sourceAnchorKind)
            assertEquals("3", draft.sourceAnchorValue)
            assertTrue(draft.topicIds.isEmpty())
            assertEquals(1, h.syncCalls)
            state = h.viewModel.state.value
            assertNull(state.selection)
            assertTrue(state.clearSelectionSignal > 0)
            assertTrue(state.highlights.any { it.selectedText == "Selected words" })
        }

    @Test
    fun failedSelectionSaveKeepsSelectionAndSaysSo() =
        runTest(mainDispatcherRule.dispatcher) {
            val h = Harness(saveFails = true)
            runCurrent()
            h.viewModel.onDocumentReady(10)
            runCurrent()
            h.viewModel.onSelectionChanged(selectionPayload())
            h.viewModel.saveSelectionPassage()
            runCurrent()
            val state = h.viewModel.state.value
            assertFalse(state.saving)
            assertEquals("Selected words", state.selection?.selectedText)
            assertTrue(state.selectionSaveFailed)
            assertEquals(0, h.syncCalls)
        }

    @Test
    fun aNoteClosedByAccidentComesBackForTheSameWords() =
        runTest(mainDispatcherRule.dispatcher) {
            val h = Harness()
            runCurrent()
            h.viewModel.onDocumentReady(10)
            runCurrent()
            h.viewModel.onSelectionChanged(selectionPayload())
            h.viewModel.onSelectionMoving()
            assertTrue(h.viewModel.state.value.selectionMoving)
            h.viewModel.onSelectionChanged(selectionPayload())
            assertFalse(h.viewModel.state.value.selectionMoving)
            h.viewModel.openEditorForSelection()
            h.viewModel.updateEditorText("Half a thought", 14)
            h.viewModel.dismissEditor()
            assertNull(h.viewModel.state.value.editor)
            assertEquals(
                "Selected words",
                h.viewModel.state.value.selection
                    ?.selectedText,
            )
            h.viewModel.openEditorForSelection()
            assertEquals(
                "Half a thought",
                h.viewModel.state.value.editor
                    ?.text,
            )
        }

    @Test
    fun addNoteOnSelectionSuggestsTopicsAndSavesTheNote() =
        runTest(mainDispatcherRule.dispatcher) {
            val h = Harness()
            runCurrent()
            h.viewModel.onDocumentReady(10)
            runCurrent()
            h.viewModel.onSelectionChanged(selectionPayload())
            h.viewModel.selectSelectionPen("rose")
            h.viewModel.openEditorForSelection()
            var editor = h.viewModel.state.value.editor
            assertEquals(PdfEditorMode.NewHighlight, editor?.mode)
            assertEquals("Selected words", editor?.quote)
            assertEquals("rose", editor?.colour)
            assertTrue(editor?.showPens == true)

            val typed = "A note about [[att"
            h.viewModel.updateEditorText(typed, typed.length)
            editor = h.viewModel.state.value.editor
            assertEquals(listOf("Attention"), editor?.suggestions)
            h.viewModel.editorInsertTopic("Attention")
            editor = h.viewModel.state.value.editor
            assertEquals("A note about [[Attention]] ", editor?.text)
            assertTrue(editor?.suggestions?.isEmpty() == true)

            h.viewModel.saveEditor()
            runCurrent()
            val draft = h.savedDrafts.single()
            assertEquals(AnnotationKind.Passage, draft.kind)
            assertEquals("Selected words", draft.selectedText)
            assertEquals("A note about [[Attention]]", draft.content)
            assertEquals("rose", draft.highlightColour)
            assertEquals(listOf(SampleData.TOPIC_ATTENTION), draft.topicIds)
            assertEquals(1, h.syncCalls)
            val state = h.viewModel.state.value
            assertNull(state.editor)
            assertNull(state.selection)
            assertTrue(state.highlights.any { it.selectedText == "Selected words" && it.content == "A note about [[Attention]]" })
        }

    @Test
    fun pageNoteHasPageAnchorEmptyRectsAndTopicLinks() =
        runTest(mainDispatcherRule.dispatcher) {
            val h = Harness()
            runCurrent()
            h.viewModel.onDocumentReady(10)
            runCurrent()
            h.viewModel.goToPage(5)
            runCurrent()
            h.viewModel.openPageNoteEditor()
            var editor = h.viewModel.state.value.editor
            assertEquals(PdfEditorMode.PageNote, editor?.mode)
            assertEquals(5, editor?.pageNumber)
            assertFalse(editor?.showPens == true)

            val typed = "Page note [[att"
            h.viewModel.updateEditorText(typed, typed.length)
            editor = h.viewModel.state.value.editor
            assertEquals(listOf("Attention"), editor?.suggestions)
            h.viewModel.editorInsertTopic("Attention")
            h.viewModel.saveEditor()
            runCurrent()

            val draft = h.savedDrafts.single()
            assertEquals(AnnotationKind.Note, draft.kind)
            assertNull(draft.selectedText)
            assertEquals("Page note [[Attention]]", draft.content)
            assertNull(draft.highlightColour)
            assertEquals("""{"pageNumber":5,"yPercent":0,"rects":[]}""", draft.cfiRange)
            assertEquals("pdf_page", draft.sourceAnchorKind)
            assertEquals("5", draft.sourceAnchorValue)
            assertEquals(listOf(SampleData.TOPIC_ATTENTION), draft.topicIds)
            assertEquals(1, h.syncCalls)
            val stored =
                h.viewModel.state.value.highlights
                    .single()
            assertNull(stored.selectedText)
            assertEquals("Page note [[Attention]]", stored.content)
            assertFalse(stored.paintable)
        }

    @Test
    fun editRecolourAndDeletePersistImmediatelyAndKeepStoredQuote() =
        runTest(mainDispatcherRule.dispatcher) {
            val original = annotation("h1", content = "Initial note")
            val h = Harness(initialAnnotations = listOf(original))
            runCurrent()
            h.viewModel.onDocumentReady(10)
            runCurrent()

            h.viewModel.onHighlightTapped("h1")
            var editor = h.viewModel.state.value.editor
            assertEquals(PdfEditorMode.EditHighlight, editor?.mode)
            assertEquals("Stored quote", editor?.quote)
            assertEquals("Initial note", editor?.text)
            assertTrue(editor?.showPens == true)

            h.viewModel.selectEditorColour("rose")
            runCurrent()
            val recolour = h.savedDrafts.single()
            assertEquals("h1", recolour.id)
            assertEquals("rose", recolour.highlightColour)
            assertEquals("Stored quote", recolour.selectedText)
            assertEquals(original.cfiRange, recolour.cfiRange)
            assertEquals(1, h.syncCalls)
            assertEquals(
                "rose",
                h.viewModel.state.value.highlights
                    .single()
                    .colour,
            )

            val edited = "Better note [[Att"
            h.viewModel.updateEditorText(edited, edited.length)
            editor = h.viewModel.state.value.editor
            assertEquals(listOf("Attention"), editor?.suggestions)
            h.viewModel.editorInsertTopic("Attention")
            h.viewModel.saveEditor()
            runCurrent()
            val updated = h.savedDrafts.last()
            assertEquals("h1", updated.id)
            assertEquals("Better note [[Attention]]", updated.content)
            assertEquals("rose", updated.highlightColour)
            assertEquals("Stored quote", updated.selectedText)
            assertEquals(listOf(SampleData.TOPIC_ATTENTION), updated.topicIds)
            assertEquals(original.cfiRange, updated.cfiRange)
            assertEquals(2, h.syncCalls)
            assertNull(h.viewModel.state.value.editor)
            assertEquals(
                "Better note [[Attention]]",
                h.viewModel.state.value.highlights
                    .single()
                    .content,
            )

            h.viewModel.onHighlightTapped("h1")
            h.viewModel.deleteEditorAnnotation()
            runCurrent()
            assertEquals(listOf("h1"), h.deletedIds)
            assertEquals(3, h.syncCalls)
            assertNull(h.viewModel.state.value.editor)
            assertTrue(
                h.viewModel.state.value.highlights
                    .isEmpty(),
            )
        }

    @Test
    fun goToPageValidatesBoundsAndSavesPosition() =
        runTest(mainDispatcherRule.dispatcher) {
            val h = Harness()
            runCurrent()
            h.viewModel.onDocumentReady(10)
            runCurrent()
            h.viewModel.onOutline(
                """[{"title":"Chapter 1","pageNumber":2,"depth":0},{"title":" Section ","pageNumber":4,"depth":1},{"title":"","pageNumber":6,"depth":0}]""",
            )
            val outline = h.viewModel.state.value.outline
            assertEquals(
                listOf(PdfOutlineEntry("Chapter 1", 2, 0), PdfOutlineEntry("Section", 4, 1)),
                outline,
            )

            assertFalse(h.viewModel.goToPage(0))
            assertFalse(h.viewModel.goToPage(11))
            assertTrue(h.viewModel.goToPage(5))
            runCurrent()
            var state = h.viewModel.state.value
            val jump = state.jumpRequest
            assertEquals(5, jump?.pageNumber)
            assertEquals(5, state.currentPage)
            assertTrue("a page jump on a started PDF enters lookup", state.lookup.isActive)
            assertTrue("the jump must not save progress", h.savedPositions.isEmpty())
            h.viewModel.readFromHereLookup()
            runCurrent()
            assertEquals(Triple(bookId, posJson(5), 50.0), h.savedPositions.last())
            assertFalse(h.viewModel.state.value.lookup.isActive)
            h.viewModel.consumeJump(jump!!.id)
            assertNull(h.viewModel.state.value.jumpRequest)

            h.viewModel.openGoToPage()
            state = h.viewModel.state.value
            assertTrue(state.showGoToPage)
            assertEquals("5", state.goToPageInput)
            h.viewModel.updateGoToPageInput("11")
            h.viewModel.confirmGoToPage()
            state = h.viewModel.state.value
            assertTrue(state.showGoToPage)
            assertTrue(state.goToPageError)
            assertNull(state.jumpRequest)

            h.viewModel.updateGoToPageInput("7")
            h.viewModel.confirmGoToPage()
            runCurrent()
            state = h.viewModel.state.value
            assertFalse(state.showGoToPage)
            assertFalse(state.goToPageError)
            assertEquals(7, state.jumpRequest?.pageNumber)
            assertEquals(7, state.currentPage)
        }

    @Test
    fun notesEntryJumpsToItsPhysicalPageAndClosesTheSheet() =
        runTest(mainDispatcherRule.dispatcher) {
            val note =
                annotation(
                    "n1",
                    cfiRange = """{"pageNumber":6,"yPercent":0,"rects":[{"left":0.1,"top":0.25,"width":0.2,"height":0.03}]}""",
                    content = "Unlocated quote note",
                )
            val pageNote =
                annotation(
                    "p1",
                    kind = AnnotationKind.Note,
                    selectedText = null,
                    cfiRange = """{"pageNumber":1,"yPercent":0,"rects":[]}""",
                    content = "Page note",
                    highlightColour = null,
                )
            val h = Harness(initialAnnotations = listOf(note, pageNote))
            runCurrent()
            h.viewModel.onDocumentReady(10)
            runCurrent()
            h.viewModel.openNotes()
            assertTrue(h.viewModel.state.value.showNotes)
            h.viewModel.openNotesEntry("n1")
            runCurrent()
            val state = h.viewModel.state.value
            assertFalse(state.showNotes)
            assertEquals(6, state.jumpRequest?.pageNumber)
            assertEquals(0.25, state.jumpRequest?.yPercent ?: 0.0, 0.0001)

            h.viewModel.openNotesEntry("missing")
            assertEquals(
                6,
                h.viewModel.state.value.jumpRequest
                    ?.pageNumber,
            )
        }

    @Test
    fun positionUpdatesAreDebouncedAndDeduplicated() =
        runTest(mainDispatcherRule.dispatcher) {
            val h = Harness()
            runCurrent()
            h.viewModel.onDocumentReady(10)
            runCurrent()
            h.viewModel.onPositionChanged(4, 0.3, 10)
            runCurrent()
            assertEquals(4, h.viewModel.state.value.currentPage)
            assertEquals(0.3, h.viewModel.state.value.currentYPercent, 0.0001)
            assertTrue(h.savedPositions.isEmpty())

            advanceTimeBy(499)
            runCurrent()
            assertTrue(h.savedPositions.isEmpty())
            advanceTimeBy(2)
            runCurrent()
            assertEquals(
                Triple(bookId, posJson(4, 0.3), 40.0),
                h.savedPositions.single(),
            )

            h.viewModel.onPositionChanged(4, 0.3, 10)
            advanceTimeBy(1000)
            runCurrent()
            assertEquals(1, h.savedPositions.size)

            h.viewModel.onPositionChanged(6, 0.0, 10)
            runCurrent()
            h.viewModel.flushPosition()
            assertEquals(2, h.savedPositions.size)
            assertEquals(posJson(6, 0.0), h.savedPositions.last().second)
            assertEquals(60.0, h.savedPositions.last().third, 0.0)
        }

    @Test
    fun firstPositionReportMatchingTheRestoredPlaceIsNotSavedAgain() =
        runTest(mainDispatcherRule.dispatcher) {
            val h = Harness(stored = progressState(posJson(3, 0.4)))
            runCurrent()
            h.viewModel.onDocumentReady(10)
            runCurrent()
            h.viewModel.onPositionChanged(3, 0.4, 10)
            advanceTimeBy(1000)
            runCurrent()
            assertTrue(h.savedPositions.isEmpty())
            h.viewModel.onPositionChanged(4, 0.0, 10)
            advanceTimeBy(PdfReaderViewModel.POSITION_SAVE_DELAY_MILLIS + 1)
            runCurrent()
            assertEquals(1, h.savedPositions.size)
            assertEquals(posJson(4, 0.0), h.savedPositions.single().second)
        }

    @Test
    fun crossPageSelectionNoticeAndSelectionLifecycle() =
        runTest(mainDispatcherRule.dispatcher) {
            val h = Harness()
            runCurrent()
            h.viewModel.onSelectionChanged(selectionPayload())
            assertTrue(h.viewModel.state.value.selection != null)
            h.viewModel.onCrossPageSelection(PdfCrossPageWords(4, 5, "Over the break"))
            var state = h.viewModel.state.value
            assertNull(state.selection)
            assertEquals(PdfReaderNotice.CrossPageSelection, state.notice)

            h.viewModel.dismissNotice()
            assertNull(h.viewModel.state.value.notice)
            h.viewModel.onCrossPageSelection(PdfCrossPageWords(4, 5, "Over the break"))
            h.viewModel.onSelectionCleared()
            state = h.viewModel.state.value
            assertNull(state.selection)
            assertNull(state.notice)

            h.viewModel.onSelectionChanged(selectionPayload())
            assertEquals(
                "Selected words",
                h.viewModel.state.value.selection
                    ?.selectedText,
            )
            h.viewModel.cancelSelection()
            state = h.viewModel.state.value
            assertNull(state.selection)
            assertTrue(state.clearSelectionSignal > 0)
        }

    @Test
    fun togglesReadingPreferences() =
        runTest(mainDispatcherRule.dispatcher) {
            val h = Harness()
            runCurrent()
            assertFalse(h.viewModel.state.value.darkReading)
            assertFalse(h.viewModel.state.value.singlePage)
            h.viewModel.toggleDarkReading()
            h.viewModel.toggleSinglePage()
            assertTrue(h.viewModel.state.value.darkReading)
            assertTrue(h.viewModel.state.value.singlePage)
            h.viewModel.toggleDarkReading()
            h.viewModel.toggleSinglePage()
            assertFalse(h.viewModel.state.value.darkReading)
            assertFalse(h.viewModel.state.value.singlePage)
        }

    @Test
    fun rotationIsKeptPerBookAndLeavesHighlightsSelectionAndPlaceIntact() =
        runTest(mainDispatcherRule.dispatcher) {
            val store = FakePdfViewPreferencesStore()
            val saved = annotation("h1", content = "Stored note")
            val h =
                Harness(
                    stored = progressState(posJson(7, 0.4)),
                    initialAnnotations = listOf(saved),
                    viewStore = store,
                )
            runCurrent()
            h.viewModel.onSelectionChanged(selectionPayload(page = 7, text = "Still selected"))
            val before = h.viewModel.state.value
            assertEquals(7, before.currentPage)
            assertEquals(0.4, before.currentYPercent, 0.0001)
            val highlightBefore = before.highlights.single()
            val selectionBefore = before.selection

            h.viewModel.rotateClockwise()
            assertEquals(90, h.viewModel.state.value.rotation)
            assertEquals(90, store.saved[bookId]?.rotation)
            assertEquals(7, h.viewModel.state.value.currentPage)
            assertEquals(0.4, h.viewModel.state.value.currentYPercent, 0.0001)
            assertEquals(
                highlightBefore,
                h.viewModel.state.value.highlights
                    .single(),
            )
            assertEquals(selectionBefore, h.viewModel.state.value.selection)
            assertTrue(
                h.viewModel.state.value.highlights
                    .single()
                    .annotation.cfiRange == saved.cfiRange,
            )

            h.viewModel.rotateClockwise()
            assertEquals(180, h.viewModel.state.value.rotation)
            h.viewModel.rotateCounterClockwise()
            assertEquals(90, h.viewModel.state.value.rotation)
            h.viewModel.resetRotation()
            assertEquals(0, h.viewModel.state.value.rotation)

            // A new visit for the same book restores the stored rotation.
            h.viewModel.rotateClockwise()
            val reopened =
                Harness(
                    stored = progressState(posJson(7, 0.4)),
                    initialAnnotations = listOf(saved),
                    viewStore = store,
                )
            runCurrent()
            assertEquals(90, reopened.viewModel.state.value.rotation)
            assertTrue(reopened.viewModel.initialStateJson().contains("\"rotation\":90"))
            assertEquals(7, reopened.viewModel.state.value.currentPage)
            assertEquals(0.4, reopened.viewModel.state.value.currentYPercent, 0.0001)
            assertTrue(
                reopened.viewModel.state.value.highlights
                    .single()
                    .rects
                    .isNotEmpty(),
            )
        }

    @Test
    fun zoomPresetsStepFromTheRenderedPercentAndPersist() =
        runTest(mainDispatcherRule.dispatcher) {
            val store = FakePdfViewPreferencesStore()
            val h = Harness(viewStore = store)
            runCurrent()
            assertEquals(PdfZoom.FitWidth, h.viewModel.state.value.zoom)
            h.viewModel.onViewStateChanged("""{"zoom":"page-width","renderedPercent":48}""")
            assertEquals(48.0, h.viewModel.state.value.renderedZoomPercent ?: 0.0, 0.0001)
            assertEquals(PdfZoom.FitWidth, h.viewModel.state.value.zoom)

            h.viewModel.zoomIn()
            assertEquals(PdfZoom.Percent(58), h.viewModel.state.value.zoom)
            assertEquals(PdfZoom.Percent(58), store.saved[bookId]?.zoom)
            h.viewModel.zoomIn()
            assertEquals(PdfZoom.Percent(68), h.viewModel.state.value.zoom)
            h.viewModel.zoomOut()
            assertEquals(PdfZoom.Percent(58), h.viewModel.state.value.zoom)

            h.viewModel.selectZoom(PdfZoom.WholePage)
            assertEquals(PdfZoom.WholePage, h.viewModel.state.value.zoom)
            h.viewModel.onViewStateChanged("""{"zoom":"page-fit","renderedPercent":30}""")
            h.viewModel.zoomOut()
            assertEquals(PdfZoom.Percent(20), h.viewModel.state.value.zoom)

            h.viewModel.selectZoom(PdfZoom.Percent(400))
            h.viewModel.zoomIn()
            assertEquals(PdfZoom.Percent(400), h.viewModel.state.value.zoom)
            h.viewModel.selectZoom(PdfZoom.Percent(10))
            h.viewModel.zoomOut()
            assertEquals(PdfZoom.Percent(10), h.viewModel.state.value.zoom)
            h.viewModel.selectZoom(PdfZoom.Percent(100))
            assertTrue(h.viewModel.initialStateJson().contains("\"zoom\":100"))

            // Pinch reporting a new percentage updates state and saves it.
            h.viewModel.onViewStateChanged("""{"zoom":137,"renderedPercent":137.4}""")
            assertEquals(PdfZoom.Percent(137), h.viewModel.state.value.zoom)
            assertEquals(137.4, h.viewModel.state.value.renderedZoomPercent ?: 0.0, 0.0001)
            assertEquals(PdfZoom.Percent(137), store.saved[bookId]?.zoom)
        }

    @Test
    fun readingModeAndPageColoursPersistPerBook() =
        runTest(mainDispatcherRule.dispatcher) {
            val store = FakePdfViewPreferencesStore()
            val h = Harness(viewStore = store)
            runCurrent()
            assertFalse(h.viewModel.state.value.singlePage)
            assertTrue(h.viewModel.state.value.pageInverted)
            assertTrue(h.viewModel.initialStateJson().contains("\"pageInverted\":true"))

            h.viewModel.selectScrollMode(PdfScrollMode.Page)
            h.viewModel.setPageInverted(false)
            assertTrue(h.viewModel.state.value.singlePage)
            assertFalse(h.viewModel.state.value.pageInverted)
            assertEquals(PdfScrollMode.Page, store.saved[bookId]?.scrollMode)
            assertEquals(false, store.saved[bookId]?.pageInverted)
            val json = h.viewModel.initialStateJson()
            assertTrue(json.contains("\"singlePage\":true"))
            assertTrue(json.contains("\"pageInverted\":false"))

            val reopened = Harness(viewStore = store)
            runCurrent()
            assertTrue(reopened.viewModel.state.value.singlePage)
            assertFalse(reopened.viewModel.state.value.pageInverted)
        }

    @Test
    fun askNostosContextCarriesTheSelectedPageAndWordsAndJumpsFromEvidence() =
        runTest(mainDispatcherRule.dispatcher) {
            val h =
                Harness(
                    stored = progressState(posJson(7, 0.2)),
                    initialAnnotations = listOf(annotation("h1", cfiRange = """{"pageNumber":4,"rects":[]}""", sourceAnchorValue = "4")),
                )
            runCurrent()
            val pageOnly = pdfAskNostosContext(h.viewModel.state.value)
            assertEquals("reader", pageOnly.surface)
            assertEquals("/reader/$bookId", pageOnly.route)
            assertEquals(bookId, pageOnly.bookId)
            assertEquals("Report 911", pageOnly.bookTitle)
            assertEquals("pdf", pageOnly.bookFormat)
            assertEquals("pdf", pageOnly.readerType)
            assertEquals(7, pageOnly.pdfPage)
            assertNull(pageOnly.selectedText)

            h.viewModel.onSelectionChanged(selectionPayload(page = 3, text = "Words to ask about"))
            val withSelection = pdfAskNostosContext(h.viewModel.state.value)
            assertEquals(3, withSelection.pdfPage)
            assertEquals("Words to ask about", withSelection.selectedText)
            assertEquals(bookId, withSelection.bookId)

            h.viewModel.jumpToAnnotation("h1")
            assertEquals(
                4,
                h.viewModel.state.value.jumpRequest
                    ?.pageNumber,
            )
            h.viewModel.consumeJump(
                h.viewModel.state.value.jumpRequest!!
                    .id,
            )
            assertEquals(4, h.viewModel.state.value.currentPage)
            assertNull(h.viewModel.state.value.jumpRequest)
        }

    @Test
    fun repinMovesAStalePassageFromASelectionOrTheCurrentPage() =
        runTest(mainDispatcherRule.dispatcher) {
            val stalePassage =
                annotation(
                    id = "stale-passage",
                    selectedText = "Old words",
                    content = "Keep this note",
                    topicIds = listOf(SampleData.TOPIC_ATTENTION),
                ).copy(placedState = PlacedState.NotPlaced)
            val staleHighlight =
                annotation(
                    id = "stale-highlight",
                    selectedText = "Old quote",
                    content = "",
                    kind = AnnotationKind.Note,
                ).copy(placedState = PlacedState.NotPlaced)
            val h =
                Harness(
                    stored = progressState(posJson(3)),
                    initialAnnotations = listOf(stalePassage, staleHighlight),
                )
            runCurrent()
            h.viewModel.onDocumentReady(10)

            h.viewModel.beginRepin("stale-passage")
            assertEquals(
                "stale-passage",
                h.viewModel.state.value.repin
                    ?.annotationId,
            )
            assertEquals(
                true,
                h.viewModel.state.value.repin
                    ?.isPassage,
            )
            h.viewModel.onSelectionChanged(selectionPayload(page = 6, text = "New words"))
            h.viewModel.saveRepinFromSelection()
            runCurrent()
            val selectionCall = h.repinCalls.single()
            assertEquals("stale-passage", selectionCall.id)
            assertEquals("pdf_page", selectionCall.sourceAnchorKind)
            assertEquals("6", selectionCall.sourceAnchorValue)
            assertEquals(
                PdfHighlightCodec.highlightRangeJson(
                    6,
                    listOf(PdfRect(0.1, 0.2, 0.3, 0.4)),
                ),
                selectionCall.cfiRange,
            )
            assertEquals("6", selectionCall.passageEnd)
            assertEquals("New words", selectionCall.selectedText)
            assertNull(selectionCall.contextBefore)
            assertNull(selectionCall.passageTitle)
            assertNull(h.viewModel.state.value.repin)
            assertNull(h.viewModel.state.value.selection)
            assertEquals(1, h.syncCalls)
            val updatedPassage =
                h.viewModel.state.value.highlights
                    .first { it.id == "stale-passage" }
            assertEquals("Keep this note", updatedPassage.content)
            assertEquals(listOf(SampleData.TOPIC_ATTENTION), updatedPassage.topicIds)
            assertEquals(PlacedState.Placed, updatedPassage.annotation.placedState)
            assertEquals(6, updatedPassage.pageNumber)

            // A plain highlight re-pins with the current page, keeping its quote and text.
            h.viewModel.beginRepin("stale-highlight")
            assertEquals(
                false,
                h.viewModel.state.value.repin
                    ?.isPassage,
            )
            h.viewModel.goToPage(9)
            h.viewModel.useCurrentPlaceForRepin()
            runCurrent()
            val placeCall = h.repinCalls.last()
            assertEquals("stale-highlight", placeCall.id)
            assertEquals("pdf_page", placeCall.sourceAnchorKind)
            assertEquals("9", placeCall.sourceAnchorValue)
            assertEquals(PdfHighlightCodec.positionRangeJson(9, 0.0), placeCall.cfiRange)
            assertNull(placeCall.passageEnd)
            assertNull(placeCall.selectedText)
            assertNull(h.viewModel.state.value.repin)
            val updatedHighlight =
                h.viewModel.state.value.highlights
                    .first { it.id == "stale-highlight" }
            assertEquals("Old quote", updatedHighlight.selectedText)
            assertEquals(9, updatedHighlight.pageNumber)
        }

    @Test
    fun failedRepinStaysInThePillAndCancelClearsSelection() =
        runTest(mainDispatcherRule.dispatcher) {
            val stale =
                annotation(
                    id = "stale-passage",
                    selectedText = "Old words",
                    content = "Keep this note",
                ).copy(placedState = PlacedState.NotPlaced)
            val h =
                Harness(
                    stored = progressState(posJson(3)),
                    initialAnnotations = listOf(stale),
                    repinResult = false,
                )
            runCurrent()
            h.viewModel.onDocumentReady(10)
            h.viewModel.beginRepin("stale-passage")
            h.viewModel.onSelectionChanged(selectionPayload(page = 5, text = "Fresh words"))
            h.viewModel.saveRepinFromSelection()
            runCurrent()
            val repin = h.viewModel.state.value.repin
            assertNotNull(repin)
            assertFalse(repin!!.saving)
            assertTrue(repin.failed)
            assertNotNull(h.viewModel.state.value.selection)
            assertEquals(0, h.syncCalls)

            h.viewModel.cancelRepin()
            assertNull(h.viewModel.state.value.repin)
            assertNull(h.viewModel.state.value.selection)
            assertTrue(h.viewModel.state.value.clearSelectionSignal > 0)
        }

    @Test
    fun viewSettingsSheetOpensAndCloses() =
        runTest(mainDispatcherRule.dispatcher) {
            val h = Harness()
            runCurrent()
            assertFalse(h.viewModel.state.value.showViewSettings)
            h.viewModel.openViewSettings()
            assertTrue(h.viewModel.state.value.showViewSettings)
            h.viewModel.closeViewSettings()
            assertFalse(h.viewModel.state.value.showViewSettings)
        }

    @Test
    fun unavailableWhenBookIsMissingOrNotADownloadedPdf() =
        runTest(mainDispatcherRule.dispatcher) {
            val epubDetail =
                pdfDetail().let { detail ->
                    detail.copy(
                        book = detail.book.copy(format = "epub"),
                        localFile =
                            detail.localFile!!.copy(
                                localPath = "/tmp/$bookId.epub",
                                state = LocalFileState.Running,
                            ),
                    )
                }
            val notPdf = Harness(detail = epubDetail)
            runCurrent()
            assertTrue(notPdf.viewModel.state.value.unavailable)
            assertFalse(notPdf.viewModel.state.value.contentReady)

            val missing = Harness(detail = null)
            runCurrent()
            assertTrue(missing.viewModel.state.value.unavailable)
        }

    @Test
    fun pdfDetectionUsesFormatOrLocalExtensionAndDownloadState() {
        val detail = pdfDetail()
        assertTrue(isPdfDownloaded(detail))
        assertTrue(isPdfBook(detail.book, detail.localFile))
        assertTrue(
            isPdfDownloaded(
                detail.copy(
                    book = detail.book.copy(format = "epub"),
                    localFile = detail.localFile!!.copy(localPath = "/tmp/book.pdf"),
                ),
            ),
        )
        assertTrue(
            isPdfBook(
                detail.book.copy(format = null),
                LocalFileInfo(bookId = bookId, state = LocalFileState.Done, localPath = "/tmp/book.PDF"),
            ),
        )
        assertFalse(isPdfDownloaded(detail.copy(localFile = detail.localFile!!.copy(state = LocalFileState.Running))))
        assertFalse(isPdfDownloaded(detail.copy(localFile = null)))
        assertFalse(
            isPdfDownloaded(
                detail.copy(
                    book = detail.book.copy(format = "epub"),
                    localFile = detail.localFile!!.copy(localPath = "/tmp/book.epub"),
                ),
            ),
        )
    }

    @Test
    fun markingTwoPagesSavesOnePassageBetweenThem() =
        runTest(mainDispatcherRule.dispatcher) {
            val store = FakePassageMarkStore()
            val h =
                Harness(
                    stored = progressState(posJson(3)),
                    passageStore = store,
                )
            runCurrent()
            h.viewModel.onDocumentReady(10)
            h.viewModel.markPassageHere()
            val first = h.viewModel.state.value.passageMark
            assertEquals("pdf", first?.format)
            assertEquals("3", first?.start)
            assertEquals("3", first?.end)
            assertEquals(first, store.marks[bookId])
            assertNull(h.viewModel.state.value.passageDraft)

            h.viewModel.goToPage(7)
            h.viewModel.markPassageHere()
            val draft = h.viewModel.state.value.passageDraft
            assertEquals("pdf", draft?.format)
            assertEquals("pdf_page", draft?.anchorKind)
            assertEquals("3", draft?.start)
            assertEquals("7", draft?.end)
            assertEquals("Pages 3–7", draft?.title)
            assertEquals(first, h.viewModel.state.value.passageMark)

            h.viewModel.updatePassageTitle("My passage")
            h.viewModel.updatePassageNote("Kept [[Memory]]")
            h.viewModel.togglePassageTopic(SampleData.TOPIC_ATTENTION)
            h.viewModel.togglePassageTopic(SampleData.TOPIC_MORAL_LUCK)
            h.viewModel.togglePassageTopic(SampleData.TOPIC_MORAL_LUCK)
            h.viewModel.savePassageDraft()
            runCurrent()
            val saved = h.savedDrafts.single()
            assertEquals(AnnotationKind.Passage, saved.kind)
            assertNull(saved.selectedText)
            assertEquals("My passage", saved.passageTitle)
            assertEquals("Kept [[Memory]]", saved.content)
            assertEquals("pdf_page", saved.sourceAnchorKind)
            assertEquals("3", saved.sourceAnchorValue)
            assertEquals("7", saved.passageEnd)
            assertNull(saved.cfiRange)
            assertEquals("sage", saved.highlightColour)
            assertEquals(
                setOf(SampleData.TOPIC_ATTENTION, SampleData.TOPIC_MEMORY),
                saved.topicIds.toSet(),
            )
            assertNull(h.viewModel.state.value.passageDraft)
            assertNull(h.viewModel.state.value.passageMark)
            assertNull(store.marks[bookId])
            assertEquals(1, h.syncCalls)
            assertTrue(h.viewModel.state.value.lookup.isActive)
            assertTrue(h.savedPositions.isEmpty())
        }

    @Test
    fun selectionMarksKeepTheirWordsAndOrderAcrossPages() =
        runTest(mainDispatcherRule.dispatcher) {
            val store = FakePassageMarkStore()
            val h = Harness(stored = progressState(posJson(3)), passageStore = store)
            runCurrent()
            h.viewModel.onDocumentReady(10)
            h.viewModel.onSelectionChanged(selectionPayload(page = 6, text = "Last words"))
            h.viewModel.markPassageFromSelection()
            assertNull(h.viewModel.state.value.selection)
            assertTrue(h.viewModel.state.value.clearSelectionSignal > 0)
            assertEquals(
                "6",
                h.viewModel.state.value.passageMark
                    ?.start,
            )

            h.viewModel.onSelectionChanged(selectionPayload(page = 4, text = "First words"))
            h.viewModel.markPassageFromSelection()
            val draft = h.viewModel.state.value.passageDraft
            assertEquals("4", draft?.start)
            assertEquals("6", draft?.end)
            assertEquals("First words … Last words", draft?.selectedText)
            assertEquals("Pages 4–6", draft?.title)

            h.viewModel.savePassageDraft()
            runCurrent()
            val saved = h.savedDrafts.single()
            assertEquals("First words … Last words", saved.selectedText)
            assertEquals("4", saved.sourceAnchorValue)
            assertEquals("6", saved.passageEnd)
            assertEquals("Pages 4–6", saved.passageTitle)
            assertEquals(AnnotationKind.Passage, saved.kind)
        }

    @Test
    fun wordsOverAPageBreakAreKeptAsOnePassage() =
        runTest(mainDispatcherRule.dispatcher) {
            val h = Harness(stored = progressState(posJson(4)))
            runCurrent()
            h.viewModel.onDocumentReady(10)
            h.viewModel.onCrossPageSelection(PdfCrossPageWords(4, 5, "Over\nthe break"))
            h.viewModel.keepCrossPageWords()
            val state = h.viewModel.state.value
            assertNull(state.notice)
            assertNull(state.crossPageWords)
            assertTrue(state.clearSelectionSignal > 0)
            assertEquals("Over the break", state.passageDraft?.opening)

            h.viewModel.savePassageDraft()
            runCurrent()
            val saved = h.savedDrafts.single()
            assertEquals("Over\nthe break", saved.selectedText)
            assertEquals("4", saved.sourceAnchorValue)
            assertEquals("5", saved.passageEnd)
        }

    @Test
    fun openPassageMarkSurvivesReopeningJumpsAndCancels() =
        runTest(mainDispatcherRule.dispatcher) {
            val store = FakePassageMarkStore()
            val first = Harness(stored = progressState(posJson(3)), passageStore = store)
            runCurrent()
            first.viewModel.onDocumentReady(10)
            first.viewModel.markPassageHere()
            first.viewModel.goToPage(7)

            val reopened = Harness(stored = progressState(posJson(7)), passageStore = store)
            runCurrent()
            reopened.viewModel.onDocumentReady(10)
            val mark = reopened.viewModel.state.value.passageMark
            assertEquals("3", mark?.start)
            assertEquals("3", mark?.end)

            reopened.viewModel.goToPassageMark()
            val jump = reopened.viewModel.state.value.jumpRequest
            assertEquals(3, jump?.pageNumber)
            reopened.viewModel.cancelPassageMark()
            assertNull(reopened.viewModel.state.value.passageMark)
            assertNull(store.marks[bookId])

            reopened.viewModel.markPassageHere()
            reopened.viewModel.goToPage(5)
            reopened.viewModel.markPassageHere()
            assertNotNull(reopened.viewModel.state.value.passageDraft)
        }

    @Test
    fun failedPassageSaveKeepsTheDraftAndOpenMark() =
        runTest(mainDispatcherRule.dispatcher) {
            val store = FakePassageMarkStore()
            val h = Harness(stored = progressState(posJson(3)), passageStore = store, saveFails = true)
            runCurrent()
            h.viewModel.onDocumentReady(10)
            h.viewModel.markPassageHere()
            h.viewModel.goToPage(5)
            h.viewModel.markPassageHere()
            h.viewModel.updatePassageNote("Keep this")
            h.viewModel.savePassageDraft()
            runCurrent()
            val draft = h.viewModel.state.value.passageDraft
            assertNotNull(draft)
            assertFalse(draft!!.saving)
            assertTrue(draft.failed)
            assertEquals(
                "3",
                h.viewModel.state.value.passageMark
                    ?.start,
            )
            assertNotNull(store.marks[bookId])
            assertTrue(h.savedDrafts.isEmpty())
            assertTrue(h.deletedIds.isEmpty())
            assertEquals(0, h.syncCalls)
        }

    @Test
    fun pageJumpOnAStartedPdfEntersLookupAndGoBackWritesZeroProgress() =
        runTest(mainDispatcherRule.dispatcher) {
            val h = Harness(stored = progressState(posJson(1)))
            runCurrent()
            h.viewModel.onDocumentReady(10)
            runCurrent()
            assertTrue(h.viewModel.goToPage(5))
            runCurrent()
            val lookup = h.viewModel.state.value.lookup
            assertTrue(lookup.isActive)
            assertEquals(LookupEntryStatus.Started, lookup.active?.status)
            assertTrue(h.savedPositions.isEmpty())

            h.viewModel.goBackLookup()
            runCurrent()
            assertFalse(h.viewModel.state.value.lookup.isActive)
            assertEquals(
                1,
                h.viewModel.state.value.jumpRequest
                    ?.pageNumber,
            )
            assertTrue("Go back writes no progress", h.savedPositions.isEmpty())
        }

    @Test
    fun finishedPdfShowsFinishedLookupAndReadAgainCallsReopenAfterConfirmation() =
        runTest(mainDispatcherRule.dispatcher) {
            val detail =
                pdfDetail().let { d ->
                    d.copy(book = d.book.copy(readingStatus = ReadingStatus.Finished))
                }
            val h = Harness(detail = detail, stored = progressState(posJson(10), percent = 100.0))
            runCurrent()
            h.viewModel.onDocumentReady(10)
            runCurrent()
            assertEquals(
                LookupEntryStatus.Finished,
                h.viewModel.state.value.lookup.active
                    ?.status,
            )

            h.viewModel.confirmReadAgainLookup()
            runCurrent()
            assertTrue(h.reopenedPositions.isEmpty())
            h.viewModel.requestReadAgainLookup()
            assertTrue(h.viewModel.state.value.lookup.readAgainConfirmPending)
            h.viewModel.confirmReadAgainLookup()
            runCurrent()
            assertEquals(1, h.reopenedPositions.size)
            assertEquals(bookId, h.reopenedPositions.single().first)
            assertFalse(h.viewModel.state.value.lookup.isActive)
            assertEquals(1, h.syncCalls)
        }

    @Test
    fun notesJumpEntersLookupAndReadFromHereCommitUndoRestoresTheSavedPage() =
        runTest(mainDispatcherRule.dispatcher) {
            val note =
                annotation(
                    "n1",
                    cfiRange = """{"pageNumber":6,"yPercent":0.25,"rects":[]}""",
                    content = "A note",
                )
            val h = Harness(stored = progressState(posJson(1)), initialAnnotations = listOf(note))
            runCurrent()
            h.viewModel.onDocumentReady(10)
            runCurrent()
            h.viewModel.openNotesEntry("n1")
            assertTrue(h.viewModel.state.value.lookup.isActive)
            assertTrue(h.savedPositions.isEmpty())

            h.viewModel.readFromHereLookup()
            runCurrent()
            assertEquals(posJson(6, 0.25), h.savedPositions.last().second)
            assertEquals(
                posJson(1),
                h.viewModel.state.value.lookup.moveUndo
                    ?.previousPlace
                    ?.locator,
            )

            h.viewModel.undoLookupMove()
            runCurrent()
            assertEquals(posJson(1), h.savedPositions.last().second)
            assertEquals(
                1,
                h.viewModel.state.value.jumpRequest
                    ?.pageNumber,
            )
        }

    @Test
    fun sustainedPageTurnsInPdfLookupRecordAOnceOnlyResumeOffer() =
        runTest(mainDispatcherRule.dispatcher) {
            val store = FakeResumeOfferStore()
            val h = Harness(stored = progressState(posJson(1)), resumeOfferStore = store)
            runCurrent()
            h.viewModel.onDocumentReady(10)
            runCurrent()
            assertTrue(h.viewModel.goToPage(5))
            h.viewModel.onPositionChanged(5, 0.0, 10)
            for (page in 6..10) {
                h.viewModel.onPositionChanged(page, 0.0, 10)
            }
            assertTrue(h.viewModel.state.value.lookup.emphasizesReadFromHere)
            h.viewModel.goBackLookup()
            runCurrent()
            assertTrue(store.hasOffer(bookId))

            val next = Harness(stored = progressState(posJson(1)), resumeOfferStore = store)
            runCurrent()
            next.viewModel.onDocumentReady(10)
            runCurrent()
            assertTrue(next.viewModel.state.value.lookup.resumeOfferVisible)
            next.viewModel.dismissResumeOffer()
            assertFalse(next.viewModel.state.value.lookup.resumeOfferVisible)
            assertFalse(store.hasOffer(bookId))
        }

    @Test
    fun readAlongDetachedEntersPdfLookupAndReturnToAudioEndsIt() =
        runTest(mainDispatcherRule.dispatcher) {
            val h = Harness(stored = progressState(posJson(1)))
            runCurrent()
            h.viewModel.onDocumentReady(10)
            runCurrent()
            h.viewModel.onReadAlongDetached()
            assertTrue(h.viewModel.state.value.lookup.isActive)
            assertTrue(
                h.viewModel.state.value.lookup.active
                    ?.fromReadAlongDetached == true,
            )
            h.viewModel.onReadAlongReturnedToAudio()
            assertFalse(h.viewModel.state.value.lookup.isActive)
        }

    @Test
    fun goBackRestoresAPercentOnlySavedPlaceUsingTheDocumentPageCount() =
        runTest(mainDispatcherRule.dispatcher) {
            val h = Harness(stored = progressState(locator = "", percent = 50.0))
            runCurrent()
            h.viewModel.onDocumentReady(10)
            runCurrent()
            assertEquals(5, h.viewModel.state.value.currentPage)
            val savesBeforeLookup = h.savedPositions.size

            h.viewModel.goToPage(8)
            runCurrent()
            assertTrue(h.viewModel.state.value.lookup.isActive)
            assertEquals(8, h.viewModel.state.value.currentPage)

            h.viewModel.goBackLookup()
            runCurrent()
            assertFalse(h.viewModel.state.value.lookup.isActive)
            assertEquals(5, h.viewModel.state.value.currentPage)
            assertEquals(
                5,
                h.viewModel.state.value.jumpRequest
                    ?.pageNumber,
            )
            assertEquals("Go back writes zero progress", savesBeforeLookup, h.savedPositions.size)
        }

    @Test
    fun lookupUndoRestoresFinishedDateAndReopenFlag() =
        runTest(mainDispatcherRule.dispatcher) {
            val note = annotation("n1", cfiRange = """{"pageNumber":6,"yPercent":0.25,"rects":[]}""", content = "A note")
            val detail = pdfDetail()
            val h =
                Harness(
                    detail = detail.copy(book = detail.book.copy(finishedAtMillis = 987_654L)),
                    stored = progressState(posJson(1)).copy(reopenPending = true),
                    initialAnnotations = listOf(note),
                )
            runCurrent()
            h.viewModel.onDocumentReady(10)
            h.viewModel.openNotesEntry("n1")
            runCurrent()
            h.viewModel.readFromHereLookup()
            runCurrent()
            h.viewModel.undoLookupMove()
            runCurrent()
            val restored = h.restoredProgress.single()
            assertEquals(posJson(1), restored.locator)
            assertEquals(10.0, restored.percent, 0.0001)
            assertEquals(ReadingStatus.Reading, restored.readingStatus)
            assertEquals(987_654L, restored.finishedAtMillis)
            assertTrue(restored.reopenPending)
            assertEquals(
                1,
                h.viewModel.state.value.jumpRequest
                    ?.pageNumber,
            )
        }

    @Test
    fun lookupUndoOnANotStartedPdfRestoresTheStartAndUnreadStatus() =
        runTest(mainDispatcherRule.dispatcher) {
            val note = annotation("n1", cfiRange = """{"pageNumber":6,"yPercent":0.25,"rects":[]}""", content = "A note")
            val detail = pdfDetail()
            val h =
                Harness(
                    detail =
                        detail.copy(
                            book =
                                detail.book.copy(
                                    readingStatus = ReadingStatus.Unread,
                                    finishedAtMillis = null,
                                ),
                        ),
                    stored = null,
                    initialAnnotations = listOf(note),
                    initialNoteId = "n1",
                )
            runCurrent()
            h.viewModel.onDocumentReady(10)
            runCurrent()
            assertEquals(
                LookupEntryStatus.NotStarted,
                h.viewModel.state.value.lookup.active
                    ?.status,
            )
            h.viewModel.readFromHereLookup()
            runCurrent()
            assertEquals(6, PdfHighlightCodec.parsePosition(h.savedPositions.last().second)?.pageNumber)

            h.viewModel.undoLookupMove()
            runCurrent()
            val restored = h.restoredProgress.single()
            assertEquals("", restored.locator)
            assertEquals(0.0, restored.percent, 0.0001)
            assertEquals(ReadingStatus.Unread, restored.readingStatus)
            assertNull(restored.finishedAtMillis)
            assertFalse(restored.reopenPending)
            assertEquals(
                1,
                h.viewModel.state.value.jumpRequest
                    ?.pageNumber,
            )
        }

    @Test
    fun transientLookupTargetOpensThereWithoutWritingProgress() =
        runTest(mainDispatcherRule.dispatcher) {
            val target = posJson(7, 0.5)
            val h =
                Harness(
                    stored = progressState(posJson(1)),
                    initialOpenIntent = LookupIntent.Lookup,
                    initialLookupLocator = target,
                    initialLookupPercent = 70.0,
                )
            runCurrent()
            h.viewModel.onDocumentReady(10)
            runCurrent()
            assertEquals(7, h.viewModel.state.value.initialPage)
            assertEquals(0.5, h.viewModel.state.value.initialYPercent, 0.0001)
            assertEquals(
                posJson(1),
                h.viewModel.state.value.lookup.active
                    ?.savedPlace
                    ?.locator,
            )
            assertTrue(h.savedPositions.isEmpty())
        }

    @Test
    fun remoteOfferCannotBeAcceptedWhileLookupIsActive() =
        runTest(mainDispatcherRule.dispatcher) {
            val note = annotation("n1", cfiRange = """{"pageNumber":6,"yPercent":0.25,"rects":[]}""", content = "A note")
            val h =
                Harness(
                    stored = progressState(posJson(1), remoteLocator = posJson(4)),
                    initialAnnotations = listOf(note),
                    initialNoteId = "n1",
                )
            runCurrent()
            h.viewModel.onDocumentReady(10)
            runCurrent()
            assertTrue(h.viewModel.state.value.lookup.isActive)
            assertNotNull(h.viewModel.state.value.remoteOffer)
            h.viewModel.jumpToRemote()
            runCurrent()
            assertEquals(0, h.acceptRemoteCalls)
            assertTrue(h.savedPositions.isEmpty())
            assertNotNull(h.viewModel.state.value.remoteOffer)
        }

    @Test
    fun undoAfterNormalScrollOnUnreadPdfRestoresReadingStatusAndPlace() =
        runTest(mainDispatcherRule.dispatcher) {
            val note = annotation("n1", cfiRange = """{"pageNumber":7,"yPercent":0.25,"rects":[]}""", content = "A note")
            val detail = pdfDetail()
            val h =
                Harness(
                    detail =
                        detail.copy(
                            book =
                                detail.book.copy(
                                    readingStatus = ReadingStatus.Unread,
                                    finishedAtMillis = null,
                                ),
                        ),
                    stored = null,
                    initialAnnotations = listOf(note),
                )
            runCurrent()
            h.viewModel.onDocumentReady(10)
            runCurrent()

            // First position report resolves initial layout, second schedules a normal debounced save.
            h.viewModel.onPositionChanged(pageNumber = 1, yPercent = 0.0, numPages = 10)
            h.viewModel.onPositionChanged(pageNumber = 3, yPercent = 0.0, numPages = 10)
            advanceTimeBy(1000)
            runCurrent()
            assertEquals(3, PdfHighlightCodec.parsePosition(h.savedPositions.last().second)?.pageNumber)

            h.viewModel.openNotesEntry("n1")
            runCurrent()
            h.viewModel.readFromHereLookup()
            runCurrent()
            assertEquals(7, PdfHighlightCodec.parsePosition(h.savedPositions.last().second)?.pageNumber)

            h.viewModel.undoLookupMove()
            runCurrent()
            val restored = h.restoredProgress.single()
            assertEquals(posJson(3), restored.locator)
            assertEquals(ReadingStatus.Reading, restored.readingStatus)
            assertNull(restored.finishedAtMillis)
            assertFalse(restored.reopenPending)
            assertEquals(
                3,
                h.viewModel.state.value.jumpRequest
                    ?.pageNumber,
            )
        }
}
