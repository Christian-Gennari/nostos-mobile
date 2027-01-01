package page.nostos.app.ui.capture

import android.app.Application
import android.graphics.Bitmap
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import page.nostos.app.data.OcrEngine
import page.nostos.app.data.RecordedAudio
import page.nostos.app.data.VoiceRecorder
import page.nostos.app.testing.MainDispatcherRule
import page.nostos.app.testing.SampleData
import page.nostos.shared.protocol.PageCaptureNoteWire
import page.nostos.shared.protocol.PageCaptureRequestWire
import page.nostos.shared.protocol.PageCaptureResponseWire
import page.nostos.shared.repository.AssistantAvailability
import page.nostos.shared.repository.AssistantStatus
import page.nostos.shared.repository.OcrResult

/** A photographed page and a few words become a quote with a note (Nostos#2080). */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class PageCaptureTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val bitmap: Bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)

    private inner class Fixture(
        photosAllowed: Boolean = false,
    ) {
        var status = AssistantStatus(AssistantAvailability.Available, voiceAvailable = true)
        var pageLines = listOf("But these are all golden dreams.")
        val sent = mutableListOf<PageCaptureRequestWire>()
        var answer: suspend (PageCaptureRequestWire) -> PageCaptureResponseWire = { saved() }
        val keptWords = mutableListOf<Triple<String, String, Int?>>()
        val corrections = mutableListOf<Pair<String, String>>()
        var correctionWorks = true
        var remembered: Boolean? = null
        var savedCalls = 0
        var recording = false
        var transcript: suspend () -> String = { "Keep the golden dreams, he is right." }
        val quotesByHand = mutableListOf<Pair<String, String?>>()

        private val recorder =
            object : VoiceRecorder {
                override fun start(): Boolean {
                    recording = true
                    return true
                }

                override fun stop(): RecordedAudio {
                    recording = false
                    return RecordedAudio(byteArrayOf(1), "voice-note.m4a", "audio/mp4")
                }

                override fun cancel() {
                    recording = false
                }

                override fun clearCache() = Unit
            }

        val controller by lazy {
            PageCaptureController(
                scope = CoroutineScope(mainDispatcherRule.dispatcher),
                status = { status },
                send = { _, request ->
                    sent += request
                    answer(request)
                },
                encodePhoto = { "photo" },
                recorder = recorder,
                transcribe = { transcript() },
                photosAllowed = photosAllowed,
                rememberPhotosAllowed = { remembered = it },
                correctQuote = { id, quote ->
                    corrections += id to quote
                    correctionWorks
                },
                keepWords = { book, words, page -> keptWords += Triple(book, words, page) },
                onSaved = { savedCalls += 1 },
            )
        }

        fun viewModel(
            page: String? = null,
            store: ViewModelStore = ViewModelStore(),
        ): CaptureViewModel =
            ViewModelProvider.create(
                store,
                viewModelFactory {
                    initializer {
                        CaptureViewModel(
                            observeBooks = { MutableStateFlow(SampleData.summaries) },
                            observeTopics = { MutableStateFlow(emptyList()) },
                            observePendingBooks = { MutableStateFlow(emptyList()) },
                            saveQuickNote = { _, note, quote, _, _ ->
                                quotesByHand += note to quote
                                "note"
                            },
                            addPaperBook = { "" },
                            isOnline = { true },
                            lookupIsbn = { null },
                            ocrEngine =
                                object : OcrEngine {
                                    override suspend fun recognize(bitmap: Bitmap) = OcrResult(lines = pageLines)
                                },
                            onLocalChange = {},
                            onBookQueued = {},
                            retryPendingBook = {},
                            savedState = SavedStateHandle(),
                            initialBookId = "book-1",
                            initialPage = page,
                            initialMode = "photo",
                            pageCapture = controller,
                        )
                    }
                },
            )[CaptureViewModel::class]
    }

    private fun saved(fromPhoto: Boolean = false) =
        PageCaptureResponseWire(
            outcome = "saved",
            note = PageCaptureNoteWire(id = "n1", content = "He is right.", selectedText = "Golden dreams."),
            readFromPhoto = fromPhoto,
        )

    private val CaptureViewModel.capture: PageCaptureState
        get() = state.value.pageCapture!!

    @Test
    fun aPhotoAndAFewWordsBecomeAQuote(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val viewModel = fixture.viewModel(page = "21")
            advanceUntilIdle()
            assertFalse(viewModel.capture.shown)
            viewModel.onPhotoBitmap(bitmap)
            advanceUntilIdle()
            assertTrue(viewModel.capture.shown)
            assertFalse(viewModel.capture.canSave)

            viewModel.pageCaptureActions.onWordsChange("Golden dreams. He is right.")
            viewModel.pageCaptureActions.onSave()
            advanceUntilIdle()

            val request = fixture.sent.single()
            assertEquals("But these are all golden dreams.", request.pageText)
            assertEquals("Golden dreams. He is right.", request.words)
            assertEquals(21, request.page)
            assertFalse(request.spoken)
            assertNull(request.photo)
            assertEquals(CaptureSavedNotice.PageQuote, viewModel.state.value.savedNotice)
            assertEquals("Golden dreams.", viewModel.capture.savedQuote)
            assertFalse(viewModel.capture.shown)
            assertEquals(KeptQuote("Golden dreams.", "He is right."), viewModel.state.value.kept)
            // The page stays in view until the next one.
            assertEquals(bitmap, viewModel.state.value.photo)
            assertEquals("book-1", viewModel.state.value.photoBookId)
            assertEquals(1, fixture.savedCalls)
        }

    @Test
    fun theWordsCanBeSaidBeforeThePhotoIsRead(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val text = CompletableDeferred<String>()
            fixture.controller.onPhoto(bitmap, text)
            advanceUntilIdle()
            fixture.controller.setWords("Golden dreams")
            fixture.controller.save("book-1", null, false)
            advanceUntilIdle()
            assertTrue(fixture.controller.state.value.working)
            assertTrue(fixture.sent.isEmpty())
            text.complete("The page")
            advanceUntilIdle()
            assertEquals("The page", fixture.sent.single().pageText)
            assertFalse(fixture.controller.state.value.working)
        }

    @Test
    fun saveWhileSpeakingStopsAndSavesWhatWasSaid(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val viewModel = fixture.viewModel()
            viewModel.onPhotoBitmap(bitmap)
            viewModel.pageCaptureActions.onStartVoice()
            assertTrue(fixture.recording)
            assertTrue(fixture.controller.state.value.canSave)
            viewModel.pageCaptureActions.onSave()
            advanceUntilIdle()
            assertFalse(fixture.recording)
            val request = fixture.sent.single()
            assertEquals("Keep the golden dreams, he is right.", request.words)
            assertTrue(request.spoken)
        }

    @Test
    fun withoutAnEbookThePhotoWaitsForPermission(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            fixture.answer = { request ->
                if (request.photo == null) PageCaptureResponseWire(outcome = "no_digital_edition") else saved(fromPhoto = true)
            }
            // The page the screen was opened with is a guess, so the model may read the printed one.
            val viewModel = fixture.viewModel(page = "21")
            viewModel.onPhotoBitmap(bitmap)
            viewModel.pageCaptureActions.onWordsChange("Golden dreams")
            viewModel.pageCaptureActions.onSave()
            advanceUntilIdle()
            assertEquals(PageCaptureProblem.NoEbook, viewModel.capture.problem)
            assertTrue(viewModel.capture.photoCouldHelp)
            assertEquals("Golden dreams", viewModel.capture.words)
            assertEquals(1, fixture.sent.size)
            assertNull(fixture.remembered)

            viewModel.pageCaptureActions.onAllowPhotos()
            advanceUntilIdle()
            assertEquals(true, fixture.remembered)
            assertEquals("photo", fixture.sent.last().photo)
            assertNull(fixture.sent.last().page)
            assertNotNull(viewModel.capture.check)
            assertTrue(viewModel.capture.shown)
            assertNull(viewModel.state.value.savedNotice)

            viewModel.pageCaptureActions.onQuoteChange("Golden dreams!")
            viewModel.pageCaptureActions.onChecked()
            advanceUntilIdle()
            assertEquals(listOf("n1" to "Golden dreams!"), fixture.corrections)
            assertNull(viewModel.capture.check)
            assertEquals("Golden dreams!", viewModel.capture.savedQuote)
            assertEquals(KeptQuote("Golden dreams!", "He is right."), viewModel.state.value.kept)
            viewModel.clearPhoto()
            advanceUntilIdle()
            assertNull(viewModel.state.value.kept)
            assertEquals(CaptureSavedNotice.PageQuote, viewModel.state.value.savedNotice)
        }

    @Test
    fun aCorrectionThatFailsKeepsTheReadersText(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture(photosAllowed = true)
            fixture.pageLines = emptyList()
            fixture.answer = { saved(fromPhoto = true) }
            fixture.correctionWorks = false
            val viewModel = fixture.viewModel()
            viewModel.onPhotoBitmap(bitmap)
            viewModel.updatePhotoPage("33")
            viewModel.pageCaptureActions.onWordsChange("Golden dreams")
            viewModel.pageCaptureActions.onSave()
            advanceUntilIdle()
            // An unreadable page goes straight to the photo, with the page the reader typed.
            assertEquals("photo", fixture.sent.single().photo)
            assertEquals(33, fixture.sent.single().page)
            viewModel.pageCaptureActions.onQuoteChange("Better")
            viewModel.pageCaptureActions.onChecked()
            advanceUntilIdle()
            assertEquals("Better", viewModel.capture.check?.quote)
            assertEquals(true, viewModel.capture.check?.failed)
        }

    @Test
    fun aLostAnswerIsAskedAgainWithTheSameKey(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            fixture.answer = { throw IOException("gone") }
            val viewModel = fixture.viewModel()
            viewModel.onPhotoBitmap(bitmap)
            viewModel.pageCaptureActions.onWordsChange("Golden dreams")
            viewModel.pageCaptureActions.onSave()
            advanceUntilIdle()
            assertEquals(PageCaptureProblem.Failed, viewModel.capture.problem)
            assertFalse(viewModel.capture.photoCouldHelp)
            viewModel.pageCaptureActions.onSave()
            advanceUntilIdle()
            assertEquals(fixture.sent[0].idempotencyKey, fixture.sent[1].idempotencyKey)
            viewModel.pageCaptureActions.onWordsChange("Something else")
            viewModel.pageCaptureActions.onSave()
            advanceUntilIdle()
            assertNotEquals(fixture.sent[1].idempotencyKey, fixture.sent[2].idempotencyKey)
        }

    @Test
    fun theWordsAreKeptWhenTheScreenIsLeft(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val response = CompletableDeferred<PageCaptureResponseWire>()
            fixture.answer = { response.await() }
            val store = ViewModelStore()
            val viewModel = fixture.viewModel(page = "21", store = store)
            viewModel.onPhotoBitmap(bitmap)
            viewModel.pageCaptureActions.onWordsChange("Golden dreams")
            viewModel.pageCaptureActions.onSave()
            advanceUntilIdle()
            store.clear()
            response.complete(PageCaptureResponseWire(outcome = "passage_unclear"))
            advanceUntilIdle()
            assertEquals(listOf(Triple("book-1", "Golden dreams", 21)), fixture.keptWords)
        }

    @Test
    fun leavingEndsARecording(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val store = ViewModelStore()
            val viewModel = fixture.viewModel(store = store)
            viewModel.onPhotoBitmap(bitmap)
            viewModel.pageCaptureActions.onStartVoice()
            store.clear()
            advanceUntilIdle()
            assertFalse(fixture.recording)
            assertTrue(fixture.sent.isEmpty())
        }

    @Test
    fun markingByHandKeepsTheWordsAsTheNote(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val viewModel = fixture.viewModel()
            viewModel.onPhotoBitmap(bitmap)
            viewModel.pageCaptureActions.onWordsChange("He is right")
            advanceUntilIdle()
            viewModel.pageCaptureActions.onSelectByHand()
            advanceUntilIdle()
            assertFalse(viewModel.capture.shown)
            assertEquals("He is right", viewModel.state.value.photoNote)
            viewModel.pageCaptureActions.onSayInstead()
            advanceUntilIdle()
            assertTrue(viewModel.capture.shown)
            viewModel.pageCaptureActions.onSelectByHand()
            advanceUntilIdle()
            viewModel.savePhotoQuote()
            advanceUntilIdle()
            assertEquals(listOf("He is right" to "But these are all golden dreams."), fixture.quotesByHand)
            assertEquals("", viewModel.capture.words)
        }

    @Test
    fun aBookIsNeeded(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val viewModel = fixture.viewModel()
            viewModel.updatePhotoBook(null)
            viewModel.onPhotoBitmap(bitmap)
            viewModel.pageCaptureActions.onWordsChange("Golden dreams")
            viewModel.pageCaptureActions.onSave()
            advanceUntilIdle()
            assertTrue(viewModel.capture.bookMissing)
            assertTrue(fixture.sent.isEmpty())
            viewModel.updatePhotoBook("book-1")
            advanceUntilIdle()
            assertFalse(viewModel.capture.bookMissing)
        }

    @Test
    fun withoutAiTheWordsAreMarkedByHand(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            fixture.status = AssistantStatus(AssistantAvailability.Offline)
            val viewModel = fixture.viewModel()
            viewModel.onPhotoBitmap(bitmap)
            advanceUntilIdle()
            assertFalse(viewModel.capture.shown)
            assertEquals("But these are all golden dreams.", viewModel.state.value.ocrQuoteText)
        }

    @Test
    fun theEditionTheReaderCameFromStandsForItsWork() {
        val listed = SampleData.summaries.first()
        val same = SampleData.bookFor(listed.id)!!
        val paper = same.copy(id = "paper", workId = listed.workId, title = "The paper copy")
        val books = SampleData.summaries.withEdition(paper)
        assertEquals("paper", books.first().id)
        assertEquals("The paper copy", books.first().title)
        // The other listed edition of the same work goes too; every other book stays.
        assertEquals(SampleData.summaries.filter { it.workId != listed.workId }, books.drop(1))
        assertEquals(SampleData.summaries, SampleData.summaries.withEdition(same))
        assertEquals(SampleData.summaries, SampleData.summaries.withEdition(null))
    }

    @Test
    fun aClearedPhotoDoesNotComeBack(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val viewModel = Fixture().viewModel()
            viewModel.onPhotoBitmap(bitmap)
            viewModel.clearPhoto()
            advanceUntilIdle()
            assertTrue(
                viewModel.state.value.pageWords
                    .isEmpty(),
            )
            assertNull(viewModel.state.value.photo)
            assertFalse(viewModel.capture.shown)
        }
}
