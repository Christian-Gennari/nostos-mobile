package page.nostos.app.ui.reader.epub

import android.app.Application
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.util.Url
import org.readium.r2.shared.util.mediatype.MediaType
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import page.nostos.app.data.LookupResumeOfferStore
import page.nostos.app.data.ReaderPreferencesStore
import page.nostos.app.testing.MainDispatcherRule
import page.nostos.app.testing.SampleData
import page.nostos.app.ui.reader.HighlightPen
import page.nostos.app.ui.reader.PassageMark
import page.nostos.app.ui.reader.PassageMarkStore
import page.nostos.app.ui.reader.PixelBounds
import page.nostos.app.ui.reader.ReaderPageMode
import page.nostos.app.ui.reader.ReaderPreferences
import page.nostos.app.ui.reader.ReaderTheme
import page.nostos.app.ui.reader.ReaderTypeface
import page.nostos.shared.lookup.LookupEntryStatus
import page.nostos.shared.lookup.LookupIntent
import page.nostos.shared.repository.Annotation
import page.nostos.shared.repository.AnnotationDraft
import page.nostos.shared.repository.AnnotationKind
import page.nostos.shared.repository.BookDetail
import page.nostos.shared.repository.PlacedState
import page.nostos.shared.repository.ProgressState
import page.nostos.shared.repository.ReadingStatus
import page.nostos.shared.repository.RemotePosition
import page.nostos.shared.repository.Topic

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class EpubReaderViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private class InMemoryPreferencesStore(
        initial: ReaderPreferences = ReaderPreferences(),
    ) : ReaderPreferencesStore {
        var current = initial
        var saves = 0

        override fun load(): ReaderPreferences = current

        override fun save(preferences: ReaderPreferences) {
            current = preferences
            saves += 1
        }
    }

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

    private data class RestoredProgress(
        val bookId: String,
        val locator: String,
        val percent: Double,
        val readingStatus: ReadingStatus,
        val finishedAtMillis: Long?,
        val reopenPending: Boolean,
    )

    private class FakeReader {
        val detail = MutableStateFlow<BookDetail?>(SampleData.mobyDetail)
        val annotations = MutableStateFlow(SampleData.annotations.filter { it.bookId == SampleData.MOBY_ID })
        val topics = MutableStateFlow(SampleData.topics)
        val progress =
            MutableStateFlow<ProgressState?>(
                ProgressState(
                    bookId = SampleData.MOBY_ID,
                    locator = "epubcfi(/6/2!/4/2,/1:0)",
                    percent = 8.0,
                    readingStatus = ReadingStatus.Reading,
                    updatedAtMillis = SampleData.NOW_MILLIS,
                    remotePosition = null,
                ),
            )
        val savedProgress = mutableListOf<Triple<String, String, Double>>()
        val reopenedProgress = mutableListOf<Triple<String, String, Double>>()
        val restoredProgress = mutableListOf<RestoredProgress>()
        val savedDrafts = mutableListOf<AnnotationDraft>()
        val deletedIds = mutableListOf<String>()
        val placedCalls = mutableListOf<Pair<String, PlacedState>>()
        var acceptedRemote = 0
        var dismissedRemote = 0
        var syncs = 0
        val openedBooks = mutableListOf<String>()
        val closedBooks = mutableListOf<String>()
        var searchResults: List<ReaderSearchResult> = emptyList()
        var searchFailure: Throwable? = null
        var saveGate: CompletableDeferred<Unit>? = null
        var deleteResult = true
        var repinResult = true
        val repinCalls = mutableListOf<List<String?>>()
        private var newId = 0

        fun viewModel(
            initialAnnotationId: String? = null,
            preferencesStore: ReaderPreferencesStore = InMemoryPreferencesStore(),
            passageMarkStore: PassageMarkStore = PassageMarkStore.None,
            initialOpenIntent: LookupIntent = LookupIntent.Continue,
            initialLookupLocator: String? = null,
            initialLookupPercent: Double? = null,
            resumeOfferStore: LookupResumeOfferStore = LookupResumeOfferStore.None,
            heardSentence: (String) -> HeardSentence? = { null },
        ): EpubReaderViewModel =
            EpubReaderViewModel(
                bookId = SampleData.MOBY_ID,
                initialAnnotationId = initialAnnotationId,
                preferencesStore = preferencesStore,
                observeBookDetail = { detail },
                observeAnnotations = { annotations },
                observeTopics = { topics },
                observeProgress = { progress },
                getProgress = { progress.value },
                saveProgress = { bookId, locator, percent ->
                    savedProgress += Triple(bookId, locator, percent)
                },
                acceptRemote = {
                    acceptedRemote += 1
                    true
                },
                dismissRemote = {
                    dismissedRemote += 1
                },
                saveAnnotation = { draft ->
                    saveGate?.await()
                    val id = draft.id ?: "new-${++newId}"
                    savedDrafts += draft
                    annotations.value = upsertAnnotation(draft, id)
                    id
                },
                deleteAnnotationRow = { id ->
                    if (deleteResult) {
                        deletedIds += id
                        annotations.value = annotations.value.filterNot { it.id == id }
                    }
                    deleteResult
                },
                setPlacedState = { id, state ->
                    placedCalls += id to state
                    annotations.value =
                        annotations.value.map { annotation ->
                            if (annotation.id == id) {
                                annotation.copy(
                                    placedState =
                                        when (state) {
                                            PlacedState.Placed -> PlacedState.Placed
                                            PlacedState.NotPlaced -> PlacedState.NotPlaced
                                            PlacedState.Unknown -> PlacedState.Unknown
                                        },
                                )
                            } else {
                                annotation
                            }
                        }
                    true
                },
                searchPublication = {
                    searchFailure?.let { error -> throw error }
                    searchResults
                },
                openBook = { id -> openedBooks += id },
                closeBook = { id -> closedBooks += id },
                scheduleSync = { syncs += 1 },
                initialOpenIntent = initialOpenIntent,
                initialLookupLocator = initialLookupLocator,
                initialLookupPercent = initialLookupPercent,
                reopenProgress = { id, locator, percent ->
                    reopenedProgress += Triple(id, locator, percent)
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
                    savedProgress += Triple(id, locator, percent)
                },
                resumeOfferStore = resumeOfferStore,
                heardSentence = heardSentence,
                passageMarkStore = passageMarkStore,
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
                        listOf(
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
                        annotations.value =
                            annotations.value.map { annotation ->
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

        private fun upsertAnnotation(
            draft: AnnotationDraft,
            id: String,
        ): List<Annotation> {
            val existing = annotations.value.firstOrNull { it.id == id }
            val updated =
                existing?.copy(
                    kind = draft.kind,
                    selectedText = draft.selectedText,
                    content = draft.content,
                    highlightColour = draft.highlightColour,
                    cfiRange = draft.cfiRange,
                    contextBefore = draft.contextBefore,
                    contextAfter = draft.contextAfter,
                    passageTitle = draft.passageTitle,
                    topicIds = draft.topicIds,
                ) ?: Annotation(
                    id = id,
                    bookId = draft.bookId,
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
                    placedState = PlacedState.Unknown,
                    createdAtMillis = SampleData.NOW_MILLIS,
                    updatedAtMillis = SampleData.NOW_MILLIS,
                    deletedAtMillis = null,
                )
            return annotations.value.filterNot { it.id == id } + updated
        }
    }

    private fun selection(
        text: String = "Call me Ishmael.",
        cfi: String = "epubcfi(/6/2!/4/2,/1:0,/1:14)",
    ): ReaderSelection =
        ReaderSelection(
            cfi = cfi,
            text = text,
            before = "Chapter 1. Loomings. ",
            after = " Some years ago",
            rect = PixelBounds(40f, 300f, 320f, 340f),
            chapterHref = "ch1.xhtml",
            chapterTitle = "Loomings",
            passageTitle = "Chapter 1",
        )

    @Test
    fun opensOnTheLastSavedPositionAndOpensTheBookInTheRegistry() {
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeReader()
            fake.progress.value =
                fake.progress.value!!.copy(
                    locator = "epubcfi(/6/10!/4/4,/1:0)",
                    percent = 31.0,
                )
            val viewModel = fake.viewModel()
            runCurrent()
            val state = viewModel.state.value
            assertFalse(state.loading)
            assertFalse(state.error)
            assertEquals("Moby-Dick", state.bookTitle)
            assertEquals(SampleData.mobyDetail.localFile?.localPath, state.localPath)
            val start = state.startPosition as EpubStartPosition.Ready
            assertEquals("epubcfi(/6/10!/4/4,/1:0)", start.locator)
            assertEquals(31.0, start.percent, 0.0001)
            assertNull(start.annotationId)
            assertEquals(listOf(SampleData.MOBY_ID), fake.openedBooks)
        }
    }

    @Test
    fun aPlaceFromTheAudiobookOpensAtTheHeardSentenceAndSavesIt() {
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeReader()
            fake.progress.value = fake.progress.value!!.copy(locator = "epubcfi(/6/8)", percent = 50.0)
            val heard = HeardSentence(SampleData.MOBY_ID, "epubcfi(/6/8)", 4210, "The heard words.")
            val viewModel = fake.viewModel(heardSentence = { locator -> heard.takeIf { it.locator == locator } })
            runCurrent()
            assertEquals(heard, (viewModel.state.value.startPosition as EpubStartPosition.Ready).heard)

            viewModel.onLocationChanged("epubcfi(/6/8!/4/20,/1:0)", 50.0, "ch4.xhtml", fromReadAloud = true)
            runCurrent()
            assertEquals("epubcfi(/6/8!/4/20,/1:0)", fake.savedProgress.single().second)
        }
    }

    @Test
    fun openingFromANoteStartsAtThatNotesCfiAndText() {
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeReader()
            val viewModel = fake.viewModel(initialAnnotationId = SampleData.ANNOTATION_ISHMAEL)
            runCurrent()
            val start = viewModel.state.value.startPosition as EpubStartPosition.Ready
            assertEquals(SampleData.ANNOTATION_ISHMAEL, start.annotationId)
            assertEquals("epubcfi(/6/2!/4/2,/1:0,/1:14)", start.locator)
            assertEquals("Call me Ishmael.", start.quote)
            assertEquals("Chapter 1. Loomings. ", start.contextBefore)
            assertEquals(" Some years ago", start.contextAfter)
        }
    }

    @Test
    fun remoteAheadPositionShowsBannerAndJumpAcceptsIt() {
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeReader()
            val remote =
                RemotePosition(
                    locator = "epubcfi(/6/8!/4/2,/1:0)",
                    percent = 42.0,
                    readingStatus = ReadingStatus.Reading,
                    updatedAtMillis = SampleData.NOW_MILLIS + 5_000,
                )
            fake.progress.value = fake.progress.value!!.copy(remotePosition = remote)
            val viewModel = fake.viewModel()
            runCurrent()
            assertEquals(42.0, viewModel.state.value.remotePercent ?: 0.0, 0.0001)
            assertEquals(remote.locator, viewModel.state.value.remoteLocator)

            viewModel.jumpToRemoteOffer()
            runCurrent()
            assertEquals(1, fake.acceptedRemote)
            assertEquals(1, fake.syncs)
            assertNull(viewModel.state.value.remotePercent)
            val navigation = viewModel.state.value.navigation
            assertNotNull(navigation)
            assertEquals(remote.locator, navigation?.locatorString)
            assertEquals(42.0, navigation?.percent ?: 0.0, 0.0001)
            viewModel.navigationHandled(navigation!!.id)
            assertNull(viewModel.state.value.navigation)
        }
    }

    @Test
    fun dismissingTheRemoteOfferHidesItWithoutMoving() {
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeReader()
            fake.progress.value =
                fake.progress.value!!.copy(
                    remotePosition =
                        RemotePosition(
                            locator = "epubcfi(/6/8!/4/2,/1:0)",
                            percent = 42.0,
                            readingStatus = ReadingStatus.Reading,
                            updatedAtMillis = SampleData.NOW_MILLIS + 1_000,
                        ),
                )
            val viewModel = fake.viewModel()
            runCurrent()
            viewModel.dismissRemoteOffer()
            runCurrent()
            assertEquals(1, fake.dismissedRemote)
            assertNull(viewModel.state.value.remotePercent)
            assertNull(viewModel.state.value.remoteLocator)
            assertEquals(0, fake.acceptedRemote)
        }
    }

    @Test
    fun savingPositionWritesImmediatelyThenSkipsDuplicatesAndFlushesOnStop() {
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeReader()
            val viewModel = fake.viewModel()
            runCurrent()
            val cfi = "epubcfi(/6/2!/4/4,/1:2)"
            viewModel.onLocationChanged(cfi, 12.5, "ch1.xhtml")
            runCurrent()
            assertEquals(1, fake.savedProgress.size)
            assertEquals(Triple(SampleData.MOBY_ID, cfi, 12.5), fake.savedProgress.last())
            assertEquals(1, fake.syncs)
            assertEquals("ch1.xhtml", viewModel.state.value.currentHref)
            assertEquals(12.5, viewModel.state.value.percent, 0.001)

            viewModel.onLocationChanged(cfi, 12.5, "ch1.xhtml")
            runCurrent()
            assertEquals(1, fake.savedProgress.size)

            viewModel.onLocationChanged("epubcfi(/6/2!/4/4,/1:9)", 13.0, "ch1.xhtml")
            runCurrent()
            assertEquals(2, fake.savedProgress.size)
            assertEquals(2, fake.syncs)

            viewModel.flushPosition()
            runCurrent()
            assertEquals("a clean saved position is not written again", 2, fake.savedProgress.size)
            assertEquals("epubcfi(/6/2!/4/4,/1:9)", fake.savedProgress.last().second)

            viewModel.onLocationChanged(null, 20.0, "ch2.xhtml")
            runCurrent()
            assertEquals(20.0, viewModel.state.value.percent, 0.001)
            assertEquals("ch2.xhtml", viewModel.state.value.currentHref)
        }
    }

    @Test
    fun highlightIsPersistedBeforeTheSelectionUiCloses() {
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeReader()
            val gate = CompletableDeferred<Unit>()
            fake.saveGate = gate
            val viewModel = fake.viewModel()
            runCurrent()
            val captured = selection()
            viewModel.onSelectionCaptured(captured)
            viewModel.selectPen(HighlightPen.Rose)
            viewModel.saveHighlight()
            runCurrent()

            assertTrue(fake.savedDrafts.isEmpty())
            assertEquals(captured, viewModel.state.value.selection)
            assertTrue(viewModel.state.value.savingSelection)

            gate.complete(Unit)
            fake.saveGate = null
            runCurrent()
            assertNull(viewModel.state.value.selection)
            assertFalse(viewModel.state.value.savingSelection)
            assertEquals(1, fake.savedDrafts.size)
            val draft = fake.savedDrafts.single()
            assertEquals(SampleData.MOBY_ID, draft.bookId)
            assertEquals(AnnotationKind.Note, draft.kind)
            assertEquals("Call me Ishmael.", draft.selectedText)
            assertEquals("", draft.content)
            assertEquals("rose", draft.highlightColour)
            assertEquals(captured.cfi, draft.cfiRange)
            assertEquals("epub_cfi", draft.sourceAnchorKind)
            assertEquals(captured.before, draft.contextBefore)
            assertEquals(captured.after, draft.contextAfter)
            assertEquals("Chapter 1", draft.passageTitle)
            assertEquals(1, fake.syncs)
        }
    }

    @Test
    fun theNoteAndItsWordsSurviveThePageLosingItsSelection() {
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeReader()
            val viewModel = fake.viewModel()
            runCurrent()
            val words = selection()
            viewModel.onSelectionCaptured(words)
            viewModel.beginNoteFromSelection()
            viewModel.updateNoteDraft("Half a thought")
            viewModel.onSelectionMoving()
            viewModel.onSelectionLost()
            assertEquals(
                "Half a thought",
                viewModel.state.value.noteDraft
                    ?.content,
            )

            viewModel.cancelNoteDraft()
            assertNull(viewModel.state.value.noteDraft)
            assertEquals(words, viewModel.state.value.selection)
            viewModel.beginNoteFromSelection()
            assertEquals(
                "Half a thought",
                viewModel.state.value.noteDraft
                    ?.content,
            )
            viewModel.saveNoteDraft()
            runCurrent()
            assertEquals("Half a thought", fake.savedDrafts.single().content)
            assertNull(viewModel.state.value.selection)
        }
    }

    @Test
    fun movingTheHandlesKeepsThePopupAndSavesTheLongerSelection() {
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeReader()
            val viewModel = fake.viewModel()
            runCurrent()
            viewModel.onSelectionCaptured(selection())
            viewModel.onSelectionMoving()
            assertTrue(viewModel.state.value.selectionMoving)
            val longer = selection().copy(text = "Call me Ishmael. Some years ago")
            viewModel.onSelectionCaptured(longer)
            assertFalse(viewModel.state.value.selectionMoving)
            viewModel.saveHighlight(HighlightPen.Rose)
            runCurrent()
            assertEquals(longer.text, fake.savedDrafts.single().selectedText)

            viewModel.onSelectionCaptured(selection())
            viewModel.onSelectionLost()
            assertNull(viewModel.state.value.selection)
        }
    }

    @Test
    fun savingAPassageUsesThePassageKindAndTheChosenPen() {
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeReader()
            val viewModel = fake.viewModel()
            runCurrent()
            viewModel.onSelectionCaptured(selection())
            viewModel.savePassage(HighlightPen.Sky)
            runCurrent()
            val draft = fake.savedDrafts.single()
            assertEquals(AnnotationKind.Passage, draft.kind)
            assertEquals("sky", draft.highlightColour)
            assertEquals("Call me Ishmael.", draft.selectedText)
            assertEquals(1, fake.syncs)
            assertNull(viewModel.state.value.selection)
        }
    }

    @Test
    fun noteDraftSuggestsTopicsInsertsThemAndLinksThemOnSave() {
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeReader()
            val viewModel = fake.viewModel()
            runCurrent()
            viewModel.onSelectionCaptured(selection())
            viewModel.selectPen(HighlightPen.Amber)
            viewModel.beginNoteFromSelection()
            viewModel.updateNoteDraft("A thought about [[att")
            val draft = viewModel.state.value.noteDraft
            assertNotNull(draft)
            assertEquals(listOf("Attention"), draft!!.suggestions.map { it.name })
            viewModel.applyNoteTopicSuggestion(draft.suggestions.first())
            assertEquals(
                "A thought about [[Attention]] ",
                viewModel.state.value.noteDraft
                    ?.content,
            )
            viewModel.updateNoteDraft("A thought about [[Attention]] and grace")
            viewModel.saveNoteDraft()
            runCurrent()
            assertNull(viewModel.state.value.noteDraft)
            assertNull(viewModel.state.value.selection)
            val saved = fake.savedDrafts.single()
            assertEquals(AnnotationKind.Note, saved.kind)
            assertEquals("A thought about [[Attention]] and grace", saved.content)
            assertEquals("amber", saved.highlightColour)
            assertEquals(listOf(SampleData.TOPIC_ATTENTION), saved.topicIds)
            assertEquals(1, fake.syncs)
            assertEquals(
                listOf("Attention", "Freedom", "Memory", "Moral luck"),
                EpubReaderViewModel
                    .topicSuggestions("[[", fake.topics.value)
                    .map { it.name }
                    .sorted(),
            )
            assertTrue(EpubReaderViewModel.topicSuggestions("plain text", fake.topics.value).isEmpty())
        }
    }

    @Test
    fun editingRecolouringAndDeletingAnExistingHighlightQueueSync() {
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeReader()
            val viewModel = fake.viewModel()
            runCurrent()
            val id = SampleData.ANNOTATION_ISHMAEL
            viewModel.openAnnotationEditor(id)
            val editor = viewModel.state.value.annotationEditor
            assertNotNull(editor)
            assertEquals("The start.", editor?.content)
            assertEquals(HighlightPen.Rose, editor?.pen)
            viewModel.updateAnnotationEditorContent("Now about [[Mem")
            assertEquals(
                listOf("Memory"),
                viewModel.state.value.annotationEditor
                    ?.suggestions
                    ?.map { it.name },
            )
            viewModel.applyAnnotationEditorTopicSuggestion(
                viewModel.state.value.annotationEditor!!
                    .suggestions
                    .first(),
            )
            assertEquals(
                "Now about [[Memory]] ",
                viewModel.state.value.annotationEditor
                    ?.content,
            )
            viewModel.updateAnnotationEditorContent("Now about [[Memory]]")
            viewModel.updateAnnotationEditorColour(HighlightPen.Sky)
            viewModel.saveAnnotationEditor()
            runCurrent()
            assertNull(viewModel.state.value.annotationEditor)
            val edited = fake.savedDrafts.last()
            assertEquals(id, edited.id)
            assertEquals("Now about [[Memory]]", edited.content)
            assertEquals("sky", edited.highlightColour)
            assertEquals(listOf(SampleData.TOPIC_MEMORY), edited.topicIds)
            assertEquals(1, fake.syncs)

            viewModel.recolorAnnotation(id, HighlightPen.Amber)
            runCurrent()
            val recoloured = fake.savedDrafts.last()
            assertEquals(id, recoloured.id)
            assertEquals("amber", recoloured.highlightColour)
            assertEquals(2, fake.syncs)

            viewModel.openAnnotationEditor(id)
            viewModel.deleteAnnotationEditor()
            runCurrent()
            assertEquals(listOf(id), fake.deletedIds)
            assertNull(viewModel.state.value.annotationEditor)
            assertFalse(
                viewModel.state.value.placements
                    .containsKey(id),
            )
            assertEquals(3, fake.syncs)
        }
    }

    @Test
    fun repinMovesAStalePassageWithANewSelectionKeepingTextAndTopics() {
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeReader()
            val stale =
                SampleData.annotations
                    .first()
                    .copy(
                        id = "stale-1",
                        kind = AnnotationKind.Passage,
                        selectedText = "Old words",
                        content = "Keep this note",
                        topicIds = listOf(SampleData.TOPIC_ATTENTION),
                        placedState = PlacedState.NotPlaced,
                        cfiRange = null,
                    )
            fake.annotations.value = listOf(stale)
            val viewModel = fake.viewModel()
            runCurrent()

            viewModel.beginRepin("stale-1")
            val repin = viewModel.state.value.repin
            assertEquals("stale-1", repin?.annotationId)
            assertEquals(true, repin?.isPassage)
            assertFalse(repin?.failed ?: true)

            viewModel.onSelectionCaptured(
                selection(
                    text = "New words",
                    cfi = "epubcfi(/6/2!/4/2,/2:0,/2:10)",
                ),
            )
            viewModel.saveRepinFromSelection()
            runCurrent()
            assertEquals(
                listOf(
                    "stale-1",
                    "epub_cfi",
                    "epubcfi(/6/2!/4/2/2:0)",
                    "epubcfi(/6/2!/4/2,/2:0,/2:10)",
                    "epubcfi(/6/2!/4/2/2:10)",
                    "New words",
                    "Chapter 1. Loomings. ",
                    " Some years ago",
                    "Chapter 1",
                ),
                fake.repinCalls.single(),
            )
            assertNull(viewModel.state.value.repin)
            assertNull(viewModel.state.value.selection)
            assertEquals(PlacementState.Placed, viewModel.state.value.placements["stale-1"])
            assertEquals(1, fake.syncs)
            val updated = fake.annotations.value.single()
            assertEquals("Keep this note", updated.content)
            assertEquals(listOf(SampleData.TOPIC_ATTENTION), updated.topicIds)
            assertEquals(PlacedState.Placed, updated.placedState)
        }
    }

    @Test
    fun repinFailuresStayInThePillAndCancelClearsIt() {
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeReader()
            fake.repinResult = false
            val stale =
                SampleData.annotations
                    .first()
                    .copy(
                        id = "stale-1",
                        kind = AnnotationKind.Note,
                        selectedText = "Old words",
                        content = "Keep this note",
                        placedState = PlacedState.NotPlaced,
                        cfiRange = null,
                    )
            fake.annotations.value = listOf(stale)
            val viewModel = fake.viewModel()
            runCurrent()
            viewModel.beginRepin("stale-1")
            assertEquals(
                false,
                viewModel.state.value.repin
                    ?.isPassage,
            )
            viewModel.onSelectionCaptured(selection())
            viewModel.saveRepinFromSelection()
            runCurrent()
            val failed = viewModel.state.value.repin
            assertNotNull(failed)
            assertFalse(failed!!.saving)
            assertTrue(failed.failed)
            assertNotNull(viewModel.state.value.selection)
            assertEquals(0, fake.syncs)

            viewModel.cancelRepin()
            assertNull(viewModel.state.value.repin)
            assertNull(viewModel.state.value.selection)
        }
    }

    @Test
    fun markingTwoSelectionsSavesOnePassageWithStartAndEnd() {
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeReader()
            val store = FakePassageMarkStore()
            val viewModel = fake.viewModel(passageMarkStore = store)
            runCurrent()

            viewModel.onSelectionCaptured(selection())
            viewModel.markPassageFromSelection()
            runCurrent()
            val first = viewModel.state.value.passageMark
            assertNotNull(first)
            assertEquals("epub", first?.format)
            assertEquals("epubcfi(/6/2!/4/2/1:0)", first?.start)
            assertEquals("epubcfi(/6/2!/4/2/1:14)", first?.end)
            assertEquals("Call me Ishmael.", first?.excerpt)
            assertNull(viewModel.state.value.selection)
            assertNull(viewModel.state.value.passageDraft)
            assertEquals(first, store.marks[SampleData.MOBY_ID])

            viewModel.onSelectionCaptured(
                selection(
                    text = "Some years ago",
                    cfi = "epubcfi(/6/2!/4/2,/2:0,/2:20)",
                ),
            )
            viewModel.markPassageFromSelection()
            runCurrent()
            val draft = viewModel.state.value.passageDraft
            assertNotNull(draft)
            assertEquals("epub", draft?.format)
            assertEquals("epub_cfi", draft?.anchorKind)
            assertEquals("epubcfi(/6/2!/4/2/1:0)", draft?.start)
            assertEquals("epubcfi(/6/2!/4/2/2:20)", draft?.end)
            assertEquals("Loomings", draft?.title)
            assertTrue(draft?.selectedText?.contains("Call me Ishmael.") == true)
            assertTrue(draft?.selectedText?.contains("Some years ago") == true)
            // The pill stays open while its save sheet is shown.
            assertEquals(first, viewModel.state.value.passageMark)

            viewModel.updatePassageTitle("A remembered passage")
            viewModel.updatePassageNote("Why [[Memory]]")
            viewModel.togglePassageTopic(SampleData.TOPIC_ATTENTION)
            viewModel.togglePassageTopic(SampleData.TOPIC_MORAL_LUCK)
            viewModel.togglePassageTopic(SampleData.TOPIC_MORAL_LUCK)
            viewModel.savePassageDraft()
            runCurrent()
            val saved = fake.savedDrafts.single()
            assertEquals(AnnotationKind.Passage, saved.kind)
            assertEquals("A remembered passage", saved.passageTitle)
            assertEquals("Why [[Memory]]", saved.content)
            assertEquals("epubcfi(/6/2!/4/2/1:0)", saved.sourceAnchorValue)
            assertEquals("epubcfi(/6/2!/4/2/2:20)", saved.passageEnd)
            assertEquals("epubcfi(/6/2!/4/2,/1:0,/2:20)", saved.cfiRange)
            assertEquals("epub_cfi", saved.sourceAnchorKind)
            assertEquals("sage", saved.highlightColour)
            assertEquals(
                setOf(SampleData.TOPIC_ATTENTION, SampleData.TOPIC_MEMORY),
                saved.topicIds.toSet(),
            )
            assertNull(viewModel.state.value.passageDraft)
            assertNull(viewModel.state.value.passageMark)
            assertNull(store.marks[SampleData.MOBY_ID])
            assertEquals(1, fake.syncs)
        }
    }

    @Test
    fun openPassageMarkSurvivesReopeningAndJumpsBackToItsStart() {
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeReader()
            val store = FakePassageMarkStore()
            val first = fake.viewModel(passageMarkStore = store)
            runCurrent()
            first.onSelectionCaptured(selection())
            first.markPassageFromSelection()
            runCurrent()

            val reopened = FakeReader().viewModel(passageMarkStore = store)
            runCurrent()
            val mark = reopened.state.value.passageMark
            assertNotNull(mark)
            assertEquals(PassageMark.FORMAT_EPUB, mark?.format)
            assertEquals("epubcfi(/6/2!/4/2/1:0)", mark?.start)
            assertEquals("epubcfi(/6/2!/4/2/1:14)", mark?.end)

            reopened.goToPassageMark()
            val navigation = reopened.state.value.navigation
            assertNotNull(navigation)
            assertEquals("epubcfi(/6/2!/4/2/1:0)", navigation?.locatorString)
            assertEquals("Call me Ishmael.", navigation?.quoteText)

            reopened.cancelPassageMark()
            assertNull(reopened.state.value.passageMark)
            assertNull(store.marks[SampleData.MOBY_ID])
        }
    }

    @Test
    fun failedOrUntitledPassageSaveKeepsTheDraftAndMark() {
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeReader()
            val store = FakePassageMarkStore()
            val viewModel = fake.viewModel(passageMarkStore = store)
            runCurrent()
            viewModel.onSelectionCaptured(selection())
            viewModel.markPassageFromSelection()
            viewModel.onSelectionCaptured(
                selection(text = "Some years ago", cfi = "epubcfi(/6/2!/4/2,/2:0,/2:20)"),
            )
            viewModel.markPassageFromSelection()
            runCurrent()

            viewModel.updatePassageTitle("  ")
            viewModel.savePassageDraft()
            runCurrent()
            assertTrue(fake.savedDrafts.isEmpty())
            assertNotNull(viewModel.state.value.passageDraft)

            fake.saveGate = CompletableDeferred<Unit>().apply { completeExceptionally(RuntimeException("disk full")) }
            viewModel.updatePassageTitle("A title")
            viewModel.savePassageDraft()
            runCurrent()
            val draft = viewModel.state.value.passageDraft
            assertNotNull(draft)
            assertFalse(draft!!.saving)
            assertTrue(draft.failed)
            assertEquals("A title", draft.title)
            assertNotNull(viewModel.state.value.passageMark)
            assertNotNull(store.marks[SampleData.MOBY_ID])
            viewModel.dismissPassageDraft()
            assertNull(viewModel.state.value.passageDraft)
            assertNotNull(viewModel.state.value.passageMark)
        }
    }

    @Test
    fun unplaceableHighlightsStayInTheListAreMarkedAndDoNotJump() {
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeReader()
            val first = SampleData.annotations.first { it.id == SampleData.ANNOTATION_ISHMAEL }
            val second =
                first.copy(
                    id = "unplaced-note",
                    selectedText = "We should die of that roar.",
                    content = "Marked but missing.",
                    cfiRange = "epubcfi(/6/22!/4/2,/1:0,/1:20)",
                    placedState = PlacedState.Unknown,
                )
            fake.annotations.value = listOf(first, second)
            val viewModel = fake.viewModel()
            runCurrent()
            viewModel.applyPlacementResults(
                placedIds = setOf(first.id),
                unplacedIds = setOf(second.id),
            )
            runCurrent()
            val state = viewModel.state.value
            assertEquals(listOf(first.id, second.id), state.annotations.map { it.id })
            assertEquals(PlacementState.Placed, state.placements[first.id])
            assertEquals(PlacementState.Unplaced, state.placements[second.id])
            assertTrue(fake.placedCalls.contains(second.id to PlacedState.NotPlaced))

            viewModel.jumpToAnnotation(second.id)
            assertNull(viewModel.state.value.navigation)
            assertEquals(
                second.id,
                viewModel.state.value.annotationEditor
                    ?.id,
            )
            viewModel.dismissAnnotationEditor()

            viewModel.jumpToAnnotation(first.id)
            val navigation = viewModel.state.value.navigation
            assertNotNull(navigation)
            assertEquals(first.cfiRange, navigation?.locatorString)
            assertEquals(first.selectedText, navigation?.quoteText)
        }
    }

    @Test
    fun tocAndSearchHoldStateAndRequestNavigation() {
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeReader()
            val locator =
                Locator(
                    href = Url("ch1.xhtml")!!,
                    mediaType = MediaType.XHTML,
                    title = "Loomings",
                )
            val viewModel = fake.viewModel()
            runCurrent()
            val entries =
                listOf(
                    EpubTocEntry("t1", "Loomings", "ch1.xhtml", 0, locator),
                    EpubTocEntry("t2", "The Carpet-Bag", "ch2.xhtml", 0, null),
                )
            viewModel.setTableOfContents(entries)
            assertEquals(entries, viewModel.state.value.toc)
            viewModel.openSheet(ReaderSheet.Toc)
            assertEquals(ReaderSheet.Toc, viewModel.state.value.sheet)
            viewModel.openTocEntry(entries[0])
            assertEquals(ReaderSheet.None, viewModel.state.value.sheet)
            assertEquals(
                "ch1.xhtml",
                viewModel.state.value.navigation
                    ?.href,
            )
            assertEquals(
                locator,
                viewModel.state.value.navigation
                    ?.locator,
            )
            viewModel.navigationHandled(
                viewModel.state.value.navigation!!
                    .id,
            )
            viewModel.openTocEntry(entries[1])
            assertEquals(
                "ch2.xhtml",
                viewModel.state.value.navigation
                    ?.href,
            )
            viewModel.navigationHandled(
                viewModel.state.value.navigation!!
                    .id,
            )

            fake.searchResults =
                listOf(
                    ReaderSearchResult("Loomings", "…the whale…", locator),
                )
            viewModel.openSheet(ReaderSheet.Search)
            viewModel.updateSearchQuery("whale")
            viewModel.submitSearch()
            assertTrue(viewModel.state.value.search.searching)
            runCurrent()
            val search = viewModel.state.value.search
            assertFalse(search.searching)
            assertTrue(search.searched)
            assertEquals(1, search.results.size)
            viewModel.openSearchResult(search.results.single())
            assertEquals(ReaderSheet.None, viewModel.state.value.sheet)
            assertEquals(
                locator,
                viewModel.state.value.navigation
                    ?.locator,
            )

            fake.searchFailure = IllegalStateException("search failed")
            viewModel.navigationHandled(
                viewModel.state.value.navigation!!
                    .id,
            )
            viewModel.updateSearchQuery("broken")
            viewModel.submitSearch()
            runCurrent()
            assertTrue(viewModel.state.value.search.failed)
            assertFalse(viewModel.state.value.search.searching)

            viewModel.updateSearchQuery("")
            viewModel.submitSearch()
            runCurrent()
            assertFalse(viewModel.state.value.search.searched)
        }
    }

    @Test
    fun preferencesLiveUpdatesPersistAndStepWithinRange() {
        runTest(mainDispatcherRule.dispatcher) {
            val store = InMemoryPreferencesStore()
            val fake = FakeReader()
            val viewModel = fake.viewModel(preferencesStore = store)
            runCurrent()
            viewModel.setTheme(ReaderTheme.Dark)
            viewModel.setPageMode(ReaderPageMode.Scrolling)
            viewModel.setTypeface(ReaderTypeface.Sans)
            viewModel.stepFontSize(2)
            viewModel.stepLineHeight(-1)
            viewModel.stepMargins(1)
            viewModel.setVolumeKeysTurnPages(true)
            val expected =
                ReaderPreferences(
                    pageMode = ReaderPageMode.Scrolling,
                    theme = ReaderTheme.Dark,
                    typeface = ReaderTypeface.Sans,
                    fontSize = 1.2,
                    lineHeight = 1.4,
                    margins = 1.25,
                    volumeKeysTurnPages = true,
                )
            assertEquals(expected, viewModel.state.value.preferences)
            assertEquals(expected, store.current)
            assertTrue(store.saves >= 7)
        }
    }

    @Test
    fun surfacesAudiobookSiblingEditionForListenAndStaysNullWithoutOne() {
        runTest(mainDispatcherRule.dispatcher) {
            val plain = FakeReader()
            val plainVm = plain.viewModel()
            runCurrent()
            assertNull(plainVm.state.value.audioEditionId)

            val withAudio = FakeReader()
            withAudio.detail.value =
                SampleData.mobyDetail.copy(
                    editions = listOf(SampleData.summaries.first { it.id == SampleData.MIDDLEMARCH_AUDIO_ID }),
                )
            val vm = withAudio.viewModel()
            runCurrent()
            assertEquals(SampleData.MIDDLEMARCH_AUDIO_ID, vm.state.value.audioEditionId)
        }
    }

    @Test
    fun footnoteImageAndMissingFileStatesAreExposedCleanly() {
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeReader()
            val viewModel = fake.viewModel()
            runCurrent()
            viewModel.showFootnote("A note from the end of the chapter.")
            assertEquals("A note from the end of the chapter.", viewModel.state.value.footnoteText)
            viewModel.dismissFootnote()
            assertNull(viewModel.state.value.footnoteText)

            viewModel.showImage(ReaderImageInspect(title = "Map", caption = "The Pequod"))
            assertEquals(
                "Map",
                viewModel.state.value.imageInspect
                    ?.title,
            )
            viewModel.updateImageBytes(byteArrayOf(1, 2, 3))
            assertEquals(
                3,
                viewModel.state.value.imageInspect
                    ?.imageBytes
                    ?.size,
            )
            viewModel.dismissImage()
            assertNull(viewModel.state.value.imageInspect)

            val missing = FakeReader()
            missing.detail.value = SampleData.mobyDetail.copy(localFile = null)
            val missingVm = missing.viewModel()
            runCurrent()
            assertTrue(missingVm.state.value.error)
            assertFalse(missingVm.state.value.loading)
            missingVm.onOpenFailed()
            assertTrue(missingVm.state.value.error)
        }
    }

    @Test
    fun lookupFromANoteGatesAllProgressWritesAndGoBackWritesNothing() {
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeReader()
            val viewModel = fake.viewModel(initialAnnotationId = SampleData.ANNOTATION_ISHMAEL)
            runCurrent()
            val started = viewModel.state.value.lookup
            assertTrue(started.isActive)
            assertEquals(LookupEntryStatus.Started, started.active?.status)

            viewModel.onLocationChanged("epubcfi(/6/8!/4/2,/1:0)", 42.0, "ch2.xhtml")
            viewModel.flushPosition()
            runCurrent()
            assertTrue("lookup must not save progress", fake.savedProgress.isEmpty())

            viewModel.goBackLookup()
            runCurrent()
            val navigation = viewModel.state.value.navigation
            assertNotNull(navigation)
            assertEquals("epubcfi(/6/2!/4/2,/1:0)", navigation?.locatorString)
            assertFalse(viewModel.state.value.lookup.isActive)
            assertTrue("Go back writes zero progress", fake.savedProgress.isEmpty())
        }
    }

    @Test
    fun tocSearchInternalLinkAndHighlightJumpsEnterLookupAndReadFromHereUndoRestoresPlace() {
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeReader()
            val viewModel = fake.viewModel()
            runCurrent()
            viewModel.onLocationChanged("epubcfi(/6/4!/4/2,/1:0)", 12.0, "ch1.xhtml")
            runCurrent()
            assertEquals(1, fake.savedProgress.size)

            viewModel.openTocEntry(EpubTocEntry("t2", "Chapter 2", "ch2.xhtml", 0, null))
            assertTrue(viewModel.state.value.lookup.isActive)
            viewModel.onLocationChanged("epubcfi(/6/6!/4/2,/1:0)", 25.0, "ch2.xhtml")
            val tocNavigation = viewModel.state.value.navigation!!
            viewModel.navigationHandled(tocNavigation.id)
            viewModel.openSearchResult(
                ReaderSearchResult(
                    title = "Chapter 3",
                    snippet = "found",
                    locator =
                        Locator(
                            href = Url("ch3.xhtml")!!,
                            mediaType = MediaType.XHTML,
                            title = "Chapter 3",
                        ),
                ),
            )
            viewModel.onInternalLinkFollowed()
            viewModel.onLocationChanged("epubcfi(/6/8!/4/2,/1:0)", 35.0, "ch3.xhtml")
            runCurrent()
            assertEquals("lookup jumps keep the saved place untouched", 1, fake.savedProgress.size)

            viewModel.readFromHereLookup()
            runCurrent()
            assertEquals(
                Triple(SampleData.MOBY_ID, "epubcfi(/6/8!/4/2,/1:0)", 35.0),
                fake.savedProgress.last(),
            )
            assertFalse(viewModel.state.value.lookup.isActive)
            assertEquals(
                "epubcfi(/6/4!/4/2,/1:0)",
                viewModel.state.value.lookup.moveUndo
                    ?.previousPlace
                    ?.locator,
            )

            viewModel.undoLookupMove()
            runCurrent()
            assertEquals(
                "epubcfi(/6/4!/4/2,/1:0)",
                fake.savedProgress.last().second,
            )
            assertNull(viewModel.state.value.lookup.moveUndo)
        }
    }

    @Test
    fun finishedEditionShowsFinishedLookupAndReadAgainRequiresConfirmationThenReopens() {
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeReader()
            val detail = fake.detail.value!!
            fake.detail.value =
                detail.copy(
                    book = detail.book.copy(readingStatus = ReadingStatus.Finished),
                )
            val storedProgress = fake.progress.value!!
            fake.progress.value =
                storedProgress.copy(
                    locator = "epubcfi(/6/2!/4/2,/1:0)",
                    percent = 100.0,
                    readingStatus = ReadingStatus.Finished,
                )
            val viewModel = fake.viewModel()
            runCurrent()
            assertEquals(
                LookupEntryStatus.Finished,
                viewModel.state.value.lookup.active
                    ?.status,
            )

            viewModel.confirmReadAgainLookup()
            runCurrent()
            assertTrue("Read again needs confirmation", fake.reopenedProgress.isEmpty())
            assertTrue(fake.savedProgress.isEmpty())

            viewModel.requestReadAgainLookup()
            assertTrue(viewModel.state.value.lookup.readAgainConfirmPending)
            viewModel.cancelReadAgainLookup()
            assertFalse(viewModel.state.value.lookup.readAgainConfirmPending)

            viewModel.requestReadAgainLookup()
            viewModel.confirmReadAgainLookup()
            runCurrent()
            assertEquals(1, fake.reopenedProgress.size)
            assertEquals(SampleData.MOBY_ID, fake.reopenedProgress.single().first)
            assertFalse(viewModel.state.value.lookup.isActive)
            assertEquals(1, fake.syncs)
        }
    }

    @Test
    fun sustainedLookupTurnsEmphasizeReadFromHereAndRecordAOnceOnlyResumeOffer() {
        runTest(mainDispatcherRule.dispatcher) {
            val store = FakeResumeOfferStore()
            val fake = FakeReader()
            val viewModel = fake.viewModel(resumeOfferStore = store)
            runCurrent()
            viewModel.onInternalLinkFollowed()
            assertTrue(viewModel.state.value.lookup.isActive)
            viewModel.onLocationChanged("epubcfi(/6/4!/4/2,/1:0)", 20.0, "ch1.xhtml")
            for (index in 1..5) {
                viewModel.onLocationChanged(
                    "epubcfi(/6/${4 + index * 2}!/4/2,/1:0)",
                    30.0 + index * 5,
                    "ch$index.xhtml",
                )
            }
            assertTrue(viewModel.state.value.lookup.emphasizesReadFromHere)
            viewModel.goBackLookup()
            runCurrent()
            assertTrue(store.hasOffer(SampleData.MOBY_ID))

            val next = fake.viewModel(resumeOfferStore = store)
            runCurrent()
            assertTrue(next.state.value.lookup.resumeOfferVisible)
            next.dismissResumeOffer()
            assertFalse(next.state.value.lookup.resumeOfferVisible)
            assertFalse(store.hasOffer(SampleData.MOBY_ID))

            val later = fake.viewModel(resumeOfferStore = store)
            runCurrent()
            assertFalse(later.state.value.lookup.resumeOfferVisible)
        }
    }

    @Test
    fun readAlongDetachedEntersEbookLookupAndReturnToAudioEndsIt() {
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeReader()
            val viewModel = fake.viewModel()
            runCurrent()
            viewModel.onReadAlongDetached()
            assertTrue(viewModel.state.value.lookup.isActive)
            assertTrue(
                viewModel.state.value.lookup.active
                    ?.fromReadAlongDetached == true,
            )
            viewModel.onLocationChanged("epubcfi(/6/8!/4/2,/1:0)", 40.0, "ch2.xhtml")
            runCurrent()
            assertTrue(fake.savedProgress.isEmpty())

            viewModel.onReadAlongReturnedToAudio()
            assertFalse(viewModel.state.value.lookup.isActive)
        }
    }

    @Test
    fun flushPositionWritesNothingAfterLookupGoBackOrAutoReturn() {
        runTest(mainDispatcherRule.dispatcher) {
            val fromNote = FakeReader()
            val goBackVm = fromNote.viewModel(initialAnnotationId = SampleData.ANNOTATION_ISHMAEL)
            runCurrent()
            goBackVm.onLocationChanged("epubcfi(/6/8!/4/2,/1:0)", 25.0, "ch2.xhtml")
            goBackVm.goBackLookup()
            goBackVm.flushPosition()
            runCurrent()
            assertTrue("Go back then flush writes zero progress", fromNote.savedProgress.isEmpty())

            val autoReturn = FakeReader()
            val autoVm = autoReturn.viewModel(initialAnnotationId = SampleData.ANNOTATION_ISHMAEL)
            runCurrent()
            autoVm.onLocationChanged("epubcfi(/6/8!/4/2,/1:0)", 25.0, "ch2.xhtml")
            autoVm.onLocationChanged("epubcfi(/6/2!/4/2,/1:0)", 8.0, "ch1.xhtml")
            assertFalse(autoVm.state.value.lookup.isActive)
            autoVm.flushPosition()
            runCurrent()
            assertTrue("auto-return then flush writes zero progress", autoReturn.savedProgress.isEmpty())
        }
    }

    @Test
    fun lookupUndoRestoresPriorReadingStatusFinishedDateAndReopenFlag() {
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeReader()
            val detail = fake.detail.value!!
            fake.detail.value = detail.copy(book = detail.book.copy(finishedAtMillis = 123_456L))
            fake.progress.value =
                fake.progress.value!!.copy(
                    locator = "epubcfi(/6/4!/4/2,/1:0)",
                    percent = 12.0,
                    readingStatus = ReadingStatus.Reading,
                    reopenPending = true,
                )
            val viewModel = fake.viewModel()
            runCurrent()
            viewModel.onInternalLinkFollowed()
            viewModel.onLocationChanged("epubcfi(/6/8!/4/2,/1:0)", 35.0, "ch2.xhtml")
            viewModel.readFromHereLookup()
            runCurrent()
            viewModel.undoLookupMove()
            runCurrent()
            val restored = fake.restoredProgress.single()
            assertEquals("epubcfi(/6/4!/4/2,/1:0)", restored.locator)
            assertEquals(12.0, restored.percent, 0.0001)
            assertEquals(ReadingStatus.Reading, restored.readingStatus)
            assertEquals(123_456L, restored.finishedAtMillis)
            assertTrue(restored.reopenPending)
        }
    }

    @Test
    fun lookupUndoOnANotStartedBookRestoresTheStartAndUnreadStatus() {
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeReader()
            val detail = fake.detail.value!!
            fake.detail.value =
                detail.copy(
                    book =
                        detail.book.copy(
                            readingStatus = ReadingStatus.Unread,
                            finishedAtMillis = null,
                        ),
                )
            fake.progress.value = null
            val viewModel = fake.viewModel(initialAnnotationId = SampleData.ANNOTATION_ISHMAEL)
            runCurrent()
            assertEquals(
                LookupEntryStatus.NotStarted,
                viewModel.state.value.lookup.active
                    ?.status,
            )
            viewModel.onLocationChanged("epubcfi(/6/8!/4/2,/1:0)", 20.0, "ch2.xhtml")
            viewModel.readFromHereLookup()
            runCurrent()
            assertEquals("epubcfi(/6/8!/4/2,/1:0)", fake.savedProgress.last().second)

            viewModel.undoLookupMove()
            runCurrent()
            val restored = fake.restoredProgress.single()
            assertEquals("", restored.locator)
            assertEquals(0.0, restored.percent, 0.0001)
            assertEquals(ReadingStatus.Unread, restored.readingStatus)
            assertNull(restored.finishedAtMillis)
            assertFalse(restored.reopenPending)
            val navigation = viewModel.state.value.navigation
            assertNotNull(navigation)
            assertNull(navigation?.locatorString)
            assertEquals(0.0, navigation?.percent ?: -1.0, 0.0001)
        }
    }

    @Test
    fun transientLookupTargetOpensThereWithoutMovingTheSavedPlace() {
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeReader()
            val target = "epubcfi(/6/8!/4/2,/1:0)"
            val viewModel =
                fake.viewModel(
                    initialOpenIntent = LookupIntent.Lookup,
                    initialLookupLocator = target,
                    initialLookupPercent = 33.0,
                )
            runCurrent()
            val start = viewModel.state.value.startPosition as EpubStartPosition.Ready
            assertEquals(target, start.locator)
            assertEquals(33.0, start.percent, 0.0001)
            val active = viewModel.state.value.lookup.active
            assertEquals("epubcfi(/6/2!/4/2,/1:0)", active?.savedPlace?.locator)
            assertEquals(8.0, active?.savedPlace?.percent ?: 0.0, 0.0001)
            viewModel.flushPosition()
            runCurrent()
            assertTrue(fake.savedProgress.isEmpty())
        }
    }

    @Test
    fun remoteOfferCannotBeAcceptedWhileLookupIsActive() {
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeReader()
            fake.progress.value =
                fake.progress.value!!.copy(
                    remotePosition =
                        RemotePosition(
                            locator = "epubcfi(/6/8!/4/2,/1:0)",
                            percent = 42.0,
                            readingStatus = ReadingStatus.Reading,
                            updatedAtMillis = SampleData.NOW_MILLIS + 5_000,
                        ),
                )
            val viewModel = fake.viewModel(initialAnnotationId = SampleData.ANNOTATION_ISHMAEL)
            runCurrent()
            assertTrue(viewModel.state.value.lookup.isActive)
            viewModel.jumpToRemoteOffer()
            runCurrent()
            assertEquals(0, fake.acceptedRemote)
            assertNull(viewModel.state.value.navigation)
            assertTrue(fake.savedProgress.isEmpty())
        }
    }

    @Test
    fun transientPercentOnlyLookupDoesNotFallbackToSavedCfi() {
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeReader()
            val viewModel =
                fake.viewModel(
                    initialOpenIntent = LookupIntent.Lookup,
                    initialLookupLocator = "",
                    initialLookupPercent = 45.0,
                )
            runCurrent()
            val start = viewModel.state.value.startPosition as EpubStartPosition.Ready
            assertNull(start.locator)
            assertEquals(45.0, start.percent, 0.0001)
            val active = viewModel.state.value.lookup.active
            assertEquals("epubcfi(/6/2!/4/2,/1:0)", active?.savedPlace?.locator)
            assertEquals(8.0, active?.savedPlace?.percent ?: 0.0, 0.0001)
        }
    }

    @Test
    fun undoAfterReadAgainRestoresFreshReadingStatusAndReopenPending() {
        runTest(mainDispatcherRule.dispatcher) {
            val fake = FakeReader()
            val detail = fake.detail.value!!
            fake.detail.value =
                detail.copy(
                    book =
                        detail.book.copy(
                            readingStatus = ReadingStatus.Finished,
                            finishedAtMillis = SampleData.NOW_MILLIS - 10_000L,
                        ),
                )
            fake.progress.value =
                fake.progress.value!!.copy(
                    readingStatus = ReadingStatus.Finished,
                    locator = "epubcfi(/6/2!/4/2,/1:0)",
                    percent = 100.0,
                )
            val viewModel = fake.viewModel()
            runCurrent()
            assertTrue(viewModel.state.value.lookup.isActive)

            viewModel.requestReadAgainLookup()
            viewModel.confirmReadAgainLookup()
            runCurrent()
            assertFalse(viewModel.state.value.lookup.isActive)

            // Mid-session lookup jump -> Read from here -> Undo must restore Reading + reopenPending=true.
            viewModel.onInternalLinkFollowed()
            viewModel.onLocationChanged("epubcfi(/6/12!/4/2,/1:0)", 50.0, "ch3.xhtml")
            runCurrent()
            viewModel.readFromHereLookup()
            runCurrent()
            viewModel.undoLookupMove()
            runCurrent()

            val restored = fake.restoredProgress.last()
            assertEquals(ReadingStatus.Reading, restored.readingStatus)
            assertNull(restored.finishedAtMillis)
            assertTrue(restored.reopenPending)
        }
    }
}
