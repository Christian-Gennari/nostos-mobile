package page.nostos.app.ui.capture

import android.app.Application
import android.graphics.Bitmap
import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import page.nostos.app.data.BookFileMetadata
import page.nostos.app.data.IsbnMetadata
import page.nostos.app.data.OcrEngine
import page.nostos.app.data.SharedFileKind
import page.nostos.app.data.StagedSharedFile
import page.nostos.app.testing.MainDispatcherRule
import page.nostos.app.testing.SampleData
import page.nostos.shared.repository.CaptureSources
import page.nostos.shared.repository.OcrResult
import page.nostos.shared.repository.PageWord
import page.nostos.shared.repository.ocrLinesFromText

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class CaptureViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private class Fixture(
        private val initialText: String? = null,
        private val initialBookTitle: String? = null,
        private val initialBookAuthor: String? = null,
        private val initialBookIsbn: String? = null,
        private val initialBookPublishedDate: String? = null,
        private val acquireEntryId: String? = null,
        private val initialBookId: String? = null,
        private val initialPage: String? = null,
        private val initialMode: String? = null,
        private val openScannerOnStart: Boolean = false,
    ) {
        val pending = MutableStateFlow(emptyList<page.nostos.shared.repository.PendingBook>())
        val savedNotes = mutableListOf<SavedNote>()
        val paperDrafts = mutableListOf<PaperBookDraft>()
        val sharedDrafts = mutableListOf<Pair<PaperBookDraft, StagedSharedFile>>()
        val acquired = mutableListOf<Pair<String, String>>()
        val queued = mutableListOf<String>()
        val retried = mutableListOf<String>()
        var changes = 0
        var online = true
        var lookupResult: IsbnMetadata? =
            IsbnMetadata(
                title = "Looked Up",
                author = "Found Author",
                publisher = "Press",
                publishedDate = "2020",
                pageCount = 200,
            )
        val ocrResult = MutableStateFlow(OcrResult(lines = listOf("Hello world", "Second line")))

        val ocr =
            object : OcrEngine {
                override suspend fun recognize(bitmap: Bitmap): OcrResult = ocrResult.value
            }

        fun create(savedState: SavedStateHandle = SavedStateHandle()): CaptureViewModel =
            CaptureViewModel(
                observeBooks = { MutableStateFlow(SampleData.summaries) },
                observeTopics = { MutableStateFlow(SampleData.topics) },
                observePendingBooks = { pending },
                saveQuickNote = { bookId, note, quote, page, source ->
                    savedNotes += SavedNote(bookId, note, quote, page, source)
                    "annotation-${savedNotes.size}"
                },
                addPaperBook = { draft ->
                    paperDrafts += draft
                    "local-book-${paperDrafts.size}"
                },
                addSharedFileBook = { draft, file ->
                    sharedDrafts += draft to file
                    "local-shared-${sharedDrafts.size}"
                },
                isOnline = { online },
                lookupIsbn = { lookupResult },
                ocrEngine = ocr,
                onLocalChange = { changes += 1 },
                onBookQueued = { queued += it },
                retryPendingBook = { retried += it },
                savedState = savedState,
                initialText = initialText,
                initialBookTitle = initialBookTitle,
                initialBookAuthor = initialBookAuthor,
                initialBookIsbn = initialBookIsbn,
                initialBookPublishedDate = initialBookPublishedDate,
                acquireEntryId = acquireEntryId,
                onAcquireBook = { entryId, bookId -> acquired += entryId to bookId },
                initialBookId = initialBookId,
                initialPage = initialPage,
                initialMode = initialMode,
                openScannerOnStart = openScannerOnStart,
            )
    }

    data class SavedNote(
        val bookId: String?,
        val note: String,
        val quote: String?,
        val page: Int?,
        val source: String,
    )

    @Test
    fun initialBookPageAndModePrefillTheCaptureFlow(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val photo = Fixture(initialBookId = "book-1", initialPage = "42", initialMode = "photo").create()
            advanceUntilIdle()
            assertEquals(CaptureMode.Photo, photo.state.value.mode)
            assertEquals("book-1", photo.state.value.photoBookId)
            assertEquals("42", photo.state.value.photoPage)
            assertEquals("book-1", photo.state.value.noteBookId)
            assertEquals("42", photo.state.value.notePage)

            val note = Fixture(initialBookId = "book-2", initialMode = "note").create()
            advanceUntilIdle()
            assertEquals(CaptureMode.Note, note.state.value.mode)
            assertEquals("book-2", note.state.value.noteBookId)
            assertEquals("", note.state.value.notePage)
        }

    @Test
    fun quickNoteSavesOfflineWithPageAndSource(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture(initialText = "Prefilled quote")
            val viewModel = fixture.create()
            advanceUntilIdle()
            assertEquals("Prefilled quote", viewModel.state.value.noteText)
            viewModel.updateNoteBook("book-1")
            viewModel.updateNotePage("42")
            viewModel.saveNote()
            advanceUntilIdle()
            val saved = fixture.savedNotes.single()
            assertEquals("book-1", saved.bookId)
            assertEquals("Prefilled quote", saved.note)
            assertNull(saved.quote)
            assertEquals(42, saved.page)
            assertEquals(CaptureSources.QUICK_NOTE, saved.source)
            assertEquals("", viewModel.state.value.noteText)
            assertEquals("", viewModel.state.value.notePage)
            assertEquals(CaptureSavedNotice.Note, viewModel.state.value.savedNotice)
            assertEquals(1, fixture.changes)
        }

    @Test
    fun quickNoteValidatesTextAndPage(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val viewModel = Fixture().create()
            advanceUntilIdle()
            viewModel.saveNote()
            assertTrue(viewModel.state.value.noteError)
            viewModel.updateNoteText("A thought")
            viewModel.updateNotePage("0")
            viewModel.saveNote()
            assertTrue(viewModel.state.value.notePageError)
            viewModel.updateNotePage("12")
            viewModel.saveNote()
            advanceUntilIdle()
            assertFalse(viewModel.state.value.noteError)
            assertFalse(viewModel.state.value.notePageError)
        }

    @Test
    fun photoQuoteOcrSelectsWordsAndSaves(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val viewModel = fixture.create()
            advanceUntilIdle()
            viewModel.setMode(CaptureMode.Photo)
            val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
            viewModel.onPhotoBitmap(bitmap)
            advanceUntilIdle()
            val state = viewModel.state.value
            assertFalse(state.photoBusy)
            assertFalse(state.photoError)
            // The engine gave no places to tap, so the whole text is there to trim.
            assertEquals("Hello world Second line", state.ocrQuoteText)
            assertEquals(bitmap, state.photo)

            viewModel.updateOcrQuoteText("Corrected quote")
            viewModel.updatePhotoBook("book-1")
            viewModel.updatePhotoPage("7")
            viewModel.updatePhotoNote("My thought")
            viewModel.savePhotoQuote()
            advanceUntilIdle()
            val saved = fixture.savedNotes.single()
            assertEquals("Corrected quote", saved.quote)
            assertEquals("My thought", saved.note)
            assertEquals(7, saved.page)
            assertEquals(CaptureSources.PHOTO_QUOTE, saved.source)
            assertEquals(CaptureSavedNotice.PhotoQuote, viewModel.state.value.savedNotice)
            assertEquals(KeptQuote("Corrected quote", "My thought"), viewModel.state.value.kept)
            viewModel.clearPhoto()
            assertNull(viewModel.state.value.photo)
            assertNull(viewModel.state.value.kept)
            assertEquals("", viewModel.state.value.photoNote)
        }

    @Test
    fun theQuoteIsMarkedOnThePage(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val words =
                "One is here. Two is next. Three ends it.".split(" ").mapIndexed { index, text ->
                    PageWord(text, left = index / 20f, right = (index + 1) / 20f, top = 0.1f, bottom = 0.2f)
                }
            fixture.ocrResult.value = OcrResult(lines = listOf("page"), words = words)
            val viewModel = fixture.create()
            viewModel.onPhotoBitmap(Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888))
            advanceUntilIdle()
            assertNull(viewModel.state.value.marked)
            assertEquals("", viewModel.state.value.ocrQuoteText)

            viewModel.tapPageWord(4)
            assertEquals("Two is next.", viewModel.state.value.ocrQuoteText)
            viewModel.tapPageWord(0)
            assertEquals("One is here. Two is next.", viewModel.state.value.ocrQuoteText)
            viewModel.tapPageWord(1)
            assertEquals("One is here.", viewModel.state.value.ocrQuoteText)
            viewModel.tapPageWord(1)
            assertNull(viewModel.state.value.marked)
            viewModel.markPageWords(7, 5)
            assertEquals("next. Three ends", viewModel.state.value.ocrQuoteText)

            viewModel.savePhotoQuote()
            advanceUntilIdle()
            assertEquals("next. Three ends", fixture.savedNotes.single().quote)
            // It stays marked on the page that is still in view.
            assertEquals(5..7, viewModel.state.value.marked)
        }

    @Test
    fun photoQuoteRequiresQuoteAndShowsOcrError(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            fixture.ocrResult.value = OcrResult(lines = emptyList())
            val viewModel = fixture.create()
            advanceUntilIdle()
            viewModel.setMode(CaptureMode.Photo)
            viewModel.onPhotoBitmap(Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888))
            advanceUntilIdle()
            assertTrue(viewModel.state.value.photoError)
            viewModel.savePhotoQuote()
            assertTrue(viewModel.state.value.photoQuoteMissing)
        }

    @Test
    fun barcodeScanAndIsbnLookupPopulateBookForm(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture = Fixture()
            val viewModel = fixture.create()
            advanceUntilIdle()
            viewModel.setMode(CaptureMode.Book)
            viewModel.onBarcodeScanned("9780143127741")
            assertEquals("9780143127741", viewModel.state.value.bookIsbn)
            assertFalse(viewModel.state.value.scannerOpen)
            advanceUntilIdle()
            assertEquals("Looked Up", viewModel.state.value.bookTitle)
            assertEquals("Found Author", viewModel.state.value.bookAuthor)
            assertFalse(viewModel.state.value.bookLookupFailed)

            fixture.online = false
            viewModel.updateBookIsbn("0-14-312774-8")
            viewModel.lookupBookIsbn()
            assertTrue(viewModel.state.value.bookLookupFailed)

            viewModel.updateBookTitle("Manual title")
            viewModel.updateBookAuthor("Manual author")
            viewModel.saveBook()
            advanceUntilIdle()
            val draft = fixture.paperDrafts.single()
            assertEquals("Manual title", draft.title)
            assertEquals("Manual author", draft.author)
            assertEquals("0143127748", draft.isbn)
            assertEquals(listOf("local-book-1"), fixture.queued)
            assertEquals(CaptureSavedNotice.PaperBook, viewModel.state.value.savedNotice)
            assertEquals("", viewModel.state.value.bookTitle)
        }

    @Test
    fun bookFormRejectsMissingTitleAndInvalidIsbn(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val viewModel = Fixture().create()
            advanceUntilIdle()
            viewModel.setMode(CaptureMode.Book)
            viewModel.saveBook()
            assertEquals(CaptureBookError.MissingTitle, viewModel.state.value.bookError)
            viewModel.updateBookTitle("Book")
            viewModel.updateBookIsbn("9780143127742")
            viewModel.saveBook()
            assertEquals(CaptureBookError.InvalidIsbn, viewModel.state.value.bookError)
            viewModel.onBarcodeScanned("not-a-book")
            assertEquals(CaptureBookError.InvalidIsbn, viewModel.state.value.bookError)
        }

    @Test
    fun bookPrefillOpensBookModeAndAcquiresAfterSaving(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture =
                Fixture(
                    initialBookTitle = "Paper Wish",
                    initialBookAuthor = "Writer",
                    initialBookIsbn = "9780143127741",
                    initialBookPublishedDate = "2020",
                    acquireEntryId = "entry-1",
                )
            val viewModel = fixture.create()
            advanceUntilIdle()
            assertEquals(CaptureMode.Book, viewModel.state.value.mode)
            assertEquals("Paper Wish", viewModel.state.value.bookTitle)
            assertEquals("Writer", viewModel.state.value.bookAuthor)
            assertEquals("9780143127741", viewModel.state.value.bookIsbn)

            viewModel.saveBook()
            advanceUntilIdle()
            val draft = fixture.paperDrafts.single()
            assertEquals("Paper Wish", draft.title)
            assertEquals("Writer", draft.author)
            assertEquals("9780143127741", draft.isbn)
            assertEquals("2020", draft.publishedDate)
            assertEquals(listOf("entry-1" to "local-book-1"), fixture.acquired)
            assertEquals(listOf("local-book-1"), fixture.queued)
            assertEquals(CaptureSavedNotice.PaperBook, viewModel.state.value.savedNotice)
        }

    @Test
    fun sharedFileBookUsesEntryPrefillAndAcquires(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val fixture =
                Fixture(
                    initialBookTitle = "Paper Wish",
                    initialBookAuthor = "",
                    initialBookIsbn = "9780143127741",
                    acquireEntryId = "entry-1",
                )
            val viewModel = fixture.create()
            advanceUntilIdle()
            val staged =
                StagedSharedFile(
                    stagingPath = "/tmp/wish.epub",
                    fileName = "wish.epub",
                    kind = SharedFileKind.Epub,
                    totalBytes = 100L,
                    sha256 = "abc",
                )
            viewModel.saveSharedFile(staged, BookFileMetadata(title = "File title", author = "File author"))
            advanceUntilIdle()
            val (draft, file) = fixture.sharedDrafts.single()
            assertEquals("Paper Wish", draft.title)
            assertEquals("File author", draft.author)
            assertEquals("9780143127741", draft.isbn)
            assertEquals(staged, file)
            assertEquals(listOf("entry-1" to "local-shared-1"), fixture.acquired)
            assertEquals(listOf("local-shared-1"), fixture.queued)
            assertEquals(CaptureSavedNotice.PaperBook, viewModel.state.value.savedNotice)
        }

    @Test
    fun ocrLinesAndTopicMentions() {
        assertEquals(listOf("One two", "Three"), ocrLinesFromText("  One two \n\n Three  "))
        assertNull(activeTopicMention("No topic here"))
        val active = activeTopicMention("A note about [[Att")
        assertEquals("Att", active?.query)
        assertEquals(
            "A note about [[Attention]] ",
            applyTopicMention("A note about [[Att", active!!.start, "Attention"),
        )
    }

    @Test
    fun captureCanStartInBookModeWithTheScannerOpen(): Unit =
        runTest(mainDispatcherRule.dispatcher) {
            val default = Fixture().create()
            advanceUntilIdle()
            assertEquals(CaptureMode.Note, default.state.value.mode)
            assertFalse(default.state.value.scannerOpen)

            val scan = Fixture(initialMode = "Book", openScannerOnStart = true).create()
            advanceUntilIdle()
            assertEquals(CaptureMode.Book, scan.state.value.mode)
            assertTrue(scan.state.value.scannerOpen)

            val paper = Fixture(initialMode = "Book").create()
            advanceUntilIdle()
            assertEquals(CaptureMode.Book, paper.state.value.mode)
            assertFalse(paper.state.value.scannerOpen)
        }
}
